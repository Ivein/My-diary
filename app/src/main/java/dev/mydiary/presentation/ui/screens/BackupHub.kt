package dev.mydiary.presentation.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mydiary.BuildConfig
import dev.mydiary.data.local.*
import dev.mydiary.data.remote.*
import dev.mydiary.presentation.viewmodel.AppState
import dev.mydiary.presentation.viewmodel.AppViewModel
import dev.mydiary.tr
import java.text.DateFormat
import java.util.Date

private fun stamp(time: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))
private fun BackupPlace.label() = when (this) {
    BackupPlace.FILE -> tr("Файл", "File")
    BackupPlace.ANDROID -> "Android"
    BackupPlace.DRIVE -> "Google Drive"
    else -> Destination.valueOf(name).title
}
private fun BackupEvent.details() = listOfNotNull(place.label(),
    enhanced?.let { if (it) ".mydiary" else ".db" },
    when {
        bytes <= 0 -> null
        bytes < 1048576 -> "${(bytes + 1023) / 1024} " + tr("КиБ", "KiB")
        bytes < 1073741824 -> "%.1f ".format(bytes / 1048576.0) + tr("МиБ", "MiB")
        else -> "%.2f ".format(bytes / 1073741824.0) + tr("ГиБ", "GiB")
    }).joinToString(" · ")

@Composable
internal fun BackupHub(bounds: Modifier, state: AppState, app: AppViewModel,
    transferPhone: () -> Unit, save: () -> Unit, localRestore: () -> Unit, folder: (Destination) -> Unit, browse: (Destination) -> Unit,
    automatic: (Boolean) -> Unit, signIn: () -> Unit, backup: () -> Unit, restore: () -> Unit) {
    val events by app.backupHistory.collectAsStateWithLifecycle()
    val lastSave by app.lastSave.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var clear by remember { mutableStateOf(false) }
    val activity = androidx.activity.compose.LocalActivity.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    Column(bounds) {
        TabRow(tab) {
            listOf(tr("Обзор", "Overview"), tr("История", "History"), tr("Защита", "Protection")).forEachIndexed { index, title ->
                Tab(tab == index, onClick = { tab = index }, text = { Text(title) })
            }
        }
        key(tab) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (tab) {
                    0 -> {
                        item {
                            BackupSummary(state, lastSave, save, localRestore, { tab = 2 }) {
                                app.shareBackup { intent ->
                                    if (activity != null && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                                        try { activity.startActivity(android.content.Intent.createChooser(intent, tr("Куда сохранить копию", "Save backup to"))) }
                                        catch (_: android.content.ActivityNotFoundException) { app.message(tr("Выберите «Сохранить зашифрованную копию»", "Choose Save encrypted backup")) }
                                    }
                                }
                            }
                        }
                        item {
                            OutlinedButton(transferPhone, Modifier.fillMaxWidth(), enabled = !state.busy && state.export == null) {
                                Icon(Icons.Rounded.PhoneAndroid, null)
                                Spacer(Modifier.width(8.dp))
                                Text(tr("Перенос на другой телефон", "Move to another phone"))
                            }
                        }
                        item { Text(tr("Папки и расписание", "Folders and schedule"), style = MaterialTheme.typography.titleMedium) }
                        items(Destination.entries.toList(), key = { it.name }) { d ->
                            state.stores[d]?.let { DestinationCard(d, it, state, app, folder, browse) }
                        }
                        if (BuildConfig.HAS_DRIVE) item { DriveCard(state, app, automatic, signIn, backup, restore) }
                    }
                    1 -> {
                        item {
                            Text(if (events.isEmpty()) tr("История пока пуста. Создайте или проверьте копию на вкладке «Обзор».",
                                "No history yet. Create or check a backup in Overview.")
                            else tr("Последние 50 операций на этом устройстве. Список файлов доступен в подключённых папках.",
                                "Last 50 operations on this device. Open a connected folder to see its files."),
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                        items(events) { HistoryRow(it) }
                        if (events.isNotEmpty()) item {
                            TextButton({ clear = true }) { Text(tr("Очистить историю", "Clear history")) }
                        }
                    }
                    else -> item { BackupProtection(state.protectedBackups, state.busy, app::configureBackups, state.lostKey, app::repairBackups) }
                }
            }
        }
    }
    if (clear) AlertDialog(onDismissRequest = { clear = false },
        title = { Text(tr("Очистить историю?", "Clear history?")) },
        text = { Text(tr("Файлы, закрепления и отметка о последнем сохранении останутся.", "Backup files, pins and the last save details will be kept.")) },
        confirmButton = { TextButton({ app.clearBackupHistory(); clear = false }) { Text(tr("Очистить", "Clear")) } },
        dismissButton = { TextButton({ clear = false }) { Text(tr("Отмена", "Cancel")) } })
}

