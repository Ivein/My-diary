package dev.mydiary.data.remote

import dev.mydiary.tr

import androidx.room.withTransaction
import dev.mydiary.data.local.*
import dev.mydiary.domain.model.*
import kotlinx.coroutines.*
import org.json.JSONArray
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

/** Manual three-way merge. No database or session lock is held during WebDAV requests. */
internal class DeviceSync(private val session: DiarySession, private val dav: DavStore) {
    companion object {
        private const val GONE = "removed"
        private const val TOMBSTONE = "gone:"
        private val encoder = Base64.getUrlEncoder().withoutPadding()
        fun generate() = encode(ByteArray(32).also { SecureRandom().nextBytes(it) })
        fun encode(bytes: ByteArray): String = encoder.encodeToString(bytes)
        fun parse(code: String): ByteArray {
            val value = code.trim()
            val key = runCatching { Base64.getUrlDecoder().decode(value) }.getOrNull()
            require(key != null && key.size == 32 && encode(key) == value) { tr("Нужен полный код связи из 43 символов", "Enter the full 43-character link code") }
            return key
        }
        private fun digest(bytes: ByteArray) = encode(MessageDigest.getInstance("SHA-256").digest(bytes))
        // Media IDs are immutable. Replacing an attachment assigns a new ID in the layout.
        private fun fingerprint(row: EntryEntity) = digest(JSONArray(listOf(row.title, row.body,
            row.createdAt, row.mood, row.draft, row.tags, row.formatting, row.pageStyle, row.favorite,
            row.deletedAt, row.layout, row.bookId, row.opensOn)).toString().encodeToByteArray())
    }

    private data class Index(val books: Map<String, BookRow>, val pages: Map<String, EntryEntity>)
    private suspend fun EntryDao.index() = Index(syncBooks().associateBy { it.id }, syncPages().associateBy { it.id })

    private suspend fun copyRow(
        source: EntryDao, target: EntryDao, original: EntryEntity, next: EntryEntity,
        before: EntryEntity?, history: Boolean
    ) {
        val media = next.domain().blocks.filter { it.kind.media }.map { it.id }.toSet()
        if (history && before != null && !before.draft) {
            target.addVersion(VersionRow(savedAt = System.currentTimeMillis(), page = before))
            target.trimHistory(next.id)
        }
        target.save(next)
        val existing = target.photoIds(next.id).toSet()
        for (block in existing - media) {
            if (history) target.archive(next.id, block)
            target.deletePhoto(next.id, block)
        }
        for (block in media - existing) {
            val bytes = checkNotNull(source.syncBlob(original.id, block)) { tr("Не найдено вложение. Обмен отменён.", "Missing attachment. Sync canceled.") }
            target.addPhoto(PhotoEntity(next.id, block, bytes))
        }
        if (history) target.trimArchives(next.id)
    }

