package dev.mydiary.presentation.ui.components

import dev.mydiary.tr

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import dev.mydiary.domain.model.DriveBackup
import dev.mydiary.data.remote.*
import dev.mydiary.presentation.viewmodel.*
import java.time.Instant

@Composable fun RestoreDialog(state: AppState, detect: suspend (DriveBackup) -> Boolean, dismiss: () -> Unit, reload: () -> Unit, legacy: () -> Unit,
    checkCopy: (DriveBackup, String, String) -> Unit, restore: (DriveBackup, String, String) -> Unit) {
    Browser(state, "Google Drive", state.backups, { it.id }, {
        runCatching { dateLabel(Instant.parse(it.createdTime).toEpochMilli()) }.getOrDefault(it.name) + " · ." + it.name.substringAfterLast('.')
    }, dismiss, reload, legacy, detect = detect) { item, pin, verify, secret ->
        if (verify) checkCopy(item, pin, secret) else restore(item, pin, secret)
    }
}

@Composable fun CopiesDialog(vm: AppViewModel, state: AppState, d: Destination, dismiss: () -> Unit) {
    val configured = state.stores[d]?.configured ?: return
    val connecting = remember(d) { !configured }
    if (configured && connecting) {
        LaunchedEffect(Unit) { dismiss() }
    } else if (configured) {
        LaunchedEffect(d) { vm.listCopies(d) }
        Browser(state, d.title, state.items, { it.id }, { dateLabel(it.time) + " · ." + it.name.substringAfterLast('.') + " · " + it.digest.take(6) +
                if (it.name == state.lastVerified) tr(" · Проверена", " · Verified")
                else if (it.name in state.protectedNames) tr(" · Закреплена", " · Pinned") else "" },
            dismiss, { vm.listCopies(d) }, detect = { vm.enhanced(d, it) }, extra = { item ->
                if (item.name == state.lastVerified) Text(tr("Последняя проверенная копия защищена от автоудаления.", "Last verified backup is protected from automatic deletion."))
                else TextButton({ vm.togglePin(d, item) }, enabled = !state.busy) {
                    Text(if (item.name in state.protectedNames) tr("Открепить", "Unpin") else tr("Закрепить копию", "Pin backup"))
                }
            }) { item, pin, verify, secret -> vm.useCopy(d, item, pin, verify, secret) }
    } else if (d == Destination.DAV) {
        var address by remember { mutableStateOf("") }
        var user by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { if (!state.busy) dismiss() }, title = { Text(tr("Подключить WebDAV", "Connect WebDAV")) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { Text(tr("Укажите полный HTTPS-адрес существующей папки и пароль приложения.", "Enter the full HTTPS URL of an existing folder and your app password.")) }
                    item { OutlinedTextField(address, { address = it }, label = { Text(tr("Адрес папки", "Folder URL")) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)) }
                    item { OutlinedTextField(user, { user = it }, label = { Text(tr("Логин", "Username")) }, singleLine = true) }
                    item { OutlinedTextField(password, { password = it }, label = { Text(tr("Пароль приложения", "App password")) }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)) }
                    item { ErrorText(state.message) }
                }
            }, confirmButton = {
                TextButton({ vm.connect(address, user.trim(), password); password = "" }, enabled = !state.busy && password.isNotEmpty()) { Text(tr("Подключить", "Connect")) }
            }, dismissButton = { TextButton(dismiss, enabled = !state.busy) { Text(tr("Отмена", "Cancel")) } })
    }
}

@Composable private fun <T : Any> Browser(state: AppState, title: String, copies: List<T>, id: (T) -> String, label: (T) -> String,
    dismiss: () -> Unit, reload: () -> Unit, legacy: (() -> Unit)? = null, detect: suspend (T) -> Boolean, extra: @Composable (T) -> Unit = {}, use: (T, String, Boolean, String) -> Unit) {
    var selected by remember { mutableStateOf<T?>(null) }
    var secret by remember(selected) { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    val choice = selected
    var inspection by remember(choice) { mutableStateOf<Result<Boolean>?>(null) }
    LaunchedEffect(choice) {
        if (choice != null) inspection = runCatching { detect(choice) }
    }
    val enhanced = inspection?.getOrNull() == true
    val ready = inspection?.isSuccess == true && !state.busy && pin.length in 4..6 && (!enhanced || secret.isNotEmpty())
    fun back() {
        if (state.busy) return
        if (choice == null) dismiss() else { selected = null; pin = "" }
    }
    AlertDialog(onDismissRequest = ::back, title = { Text(if (choice == null) title else tr("Восстановить дневник?", "Restore diary?")) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                state.message?.let { item { Text(it) } }
                if (choice == null) {
                    if (copies.isEmpty() && !state.busy && state.message == null) item { Text(tr("Копий пока нет", "No backups yet")) }
                    if (legacy != null) item { TextButton(legacy, enabled = !state.busy) { Text(tr("Искать и в старой папке", "Search the old folder too")) } }
                    items(copies, key = id) { copy ->
                        OutlinedButton({ selected = copy }, Modifier.fillMaxWidth(), enabled = !state.busy) { Text(label(copy)) }
                    }
                } else {
                    item { extra(choice) }
                    item { Text(label(choice), style = MaterialTheme.typography.titleSmall) }
                    if (inspection == null) {
                        item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                        return@LazyColumn
                    }
                    if (inspection?.isFailure == true) {
                        item { ErrorText(inspection?.exceptionOrNull()?.message ?: tr("Проверьте файл и доступ к папке.", "Check the file and folder access.")) }
                        return@LazyColumn
                    }
                    item { Text(if (enhanced) tr("Нужны PIN и пароль копии", "PIN and backup password required") else tr("Только PIN", "PIN only")) }
                    item { Text(tr("Введите PIN на момент создания копии. При восстановлении текущие записи будут заменены, автокопирование отключится. Проверка не меняет дневник.", "Enter the PIN used to create the backup. Restoring replaces current entries and disables automatic backups. Verification keeps the diary intact.")) }
                    item { OutlinedTextField(pin, { v -> if (v.length <= 6 && v.all { it in '0'..'9' }) pin = v },
                        label = { Text(tr("PIN резервной копии", "Backup PIN")) }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)) }
                    if (enhanced) item { BackupPasswordField(secret, { secret = it }, tr("Пароль копии", "Backup password")) }
                    item { OutlinedButton({ use(choice, pin, true, secret); secret = ""; pin = "" }, enabled = ready) { Text(tr("Проверить без замены", "Verify only")) } }
                }
            }
        }, confirmButton = {
            if (choice == null) TextButton(reload, enabled = !state.busy) { Text(tr("Обновить", "Refresh")) }
            else TextButton({ use(choice, pin, false, secret); secret = ""; pin = "" }, enabled = ready) { Text(tr("К восстановлению", "Review and restore")) }
        }, dismissButton = { TextButton(::back, enabled = !state.busy) { Text(if (choice == null) tr("Закрыть", "Close") else tr("Назад", "Back")) } })
}