@Composable
private fun BackupSummary(state: AppState, saved: BackupEvent?, save: () -> Unit,
                          restore: () -> Unit, protection: () -> Unit, share: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val latest = maxOf(saved?.time ?: 0L, state.lastBackup, state.stores.values.maxOfOrNull { it.last } ?: 0L)
    val enabled = !state.busy && !state.lostKey && state.export == null
    Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = colors.primaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Backup, null, Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Text(tr("Последнее сохранение", "Last save"), style = MaterialTheme.typography.labelLarge)
            }
            Text(if (latest == 0L) tr("Нет сведений о копиях", "No backup recorded") else stamp(latest),
                style = MaterialTheme.typography.titleLarge)
            if (saved != null && latest == saved.time) Text(saved.details(), style = MaterialTheme.typography.bodyMedium)
            if (state.lostKey) Text(BackupFailure.KEY.hint(), color = colors.error)
            TextButton(protection, contentPadding = PaddingValues(0.dp)) {
                Icon(Icons.Rounded.Lock, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (state.protectedBackups) tr("Новые копии · PIN и пароль", "New backups · PIN and password")
                    else tr("Новые копии · PIN", "New backups · PIN"))
                Icon(Icons.Rounded.ChevronRight, null)
            }
            Button(save, Modifier.fillMaxWidth(), enabled = enabled) { Text(tr("Сохранить зашифрованную копию", "Save encrypted backup")) }
            OutlinedButton(restore, Modifier.fillMaxWidth(), enabled = !state.busy && state.export == null) {
                Icon(Icons.Rounded.Restore, null)
                Spacer(Modifier.width(8.dp))
                Text(tr("Восстановить из файла", "Restore from file"))
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    TextButton(share, Modifier.fillMaxWidth(), enabled = enabled) {
        Icon(Icons.Rounded.CloudUpload, null)
        Spacer(Modifier.width(8.dp))
        Text(tr("Отправить в облако", "Share to cloud"))
    }
    Text(tr("Проверьте завершение загрузки в выбранном приложении. Копия содержит все дневники и вложения.",
        "Check upload completion in the receiving app. A backup includes all diaries and attachments."),
        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
}

@Composable
private fun HistoryRow(event: BackupEvent) {
    val title = when (event.action) {
        BackupAction.SAVE -> tr("Сохранение", "Save")
        BackupAction.AUTO -> tr("Автокопирование", "Scheduled backup")
        BackupAction.SHARE -> tr("Подготовка к отправке", "Prepare to share")
        BackupAction.VERIFY -> tr("Проверка", "Verification")
        BackupAction.RESTORE -> tr("Восстановление", "Restore")
    }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(when {
                event.failure != null -> Icons.Rounded.ErrorOutline
                event.action == BackupAction.SHARE -> Icons.Rounded.Share
                else -> Icons.Rounded.CheckCircle
            }, if (event.failure == null) tr("Готово", "Completed") else tr("Ошибка", "Failed"),
                tint = if (event.failure != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(stamp(event.time), style = MaterialTheme.typography.bodyMedium)
                Text(event.details(), style = MaterialTheme.typography.bodySmall)
                if (event.cleanupPending) Text(tr("Копия проверена. Очистка не завершилась.", "Backup verified. Cleanup did not finish."))
                event.failure?.let { Text(it.hint(), color = MaterialTheme.colorScheme.error) }
                if (event.action == BackupAction.SHARE && event.failure == null)
                    Text(tr("Загрузка не подтверждена", "Upload not confirmed"), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun DestinationCard(d: Destination, status: CopyStatus, state: AppState, app: AppViewModel,
                            folder: (Destination) -> Unit, browse: (Destination) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val local = d == Destination.LOCAL
    val cloud = d == Destination.CLOUD
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        ListItem(modifier = Modifier.clickable { expanded = !expanded },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            leadingContent = { Icon(if (local) Icons.Rounded.FolderOpen else if (cloud) Icons.Rounded.Cloud else Icons.Rounded.Storage, null) },
            headlineContent = { Text(d.title) },
            supportingContent = {
                Text(when {
                    status.cleanupPending || status.error != null -> tr("Требуется внимание", "Needs attention")
                    !status.configured -> tr("Подключить", "Connect")
                    status.automatic -> tr("Ежедневно", "Daily")
                    else -> tr("Вручную", "Manual")
                }, color = if (status.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            },
            trailingContent = { Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                if (expanded) tr("Свернуть", "Collapse") else tr("Развернуть", "Expand")) })
        if (expanded) Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (status.cleanupPending) {
                Text(tr("Копия сохранена. Старые файлы удалить не удалось.", "Backup saved. Could not remove older files."))
                OutlinedButton({ app.retryCleanup(d) }, enabled = !state.busy) {
                    Text(tr("Повторить очистку", "Retry cleanup"))
                }
            }
            status.folder?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            Text(if (local) tr("Выберите папку для зашифрованных копий. Для защиты от потери телефона храните копию и вне устройства.", "Choose a folder for encrypted backups. Keep a copy off your phone in case you lose it.")
                else if (cloud) tr("Выберите папку облачного приложения с постоянным доступом. Если сервис не показан, используйте «Отправить в облако» или WebDAV. Автокопирование идёт в сети без тарификации.", "Choose a cloud folder with persistent access. If unavailable, use Share to cloud or WebDAV. Automatic backups use unmetered networks.")
                else tr("Для автоматических копий укажите HTTPS-адрес папки WebDAV и пароль приложения. Копирование идёт в сети без тарификации.", "Enter a WebDAV folder HTTPS URL and app password. Automatic backups use unmetered networks."),
                style = MaterialTheme.typography.bodyMedium)
            if (!status.configured) {
                OutlinedButton({ if (local || cloud) folder(d) else browse(d) }, Modifier.fillMaxWidth(), enabled = !state.busy) {
                    Text(if (local) tr("Выбрать папку", "Choose folder") else if (cloud) tr("Выбрать облачную папку", "Choose cloud folder") else tr("Подключить WebDAV", "Connect WebDAV"))
                }
            } else {
                Text(if (status.last == 0L) tr("Копий пока не создано", "No backups yet") else tr("Последняя копия · ${stamp(status.last)}", "Last backup · ${stamp(status.last)}"),
                    style = MaterialTheme.typography.labelLarge)
                status.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button({ app.copyNow(d) }, Modifier.fillMaxWidth(), enabled = !state.busy && !state.lostKey) { Text(tr("Создать копию сейчас", "Back up now")) }
                OutlinedButton({ browse(d) }, Modifier.fillMaxWidth()) { Text(tr("Проверить или восстановить", "Verify or restore")) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Ежедневно", "Daily"), Modifier.weight(1f))
                    Switch(status.automatic, { app.schedule(d, it) })
                }
                Text(tr("Сколько копий хранить", "Backups to keep"), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(3, 7, 14).forEach { n -> FilterChip(status.keep == n, { app.keep(d, n) }, label = { Text("$n") }) }
                }
                Text(tr("Сверх лимита сохраняются закреплённые файлы и последняя проверенная вами копия.", "Pinned files and the last backup you verified are kept beyond this limit."), style = MaterialTheme.typography.bodySmall)
                if (cloud) Text(tr("Проверка подтверждает чтение из папки. Завершение загрузки проверьте в облачном приложении.", "Verification checks folder access. Check your cloud app for upload status."), style = MaterialTheme.typography.bodySmall)
                TextButton({ app.disconnect(d) }, enabled = !state.busy) { Text(tr("Отключить без удаления файлов", "Disconnect and keep files")) }
            }
        }
    }
}

@Composable
private fun DriveCard(state: AppState, app: AppViewModel, automatic: (Boolean) -> Unit, signIn: () -> Unit,
                      backup: () -> Unit, restore: () -> Unit) {
    SettingsCard(tr("Google Drive · прямое подключение", "Google Drive · direct connection")) {
        Text(tr("Требует разрешения Google. Если вход заблокирован, выберите «Отправить в облако» в начале страницы.", "Requires Google authorization. If blocked, use Share to cloud above."), style = MaterialTheme.typography.bodyMedium)
        Text(tr("Зашифрованная копия базы сохраняется в закрытой папке приложения в Google Drive. Сохраните PIN и, для .mydiary, пароль копии.", "The encrypted backup goes into a private Google Drive folder. Keep the original PIN and, for .mydiary, the backup password."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(if (state.lastBackup == 0L) tr("Последняя копия: ещё не создана", "Last backup: none yet") else tr("Последняя копия: ${stamp(state.lastBackup)}", "Last backup: ${stamp(state.lastBackup)}"), style = MaterialTheme.typography.labelLarge)
        state.backupError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        var diagnostics by remember { mutableStateOf(false) }
        TextButton({ diagnostics = !diagnostics }) { Text(tr("Диагностика подключения", "Connection diagnostics")) }
        if (diagnostics) androidx.compose.foundation.text.selection.SelectionContainer {
            Text(remember { app.signature() }, style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = signIn, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text(if (state.signedIn) tr("Проверить доступ Google", "Check Google access") else tr("Подключить Google Drive", "Connect Google Drive")) }
        Button(onClick = backup, enabled = !state.busy && !state.lostKey, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.CloudUpload, null); Spacer(Modifier.width(8.dp)); Text(tr("Создать резервную копию", "Create backup"))
        }
        OutlinedButton(onClick = restore, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Restore, null); Spacer(Modifier.width(8.dp)); Text(tr("Восстановить дневник", "Restore diary"))
        }
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Копировать раз в сутки", "Back up daily"), style = MaterialTheme.typography.titleMedium)
                Text(tr("В сети без тарификации, например Wi-Fi. Точное время определяет Android.", "On unmetered networks such as Wi-Fi. Android determines the exact time."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(state.automatic, automatic, enabled = !state.busy)
        }
    }
}
