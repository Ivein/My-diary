package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import androidx.activity.compose.BackHandler
import dev.mydiary.presentation.ui.components.SectionSwitch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.mydiary.presentation.ui.components.MoodOrb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mydiary.domain.model.*
import dev.mydiary.presentation.viewmodel.EntriesViewModel
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val rangeFormat = DateTimeFormatter.ofPattern("d MMM yyyy", dev.mydiary.diaryLocale)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StatisticsScreen(vm: EntriesViewModel, back: () -> Unit, open: (Entry) -> Unit) {
    val entries by vm.allEntries.collectAsStateWithLifecycle()
    val (today, zone) = rememberDiaryCalendar()
    var days by rememberSaveable { mutableIntStateOf(30) }
    var selected by rememberSaveable { mutableStateOf<Mood?>(null) }
    val stats = remember(entries, today, zone, days) { diaryStats(entries, today, zone, days) }
    val mood = selected
    fun goBack() { if (mood == null) back() else selected = null }
    BackHandler(mood != null) { goBack() }
    Scaffold(modifier = Modifier.journalBackground(), containerColor = androidx.compose.ui.graphics.Color.Transparent, topBar = {
        JournalHeader(title = { Text(mood?.let { "${it.emoji}  ${it.label}" } ?: tr("Статистика", "Statistics")) },
            navigationIcon = { IconButton(::goBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back")) } })
    }) { padding ->
        val list = rememberLazyListState()
        SectionSwitch(selected, { if (it == null) 0 else 1 }) { mood ->
            LazyColumn(Modifier.fillMaxSize().padding(padding),
                state = if (mood == null) list else rememberLazyListState(),
                contentPadding = PaddingValues(bottom = 20.dp)) {
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (mood == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                            listOf(7, 30, 365).forEach { period ->
                                FilterChip(days == period, { days = period }, label = { Text(tr("$period дней", "$period days")) })
                            }
                        }
                        Text("${today.minusDays(days - 1L).format(rangeFormat)} — ${today.format(rangeFormat)}",
                            Modifier.padding(top = 4.dp, bottom = 16.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (mood != null) {
                    val pages = stats.moods[mood].orEmpty()
                    if (pages.isEmpty()) item { Text(tr("Записей с этим настроением больше нет", "No more entries with this mood"), Modifier.padding(20.dp)) }
                    items(pages, key = { it.id }) { page -> DiaryCard(page, { open(page) }, vm) }
                } else if (stats.pages.isEmpty()) {
                    item { Text(tr("За этот период пока нет сохранённых записей.", "No saved entries in this period."), Modifier.padding(24.dp)) }
                } else {
                    item {
                        StatsCard {
                            Row(Modifier.fillMaxWidth()) {
                                Metric(stats.pages.size, tr("Записей", "Entries"))
                                Metric(stats.activeDays, tr("Дней с записями", "Days with entries"))
                                Metric(stats.longestStreak, tr("Максимум дней подряд", "Longest streak"))
                            }
                        }
                    }
                    item {
                        StatsCard {
                            Text(tr("Записи по дням недели", "Entries by weekday"), style = MaterialTheme.typography.titleMedium)
                            val peak = stats.weekdays.values.max()
                            Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                                DayOfWeek.values().forEach { day ->
                                    val count = stats.weekdays[day] ?: 0
                                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(count.toString(), style = MaterialTheme.typography.labelMedium)
                                        Box(Modifier.padding(vertical = 6.dp).size(18.dp, 72.dp)
                                            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(9.dp))) {
                                            Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                                .fillMaxHeight(count.toFloat() / peak)
                                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(9.dp)))
                                        }
                                        Text(day.getDisplayName(java.time.format.TextStyle.SHORT, dev.mydiary.diaryLocale),
                                            style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }
                    }
                    item {
                        StatsCard {
                            Text(tr("Настроение", "Mood"), style = MaterialTheme.typography.titleMedium)
                            stats.moods.entries.sortedByDescending { it.value.size }.forEach { (item, pages) ->
                                val fraction = pages.size.toFloat() / stats.pages.size
                                Row(Modifier.fillMaxWidth().clickable { selected = item }.padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    MoodOrb(item, size = 34)
                                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                        Text(item.label, style = MaterialTheme.typography.labelLarge)
                                        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                            color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.primaryContainer)
                                        Text(entryCount(pages.size), style = MaterialTheme.typography.bodySmall)
                                    }
                                    Text("${(fraction * 100).roundToInt()}%", style = MaterialTheme.typography.titleMedium)
                                    Icon(Icons.Rounded.ChevronRight, null)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 12.dp),
        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(18.dp), content = content)
    }
}

@Composable
private fun RowScope.Metric(value: Int, label: String) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value.toString(), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
