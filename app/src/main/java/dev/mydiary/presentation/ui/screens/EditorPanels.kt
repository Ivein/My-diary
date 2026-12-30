package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.Notes
import dev.mydiary.presentation.ui.theme.DiarySpacing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.mydiary.domain.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
internal fun ReadingTime(page: Entry, modifier: Modifier = Modifier) {
    val count by produceState<Int?>(null, page) {
        delay(250)
        value = withContext(Dispatchers.Default) { page.wordCount() }
    }
    val words = count ?: return
    if (words == 0) return
    val unit = when {
        dev.mydiary.english -> if (words == 1) "word" else "words"
        words % 100 in 11..14 -> tr("слов", "words")
        words % 10 == 1 -> tr("слово", "word")
        words % 10 in 2..4 -> tr("слова", "words")
        else -> tr("слов", "words")
    }
    Text(tr("$words $unit · ${(words + 199) / 200} мин", "$words $unit · ${(words + 199) / 200} min"), modifier, style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun PageDivider() {
    Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f))
        Text("✦", Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.primary)
        HorizontalDivider(Modifier.weight(1f))
    }
}

@Composable
internal fun QuotePanel(content: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .4f)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Rounded.FormatQuote, tr("Цитата", "Quote"), Modifier.padding(top = 12.dp), tint = MaterialTheme.colorScheme.primary)
            Box(Modifier.weight(1f)) { content() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TemplateSheet(close: () -> Unit, select: (PageTemplate) -> Unit) {
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("Шаблоны", "Templates"), style = MaterialTheme.typography.headlineSmall)
            Text(tr("Вопросы появятся в конце записи. Их можно менять или удалить.", "Prompts appear at the end of your entry. Edit or remove them anytime."), style = MaterialTheme.typography.bodyMedium)
            PageTemplate.entries.forEach { template ->
                FilledTonalButton({ select(template) }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
                    Column(Modifier.weight(1f)) {
                        Text(template.label, style = MaterialTheme.typography.titleMedium)
                        Text(template.questions.first(), style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Rounded.Add, null)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OrderSheet(page: Entry, close: () -> Unit, apply: (Entry) -> Unit) {
    val initial = remember(page) { page.movableBlocks() }
    var items by remember(page) { mutableStateOf(initial) }
    val scroll = rememberScrollState()
    val height = with(LocalDensity.current) { 60.dp.roundToPx().toFloat() }
    var dragging by remember { mutableIntStateOf(-1) }
    var delta by remember { mutableFloatStateOf(0f) }
    var startScroll by remember { mutableIntStateOf(0) }
    val movement = delta + scroll.value - startScroll
    val target = (dragging + (movement / height).roundToInt()).coerceIn(0, items.lastIndex)
    fun move(from: Int, to: Int) {
        items = items.toMutableList().apply { add(to, removeAt(from)) }
    }
    LaunchedEffect(dragging) {
        if (dragging < 0) return@LaunchedEffect
        while (dragging >= 0) {
            val y = (dragging + .5f) * height + delta - startScroll
            when {
                y < height * .6f -> scroll.scrollBy(-height / 10)
                y > scroll.viewportSize - height * .6f -> scroll.scrollBy(height / 10)
            }
            delay(16)
        }
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 16.dp)) {
            Text(tr("Порядок блоков", "Block order"), style = MaterialTheme.typography.headlineSmall)
            Text(tr("Потяните за значок справа", "Drag the handle on the right"), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
            Column(Modifier.weight(1f, fill = false).verticalScroll(scroll)) {
                items.forEachIndexed { i, block -> key(block.id) {
                    val held = dragging == i
                    val offset = when {
                        held -> movement
                        dragging < 0 -> 0f
                        i > dragging && i <= target -> -height
                        i < dragging && i >= target -> height
                        else -> 0f
                    }
                    Surface(Modifier.fillMaxWidth().height(60.dp).zIndex(if (held) 1f else 0f)
                        .graphicsLayer { translationY = offset }.padding(vertical = 3.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = if (held) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", color = MaterialTheme.colorScheme.primary)
                            Text(block.plain.ifBlank { tr("Абзац", "Paragraph") }, Modifier.weight(1f).padding(horizontal = 12.dp),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Box(Modifier.size(48.dp).semantics {
                                contentDescription = tr("Переместить блок ${i + 1}", "Move block ${i + 1}")
                                customActions = buildList {
                                    if (i > 0) add(CustomAccessibilityAction(tr("Выше", "Move up")) { move(i, i - 1); true })
                                    if (i < items.lastIndex) add(CustomAccessibilityAction(tr("Ниже", "Move down")) { move(i, i + 1); true })
                                }
                            }.pointerInput(i, height) {
                                detectDragGestures(onDragStart = {
                                    startScroll = scroll.value
                                    delta = 0f
                                    dragging = i
                                }, onDragCancel = { dragging = -1 }, onDragEnd = {
                                    if (dragging == i) {
                                        val distance = delta + scroll.value - startScroll
                                        move(i, (i + (distance / height).roundToInt()).coerceIn(0, items.lastIndex))
                                    }
                                    dragging = -1
                                }) { change, amount -> change.consume(); delta += amount.y }
                            }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.DragHandle, null) }
                        }
                    }
                } }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                TextButton(close) { Text(tr("Отмена", "Cancel")) }
                Button({ if (items != initial) apply(page.reordered(items)); close() }, enabled = dragging < 0) { Text(tr("Готово", "Done")) }
            }
        }
    }
}

@Composable
internal fun EditorShelf(enabled: Boolean, canReorder: Boolean, add: () -> Unit,
    paper: () -> Unit, template: () -> Unit, order: () -> Unit, expand: () -> Unit) {
    Surface(Modifier.widthIn(max = 534.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp),
        shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface,
        shadowElevation = 5.dp, border = androidx.compose.foundation.BorderStroke(1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = .42f))) {
        Row(Modifier.padding(6.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(onClick = add, enabled = enabled, shape = CircleShape,
                modifier = Modifier.heightIn(min = DiarySpacing.touch),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                Icon(Icons.Rounded.Add, null, Modifier.size(20.dp))
                Spacer(Modifier.width(4.dp))
                Text(tr("Вставить", "Insert"))
            }
            IconButton(paper, enabled = enabled, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.TextFormat, tr("Оформление страницы", "Page style"))
            }
            IconButton(template, enabled = enabled, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.Article, tr("Шаблоны", "Templates"))
            }
            IconButton(order, enabled = enabled && canReorder, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Reorder, tr("Порядок блоков", "Block order"))
            }
            IconButton(expand, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Fullscreen, tr("На весь экран", "Full screen"))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun InsertSheet(close: () -> Unit, stickers: () -> Unit, insert: (BlockKind) -> Unit) {
    val options = listOf(
        Triple(BlockKind.PHOTO, tr("Фото", "Photo"), Icons.Rounded.AddPhotoAlternate),
        Triple(BlockKind.DRAWING, tr("Рисунок", "Drawing"), Icons.Rounded.Brush),
        Triple(BlockKind.AUDIO, tr("Аудио", "Audio"), Icons.Rounded.Mic),
        Triple(BlockKind.TEXT, tr("Текст", "Text"), Icons.AutoMirrored.Rounded.Notes),
        Triple(BlockKind.TASK, tr("Задача", "Task"), Icons.Rounded.CheckBox),
        Triple(BlockKind.QUOTE, tr("Цитата", "Quote"), Icons.Rounded.FormatQuote),
        Triple(BlockKind.DIVIDER, tr("Разделитель", "Divider"), Icons.Rounded.HorizontalRule)
    )
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(tr("Добавить на страницу", "Add to page"), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 2,
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(stickers, Modifier.weight(1f).heightIn(min = 60.dp),
                    shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(21.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Стикеры", "Stickers"))
                }
                options.forEach { (kind, label, icon) ->
                    FilledTonalButton({ insert(kind) }, Modifier.weight(1f).heightIn(min = 60.dp),
                        shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
                        Icon(icon, null, Modifier.size(21.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(label)
                    }
                }
            }
        }
    }
}
