package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import dev.mydiary.BuildConfig
import dev.mydiary.presentation.ui.theme.*
import dev.mydiary.data.remote.*
import dev.mydiary.presentation.viewmodel.AppViewModel
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.activity.compose.BackHandler
import dev.mydiary.presentation.ui.components.SectionSwitch
import dev.mydiary.presentation.ui.components.LocalWeekend
import dev.mydiary.presentation.ui.components.isWeekend
import androidx.compose.foundation.lazy.LazyColumn
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mydiary.presentation.viewmodel.EntriesViewModel
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.mydiary.data.export.ExportFormat
import dev.mydiary.presentation.viewmodel.AppState
import dev.mydiary.domain.repository.PinTiming
import dev.mydiary.presentation.ui.components.dateLabel

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun SettingsScreen(state: AppState, app: AppViewModel, folder: (Destination) -> Unit, browse: (Destination) -> Unit, timing: PinTiming?, entries: EntriesViewModel, back: () -> Unit, biometric: (Boolean) -> Unit,
    automatic: (Boolean) -> Unit, signIn: () -> Unit, backup: () -> Unit, restore: () -> Unit, import: () -> Unit, logout: () -> Unit, export: (ExportFormat) -> Unit, localRestore: () -> Unit) {
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val menuScroll = rememberScrollState()
    fun goBack() {
        if (page == null) back() else page = null
    }
    BackHandler(enabled = page != null) { goBack() }
    Scaffold(modifier = Modifier.journalBackground(), containerColor = androidx.compose.ui.graphics.Color.Transparent, topBar = {
        JournalHeader(title = { Text(page?.title ?: tr("Настройки", "Settings")) },
            navigationIcon = { IconButton(::goBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back")) } })
    }) { padding ->
        SectionSwitch(page, { if (it == null) 0 else 1 }) { visible ->
            val bounds = Modifier.fillMaxSize().padding(padding)
            if (visible == SettingsPage.TRASH) {
                val trash by entries.trash.collectAsStateWithLifecycle()
                val error by entries.error.collectAsStateWithLifecycle()
                LazyColumn(bounds) {
                    error?.let { item { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) } }
                    trashItems(trash, entries::restore, entries::purge)
                }
                return@SectionSwitch
            }
            val scroll = if (visible == null) menuScroll else rememberScrollState()
            Column(bounds.verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (visible) {
                    null -> SettingsMenu(state, open = { page = it }, logout = logout)
                    SettingsPage.APPEARANCE -> {
                        AppearanceSettings()
                        SettingsCard(tr("Выходные дни", "Weekends")) {
                            Text(tr("Красная линия под датой отмечает выходные, синяя — будни.", "Red underlines mark weekends. Blue marks weekdays."))
                            val mask = LocalWeekend.current
                            java.time.DayOfWeek.values().toList().chunked(3).forEach { days ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    days.forEach { day ->
                                        FilterChip(selected = mask.intValue.isWeekend(day),
                                            onClick = { mask.intValue = mask.intValue xor (1 shl day.ordinal) },
                                            label = { Text(day.getDisplayName(java.time.format.TextStyle.SHORT, dev.mydiary.diaryLocale)) })
                                    }
                                }
                            }
                        }
                    }
                    SettingsPage.EDITOR -> {
                        SettingsCard(tr("Оформление страницы", "Page style")) {
                            val change = LocalChangePaper.current
                            PaperControls(LocalPaper.current, change)
                            TextButton({ change(PaperSettings(Paper.PLAIN, 17, 153)) }) { Text(tr("Сбросить", "Reset")) }
                        }
                        SettingsCard(tr("Автосохранение", "Autosave")) {
                            Text(tr("Изменения сохраняются после паузы в наборе. Нажмите «Сохранить», чтобы завершить черновик.", "Changes save when you pause typing. Tap Save to finish your draft."))
                        }
                    }
                    SettingsPage.PRIVACY -> {
                        LoginSettings(state.pattern, app::configurePattern)
                        SettingsCard(tr("Личное пространство", "Personal space")) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Fingerprint, null, tint = MaterialTheme.colorScheme.primary)
                                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                    Text(tr("Вход по биометрии", "Biometric unlock"), style = MaterialTheme.typography.titleMedium)
                                    Text(tr("Отпечаток или лицо после первого входа по PIN", "Fingerprint or face after your first PIN unlock"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = state.biometric, onCheckedChange = biometric, enabled = !state.busy)
                            }
                            Text(tr("При уходе из приложения дневник блокируется. PIN остаётся доступен для входа.", "Leaving the app locks the diary. You can always use your PIN."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (timing != null) SettingsCard(tr("Последний вход по PIN", "Last PIN unlock")) {
                            Text(tr("Проверка PIN · ${timing.checkMs} мс", "PIN check · ${timing.checkMs} ms"))
                            Text(tr("Открытие базы · ${timing.databaseMs} мс", "Database open · ${timing.databaseMs} ms"))
                            timing.feedMs?.let { Text(tr("Подготовка ленты · $it мс", "Feed preparation · $it ms")) }
                            Text(tr("Замер до получения записей, без отрисовки и загрузки фото. Данные доступны до блокировки дневника.", "Time to retrieve entries, excluding rendering and photos. Available until the diary locks."),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    SettingsPage.REMINDERS -> SettingsCard(tr("Ежедневное напоминание", "Daily reminder")) { ReminderSettings() }
                    SettingsPage.SYNC -> SyncControls(state, app) { browse(Destination.DAV) }
                    SettingsPage.BACKUP -> {
                        BackupProtection(state.protectedBackups, state.busy, app::configureBackups, state.lostKey, app::repairBackups)
                        val activity = androidx.activity.compose.LocalActivity.current
                        val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
                        SettingsCard(tr("Облако через Android", "Cloud sharing via Android")) {
                            Text(tr("Выберите облачное приложение в меню Android. Подтвердите загрузку и проверьте, что файл появился в облаке.", "Choose a cloud app in Android, confirm the upload and check that your file appears there."))
                            Button({
                                app.shareBackup { intent ->
                                    if (activity != null && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                                        try { activity.startActivity(android.content.Intent.createChooser(intent, tr("Куда сохранить копию", "Save backup to"))) }
                                        catch (_: android.content.ActivityNotFoundException) { app.message(tr("Выберите «Сохранить зашифрованную копию»", "Choose Save encrypted backup")) }
                                    }
                                }
                            }, Modifier.fillMaxWidth(), enabled = !state.busy) {
                                Icon(Icons.Rounded.CloudUpload, null)
                                Spacer(Modifier.width(8.dp))
                                Text(tr("Отправить в облако", "Share to cloud"))
                            }
                            Text(tr("Передаётся зашифрованный файл всех дневников с вложениями. Выберите «Восстановить из файла» и введите PIN на момент создания копии. Для .mydiary понадобится и пароль.", "The encrypted file contains all diaries and attachments. Select Restore from file and use the original PIN plus the backup password for .mydiary."),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        SettingsCard(tr("Копия в файле", "File backup")) {
                            Text(tr("Выберите облако или память телефона в системном меню «Файлы». Копию можно проверить без замены записей.", "Choose cloud or device storage in Files. Verify a backup before restoring."))
                            Button(onClick = { export(ExportFormat.BACKUP) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text(tr("Сохранить зашифрованную копию", "Save encrypted backup")) }
                            OutlinedButton(onClick = localRestore, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text(tr("Восстановить из файла", "Restore from file")) }
                        }
                        state.stores.forEach { (d, status) ->
                            SettingsCard(d.title) {
                                val local = d == Destination.LOCAL
                                val cloud = d == Destination.CLOUD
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
                                    Text(if (status.last == 0L) tr("Копий пока не создано", "No backups yet") else tr("Последняя копия · ${dateLabel(status.last)}", "Last backup · ${dateLabel(status.last)}"),
                                        style = MaterialTheme.typography.labelLarge)
                                    status.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                                    Button({ app.copyNow(d) }, Modifier.fillMaxWidth(), enabled = !state.busy) { Text(tr("Создать копию сейчас", "Back up now")) }
                                    OutlinedButton({ browse(d) }, Modifier.fillMaxWidth()) { Text(tr("Проверить или восстановить", "Verify or restore")) }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(tr("Ежедневно", "Daily"), Modifier.weight(1f))
                                        Switch(status.automatic, { app.schedule(d, it) })
                                    }
                                    Text(tr("Сколько копий хранить", "Backups to keep"), style = MaterialTheme.typography.titleSmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        listOf(3, 7, 14).forEach { n -> FilterChip(status.keep == n, { app.keep(d, n) }, label = { Text("$n") }) }
                                    }
                                    Text(tr("После проверки новой копии старые копии этой установки сверх лимита удаляются.", "After verifying a new backup, this device deletes its oldest copies over the limit."), style = MaterialTheme.typography.bodySmall)
                                    if (cloud) Text(tr("Проверка подтверждает чтение из папки. Завершение загрузки проверьте в облачном приложении.", "Verification checks folder access. Check your cloud app for upload status."), style = MaterialTheme.typography.bodySmall)
                                    TextButton({ app.disconnect(d) }, enabled = !state.busy) { Text(tr("Отключить без удаления файлов", "Disconnect and keep files")) }
                                }
                            }
                        }
                        if (BuildConfig.HAS_DRIVE) SettingsCard(tr("Google Drive · прямое подключение", "Google Drive · direct connection")) {
                            Text(tr("Требует разрешения Google. Если вход заблокирован, выберите «Отправить в облако» в начале страницы.", "Requires Google authorization. If blocked, use Share to cloud above."), style = MaterialTheme.typography.bodyMedium)
                            Text(tr("Зашифрованная копия базы сохраняется в закрытой папке приложения в Google Drive. Сохраните PIN и, для .mydiary, пароль копии.", "The encrypted backup goes into a private Google Drive folder. Keep the original PIN and, for .mydiary, the backup password."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(if (state.lastBackup == 0L) tr("Последняя копия: ещё не создана", "Last backup: none yet") else tr("Последняя копия: ${dateLabel(state.lastBackup)}", "Last backup: ${dateLabel(state.lastBackup)}"), style = MaterialTheme.typography.labelLarge)
                            state.backupError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                            var diagnostics by remember { mutableStateOf(false) }
                            TextButton({ diagnostics = !diagnostics }) { Text(tr("Диагностика подключения", "Connection diagnostics")) }
                            if (diagnostics) androidx.compose.foundation.text.selection.SelectionContainer {
                                Text(remember { app.signature() }, style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedButton(onClick = signIn, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text(if (state.signedIn) tr("Проверить доступ Google", "Check Google access") else tr("Подключить Google Drive", "Connect Google Drive")) }
                            Button(onClick = backup, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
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
                    SettingsPage.TRANSFER -> {
                        SettingsCard(tr("Восстановить дневник", "Restore diary")) {
                            Text(tr("Выберите резервную копию My diary (.mydiary или .db). Перед заменой вы увидите число записей и даты.",
                                "Choose a My diary backup (.mydiary or .db). Review the entry count and dates before replacing your diary."))
                            OutlinedButton(localRestore, Modifier.fillMaxWidth(), enabled = !state.busy) {
                                Text(tr("Выбрать копию", "Choose backup"))
                            }
                        }
                        SettingsCard(tr("Экспорт записей", "Export entries")) {
                            Text(tr("PDF и Markdown включают открытые записи и черновики текущего дневника без шифрования. Капсулы в экспорт не попадают. Резервная копия включает все дневники и капсулы.", "PDF and Markdown contain unencrypted entries and drafts from this diary. They exclude time capsules. Backups include all diaries and capsules."), style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(ExportFormat.PDF, ExportFormat.MARKDOWN).forEach { format ->
                                    OutlinedButton(onClick = { export(format) }, enabled = !state.busy, modifier = Modifier.weight(1f)) { Text(format.label) }
                                }
                            }
                        }
                        SettingsCard(tr("Перенести воспоминания", "Import memories")) {
                            Text(tr("Перенесите записи из My Diary в формате PDF или TXT. Даты записей сохранятся.", "Import PDF or TXT from My Diary with original dates."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedButton(onClick = import, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Rounded.FileOpen, null); Spacer(Modifier.width(8.dp)); Text(tr("Импорт из My Diary", "Import from My Diary")) }
                        }
                    }
                    SettingsPage.ABOUT -> AboutSettings()
                    SettingsPage.TRASH -> Unit
                }
            }
        }
    }
}
@Composable internal fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(DiarySpacing.section), verticalArrangement = Arrangement.spacedBy(DiarySpacing.card)) {
            Text(title, style = MaterialTheme.typography.titleLarge); content()
        }
    }
}

@Composable
private fun SyncControls(state: AppState, app: AppViewModel, configure: () -> Unit) {
    var code by remember(state.syncLinked) { mutableStateOf("") }
    var mode by remember(state.syncLinked) { mutableStateOf("") }
    val ready = !state.busy
    val wide = Modifier.fillMaxWidth()
    SettingsCard(tr("Обмен через WebDAV", "WebDAV sync")) {
        Text(tr("Синхронизация объединяет все дневники, включая вложения, черновики, капсулы и корзину. При одновременных правках сохраняются обе версии.", "Sync merges all diaries, attachments, drafts, capsules and trash. Concurrent edits keep both versions."))
        Text(tr("Запускайте обмен вручную на каждом телефоне. PIN и история изменений остаются на устройстве.", "Run sync manually on each phone. Your PIN and version history stay on this device."),
            style = MaterialTheme.typography.bodySmall)
        if (state.stores[Destination.DAV]?.configured != true) {
            Button(configure, wide, enabled = ready) { Text(tr("Настроить WebDAV", "Set up WebDAV")) }
        } else if (state.syncLinked) {
            state.lastExchange?.let { (time, report) ->
                HorizontalDivider()
                Text(tr("Последняя синхронизация · ${dateLabel(time)}", "Last sync · ${dateLabel(time)}"), style = MaterialTheme.typography.labelLarge)
                Text(report, style = MaterialTheme.typography.bodyMedium)
            }
            Button({ app.syncNow() }, wide, enabled = ready) { Text(tr("Синхронизировать", "Sync now")) }
            OutlinedButton({ mode = if (mode == "show") "" else "show"; code = "" }, wide, enabled = ready) {
                Text(if (mode == "show") tr("Скрыть код", "Hide code") else tr("Показать код связи", "Show link code"))
            }
            TextButton({ mode = "disconnect"; code = "" }, enabled = ready) { Text(tr("Отключить устройство", "Unlink device")) }
        } else {
            Button({ mode = "create"; code = DeviceSync.generate() }, wide, enabled = ready && mode != "create") { Text(tr("Создать код связи", "Create link code")) }
            OutlinedButton({ mode = "join"; code = "" }, wide, enabled = ready) { Text(tr("У меня есть код", "I have a code")) }
        }
    }
    when (mode) {
        "disconnect" -> SettingsCard(tr("Отключить этот телефон?", "Unlink this phone?")) {
            Text(tr("Файл останется на сервере. Сохраните код связи для повторного подключения.", "The file stays on the server. Save the link code to reconnect."))
            Button({ app.disconnectSync() }, enabled = ready) { Text(tr("Отключить", "Disconnect")) }
            TextButton({ mode = "" }) { Text(tr("Отмена", "Cancel")) }
        }
        "create", "show" -> SettingsCard(tr("Код связи", "Link code")) {
            if (mode == "show") LaunchedEffect(Unit) {
                code = runCatching { app.syncCode() }.getOrNull().orEmpty()
                if (code.isEmpty()) app.message(tr("Не удалось прочитать код связи", "Could not read link code"))
            }
            Text(tr("Сохраните код отдельно. Он открывает доступ к зашифрованному файлу. На другом телефоне выберите ту же папку и введите код.", "Store the code separately. It unlocks the encrypted file. Select the same folder on your other phone and enter this code."))
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(code, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
            }
            if (mode == "create") Button({ app.syncNow(code, true) }, wide, enabled = ready) { Text(tr("Создать файл обмена", "Create sync file")) }
        }
        "join" -> SettingsCard(tr("Подключить устройство", "Link device")) {
            Text(tr("Убедитесь, что выбрана та же папка WebDAV. Перед первым обменом сохраните резервную копию.", "Check that you selected the same WebDAV folder. Back up before the first sync."))
            OutlinedTextField(code, { code = it.trim().take(44) }, wide, label = { Text(tr("Код связи", "Link code")) },
                singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
            Button({ app.syncNow(code) }, wide, enabled = ready && code.length == 43) { Text(tr("Объединить дневники", "Merge diaries")) }
        }
    }
}
