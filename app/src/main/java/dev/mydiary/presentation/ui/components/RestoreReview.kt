package dev.mydiary.presentation.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import dev.mydiary.domain.model.RestorePreview
import dev.mydiary.tr
import java.text.DateFormat
import java.util.Date

@Composable
internal fun RestoreReview(copy: RestorePreview, decide: (Boolean) -> Unit) {
    val format = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    AlertDialog(onDismissRequest = { decide(false) },
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(tr("Копия проверена", "Backup verified")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("Дневников — ${copy.notebooks}", "Diaries · ${copy.notebooks}"))
                Text(tr("Записей — ${copy.entries}, включая черновики (${copy.drafts})",
                    "Entries · ${copy.entries}, including ${copy.drafts} drafts"))
                if (copy.first != null && copy.last != null) {
                    val from = format.format(Date(copy.first))
                    val to = format.format(Date(copy.last))
                    Text(if (from == to) from else "$from — $to")
                } else Text(tr("В копии нет активных записей.", "This backup has no active entries."),
                    color = MaterialTheme.colorScheme.error)
                if (copy.replacesExisting) Text(tr(
                    "Все текущие дневники, записи и вложения будут заменены. Автокопирование отключится.",
                    "All current diaries, entries and attachments will be replaced. Automatic backups will be turned off."),
                    color = MaterialTheme.colorScheme.error)
                Text(tr("После восстановления войдите с PIN, который действовал при создании копии.",
                    "After restoring, sign in with the PIN used when this backup was made."))
            }
        },
        confirmButton = { Button({ decide(true) }) {
            Text(if (copy.replacesExisting) tr("Заменить дневник", "Replace diary") else tr("Восстановить", "Restore"))
        } },
        dismissButton = { TextButton({ decide(false) }) { Text(tr("Отмена", "Cancel")) } })
}
