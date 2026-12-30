package dev.mydiary.data.importer

import dev.mydiary.tr

import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import dev.mydiary.data.local.diaryJpeg
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import dev.mydiary.domain.model.*
import java.time.*
import java.util.UUID
import kotlin.math.abs

/** Geometry is in PDF points. MyDiary uses a larger date and title, then wrapped body lines. */
internal data class PdfLine(val text: String, val y: Float, val size: Float, val right: Float, val width: Float)

internal class MyDiaryPdf(private val zone: ZoneId = ZoneId.systemDefault()) {
    private val entries = mutableListOf<Entry>()
    private val body = StringBuilder()
    private val tags = mutableListOf<String>()
    private val photos = mutableListOf<Block>()
    private var mood: Mood? = null
    private var unknown = 0
    private var date: LocalDate? = null
    private var title = ""
    private var previous: PdfLine? = null

    private fun header(text: String): LocalDate? {
        val match = Regex("""(\d{1,2})\s*([\p{L}]+)\.?\s+(\d{4})""").matchEntire(text.trim()) ?: return null
        val (day, name, year) = match.destructured
        val month = months.indexOfFirst { name.lowercase().take(3) in it }
        if (month < 0) return null
        return try { LocalDate.of(year.toInt(), month + 1, day.toInt()) }
        catch (_: DateTimeException) { error(tr("Некорректная дата записи в PDF", "Invalid entry date in PDF")) }
    }

    fun page(lines: List<PdfLine>, pictures: List<Block> = emptyList(), badge: Mood? = null) {
        if (lines.isEmpty() && pictures.isEmpty()) return
        val first = lines.firstOrNull()
        val start = if (first != null && first.size >= 14f) header(first.text) else null
        var at = 0
        if (start != null) {
            finish()
            date = start
            mood = badge
            at++
            val heading = mutableListOf<String>()
            while (at < lines.size && lines[at].size >= 13f) heading += lines[at++].text.trim()
            title = heading.joinToString(" ")
        }
        require(date != null) { tr("Не найдена дата MyDiary. Выберите PDF из приложения MyDiary.", "No MyDiary date found. Choose a PDF from MyDiary.") }
        // Resolve the header first, even when a PDF draws pictures before the date.
        photos.addAll(pictures)
        for (i in at until lines.size) {
            val line = lines[i]
            val text = line.text.trim()
            if (line.size < 10f && text.startsWith("#")) {
                tags += text.split('#').filter { it.isNotBlank() }
                continue
            }
            previous?.let { last ->
                val gap = line.y - last.y
                // A new sheet starts near the top. Keep the preceding line's wrap decision.
                val wrapped = last.right >= last.width * .81f && !last.text.endsWith(' ')
                when {
                    gap > last.size * 3 -> body.append("\n\n")
                    !wrapped || startsListItem(text) -> body.append('\n')
                    !last.text.endsWith('-') -> body.append(' ')
                }
            }
            body.append(text)
            previous = line
        }
    }

    private fun finish() {
        val day = date ?: return
        val text = body.toString().trim()
        require(title.isNotBlank() || text.isNotBlank() || photos.isNotEmpty()) { tr("В записи нет текста. PDF со сканами не поддерживается.", "Entry has no text. Scanned PDFs are unsupported.") }
        val attachments = photos.distinctBy { it.id }
        val suffix = if (attachments.isEmpty()) "" else attachments.joinToString(",", prefix = "\u0000") { it.id }
        val id = UUID.nameUUIDFromBytes("mydiary-pdf\u0000$day\u0000$title\u0000$text\u0000${Tags.encode(tags)}$suffix".toByteArray()).toString()
        if (mood == null) unknown++
        entries += Entry(id, title, text, day.atStartOfDay(zone).toInstant().toEpochMilli(), mood = mood ?: Mood.CALM, tags = Tags.normalize(tags), blocks = attachments,
            timeUnknown = true, moodUnknown = mood == null)
        photos.clear()
        previous = null
        body.clear()
        tags.clear()
        date = null
    }

    fun result(): ImportPreview {
        finish()
        require(entries.isNotEmpty()) { tr("В PDF нет доступного текста. Выберите текстовый экспорт MyDiary.", "No readable text in PDF. Choose a MyDiary text export.") }
        return ImportPreview(entries.distinctBy { it.id }, buildList {
            add(tr("Проверьте настроения. Нажмите на смайлик, чтобы изменить его перед импортом.", "Check the moods. Tap a face to change it before importing."))
            if (unknown > 0) add(tr("Без распознанного смайлика: $unknown. Для новых записей выбрано «Спокойный».", "Unrecognized moods: $unknown. New entries default to Calm."))
        }, pdf = true)
    }

