package dev.mydiary.presentation.viewmodel

import dev.mydiary.tr
import dev.mydiary.data.local.BackupMeter

import android.net.Uri
import dev.mydiary.data.remote.*
import dev.mydiary.data.local.DiarySession
import dev.mydiary.data.export.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.mydiary.domain.model.*
import dev.mydiary.domain.repository.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject

data class ExportProgress(val format: ExportFormat, val done: Int = 0, val total: Int? = null)

data class AppState(
    val review: RestorePreview? = null,
    val restoreId: Long = 0,
    val step: dev.mydiary.data.local.BackupStep? = null,
    val protectedNames: Set<String> = emptySet(),
    val lastVerified: String? = null,
    val lostKey: Boolean = false,
    val export: ExportProgress? = null,
    val transfer: ImportProgress? = null,
    val pattern: Boolean = false, val delaySeconds: Int = 0, val attempts: Int = 0,
    val protectedBackups: Boolean = false,
    val syncLinked: Boolean = false,
    val lastExchange: Pair<Long, String>? = null,
    val stores: Map<Destination, CopyStatus> = emptyMap(),
    val items: List<CopyItem> = emptyList(),
    val busy: Boolean = false, val message: String? = null, val biometric: Boolean = false,
    val automatic: Boolean = false, val lastBackup: Long = 0L, val backupError: String? = null,
    val signedIn: Boolean = false, val backups: List<DriveBackup> = emptyList(),
    val preview: ImportPreview? = null, val imported: Int? = null
)

