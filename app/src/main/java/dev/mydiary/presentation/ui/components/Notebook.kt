package dev.mydiary.presentation.ui.components

import dev.mydiary.tr

import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import dev.mydiary.presentation.ui.theme.DiaryScene
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import dev.mydiary.presentation.ui.theme.LocalDiaryScene
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.clearAndSetSemantics
import dev.mydiary.presentation.ui.theme.DiarySpacing
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mydiary.domain.model.Mood
import dev.mydiary.presentation.ui.theme.PaperColor
import dev.mydiary.presentation.ui.theme.CardTypeface
import androidx.compose.ui.text.font.FontWeight
import dev.mydiary.presentation.ui.theme.PaperPattern
import dev.mydiary.presentation.ui.theme.LocalPaper
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// The paper belongs to the window. Only the scrolling viewport follows the
// scaffold's bottom bar (keyboard, formatting panel or insertion controls).
@Composable
internal fun NotebookPaper(padding: PaddingValues, content: @Composable BoxScope.() -> Unit) {
    val paper = PaperColor
    val dark = paper.luminance() < .5f
    val direction = LocalLayoutDirection.current
    val bottom = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val insets = PaddingValues(start = padding.calculateStartPadding(direction),
        top = padding.calculateTopPadding(), end = padding.calculateEndPadding(direction), bottom = bottom)
    val viewportInset = (padding.calculateBottomPadding() - bottom).coerceAtLeast(0.dp)
    val shape = MaterialTheme.shapes.extraLarge
    Box(Modifier.fillMaxSize().padding(insets).padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = DiarySpacing.readingWidth).fillMaxSize()
            .shadow(3.dp, shape, ambientColor = Color(0x30274157), spotColor = Color(0x30274157))
            .background(paper)) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 208.dp)
                .aspectRatio(2.45f).testTag("paper-landscape")) {
                SceneLandscape(Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to paper, .19f to paper.copy(alpha = .94f), .52f to paper.copy(alpha = if (dark) .67f else .61f),
                    1f to paper.copy(alpha = if (dark) .4f else .28f)
                )))
            }
            PaperPattern(LocalPaper.current, Modifier.matchParentSize())
            Box(Modifier.fillMaxSize().padding(bottom = viewportInset).clip(androidx.compose.ui.graphics.RectangleShape),
                content = content)
        }
    }
}

@Composable
internal fun PageHeading(time: Long, mood: Mood, sticker: String?, changeDate: (() -> Unit)? = null,
    changeMood: (() -> Unit)? = null, moodMenu: @Composable () -> Unit = {},
    tools: @Composable RowScope.() -> Unit = {}) {
    val date = remember(time, ZoneId.systemDefault()) { Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()) }
    val ru = dev.mydiary.diaryLocale
    val month = remember(date) { date.format(DateTimeFormatter.ofPattern("LLLL yyyy", ru)) }
    val weekday = remember(date) { date.format(DateTimeFormatter.ofPattern("EEEE · HH:mm", ru)) }
    val colors = MaterialTheme.colorScheme
    val accent = dateRibbon(date.dayOfWeek)
    val large = LocalDensity.current.fontScale > 1.3f
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val selectable = if (changeDate != null) Modifier.clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClickLabel = tr("Изменить дату", "Change date"), onClick = changeDate) else Modifier
        Row(Modifier.weight(1f).then(selectable).heightIn(min = DiarySpacing.touch)
            .clearAndSetSemantics { contentDescription = dateLabel(time) }, verticalAlignment = Alignment.CenterVertically) {
            if (!large) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(date.dayOfMonth.toString().padStart(2, '0'), fontFamily = CardTypeface, fontWeight = FontWeight.ExtraBold,
                        fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-.5).sp, color = colors.onSurface)
                    Spacer(Modifier.width(44.dp).height(6.dp).background(accent, CircleShape))
                }
                Spacer(Modifier.width(12.dp))
            }
            Column {
                Text(if (large) "${date.dayOfMonth} $month" else month, color = colors.onSurface,
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = CardTypeface))
                if (large) Spacer(Modifier.width(44.dp).height(5.dp).background(accent, CircleShape))
                Text(if (large) weekday.substringAfter("· ") else weekday,
                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
        }
        tools()
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (changeMood == null) EntryMood(mood, sticker, if (sticker == null) 40 else 48)
            else Box(Modifier.fillMaxSize().clip(MaterialTheme.shapes.small).clickable(role = Role.Button,
                onClickLabel = tr("Выбрать настроение", "Choose mood"), onClick = changeMood), contentAlignment = Alignment.Center) {
                EntryMood(mood, sticker, if (sticker == null) 40 else 48)
            }
            moodMenu()
        }
    }
}

