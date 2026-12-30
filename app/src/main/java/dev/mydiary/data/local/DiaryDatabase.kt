package dev.mydiary.data.local

import dev.mydiary.tr

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import dev.mydiary.domain.model.*

@Entity(tableName = "entries", indices = [
    Index(name = "index_entries_feed", value = ["deletedAt", "bookId", "opensOn", "createdAt", "id", "draft"],
        orders = [Index.Order.ASC, Index.Order.ASC, Index.Order.ASC, Index.Order.DESC, Index.Order.ASC, Index.Order.ASC])
])
data class EntryEntity(
    @PrimaryKey val id: String,
    val title: String, val body: String, val createdAt: Long,
    val mood: String, val draft: Boolean,
    @ColumnInfo(defaultValue = "''") val tags: String = "",
    @ColumnInfo(defaultValue = "''") val formatting: String = "",
    @ColumnInfo(defaultValue = "''") val pageStyle: String = "",
    @ColumnInfo(defaultValue = "0") val favorite: Boolean = false,
    val deletedAt: Long? = null,
    @ColumnInfo(defaultValue = "''") val layout: String = "",
    @ColumnInfo(defaultValue = "'main'") val bookId: String = "main",
    @ColumnInfo(defaultValue = "0") val opensOn: Long = 0
) {
    fun domain(): Entry {
        val (first, blocks) = BlockLayout.decode(body, layout)
        return Entry(id, title, first, createdAt, Mood.fromStored(mood), draft, Tags.decode(tags), BodyFormat.decode(formatting, first.length), PageStyle.decode(pageStyle), favorite, deletedAt, blocks, bookId)
    }
    companion object {
        fun from(e: Entry) = EntryEntity(e.id, e.title, BlockLayout.flatten(e), e.createdAt, e.mood.name, e.draft, Tags.encode(e.tags), BodyFormat.encode(e.formatting), e.pageStyle.encode(), e.favorite, e.deletedAt, BlockLayout.encode(e), e.bookId)
    }
}

@Fts4(contentEntity = EntryEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "entries_fts")
data class EntryFts(val title: String, val body: String, val tags: String)

@Entity(tableName = "photos", primaryKeys = ["entryId", "blockId"],
    foreignKeys = [ForeignKey(entity = EntryEntity::class, parentColumns = ["id"], childColumns = ["entryId"], onDelete = ForeignKey.CASCADE)])
data class PhotoEntity(val entryId: String, val blockId: String, val jpeg: ByteArray)

@Entity(tableName = "versions", indices = [Index("id")],
    foreignKeys = [ForeignKey(entity = EntryEntity::class, parentColumns = ["id"], childColumns = ["id"], onDelete = ForeignKey.CASCADE)])
data class VersionRow(@PrimaryKey(autoGenerate = true) val number: Long = 0, val savedAt: Long, @Embedded val page: EntryEntity)

@Entity(tableName = "archivedPhotos", primaryKeys = ["entryId", "blockId"],
    foreignKeys = [ForeignKey(entity = EntryEntity::class, parentColumns = ["id"], childColumns = ["entryId"], onDelete = ForeignKey.CASCADE)])
data class ArchivedPhoto(val entryId: String, val blockId: String, val jpeg: ByteArray)

@Entity(tableName = "preferences")
data class PreferenceRow(@PrimaryKey val name: String, val value: String)

@Entity(tableName = "notebooks")
data class BookRow(@PrimaryKey val id: String, val name: String, val active: Boolean)

private const val ACTIVE = "bookId = (SELECT id FROM notebooks WHERE active = 1 LIMIT 1)"
private const val VISIBLE = "$ACTIVE AND opensOn = 0 AND deletedAt IS NULL"

private const val SEARCH_SCOPE = "createdAt >= :start AND createdAt < :end AND (:mask = 0 OR " +
    "((:mask & 1) != 0 AND instr(layout, char(10) || 'PHOTO|') > 0) OR " +
    "((:mask & 2) != 0 AND instr(layout, char(10) || 'DRAWING|') > 0) OR " +
    "((:mask & 4) != 0 AND instr(layout, char(10) || 'AUDIO|') > 0))"

@Dao
interface EntryDao {
    // Only the sync transaction needs the complete set, including sealed and trashed pages.
    @Query("SELECT * FROM entries") suspend fun syncPages(): List<EntryEntity>
    @Query("SELECT * FROM notebooks") suspend fun syncBooks(): List<BookRow>
    @Query("SELECT * FROM preferences WHERE instr(name, :prefix) = 1")
    suspend fun syncState(prefix: String): List<PreferenceRow>
    @Query("SELECT jpeg FROM photos WHERE entryId = :id AND blockId = :block")
    suspend fun syncBlob(id: String, block: String): ByteArray?
    @Query("DELETE FROM entries WHERE id = :id") suspend fun removeRemoteRow(id: String)
    @Query("DELETE FROM preferences WHERE name = :name") suspend fun removeMarker(name: String)
    @Query("SELECT id, substr(title,1,160) AS title, substr(body,1,2048) AS body, tags, createdAt FROM entries WHERE $VISIBLE AND draft = 0 AND id != :id ORDER BY createdAt DESC, id LIMIT 365")
    suspend fun neighbours(id: String): List<LocalSample>

