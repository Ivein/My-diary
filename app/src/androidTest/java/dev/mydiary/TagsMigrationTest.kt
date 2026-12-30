package dev.mydiary

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.mydiary.data.local.*
import dev.mydiary.data.repository.DiaryRepositoryImpl
import dev.mydiary.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TagsMigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private lateinit var session: DiarySession
    private lateinit var repo: DiaryRepositoryImpl
    @Before fun setup() {
        System.loadLibrary("sqlcipher")
        context.deleteDatabase("diary.db")
        val vault = KeyVault(context)
        vault.clearPinMetadata(); vault.failedAttempts = 0; vault.blockedUntil = 0
        session = DiarySession(context, vault); repo = DiaryRepositoryImpl(session)
    }
    @After fun cleanup() = runBlocking { session.lock(); context.deleteDatabase("diary.db"); Unit }

    @Test fun tagsAreEncryptedSearchableFilterableAndIncludedInBackup() = runBlocking {
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        val work = Entry("work", "Первый день", "Без слов из тегов", 2L, Mood.COOL, tags = listOf("работа", "семья"), formatting = listOf(BodyFormat(Ink.BOLD, 0, 3)), pageStyle = PageStyle(PageFont.SCRIPT, PageAlign.RIGHT, 2))
        val home = Entry("home", "Другая страница", "Обычный текст", 1L, Mood.SAD, tags = listOf("работа дома"))
        repo.save(work); repo.save(home)
        Assert.assertEquals(listOf("work"), withTimeout(5000) { repo.observe("#сем", null).first { it.isNotEmpty() } }.map { it.id })
        Assert.assertEquals(listOf("work"), repo.observe("", null, "#РАБОТА").first().map { it.id })
        Assert.assertTrue(repo.observe("", Mood.SAD, "работа").first().isEmpty())
        Assert.assertEquals(listOf("работа", "работа дома", "семья"), repo.observeTags().first())
        val snapshot = session.snapshot()
        repo.save(work.copy(tags = listOf("каникулы")))
        Assert.assertTrue(repo.observe("семья", null).first().isEmpty())
        session.restore(snapshot, "123456".toCharArray())
        session.unlock("123456".toCharArray())
        Assert.assertEquals(work, repo.get("work"))
        Assert.assertEquals(listOf("work"), repo.observe("семья", Mood.COOL).first().map { it.id })
        repo.stage(Entry("draft-tags", "", "Черновик", 3L, Mood.TEARFUL, true, listOf("личное")))
        session.lock(); session.unlock("123456".toCharArray())
        Assert.assertEquals(listOf("личное"), repo.get("draft-tags")?.tags)
        Unit
    }

    @Test fun portableFileRoundTripAndReadableExports() = runBlocking {
        val service = dev.mydiary.data.export.DiaryFiles(context, session)
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        val entry = Entry("transfer", "Дорога домой", "Памятный вечер у реки. ".repeat(700), 1000L,
            tags = listOf("личное"), formatting = listOf(BodyFormat(Ink.ITALIC, 0, 8)))
        repo.save(entry)
        val folder = java.io.File(context.cacheDir, "export-test").apply { mkdirs() }
        try {
            for (format in dev.mydiary.data.export.ExportFormat.entries) {
                service.export(android.net.Uri.fromFile(java.io.File(folder, "test.${format.extension}")), format)
            }
            val md = java.io.File(folder, "test.md").readText()
            Assert.assertTrue(md.contains(entry.body) && md.contains("#личное") && md.contains(entry.title))
            val pdf = java.io.File(folder, "test.pdf")
            android.os.ParcelFileDescriptor.open(pdf, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                android.graphics.pdf.PdfRenderer(fd).use { Assert.assertTrue(it.pageCount > 1) }
            }
            val encrypted = java.io.File(folder, "test.db")
            Assert.assertFalse(encrypted.readBytes().decodeToString().contains(entry.title))
            repo.save(entry.copy(title = "После экспорта"))
            val uri = android.net.Uri.fromFile(encrypted)
            Assert.assertTrue(runCatching { service.restore(uri, "000000".toCharArray()) }.isFailure)
            Assert.assertEquals("После экспорта", repo.get(entry.id)?.title)
            session.lock()
            context.deleteDatabase("diary.db")
            session.vault.clearPinMetadata()
            service.restore(uri, "123456".toCharArray())
            session.unlock("123456".toCharArray())
            Assert.assertEquals(entry, repo.get(entry.id))
        } finally { folder.deleteRecursively() }
        Unit
    }

    @Test fun versionOneDatabaseAndBackupMigrateWithoutLosingEntries() = runBlocking {
        val salt = PinCrypto.newSalt()
        val key = PinCrypto.derive("123456".toCharArray(), salt)
        val raw = PinCrypto.rawPassword(key, salt); key.fill(0)
        val schema = JSONObject(instrumentation.context.assets.open("dev.mydiary.data.local.DiaryDatabase/1.json").bufferedReader().use { it.readText() }).getJSONObject("database")
        val callback = object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                val entities = schema.getJSONArray("entities")
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    db.execSQL(entity.getString("createSql").replace("${'$'}{TABLE_NAME}", entity.getString("tableName")))
                    val triggers = entity.optJSONArray("contentSyncTriggers")
                    if (triggers != null) for (j in 0 until triggers.length()) db.execSQL(triggers.getString(j))
                }
                val setup = schema.getJSONArray("setupQueries")
                for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
                db.execSQL("INSERT INTO entries (id,title,body,createdAt,mood,draft) VALUES (?,?,?,?,?,?)", arrayOf<Any>("legacy", "Старая запись", "Солнечное утро", 1700000000000L, "JOY", 1))
            }
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val helper = SupportOpenHelperFactory(raw).create(SupportSQLiteOpenHelper.Configuration.builder(context).name("diary.db").callback(callback).build())
        helper.writableDatabase; helper.close(); raw.fill(0)
        val v1Backup = session.snapshot()
        session.unlock("123456".toCharArray())
        val migrated = requireNotNull(repo.get("legacy"))
        Assert.assertEquals("Старая запись", migrated.title)
        Assert.assertEquals(1700000000000L, migrated.createdAt)
        Assert.assertEquals(Mood.SMILE, migrated.mood)
        Assert.assertTrue(migrated.draft)
        Assert.assertTrue(migrated.tags.isEmpty())
        Assert.assertEquals(PageStyle(), migrated.pageStyle)
        Assert.assertEquals("legacy", repo.observe("солнеч", null).first().single().id)
        repo.save(migrated.copy(mood = Mood.COOL, tags = listOf("воспоминания")))
        Assert.assertEquals("legacy", repo.observe("воспомин", null).first().single().id)
        session.restore(v1Backup, "123456".toCharArray())
        session.unlock("123456".toCharArray())
        Assert.assertEquals(migrated, repo.get("legacy"))
        Unit
    }
}
