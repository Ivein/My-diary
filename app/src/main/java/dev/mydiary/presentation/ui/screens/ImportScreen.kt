package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr
import dev.mydiary.presentation.ui.theme.LocalHeadingStyle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.mydiary.presentation.viewmodel.AppState
import dev.mydiary.domain.model.Mood
import dev.mydiary.presentation.ui.components.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ImportScreen(state: AppState, back: () -> Unit, choose: () -> Unit, import: (Set<String>) -> Unit, changeMood: (String, Mood) -> Unit, changeTime: (String, Int, Int) -> Unit) {
    androidx.activity.compose.BackHandler(onBack = back)
    Scaffold(modifier = Modifier.journalBackground(), containerColor = androidx.compose.ui.graphics.Color.Transparent, topBar = { JournalHeader(title = { Text(tr("Мастер переноса", "Import wizard")) }, navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back")) } }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Icon(Icons.Rounded.AutoStories, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Text(when { state.imported != null -> tr("3 · Перенос завершён", "3 · Import complete"); state.preview != null -> tr("2 · Проверка записей", "2 · Review entries"); else -> tr("1 · Файлы MyDiary", "1 · MyDiary files") }, style = MaterialTheme.typography.headlineLarge)
            Text(tr("В MyDiary экспортируйте PDF и TXT за один период. В окне выбора удерживайте первый файл, затем отметьте второй.", "Export PDF and TXT for the same period in MyDiary. Hold the first file in the picker, then select the second."))
            Text(tr("Можно выбрать и один файл — PDF, TXT или .bkp с текстом. Записи сохранятся только после подтверждения.", "You can also choose a single PDF, TXT or .bkp containing text. Confirm to save entries."), color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(enabled = !state.busy, onClick = choose, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Rounded.FileOpen, null); Spacer(Modifier.width(8.dp)); Text(tr("Выбрать файлы", "Choose files")) }
            state.imported?.let { count ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CheckCircle, null); Spacer(Modifier.width(12.dp)); Text(tr("Добавлено или обновлено записей: $count", "Entries added or updated: $count"), style = MaterialTheme.typography.titleMedium)
                    }
                }
                Text(tr("Повторный импорт тех же записей не создаёт дубликаты.", "Importing the same entries again skips duplicates."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            state.preview?.let { preview ->
                Text(tr("Найдено записей: ${preview.entries.size}", "Entries found: ${preview.entries.size}"), style = MaterialTheme.typography.titleLarge)
                val photoCount = remember(preview) { preview.entries.sumOf { it.blocks.size } }
                if (photoCount > 0) Text(tr("Фотографий к переносу: $photoCount", "Photos to import: $photoCount"), style = MaterialTheme.typography.titleMedium)
                preview.warnings.forEach { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                var page by remember(preview.entries.firstOrNull()?.id, preview.entries.size) { mutableIntStateOf(0) }
                var excluded by remember(preview.entries.firstOrNull()?.id, preview.entries.size) {
                    mutableStateOf(preview.reviewIds.intersect(preview.entries.map { it.id }.toSet()))
                }
                val selected = preview.entries.size - excluded.size
                val pages = (preview.entries.size + 2) / 3
                if (pages > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Страница ${page + 1} из $pages", "Page ${page + 1} of $pages"), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    if (pages > 1) {
                        IconButton({ page-- }, enabled = page > 0) { Icon(Icons.Rounded.ChevronLeft, tr("Назад по записям", "Previous entries")) }

                        IconButton({ page++ }, enabled = page + 1 < pages) { Icon(Icons.Rounded.ChevronRight, tr("Дальше по записям", "Next entries")) }
                    }
                }
                preview.entries.drop(page * 3).take(3).forEach { entry ->
                    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(modifier = Modifier.semantics { contentDescription = tr("Перенести ${entry.title}", "Import ${entry.title}") }, checked = entry.id !in excluded, enabled = !state.busy, onCheckedChange = {
                                    excluded = if (it) excluded - entry.id else excluded + entry.id
                                })
                                Text(entry.title, Modifier.weight(1f), style = LocalHeadingStyle.current.card)
                                if (preview.pdf) {
                                    var picking by remember(entry.id) { mutableStateOf(false) }
                                    IconButton({ picking = true }, modifier = Modifier.semantics {
                                        contentDescription = tr("Настроение: ${entry.mood.label}", "Mood: ${entry.mood.label}")
                                    }, enabled = !state.busy && entry.id !in preview.fixedMoods) {
                                        MoodOrb(entry.mood, size = 34)
                                    }
                                    if (picking) ModalBottomSheet(onDismissRequest = { picking = false }) {
                                        MoodChooser(entry.mood) { changeMood(entry.id, it); picking = false }
                                    }
                                }
                            }
                            preview.sources[entry.id]?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
                            if (entry.id in preview.reviewIds)
                                Text(tr("Спорное совпадение · проверьте перед переносом", "Possible match · review before import"), color = MaterialTheme.colorScheme.error)
                            if (entry.moodUnknown)
                                Text(tr("Настроение не распознано. Выберите смайлик.", "Unknown mood. Choose a face."), color = MaterialTheme.colorScheme.primary)
                            val context = androidx.compose.ui.platform.LocalContext.current
                            val local = java.time.Instant.ofEpochMilli(entry.createdAt).atZone(java.time.ZoneId.systemDefault())
                            TextButton(enabled = !state.busy, onClick = {
                                android.app.TimePickerDialog(context, { _, hour, minute ->
                                    changeTime(entry.id, hour, minute)
                                }, local.hour, local.minute, true).show()
                            }) {
                                Icon(Icons.Rounded.Schedule, tr("Уточнить время", "Set time"))
                                Spacer(Modifier.width(8.dp))
                                val format = if (entry.timeUnknown) tr("dd.MM.yyyy · 'время неизвестно'", "d MMM yyyy · 'time unknown'") else "dd.MM.yyyy · HH:mm:ss"
                                Text(local.format(java.time.format.DateTimeFormatter.ofPattern(format)))
                            }
                            if (entry.tags.isNotEmpty()) Text(entry.tags.joinToString(" ") { "#$it" }, color = MaterialTheme.colorScheme.primary)
                            if (entry.blocks.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(entry.blocks, key = { it.id }) { block ->
                                    val thumb by produceState<ImageBitmap?>(null, block) {
                                        value = withContext(Dispatchers.IO) { runCatching { block.photoBytes()?.let { decodePhoto(it, 240) } }.getOrNull() }
                                    }
                                    val tile = Modifier.size(80.dp).clip(RoundedCornerShape(14.dp))
                                    thumb?.let { Image(it, tr("Фото к записи", "Entry photo"), tile, contentScale = ContentScale.Crop) } ?: Spacer(tile)
                                }
                            }
                            Text(entry.body.take(300).let { if (entry.body.length > 300) "$it…" else it })
                        }
                    }
                }
                Button(onClick = { import(excluded) }, enabled = !state.busy && selected > 0, modifier = Modifier.fillMaxWidth()) { Text(tr("Импортировать ($selected)", "Import ($selected)")) }
            }
            ErrorText(state.message)
        }
    }
}