@Composable fun PageDate(time: Long, modifier: Modifier = Modifier) {
    val date = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
    val locale = dev.mydiary.diaryLocale
    if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f ||
        androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 365) {
        Column(modifier) {
            Text(date.format(DateTimeFormatter.ofPattern("dd MMM yyyy · HH:mm", locale)),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(36.dp).height(4.dp).background(dateRibbon(date.dayOfWeek), CircleShape))
        }
        return
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(IntrinsicSize.Max), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(date.dayOfMonth.toString().padStart(2, '0'), style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.fillMaxWidth().height(6.dp).background(
                dateRibbon(date.dayOfWeek), CircleShape))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(date.format(DateTimeFormatter.ofPattern("MMM yyyy", locale)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(date.format(DateTimeFormatter.ofPattern("EEEE · HH:mm", locale)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable fun MoodOrb(mood: Mood, modifier: Modifier = Modifier, size: Int = 68, onClick: (() -> Unit)? = null) {
    val label = tr("Настроение: ${mood.label}", "Mood: ${mood.label}")
    val appearance = modifier.size(size.dp).semantics { contentDescription = label }
    val target = if (onClick == null) appearance else appearance.clip(CircleShape).clickable(onClick = onClick)
    val night = PaperColor.luminance() < .5f
    Box(target.smoothGlyph {
        val w = this.size.minDimension
        val ink = if (night) Color(0xFF271D0C) else Color(0xFF030805)
        val tone = when (mood) {
            Mood.AFFECTION -> Color(0xFFF1ACC0)
            Mood.NEUTRAL -> Color(0xFFFFB451)
            Mood.CALM -> Color(0xFFD5F3BD)
            Mood.SMILE -> Color(0xFFFFDF99)
            Mood.LAUGH -> Color(0xFFFFBBD8)
            Mood.COOL -> Color(0xFFA9DBFF)
            Mood.CRYING -> Color(0xFFB5C3FF)
            Mood.ANGRY -> Color(0xFFFFA99F)
            Mood.TEARFUL -> Color(0xFFCFB7F6)
            Mood.SAD -> Color(0xFFACCFEF)
        }
        drawCircle(Brush.linearGradient(if (mood == Mood.AFFECTION) listOf(Color(0xFFFFD6E2), tone)
            else if (night) listOf(Color(0xFFFFEA87), Color(0xFFFFC331))
            else if (mood == Mood.NEUTRAL) listOf(Color(0xFFFFDA91), tone)
            else if (mood == Mood.CALM) listOf(Color(0xFFDDF7F1), Color(0xFFDBF5E1), tone)
            else listOf(Color(0xFFE1FAF8), tone)))
        val line = Stroke(w * .05f, cap = StrokeCap.Round)
        val sad = mood in listOf(Mood.SAD, Mood.TEARFUL, Mood.CRYING, Mood.ANGRY)
        for (x in listOf(.32f, .68f)) {
            when (mood) {
                Mood.CALM, Mood.LAUGH, Mood.CRYING, Mood.AFFECTION -> drawArc(ink, if (mood == Mood.LAUGH || mood == Mood.AFFECTION) 200f else 20f,
                    140f, false, Offset((x-.081f)*w, .316f*w), Size(.162f*w, .136f*w), style = line)
                Mood.COOL -> drawCircle(ink, .122f*w, Offset(w*x, .41f*w))
                else -> drawCircle(ink, w*.038f, Offset(w*x, .41f*w))
            }
            if (mood == Mood.ANGRY) drawLine(ink, Offset(w*x, w*.29f), Offset(w*(.5f+(x-.5f)*.5f), w*.34f), w*.045f, StrokeCap.Round)
            if (mood == Mood.CRYING || (mood == Mood.TEARFUL && x < .5f))
                drawLine(Color(0xFF539CEF), Offset(w*x, .51f*w), Offset(w*x, .63f*w), .055f*w, StrokeCap.Round)
        }
        if (mood == Mood.AFFECTION) {
            fun heart(x: Float, y: Float) {
                val shape = androidx.compose.ui.graphics.Path().apply {
                    moveTo(x*w, (y+.11f)*w)
                    for (side in listOf(-.11f, .11f)) {
                        cubicTo((x+2*side)*w, (y-.03f)*w, (x+side)*w, (y-.16f)*w, x*w, (y-.07f)*w)
                        lineTo(x*w, (y+.11f)*w)
                    }
                }
                drawPath(shape, Color(0xFFF5526F))
            }
            heart(.72f, .14f)
            heart(.14f, .54f)
            heart(.83f, .76f)
        }
        if (mood == Mood.COOL) drawLine(ink, Offset(.2f*w,.37f*w),Offset(.8f*w,.37f*w),.045f*w)
        if (mood == Mood.NEUTRAL) drawLine(ink, Offset(.405f*w,.71f*w), Offset(.595f*w,.71f*w), .044f*w, StrokeCap.Round)
        else if (mood == Mood.LAUGH) drawArc(ink, 0f, 180f, true, Offset(.32f*w,.38f*w),Size(.36f*w,.4f*w))
        else drawArc(ink, if (sad) 205f else 25f, 130f, false, Offset(.374f*w, (if (sad) .61f else .54f)*w),
            Size(.252f*w,.19f*w), style = line)
    })
}

@Composable fun MoodChooser(selected: Mood, choose: (Mood) -> Unit) {
    val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f ||
        androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 360
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(tr("Как вы себя чувствуете?", "How are you feeling?"), style = MaterialTheme.typography.titleLarge)
        Mood.entries.chunked(if (large) 2 else 3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { mood ->
                    val active = mood == selected
                    Surface(shape = RoundedCornerShape(18.dp), color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(if (active) 2.dp else 1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.weight(1f).selectable(active, role = Role.RadioButton, onClick = { choose(mood) }).semantics { contentDescription = tr("Выбрать настроение: ${mood.label}", "Choose mood: ${mood.label}") }) {
                        Column(Modifier.padding(horizontal = 3.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            MoodOrb(mood, size = 38)
                            Text(mood.label, style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center, minLines = 2)
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.tagFill(sakura: Boolean, light: Boolean, tint: Color): Modifier = when {
    sakura -> drawWithCache {
        val base = Brush.horizontalGradient(0f to Color(0xFF435F84), .72f to Color(0xFF2D4057),
            1f to Color(0xFF2C4059))
        val glow = Brush.radialGradient(listOf(Color(0xFF476895), Color.Transparent),
            center = Offset(size.width * .92f, size.height * 1.45f), radius = size.height * 1.45f)
        onDrawBehind {
            drawRect(base)
            drawRect(glow)
        }
    }
    light -> background(Brush.linearGradient(listOf(Color(0xFFD9EBFF), Color(0xFFD3E8FD), Color(0xFFD8EBFF))))
    else -> background(tint.copy(alpha = .24f))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun TagChips(tags: List<String>, onTagClick: ((String) -> Unit)? = null, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val light = colors.surface.luminance() > .5f
    val sakura = LocalDiaryScene.current == DiaryScene.NIGHT_SAKURA
    val textColor = when {
        sakura -> Color(0xFFD1F0FF)
        light -> Color(0xFF48535D)
        else -> colors.onSurface
    }
    val textStyle = MaterialTheme.typography.labelMedium.copy(fontFamily = CardTypeface,
        fontWeight = if (light) FontWeight(550) else FontWeight.Medium, fontSize = 13.sp,
        lineHeight = 17.sp, letterSpacing = if (light) (-.1).sp else 0.sp)
    val tints = listOf(colors.primary, Color(0xFF368C78), Color(0xFF9870C8), Color(0xFFDB8753))
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        tags.forEach { tag ->
            val chip = Modifier.clip(CircleShape).tagFill(sakura, light, tints[tag.hashCode().mod(tints.size)])
            val touch = if (onTagClick == null) Modifier else Modifier.clip(CircleShape)
                .clickable(role = Role.Button) { onTagClick(tag) }.minimumInteractiveComponentSize()
            Box(touch, contentAlignment = Alignment.Center) {
                Text("#$tag", style = textStyle, color = textColor,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = chip.padding(start = 13.dp, end = 13.dp, top = 4.dp, bottom = 6.5.dp))
            }
        }
    }
}
