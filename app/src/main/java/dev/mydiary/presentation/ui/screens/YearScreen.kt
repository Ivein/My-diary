package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mydiary.domain.model.*
import dev.mydiary.presentation.ui.components.*
import dev.mydiary.presentation.viewmodel.EntriesViewModel
import kotlinx.coroutines.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.random.Random

private val ru = dev.mydiary.diaryLocale
private val dateText = DateTimeFormatter.ofPattern("d MMMM", ru)
private fun monthName(number: Int) = Month.of(number).getDisplayName(TextStyle.FULL_STANDALONE, ru).replaceFirstChar { it.titlecase() }
private data class Selection(val title: String, val pages: List<Entry>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YearScreen(vm: EntriesViewModel, back: () -> Unit, open: (String) -> Unit) {
    val entries by vm.allEntries.collectAsStateWithLifecycle()
    val (today, zone) = rememberDiaryCalendar()
    val years = remember(entries, zone, today.year) {
        (entries.filterNot { it.draft }.map { Instant.ofEpochMilli(it.createdAt).atZone(zone).year } + today.year)
            .distinct().sortedDescending()
    }
    var selected by rememberSaveable { mutableIntStateOf(today.year) }
    val year = if (selected in years) selected else today.year
    var error by remember(year, entries) { mutableStateOf(false) }
    val result by produceState<YearReview?>(null, entries, year, zone) {
        value = null
        try {
            value = withContext(Dispatchers.Default) { reviewYear(entries, year, zone) }
        } catch (e: CancellationException) { throw e }
        catch (_: LinkageError) { error = true }
        catch (_: Exception) { error = true }
    }
    var selection by remember(year, entries) { mutableStateOf<Selection?>(null) }
    val report = result?.takeIf { it.year == year }
    val pages = report?.stats?.pages.orEmpty()
    val favorites = remember(pages) { pages.filter { it.favorite } }
    fun month(number: Int) {
        if (report != null) selection = Selection(monthName(number), pages.filter { report.dates[it.id]?.monthValue == number })
    }
    CollectionPage(tr("Мой год", "My year"), back) {
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(years) { number -> FilterChip(year == number, { selected = number }, { Text(number.toString()) }) }
            }
        }
        if (report == null) {
            item {
                if (error) Text(tr("Не удалось собрать обзор", "Could not load overview"), Modifier.padding(20.dp))
                else LinearProgressIndicator(Modifier.fillMaxWidth().padding(20.dp))
            }
            return@CollectionPage
        }
        item { YearCover(report) }
        if (pages.isEmpty()) return@CollectionPage
        item { HappyMonths(report, ::month) }
        item { MoodChart(report, ::month) }
        item {
            ActivityMap(report) { day ->
                selection = Selection(day.format(dateText), pages.filter { report.dates[it.id] == day })
            }
        }
        item {
            Panel(tr("Частые теги", "Frequent tags")) {
                if (report.tags.isEmpty()) Text(tr("Добавьте теги к записям, чтобы увидеть темы года.", "Tag entries to see this year’s themes."))
                report.tags.take(8).forEach { (tag, count) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable {
                        selection = Selection("#$tag", pages.filter { tag in it.tags })
                    }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("#$tag", style = MaterialTheme.typography.titleSmall)
                            LinearProgressIndicator(progress = { count.toFloat() / report.tags.first().second },
                                modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
                        }
                        Text("$count", Modifier.padding(start = 16.dp))
                        Icon(Icons.Rounded.ChevronRight, null)
                    }
                }
            }
        }
        item {
            Panel(tr("Фотографии года", "Photos of the year")) {
                if (report.photos.isEmpty()) Text(tr("Здесь появятся фотографии из записей этого года.", "Photos from this year will appear here."))
                else LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(report.photos, key = { (page, block) -> page.id + "/" + block.id }) { (page, block) ->
                        YearPhoto(vm, page.id, block.id, report.dates.getValue(page.id).format(dateText)) { open(page.id) }
                    }
                }
            }
        }
        item {
            var id by rememberSaveable(year) { mutableStateOf(pages.random().id) }
            val index = pages.indexOfFirst { it.id == id }.coerceAtLeast(0)
            val page = pages[index]
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Случайное воспоминание", "Random memory"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (pages.size > 1) IconButton({ id = pages[(index + Random.nextInt(1, pages.size)) % pages.size].id }) {
                    Icon(Icons.Rounded.Shuffle, tr("Другое воспоминание", "Another memory"))
                }
            }
            key(page.id) { DiaryCard(page, { open(page.id) }, vm) }
        }
        item {
            Text(tr("Избранное за год", "Favorites of the year"), Modifier.padding(horizontal = 18.dp), style = MaterialTheme.typography.titleMedium)
            if (favorites.isEmpty()) Text(tr("Отмечайте важные записи звёздочкой, чтобы они появились здесь.", "Star important entries to see them here."),
                Modifier.padding(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(favorites, key = { it.id }) { page -> DiaryCard(page, { open(page.id) }, vm) }
    }
    selection?.let { detail ->
        ModalBottomSheet(onDismissRequest = { selection = null }) {
            Text("${detail.title} · ${entryCount(detail.pages.size)}", Modifier.padding(20.dp), style = MaterialTheme.typography.titleLarge)
            LazyColumn(Modifier.fillMaxWidth()) {
                items(detail.pages, key = { it.id }) { page ->
                    DiaryCard(page, { selection = null; open(page.id) }, vm)
                }
            }
        }
    }
}

@Composable
private fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp), shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun YearCover(report: YearReview) {
    val colors = MaterialTheme.colorScheme
    val stats = report.stats
    Column(Modifier.padding(horizontal = 14.dp).clip(RoundedCornerShape(24.dp)).background(colors.surfaceContainerLow)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 164.dp)) {
            SceneLandscape(Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
            Spacer(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(Color(0xD6112038), Color(0xAB112038), Color(0x83112038)))))
            Column(Modifier.align(Alignment.CenterStart).padding(20.dp)) {
                Text(report.year.toString(), style = MaterialTheme.typography.displayMedium, color = Color.White)
                Text(entryCount(stats.pages.size), color = Color.White, style = MaterialTheme.typography.titleMedium)
            }
        }
        if (stats.pages.isEmpty()) Text(tr("За этот год пока нет открытых записей.", "No open entries this year."), Modifier.padding(16.dp))
        else Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(report.words to tr("Слов", "Words"), stats.activeDays to tr("Дней с записями", "Days with entries"), stats.longestStreak to tr("Дней подряд", "Day streak")).forEach { (n, label) ->
                Column(Modifier.weight(1f)) {
                    Text("%,d".format(ru, n), style = MaterialTheme.typography.titleLarge, color = colors.primary)
                    Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun HappyMonths(report: YearReview, select: (Int) -> Unit) {
    val best = report.months.filter { it.best }
    Panel(tr("Самые счастливые месяцы", "Happiest months")) {
        Text(tr("По доле записей с отметками 😎, 🙂 и 😆", "By percentage of entries marked 😎, 🙂 and 😆"), style = MaterialTheme.typography.bodyMedium)
        if (best.isEmpty()) Text(tr("В этом году пока нет таких отметок.", "No matching moods this year."))
        else LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(best) { m ->
                Surface(onClick = { select(m.month) }, shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                        Text(monthName(m.month), style = MaterialTheme.typography.titleMedium)
                        Text(tr("${m.happy} из ${m.size} · ${(100L * m.happy + m.size / 2) / m.size}%", "${m.happy} of ${m.size} · ${(100L * m.happy + m.size / 2) / m.size}%"))
                    }
                }
            }
        }
    }
}

