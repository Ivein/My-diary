package dev.mydiary.data.repository

import dev.mydiary.tr
import dev.mydiary.data.local.*
import dev.mydiary.data.importer.updatedTime
import dev.mydiary.domain.model.*
import dev.mydiary.domain.repository.DiaryRepository
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import javax.inject.Inject

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class DiaryRepositoryImpl @Inject constructor(private val session: DiarySession) : DiaryRepository {
    override fun books() = session.database.flatMapLatest { it?.entries()?.books() ?: flowOf(emptyList()) }
    override fun capsules() = session.database.flatMapLatest { it?.entries()?.capsules() ?: flowOf(emptyList()) }
    override suspend fun currentBook() = session.access { it.entries().currentBook() }
    override suspend fun nameBook(id: String?, name: String) {
        val title = name.trim()
        require(title.length in 1..36)
        session.flush()
        session.access { db -> db.withTransaction {
            val dao = db.entries()
            require(dao.otherNames(id.orEmpty()).none { it.equals(title, true) }) { tr("Такой дневник уже есть", "Diary already exists") }
            if (id == null) {
                val key = java.util.UUID.randomUUID().toString()
                dao.addBook(BookRow(key, title, false))
                check(dao.activate(key) > 0)
            } else check(dao.rename(id, title) == 1)
        } }
    }
    override suspend fun switchBook(id: String) {
        session.flush()
        session.access { check(it.entries().activate(id) > 0) }
    }
    override suspend fun move(id: String, book: String) {
        session.flush(id)
        session.access { check(it.entries().move(id, book) == 1) }
    }
    override suspend fun seal(id: String, date: java.time.LocalDate) {
        session.flush(id)
        session.access {
            require(date.isAfter(java.time.LocalDate.now()))
            check(it.entries().seal(id, date.toEpochDay()) == 1)
        }
    }
    override suspend fun unseal(id: String) = session.access {
        check(it.entries().unseal(id, java.time.LocalDate.now().toEpochDay()) == 1)
    }
    override fun stage(entry: Entry) = session.stage(entry)
    override suspend fun flush(finished: String?) { session.flush(finished) }
    override fun observe(query: String, mood: Mood?, tag: String?, scope: SearchScope): Flow<List<Entry>> = session.database.flatMapLatest { db ->
        if (db == null) flowOf(emptyList()) else {
            val selectedTag = tag?.let { Tags.normalize(listOf(it)).firstOrNull() }
            val tokens = Regex("""[\p{L}\p{N}]+""").findAll(query).map { "${it.value}*" }.toList()
            val zone = java.time.ZoneId.systemDefault()
            val source = if (tokens.isEmpty()) db.entries().observe(mood?.name, selectedTag, scope.start(zone), scope.end(zone), scope.mask) else db.entries().search(tokens.joinToString(" AND "), mood?.name, selectedTag, scope.start(zone), scope.end(zone), scope.mask)
            source.map { entries ->
                val pages = entries.map { it.domain() }
                if (query.isBlank() && mood == null && tag == null && !scope.active) session.firstFeedReady(db)
                pages
            }
                .flowOn(Dispatchers.Default)
                .catch { if (session.database.value != db) emit(emptyList()) else throw it }
        }
    }
    override fun feed(limit: Int) = session.database.flatMapLatest { db ->
        if (db == null) flowOf(emptyList()) else db.entries().feed(limit).map { rows ->
            val pages = rows.map { it.domain() }
            session.firstFeedReady(db)
            pages
        }.flowOn(Dispatchers.Default)
            .catch { if (session.database.value != db) emit(emptyList()) else throw it }
    }

    override fun memories(day: java.time.LocalDate, zone: java.time.ZoneId) = session.database.flatMapLatest { db ->
        if (db == null) return@flatMapLatest flowOf(emptyList<Entry>())
        val dao = db.entries()
        val before = day.withDayOfYear(1).atStartOfDay(zone).toInstant().toEpochMilli()
        // Scan only timestamps from the covering index. Resolve civil dates with Android's
        // time zone rules, including DST and leap years, then read just the matching pages.
        dao.datesBefore(before).mapLatest { dates ->
            val matches = dates.filter { time ->
                val local = java.time.Instant.ofEpochMilli(time).atZone(zone)
                local.month == day.month && local.dayOfMonth == day.dayOfMonth
            }.distinct()
            matches.chunked(500).flatMap { dao.atDates(it) }.map { it.domain() }
        }.flowOn(Dispatchers.Default)
            .catch { if (session.database.value != db) emit(emptyList()) else throw it }
    }

    override fun observeTags(): Flow<List<String>> = session.database.flatMapLatest { db ->
        if (db == null) flowOf(emptyList()) else db.entries().tagValues().distinctUntilChanged()
            .map { rows -> rows.flatMap(Tags::decode).distinct().sorted() }
            .flowOn(Dispatchers.Default)
            .catch { if (session.database.value != db) emit(emptyList()) else throw it }
    }
    override suspend fun photo(entryId: String, blockId: String) =
        session.access { it.entries().photo(entryId, blockId) }
    // Reading needs the layout and text only. Editing still loads the complete attachment set.
    override suspend fun readPage(id: String) = session.staged(id) ?: session.access { it.entries().get(id)?.domain() }
    override suspend fun get(id: String) = session.staged(id) ?: session.access { it.entries().read(id) }
    override suspend fun save(entry: Entry) = session.access { db -> db.entries().write(entry); session.clearStaged(entry.id) }
    override fun trash() = session.database.flatMapLatest { db ->
        if (db == null) flowOf(emptyList()) else db.entries().trash().map { rows -> rows.map { it.domain() } }
            .flowOn(Dispatchers.Default)
            .catch { if (session.database.value != db) emit(emptyList()) else throw it }
    }
    override suspend fun history(id: String) = session.access { db ->
        db.entries().versions(id).map { Revision(it.number, it.savedAt, it.page.domain()) }
    }
    override suspend fun revision(id: String, number: Long) = session.access { it.entries().revision(id, number) }
    override suspend fun revert(id: String, number: Long) = session.access { db ->
        val dao = db.entries()
        val current = requireNotNull(dao.get(id))
        val restored = dao.revision(id, number).copy(favorite = current.favorite, bookId = current.bookId)
        dao.write(restored)
        session.clearStaged(id)
        restored
    }
    override suspend fun favorite(id: String, favorite: Boolean) = session.access { it.entries().favorite(id, favorite) }
    override suspend fun restore(id: String) = session.access { it.entries().restore(id) }
    override suspend fun purge(id: String) = session.access { it.entries().purge(id) }
    override suspend fun delete(id: String) = session.access { db ->
        db.entries().moveToTrash(id, System.currentTimeMillis())
        session.clearStaged(id)
    }
    override suspend fun importEntries(entries: List<Entry>, progress: (Int, Int) -> Unit): Int {
        return session.importAccess { db -> db.withTransaction {
            val dao = db.entries()
            val book = dao.currentBook()
            var count = 0
            entries.forEachIndexed { index, entry ->
                progress(index, entries.size)
                val photos = entry.blocks.filter { it.kind == BlockKind.PHOTO && (it.jpeg != null || it.stagedPhoto != null) }
                val inserted = dao.insertAll(listOf(EntryEntity.from(entry).copy(bookId = book))).single()
                if (inserted != -1L) {
                    count++
                    if (entry.timeUnknown) dao.preferences(PreferenceRow("missing-time:${entry.id}", entry.createdAt.toString()))
                    else dao.removeMarker("missing-time:${entry.id}")
                    photos.forEach { dao.addPhoto(PhotoEntity(entry.id, it.id, requireNotNull(it.photoBytes()))) }
                } else {
                    // Re-read at commit time to preserve edits, attachments and metadata.
                    val current = dao.get(entry.id)?.domain() ?: return@forEachIndexed
                    val ids = current.blocks.mapTo(hashSetOf()) { it.id }
                    val missing = photos.filterNot { it.id in ids }
                    val mood = if (current.mood == Mood.CALM && entry.mood != Mood.CALM &&
                        !dao.hadOtherMood(current.id)) entry.mood else current.mood
                    val tags = Tags.normalize(current.tags + entry.tags)
                    val unknown = dao.missingTime(current.id, current.createdAt)
                    val time = current.copy(timeUnknown = unknown).updatedTime(entry, java.time.ZoneId.systemDefault())
                    val resolved = unknown && !entry.timeUnknown && time == entry.createdAt
                    if (resolved) dao.removeMarker("missing-time:${current.id}")
                    if (resolved || missing.isNotEmpty() || mood != current.mood || tags != current.tags || time != current.createdAt) {
                        dao.write(current.copy(blocks = current.blocks + missing, mood = mood, tags = tags, createdAt = time))
                        count++
                    }
                }
            }
            progress(entries.size, entries.size)
            count
        } }
    }
}
