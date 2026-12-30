package dev.mydiary.presentation.ui.components

import dev.mydiary.tr

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.*
import dev.mydiary.domain.model.*
import dev.mydiary.presentation.ui.theme.Handwriting

@Composable
fun styledBody(text: String, marks: List<BodyFormat>): AnnotatedString {
    val accent = MaterialTheme.colorScheme.primary
    return remember(text, marks, accent) {
        buildAnnotatedString {
            append(text)
            for (mark in marks) {
                val style = when (mark.ink) {
                    Ink.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                    Ink.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                    Ink.UNDERLINE, Ink.STRIKE -> continue
                    Ink.ROSE -> SpanStyle(background = Color(0x55F46797))
                    Ink.HONEY -> SpanStyle(background = Color(0x66F4B52B))
                    Ink.MINT -> SpanStyle(background = Color(0x5533BC8C))
                    Ink.SKY -> SpanStyle(background = Color(0x555498FF))
                    Ink.HIGHLIGHT -> SpanStyle(background = accent.copy(alpha = .26f))
                    Ink.ACCENT -> SpanStyle(color = accent)
                    Ink.LARGE -> SpanStyle(fontSize = 1.4.em)
                    Ink.SERIF -> SpanStyle(fontFamily = FontFamily.Serif)
                    Ink.SCRIPT -> SpanStyle(fontFamily = Handwriting)
                }
                addStyle(style, mark.start, mark.end)
            }
            // Compose replaces decorations on overlap. Combine them for shared segments.
            forEachDecoration(marks) { start, end, underline, strike ->
                val decoration = when {
                    underline && strike -> TextDecoration.Underline + TextDecoration.LineThrough
                    underline -> TextDecoration.Underline
                    else -> TextDecoration.LineThrough
                }
                addStyle(SpanStyle(textDecoration = decoration), start, end)
            }
        }
    }
}

@Composable
fun WritingTools(editor: BodyEditor, openFormatting: () -> Unit, addTag: () -> Unit, canAddTag: Boolean, insert: (BlockKind) -> Unit) {
    var panel by remember { mutableStateOf("") }
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 5.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (panel.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ListMarker.entries.forEach { marker ->
                    AssistChip(onClick = { editor.list(marker); panel = "" }, label = { Text("${marker.symbol}  ${marker.label}") })
                }
            }
            Row(Modifier.fillMaxWidth().padding(4.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.SpaceEvenly) {
                FilledTonalIconButton(onClick = openFormatting) {
                    Icon(Icons.Rounded.TextFormat, tr("Форматирование", "Formatting"))
                }
                IconToggleButton(checked = panel == "list", onCheckedChange = { panel = if (it) "list" else "" }) {
                    Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, tr("Списки", "Lists"))
                }
                IconButton(onClick = { insert(BlockKind.TASK) }) { Icon(Icons.Rounded.CheckBox, tr("Добавить задачу", "Add task")) }
                IconButton(onClick = addTag, enabled = canAddTag) { Icon(Icons.Rounded.Tag, tr("Добавить тег", "Add tag")) }
                IconButton(onClick = { insert(BlockKind.PHOTO) }) { Icon(Icons.Rounded.AddPhotoAlternate, tr("Добавить фото", "Add photo")) }
                IconButton(onClick = { insert(BlockKind.DRAWING) }) { Icon(Icons.Rounded.Brush, tr("Нарисовать", "Draw")) }
                IconButton(onClick = { insert(BlockKind.AUDIO) }) { Icon(Icons.Rounded.Mic, tr("Записать аудио", "Record audio")) }
                IconButton(onClick = { insert(BlockKind.TEXT) }) { Icon(Icons.AutoMirrored.Rounded.Notes, tr("Добавить абзац", "Add paragraph")) }
                IconButton(onClick = { insert(BlockKind.QUOTE) }) { Icon(Icons.Rounded.FormatQuote, tr("Добавить цитату", "Add quote")) }
                IconButton(onClick = { insert(BlockKind.DIVIDER) }) { Icon(Icons.Rounded.HorizontalRule, tr("Вставить разделитель", "Insert divider")) }
            }
        }
    }
}