@HiltViewModel
class AppViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val session: SessionRepository, driveProvider: java.util.Optional<BackupRepository>,
    private val center: BackupCenter, private val local: DiarySession,
    private val repository: DiaryRepository, private val importer: ImportRepository, private val files: DiaryFiles
) : ViewModel() {
    private val drive = driveProvider.orElse(null)
    private val _state = MutableStateFlow(AppState())
    val state = _state.asStateFlow()
    val backupHistory = local.history.recent
    val lastSave = local.history.lastSave
    fun clearBackupHistory() = local.history.clear()
    val pinTiming = session.pinTiming
    private val locking = MutableStateFlow(false)
    val unlocked = session.unlocked.combine(locking) { open, closing -> open && !closing }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val setup get() = session.isSetup
    private var refreshJob: Job? = null
    private var countdown: Job? = null
    init { refreshAccess(); refresh() }
    private fun refreshAccess() {
        countdown?.cancel()
        countdown = viewModelScope.launch {
            do {
                val left = ((local.vault.remainingMs() + 999) / 1000).toInt()
                _state.update { it.copy(pattern = local.vault.hasPattern(), delaySeconds = left,
                    attempts = local.vault.failedAttempts) }
                if (left > 0) delay(1000)
            } while (left > 0)
        }
    }
    fun patternLogin(path: String) = task { local.unlockPattern(path) }
    fun configurePattern(pin: String, path: String?) = task {
        try {
            local.configurePattern(pin.toCharArray(), path)
            message(if (path == null) tr("Вход по PIN включён", "PIN unlock enabled") else tr("Графический ключ сохранён", "Pattern saved"))
        } finally {
            if (local.vault.remainingMs() > 0) lock()
        }
    }
    fun biometricMiss(): Boolean {
        local.vault.failed()
        refreshAccess()
        return local.vault.remainingMs() > 0
    }
    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val settings = withContext(Dispatchers.IO) {
                AppState(lostKey = local.vault.backupKeyLost(), protectedBackups = local.vault.protectedBackups, syncLinked = local.vault.syncLinked(), lastExchange = center.lastExchange(), stores = Destination.entries.associateWith(center::status), biometric = session.biometricEnabled, automatic = drive?.automatic == true,
                    lastBackup = drive?.lastBackup ?: 0L, backupError = drive?.lastError, signedIn = drive?.signedIn() == true)
            }
            _state.update { it.copy(lostKey = settings.lostKey, protectedBackups = settings.protectedBackups, syncLinked = settings.syncLinked, lastExchange = settings.lastExchange, stores = settings.stores, biometric = settings.biometric, automatic = settings.automatic,
                lastBackup = settings.lastBackup, backupError = settings.backupError, signedIn = settings.signedIn) }
        }
    }
    fun message(text: String?) { _state.update { it.copy(message = text) } }
    private var lockGeneration = 0L
    private var pendingRestore: CompletableDeferred<Boolean>? = null
    fun decideRestore(accept: Boolean) { pendingRestore?.complete(accept) }

    // Resolve on Main so locking and answering the dialog cannot race each other.
    private fun restoreTask(action: suspend (ConfirmRestore) -> Unit) = backupTask {
        val generation = lockGeneration
        action { preview ->
            withContext(Dispatchers.Main.immediate) {
                if (generation != lockGeneration || locking.value) return@withContext false
                val response = CompletableDeferred<Boolean>()
                pendingRestore = response
                _state.update { it.copy(review = preview, step = null) }
                try { withTimeoutOrNull(120_000L) { response.await() } == true }
                finally {
                    pendingRestore = null
                    _state.update { it.copy(review = null) }
                }
            }
        }
    }

    private var activeMeter: BackupMeter? = null
    fun cancelBackup() { activeMeter?.cancel() }

    private suspend fun monitored(action: suspend () -> Unit) {
        val meter = BackupMeter { step -> _state.update { it.copy(step = step) } }
        activeMeter = meter
        try {
            dev.mydiary.data.local.BackupService.during(context) { BackupMeter.run(meter, action) }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            message(tr("Операция отменена", "Operation cancelled"))
        } finally {
            activeMeter = null
            _state.update { it.copy(step = null) }
        }
    }
    private fun backupTask(block: suspend () -> Unit) = task { monitored(block) }
    private fun task(block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { message(e.message ?: tr("Не удалось выполнить действие. Повторите попытку.", "Action failed. Try again.")) }
            finally { refreshAccess(); refresh(); _state.update { it.copy(busy = false) } }
        }
    }
    fun syncNow(code: String? = null, create: Boolean = false) = task {
        try { message(center.synchronize(code, create)) }
        catch (_: java.io.IOException) { message(tr("Ошибка связи или чтения файла. Проверьте WebDAV и повторите обмен.", "Connection or file error. Check WebDAV and retry sync.")) }
    }
    fun disconnectSync() = task {
        withContext(Dispatchers.IO) { local.vault.forgetSync() }
        message(tr("Устройство отключено. Файл на сервере сохранён.", "Device disconnected. The file remains on the server."))
    }
    suspend fun syncCode(): String? = withContext(Dispatchers.IO) {
        if (local.database.value == null) return@withContext null
        val key = local.vault.read("deviceSync") ?: return@withContext null
        try { DeviceSync.encode(key) } finally { key.fill(0) }
    }
    fun unlock(pin: String, confirmation: String?) = task { session.unlock(pin.toCharArray(), confirmation?.toCharArray()) }
    fun authenticated(action: suspend () -> Unit) = task { action() }
    fun disableBiometric() { session.disableBiometric(); refresh() }
    fun lock() {
        lockGeneration++
        decideRestore(false)
        locking.value = true
        if (state.value.transfer == null) resetImport()
        _state.update { it.copy(backups = emptyList(), items = emptyList()) }
        // Closing the database must finish even when Activity destruction clears this ViewModel.
        viewModelScope.launch(NonCancellable) { try { session.lock() } catch (e: Exception) { message(tr("Не удалось сохранить черновик. Освободите место и войдите снова.", "Could not save draft. Free up space and sign in again.")) } finally { locking.value = false } }
    }
    fun automatic(value: Boolean) { drive?.automatic = value; refresh() }
    fun loadAuthorizedBackups(load: suspend () -> List<DriveBackup>) = task {
        val backups = load(); _state.update { it.copy(backups = backups) }
        if (backups.isEmpty()) message(tr("Резервных копий пока нет", "No backups yet"))
    }
    fun repairBackups(pin: String, password: String) = task {
        try {
            center.changeProtection { local.repairBackupKey(pin.toCharArray(), password.toCharArray()) }
            message(tr("Новый ключ создан. Для старых копий сохраните прежний пароль.", "Key replaced. Keep the old password for earlier backups."))
        } finally { if (local.vault.remainingMs() > 0) lock() }
    }

    fun configureBackups(current: String, replacement: String?) = task {
        center.changeProtection { local.configureBackups(current.toCharArray(), replacement?.toCharArray()) }
        message(tr("Защита новых копий обновлена", "Protection updated for future backups"))
    }

    fun restore(backup: DriveBackup, pin: String, secret: String) = restoreTask { confirm ->
        local.restore(requireNotNull(drive).download(backup), pin.toCharArray(), secret.toCharArray(), confirm)
        restored()
    }
    private fun transfer(stage: String, action: suspend ((ImportProgress) -> Unit) -> Unit) {
        if (state.value.transfer != null) return
        _state.update { it.copy(transfer = ImportProgress(stage), message = null) }
        viewModelScope.launch {
            try {
                combine(local.database, state) { db, ui -> db != null && !ui.busy }.first { it }
                val latest = MutableStateFlow(ImportProgress(stage))
                // Coalesce background callbacks, including per-page updates, on the UI thread.
                val display = launch {
                    latest.collect { progress ->
                        _state.update { it.copy(transfer = progress) }
                        delay(80)
                    }
                }
                try { action { latest.value = it } } finally { display.cancel() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message(e.message ?: tr("Не удалось перенести записи. Проверьте файл и свободное место.", "Import failed. Check the file and available space."))
            } finally {
                _state.update { it.copy(transfer = null) }
            }
        }
    }

    fun parseImport(documentUri: List<String>) = transfer(tr("Подготовка файлов", "Preparing files")) { report ->
        resetImport()
        val preview = importer.preview(documentUri, report)
        _state.update { it.copy(preview = preview) }
    }
    fun setImportTime(id: String, hour: Int, minute: Int) {
        _state.update { state ->
            val preview = state.preview ?: return@update state
            if (state.busy) return@update state
            state.copy(preview = preview.copy(entries = preview.entries.map { entry ->
                if (entry.id != id) entry else {
                    val local = java.time.Instant.ofEpochMilli(entry.createdAt).atZone(java.time.ZoneId.systemDefault())
                    entry.copy(timeUnknown = false, createdAt = local.withHour(hour).withMinute(minute).withSecond(0).withNano(0).toInstant().toEpochMilli())
                }
            }))
        }
    }
    fun setImportMood(id: String, mood: Mood) {
        _state.update { state ->
            val preview = state.preview ?: return@update state
            if (state.busy || !preview.pdf || id in preview.fixedMoods) return@update state
            state.copy(preview = preview.copy(entries = preview.entries.map {
                if (it.id == id) it.copy(mood = mood, moodUnknown = false) else it
            }))
        }
    }
    fun importEntries(excluded: Set<String>) = transfer(tr("Подготовка записей", "Preparing entries")) { report ->
        val preview = requireNotNull(state.value.preview)
        val count = repository.importEntries(preview.entries.filterNot { it.id in excluded }) { done, total ->
            report(ImportProgress(tr("Сохранение записей", "Saving entries"), done, total))
        }
        _state.update { it.copy(preview = null, imported = count) }
        preview.close()
    }
    fun exportFile(uri: Uri, format: ExportFormat, onSaved: () -> Unit = {}) {
        if (state.value.export != null || state.value.busy) return
        _state.update { it.copy(export = ExportProgress(format), message = null) }
        viewModelScope.launch {
            try {
                suspend fun write() {
                    files.export(uri, format) { done, total ->
                        _state.update { it.copy(export = ExportProgress(format, done, total)) }
                    }
                    onSaved()
                    message(tr("Файл сохранён · ${format.label}", "File saved · ${format.label}"))
                }
                if (format == ExportFormat.BACKUP) monitored { write() } else write()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message(e.message ?: tr("Экспорт прерван. Проверьте место и доступ к файлу.", "Export interrupted. Check free space and file permissions."))
            } finally {
                _state.update { it.copy(export = null) }
            }
        }
    }
    fun restoreFile(uri: Uri, pin: String, secret: String) = restoreTask { confirm ->
        files.restore(uri, pin.toCharArray(), secret = secret.toCharArray(), confirm = confirm)
        restored()
    }
    private fun restored() {
        drive?.automatic = false
        Destination.entries.forEach { center.automatic(it, false) }
        _state.update { it.copy(restoreId = it.restoreId + 1, items = emptyList(), preview = null, imported = null, backups = emptyList()) }
        message(tr("Дневник восстановлен. Введите PIN копии. Автокопирование отключено.", "Diary restored. Enter the backup PIN. Automatic backups are off."))
    }
    fun signature() = drive?.signature().orEmpty()
    fun shareBackup(send: (android.content.Intent) -> Unit) = backupTask {
        val intent = files.shareBackup()
        if (local.database.value != null) send(intent)
    }
    fun chooseFolder(uri: Uri, d: Destination) = task { center.folder(uri, d); message(tr("Папка для копий подключена", "Backup folder connected")) }
    fun connect(address: String, login: String, password: String) = task {
        center.connect(address, login, password)
    }
    fun disconnect(d: Destination) = task { center.disconnect(d) }
    fun schedule(d: Destination, value: Boolean) { center.automatic(d, value); refresh() }
    fun keep(d: Destination, count: Int) { center.keep(d, count); refresh() }
    fun copyNow(d: Destination) = backupTask {
        center.backup(d)
        message(if (center.status(d).cleanupPending) tr("Копия проверена. Старые файлы удалить не удалось.", "Backup verified. Could not remove older files.")
            else tr("Копия сохранена. Контрольная сумма совпала", "Backup saved. Checksum matches"))
    }
    fun retryCleanup(d: Destination) = backupTask {
        center.retryCleanup(d)
        message(tr("Очистка завершена", "Cleanup complete"))
    }
    private fun updatePins(d: Destination) {
        _state.update { it.copy(protectedNames = center.protectedCopies(d), lastVerified = center.verifiedName(d)) }
    }
    fun togglePin(d: Destination, item: CopyItem) = task {
        center.togglePin(d, item)
        updatePins(d)
    }
    fun listCopies(d: Destination) = task {
        _state.update { it.copy(items = emptyList()) }
        val items = center.list(d)
        updatePins(d)
        _state.update { it.copy(items = items) }
    }
    private fun verified(count: Int) = message(tr("Копия проверена. Записей в дневнике — $count.", "Backup verified. Diary entries: $count."))
    suspend fun enhanced(d: Destination, item: CopyItem) = center.enhanced(d, item)
    suspend fun enhanced(item: DriveBackup) = requireNotNull(drive).enhanced(item)
    fun checkDrive(item: DriveBackup, pin: String, secret: String) = backupTask {
        verified(local.verify(requireNotNull(drive).download(item), pin.toCharArray(), secret.toCharArray()))
    }
    fun checkFile(uri: Uri, pin: String, secret: String, onChecked: (Int) -> Unit = {}) = backupTask {
        val count = files.restore(uri, pin.toCharArray(), true, secret.toCharArray())
        verified(count)
        onChecked(count)
    }
    fun useCopy(d: Destination, item: CopyItem, pin: String, verify: Boolean, secret: String) = restoreTask { confirm ->
        val count = center.useCopy(d, item, pin.toCharArray(), secret.toCharArray(), verify, confirm)
        updatePins(d)
        if (verify) verified(count) else restored()
    }
    fun resetImport() {
        val old = state.value.preview
        _state.update { it.copy(preview = null, imported = null) }
        old?.close()
    }

    override fun onCleared() {
        state.value.preview?.close()
        super.onCleared()
    }
}
