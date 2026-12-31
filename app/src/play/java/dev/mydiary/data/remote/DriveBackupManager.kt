package dev.mydiary.data.remote

import dev.mydiary.tr
import dev.mydiary.data.local.BackupAction
import dev.mydiary.data.local.BackupPlace

import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit
import android.accounts.Account
import com.google.android.gms.auth.api.identity.*
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.tasks.await
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.Scope
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.mydiary.data.local.DiarySession
import dev.mydiary.domain.model.DriveBackup
import dev.mydiary.domain.repository.BackupRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

class DriveAuthException : IOException(tr("Не удалось авторизоваться в Google. Войдите заново и предоставьте доступ к Drive.", "Google authorization failed. Sign in again and allow Drive access."))

@Suppress("DEPRECATION") // Read the old account when upgrading an existing installation.
@Singleton
class DriveBackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val http: OkHttpClient,
    private val session: DiarySession
) : BackupRepository {
    companion object {
        private const val APP_DATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        private const val API = "https://www.googleapis.com/drive/v3/files"
        private const val FOLDER = "application/vnd.google-apps.folder"
    }
    private val gate = Mutex()
    private fun authenticationFailed(): Nothing {
        prefs.edit().putBoolean("authorized", false).apply()
        throw DriveAuthException()
    }
    private val prefs = context.getSharedPreferences("backup-settings", Context.MODE_PRIVATE)
    override var automatic: Boolean
        get() = prefs.getBoolean("automatic", false)
        set(v) { prefs.edit().putBoolean("automatic", v).apply() }
    override val lastBackup: Long get() = prefs.getLong("last-backup", 0)
    override val lastError: String? get() = prefs.getString("last-error", null)
    fun recordError(message: String?) { prefs.edit().putString("last-error", message).apply() }
    fun request(usePreviousAccount: Boolean = true, legacy: Boolean = false): AuthorizationRequest {
        val account = prefs.getString("account", null)?.let { Account(it, "com.google") }
            ?: if (!prefs.contains("authorized")) GoogleSignIn.getLastSignedInAccount(context)?.account else null
        val scopes = mutableListOf(Scope(APP_DATA_SCOPE))
        if (legacy || (usePreviousAccount && prefs.getBoolean("legacy", false))) scopes.add(Scope(DRIVE_FILE_SCOPE))
        return AuthorizationRequest.builder().setRequestedScopes(scopes).apply {
            if (usePreviousAccount && account != null) setAccount(account)
        }.build()
    }

    fun authorized(result: AuthorizationResult, connecting: Boolean = false): String {
        val token = result.accessToken
        if (token.isNullOrBlank() || APP_DATA_SCOPE !in result.grantedScopes) authenticationFailed()
        val account = result.toGoogleSignInAccount()?.account
        prefs.edit().putBoolean("authorized", true).remove("last-error").apply {
            putString("account", account?.name ?: if (connecting) null else prefs.getString("account", null))
            putBoolean("legacy", DRIVE_FILE_SCOPE in result.grantedScopes)
        }.apply()
        return token
    }

    override fun signedIn() = if (prefs.contains("authorized")) prefs.getBoolean("authorized", false)
        else GoogleSignIn.getLastSignedInAccount(context) != null

    private suspend fun token(): String {
        val result = try { Identity.getAuthorizationClient(context).authorize(request()).await() }
        catch (e: ApiException) { throw IOException(authorizationError(e), e) }
        if (result.hasResolution()) authenticationFailed()
        return authorized(result)
    }

    fun authorizationError(error: Exception): String = when ((error as? ApiException)?.statusCode) {
        10 -> tr("Google OAuth (10). Проверьте регистрацию Android-клиента. ", "Google OAuth (10). Check Android client registration. ") + signature()
        17 -> tr("Google Play Services недоступны. Проверьте сервисы Google на устройстве.", "Google Play Services unavailable. Check Google services on your device.")
        7 -> tr("Нет связи с Google. Проверьте подключение к интернету.", "Could not reach Google. Check your internet connection.")
        16, 12501 -> tr("Подключение Google Drive отменено.", "Google Drive connection canceled.")
        else -> "Google Drive: " + ((error as? ApiException)?.status?.let { "${it.statusCode} · ${it.statusMessage.orEmpty()}" }
            ?: error.localizedMessage.orEmpty())
    }
    override fun schedule() {
        val work = PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresBatteryNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("daily-backup", ExistingPeriodicWorkPolicy.KEEP, work)
    }

    override fun signature(): String {
        val hash = runCatching {
            val cert = context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNATURES)
                .signatures!!.first().toByteArray()
            java.security.MessageDigest.getInstance("SHA-1").digest(cert).joinToString(":") { "%02X".format(it) }
        }.getOrDefault(tr("недоступна", "unavailable"))
        return "${context.packageName} · SHA-1 $hash"
    }
    private fun execute(request: Request, token: String): Response {
        val response = try {
            http.newCall(request.newBuilder().header("Authorization", "Bearer $token").build()).execute()
        } catch (e: IOException) { throw IOException(tr("Нет подключения к Google Drive. Проверьте интернет и повторите позже.", "Google Drive unavailable. Check your connection and try later."), e) }
        if (!response.isSuccessful) {
            val code = response.code
            val reason = response.use { runCatching { JSONObject(it.body?.string().orEmpty()).getJSONObject("error").getJSONArray("errors").getJSONObject(0).getString("reason") }.getOrNull() }
            if (code == 401 || reason == "insufficientPermissions") {
                runCatching { GoogleAuthUtil.clearToken(context, token) }
                authenticationFailed()
            }
            if (reason == "accessNotConfigured") throw IOException(tr("Включите Google Drive API в проекте Google Cloud этого приложения.", "Enable the Google Drive API in the app’s Google Cloud project."))
            throw IOException("Google Drive: HTTP $code" + (reason?.let { " · $it" } ?: ""))
        }
        return response
    }
    private fun json(request: Request, token: String): JSONObject = execute(request, token).use { response ->
        JSONObject(requireNotNull(response.body).string())
    }
    private fun list(token: String, query: String, space: String = "drive"): List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        var page: String? = null
        do {
            val url = API.toHttpUrl().newBuilder().addQueryParameter("q", query).addQueryParameter("spaces", space)
                .addQueryParameter("fields", "nextPageToken,files(id,name,createdTime)")
                .addQueryParameter("pageSize", "100").addQueryParameter("orderBy", "createdTime desc")
            page?.let { url.addQueryParameter("pageToken", it) }
            val data = json(Request.Builder().url(url.build()).build(), token)
            val array = data.optJSONArray("files") ?: JSONArray()
            for (i in 0 until array.length()) result += array.getJSONObject(i)
            page = data.optString("nextPageToken").takeIf { it.isNotBlank() }
        } while (page != null)
        return result
    }
    private fun legacyFolder(token: String, name: String, parent: String) =
        list(token, "trashed = false and mimeType = '$FOLDER' and name = '$name' and '$parent' in parents").firstOrNull()?.getString("id")

    override suspend fun backup() = backup(null)
    suspend fun backup(grantedToken: String?) = withContext(Dispatchers.IO) {
        gate.withLock {
            val token = grantedToken ?: token()
            val folder = "appDataFolder"
            val snapshot = session.snapshot()
            try {
                val name = "diary_backup_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.${snapshot.extension}"
                val metadata = JSONObject().put("name", name).put("parents", JSONArray().put(folder))
                val body = MultipartBody.Builder().setType("multipart/related".toMediaType())
                    .addPart(metadata.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
                    .addPart(snapshot.asRequestBody("application/octet-stream".toMediaType())).build()
                val uploaded = json(Request.Builder().url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,md5Checksum,size")
                    .post(body).build(), token)
                val md5 = java.security.MessageDigest.getInstance("MD5")
                snapshot.inputStream().use { input ->
                    val buffer = ByteArray(65536)
                    while (true) { val n = input.read(buffer); if (n < 0) break; md5.update(buffer, 0, n) }
                }
                check(uploaded.optLong("size") == snapshot.length() &&
                    uploaded.optString("md5Checksum") == md5.digest().joinToString("") { "%02x".format(it) }) {
                    tr("Google Drive не подтвердил целостность копии", "Google Drive could not verify backup integrity")
                }
                session.history.add(BackupAction.SAVE, BackupPlace.DRIVE, snapshot.length(), snapshot.extension == "mydiary")
                prefs.edit().putLong("last-backup", System.currentTimeMillis()).remove("last-error").apply()
            } finally { snapshot.delete() }
        }
    }
    override suspend fun backups() = backups(null)
    suspend fun backups(grantedToken: String?): List<DriveBackup> = withContext(Dispatchers.IO) {
        gate.withLock {
            val token = grantedToken ?: token()
            val current = list(token, "trashed = false", "appDataFolder")
            val legacy = if (prefs.getBoolean("legacy", false))
                legacyFolder(token, "MyDiary", "root")?.let { legacyFolder(token, "Backups", it) } else null
            (current + legacy?.let { list(token, "trashed = false and '$it' in parents and mimeType != '$FOLDER'") }.orEmpty())
                .sortedByDescending { it.optString("createdTime") }
                .filter { it.getString("name").matches(Regex("diary_backup_[0-9]{8}_[0-9]{6}\\.(?:db|mydiary)")) }
                .map { DriveBackup(it.getString("id"), it.getString("name"), it.optString("createdTime")) }
        }
    }
    override suspend fun restore(backup: DriveBackup, pin: CharArray) {
        val file = try { download(backup) } catch (e: Exception) { pin.fill('\u0000'); throw e }
        try { session.restore(file, pin) } finally { file.delete(); pin.fill('\u0000') }
    }
    override suspend fun enhanced(backup: DriveBackup) = withContext(Dispatchers.IO) {
        gate.withLock {
            require(backup.id.matches(Regex("[A-Za-z0-9_-]+")))
            val request = Request.Builder().url("$API/${backup.id}?alt=media").header("Range", "bytes=0-50").build()
            execute(request, token()).use { response ->
                val body = requireNotNull(response.body)
                val size = if (response.code == 206) response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                    else body.contentLength().takeIf { it > 0 }
                dev.mydiary.data.export.BackupHeader.inspect(backup.name, size, body.byteStream()).enhanced
            }
        }
    }
    override suspend fun download(backup: DriveBackup): File = withContext(Dispatchers.IO) {
        gate.withLock {
            require(backup.id.matches(Regex("[A-Za-z0-9_-]+")))
            val token = token()
            val file = File.createTempFile("restore-download-", ".db", context.cacheDir)
            try {
                execute(Request.Builder().url("$API/${backup.id}?alt=media").build(), token).use { response ->
                    val body = requireNotNull(response.body)
                    require(body.contentLength() <= dev.mydiary.data.local.BackupCrypto.MAX_BYTES) { tr("Файл резервной копии слишком большой", "Backup file too large") }
                    body.byteStream().use { input -> file.outputStream().use { output ->
                        val buffer = ByteArray(8192); var total = 0L
                        while (true) { val n = input.read(buffer); if (n < 0) break
                            total += n; require(total <= dev.mydiary.data.local.BackupCrypto.MAX_BYTES) { tr("Файл резервной копии слишком большой", "Backup file too large") }; output.write(buffer, 0, n)
                        }
                    } }
                }
                require(file.length() >= 4096) { tr("Повреждённая резервная копия", "Damaged backup") }
                file
            } catch (e: Exception) { file.delete(); throw e }
        }
    }
}
