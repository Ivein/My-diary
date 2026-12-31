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
internal fun RestoreReview(copy: RestorePreview, decide: (Boolean) -> Unit, saveFirst: (() -> Unit)?) {
    val format = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    AlertDialog(onDismissRequest = { decide(false) },
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(tr("Копия проверена", "Backup verified")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val now = copy.current
                fun date(value: Long?) = value?.let { format.format(Date(it)) } ?: "—"
                @Composable fun metric(label: String, current: String, incoming: String, header: Boolean = false) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val style = if (header) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium
                        Text(label, Modifier.weight(1.2f), style = style)
                        if (now != null) Text(current, Modifier.weight(1f), style = style)
                        Text(incoming, Modifier.weight(1f), style = style)
                    }
                }
                metric("", tr("Сейчас", "Now"), tr("В копии", "Backup"), true)
                metric(tr("Дневники", "Diaries"), now?.notebooks.toString(), copy.notebooks.toString())
                metric(tr("Записи", "Entries"), now?.entries.toString(), copy.entries.toString())
                metric(tr("Из них черновики", "Of which drafts"), now?.drafts.toString(), copy.drafts.toString())
                metric(tr("Медиафайлы", "Media files"), now?.photos.toString(), copy.photos.toString())
                metric(tr("Первая запись", "First entry"), date(now?.first), date(copy.first))
                metric(tr("Последняя", "Last entry"), date(now?.last), date(copy.last))
                val difference = (now?.entries ?: 0) - copy.entries
                if (copy.entries == 0) Text(tr("В копии нет активных записей.", "This backup has no active entries."),
                    color = MaterialTheme.colorScheme.error)
                if (difference > 0) Text(tr("Сейчас записей больше на $difference.", "You currently have $difference more entries."),
                    color = MaterialTheme.colorScheme.error)
                if (saveFirst != null && now != null) {
                    OutlinedButton(saveFirst, Modifier.fillMaxWidth()) {
                        Text(tr("Сначала сохранить текущий дневник", "Save current diary first"))
                    }
                    Text(tr("Замена отменится. Сохраните отдельный файл, затем снова выберите копию для проверки.",
                        "This stops the restore. Save a separate file, then select the backup again for verification."),
                        style = MaterialTheme.typography.bodySmall)
                }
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
