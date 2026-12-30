package dev.mydiary.data.remote

import dev.mydiary.tr

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.*
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.mydiary.data.local.DiarySession
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import org.json.JSONArray
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface BackupDependencies { fun center(): BackupCenter }

data class CopyStatus(val configured: Boolean, val automatic: Boolean, val last: Long, val error: String?, val keep: Int, val folder: String? = null)

@Singleton
class BackupCenter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val session: DiarySession,
    private val http: OkHttpClient
) {
    private val prefs = context.getSharedPreferences("copy-center", Context.MODE_PRIVATE)
    private val gate = Mutex()
    private val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    private val owner by lazy {
        prefs.getString("owner", null) ?: CopyNames.owner().also { prefs.edit().putString("owner", it).apply() }
    }
    fun status(d: Destination) = CopyStatus(prefs.contains(d.name), prefs.getBoolean("auto$d", false),
        prefs.getLong("last$d", 0), prefs.getString("error$d", null), prefs.getInt("keep$d", 7), prefs.getString("label$d", null))

    private fun store(d: Destination): CopyStore {
        val value = checkNotNull(prefs.getString(d.name, null)) { tr("Сначала настройте папку", "Set up a folder first") }
        if (d != Destination.DAV) return TreeStore(context.contentResolver, Uri.parse(value))
        val bytes = checkNotNull(session.vault.read("dav")) { tr("Настройте WebDAV заново", "Set up WebDAV again") }
        val config = try { JSONArray(bytes.decodeToString()) } finally { bytes.fill(0) }
        return DavStore(http, config.getString(0), config.getString(1), config.getString(2))
    }

    private fun configured(d: Destination, value: String?, label: String? = null) {
        prefs.edit().putString(d.name, value).putString("label$d", label).remove("error$d").remove("last$d").remove("auto$d").apply()
        WorkManager.getInstance(context).cancelUniqueWork("daily-$d")
    }

    suspend fun folder(uri: Uri, d: Destination = Destination.LOCAL) = withContext(Dispatchers.IO) {
        require(d != Destination.DAV)
        gate.withLock {
            val old = prefs.getString(d.name, null)
            val other = if (d == Destination.LOCAL) Destination.CLOUD else Destination.LOCAL
            require(prefs.getString(other.name, null) != uri.toString()) {
                tr("Эта папка уже подключена. Выберите другую папку.", "Folder already connected. Choose another folder.")
            }
            val name = try {
                context.contentResolver.takePersistableUriPermission(uri, flags)
                val tree = TreeStore(context.contentResolver, uri)
                val label = tree.writableName()
                tree.list()
                label
            } catch (e: Exception) {
                if (old != uri.toString()) release(uri)
                throw IllegalStateException(tr("Нет постоянного доступа к папке. Используйте «Отправить в облако» или WebDAV.", "Persistent folder access unavailable. Use Share to cloud or WebDAV."), e)
            }
            if (old != uri.toString()) {
                configured(d, uri.toString(), name)
                if (old != null) release(Uri.parse(old))
            }
        }
    }

    private fun release(uri: Uri) { runCatching { context.contentResolver.releasePersistableUriPermission(uri, flags) } }

    suspend fun connect(address: String, login: String, password: String) = withContext(Dispatchers.IO) {
        gate.withLock {
            require(login.isNotBlank() && ':' !in login && password.isNotEmpty()) { tr("Введите логин и пароль приложения", "Enter your username and app password") }
            val dav = DavStore(http, address, login, password)
            try { dav.list() } catch (e: Exception) { throw IllegalStateException(reason(e), e) }
            val bytes = JSONArray(listOf(address.trim(), login, password)).toString().encodeToByteArray()
            try { session.vault.seal("dav", bytes) } finally { bytes.fill(0) }
            session.vault.forgetSync()
            configured(Destination.DAV, "connected")
        }
    }

    suspend fun disconnect(d: Destination) = withContext(Dispatchers.IO) {
        gate.withLock {
            if (d == Destination.DAV) session.vault.forgetDav()
            else prefs.getString(d.name, null)?.let { release(Uri.parse(it)) }
            configured(d, null)
        }
    }

    fun automatic(d: Destination, enabled: Boolean) {
        val manager = WorkManager.getInstance(context)
        prefs.edit().putBoolean("auto$d", enabled).apply()
        if (!enabled) { manager.cancelUniqueWork("daily-$d"); return }
        val job = PeriodicWorkRequestBuilder<CopyWorker>(1, TimeUnit.DAYS)
            .setInputData(workDataOf("target" to d.name))
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).apply {
                if (d != Destination.LOCAL) setRequiredNetworkType(NetworkType.UNMETERED)
            }.build()).build()
        manager.enqueueUniquePeriodicWork("daily-$d", ExistingPeriodicWorkPolicy.KEEP, job)
    }

    fun keep(d: Destination, count: Int) {
        require(count in listOf(3, 7, 14))
        prefs.edit().putInt("keep$d", count).apply()
    }

    private fun reason(e: Exception) = when (e) {
        is IllegalStateException, is IllegalArgumentException -> e.message ?: tr("Не удалось обработать копию", "Could not process backup")
        is SecurityException -> tr("Доступ отозван. Настройте папку заново.", "Access revoked. Set up the folder again.")
        is javax.net.ssl.SSLException -> tr("Не удалось проверить сертификат сервера", "Could not verify the server certificate")
        else -> tr("Проверьте доступ к папке, свободное место и подключение", "Check folder access, free space and connection")
    }

    private suspend fun <T> operation(d: Destination, block: suspend (CopyStore) -> T): T = withContext(Dispatchers.IO) {
        gate.withLock {
            try { block(store(d)) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val text = reason(e)
                prefs.edit().putString("error$d", text).apply()
                throw IllegalStateException(text, e)
            }
        }
    }

    fun lastExchange(): Pair<Long, String>? {
        if (!session.vault.syncLinked()) return null
        val report = prefs.getString("syncReport", null) ?: return null
        return prefs.getLong("syncTime", 0L) to report
    }

    suspend fun synchronize(code: String?, create: Boolean): String = withContext(Dispatchers.IO) {
        gate.withLock {
            val secret = if (code != null) DeviceSync.parse(code)
                else checkNotNull(session.vault.read("deviceSync")) { tr("Сначала подключите устройство", "Link a device first") }
            try {
                val result = DeviceSync(session, store(Destination.DAV) as DavStore).exchange(secret, create)
                if (code != null) session.vault.seal("deviceSync", secret)
                // Only counts from a completed exchange. Never store the pairing code here.
                prefs.edit().putLong("syncTime", System.currentTimeMillis()).putString("syncReport", result).apply()
                result
            } finally { secret.fill(0) }
        }
    }

    suspend fun backup(d: Destination, scheduled: Boolean = false) = operation(d) { store ->
        if (scheduled && !status(d).automatic) return@operation
        val owner = if (d == Destination.CLOUD) {
            prefs.getString("cloudOwner", null) ?: CopyNames.owner().also { prefs.edit().putString("cloudOwner", it).apply() }
        } else this.owner
        val file = session.snapshot()
        try {
            val digest = file.inputStream().use { it.transferChecked() }
            val now = System.currentTimeMillis()
            val item = store.put("Diary-$now-$owner-$digest.${file.extension}", file)
            store.read(item)
            currentCoroutineContext().ensureActive()
            val listing = store.list()
            check(listing.any { it.name == item.name }) { tr("Файл не появился в папке", "File missing from folder") }
            prefs.edit().putLong("last$d", now).remove("error$d").apply()
            // Never prune another installation's backups or the freshly verified file.
            CopyNames.expired(listing, owner, status(d).keep).filter { it.time < now }.forEach {
                currentCoroutineContext().ensureActive()
                store.remove(it)
            }
        } finally { file.delete() }
    }

    suspend fun list(d: Destination) = operation(d) { it.list().sortedByDescending(CopyItem::time) }

    suspend fun download(d: Destination, item: CopyItem) = operation(d) { store ->
        check(item in store.list()) { tr("Копия больше недоступна", "Backup no longer available") }
        val temp = File.createTempFile("verified-", ".db", context.cacheDir)
        try {
            temp.outputStream().use { store.read(item, it) }
            temp
        } catch (e: Exception) { temp.delete(); throw e }
    }
}

class CopyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val target = Destination.valueOf(inputData.getString("target") ?: return Result.failure())
        val center = EntryPointAccessors.fromApplication(applicationContext, BackupDependencies::class.java).center()
        if (!center.status(target).automatic) return Result.success()
        return try { center.backup(target, true); Result.success() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { if (runAttemptCount < 3) Result.retry() else Result.failure() }
    }
}
