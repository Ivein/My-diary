package dev.mydiary
import dev.mydiary.data.remote.*
import androidx.room.withTransaction
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.mydiary.data.local.*
import dev.mydiary.data.repository.DiaryRepositoryImpl
import dev.mydiary.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class EncryptedDiaryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var session: DiarySession
    private lateinit var repo: DiaryRepositoryImpl
    @Before fun setup() = runBlocking {
        System.loadLibrary("sqlcipher")
        context.deleteDatabase("diary.db")
        val vault = KeyVault(context); vault.removeBackupKey(); vault.clearPinMetadata(); vault.failedAttempts = 0; vault.blockedUntil = 0
        session = DiarySession(context, vault); repo = DiaryRepositoryImpl(session)
    }
    @After fun clean() = runBlocking { session.lock(); context.deleteDatabase("diary.db"); Unit }
    // Optional private PDF and independent pdftotext -layout output stay off source control.
    @Test fun pdfWithHeartsRoundTrip() = runBlocking {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("heartsPdf") == "true")
        val file = File(context.cacheDir, "hearts.pdf")
        val reference = File(context.cacheDir, "hearts.txt")
        try {
            session.unlock("123456".toCharArray(), "123456".toCharArray())
            val importer = dev.mydiary.data.repository.ImportRepositoryImpl(context, session)
            val uri = android.net.Uri.fromFile(file).toString()
            val pages = reference.readText().split(12.toChar())
            val originals = listOf(pages[0], pages[1], pages[2] + pages[3], pages[4])
            val entries = importer.preview(uri).entries
            Assert.assertEquals(4, entries.size)
            Assert.assertEquals(listOf(Mood.NEUTRAL, Mood.AFFECTION, Mood.NEUTRAL, Mood.NEUTRAL), entries.map { it.mood })
            Assert.assertEquals(listOf(2, 0, 0, 0), entries.map { it.blocks.size })
            Assert.assertEquals(4, repo.importEntries(entries))
            entries.forEachIndexed { index, entry ->
                val saved = requireNotNull(repo.get(entry.id))
                val lines = originals[index].lines().map { it.trim() }.filter { it.isNotEmpty() }
                val day = java.time.Instant.ofEpochMilli(saved.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                check(day.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH)) == lines.first())
                check(saved.title == lines[1])
                val content = lines.drop(2)
                val text = content.filterNot { it.startsWith("#") }.joinToString("")
                check(saved.body.filterNot { it.isWhitespace() } == text.filterNot { it.isWhitespace() }) { "Body mismatch at index $index" }
                check(saved.tags == Tags.normalize(content.filter { it.startsWith("#") }.map { it.drop(1).trim() }))
                check(saved.mood == entry.mood && saved.blocks.size == entry.blocks.size)
            }
            check(importer.preview(uri).entries.isEmpty())
        } finally {
            file.delete()
            reference.delete()
        }
    }

    @Test fun cancelledRestoreKeepsDiaryOpen() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val resume = java.util.concurrent.CountDownLatch(1)
        val pausing = object : android.content.ContextWrapper(context) {
            override fun getDatabasePath(name: String): File {
                if (name == "restore-check.db") {
                    started.complete(Unit)
                    check(resume.await(10, java.util.concurrent.TimeUnit.SECONDS))
                }
                return super.getDatabasePath(name)
            }
        }
        session = DiarySession(pausing, session.vault)
        repo = DiaryRepositoryImpl(session)
        session.unlock("4321".toCharArray(), "4321".toCharArray())
        val backup = session.snapshot()
        repo.save(Entry("recent", "После копии", "Текст", 1234))
        val task = launch { session.restore(backup, "4321".toCharArray()) }
        try {
            withTimeout(10_000) { started.await() }
            task.cancel()
        } finally { resume.countDown() }
        task.join()
        check(repo.get("recent")?.body == "Текст")
    }

    @Test fun insufficientSpaceKeepsDiaryOpen() = runBlocking {
        val lowSpace = object : android.content.ContextWrapper(context) {
            override fun getDatabasePath(name: String): File {
                val actual = super.getDatabasePath(name)
                if (name != "restore-check.db") return actual
                return object : File(actual.path) {
                    override fun getParentFile() = object : File(actual.parent!!) {
                        override fun getUsableSpace() = 0L
                    }
                }
            }
        }
        session = DiarySession(lowSpace, session.vault)
        repo = DiaryRepositoryImpl(session)
        session.unlock("4321".toCharArray(), "4321".toCharArray())
        val backup = session.snapshot()
        repo.save(Entry("recent", "После копии", "Текст", 1234))
        val failure = runCatching { session.restore(backup, "4321".toCharArray()) }.exceptionOrNull()
        check(failure is BackupException && failure.issue == BackupFailure.SPACE)
        check(repo.get("recent")?.body == "Текст")
    }

    @Test fun multiYearExportAfterLock() = runBlocking {
        val files = dev.mydiary.data.export.DiaryFiles(context, session)
        val image = android.graphics.Bitmap.createBitmap(120, 90, android.graphics.Bitmap.Config.ARGB_8888)
        image.eraseColor(android.graphics.Color.BLUE)
        val jpeg = java.io.ByteArrayOutputStream().apply {
            image.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, this)
        }.toByteArray()
        image.recycle()
        session.unlock("4321".toCharArray(), "4321".toCharArray())
        val count = 1300
        val entries = List(count) { i ->
            val photos = if (i % 10 == 0) listOf(Block(BlockKind.PHOTO, jpeg = jpeg)) else emptyList()
            Entry("page-$i", "Страница №$i", "Сегодня идёт снег. ".repeat(12),
                1700000000000L - (i / 2 * 2) * 86400000L, blocks = photos)
        }
        check(repo.importEntries(entries) == count)
        for (format in listOf(dev.mydiary.data.export.ExportFormat.MARKDOWN, dev.mydiary.data.export.ExportFormat.PDF)) {
            val target = File(context.cacheDir, "long-export.${format.extension}")
            try {
                var last = -1
                files.export(android.net.Uri.fromFile(target), format) { done, total ->
                    check(total == count && done == last + 1)
                    if (done == 5) session.lock()
                    last = done
                }
                check(last == count && session.database.value == null)
                check(context.databaseList().none { it.startsWith("export-") })
                if (format.extension == "md") {
                    val text = target.readText()
                    check(text.lines().count { it.startsWith("## Страница") } == count)
                    check(text.lines().count { it.contains("data:image/jpeg") } == 130)
                } else {
                    android.os.ParcelFileDescriptor.open(target, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                        android.graphics.pdf.PdfRenderer(fd).use { pdf ->
                            check(pdf.pageCount > 100)
                            pdf.openPage(pdf.pageCount - 1).use { page ->
                                check(page.width == 595)
                            }
                        }
                    }
                    com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(context)
                    com.tom_roush.pdfbox.pdmodel.PDDocument.load(target).use { pdf ->
                        val text = com.tom_roush.pdfbox.text.PDFTextStripper().getText(pdf)
                        check(text.contains("Страница №1299"))
                    }
                }
                session.unlock("4321".toCharArray())
            } finally { target.delete() }
        }
    }

    @Test fun portablePhotoAndDraft() = runBlocking {
        val transport = File(context.filesDir, "portable-test.db")
        val mode = InstrumentationRegistry.getArguments().getString("portable")
        val image = android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888)
        image.eraseColor(android.graphics.Color.BLUE)
        val jpeg = java.io.ByteArrayOutputStream().apply {
            image.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, this)
        }.toByteArray()
        image.recycle()
        if (mode != "receive") {
            session.unlock("123456".toCharArray(), "123456".toCharArray())
            repo.save(Entry("photo", "Вечер", "Текст", 1234, Mood.SMILE, tags = listOf("дом"),
                blocks = listOf(Block(BlockKind.PHOTO, jpeg = jpeg))))
            session.stage(Entry("pending", "", "Черновик", 4321, draft = true))
            session.snapshot().also { it.copyTo(transport, true); it.delete() }
            session.lock()
            if (mode == "send") return@runBlocking
            context.deleteDatabase("diary.db")
            session.vault.clearPinMetadata()
        }
        session.unlock("4321".toCharArray(), "4321".toCharArray())
        repo.save(Entry("old", "До", "Сохранено", 999))
        val files = dev.mydiary.data.export.DiaryFiles(context, session)
        val uri = android.net.Uri.fromFile(transport)
        check(runCatching { files.restore(uri, "4321".toCharArray()) }.isFailure)
        check(repo.get("old")?.body == "Сохранено")
        files.restore(uri, "123456".toCharArray(), true)
        check(repo.get("old")?.body == "Сохранено")
        files.restore(uri, "123456".toCharArray())
        session.unlock("123456".toCharArray())
        val restored = requireNotNull(repo.get("photo"))
        check(restored.tags == listOf("дом") && restored.mood == Mood.SMILE)
        Assert.assertArrayEquals(jpeg, restored.blocks.single().jpeg)
        check(repo.get("pending")?.let { it.draft && it.body == "Черновик" } == true)
        transport.delete()
        Unit
    }

    @Test fun importTimeSurvivesRestart() = runBlocking {
        session.unlock("4321".toCharArray(), "4321".toCharArray())
        val importer = dev.mydiary.data.repository.ImportRepositoryImpl(context, session)
        val file = File(context.cacheDir, "midnight.txt")
        suspend fun preview(time: String) : ImportPreview {
            file.writeText("2026/12/16$time\n\nНазвание\nТекст\n${"-".repeat(45)}")
            return importer.preview(android.net.Uri.fromFile(file).toString())
        }
        try {
            val source = preview("").entries.single()
            check(source.timeUnknown)
            check(repo.importEntries(listOf(source)) == 1)
            session.lock()
            session.unlock("4321".toCharArray())
            val update = preview(" 00:00").entries.single()
            check(!update.timeUnknown && update.id == source.id)
            check(repo.importEntries(listOf(update)) == 1)
            check(preview(" 00:00").entries.isEmpty())
            check(preview(" 11:30").entries.single().id != source.id)
            check(repo.get(source.id)?.createdAt == source.createdAt)
        } finally { file.delete() }
        Unit
    }

    @Test fun transferPair() = runBlocking {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("transferPair") == "true")
        val files = listOf("pair.txt", "pair.pdf").map { File(context.cacheDir, it) }
        try {
            session.unlock("123456".toCharArray(), "123456".toCharArray())
            val importer = dev.mydiary.data.repository.ImportRepositoryImpl(context, session)
            val urls = files.map { android.net.Uri.fromFile(it).toString() }
            val text = importer.preview(urls.first()).entries
            val pair = importer.preview(urls).entries
            check(pair.size == 4 && pair.map { it.body } == text.map { it.body })
            check(pair.map { it.createdAt } == text.map { it.createdAt })
            check(pair.map { it.mood } == listOf(Mood.NEUTRAL, Mood.AFFECTION, Mood.NEUTRAL, Mood.NEUTRAL))
            check(pair.first().tags.size == 1 && pair.first().blocks.size == 2)
            check(repo.importEntries(text) == 4)
            val updates = importer.preview(urls.reversed()).entries
            check(repo.importEntries(updates) == 4)
            text.forEachIndexed { i, original ->
                val stored = requireNotNull(repo.get(original.id))
                check(stored.mood == pair[i].mood && stored.tags == pair[i].tags)
                check(stored.blocks.size == pair[i].blocks.size)
            }
            check(importer.preview(urls).entries.isEmpty())
            check(importer.preview(urls.last()).entries.isEmpty())
        } finally {
            files.forEach { it.delete() }
        }
    }

    @Test fun patternAndLockout() = runBlocking {
        val pin = "012345"
        session.unlock(pin.toCharArray(), pin.toCharArray())
        repo.save(Entry("note", "Test", "Body", 1000))
        check(runCatching { session.configurePattern("0000".toCharArray(), "01258") }.isFailure)
        check(!session.vault.hasPattern())
        session.configurePattern(pin.toCharArray(), "01258")
        session.lock()
        session.unlockPattern("01258")
        check(repo.get("note")?.body == "Body")
        session.lock()
        repeat(4) {
            check(runCatching { session.unlockPattern("01254") }.isFailure)
        }
        check(session.vault.failedAttempts == 4)
        check(runCatching { session.unlock("0000".toCharArray(), null) }.isFailure)
        check(KeyVault(context).remainingMs() in 1..30000)
        check(runCatching { session.unlockPattern("01258") }.isFailure)
        check(runCatching { session.unlock(pin.toCharArray(), null) }.isFailure)
        check(session.database.value == null && session.vault.failedAttempts == 5)
        delay(session.vault.remainingMs() + 50)
        session.unlock(pin.toCharArray(), null)
        check(session.vault.failedAttempts == 0)
        session.configurePattern(pin.toCharArray(), null)
        session.lock()
        check(runCatching { session.unlockPattern("01258") }.isFailure)
        session.unlock(pin.toCharArray(), null)
        check(repo.get("note")?.body == "Body")
    }

    @Test fun largeImportWithLockAndStagedPhotos() = runBlocking {
        val pages = if (InstrumentationRegistry.getArguments().getString("rcLoad") == "true") 3000 else 2001
        session.unlock("4321".toCharArray(), "4321".toCharArray())
        val file = File(context.cacheDir, "large.pdf")
        val text = File(context.cacheDir, "large.txt")
        try {
            val doc = android.graphics.pdf.PdfDocument()
            val bitmap = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
            val paint = android.graphics.Paint()
            val dateFormat = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH)
            try {
                text.bufferedWriter().use { writer ->
                    repeat(pages) { i ->
                        val date = java.time.LocalDate.of(2026, 1, 1).minusDays(i.toLong())
                        val page = doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 841, i + 1).create())
                        paint.textSize = 22f
                        page.canvas.drawText(date.format(dateFormat), 60f, 72f, paint)
                        paint.textSize = 16f
                        page.canvas.drawText("Day $i", 60f, 128f, paint)
                        paint.textSize = 10f
                        page.canvas.drawText("Snow", 60f, 158f, paint)
                        page.canvas.drawText("1. Walk", 60f, 173f, paint)
                        page.canvas.drawText("2. Coffee", 60f, 188f, paint)
                        if (i % 3 == 0) {
                            bitmap.eraseColor(android.graphics.Color.rgb(i % 255, 80, 160))
                            page.canvas.drawBitmap(bitmap, null, android.graphics.Rect(60, 200, 124, 264), null)
                        }
                        doc.finishPage(page)
                        writer.appendLine(date.toString().replace('-', '/') + " 10:25")
                        writer.appendLine().appendLine("Day $i").appendLine("Snow").appendLine("Walk").appendLine("\u200BCoffee").appendLine("-".repeat(45))
                    }
                }
                file.outputStream().use { doc.writeTo(it) }
            } finally { doc.close(); bitmap.recycle() }
            val importer = dev.mydiary.data.repository.ImportRepositoryImpl(context, session)
            val urls = listOf(file, text).map { android.net.Uri.fromFile(it).toString() }
            val reached = CompletableDeferred<Unit>()
            val resume = java.util.concurrent.CountDownLatch(1)
            val stages = mutableSetOf<String>()
            val job = async {
                importer.preview(urls) { event ->
                    stages += event.stage
                    if (event.total == pages && event.done == 5) {
                        reached.complete(Unit)
                        check(resume.await(30, java.util.concurrent.TimeUnit.SECONDS))
                    }
                }
            }
            try {
                withTimeout(90000) { reached.await() }
                session.lock()
            } finally { resume.countDown() }
            session.unlock("4321".toCharArray())
            job.await().use { preview ->
                check(preview.entries.size == pages)
                check(preview.entries.all { "2. Coffee" in it.body })
                check(preview.entries.sumOf { it.blocks.size } == (pages + 2) / 3)
                check(preview.entries.none { it.timeUnknown })
                check(stages.contains("Чтение страниц PDF") && stages.contains("Чтение TXT"))
                check(preview.entries.first().blocks.single().jpeg == null)
                var last = 0
                check(repo.importEntries(preview.entries) { done, _ -> last = done } == pages)
                check(last == pages)
                check(repo.get(preview.entries[pages - 3].id)?.blocks?.single()?.jpeg != null)
            }
            importer.preview(urls).use { check(it.entries.isEmpty()) }
            importer.preview(listOf(urls.last())).use { check(it.entries.isEmpty()) }
        } finally { file.delete(); text.delete() }
        Unit
    }

    @Test fun pdfPhotosRoundTrip() = runBlocking {
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        val file = File(context.cacheDir, "sample-import.pdf")
        // An optional private fixture can be streamed to an isolated test device.
        val fixture = InstrumentationRegistry.getArguments().getString("samplePdf") == "true"
        try {
            if (!fixture) {
                val doc = android.graphics.pdf.PdfDocument()
                try {
                val paint = android.graphics.Paint()
                    fun page(n: Int, date: String?, photo: Boolean) {
                        val sheet = doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 841, n).create())
                        if (date != null) {
                            paint.textSize = 22f
                            sheet.canvas.drawText(date, 60f, 72f, paint)
                            paint.textSize = 16f
                            sheet.canvas.drawText("Winter", 60f, 128f, paint)
                            paint.textSize = 10f
                            sheet.canvas.drawText("Snow", 60f, 158f, paint)
                        }
                        val bitmap = android.graphics.Bitmap.createBitmap(180, 130, android.graphics.Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(android.graphics.Color.BLUE)
                        val bounds = if (photo) android.graphics.Rect(60, 200, 240, 330) else android.graphics.Rect(510, 52, 530, 72)
                        sheet.canvas.drawBitmap(bitmap, null, bounds, null)
                        doc.finishPage(sheet)
                    }
                    page(1, "17 Dec 2026", false)
                    page(2, null, true)
                    page(3, "16 Dec 2026", false)
                    file.outputStream().use { doc.writeTo(it) }
                } finally { doc.close() }
            }
            val importer = dev.mydiary.data.repository.ImportRepositoryImpl(context, session)
            val uri = android.net.Uri.fromFile(file).toString()
            val preview = importer.preview(uri)
            val first = preview.entries.first()
            if (fixture) {
                check(preview.entries.map { it.mood } == List(4) { Mood.NEUTRAL } + Mood.SMILE)
            } else check(preview.entries.all { it.mood == Mood.CALM })
            check(preview.entries.size == if (fixture) 5 else 2)
            check(first.blocks.size == if (fixture) 2 else 1)
            check(preview.entries.drop(1).all { it.blocks.isEmpty() })
            val expected = if (fixture) listOf(270 to 585, 675 to 506) else listOf(180 to 130)
            check(repo.importEntries(preview.entries) == preview.entries.size)
            val saved = requireNotNull(repo.get(first.id))
            saved.blocks.forEachIndexed { i, block ->
                val data = requireNotNull(block.jpeg)
                val bitmap = requireNotNull(android.graphics.BitmapFactory.decodeByteArray(data, 0, data.size))
                check((bitmap.width to bitmap.height) == expected[i])
                bitmap.recycle()
            }
            check(importer.preview(uri).entries.isEmpty())
            if (fixture) {
                // Simulate the old PDF importer: same IDs and photos, default moods.
                for (entry in preview.entries) {
                    repo.delete(entry.id)
                    repo.purge(entry.id)
                }
                check(repo.importEntries(preview.entries.map { it.copy(mood = Mood.CALM) }) == 5)
                val moods = importer.preview(uri)
                check(moods.entries.size == 5 && moods.entries.all { it.blocks.isEmpty() })
                check(repo.importEntries(moods.entries) == 5)
                check(repo.get(first.id)?.mood == Mood.NEUTRAL)
                check(repo.get(first.id)?.blocks?.size == 2)
                check(repo.get(preview.entries.last().id)?.mood == Mood.SMILE)
                check(importer.preview(uri).entries.isEmpty())
                repo.save(requireNotNull(repo.get(first.id)).copy(mood = Mood.SAD))
                check(importer.preview(uri).entries.isEmpty())
            }
            repo.delete(first.id)
            repo.purge(first.id)
            val old = first.copy(id = "txt", favorite = true, blocks = emptyList())
            repo.save(old)
            val update = importer.preview(uri)
            check(update.entries.single().id == old.id)
            check(repo.importEntries(update.entries) == 1)
            check(repo.importEntries(update.entries) == 0)
            val merged = requireNotNull(repo.get(old.id))
            check(merged.favorite && merged.body == old.body && merged.blocks.size == expected.size)
            check(importer.preview(uri).entries.isEmpty())
        } finally { file.delete() }
        Unit
    }

    @Test fun interruptedInstallReturnsToOriginal() = runBlocking {
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        repo.save(Entry("original", "Original", "Before crash", 1000L))
        session.lock()
        val live = context.getDatabasePath("diary.db")
        for (swapped in listOf(false, true)) {
            val journal = RestoreJournal(live)
            session.vault.clearPinMetadata()
            journal.prepare()
            if (swapped) journal.install(context.getDatabasePath("restore-check.db").apply { writeBytes(ByteArray(4096)) })
            session = DiarySession(context, KeyVault(context))
            repo = DiaryRepositoryImpl(session)
            session.unlock("123456".toCharArray())
            check(repo.get("original")?.body == "Before crash")
            session.lock()
        }
    }

    @Test fun missingBackupKeyRequiresPin() = runBlocking {
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        session.configureBackups(charArrayOf(), "first passphrase".toCharArray())
        val first = session.snapshot()
        session.vault.dropBackupAlias()
        check(session.vault.backupKeyLost())
        check(runCatching { session.snapshot() }.isFailure)
        check(runCatching { session.repairBackupKey("111111".toCharArray(), "new passphrase".toCharArray()) }.isFailure)
        check(session.vault.backupKeyLost())
        session.repairBackupKey("123456".toCharArray(), "new passphrase".toCharArray())
        check(!session.vault.backupKeyLost())
        check(session.verify(first, "123456".toCharArray(), "first passphrase".toCharArray()) == 0)
        check(session.verify(session.snapshot(), "123456".toCharArray(), "new passphrase".toCharArray()) == 0)
    }

    @Test fun backupProgressAndCancellation() = runBlocking {
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        session.configureBackups(charArrayOf(), "first passphrase".toCharArray())
        lateinit var meter: BackupMeter
        meter = BackupMeter { if (it.total > 0) meter.cancel() }
        val cancel = runCatching { BackupMeter.run(meter) { session.snapshot().delete() } }
        check(cancel.exceptionOrNull() is CancellationException)
        val steps = mutableListOf<BackupStep>()
        val files = dev.mydiary.data.export.DiaryFiles(context, session)
        val file = File(context.cacheDir, "test-progress.mydiary")
        try {
            val uri = android.net.Uri.fromFile(file)
            BackupMeter.run(BackupMeter { steps.add(it) }) {
                files.export(uri, dev.mydiary.data.export.ExportFormat.BACKUP)
                check(files.restore(uri, "123456".toCharArray(), true, "first passphrase".toCharArray()) == 0)
            }
            check(steps.filter { it.done == it.total && it.total > 0 }.map { it.stage }.distinct().size >= 4)
        } finally { file.delete() }
    }

    @Test fun largeProtectedSqlCipherFile() = runBlocking {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("largeBackup") == "true")
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        repo.save(Entry("large", "Stress", "Intact", 12345L))
        session.configureBackups(charArrayOf(), "test passphrase".toCharArray())
        val mib = if (InstrumentationRegistry.getArguments().getString("fiveGiB") == "true") 5120 else 520
        check(context.cacheDir.usableSpace > (mib * 3L + 1024) * 1048576L)
        val db = requireNotNull(session.database.value)
        withContext(Dispatchers.IO) {
            db.withTransaction {
                val sql = db.openHelper.writableDatabase
                sql.execSQL("CREATE TABLE load_test (payload BLOB)")
                repeat(mib) { sql.execSQL("INSERT INTO load_test VALUES(zeroblob(1048576))") }
            }
        }
        val start = android.os.SystemClock.elapsedRealtime()
        val copy = session.snapshot()
        val size = copy.length()
        check(size > mib.toLong() * 1048576)
        val sealed = android.os.SystemClock.elapsedRealtime()
        session.lock()
        session.restore(copy, "123456".toCharArray(), "test passphrase".toCharArray())
        session.unlock("123456".toCharArray())
        check(repo.get("large")?.body == "Intact")
        withContext(Dispatchers.IO) {
            requireNotNull(session.database.value).openHelper.writableDatabase.query("SELECT sum(length(payload)) FROM load_test").use {
                check(it.moveToFirst() && it.getLong(0) == mib.toLong() * 1048576)
            }
        }
        android.util.Log.i("DiaryLoad", "bytes=$size sealMs=${sealed-start} restoreMs=${android.os.SystemClock.elapsedRealtime()-sealed}")
        Unit
    }

    @Test fun backupHistoryRoundTrip() = runBlocking {
        session.history.clear()
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        val files = dev.mydiary.data.export.DiaryFiles(context, session)
        val file = File(context.cacheDir, "history-test.db")
        val uri = android.net.Uri.fromFile(file)
        try {
            files.export(uri, dev.mydiary.data.export.ExportFormat.BACKUP)
            check(runCatching { files.restore(uri, "4321".toCharArray(), true) }.isFailure)
            files.restore(uri, "123456".toCharArray(), true)
            val events = BackupHistory(context).recent.value
            check(events.map { it.action } == listOf(BackupAction.VERIFY, BackupAction.VERIFY, BackupAction.SAVE))
            check(events[0].failure == null && events[1].failure != null)
            check(events.last().saved && events.last().bytes == file.length())
            val saved = events.last()
            repeat(51) { session.history.add(BackupAction.VERIFY, BackupPlace.LOCAL, it.toLong()) }
            check(BackupHistory(context).lastSave.value == saved)
            check(BackupHistory(context).recent.value.map { it.bytes } == (50L downTo 1L).toList())
            session.history.clear()
            check(BackupHistory(context).lastSave.value == saved)
            check(BackupHistory(context).recent.value.isEmpty() && file.length() > 0)
        } finally { file.delete() }
    }

    @Test fun reviewBeforeReplacingDiary() = runBlocking {
        fun pin() = "432156".toCharArray()
        fun password() = "backup test pass".toCharArray()
        session.unlock(pin(), pin())
        val first = Entry("first", "Before", "Saved text", 1600000000000L)
        repo.save(first)
        repo.save(first.copy(id = "second", createdAt = first.createdAt + 86400000L))
        session.configureBackups(charArrayOf(), password())
        val files = dev.mydiary.data.export.DiaryFiles(context, session)
        val backup = session.snapshot()
        val uri = android.net.Uri.fromFile(backup)
        try {
            check(dev.mydiary.data.export.BackupHeader.read(context.contentResolver, uri).enhanced)
            repo.save(first.copy(body = "Current text"))
            repo.save(first.copy(id = "extra", blocks = listOf(Block(BlockKind.PHOTO, jpeg = byteArrayOf(1, 2, 3)))))
            var review: RestorePreview? = null
            val cancelled = runCatching {
                files.restore(uri, pin(), secret = password()) { review = it; false }
            }
            check(cancelled.exceptionOrNull() is CancellationException)
            check(review == RestorePreview(2, 0, 1, first.createdAt, first.createdAt + 86400000L, true,
                current = DiarySummary(3, 0, 1, 1, first.createdAt, first.createdAt + 86400000L)))
            check(repo.get("first")?.body == "Current text")
            files.restore(uri, pin(), secret = password()) { it == review }
            check(session.database.value == null)
            session.unlock(pin())
            check(repo.get("first")?.body == "Saved text")
            session.lock()
            context.deleteDatabase("diary.db")
            session.vault.clearPinMetadata()
            session.vault.removeBackupKey()
            files.restore(uri, pin(), secret = password()) { !it.replacesExisting && it.entries == 2 }
            session.unlock(pin())
            check(repo.get("second")?.body == "Saved text")
        } finally { backup.delete() }
    }

    @Test fun portableProtectedBackup() = runBlocking {
        fun pin() = "123456".toCharArray()
        fun password() = "снежный декабрь 🔐".toCharArray()
        session.unlock(pin(), pin())
        val page = Entry("private", "Зима", "Снег", 12345L)
        repo.save(page)
        val input = password()
        session.configureBackups(charArrayOf(), input)
        check(input.all { it.code == 0 })
        val snapshot = session.snapshot()
        try {
            check(snapshot.extension == "mydiary")
            session.lock()
            val files = dev.mydiary.data.export.DiaryFiles(context, session)
            val uri = requireNotNull(files.shareBackup().clipData?.getItemAt(0)?.uri)
            check(uri.lastPathSegment?.endsWith(".mydiary") == true)
            check(files.restore(uri, pin(), true, password()) == 1)
            session.unlock(pin())
            val bytes = snapshot.readBytes()
            check(bytes.take(7).toByteArray().decodeToString() == "MYDIARY")
            fun copy() = File.createTempFile("check-", ".mydiary", context.cacheDir).apply { writeBytes(bytes) }
            check(runCatching { session.configureBackups("wrong".toCharArray(), null) }.isFailure)
            session.configureBackups(password(), "new password 2".toCharArray())
            session.configureBackups("new password 2".toCharArray(), null)
            session.snapshot().also { check(it.extension == "db"); it.delete() }
            repo.save(page.copy(body = "Весна"))
            check(runCatching { session.restore(copy(), pin(), "wrong".toCharArray()) }.isFailure)
            check(runCatching { session.restore(copy(), "123457".toCharArray(), password()) }.isFailure)
            val corrupt = copy().apply { writeBytes(bytes.dropLast(1).toByteArray()) }
            check(runCatching { session.restore(corrupt, pin(), password()) }.isFailure)
            check(repo.get(page.id)?.body == "Весна")
            val secret = password()
            check(session.verify(copy(), pin(), secret) == 1)
            check(secret.all { it.code == 0 })
            session.lock()
            session.restore(copy(), pin(), password())
            session.unlock(pin())
            check(repo.get(page.id)?.body == page.body)
        } finally { snapshot.delete() }
    }

    @Test fun shareEncryptedBackupWithoutDriveLogin() = runBlocking {
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        val page = Entry("shared", "Зимнее утро", "Личный текст", 12345L,
            blocks = listOf(Block(BlockKind.QUOTE, "Снег"), Block(BlockKind.PHOTO, jpeg = byteArrayOf(4, 5, 6))))
        repo.save(page)
        val files = dev.mydiary.data.export.DiaryFiles(context, session)
        val intent = files.shareBackup()
        val uri = requireNotNull(intent.clipData?.getItemAt(0)?.uri)
        Assert.assertEquals(android.content.Intent.ACTION_SEND, intent.action)
        Assert.assertEquals(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
        Assert.assertEquals("content", uri.scheme)
        Assert.assertEquals("${context.packageName}.backups", uri.authority)
        Assert.assertTrue(runCatching {
            androidx.core.content.FileProvider.getUriForFile(context, uri.authority!!, context.getDatabasePath("diary.db"))
        }.isFailure)
        session.lock()
        val bytes = requireNotNull(context.contentResolver.openInputStream(uri)).use { it.readBytes() }
        Assert.assertFalse(bytes.decodeToString().contains(page.body))
        Assert.assertFalse(bytes.decodeToString().startsWith("SQLite format"))
        Assert.assertTrue(runCatching { files.restore(uri, "123457".toCharArray(), true) }.isFailure)
        Assert.assertEquals(1, files.restore(uri, "123456".toCharArray(), true))
        context.deleteDatabase("diary.db")
        files.restore(uri, "123456".toCharArray())
        session.unlock("123456".toCharArray())
        val restored = requireNotNull(repo.get(page.id))
        Assert.assertEquals(page.body, restored.body)
        Assert.assertEquals(page.blocks.first(), restored.blocks.first())
        Assert.assertArrayEquals(page.blocks.last().jpeg, restored.blocks.last().jpeg)
        dev.mydiary.data.export.CloudShare.cleanup(context, System.currentTimeMillis() + 86400001L)
        Assert.assertTrue(runCatching { context.contentResolver.openInputStream(uri)?.use { it.read() } }.isFailure)
        Unit
    }

    private fun rcOnly() = Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("rcLoad") == "true")

    @Test fun rcArchive() = runBlocking {
        rcOnly()
        session.unlock("4321".toCharArray(), "4321".toCharArray())
        val image = android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888)
        val jpeg = java.io.ByteArrayOutputStream().use {
            check(image.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it))
            it.toByteArray()
        }
        image.recycle()
        val longBody = "Журнал 42.".repeat(10000)
        check(longBody.length == 100000)
        val start = android.os.SystemClock.elapsedRealtime()
        repeat(50) { batch ->
            val pages = List(1000) { index ->
                val i = batch * 1000 + index
                val media = if (i % 10 == 0) listOf(Block(BlockKind.PHOTO, id = "image-$i", jpeg = jpeg)) else emptyList()
                Entry("rc-$i", "Page $i", if (i == 1) longBody else "День $i", 1700000000000L + i * 60000L, blocks = media)
            }
            check(repo.importEntries(pages) == pages.size)
        }
        check(repo.feed(64).first().first().id == "rc-49999")
        val copy = session.snapshot()
        session.restore(copy, "4321".toCharArray()) {
            check(it.entries == 50000 && it.photos == 5000 && it.current?.entries == 50000)
            true
        }
        session.unlock("4321".toCharArray())
        check(repo.get("rc-1")?.body == longBody)
        check(repo.get("rc-49990")?.blocks?.single()?.jpeg?.contentEquals(jpeg) == true)
        check(repo.feed(64).first().first().id == "rc-49999")
        android.util.Log.i("DiaryLoad", "archiveMs=" + (android.os.SystemClock.elapsedRealtime() - start))
        Unit
    }

    @Test fun rcTenRestores() = runBlocking {
        rcOnly()
        fun pin() = "456789".toCharArray()
        session.unlock(pin(), pin())
        repo.save(Entry("marker", "Запись", "Исходный текст", 123456L, tags = listOf("тест")))
        repeat(10) { round ->
            if (round == 5) session.configureBackups(charArrayOf(), "test passphrase".toCharArray())
            val copy = session.snapshot()
            check(copy.extension == if (round < 5) "db" else "mydiary")
            repo.save(Entry("later", "После", "Не входит в копию", 123457L))
            session.restore(copy, pin(), if (round < 5) charArrayOf() else "test passphrase".toCharArray())
            session.unlock(pin())
            check(repo.get("later") == null)
            val marker = requireNotNull(repo.get("marker"))
            check(marker.body == "Исходный текст" && marker.tags.single() == "тест")
            if (round in 5..8 && !session.vault.protectedBackups)
                session.configureBackups(charArrayOf(), "test passphrase".toCharArray())
        }
    }

    @Test fun rcTextImport() = runBlocking {
        rcOnly()
        session.unlock("4321".toCharArray(), "4321".toCharArray())
        val text = File.createTempFile("rc-import", ".txt", context.cacheDir)
        try {
            text.bufferedWriter().use { out ->
                repeat(10000) { i ->
                    val date = java.time.LocalDate.of(2026, 1, 1).minusDays(i.toLong())
                    out.appendLine(date.toString().replace('-', '/') + " 10:25")
                    out.appendLine().appendLine("Day $i").appendLine("1. Walk").appendLine("2. Coffee").appendLine("-".repeat(45))
                }
            }
            val importer = dev.mydiary.data.repository.ImportRepositoryImpl(context, session)
            val urls = listOf(android.net.Uri.fromFile(text).toString())
            importer.preview(urls).use { preview ->
                check(preview.entries.size == 10000)
                check(preview.entries.all { !it.timeUnknown && "2. Coffee" in it.body })
                check(repo.importEntries(preview.entries) == 10000)
            }
            importer.preview(urls).use { check(it.entries.isEmpty()) }
        } finally { text.delete() }
        Unit
    }

    @Test fun largeDiaryFeed() = runBlocking {
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        val day = java.time.LocalDate.of(2024, 2, 29)
        val zone = java.time.ZoneId.of("Asia/Yekaterinburg")
        val anniversary = day.minusYears(4).atStartOfDay(zone).toInstant().toEpochMilli()
        session.access { db ->
            db.withTransaction {
                val sql = db.openHelper.writableDatabase
                val body = "Зимнее утро в городе. ".repeat(20)
                sql.compileStatement("INSERT INTO entries(id,title,body,createdAt,mood,draft) VALUES(?,?,?,?, 'SMILE',0)").use { insert ->
                    repeat(10000) { i ->
                        insert.bindString(1, "page$i")
                        insert.bindString(2, "Запись $i")
                        insert.bindString(3, body)
                        insert.bindLong(4, anniversary + (i / 2) * 86400000L)
                        insert.executeInsert()
                    }
                }
            }
        }
        val clock = android.os.SystemClock::elapsedRealtime
        val start = clock()
        val first = repo.feed(64).first()
        val limited = clock() - start
        val fullStart = clock()
        val full = repo.observe("", null).first()
        val unlimited = clock() - fullStart
        Assert.assertEquals(10000, full.size)
        Assert.assertEquals(full.take(64), first)
        Assert.assertEquals(full.take(128), repo.feed(128).first())
        val readStart = clock()
        Assert.assertEquals(first.first(), repo.readPage(first.first().id))
        val read = clock() - readStart
        val memoryStart = clock()
        Assert.assertEquals(listOf("page0", "page1"), repo.memories(day, zone).first().map { it.id })
        android.util.Log.i("Diary22", "10000 rows: first64=${limited}ms full=${unlimited}ms read=${read}ms memories=${clock()-memoryStart}ms")
        repo.delete("page0")
        Assert.assertEquals("page1", repo.memories(day, zone).first().single().id)
        repo.nameBook(null, "Другой")
        Assert.assertTrue(repo.feed(64).first().isEmpty())
        Assert.assertTrue(repo.memories(day, zone).first().isEmpty())
        Unit
    }

    @Test fun encryptedCrudFtsDraftAndPortableRestore() = runBlocking {
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        val e = Entry("one", "Зимняя прогулка", "Сегодня снег и солнце", 1000L)
        repo.save(e)
        Assert.assertEquals("one", withTimeout(5000) { repo.observe("солн", null).first { it.isNotEmpty() } }.single().id)
        Assert.assertTrue(withTimeout(5000) { repo.observe("несуществующее", null).first() }.isEmpty())
        val draft = Entry("draft", "", "Несохранённый текст", 2000L, draft = true)
        session.stage(draft)
        session.lock()
        Assert.assertNull(session.pinTiming.value)
        val db = context.getDatabasePath("diary.db")
        Assert.assertFalse(db.readBytes().take(16).toByteArray().toString(Charsets.US_ASCII).startsWith("SQLite format"))
        val plainOpen = runCatching { android.database.sqlite.SQLiteDatabase.openDatabase(db.path, null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY).use { plain -> plain.rawQuery("SELECT * FROM entries", null).use { it.moveToFirst() } } }
        Assert.assertTrue(plainOpen.isFailure)
        Assert.assertTrue(runCatching { session.unlock("999999".toCharArray()) }.isFailure)
        session.unlock("123456".toCharArray())
        Assert.assertNotNull(session.pinTiming.value)
        Assert.assertEquals(2, repo.observe("", null).first().size)
        val timing = requireNotNull(session.pinTiming.value)
        Assert.assertTrue(timing.checkMs >= 0 && timing.databaseMs >= 0 && requireNotNull(timing.feedMs) >= 0)
        android.util.Log.i("DiaryTimingTest", timing.toString())
        Assert.assertEquals("Несохранённый текст", repo.get("draft")?.body)
        Assert.assertEquals("", repo.get("draft")?.title)
        val snapshot = session.snapshot()
        repo.save(e.copy(body = "Изменено"))
        val badCopy = File(context.cacheDir, "bad-pin.db").apply { snapshot.copyTo(this, true) }
        Assert.assertTrue(runCatching { session.restore(badCopy, "999999".toCharArray()) }.isFailure)
        Assert.assertEquals("Изменено", repo.get("one")?.body)
        session.restore(snapshot, "123456".toCharArray())
        Assert.assertNull(session.database.value)
        Assert.assertTrue(runCatching { session.unlock("999999".toCharArray()) }.isFailure)
        session.unlock("123456".toCharArray())
        Assert.assertEquals(e, repo.get("one"))
        Assert.assertEquals(0, repo.importEntries(listOf(e)))
        repo.favorite("one", true)
        repo.delete("one")
        Assert.assertNull(repo.get("one"))
        Assert.assertTrue(repo.observe("солн", null).first().isEmpty())
        Assert.assertTrue(repo.trash().first().single().favorite)
        Assert.assertFalse(session.access { db -> db.entries().allForExport().any { it.id == "one" } })
        repo.restore("one")
        Assert.assertEquals(e.copy(favorite = true), repo.get("one"))
        repo.delete("one")
        repo.purge("one")
        Assert.assertTrue(repo.trash().first().isEmpty())
        repo.save(e.copy(id = "expired", deletedAt = 1L))
        session.lock()
        session.unlock("123456".toCharArray())
        Assert.assertTrue(repo.trash().first().isEmpty())
        val imported = dev.mydiary.data.importer.MyDiaryParser().parse("Импорт\n02.12.2026 10:30\nПеренесённый текст".toByteArray(), "export.txt", 0L)
        Assert.assertEquals(1, repo.importEntries(imported.entries))
        Assert.assertEquals(0, repo.importEntries(imported.entries))
        Assert.assertEquals(imported.entries.single(), repo.get(imported.entries.single().id))
        Unit
    }
    @Test fun backupRestoresUnderItsOwnPinReplacingAnotherDiary() = runBlocking {
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        repo.save(Entry("old", "Старые страницы", "Текст", 10))
        val backup = session.snapshot()
        session.lock(); context.deleteDatabase("diary.db"); session.vault.clearPinMetadata()
        session.unlock("654321".toCharArray(), "654321".toCharArray())
        repo.save(Entry("new", "Другой дневник", "Текст", 20))
        session.restore(backup, "123456".toCharArray())
        Assert.assertTrue(runCatching { session.unlock("654321".toCharArray()) }.isFailure)
        session.unlock("123456".toCharArray())
        Assert.assertNotNull(repo.get("old")); Assert.assertNull(repo.get("new"))
        Unit
    }

    @Test fun nativeYearAndCombinedSearch() = runBlocking {
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        val zone = java.time.ZoneId.systemDefault()
        val date = java.time.LocalDate.of(2024, 2, 29)
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val page = Entry("feb", "Фото дня", "Зимняя прогулка 😎", end - 1, mood = Mood.LAUGH, tags = listOf("путь"),
            blocks = listOf(Block(BlockKind.TASK, "Собрать рюкзак"), Block(BlockKind.PHOTO, jpeg = byteArrayOf(1))))
        repo.save(page)
        repo.save(page.copy(id = "march", createdAt = end, mood = Mood.SAD))
        repo.save(page.copy(id = "sketch", createdAt = start, blocks = listOf(Block(BlockKind.DRAWING, jpeg = byteArrayOf(2)))))
        val filter = SearchScope(date..date, setOf(BlockKind.PHOTO, BlockKind.AUDIO))
        Assert.assertEquals("feb", repo.observe("прог", Mood.LAUGH, "путь", filter).first().single().id)
        Assert.assertTrue(repo.observe("", Mood.SAD, null, filter).first().isEmpty())
        Assert.assertEquals(2, repo.observe("", null, null, filter.copy(attachments = emptySet())).first().size)
        val report = reviewYear(repo.observe("", null).first() + page.copy(id = "draft", draft = true), 2024, zone)
        Assert.assertEquals(16, report.words)
        Assert.assertEquals(2, report.days[date])
        Assert.assertEquals(2, report.months.single { it.best }.month)
        Assert.assertEquals("путь" to 3, report.tags.single())
        Assert.assertEquals(2, report.photos.size)
        Assert.assertTrue(report.photos.all { it.second.jpeg == null })
    }

    @Test fun separateBooksAndSealedMedia() = runBlocking {
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        Assert.assertEquals("main", repo.currentBook())
        val image = Block(BlockKind.PHOTO, jpeg = byteArrayOf(1,2,3))
        val page = Entry("secret", "Море", "Берег", 1L, tags = listOf("путь"), blocks = listOf(image))
        repo.save(page)
        repo.save(page.copy(title = "Река"))
        repo.nameBook(null, "Путешествия")
        val key = repo.currentBook()
        Assert.assertNotEquals("main", key)
        Assert.assertTrue(runCatching { repo.nameBook(null, "путешествия") }.isFailure)
        Assert.assertTrue(repo.observe("", null).first().isEmpty())
        Assert.assertTrue(repo.observe("берег", null).first().isEmpty())
        Assert.assertNull(repo.get(page.id))
        Assert.assertNull(repo.photo(page.id, image.id))
        repo.importEntries(listOf(Entry("extra", "Вторая", "", 4L)))
        Assert.assertEquals(key, repo.get("extra")?.bookId)
        repo.delete("extra")
        repo.switchBook("main")
        Assert.assertTrue(repo.trash().first().isEmpty())
        repo.move(page.id, key)
        Assert.assertNull(repo.readPage(page.id))
        repo.switchBook(key)
        val version = repo.history(page.id).single()
        Assert.assertEquals(key, repo.revert(page.id, version.number).bookId)
        val tomorrow = java.time.LocalDate.now().plusDays(1)
        repo.seal(page.id, tomorrow)
        Assert.assertTrue(repo.observe("берег", null).first().isEmpty())
        Assert.assertTrue(repo.observeTags().first().isEmpty())
        Assert.assertNull(repo.get(page.id))
        Assert.assertNull(repo.photo(page.id, image.id))
        Assert.assertTrue(repo.history(page.id).isEmpty())
        Assert.assertTrue(session.access { it.entries().allForExport().isEmpty() })
        Assert.assertTrue(runCatching { repo.unseal(page.id) }.isFailure)
        Assert.assertTrue(runCatching { repo.save(page.copy(bookId = key)) }.isFailure)
        val copy = session.snapshot()
        repo.switchBook("main")
        Assert.assertTrue(repo.capsules().first().isEmpty())
        session.restore(copy, "123456".toCharArray())
        session.unlock("123456".toCharArray())
        Assert.assertEquals(2, repo.books().first().size)
        Assert.assertEquals(key, repo.currentBook())
        Assert.assertEquals(tomorrow.toEpochDay(), repo.capsules().first().single().opensOn)
        session.access { Assert.assertEquals(1, it.entries().unseal(page.id, tomorrow.toEpochDay())) }
        Assert.assertEquals("Море", repo.observe("берег", null).first().single().title)
        Assert.assertArrayEquals(image.jpeg, repo.photo(page.id, image.id))
        Unit
    }

    @Test fun photoAndChecklistRoundTrip() = runBlocking {
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        val original = File(context.cacheDir, "sample.png")
        val bitmap = android.graphics.Bitmap.createBitmap(600, 400, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.BLUE)
        original.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        val bytes = importPhoto(context, android.net.Uri.fromFile(original))
        original.delete()
        val photo = Block(BlockKind.PHOTO, jpeg = bytes)
        val task = Block(BlockKind.TASK, "Съездить на озеро", true)
        val page = Entry("blocks", "", "", 12L, blocks = listOf(task, photo))
        repo.stage(page)
        session.lock()
        session.unlock("123456".toCharArray())
        Assert.assertArrayEquals(bytes, repo.get(page.id)!!.blocks.last().jpeg)
        Assert.assertNull(repo.observe("озер", null).first().single().blocks.last().jpeg)
        val second = Block(BlockKind.PHOTO, jpeg = bytes)
        repo.save(page.copy(title = "Правка", blocks = listOf(task, second, photo.copy(jpeg = null))))
        Assert.assertArrayEquals(bytes, repo.photo(page.id, photo.id))
        Assert.assertArrayEquals(bytes, repo.photo(page.id, second.id))
        repo.save(page)
        Assert.assertNull(repo.photo(page.id, second.id))
        Assert.assertArrayEquals(bytes, repo.photo(page.id, photo.id))
        val snapshot = session.snapshot()
        repo.save(page.copy(blocks = listOf(task)))
        Assert.assertNull(session.access { it.entries().photo(page.id, photo.id) })
        session.restore(snapshot, "123456".toCharArray())
        session.unlock("123456".toCharArray())
        val restored = requireNotNull(repo.get(page.id))
        Assert.assertEquals(task, restored.blocks.first())
        Assert.assertArrayEquals(bytes, restored.blocks.last().jpeg)
        val files = dev.mydiary.data.export.DiaryFiles(context, session)
        for (format in listOf(dev.mydiary.data.export.ExportFormat.MARKDOWN, dev.mydiary.data.export.ExportFormat.PDF)) {
            val file = File(context.cacheDir, "page." + format.extension)
            files.export(android.net.Uri.fromFile(file), format)
            Assert.assertTrue(file.length() > 1000)
            if (format.extension == "md") {
                Assert.assertTrue(file.readText().contains("- [x] Съездить на озеро"))
                Assert.assertTrue(file.readText().contains("data:image/jpeg;base64,"))
            }
            file.delete()
        }
        repo.delete(page.id)
        repo.purge(page.id)
        Assert.assertNull(session.access { it.entries().photo(page.id, photo.id) })
        Unit
    }

    @Test fun mediaSurvivesHistoryAndSnapshot() = runBlocking {
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        val media = listOf(Block(BlockKind.DRAWING, jpeg = byteArrayOf(4,5,6)),
            Block(BlockKind.AUDIO, jpeg = ByteArray(850000) { it.toByte() }))
        val page = Entry("voice", "", "", 10L, blocks = media)
        repo.save(page)
        val lightweight = requireNotNull(repo.readPage(page.id))
        Assert.assertEquals(2, lightweight.blocks.size)
        Assert.assertTrue(lightweight.blocks.all { it.jpeg == null })
        repo.save(lightweight.copy(title = "После", blocks = emptyList()))
        val number = repo.history(page.id).single().number
        val snapshot = session.snapshot()
        session.restore(snapshot, "123456".toCharArray())
        session.unlock("123456".toCharArray())
        repo.revert(page.id, number)
        val restored = requireNotNull(repo.get(page.id))
        Assert.assertEquals(media.map { it.kind }, restored.blocks.map { it.kind })
        media.forEachIndexed { index, block -> Assert.assertArrayEquals(block.jpeg, restored.blocks[index].jpeg) }
    }

    @Test fun historyVerificationAndLimits() = runBlocking {
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        val photo = Block(BlockKind.PHOTO, jpeg = byteArrayOf(1,2,3))
        val page = Entry("page", "Первая версия", "Привет", 12L, blocks = listOf(photo))
        repo.save(page)
        repo.save(page.copy(title = "Новая", blocks = emptyList()))
        repo.favorite(page.id, true)
        val version = repo.history(page.id).single()
        Assert.assertArrayEquals(photo.jpeg, repo.revision(page.id, version.number).blocks.single().jpeg)
        val prefs = context.getSharedPreferences("appearance", 0)
        prefs.edit().putInt("size", 21).apply()
        val snapshot = session.snapshot()
        prefs.edit().putInt("size", 15).apply()
        Assert.assertEquals(1, session.verify(session.snapshot(), "123456".toCharArray()))
        Assert.assertTrue(runCatching { session.verify(session.snapshot(), "4321".toCharArray()) }.isFailure)
        val broken = session.snapshot()
        java.io.RandomAccessFile(broken, "rw").use { it.seek(100); it.write(ByteArray(200)) }
        Assert.assertTrue(runCatching { session.restore(broken, "123456".toCharArray()) }.isFailure)
        Assert.assertEquals("Новая", repo.get(page.id)?.title)
        session.restore(snapshot, "123456".toCharArray())
        Assert.assertEquals(21, prefs.getInt("size", 0))
        session.unlock("123456".toCharArray())
        val restored = repo.revert(page.id, version.number)
        Assert.assertTrue(restored.favorite)
        Assert.assertArrayEquals(photo.jpeg, repo.photo(page.id, photo.id))
        Assert.assertEquals("Новая", repo.history(page.id).first().page.title)
        repeat(23) { repo.save(page.copy(title = "v$it", blocks = emptyList())) }
        Assert.assertEquals(20, repo.history(page.id).size)
        Assert.assertNull(session.access { it.entries().archived(page.id, photo.id) })
        repo.delete(page.id)
        repo.purge(page.id)
        Assert.assertTrue(repo.history(page.id).isEmpty())
    }
    @Test fun webDavBackupRoundTrip() = runBlocking {
        var denyDelete = false
        var uploads = 0
        val files = mutableMapOf<String, ByteArray>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val path = request.url.encodedPath
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("WebDAV")
                .code(200).body("".toResponseBody())
            when (request.method) {
                "PROPFIND" -> {
                    val items = files.keys.joinToString("") { "<d:response><d:href>$it</d:href></d:response>" }
                    val xml = """<d:multistatus xmlns:d="DAV:">$items</d:multistatus>"""
                    response.code(207).body(xml.toResponseBody())
                }
                "PUT" -> {
                    val buffer = okio.Buffer()
                    requireNotNull(request.body).writeTo(buffer)
                    files[path] = buffer.readByteArray()
                    uploads++
                    response.code(201)
                }
                "GET" -> response.body(files.getValue(path).toResponseBody())
                "DELETE" -> if (denyDelete) response.code(403) else { files.remove(path); response.code(204) }
                else -> error("Unexpected request")
            }
            response.build()
        }.build()
        val center = BackupCenter(context, session, client)
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        val entry = Entry("dav", "WebDAV test", "private test content", 10L)
        repo.save(entry)
        center.connect("https://example.invalid/backups/", "tester", "test")
        try {
            center.backup(Destination.DAV)
            val copy = center.list(Destination.DAV).single()
            check(!center.enhanced(Destination.DAV, copy))
            center.keep(Destination.DAV, 3)
            check(center.useCopy(Destination.DAV, copy, "123456".toCharArray(), charArrayOf(), true) == 1)
            center.backup(Destination.DAV)
            val pinned = center.list(Destination.DAV).first()
            center.togglePin(Destination.DAV, pinned)
            repeat(3) { center.backup(Destination.DAV) }
            denyDelete = true
            center.backup(Destination.DAV)
            val event = session.history.recent.value.first()
            check(event.saved && event.cleanupPending && center.status(Destination.DAV).cleanupPending)
            val before = uploads
            denyDelete = false
            center.retryCleanup(Destination.DAV)
            check(uploads == before && !center.status(Destination.DAV).cleanupPending)
            center.backup(Destination.DAV)
            val kept = center.list(Destination.DAV)
            check(kept.size == 5 && pinned in kept && copy in kept)
            center.togglePin(Destination.DAV, pinned)
            center.backup(Destination.DAV)
            check(pinned !in center.list(Destination.DAV))
            val file = center.download(Destination.DAV, copy)
            repo.save(entry.copy(body = "edited"))
            session.restore(file, "123456".toCharArray())
            if (session.database.value == null) session.unlock("123456".toCharArray())
            Assert.assertEquals(entry.body, repo.get(entry.id)?.body)
        } finally {
            center.disconnect(Destination.DAV)
        }
    }

    @Test fun twoPhones() = runBlocking {
        var bytes = byteArrayOf()
        var revision = 0
        var reject = false
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val tag = "\"$revision\""
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("mock")
                .code(200).body("".toResponseBody())
            when (request.method) {
                "GET" -> if (revision == 0) response.code(404) else response.header("ETag", tag).body(bytes.toResponseBody())
                "PUT" -> {
                    if (revision == 0) Assert.assertEquals("*", request.header("If-None-Match"))
                    else Assert.assertEquals(tag, request.header("If-Match"))
                    if (reject) response.code(412) else {
                        val buffer = okio.Buffer()
                        request.body!!.writeTo(buffer)
                        bytes = buffer.readByteArray()
                        revision++
                    }
                }
                else -> error("Unexpected request")
            }
            response.build()
        }.build()
        val sync = DeviceSync(session, DavStore(client, "https://example.invalid/diary", "a", "b"))
        val secret = DeviceSync.parse(DeviceSync.generate())
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        val photo = Block(BlockKind.PHOTO, jpeg = byteArrayOf(1,2,3))
        val first = Entry("shared", "Первый телефон", "DiarySecretText", 10L, blocks = listOf(photo))
        repo.save(first)
        repo.save(first.copy(id = "trash-me", blocks = emptyList()))
        repo.save(first.copy(id = "seal-me", blocks = emptyList()))
        sync.exchange(secret, true)
        Assert.assertFalse(bytes.decodeToString().contains("DiarySecretText"))
        val snapshot = session.snapshot()
        session.lock()
        context.deleteDatabase("diary.db")
        session.vault.clearPinMetadata()
        session.unlock("654321".toCharArray(), "654321".toCharArray())
        Assert.assertTrue(runCatching { sync.exchange(ByteArray(32), false) }.isFailure)
        Assert.assertNull(repo.get("shared"))
        sync.exchange(secret, false)
        Assert.assertArrayEquals(photo.jpeg, repo.get("shared")!!.blocks.single().jpeg)
        repo.save(first.copy(body = "Правка Б"))
        repo.delete("seal-me")
        repo.delete("trash-me")
        repo.purge("trash-me")
        reject = true
        Assert.assertTrue(runCatching { sync.exchange(secret, false) }.isFailure)
        Assert.assertEquals(1, revision)
        reject = false
        sync.exchange(secret, false)
        session.restore(snapshot, "123456".toCharArray())
        session.unlock("123456".toCharArray())
        repo.seal("seal-me", java.time.LocalDate.now().plusDays(2))
        repo.save(first.copy(body = "Правка А"))
        sync.exchange(secret, false)
        sync.exchange(secret, false)
        val rows = repo.observe("", null).first()
        Assert.assertEquals(2, rows.size)
        Assert.assertEquals(setOf("Правка А", "Правка Б"), rows.map { it.body }.toSet())
        Assert.assertEquals("trash-me", repo.trash().first().single().id)
        Assert.assertEquals(2, session.access { it.entries().syncPages().count { row -> row.opensOn > 0 && row.deletedAt == null } })
        for (row in rows) Assert.assertArrayEquals(photo.jpeg, repo.get(row.id)!!.blocks.single().jpeg)
        Assert.assertEquals(3, revision)
        Assert.assertFalse(session.syncFile().exists())
    }

    @Test fun localInsightsScope() = runBlocking {
        session.unlock("123456".toCharArray(), "123456".toCharArray())
        val entry = Entry("query", "Лес", "Горный маршрут. Сосновый лес.", 1000)
        repo.save(entry)
        repo.save(entry.copy(id = "draft", draft = true))
        repo.save(entry.copy(id = "sealed"))
        repo.seal("sealed", java.time.LocalDate.now().plusDays(2))
        repo.save(entry.copy(id = "trash"))
        repo.delete("trash")
        session.access { db ->
            db.withTransaction {
                for (i in 0..365) db.entries().write(entry.copy(id = "test$i", createdAt = i.toLong(),
                    body = if (i == 365) entry.body else "Книги музыка работа чтение ".repeat(75),
                    tags = listOf("поход")))
            }
        }
        val start = android.os.SystemClock.elapsedRealtime()
        val samples = session.access { it.entries().neighbours(entry.id) }
        val result = analyzePage(entry, samples)
        android.util.Log.i("DiaryTimingTest", "Insights365 " + (android.os.SystemClock.elapsedRealtime() - start) + " ms")
        Assert.assertEquals(365, samples.size)
        Assert.assertEquals("test1", samples.last().id)
        Assert.assertEquals("test365", result.related.single().id)
        Assert.assertEquals(listOf("поход"), result.suggestions)
        Assert.assertEquals(2, result.quotes.size)
    }
}