    fun parse(input: java.io.InputStream, cache: java.io.File, storage: ImportPhotos, progress: (ImportProgress) -> Unit): ImportPreview {
        try {
            PDDocument.load(input, com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly().setTempDir(cache)).use { doc ->
                require(!doc.isEncrypted && doc.currentAccessPermission.canExtractContent()) { tr("Выберите PDF без защиты.", "Choose an unprotected PDF.") }
                val pages = doc.numberOfPages
                require(pages > 0) { tr("В PDF нет страниц", "PDF has no pages") }
                progress(ImportProgress(tr("Чтение страниц PDF", "Reading PDF pages"), 0, pages))
                var completed = 0
                object : PDFTextStripper() {
                    var badge: Mood? = null
                    val pictures = mutableListOf<Block>()
                    // Multiple pages may reference the same PDF image and its cached bitmap.
                    val extracted = java.util.IdentityHashMap<COSBase, Block>()
                    override fun processOperator(operator: Operator, operands: MutableList<COSBase>) {
                        val name = operands.firstOrNull() as? COSName
                        if (operator.name == "Do" && name != null && resources.isImageXObject(name)) {
                            val matrix = graphicsState.currentTransformationMatrix
                            // The mood badge is drawn at 20x20 pt even with a high-resolution source.
                            if (maxOf(matrix.scalingFactorX, matrix.scalingFactorY) <= 32f) {
                                val box = currentPage.cropBox
                                if (badge == null && matrix.translateX > box.lowerLeftX + .7f * box.width &&
                                    matrix.translateY > box.lowerLeftY + .82f * box.height &&
                                    matrix.scalingFactorX in 10f..32f && matrix.scalingFactorY in 10f..32f) {
                                    val icon = resources.getXObject(name) as PDImageXObject
                                    if (!icon.isStencil && icon.width in 16..512 && icon.height in 16..512 &&
                                        abs(icon.width - icon.height) <= icon.width / 8) {
                                        try {
                                            val bitmap = icon.opaqueImage
                                            val pixels = IntArray(bitmap.width * bitmap.height)
                                            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                                            badge = pdfMood(pixels, bitmap.width, bitmap.height)
                                        } catch (_: java.io.IOException) {
                                            // An unreadable badge should not discard a whole diary.
                                        }
                                    }
                                }
                                return
                            }
                            val image = resources.getXObject(name) as PDImageXObject
                            if (image.isStencil) return
                            val longest = maxOf(image.width, image.height)
                            require(image.width > 0 && image.height > 0 && longest <= 16384 &&
                                image.width.toLong() * image.height <= 16_000_000) {
                                tr("Слишком большое фото в PDF. Выберите экспорт с меньшим разрешением.", "Photo too large. Export at a lower resolution.")
                            }
                            val sample = (longest + 2047) / 2048
                            pictures += extracted.getOrPut(image.cosObject) {
                                val bitmap = requireNotNull(image.getImage(null, sample)) { tr("Не удалось извлечь фото из PDF.", "Could not extract a photo from the PDF.") }
                                storage.stage(diaryJpeg(bitmap, recycle = false))
                            }
                            return
                        }
                        super.processOperator(operator, operands)
                    }
                    val lines = mutableListOf<PdfLine>()
                    val buffer = StringBuilder()
                    var y = 0f
                    var size = 0f
                    var right = 0f
                    var width = 0f
                    var count = 0
                    fun flushLine() {
                        if (buffer.isNotBlank()) lines += PdfLine(expandLigatures(buffer.toString()), y, size, right, width)
                        buffer.clear()
                    }
                    override fun processTextPosition(t: TextPosition) {
                        if (abs(y - t.y) > 2f) flushLine()
                        val value = t.unicode ?: return
                        count += value.length
                        require(count <= 4_000_000 && lines.size < 5000) { tr("Слишком много текста на одной странице PDF.", "Too much text on one PDF page.") }
                        if (buffer.isEmpty()) {
                            y = t.y
                            size = t.xScale
                            width = t.pageWidth
                        } else if (t.x - right > size * .18f && !buffer.last().isWhitespace()) buffer.append(' ')
                        buffer.append(value)
                        right = t.endX
                    }
                    override fun endPage(page: PDPage) {
                        flushLine()
                        this@MyDiaryPdf.page(lines, pictures, badge)
                        badge = null
                        count = 0
                        progress(ImportProgress(tr("Чтение страниц PDF", "Reading PDF pages"), ++completed, pages))
                        pictures.clear()
                        lines.clear()
                    }
                }.getText(doc)
            }
            return result()
        } catch (_: InvalidPasswordException) {
            error(tr("PDF защищён паролем. Выберите PDF без защиты.", "Password-protected PDF. Choose an unprotected file."))
        } catch (_: java.io.IOException) {
            error(tr("Не удалось прочитать PDF. Повторите экспорт из MyDiary.", "Could not read PDF. Export it from MyDiary again."))
        }
    }

    companion object {
        // Embedded fonts may map a pair such as fi to one presentation glyph.
        private fun expandLigatures(text: String) = text.replace(ligatures) {
            java.text.Normalizer.normalize(it.value, java.text.Normalizer.Form.NFKC)
        }
        private val ligatures = Regex("[ﬀ-ﬆ]")
        private val months = listOf("jan янв", "feb фев", "mar мар", "apr апр", "may мая май", "jun июн",
            "jul июл", "aug авг", "sep сен", "oct окт", "nov ноя", "dec дек").map { it.split(' ') }
    }
}