    @Query("SELECT * FROM notebooks ORDER BY rowid") fun books(): Flow<List<Notebook>>
    @Query("SELECT id FROM notebooks WHERE active = 1 LIMIT 1") suspend fun currentBook(): String
    @Insert suspend fun addBook(book: BookRow)
    @Query("SELECT name FROM notebooks WHERE id != :id") suspend fun otherNames(id: String): List<String>
    @Query("UPDATE notebooks SET name = :name WHERE id = :id") suspend fun rename(id: String, name: String): Int
    @Query("UPDATE notebooks SET active = (id = :id) WHERE EXISTS(SELECT 1 FROM notebooks WHERE id = :id)")
    suspend fun activate(id: String): Int
    @Query("UPDATE entries SET bookId = :book WHERE id = :id AND $VISIBLE AND EXISTS(SELECT 1 FROM notebooks WHERE id = :book)")
    suspend fun move(id: String, book: String): Int
    @Query("SELECT id, createdAt, opensOn FROM entries WHERE $ACTIVE AND deletedAt IS NULL AND opensOn > 0 ORDER BY opensOn, createdAt")
    fun capsules(): Flow<List<Capsule>>
    @Query("UPDATE entries SET opensOn = :day WHERE id = :id AND $VISIBLE AND draft = 0")
    suspend fun seal(id: String, day: Long): Int
    @Query("UPDATE entries SET opensOn = 0 WHERE id = :id AND $ACTIVE AND opensOn BETWEEN 1 AND :today")
    suspend fun unseal(id: String, today: Long): Int
    @Query("SELECT EXISTS(SELECT 1 FROM entries WHERE id = :id AND NOT ($VISIBLE))")
    suspend fun unavailable(id: String): Boolean

    @Query("SELECT * FROM entries WHERE $VISIBLE ORDER BY createdAt DESC, id LIMIT :limit")
    fun feed(limit: Int): Flow<List<EntryEntity>>

    @Query("SELECT createdAt FROM entries WHERE $VISIBLE AND draft = 0 AND createdAt < :before ORDER BY createdAt DESC, id")
    fun datesBefore(before: Long): Flow<List<Long>>

    @Query("SELECT * FROM entries WHERE $VISIBLE AND draft = 0 AND createdAt >= :start AND createdAt < :end")
    suspend fun importRange(start: Long, end: Long): List<EntryEntity>

    @Query("SELECT * FROM entries WHERE $VISIBLE AND draft = 0 AND createdAt IN (:dates) ORDER BY createdAt DESC, id")
    suspend fun atDates(dates: List<Long>): List<EntryEntity>

    @Query("SELECT COUNT(*) FROM entries WHERE $VISIBLE")
    suspend fun exportCount(): Int

    @Query("SELECT * FROM entries WHERE $VISIBLE AND (createdAt < :time OR (createdAt = :time AND id > :after)) ORDER BY createdAt DESC, id LIMIT 32")
    suspend fun exportBatch(time: Long, after: String): List<EntryEntity>

