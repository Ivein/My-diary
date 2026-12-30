package dev.mydiary.presentation.ui.components

import dev.mydiary.tr

import android.graphics.Typeface
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import dev.mydiary.domain.model.*
import dev.mydiary.presentation.ui.theme.Handwriting

fun PageFont.family(): FontFamily = when (this) {
    PageFont.DEFAULT, PageFont.ITALIC -> FontFamily.SansSerif
    PageFont.SERIF -> FontFamily.Serif
    PageFont.MONO -> FontFamily.Monospace
    PageFont.SCRIPT -> Handwriting
    PageFont.CONDENSED -> FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL))
    PageFont.LIGHT -> FontFamily(Typeface.create("sans-serif-light", Typeface.NORMAL))
    PageFont.DISPLAY -> FontFamily(Typeface.create("sans-serif-black", Typeface.NORMAL))
    PageFont.SLAB -> FontFamily(Typeface.create("serif-monospace", Typeface.NORMAL))
}

fun PageStyle.applyTo(base: TextStyle): TextStyle {
    val size = when (heading) { 1 -> 30.sp; 2 -> 25.sp; 3 -> 21.sp; else -> base.fontSize }
    return base.copy(fontFamily = font.family(), fontSize = size,
        lineHeight = if (heading == 0) base.lineHeight else size * 1.3f,
        fontStyle = if (font == PageFont.ITALIC) FontStyle.Italic else FontStyle.Normal,
        textAlign = when (align) { PageAlign.LEFT -> TextAlign.Left; PageAlign.CENTER -> TextAlign.Center; PageAlign.RIGHT -> TextAlign.Right })
}

@Composable
private fun Cell(label: String, selected: Boolean, click: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = modifier, shape = RoundedCornerShape(8.dp),
        border = if (selected) androidx.compose.foundation.BorderStroke(1.5.dp, colors.primary) else null,
        color = if (selected) colors.primaryContainer else colors.onSurface.copy(alpha = .055f),
        contentColor = if (selected) colors.primary else colors.onSurface) {
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.Button, onClick = click).semantics { contentDescription = label },
            contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun FormatRow(content: @Composable RowScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxOf(maxWidth, 48.dp * 6 + 20.dp)
        Row(Modifier.horizontalScroll(rememberScrollState()).width(width),
            horizontalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

@Composable
fun InkRow(active: (Ink) -> Boolean, toggle: (Ink) -> Unit) {
    val options = listOf(Ink.BOLD to Icons.Rounded.FormatBold, Ink.ITALIC to Icons.Rounded.FormatItalic,
        Ink.UNDERLINE to Icons.Rounded.FormatUnderlined, Ink.STRIKE to Icons.Rounded.StrikethroughS,
        Ink.HIGHLIGHT to Icons.Rounded.BorderColor, Ink.ACCENT to Icons.Rounded.FormatColorText)
    FormatRow {
        options.forEach { (ink, icon) ->
            if (ink == Ink.HIGHLIGHT) {
                var palette by remember { mutableStateOf(false) }
                Box(Modifier.weight(1f)) {
                    Cell(ink.label, markerInks.any(active), { palette = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Icon(icon, null, Modifier.size(21.dp))
                    }
                    DropdownMenu(palette, { palette = false }) {
                        markerInks.zip(listOf(MaterialTheme.colorScheme.primary, androidx.compose.ui.graphics.Color(0xFFF46797),
                            androidx.compose.ui.graphics.Color(0xFFF4B52B), androidx.compose.ui.graphics.Color(0xFF33BC8C),
                            androidx.compose.ui.graphics.Color(0xFF5498FF))).forEach { (colorInk, color) ->
                            DropdownMenuItem({ Text(if (colorInk == Ink.HIGHLIGHT) tr("Цвет темы", "Theme color") else colorInk.label) },
                                { palette = false; toggle(colorInk) },
                                leadingIcon = { Icon(Icons.Rounded.Circle, null, tint = color) },
                                trailingIcon = { if (active(colorInk)) Icon(Icons.Rounded.Check, tr("Выбрано", "Selected")) })
                        }
                    }
                }
            } else Cell(ink.label, active(ink), { toggle(ink) }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                Icon(icon, null, Modifier.size(21.dp))
            }
        }
    }
}

@Composable
fun FontPanel(page: Entry, update: (Entry) -> Unit, keyboard: () -> Unit, modifier: Modifier) {
    val style = page.pageStyle
    Surface(modifier, shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp), shadowElevation = 4.dp,
        color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(tr("Шрифт", "Font"), Modifier.align(Alignment.Center), style = MaterialTheme.typography.titleMedium)
                IconButton(keyboard, Modifier.align(Alignment.CenterEnd)) { Icon(Icons.Rounded.Keyboard, tr("Вернуться к клавиатуре", "Back to keyboard")) }
            }
            InkRow(page::wholeActive) { ink -> update(page.restyle(style, clear = if (ink in markerInks) markerInks else emptySet(), toggle = ink)) }
            FormatRow {
                listOf(Triple(PageAlign.LEFT, tr("По левому краю", "Align left"), Icons.Rounded.FormatAlignLeft),
                    Triple(PageAlign.CENTER, tr("По центру", "Center"), Icons.Rounded.FormatAlignCenter),
                    Triple(PageAlign.RIGHT, tr("По правому краю", "Align right"), Icons.Rounded.FormatAlignRight)).forEach { (align, label, icon) ->
                    Cell(label, style.align == align, { update(page.restyle(style.copy(align = align))) }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(icon, null, Modifier.size(20.dp))
                    }
                }
                for (level in 1..3) {
                    Cell(tr("Заголовок H$level", "Heading H$level"), style.heading == level, {
                        update(page.restyle(style.copy(heading = if (style.heading == level) 0 else level), setOf(Ink.LARGE)))
                    }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("H$level") }
                }
            }
            PageFont.entries.chunked(if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) 2 else 3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    row.forEach { font ->
                        Cell(font.label, style.font == font, {
                            update(page.restyle(style.copy(font = font), setOf(Ink.SCRIPT, Ink.SERIF)))
                        }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                            Text(font.label, fontFamily = font.family(), fontStyle = if (font == PageFont.ITALIC) FontStyle.Italic else FontStyle.Normal)
                        }
                    }
                }
            }
        }
    }
}
