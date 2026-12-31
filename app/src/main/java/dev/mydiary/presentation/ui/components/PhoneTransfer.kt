package dev.mydiary.presentation.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.mydiary.tr

@Composable
internal fun PhoneTransfer(hasDiary: Boolean, canSave: Boolean, dismiss: () -> Unit,
                           send: () -> Unit, receive: () -> Unit) {
    var sending by rememberSaveable(hasDiary) { mutableStateOf(hasDiary && canSave) }
    AlertDialog(onDismissRequest = dismiss,
        title = { Text(tr("Перенос дневника", "Move your diary")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (hasDiary) {
                    FilterChip(sending, { sending = true }, { Text(tr("Это старый телефон", "This is the old phone")) })
                    FilterChip(!sending, { sending = false }, { Text(tr("Это новый телефон", "This is the new phone")) })
                }
                if (sending) {
                    Text(tr("1. Сохраните все дневники и фото в отдельный файл.", "1. Save all diaries and photos to a separate file."))
                    Text(tr("2. Приложение откроет этот файл для проверки. Введите PIN и, если нужен, пароль копии.", "2. The file will open for verification. Enter the PIN and backup password if required."))
                    Text(tr("3. Передайте проверенный файл. Оставьте старый дневник до проверки на новом телефоне.", "3. Send the verified file. Keep the old diary until you check it on the new phone."))
                    if (!canSave) Text(tr("Сначала восстановите защиту копий на вкладке «Защита».", "Repair backup protection in the Protection tab first."))
                } else {
                    Text(tr("1. На старом телефоне откройте «Настройки → Резервные копии». Сохраните и передайте файл на этот телефон.", "1. On the old phone, open Settings → Backups. Save and transfer the file to this phone."))
                    Text(tr("2. Выберите файл. Для .db нужен прежний PIN, для .mydiary также отдельный пароль копии. Биометрия и рисунок не переносятся.", "2. Select the file. Use the original PIN for .db and also the backup password for .mydiary. Biometrics and patterns do not transfer."))
                    Text(tr("3. Сверьте количество записей и фото. После восстановления войдите по PIN копии и проверьте записи.", "3. Compare entry and photo counts. After restoring, sign in with the backup PIN and check your entries."))
                    if (hasDiary) Text(tr("Восстановление заменит все текущие дневники.", "Restoring replaces all current diaries."), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(if (sending) send else receive, enabled = !sending || canSave) {
                Text(if (sending) tr("Сохранить копию", "Save backup") else tr("Выбрать копию", "Choose backup"))
            }
        },
        dismissButton = { TextButton(dismiss) { Text(tr("Отмена", "Cancel")) } })
}
