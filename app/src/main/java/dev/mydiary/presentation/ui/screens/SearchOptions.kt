package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.mydiary.domain.model.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val shortDate = DateTimeFormatter.ofPattern("dd.MM.yy")
private const val DAY_MS = 86400000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchOptions(scope: SearchScope, update: (SearchScope) -> Unit) {
    var show by remember { mutableStateOf(false) }
    val period = scope.period
    LazyRow(contentPadding = PaddingValues(horizontal = 22.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            FilterChip(period != null, { show = true }, {
                Text(period?.let { "${it.start.format(shortDate)} – ${it.endInclusive.format(shortDate)}" } ?: tr("Период", "Date range"))
            }, leadingIcon = { Icon(Icons.Rounded.DateRange, null, Modifier.size(18.dp)) })
        }
        if (period != null) item {
            IconButton({ update(scope.copy(period = null)) }) { Icon(Icons.Rounded.Close, tr("Сбросить период", "Reset dates")) }
        }
        listOf(BlockKind.PHOTO to tr("Фото", "Photo"), BlockKind.DRAWING to tr("Рисунки", "Drawings"), BlockKind.AUDIO to tr("Аудио", "Audio")).forEach { (type, title) ->
            item {
                val on = type in scope.attachments
                FilterChip(on, {
                    update(scope.copy(attachments = if (on) scope.attachments - type else scope.attachments + type))
                }, { Text(title) })
            }
        }
    }
    if (show) {
        val picker = rememberDateRangePickerState(
            initialSelectedStartDateMillis = period?.start?.toEpochDay()?.times(DAY_MS),
            initialSelectedEndDateMillis = period?.endInclusive?.toEpochDay()?.times(DAY_MS)
        )
        Dialog({ show = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.safeDrawingPadding()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ show = false }) { Icon(Icons.Rounded.Close, tr("Отмена", "Cancel")) }
                        Text(tr("Период", "Date range"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        Button({
                            val from = picker.selectedStartDateMillis ?: return@Button
                            val to = picker.selectedEndDateMillis ?: from
                            update(scope.copy(period = LocalDate.ofEpochDay(from / DAY_MS)..LocalDate.ofEpochDay(to / DAY_MS)))
                            show = false
                        }, enabled = picker.selectedStartDateMillis != null) { Text(tr("Применить", "Apply")) }
                    }
                    Text(tr("Выберите один день или начало и конец периода.", "Select one day or the start and end dates."), Modifier.padding(16.dp))
                    DateRangePicker(picker, modifier = Modifier.weight(1f), title = null, headline = null, showModeToggle = false)
                }
            }
        }
    }
}