@Composable
private fun MoodChart(report: YearReview, select: (Int) -> Unit) {
    val palette = listOf(Color(0xFFF9AF38), MaterialTheme.colorScheme.primary, Color(0xFFB97498))
    val peak = report.months.maxOf { it.size }
    Panel(tr("Записи по месяцам", "Entries by month")) {
        Text(tr("Как менялось настроение", "Mood over time"), style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(tr("Радость", "Joy"), tr("Спокойствие", "Calm"), tr("Грусть и злость", "Sadness and anger")).forEachIndexed { index, text ->
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.size(9.dp).background(palette[index], RoundedCornerShape(3.dp)))
                    Text(text, Modifier.padding(start = 5.dp), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        val columns = if (LocalConfiguration.current.screenWidthDp < 370 || LocalDensity.current.fontScale > 1.3f) 3 else 6
        report.months.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { m ->
                    Column(Modifier.weight(1f).clip(MaterialTheme.shapes.small)
                        .clickable(enabled = m.size > 0) { select(m.month) }
                        .semantics { contentDescription = tr("${monthName(m.month)}. Радость ${m.happy}, спокойствие ${m.calm}, грусть и злость ${m.difficult}", "${monthName(m.month)}. Joy ${m.happy}, calm ${m.calm}, sadness and anger ${m.difficult}") }
                        .padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(m.size.toString(), style = MaterialTheme.typography.labelMedium)
                        Column(Modifier.height(62.dp).width(18.dp).clip(RoundedCornerShape(5.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest), verticalArrangement = Arrangement.Bottom) {
                            listOf(m.happy, m.calm, m.difficult).forEachIndexed { index, count ->
                                if (count > 0) Spacer(Modifier.fillMaxWidth().height((62f * count / peak).dp).background(palette[index]))
                            }
                        }
                        Text(monthName(m.month).take(3), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Text(tr("Нажмите на месяц, чтобы перечитать записи.", "Tap a month to revisit entries."), style = MaterialTheme.typography.bodySmall)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(report.stats.moods.entries.sortedByDescending { it.value.size }) { (mood, pages) ->
                Text("${mood.emoji}  ${pages.size}", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun ActivityMap(report: YearReview, select: (LocalDate) -> Unit) {
    val first = LocalDate.of(report.year, 1, 1)
    val monday = first.minusDays(first.dayOfWeek.value - 1L)
    val weeks = (first.lengthOfYear() + first.dayOfWeek.value - 1 + 6) / 7
    val colors = MaterialTheme.colorScheme
    val levels = listOf(colors.primaryContainer, lerp(colors.primaryContainer, colors.primary, .24f),
        lerp(colors.primaryContainer, colors.primary, .64f), colors.primary)
    val cell = if (LocalDensity.current.fontScale > 1.5f) 56.dp else 48.dp
    Panel(tr("Карта активности", "Activity map")) {
        Text(tr("Каждая клетка — один день. Листайте по горизонтали.", "Each square is one day. Swipe horizontally."), style = MaterialTheme.typography.bodySmall)
        Row {
            Column {
                Spacer(Modifier.height(36.dp))
                listOf(tr("Пн", "Mo"), "", tr("Ср", "We"), "", tr("Пт", "Fr"), "", tr("Вс", "Su")).forEach { label ->
                    Box(Modifier.size(cell, cell), contentAlignment = Alignment.CenterStart) {
                        Text(label, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            LazyRow(Modifier.weight(1f)) {
                items(weeks) { index ->
                    val start = monday.plusWeeks(index.toLong())
                    Column {
                        Box(Modifier.size(cell, 36.dp)) {
                            val monthStart = start.plusDays(6)
                            if (monthStart.year == report.year && monthStart.dayOfMonth <= 7) {
                                Text(monthName(monthStart.monthValue).take(3), Modifier.requiredWidth(cell),
                                    style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                        repeat(7) { i ->
                            val date = start.plusDays(i.toLong())
                            val count = report.days[date]
                            if (count == null) Spacer(Modifier.size(cell))
                            else {
                                val color = levels[count.coerceAtMost(3)]
                                Box(Modifier.size(cell).clickable(enabled = count > 0) { select(date) }
                                    .clearAndSetSemantics { contentDescription = "${date.format(dateText)}, ${entryCount(count)}" }
                                    .padding(2.dp).background(color, RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center) {
                                    Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelMedium,
                                        color = if (color.luminance() > .18f) Color.Black else Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf("0", "1", "2", "3+").forEachIndexed { i, label ->
                Spacer(Modifier.size(14.dp).background(levels[i], RoundedCornerShape(4.dp)))
                Text(label, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun YearPhoto(vm: EntriesViewModel, id: String, block: String, label: String, open: () -> Unit) {
    var missing by remember { mutableStateOf(false) }
    val cache = LocalThumbnails.current
    val photo by produceState<ImageBitmap?>(null, id, block) {
        try {
            value = cache.load(id, block, 512) { vm.photo(id, block) }
            missing = value == null
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { missing = true }
    }
    Box(Modifier.size(132.dp, 152.dp).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.primaryContainer)
        .clickable(onClick = open), contentAlignment = Alignment.Center) {
        photo?.let { Image(it, tr("Фото от $label", "Photo from $label"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (missing) Icon(Icons.Rounded.BrokenImage, tr("Фото недоступно", "Photo unavailable"))
        Text(label, Modifier.align(Alignment.BottomStart).padding(8.dp).background(Color.Black.copy(alpha = .62f),
            RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 4.dp), color = Color.White,
            style = MaterialTheme.typography.labelMedium)
    }
}
