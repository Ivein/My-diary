package dev.mydiary.data.export

import dev.mydiary.tr
import dev.mydiary.data.local.BackupAction
import dev.mydiary.data.local.BackupPlace
import dev.mydiary.data.local.BackupMeter

import android.content.Context
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.ParcelFileDescriptor
import dev.mydiary.data.local.EntryDao
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.mydiary.data.local.DiarySession
import dev.mydiary.domain.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

enum class ExportFormat(private val caption: () -> String, val extension: String, val mime: String) {
    BACKUP({ tr("Зашифрованная копия", "Encrypted backup") }, "db", "application/octet-stream"),
    MARKDOWN({ "Markdown" }, "md", "text/markdown"),
    PDF({ "PDF" }, "pdf", "application/pdf");

    val label get() = caption()
}

class DiaryFiles @Inject constructor(@ApplicationContext private val context: Context, private val session: DiarySession) {
    suspend fun shareBackup() = CloudShare.prepare(context, session)

    suspend fun export(uri: Uri, format: ExportFormat, progress: suspend (Int, Int) -> Unit = { _, _ -> }) =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val mode = if (uri.scheme == "content") "w" else "wt"
            NativeExport().use { engine ->
                if (format == ExportFormat.BACKUP) {
                    session.history.track(BackupAction.SAVE, BackupPlace.FILE) {
                        val snapshot = session.snapshot()
                        try {
                            ParcelFileDescriptor.open(snapshot, ParcelFileDescriptor.MODE_READ_ONLY).use { source ->
                                requireNotNull(resolver.openFileDescriptor(uri, mode)).use { target ->
                                    val meter = BackupMeter.stage(tr("Запись файла", "Writing file"))
                                    try { engine.copyBackup(source.fd, target.fd, meter) }
                                    finally { meter.checkActive() }
                                }
                            }
                            session.history.add(BackupAction.SAVE, BackupPlace.FILE, snapshot.length(), snapshot.extension == "mydiary")
                        } finally { snapshot.delete() }
                    }
                } else {
                    session.withExport { dao ->
                        val total = dao.exportCount()
                        progress(0, total)
                        requireNotNull(resolver.openOutputStream(uri, mode)).buffered(65536).use { out ->
                            val entries: suspend (suspend (Entry) -> Unit) -> Unit = { emit ->
                                var done = 0
                                var time = Long.MAX_VALUE
                                var id = ""
                                while (done < total) {
                                    val batch = dao.exportBatch(time, id)
                                    check(batch.isNotEmpty()) { tr("Не удалось прочитать все записи", "Could not read all entries") }
                                    for (row in batch) {
                                        currentCoroutineContext().ensureActive()
                                        emit(row.domain())
                                        time = row.createdAt
                                        id = row.id
                                        progress(++done, total)
                                    }
                                }
                            }
                            if (format == ExportFormat.PDF) pdf(dao, engine, out, entries)
                            else markdown(dao, engine, out, entries)
                        }
                    }
                }
            }
        }

    private suspend fun markdown(dao: EntryDao, engine: NativeExport, out: OutputStream,
        entries: suspend (suspend (Entry) -> Unit) -> Unit) {
        fun write(kind: String, text: String = "") = out.write(engine.encode(kind, text.toByteArray()))
        out.write(tr("# Мой дневник\n", "# My diary\n").toByteArray())
        entries { entry ->
            write("TITLE", entry.title)
            write("META", metadata(entry))
            write("BODY", entry.body)
            for (block in entry.blocks) {
                if (block.kind.media) {
                    val bytes = requireNotNull(dao.photo(entry.id, block.id)) { tr("Вложение недоступно", "Attachment unavailable") }
                    out.write(engine.encode(block.kind.name, bytes))
                } else {
                    val kind = if (block.kind == BlockKind.TASK && block.checked) "CHECKED" else block.kind.name
                    write(kind, block.text)
                }
            }
            write("END")
        }
    }

    suspend fun restore(uri: Uri, pin: CharArray, verifyOnly: Boolean = false, secret: CharArray = charArrayOf(),
                        confirm: ConfirmRestore? = null) = withContext(Dispatchers.IO) {
        val action = if (verifyOnly) BackupAction.VERIFY else BackupAction.RESTORE
        session.history.track(action, BackupPlace.FILE) {
            val temp = File.createTempFile("import-encrypted-", ".db", context.cacheDir)
            try {
                requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                    temp.outputStream().use { out ->
                        val length = (input as? java.io.FileInputStream)?.let {
                            runCatching { it.channel.size() }.getOrNull()
                        } ?: 0L
                        if (length > 0) {
                            require(length <= dev.mydiary.data.local.BackupCrypto.MAX_BYTES)
                            dev.mydiary.data.local.requireSpace(context.cacheDir, length)
                        }
                        BackupMeter.stage(tr("Чтение копии", "Reading backup")).copy(input, out, length, context.cacheDir)
                        require(temp.length() >= 4096) { tr("Файл резервной копии повреждён", "Damaged backup file") }
                    }
                }
                val size = temp.length()
                val enhanced = dev.mydiary.data.local.BackupCrypto.isEnhanced(temp)
                val count = if (verifyOnly) session.verify(temp, pin, secret) else { session.restore(temp, pin, secret, confirm); 0 }
                session.history.add(action, BackupPlace.FILE, size, enhanced)
                count
            } finally { temp.delete(); secret.fill(0.toChar()); pin.fill('\u0000') }
        }
    }

    private fun metadata(entry: Entry) = buildList {
        add(Instant.ofEpochMilli(entry.createdAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")))
        add(entry.mood.label)
        if (entry.draft) add(tr("Черновик", "Draft"))
        addAll(entry.tags.map { "#$it" })
    }.joinToString(" · ")

    private suspend fun pdf(dao: EntryDao, engine: NativeExport, out: OutputStream,
        entries: suspend (suspend (Entry) -> Unit) -> Unit) {
        var doc = PdfDocument()
        try {
            var index = 0
            var imageCount = 0
            fun flushPages() {
                val buffer = ByteArrayOutputStream()
                doc.writeTo(buffer)
                doc.close()
                doc = PdfDocument()
                index = 0
                imageCount = 0
                out.write(engine.encode("PDF", buffer.toByteArray()))
            }
            fun newPage() = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, ++index).create())
            var page = newPage()
            var y = 44
            fun nextPage() {
                doc.finishPage(page)
                if (index >= 12 || imageCount >= 4) flushPages()
                page = newPage()
                y = 44
            }
            fun draw(value: String, size: Float, bold: Boolean = false) {
                val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
                    textSize = size
                    typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                }
                for (paragraph in value.splitToSequence('\n')) {
                    val layout = StaticLayout.Builder.obtain(paragraph, 0, paragraph.length, paint, 507)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()
                    var line = 0
                    while (line < layout.lineCount) {
                        if (y + layout.getLineBottom(line) - layout.getLineTop(line) > 798) {
                            nextPage()
                        }
                        val top = layout.getLineTop(line)
                        do { line++ } while (line < layout.lineCount && y + layout.getLineBottom(line) - top <= 798)
                        val height = layout.getLineBottom(line - 1) - top
                        val canvas = page.canvas
                        canvas.save()
                        canvas.translate(44f, y.toFloat())
                        canvas.clipRect(0, 0, 507, height)
                        canvas.translate(0f, -top.toFloat())
                        layout.draw(canvas)
                        canvas.restore()
                        y += height
                    }
                }
                y += 7
            }
            try {
                draw(tr("Мой дневник", "My diary"), 24f, true)
                entries { entry ->
                    y += 12
                    if (entry.title.isNotBlank()) draw(entry.title, 17f, true)
                    draw(metadata(entry), 10f)
                    draw(entry.body, 12f)
                    for (block in entry.blocks) {
                        if (!block.kind.image) { draw(block.plain, 12f); continue }
                        val bytes = requireNotNull(dao.photo(entry.id, block.id)) { tr("Фото недоступно", "Photo unavailable") }
                        val bitmap = requireNotNull(android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                        try {
                            val scale = minOf(507f / bitmap.width, 400f / bitmap.height)
                            val h = bitmap.height * scale
                            if (y + h > 798) { nextPage() }
                            page.canvas.drawBitmap(bitmap, null, android.graphics.RectF(44f, y.toFloat(), 44f + bitmap.width * scale, y + h), null)
                            imageCount++
                            y += h.toInt() + 10
                        } finally { bitmap.recycle() }
                    }
                }
            } finally { if (doc.pages.size < index) doc.finishPage(page) }
            flushPages()
            out.write(engine.encode("TRAILER", byteArrayOf()))
        } finally { doc.close() }
    }
}
