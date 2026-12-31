package dev.mydiary.data.local

import android.content.Context
import dev.mydiary.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.FileNotFoundException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

enum class BackupAction { SAVE, AUTO, SHARE, VERIFY, RESTORE }
enum class BackupPlace { FILE, ANDROID, LOCAL, CLOUD, DAV, DRIVE }
enum class BackupFailure {
    SPACE, ACCESS, NETWORK, MISSING, DAMAGED, OPEN, KEY, OTHER;

    fun hint() = when (this) {
        SPACE -> tr("Недостаточно места. Освободите память на устройстве и проверьте свободное место в хранилище.", "Free up space on the device and check the destination storage.")
        ACCESS -> tr("Доступ отозван. Выберите файл или подключите папку заново.", "Access revoked. Select the file or reconnect the folder.")
        NETWORK -> tr("Нет связи с сервером. Проверьте сеть и повторите попытку.", "Cannot reach the server. Check your connection and retry.")
        MISSING -> tr("Файл недоступен. Проверьте, не перемещён ли он, и выберите его заново.", "File unavailable. Check whether it moved and select it again.")
        DAMAGED -> tr("Копия неполная или повреждена. Загрузите её заново или выберите другую.", "The backup is incomplete or damaged. Download it again or choose another.")
        OPEN -> tr("Не удалось открыть копию. Проверьте PIN и, для .mydiary, пароль на момент создания копии. Если данные верны, выберите другую копию.", "Cannot open backup. Check the original PIN and, for .mydiary, the backup password. If correct, try another copy.")
        KEY -> tr("Ключ недоступен. Откройте «Защита» и создайте новый ключ для будущих копий.", "Key unavailable. Open Protection to replace the key for future backups.")
        OTHER -> tr("Операция не завершена. Проверьте доступ к хранилищу и повторите попытку.", "Operation incomplete. Check storage access and try again.")
    }
}

internal class BackupException(val issue: BackupFailure, cause: Throwable? = null) :
    IllegalStateException(issue.hint(), cause)

internal fun backupFailure(error: Throwable, opening: Boolean = false): BackupFailure {
    for (cause in generateSequence(error) { it.cause }) {
        when (cause) {
            is BackupException -> return cause.issue
            is android.system.ErrnoException -> if (cause.errno == android.system.OsConstants.ENOSPC) return BackupFailure.SPACE
            is android.database.sqlite.SQLiteFullException -> return BackupFailure.SPACE
            is FileNotFoundException -> return BackupFailure.MISSING
            is SecurityException -> return BackupFailure.ACCESS
            is SocketTimeoutException, is UnknownHostException, is java.net.ConnectException -> return BackupFailure.NETWORK
            is java.io.EOFException -> return BackupFailure.DAMAGED
            is java.security.GeneralSecurityException -> return BackupFailure.KEY
        }
        if (cause is IOException && cause.message?.contains("ENOSPC") == true) return BackupFailure.SPACE
    }
    return if (opening) BackupFailure.OPEN else BackupFailure.OTHER
}

data class BackupEvent(val time: Long, val action: BackupAction, val place: BackupPlace,
    val bytes: Long, val enhanced: Boolean?, val failure: BackupFailure?, val cleanupPending: Boolean = false) {
    val saved get() = failure == null && (action == BackupAction.SAVE || action == BackupAction.AUTO)
    internal fun encode() = listOf(time, action, place, bytes, enhanced ?: "-", failure ?: "-", cleanupPending).joinToString("|")
    companion object {
        internal fun decode(line: String): BackupEvent? = runCatching {
            val fields = line.split('|')
            require(fields.size in 6..7)
            BackupEvent(fields[0].toLong(), BackupAction.valueOf(fields[1]), BackupPlace.valueOf(fields[2]),
                fields[3].toLong(), fields[4].toBooleanStrictOrNull(), fields[5].takeUnless { it == "-" }?.let(BackupFailure::valueOf), fields.getOrNull(6) == "true")
        }.getOrNull()
    }
}

// Local metadata only. Never store file paths, URLs, credentials, journal text or exception messages.
internal class BackupHistory(context: Context) {
    private val prefs = context.getSharedPreferences("backup-events", Context.MODE_PRIVATE)
    private val events = MutableStateFlow(prefs.getString("recent", "").orEmpty().lineSequence()
        .mapNotNull(BackupEvent::decode).take(50).toList())
    val recent = events.asStateFlow()
    private val latest = MutableStateFlow(prefs.getString("lastSave", null)?.let(BackupEvent::decode)
        ?: events.value.firstOrNull { it.saved })
    val lastSave = latest.asStateFlow()

    @Synchronized private fun save(items: List<BackupEvent>) {
        val saved = items.firstOrNull()?.takeIf { it.saved } ?: latest.value
        prefs.edit().putString("recent", items.joinToString("\n") { it.encode() })
            .putString("lastSave", saved?.encode()).apply()
        latest.value = saved
        events.value = items
    }
    fun clear() = save(emptyList())
    @Synchronized fun add(action: BackupAction, place: BackupPlace, bytes: Long = 0,
                          enhanced: Boolean? = null, failure: BackupFailure? = null, cleanupPending: Boolean = false) {
        val event = BackupEvent(System.currentTimeMillis(), action, place, bytes, enhanced, failure, cleanupPending)
        save(listOf(event) + events.value.take(49))
    }

    suspend fun <T> track(action: BackupAction, place: BackupPlace, block: suspend () -> T): T {
        try { return block() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            val issue = backupFailure(e, action == BackupAction.VERIFY || action == BackupAction.RESTORE)
            add(action, place, failure = issue)
            if (e is IOException || e is SecurityException || issue == BackupFailure.KEY)
                throw IllegalStateException(issue.hint(), e)
            throw e
        }
    }
}