    @Query("SELECT * FROM entries WHERE $VISIBLE ORDER BY createdAt DESC, id") suspend fun allForExport(): List<EntryEntity>
    @Query("SELECT * FROM entries WHERE $VISIBLE AND $SEARCH_SCOPE AND (:mood IS NULL OR mood = :mood) AND (:tag IS NULL OR instr(char(10) || tags || char(10), char(10) || :tag || char(10)) > 0) ORDER BY createdAt DESC, id")
    fun observe(mood: String?, tag: String?, start: Long, end: Long, mask: Int): Flow<List<EntryEntity>>
    @Query("SELECT entries.* FROM entries JOIN entries_fts ON entries.rowid = entries_fts.rowid WHERE $VISIBLE AND entries_fts MATCH :query AND $SEARCH_SCOPE AND (:mood IS NULL OR entries.mood = :mood) AND (:tag IS NULL OR instr(char(10) || entries.tags || char(10), char(10) || :tag || char(10)) > 0) ORDER BY createdAt DESC, entries.id")
    fun search(query: String, mood: String?, tag: String?, start: Long, end: Long, mask: Int): Flow<List<EntryEntity>>
    @Query("SELECT tags FROM entries WHERE $VISIBLE AND tags != ''") fun tagValues(): Flow<List<String>>
    @Query("SELECT * FROM entries WHERE $VISIBLE AND id = :id") suspend fun get(id: String): EntryEntity?
    @Upsert suspend fun save(entry: EntryEntity)
    @Query("SELECT jpeg FROM photos WHERE entryId = :id AND blockId = :block AND EXISTS (SELECT 1 FROM entries WHERE id = :id AND $VISIBLE)")
    suspend fun photo(id: String, block: String): ByteArray?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addPhoto(photo: PhotoEntity)
    @Query("SELECT blockId FROM photos WHERE entryId = :id")
    suspend fun photoIds(id: String): List<String>
    @Query("DELETE FROM photos WHERE entryId = :id AND blockId = :block")
    suspend fun deletePhoto(id: String, block: String)
    @Query("SELECT * FROM versions WHERE id = :id AND EXISTS (SELECT 1 FROM entries WHERE id = :id AND $VISIBLE) ORDER BY number DESC")
    suspend fun versions(id: String): List<VersionRow>
    @Query("SELECT EXISTS(SELECT 1 FROM versions WHERE id = :id AND mood != 'CALM')")
    suspend fun hadOtherMood(id: String): Boolean
    @Query("SELECT * FROM versions WHERE id = :id AND EXISTS (SELECT 1 FROM entries WHERE id = :id AND $VISIBLE) AND number = :number")
    suspend fun version(id: String, number: Long): VersionRow?
    @Insert suspend fun addVersion(version: VersionRow)
    @Query("DELETE FROM versions WHERE id = :id AND number NOT IN (SELECT number FROM versions WHERE id = :id ORDER BY number DESC LIMIT 20)")
    suspend fun trimHistory(id: String)
    @Query("INSERT OR IGNORE INTO archivedPhotos SELECT * FROM photos WHERE entryId = :id AND blockId = :block")
    suspend fun archive(id: String, block: String)
    @Query("SELECT jpeg FROM archivedPhotos WHERE entryId = :id AND blockId = :block")
    suspend fun archived(id: String, block: String): ByteArray?
    @Query("DELETE FROM archivedPhotos WHERE entryId = :id AND NOT EXISTS (SELECT 1 FROM versions WHERE id = :id AND instr(layout, '|' || archivedPhotos.blockId || '|') > 0)")
    suspend fun trimArchives(id: String)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun preferences(value: PreferenceRow)
    @Query("SELECT EXISTS(SELECT 1 FROM preferences WHERE name = 'missing-time:' || :id AND value = CAST(:stamp AS TEXT))")
    suspend fun missingTime(id: String, stamp: Long): Boolean
    @Query("SELECT value FROM preferences WHERE name = 'appearance'") suspend fun appearance(): String?
    @Query("SELECT count(*) FROM entries WHERE deletedAt IS NULL") suspend fun countActive(): Int

    @Transaction suspend fun revision(id: String, number: Long): Entry {
        val page = requireNotNull(version(id, number)).page.domain()
        return page.copy(blocks = page.blocks.map {
            if (!it.kind.media) it else it.copy(jpeg = requireNotNull(photo(id, it.id) ?: archived(id, it.id)) { tr("Вложение недоступно", "Attachment unavailable") })
        })
    }

    @Transaction suspend fun write(page: Entry, checkpoint: Boolean = true) {
        check(!unavailable(page.id) && page.bookId == currentBook())
        val next = EntryEntity.from(page)
        val before = if (checkpoint) get(page.id) else null
        val changed = before != null && !before.draft && before != next
        if (changed) {
            addVersion(VersionRow(savedAt = System.currentTimeMillis(), page = requireNotNull(before)))
            trimHistory(page.id)
        }
        save(next)
        // Attachments are immutable per block ID. Avoid binding existing blobs on every autosave.
        val existing = photoIds(page.id).toHashSet()
        val retained = mutableSetOf<String>()
        for (block in page.blocks) {
            if (!block.kind.media) continue
            retained.add(block.id)
            if (block.id !in existing) {
                val bytes = block.photoBytes() ?: continue
                addPhoto(PhotoEntity(page.id, block.id, bytes))
                existing.add(block.id)
            }
        }
        for (id in existing) if (id !in retained) {
            archive(page.id, id)
            deletePhoto(page.id, id)
        }
        if (changed || existing.any { it !in retained }) trimArchives(page.id)
    }
    @Transaction suspend fun read(id: String): Entry? {
        val page = get(id)?.domain() ?: return null
        return page.copy(blocks = page.blocks.map {
            if (it.kind.media) it.copy(jpeg = photo(id, it.id)) else it
        })
    }
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertAll(entries: List<EntryEntity>): List<Long>
    @Query("SELECT * FROM entries WHERE $ACTIVE AND deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun trash(): Flow<List<EntryEntity>>
    @Query("UPDATE entries SET favorite = :favorite WHERE id = :id AND $VISIBLE")
    suspend fun favorite(id: String, favorite: Boolean)
    @Query("UPDATE entries SET deletedAt = :time WHERE id = :id AND $VISIBLE")
    suspend fun moveToTrash(id: String, time: Long)
    @Query("UPDATE entries SET deletedAt = NULL WHERE id = :id AND $ACTIVE AND deletedAt IS NOT NULL")
    suspend fun restore(id: String)
    @Query("DELETE FROM entries WHERE id = :id AND $ACTIVE AND deletedAt IS NOT NULL")
    suspend fun purge(id: String)
    @Query("DELETE FROM entries WHERE deletedAt <= :cutoff")
    fun purgeExpired(cutoff: Long)
}

@Database(entities = [EntryEntity::class, EntryFts::class, PhotoEntity::class, VersionRow::class, ArchivedPhoto::class, PreferenceRow::class, BookRow::class], version = 9, exportSchema = true)
abstract class DiaryDatabase : RoomDatabase() {
    abstract fun entries(): EntryDao

