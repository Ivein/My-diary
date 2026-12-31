package dev.mydiary.data.local

import dev.mydiary.tr

import android.content.Context
import android.os.SystemClock
import dev.mydiary.domain.repository.PinTiming
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException
import androidx.room.Room
import androidx.room.RoomDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.mydiary.domain.model.Entry
import dev.mydiary.domain.model.ConfirmRestore
import dev.mydiary.domain.model.RestorePreview
import dev.mydiary.domain.model.DiarySummary
import dev.mydiary.sqlCipherLoaded
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import dev.mydiary.domain.repository.SessionRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DiarySession @Inject constructor(@ApplicationContext private val context: Context, val vault: KeyVault) : SessionRepository {
    internal val history = BackupHistory(context)
    private val gate = Mutex()
    private val timing = MutableStateFlow<PinTiming?>(null)
    override val pinTiming = timing.asStateFlow()
    private var openedAt = 0L

    internal suspend fun firstFeedReady(db: DiaryDatabase) {
        val current = timing.value ?: return
        if (current.feedMs != null) return
        val ready = SystemClock.elapsedRealtime()
        gate.withLock {
            if (_database.value === db && timing.value === current) {
                timing.value = current.copy(feedMs = ready - openedAt)
            }
        }
    }

    private val _database = MutableStateFlow<DiaryDatabase?>(null)
    val database = _database.asStateFlow()
    override val unlocked = database.map { it != null }
    override val biometricEnabled get() = vault.biometricEnabled()
    override fun disableBiometric() = vault.disableBiometric()
    private var rawKey: ByteArray? = null
    private val appearance = AppearanceBackup(context)
    private val checkpointed = mutableSetOf<String>()
    private val pending = ConcurrentHashMap<String, Entry>()
    private val file get() = context.getDatabasePath("diary.db")
    init {
        RestoreJournal(file).recover()
        context.deleteDatabase("restore-check.db")
    }
    override val isSetup get() = file.exists() && file.length() > 0
    private fun salt(file: File) = FileInputStream(file).use { input ->
        ByteArray(16).also { require(input.read(it) == 16) { tr("Повреждённый файл", "Damaged file") } }
    }
    internal fun syncFile() = context.getDatabasePath("device-transfer.db")
    internal fun cleanTransfer() { context.deleteDatabase("device-transfer.db") }
    internal fun openTransfer(secret: ByteArray): DiaryDatabase {
        val temp = syncFile()
        val key = PinCrypto.rawPassword(secret, if (temp.exists()) salt(temp) else PinCrypto.newSalt())
        return try { open(temp.name, key) } finally { key.fill(0) }
    }
    private fun open(name: String, password: ByteArray): DiaryDatabase {
        sqlCipherLoaded
        return Room.databaseBuilder(context, DiaryDatabase::class.java, name)
            .openHelperFactory(SupportOpenHelperFactory(password))
            .addMigrations(DiaryDatabase.MIGRATION_1_2, DiaryDatabase.MIGRATION_2_3, DiaryDatabase.MIGRATION_3_4, DiaryDatabase.MIGRATION_4_5, DiaryDatabase.MIGRATION_5_6, DiaryDatabase.MIGRATION_6_7, DiaryDatabase.MIGRATION_7_8, DiaryDatabase.MIGRATION_8_9)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL(DiaryDatabase.DEFAULT_BOOK)
                }
            })
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE).build().also { db ->
                try {
                    db.openHelper.writableDatabase.query(if (name == "diary.db") "SELECT 1 FROM entries LIMIT 1" else "SELECT count(*) FROM entries").use { it.moveToFirst() }
                    if (name == "diary.db") db.entries().purgeExpired(System.currentTimeMillis() - java.time.Duration.ofDays(30).toMillis())
                }
                catch (e: Exception) { db.close(); throw e }
            }
    }
    override suspend fun unlock(pin: CharArray, confirm: CharArray?) {
        val started = SystemClock.elapsedRealtime()
        return withContext(Dispatchers.IO) {
            gate.withLock {
                vault.checkAccess()
                val creating = !isSetup
                if (creating) {
                    require(pin.size in 4..6 && pin.all { it in '0'..'9' } && confirm != null && pin.contentEquals(confirm)) { tr("Введите одинаковый PIN из 4–6 цифр", "Enter the same 4–6 digit PIN twice") }
                }
                confirm?.fill('\u0000')
                val salt = if (creating) PinCrypto.newSalt() else salt(file)
                // Keystore IPC can run alongside derivation. Await and verify before opening Room.
                val metadata = async { runCatching { vault.read("verifier") } }
                val derived = PinCrypto.derive(pin, salt)
                val raw = PinCrypto.rawPassword(derived, salt)
                var opened: DiaryDatabase? = null
                try {
                    val check = PinCrypto.verifier(derived)
                    // SQLCipher checks the PIN even if the metadata alias was lost.
                    val saved = metadata.await().getOrNull()
                    if (!creating && saved != null && !MessageDigest.isEqual(saved, check)) error("invalid")
                    val verified = SystemClock.elapsedRealtime()
                    val db = open("diary.db", raw)
                    opened = db
                    if (creating || saved == null) {
                        vault.seal("verifier", check)
                        vault.seal("salt", salt)
                    }
                    _database.value?.close()
                    rawKey?.fill(0); rawKey = raw
                    openedAt = SystemClock.elapsedRealtime()
                    timing.value = PinTiming(verified - started, openedAt - verified)
                    _database.value = db
                    vault.resetAttempts()
                } catch (e: Exception) {
                    opened?.close()
                    raw.fill(0)
                    if (e is CancellationException) throw e
                    if (creating) context.deleteDatabase("diary.db")
                    if (!creating) vault.failed()
                    throw IllegalStateException(tr("Не удалось разблокировать. Проверьте данные и повторите попытку.", "Could not unlock. Check your details and try again."))
                } finally { derived.fill(0); pin.fill('\u0000') }
            }
        }
    }
    suspend fun configurePattern(pin: CharArray, path: String?) = withContext(Dispatchers.IO) {
        gate.withLock {
            vault.checkAccess()
            val raw = requireNotNull(rawKey)
            val salt = salt(file)
            val derived = PinCrypto.derive(pin, salt)
            val candidate = try { PinCrypto.rawPassword(derived, salt) } finally { derived.fill(0) }
            val verified = try { MessageDigest.isEqual(raw, candidate) } finally { candidate.fill(0) }
            if (!verified) {
                vault.failed()
                error(tr("Не удалось подтвердить вход.", "Could not verify your identity."))
            }
            if (path == null) vault.removePattern() else vault.seal("pattern", PatternLock.wrap(path, raw))
            vault.resetAttempts()
        }
    }

    suspend fun unlockPattern(path: String) = withContext(Dispatchers.IO) {
        gate.withLock {
            vault.checkAccess()
            val blob = requireNotNull(vault.read("pattern")) { tr("Используйте PIN для входа", "Use your PIN to sign in") }
            val raw = try { PatternLock.unwrap(path, blob) }
            catch (e: javax.crypto.BadPaddingException) {
                vault.failed()
                error(tr("Не удалось разблокировать. Повторите попытку.", "Could not unlock. Try again."))
            }
            openAlternate(raw)
        }
    }

    private fun openAlternate(raw: ByteArray) {
        try {
            vault.checkAccess()
            check(_database.value == null)
            val db = open("diary.db", raw)
            rawKey?.fill(0)
            rawKey = raw
            timing.value = null
            vault.resetAttempts()
            _database.value = db
        } catch (e: Exception) {
            raw.fill(0)
            throw e
        }
    }

    suspend fun unlockBiometric(raw: ByteArray) = withContext(Dispatchers.IO) {
        gate.withLock { openAlternate(raw) }
    }
    suspend fun wrapBiometric(cipher: javax.crypto.Cipher) = withContext(Dispatchers.IO) {
        gate.withLock { vault.saveBiometric(cipher, requireNotNull(rawKey)) }
    }
    fun stage(entry: Entry) { if (_database.value != null) pending[entry.id] = entry }
    fun staged(id: String): Entry? = pending[id]
    fun clearStaged(id: String) { pending.remove(id); checkpointed.remove(id) }
    private suspend fun flush(db: DiaryDatabase) {
        for ((id, entry) in pending.toMap()) {
            db.entries().write(entry, checkpoint = id !in checkpointed)
            checkpointed.add(id)
            pending.remove(id, entry)
        }
    }
    suspend fun flush(finished: String? = null) = withContext(Dispatchers.IO) {
        gate.withLock {
            _database.value?.let { flush(it) }
            if (finished != null) checkpointed.remove(finished)
        }
    }
    override suspend fun lock() = withContext(Dispatchers.IO) {
        gate.withLock {
            val db = _database.value
            try { if (db != null) { flush(db); appearance.store(db) } }
            finally {
                checkpointed.clear()
                timing.value = null
                _database.value = null; db?.close(); rawKey?.fill(0); rawKey = null
                // Keep pending entries in memory on I/O failure so that a subsequent unlock can retry.
            }
        }
    }
    internal suspend fun <T : Any> importAccess(block: suspend (DiaryDatabase) -> T): T = withContext(Dispatchers.IO) {
        // Never wait for the next unlock while holding the session lock.
        var result: T? = null
        while (result == null) {
            database.first { it != null }
            result = gate.withLock {
                val db = _database.value ?: return@withLock null
                flush(db)
                block(db)
            }
        }
        result
    }

    suspend fun <T> access(block: suspend (DiaryDatabase) -> T): T = withContext(Dispatchers.IO) {
        gate.withLock { block(requireNotNull(_database.value) { tr("Сначала разблокируйте дневник", "Unlock your diary first") }) }
    }
    // A private encrypted snapshot lets the UI lock and clear its key during a long export.
    internal suspend fun withExport(block: suspend (EntryDao) -> Unit) = withContext(Dispatchers.IO) {
        val name = "export-${java.util.UUID.randomUUID()}.db"
        val copy = context.getDatabasePath(name)
        try {
            val key = gate.withLock {
                val current = requireNotNull(_database.value) { tr("Сначала разблокируйте дневник", "Unlock your diary first") }
                flush(current)
                check(!File(file.path + "-journal").let { it.exists() && it.length() > 0 })
                require(copy.parentFile!!.usableSpace > file.length()) { tr("Недостаточно места для временной копии дневника", "Not enough space for a temporary diary copy") }
                file.copyTo(copy)
                requireNotNull(rawKey).copyOf()
            }
            try {
                val db = open(name, key)
                try { block(db.entries()) } finally { db.close() }
            } finally { key.fill(0) }
        } finally { context.deleteDatabase(name) }
    }

    suspend fun repairBackupKey(pin: CharArray, replacement: CharArray) {
        try {
            withContext(Dispatchers.IO) {
                gate.withLock {
                    vault.checkAccess()
                    val raw = requireNotNull(rawKey)
                    val salt = salt(file)
                    val key = PinCrypto.derive(pin, salt)
                    val test = try { PinCrypto.rawPassword(key, salt) } finally { key.fill(0) }
                    val match = try { MessageDigest.isEqual(raw, test) } finally { test.fill(0) }
                    if (!match) {
                        vault.failed()
                        error(tr("Не удалось подтвердить вход", "Could not verify your identity"))
                    }
                    check(vault.backupKeyLost())
                    vault.resetAttempts()
                    BackupCrypto.configure(vault, charArrayOf(), replacement, repair = true)
                }
            }
        } finally { pin.fill(0.toChar()); replacement.fill(0.toChar()) }
    }

    suspend fun configureBackups(old: CharArray, replacement: CharArray?) {
        try {
            withContext(Dispatchers.IO) {
                gate.withLock {
                    check(_database.value != null) { tr("Разблокируйте дневник", "Unlock the diary") }
                    BackupCrypto.configure(vault, old, replacement)
                }
            }
        } finally { old.fill('\u0000'); replacement?.fill('\u0000') }
    }

    suspend fun snapshot(): File = withContext(Dispatchers.IO) {
        gate.withLock {
            val db = _database.value
            if (db != null) { flush(db); appearance.store(db) }
            check(file.exists()) { tr("Сначала создайте дневник", "Create a diary first") }
            require(file.length() in 4096L..BackupCrypto.MAX_DB)
            check(!File(file.path + "-journal").let { it.exists() && it.length() > 0 }) { tr("Сначала откройте дневник для завершения записи", "Open your diary to finish saving") }
            // TRUNCATE journal + all writers behind gate: never upload an incomplete WAL snapshot.
            val protect = vault.protectedBackups
            requireSpace(context.cacheDir, if (protect) encodedLength(file.length()) else file.length())
            val snapshot = File.createTempFile("diary-snapshot-", if (protect) ".mydiary" else ".db", context.cacheDir)
            try {
                if (protect) BackupCrypto.encrypt(vault, file, snapshot) else {
                    val meter = BackupMeter.stage(tr("Создание копии", "Creating backup"))
                    file.inputStream().use { input -> snapshot.outputStream().use { meter.copy(input, it, file.length()) } }
                }
                snapshot
            } catch (e: Throwable) { snapshot.delete(); throw e }
        }
    }
    suspend fun restore(candidate: File, pin: CharArray, secret: CharArray = charArrayOf(),
                        confirm: ConfirmRestore? = null) {
        processCopy(candidate, pin, true, secret, confirm)
    }

    suspend fun verify(candidate: File, pin: CharArray, secret: CharArray = charArrayOf()) =
        processCopy(candidate, pin, false, secret, null)

    // The input is always a disposable file, never the source selected by the user.
    private suspend fun processCopy(candidate: File, pin: CharArray, installCopy: Boolean, secret: CharArray, confirm: ConfirmRestore?): Int =
        try { checkCopy(candidate, pin, installCopy, secret, confirm) }
        finally { pin.fill('\u0000'); secret.fill('\u0000'); candidate.delete() }

    // Query metadata only. A join excludes photos of deleted entries and never loads the image blobs.
    private fun summary(db: DiaryDatabase): DiarySummary = db.openHelper.writableDatabase.query(
        """SELECT count(*), coalesce(sum(draft), 0), (SELECT count(*) FROM notebooks),
                  (SELECT count(*) FROM photos p JOIN entries e ON p.entryId = e.id WHERE e.deletedAt IS NULL),
                  min(createdAt), max(createdAt)
           FROM entries WHERE deletedAt IS NULL"""
    ).use { row ->
        check(row.moveToFirst())
        DiarySummary(row.getInt(0), row.getInt(1), row.getInt(2), row.getInt(3),
            if (row.isNull(4)) null else row.getLong(4), if (row.isNull(5)) null else row.getLong(5))
    }

    private suspend fun checkCopy(candidate: File, pin: CharArray, installCopy: Boolean, secret: CharArray, confirm: ConfirmRestore?): Int = withContext(Dispatchers.IO) {
        gate.withLock {
            val target = context.getDatabasePath("restore-check.db")
            var password: ByteArray? = null
            try {
                context.deleteDatabase("restore-check.db")
                target.parentFile?.mkdirs()
                requireSpace(requireNotNull(target.parentFile), 0)
                BackupCrypto.unpack(candidate, target, secret)
                val salt = salt(target)
                val key = PinCrypto.derive(pin, salt)
                val raw = try { PinCrypto.rawPassword(key, salt) } finally { key.fill(0) }
                password = raw
                val checking = BackupMeter.stage(tr("Проверка базы", "Checking database"))
                val checked = open("restore-check.db", raw)
                val count: Int
                val preview: RestorePreview?
                val settings: org.json.JSONObject?
                try {
                    val sql = checked.openHelper.writableDatabase
                    sql.query("PRAGMA integrity_check").use { c -> check(c.moveToFirst() && c.getString(0) == "ok") }
                    sql.query("PRAGMA foreign_key_check").use { c -> check(!c.moveToFirst()) }
                    settings = checked.entries().appearance()?.let { org.json.JSONObject(it) }
                    count = checked.entries().countActive()
                    preview = if (confirm == null) null else {
                        val incoming = summary(checked)
                        val current = _database.value?.let(::summary)
                        RestorePreview(incoming.entries, incoming.drafts, incoming.notebooks,
                            incoming.first, incoming.last, isSetup, incoming.photos, current)
                    }
                } finally { checked.close() }
                checking.checkActive()
                if (!installCopy) return@withLock count
                // Keep the checked file private until the user decides. No second download or swap.
                if (preview != null && confirm != null && !confirm(preview)) throw CancellationException()
                checking.checkActive()
                _database.value?.let { flush(it) }
                java.io.RandomAccessFile(target, "rw").use { it.fd.sync() }
                val journal = RestoreJournal(file)
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                BackupMeter.stage(tr("Установка копии", "Installing backup")).finish()
                val old = _database.value
                _database.value = null
                old?.close()
                rawKey?.fill(0)
                rawKey = null
                // Clear old credentials durably before switching databases.
                // SQLCipher can still verify the original PIN after a rollback.
                vault.clearPinMetadata()
                val jobs = context.getSharedPreferences("copy-center", Context.MODE_PRIVATE).edit()
                dev.mydiary.data.remote.Destination.entries.forEach { jobs.remove("auto$it") }
                check(jobs.commit())
                check(context.getSharedPreferences("backup-settings", Context.MODE_PRIVATE)
                    .edit().putBoolean("automatic", false).commit())
                try {
                    journal.prepare()
                    journal.install(target)
                    open("diary.db", raw).close()
                    journal.commit()
                } catch (failure: Throwable) {
                    journal.recover()
                    throw failure
                }
                pending.clear()
                checkpointed.clear()
                timing.value = null
                settings?.let { appearance.apply(it) }
                count
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val full = generateSequence<Throwable>(e) { it.cause }.any {
                    it is android.system.ErrnoException && it.errno == android.system.OsConstants.ENOSPC
                }
                if (full) throw IllegalStateException(tr("Недостаточно места для восстановления. Освободите место и повторите попытку.", "Free up space and try restoring again."), e)
                if (e is BackupException) throw e
                throw BackupException(backupFailure(e, opening = true), e)
            } finally { password?.fill(0); context.deleteDatabase("restore-check.db") }
        }
    }
}
