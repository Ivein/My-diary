package dev.mydiary.data.repository

import dev.mydiary.tr
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.mydiary.data.importer.*
import dev.mydiary.domain.model.BlockKind
import dev.mydiary.domain.model.Entry
import dev.mydiary.domain.model.Tags
import java.time.*
import dev.mydiary.domain.model.ImportPreview
import dev.mydiary.domain.model.ImportProgress
import kotlinx.coroutines.ensureActive
import dev.mydiary.domain.model.Mood
import dev.mydiary.domain.repository.ImportRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
class ImportRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val session: dev.mydiary.data.local.DiarySession
) : ImportRepository {
    private fun read(uri: Uri, storage: ImportPhotos, progress: (ImportProgress) -> Unit): ImportPreview {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }.orEmpty()
        val stream = resolver.openInputStream(uri) ?: error(tr("Не удалось открыть выбранный файл", "Could not open selected file"))
        return stream.buffered().use { input ->
            input.mark(8)
            val signature = ByteArray(5)
            for (i in signature.indices) { val b = input.read(); if (b < 0) break; signature[i] = b.toByte() }
            input.reset()
            when {
                name.endsWith(".pdf", true) || signature.contentEquals("%PDF-".toByteArray()) -> {
                    com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(context)
                    MyDiaryPdf().parse(input, context.cacheDir, storage, progress)
                }
                name.endsWith(".bkp", true) -> MyDiaryParser().parse(input.readBytesBounded(MyDiaryParser.MAX_BYTES), name, System.currentTimeMillis())
                else -> MyDiaryParser().parseText(input, System.currentTimeMillis(), progress = progress)
            }
        }
    }

    override suspend fun preview(documents: List<String>, progress: (ImportProgress) -> Unit): ImportPreview = withContext(Dispatchers.IO) {
        val storage = ImportPhotos(context.cacheDir)
        var retain = false
        try {
            require(documents.size in 1..2) { tr("Выберите один PDF и один TXT за одинаковый период.", "Choose a PDF and TXT covering the same dates.") }
            val zone = ZoneId.systemDefault()
            val sources = documents.mapIndexed { index, uri ->
                progress(ImportProgress(tr("Открываем файл ${index + 1} из ${documents.size}", "Opening file ${index + 1} of ${documents.size}")))
                read(Uri.parse(uri), storage) { update ->
                    coroutineContext.ensureActive()
                    progress(update)
                }
            }
            progress(ImportProgress(tr("Сопоставление записей", "Matching entries")))
            val source = if (sources.size == 1) sources.first() else {
                require(sources.count { it.pdf } == 1) { tr("Для объединения нужны PDF и TXT.", "Choose both PDF and TXT to merge.") }
                combineExports(sources.first { it.pdf }, sources.first { !it.pdf }, zone)
            }
            val pending = mutableListOf<Entry>()
            val fixedMoods = mutableSetOf<String>()
            val review = mutableSetOf<String>()
            val origins = mutableMapOf<String, String>()
            var updates = 0
            session.importAccess { db ->
                val dao = db.entries()
                val days = source.entries.map { it.local(zone).toLocalDate() }.distinct()
                val existing = dao.importRange(days.min().atStartOfDay(zone).toInstant().toEpochMilli(),
                    days.max().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()).map { it.domain() }
                val byId = existing.associateBy { it.id }
                val byText = existing.groupBy { it.transferKey(zone) }
                val book = dao.currentBook()
                val taken = mutableSetOf<String>()
                for ((index, original) in source.entries.withIndex()) {
                    if (index % 16 == 0) progress(ImportProgress(tr("Проверка совпадений", "Checking matches"), index, source.entries.size))
                    val id = if (book == "main") original.id else
                        java.util.UUID.nameUUIDFromBytes("$book:${original.id}".toByteArray()).toString()
                    val entry = original.copy(id = id, bookId = book)
                    val origin = source.sources[original.id] ?: if (source.pdf) "PDF" else tr("Текст", "Text")
                    val candidates = byText[entry.transferKey(zone)].orEmpty()
                    val photos = entry.blocks.map { it.id }
                    val compatible = candidates.filter { candidate ->
                        val stored = candidate.blocks.filter { it.kind == BlockKind.PHOTO }
                        entry.compatibleNumbering(candidate) &&
                            (photos.isEmpty() || stored.isEmpty() || stored.map { it.id } == photos)
                    }
                    val direct = byId[id]
                    val candidate = direct ?: compatible.singleOrNull { it.createdAt == entry.createdAt }
                        ?: compatible.singleOrNull()?.takeIf {
                            entry.timeUnknown || dao.missingTime(it.id, it.createdAt)
                        }
                    val ambiguous = original.id in source.reviewIds || (candidates.size > 1 && direct == null)
                    if (candidate == null || !taken.add(candidate.id)) {
                        if (ambiguous || candidate != null || candidates.isNotEmpty() && compatible.isEmpty())
                            review.add(id)
                        origins[id] = origin
                        pending += entry
                        continue
                    }
                    val match = candidate.copy(timeUnknown = dao.missingTime(candidate.id, candidate.createdAt))
                    val ids = match.blocks.mapTo(hashSetOf()) { it.id }
                    val missing = entry.blocks.filterNot { it.id in ids }
                    val keep = match.mood != Mood.CALM || dao.hadOtherMood(match.id)
                    val mood = if (keep) match.mood else entry.mood
                    val tags = Tags.normalize(match.tags + entry.tags)
                    val time = match.updatedTime(entry, zone)
                    val resolved = match.timeUnknown && !entry.timeUnknown && time == entry.createdAt
                    if (resolved || missing.isNotEmpty() || mood != match.mood || tags != match.tags || time != match.createdAt) {
                        if (ambiguous) review.add(match.id)
                        if (keep) fixedMoods += match.id
                        origins[match.id] = origin
                        pending += match.copy(blocks = missing, mood = mood, tags = tags, createdAt = time,
                            timeUnknown = match.timeUnknown && !resolved, moodUnknown = !keep && entry.moodUnknown)
                        updates++
                    }
                }
                Unit
            }
            val skipped = source.entries.size - pending.size
            val result = source.copy(staging = storage, entries = pending, sources = origins, reviewIds = review, fixedMoods = fixedMoods, warnings = buildList {
                add(tr("Новых: ${pending.size - updates} · Обновлений: $updates · Уже в дневнике: $skipped", "New: ${pending.size - updates} · Updates: $updates · Already in diary: $skipped"))
                if (pending.any { it.timeUnknown })
                    add(tr("Нажмите на дату, чтобы указать пропущенное время.", "Tap a date to enter the missing time."))
                if (review.isNotEmpty() && source.reviewIds.isEmpty()) add(tr("В дневнике есть похожие записи. Проверьте неотмеченные строки.", "Similar entries found. Review unchecked rows."))
                addAll(source.warnings)
            })
            retain = pending.any { entry -> entry.blocks.any { it.stagedPhoto != null } }
            result
        } catch (e: java.io.IOException) {
            throw IllegalArgumentException(tr("Не удалось прочитать файл. Проверьте экспорт и свободное место.", "Could not read file. Check your export and available space."), e)
        } finally {
            if (!retain) storage.close()
        }
    }
}
