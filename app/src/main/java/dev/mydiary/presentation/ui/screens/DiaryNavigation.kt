package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr
import dev.mydiary.presentation.ui.theme.LocalHeadingStyle
import dev.mydiary.domain.model.preview

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import dev.mydiary.presentation.ui.theme.LocalDiaryScene
import dev.mydiary.presentation.ui.theme.DiaryScene
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.mydiary.presentation.ui.components.EntryMood
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import dev.mydiary.presentation.ui.theme.DiarySpacing
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mydiary.domain.model.Entry
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal enum class DiaryTab(private val caption: () -> String) {
    FEED({ tr("Дневник", "Diary") }), CALENDAR({ tr("Календарь", "Calendar") }), FAVORITES({ tr("Избранное", "Favorites") }),
    STATS({ tr("Статистика", "Statistics") }), TRASH({ tr("Корзина", "Trash") });

    val title get() = caption()
}

@Composable
private fun TabGlyph(item: DiaryTab, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        val stroke = Stroke(1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(x: Float, y: Float, end: Float, width: Float = 1.8f) =
            drawLine(color, Offset(x*u, y*u), Offset(x*u, end*u), width*u, StrokeCap.Round)
        when (item) {
            DiaryTab.FEED -> for (side in listOf(-1f, 1f)) {
                fun x(distance: Float) = (12 + side * distance) * u
                drawPath(Path().apply {
                    moveTo(x(.65f), 5.6f*u)
                    cubicTo(x(3f), 3.6f*u, x(9f), 3.5f*u, x(11f), 5.8f*u)
                    lineTo(x(11f), 20*u)
                    cubicTo(x(8f), 18*u, x(4f), 18*u, x(.65f), 20*u)
                    close()
                }, color)
            }
            DiaryTab.CALENDAR -> {
                drawRoundRect(color, Offset(3*u,4*u), Size(18*u,17*u), CornerRadius(2.5f*u), style = stroke)
                line(8f,2f,6f)
                line(16f,2f,6f)
                drawLine(color, Offset(3*u,9*u), Offset(21*u,9*u), stroke.width)
            }
            DiaryTab.FAVORITES -> drawPath(Path().apply {
                moveTo(12*u, 2*u)
                lineTo(15.3f*u, 8.4f*u)
                lineTo(22*u, 9.5f*u)
                lineTo(17*u, 14.5f*u)
                lineTo(18.3f*u, 21*u)
                lineTo(12*u, 17.8f*u)
                lineTo(5.7f*u, 21*u)
                lineTo(7*u, 14.5f*u)
                lineTo(2*u, 9.5f*u)
                lineTo(8.7f*u, 8.4f*u)
                close()
            }, color, style = stroke)
            DiaryTab.STATS -> {
                line(5f, 9f, 20f, 2.8f)
                line(12f, 3f, 20f, 2.8f)
                line(19f, 13f, 20f, 2.8f)
            }
            DiaryTab.TRASH -> Unit
        }
    }
}

