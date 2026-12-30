package dev.mydiary.presentation.ui.theme

import dev.mydiary.tr

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal enum class Paper(private val caption: () -> String) {
    PLAIN({ tr("Чистая", "Plain") }), LINES({ tr("В линейку", "Lined") }), GRID({ tr("В клетку", "Grid") }), DOTS({ tr("В точку", "Dotted") }), BOOK({ tr("Книжная", "Book") }), DARK({ tr("Тёмная", "Dark") });

    val label get() = caption()
}

internal data class PaperSettings(val paper: Paper, val size: Int, val spacing: Int) {
    val height get() = (size * spacing / 100f).sp
}

internal val LocalChangePaper = staticCompositionLocalOf<(PaperSettings) -> Unit> { {} }
internal val LocalPaper = compositionLocalOf { PaperSettings(Paper.PLAIN, 17, 153) }

@Composable
internal fun PaperPreferences(restored: Long, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("appearance", Context.MODE_PRIVATE) }
    var value by remember(restored) {
        mutableStateOf(PaperSettings(
            Paper.entries.find { it.name == prefs.getString("paper", null) } ?: Paper.PLAIN,
            prefs.getInt("size", 17), prefs.getInt("spacing", 153)))
    }
    CompositionLocalProvider(LocalPaper provides value, LocalChangePaper provides {
        value = it
        prefs.edit().putString("paper", it.paper.name).putInt("size", it.size).putInt("spacing", it.spacing).apply()
    }, content = content)
}

@Composable
internal fun PaperTheme(settings: PaperSettings, content: @Composable () -> Unit) {
    val colors = when (settings.paper) {
        Paper.BOOK -> lightColorScheme(surface = Color(0xFFFFF4DC), onSurface = Color(0xFF392C20),
            onSurfaceVariant = Color(0xFF685341), primary = Color(0xFF87532E), primaryContainer = Color(0xFFF4DFBD))
        Paper.DARK -> darkColorScheme(surface = Color(0xFF1C2028), onSurface = Color(0xFFE7E8EF),
            onSurfaceVariant = Color(0xFFBFC6D4), primary = Color(0xFFB2C9F4), primaryContainer = Color(0xFF354762))
        else -> MaterialTheme.colorScheme
    }
    val type = MaterialTheme.typography
    MaterialTheme(colorScheme = colors, typography = type.copy(bodyLarge = type.bodyLarge.copy(
        fontSize = settings.size.sp, lineHeight = settings.height)), content = content)
}

@Composable
internal fun PaperPattern(settings: PaperSettings, modifier: Modifier) {
    val kind = settings.paper
    if (kind != Paper.GRID && kind != Paper.LINES && kind != Paper.DOTS) return
    val ink = MaterialTheme.colorScheme.onSurface.copy(alpha = if (kind == Paper.DOTS) .19f else .095f)
    Canvas(modifier) {
        val step = if (kind == Paper.LINES) settings.height.toPx() else 20.dp.toPx()
        var y = step
        while (y < size.height) {
            if (kind == Paper.DOTS) {
                var x = step / 2
                while (x < size.width) {
                    drawCircle(ink, .9.dp.toPx(), Offset(x, y))
                    x += step
                }
            } else drawLine(ink, Offset(0f, y), Offset(size.width, y), .65.dp.toPx())
            y += step
        }
        if (kind == Paper.GRID) {
            var x = step / 2
            while (x < size.width) {
                drawLine(ink, Offset(x, 0f), Offset(x, size.height), .65.dp.toPx())
                x += step
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PaperControls(value: PaperSettings, change: (PaperSettings) -> Unit) {
    PaperTheme(value) {
        Surface(shape = MaterialTheme.shapes.medium, color = PaperColor) {
            Box(Modifier.fillMaxWidth()) {
                PaperPattern(value, Modifier.matchParentSize())
                Text(tr("Вечер у озера\nТихо шумят сосны.", "Evening by the lake\nThe pines rustle softly."), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Paper.entries.forEach { paper ->
            FilterChip(value.paper == paper, { change(value.copy(paper = paper)) }, label = { Text(paper.label) })
        }
    }
    Text(tr("Размер текста · ${value.size} sp", "Text size · ${value.size} sp"))
    Slider(value.size.toFloat(), { change(value.copy(size = it.roundToInt())) }, valueRange = 14f..24f, steps = 9)
    Text(tr("Межстрочный интервал", "Line spacing"))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(130, 153, 180).forEach { percent ->
            FilterChip(value.spacing == percent, { change(value.copy(spacing = percent)) }, label = { Text("$percent%") })
        }
    }
}

@Composable
internal fun PaperPicker(value: PaperSettings, change: (PaperSettings) -> Unit, close: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(tr("Оформление страницы", "Page style")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PaperControls(value, change)
            }
        },
        confirmButton = { TextButton(close) { Text(tr("Готово", "Done")) } },
        dismissButton = { TextButton({ change(PaperSettings(Paper.PLAIN, 17, 153)) }) { Text(tr("Сбросить", "Reset")) } })
}
