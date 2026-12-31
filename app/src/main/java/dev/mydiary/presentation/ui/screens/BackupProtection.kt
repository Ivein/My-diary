package dev.mydiary.presentation.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import dev.mydiary.presentation.ui.components.BackupPasswordField
import dev.mydiary.tr

@Composable
internal fun BackupProtection(active: Boolean, busy: Boolean, apply: (String, String?) -> Unit, lost: Boolean, repair: (String, String) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val action = if (lost) tr("Создать новый ключ", "Replace unavailable key") else if (active) tr("Сменить пароль", "Change password") else tr("Задать пароль", "Set password")
    val disable = tr("Отключить пароль копий", "Disable backup password")
    SettingsCard(tr("Защита резервных копий", "Backup protection")) {
        Text(if (active) tr("Усиленная · .mydiary · PIN и пароль", "Enhanced · .mydiary · PIN and password")
             else tr("Стандартная · .db · PIN", "Standard · .db · PIN"))
        Text(tr("Для новых ручных и автоматических копий. Не меняет старые файлы, синхронизацию и экспорт PDF или Markdown.",
            "Applies to new manual and scheduled backups. Existing files, sync, PDF and Markdown exports are unchanged."))
        if (lost) Text(tr("Ключ недоступен. Новые копии приостановлены. Подтвердите PIN и задайте пароль для будущих копий. Для старых файлов нужен прежний пароль.",
            "Key unavailable. Backups paused. Confirm your PIN and set a password for future backups. Keep the old password for older files."), color = MaterialTheme.colorScheme.error)
        if (active && !lost) Text(tr("После смены пароля последняя копия в каждой подключённой папке будет закреплена при следующей автоочистке.",
            "After a password change, the last backup in each connected folder is pinned during the next cleanup."), style = MaterialTheme.typography.bodySmall)
        OutlinedButton({ editing = true }, enabled = !busy) { Text(action) }
        if (active && !lost) TextButton({ removing = true }, enabled = !busy) { Text(disable) }
    }
    if (!editing && !removing) return
    var current by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    fun close() {
        current = ""
        password = ""
        repeat = ""
        editing = false
        removing = false
    }
    AlertDialog(onDismissRequest = ::close, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(if (removing) disable else action) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(if (removing) tr("Новые копии будут защищены только PIN. Для старых .mydiary сохраните пароль.",
                    "New backups will use only the PIN. Keep the password for older .mydiary files.")
                else tr("Минимум 12 символов. Для восстановления нужны и PIN, и пароль на момент создания копии. Сохраните оба в надёжном месте.",
                    "Use at least 12 characters. Recovery requires both the PIN and password used at backup time. Keep both safe."))
                if (lost) BackupPasswordField(current, { if (it.length <= 6 && it.all { c -> c in '0'..'9' }) current = it }, tr("PIN дневника", "Diary PIN"))
                else if (active) BackupPasswordField(current, { current = it }, tr("Текущий пароль", "Current password"))
                if (editing) {
                    BackupPasswordField(password, { password = it }, tr("Новый пароль", "New password"))
                    BackupPasswordField(repeat, { repeat = it }, tr("Повторите пароль", "Confirm password"))
                    if (repeat.isNotEmpty() && repeat != password)
                        Text(tr("Пароли не совпадают", "Passwords do not match"), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton({
                if (lost) repair(current, password) else apply(current, if (removing) null else password)
                close()
            }, enabled = !busy && (!lost || current.length in 4..6) && (!active || current.isNotEmpty()) &&
                (removing || (password.length >= 12 && password.isNotBlank() && password == repeat))) {
                Text(if (removing) tr("Отключить", "Disable") else tr("Сохранить", "Save"))
            }
        }, dismissButton = { TextButton(::close) { Text(tr("Отмена", "Cancel")) } })
}