    companion object {
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX index_entries_feed ON entries(deletedAt, bookId, opensOn, createdAt DESC, id, draft)")
            }
        }
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE notebooks (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, active INTEGER NOT NULL)")
                for (table in listOf("entries", "versions")) {
                    db.execSQL("ALTER TABLE $table ADD COLUMN bookId TEXT NOT NULL DEFAULT 'main'")
                    db.execSQL("ALTER TABLE $table ADD COLUMN opensOn INTEGER NOT NULL DEFAULT 0")
                }
                db.execSQL(DEFAULT_BOOK)
            }
        }
        const val DEFAULT_BOOK = "INSERT OR IGNORE INTO notebooks (id, name, active) VALUES ('main', 'Мои страницы', 1)"
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE versions (
                    number INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, savedAt INTEGER NOT NULL,
                    id TEXT NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL, createdAt INTEGER NOT NULL,
                    mood TEXT NOT NULL, draft INTEGER NOT NULL, tags TEXT NOT NULL DEFAULT '',
                    formatting TEXT NOT NULL DEFAULT '', pageStyle TEXT NOT NULL DEFAULT '',
                    favorite INTEGER NOT NULL DEFAULT 0, deletedAt INTEGER, layout TEXT NOT NULL DEFAULT '',
                    FOREIGN KEY(id) REFERENCES entries(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
                db.execSQL("CREATE INDEX index_versions_id ON versions(id)")
                db.execSQL("CREATE TABLE archivedPhotos (entryId TEXT NOT NULL, blockId TEXT NOT NULL, jpeg BLOB NOT NULL, PRIMARY KEY(entryId, blockId), FOREIGN KEY(entryId) REFERENCES entries(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE TABLE preferences (name TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL)")
            }
        }
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE entries ADD COLUMN layout TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE TABLE IF NOT EXISTS photos (entryId TEXT NOT NULL, blockId TEXT NOT NULL, jpeg BLOB NOT NULL, PRIMARY KEY(entryId, blockId), FOREIGN KEY(entryId) REFERENCES entries(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            }
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE entries ADD COLUMN favorite INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE entries ADD COLUMN deletedAt INTEGER")
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE entries ADD COLUMN pageStyle TEXT NOT NULL DEFAULT ''")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE entries ADD COLUMN formatting TEXT NOT NULL DEFAULT ''")
            }
        }
        /** No destructive fallback: v1 entries, dates, drafts and encryption survive this migration. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (suffix in listOf("BEFORE_UPDATE", "BEFORE_DELETE", "AFTER_UPDATE", "AFTER_INSERT")) {
                    db.execSQL("DROP TRIGGER IF EXISTS room_fts_content_sync_entries_fts_$suffix")
                }
                db.execSQL("ALTER TABLE entries ADD COLUMN tags TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE entries SET mood = CASE mood WHEN 'JOY' THEN 'SMILE' WHEN 'LOVE' THEN 'SMILE' WHEN 'THOUGHTFUL' THEN 'CALM' WHEN 'TIRED' THEN 'CALM' ELSE mood END")
                db.execSQL("DROP TABLE entries_fts")
                db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `entries_fts` USING FTS4(`title` TEXT NOT NULL, `body` TEXT NOT NULL, `tags` TEXT NOT NULL, tokenize=unicode61, content=`entries`)")
                db.execSQL("INSERT INTO entries_fts(entries_fts) VALUES('rebuild')")
                // Room re-creates synchronization triggers in onPostMigrate using the new schema.
            }
        }
    }
}