@Composable
internal fun DiaryNavigation(tab: DiaryTab, select: (DiaryTab) -> Unit, create: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .5f
    val sakura = LocalDiaryScene.current == DiaryScene.NIGHT_SAKURA
    val fill = if (sakura) listOf(Color(0xFF243F54), Color(0xFF1F3046), Color(0xFF363953))
    else if (LocalDiaryScene.current == DiaryScene.SPRING && !dark)
        listOf(Color(0xFFD4E8FE), Color(0xFFEDF3F0), Color(0xFFFFF5DF))
    else listOf(colors.surfaceContainerHigh, colors.surface, colors.surfaceContainerHigh)
    val ink = colors.onSurface
    BoxWithConstraints(Modifier.navigationBarsPadding().fillMaxWidth()) {
        // Scale the visible artwork on narrow screens independently of the touch targets.
        val scale = (maxWidth / 410.dp).coerceIn(.8f, 1f)
        val compact = maxWidth < 360.dp
        val largeText = LocalDensity.current.fontScale > 1.15f
        val labelsBelow = 348.dp * LocalDensity.current.fontScale > maxWidth && (largeText || maxWidth < 340.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 3.dp)
                .clip(CircleShape).background(Brush.horizontalGradient(fill))
                .border(.6.dp, Color.White.copy(alpha = if (dark) .09f else .68f), CircleShape)
                .selectableGroup().padding(horizontal = 9.dp * scale, vertical = if (labelsBelow) 4.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically) {
                DiaryTab.entries.filterNot { it == DiaryTab.TRASH }.forEach { item ->
                    if (item == DiaryTab.FAVORITES) {
                        val touch = remember { MutableInteractionSource() }
                        val pressed by touch.collectIsPressedAsState()
                        val press = animateFloatAsState(if (pressed) 1f else 0f, tween(if (pressed) 80 else 155), label = "create")
                        Box(Modifier.width(68.dp * scale).offset(y = if (labelsBelow) 0.dp else (-4).dp), contentAlignment = Alignment.Center) {
                            FloatingActionButton(onClick = create, interactionSource = touch,
                                modifier = Modifier.size((54.dp * scale).coerceAtLeast(48.dp)),
                                shape = CircleShape, containerColor = ink, elevation = FloatingActionButtonDefaults.elevation(0.dp),
                                contentColor = if (sakura) Color(0xFF11131C) else colors.surface) {
                                Icon(Icons.Rounded.Add, tr("Новая запись", "New entry"), Modifier.size(34.dp * scale).graphicsLayer {
                                    scaleX = 1f - .18f * press.value
                                    scaleY = scaleX
                                    rotationZ = 15f * press.value
                                })
                            }
                        }
                    }
                    val active = item == tab
                    val selection by animateFloatAsState(if (active) 1f else 0f, tween(180), label = "tab")
                    Column(Modifier.weight(1f).heightIn(min = DiarySpacing.touch)
                        .semantics { if (labelsBelow) contentDescription = item.title }.selectable(selected = active, role = Role.Tab, onClick = { select(item) })
                        .padding(top = 13.dp * scale, bottom = 17.dp * scale),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(55.dp * scale, 29.dp * scale), contentAlignment = Alignment.Center) {
                            val indicator = if (sakura) colors.primary else ink
                            Spacer(Modifier.matchParentSize().background(indicator.copy(alpha = selection), CircleShape))
                            TabGlyph(item, androidx.compose.ui.graphics.lerp(ink, colors.surface, selection),
                                Modifier.size((if (item == DiaryTab.FEED) 22.dp else 20.dp) * scale))
                        }
                        if (!labelsBelow) {
                            Spacer(Modifier.height(3.dp * scale))
                            Text(item.title, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                style = MaterialTheme.typography.labelSmall, color = if (active || dark) ink else ink.copy(alpha = .78f),
                                fontSize = if (compact) 10.sp else 11.sp, lineHeight = 14.sp,
                                maxLines = if (largeText) 2 else 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (labelsBelow) Text(tab.title, Modifier.clearAndSetSemantics {}.padding(vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium, color = ink)
        }
    }
}

private val ru = dev.mydiary.diaryLocale
private val monthName = DateTimeFormatter.ofPattern("LLLL yyyy", ru)
private val dayName = DateTimeFormatter.ofPattern("d MMMM yyyy", ru)

@Composable
internal fun DiaryCalendar(day: LocalDate, today: LocalDate, days: Map<LocalDate, List<Entry>>, choose: (LocalDate) -> Unit) {
    var yearView by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale
    val screenWidth = LocalConfiguration.current.screenWidthDp
    val margin = ((screenWidth - 336) / 2).coerceIn(0, 14).dp
    val simpleGrid = screenWidth < 336 || fontScale > 1.35f
    Card(Modifier.fillMaxWidth().padding(horizontal = margin, vertical = 8.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow)) {
        key(yearView) {
            CalendarPages(day, today, days, simpleGrid, yearView, choose, { yearView = !yearView })
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(day.format(dayName), Modifier.weight(1f), fontWeight = FontWeight.Medium)
            TextButton({ choose(today); yearView = false }) { Text(tr("Сегодня", "Today")) }
        }
    }
}

// Use a local origin so a restored calendar always starts at the selected date.
// Selection is committed only after settling, never during a cancelled drag.
@Composable
private fun CalendarPages(day: LocalDate, today: LocalDate, days: Map<LocalDate, List<Entry>>,
    simpleGrid: Boolean, yearView: Boolean, choose: (LocalDate) -> Unit, toggle: () -> Unit) {
    val origin = remember { day }
    val center = 120_000
    val pager = remember { PagerState(currentPage = center, pageCount = { 2 * center + 1 }) }
    val scope = rememberCoroutineScope()
    fun index(date: LocalDate): Int {
        val years = date.year - origin.year
        return center + if (yearView) years else years * 12 + date.monthValue - origin.monthValue
    }
    fun at(page: Int, base: LocalDate): LocalDate {
        val delta = (page - index(base)).toLong()
        return if (yearView) base.plusYears(delta) else base.plusMonths(delta)
    }
    val selected by rememberUpdatedState(day)
    val commit by rememberUpdatedState(choose)
    val slide = tween<Float>(330, easing = FastOutSlowInEasing)
    fun turn(delta: Int) {
        val next = (pager.targetPage + delta).coerceIn(0, pager.pageCount - 1)
        scope.launch { pager.animateScrollToPage(next, animationSpec = slide) }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { page ->
            if (index(selected) != page) commit(at(page, selected))
        }
    }
    // The Today action and the shortcut from the feed can change the date externally.
    LaunchedEffect(day) {
        val target = index(day)
        if (target != pager.settledPage) pager.animateScrollToPage(target, animationSpec = slide)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ turn(-1) }, Modifier.size(48.dp)) {
            Icon(Icons.Rounded.ChevronLeft, if (yearView) tr("Предыдущий год", "Previous year") else tr("Предыдущий месяц", "Previous month"))
        }
        TextButton(toggle, Modifier.weight(1f)) {
            AnimatedContent(pager.currentPage, transitionSpec = {
                fadeIn(tween(145)) togetherWith fadeOut(tween(90))
            }, label = "Calendar heading") { page ->
                val date = at(page, origin)
                Text(if (yearView) date.year.toString() else date.format(monthName).replaceFirstChar { it.titlecase() },
                    style = MaterialTheme.typography.titleMedium)
            }
            Icon(if (yearView) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
        }
        IconButton({ turn(1) }, Modifier.size(48.dp)) {
            Icon(Icons.Rounded.ChevronRight, if (yearView) tr("Следующий год", "Next year") else tr("Следующий месяц", "Next month"))
        }
    }
    HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().testTag("month-grid"),
        verticalAlignment = Alignment.Top, pageSpacing = 8.dp) { page ->
        Column(Modifier.fillMaxWidth()) {
            val date = at(page, day)
            CalendarGrid(date, today, days, simpleGrid, yearView) { chosen ->
                choose(chosen)
                if (yearView) toggle()
            }
        }
    }
}

@Composable
private fun CalendarGrid(day: LocalDate, today: LocalDate, days: Map<LocalDate, List<Entry>>,
    simpleGrid: Boolean, yearView: Boolean, choose: (LocalDate) -> Unit) {
    val colors = MaterialTheme.colorScheme
    if (yearView) {
        val counts = remember(days, day.year) {
            days.filterKeys { it.year == day.year }.entries.groupBy { it.key.monthValue }
                .mapValues { group -> group.value.sumOf { it.value.size } }
        }
        val columns = if (simpleGrid) 2 else 3
        for (row in 0 until 12 / columns) {
            Row(Modifier.fillMaxWidth()) {
                for (m in 1..columns) {
                    val month = day.withMonth(row * columns + m)
                    TextButton({ choose(month) }, Modifier.weight(1f)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(month.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, ru))
                            Text((counts[month.monthValue] ?: 0).toString(), color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    } else {
        val first = day.withDayOfMonth(1)
        val columns = if (simpleGrid) 4 else 7
        val offset = if (simpleGrid) 0 else first.dayOfWeek.value - 1
        if (!simpleGrid) Row(Modifier.fillMaxWidth()) {
            listOf(tr("Пн", "Mo"), tr("Вт", "Tu"), tr("Ср", "We"), tr("Чт", "Th"), tr("Пт", "Fr"), tr("Сб", "Sa"), tr("Вс", "Su")).forEach {
                Box(Modifier.weight(1f).heightIn(min = 26.dp), contentAlignment = Alignment.Center) {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
            }
        }
        // Stable height while paging between four-, five- and six-week months.
        repeat(if (simpleGrid) 8 else 6) { row ->
            Row(Modifier.fillMaxWidth()) {
                repeat(columns) { index ->
                    val date = first.plusDays((row * columns + index - offset).toLong())
                    if (date.month != day.month) Spacer(Modifier.weight(1f).height(DiarySpacing.touch))
                    else {
                        val pages = days[date].orEmpty()
                        val active = date == day
                        val mood = pages.firstOrNull()?.mood
                        val fill = when {
                            active -> colors.primary
                            date == today -> colors.primaryContainer
                            else -> Color.Transparent
                        }
                        Column(Modifier.weight(1f).heightIn(min = DiarySpacing.touch)
                            .clip(MaterialTheme.shapes.small).clickable(role = Role.Button) { choose(date) }
                            .clearAndSetSemantics {
                                contentDescription = date.format(dayName)
                                stateDescription = (if (date == today) tr("Сегодня. ", "Today. ") else "") + tr("Записей: ${pages.size}", "Entries: ${pages.size}") +
                                    (mood?.let { tr(". Настроение: ${it.label}", ". Mood: ${it.label}") } ?: "")
                                selected = active
                            }, horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center) {
                            if (simpleGrid) Text(date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, ru),
                                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                            Box(Modifier.sizeIn(minWidth = 36.dp, minHeight = 36.dp).background(fill, CircleShape),
                                contentAlignment = Alignment.Center) {
                                if (!active && mood != null) EntryMood(mood, pages.first().pageStyle.sticker, 28)
                                else Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelLarge,
                                    color = if (active) colors.onPrimary else colors.onSurface)
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.trashItems(entries: List<Entry>, restore: (String) -> Unit, purge: (String) -> Unit) {
    item {
        Text(if (entries.isEmpty()) tr("Корзина пуста", "Trash is empty") else tr("Записи хранятся в корзине 30 дней.", "Deleted entries stay here for 30 days."),
            Modifier.padding(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    items(entries, key = { it.id }) { entry ->
        var confirm by remember { mutableStateOf(false) }
        Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp), shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    dev.mydiary.presentation.ui.components.PageDate(entry.createdAt, Modifier.weight(1f))
                    EntryMood(entry.mood, entry.pageStyle.sticker, 30)
                }
                if (entry.title.isNotBlank()) Text(entry.title, style = LocalHeadingStyle.current.card)
                if (entry.preview.isNotBlank()) Text(entry.preview, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ restore(entry.id) }) { Text(tr("Восстановить", "Restore")) }
                    Spacer(Modifier.weight(1f))
                    IconButton({ confirm = true }) { Icon(Icons.Rounded.DeleteForever, tr("Удалить навсегда", "Delete forever"), tint = MaterialTheme.colorScheme.error) }
                }
            }
        }
        if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text(tr("Удалить навсегда?", "Delete forever?")) },
            text = { Text(tr("Восстановить эту запись из корзины будет невозможно.", "You won’t be able to restore this entry.")) },
            confirmButton = { TextButton({ confirm = false; purge(entry.id) }) { Text(tr("Удалить навсегда", "Delete forever"), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ confirm = false }) { Text(tr("Отмена", "Cancel")) } })
    }
}