    suspend fun exchange(secret: ByteArray, create: Boolean): String = withContext(Dispatchers.IO) {
        require(secret.size == 32)
        val local = checkNotNull(session.database.value)
        session.flush()
        val prefix = "sync:" + digest(secret) + ":"
        val file = session.syncFile()
        session.cleanTransfer()
        check(!file.exists())
        try {
            val etag = if (create) null else dav.fetchSync(file)
            val remote = try { session.openTransfer(secret) }
                catch (e: Exception) { throw IllegalStateException(tr("Не удалось открыть файл обмена. Проверьте код и папку WebDAV.", "Could not open sync file. Check the code and WebDAV folder."), e) }
            val start: Index
            val remoteDao = remote.entries()
            val staged = mutableMapOf<String, EntryEntity>()
            val names = mutableMapOf<String, String>()
            val removed = mutableSetOf<String>()
            var conflicts = 0
            var sent = 0
            var received = 0
            var dirty = create
            try {
                start = session.access { db ->
                    check(db === local)
                    val here = db.entries()
                    val original = here.index()
                    val other = remoteDao.index()
                    val baseline = here.syncState(prefix).associate { it.name.removePrefix(prefix) to it.value }
                    val gone = remoteDao.syncState(TOMBSTONE).map { it.name.removePrefix(TOMBSTONE) }.toSet()
                    if (!create) {
                        check(remoteDao.syncState("protocol").singleOrNull()?.value == "1") { tr("Неизвестный формат обмена", "Unknown sync format") }
                        remote.openHelper.writableDatabase.query("PRAGMA integrity_check").use { check(it.moveToFirst() && it.getString(0) == "ok") }
                    }
                    staged.putAll(other.pages)
                    removed.addAll(gone)
                    remote.withTransaction {
                        if (create) remoteDao.preferences(PreferenceRow("protocol", "1"))
                        for (id in original.books.keys + other.books.keys) {
                            val mine = original.books[id]?.name
                            val theirs = other.books[id]?.name
                            val old = baseline["book:$id"]
                            val name = when {
                                mine == null -> requireNotNull(theirs)
                                create || theirs == null || theirs == old -> mine
                                old == null && theirs == "Мои страницы" && id == "main" -> mine
                                else -> theirs
                            }
                            names[id] = name
                            if (theirs == null) remoteDao.addBook(BookRow(id, name, false))
                            else if (theirs != name) remoteDao.rename(id, name)
                            if (theirs != name) dirty = true
                        }
                        suspend fun push(row: EntryEntity, source: EntryEntity = row) {
                            copyRow(here, remoteDao, source, row, staged[row.id], false)
                            staged[row.id] = row
                            if (removed.remove(row.id)) remoteDao.removeMarker(TOMBSTONE + row.id)
                            dirty = true
                            sent++
                        }
                        for (id in original.pages.keys + other.pages.keys) {
                            val mine = original.pages[id]
                            val theirs = other.pages[id]
                            val old = baseline["page:$id"]
                            when {
                                mine == null -> {
                                    // Only a known, unchanged remote row can be purged by a local deletion.
                                    if (theirs != null && old == fingerprint(theirs)) {
                                        remoteDao.removeRemoteRow(id)
                                        remoteDao.preferences(PreferenceRow(TOMBSTONE + id, "1"))
                                        removed.add(id)
                                        staged.remove(id)
                                        dirty = true
                                        sent++
                                    }
                                }
                                theirs == null -> {
                                    if (mine.opensOn != 0L || id !in gone || (mine.deletedAt == null && (old == GONE || old != fingerprint(mine) && old != null))) {
                                        push(mine)
                                    }
                                }
                                mine == theirs || old == fingerprint(mine) -> Unit
                                old == fingerprint(theirs) -> push(mine)
                                else -> {
                                    // Keep both concurrent edits. Stable ID makes retry after an interrupted PUT idempotent.
                                    val copyId = UUID.nameUUIDFromBytes(("conflict:$id:" + fingerprint(mine)).encodeToByteArray()).toString()
                                    val seal = maxOf(mine.opensOn, theirs.opensOn)
                                    if (theirs.opensOn != seal) {
                                        val sealed = theirs.copy(opensOn = seal, deletedAt = null)
                                        remoteDao.save(sealed)
                                        staged[id] = sealed
                                        dirty = true
                                    }
                                    if (copyId !in staged) {
                                        push(mine.copy(id = copyId, opensOn = seal,
                                            deletedAt = if (seal > 0) null else mine.deletedAt,
                                            title = tr("Копия · ", "Copy · ") + mine.title.ifBlank { tr("Без заголовка", "Untitled") }), mine)
                                    }
                                    conflicts++
                                }
                            }
                        }
                    }
                    original
                }
            } finally { remote.close() }
            ensureActive()
            check(session.database.value === local)
            if (dirty) dav.publishSync(file, etag)
            ensureActive()
            val verified = session.openTransfer(secret)
            try {
                session.access { db ->
                    check(db === local)
                    db.withTransaction {
                        val dao = db.entries()
                        check(start == dao.index()) { tr("Дневник изменился во время обмена. Повторите синхронизацию.", "Diary changed during sync. Try again.") }
                        for ((id, name) in names) {
                            if (id !in start.books) dao.addBook(BookRow(id, name, false))
                            else if (name != start.books[id]?.name) dao.rename(id, name)
                        }
                        for ((id, row) in staged) {
                            val before = start.pages[id]
                            if (before == row) continue
                            check(row.bookId in names)
                            copyRow(verified.entries(), dao, row, row, before, true)
                            received++
                        }
                        // Remote purges only move a surviving local copy to trash, never erase it.
                        for (id in removed) {
                            val page = start.pages[id] ?: continue
                            if (page.deletedAt == null && page.opensOn == 0L && id !in staged) {
                                dao.save(page.copy(deletedAt = System.currentTimeMillis()))
                                received++
                            }
                        }
                        val old = dao.syncState(prefix).associate { it.name to it.value }
                        suspend fun remember(name: String, value: String) {
                            if (old[prefix + name] != value) dao.preferences(PreferenceRow(prefix + name, value))
                        }
                        for ((id, name) in names) remember("book:$id", name)
                        for ((id, page) in staged) remember("page:$id", fingerprint(page))
                        for (id in removed) remember("page:$id", GONE)
                    }
                }
            } finally { verified.close() }
            tr("Отправлено: $sent · Получено: $received", "Sent: $sent · Received: $received") +
                if (conflicts > 0) tr(" · Сохранены обе версии для $conflicts записей", " · Both versions kept for $conflicts entries") else ""
        } finally { session.cleanTransfer() }
    }
}
