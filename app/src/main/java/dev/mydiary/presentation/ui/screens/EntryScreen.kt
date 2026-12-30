package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr
import dev.mydiary.presentation.ui.theme.LocalHeadingStyle
import dev.mydiary.presentation.ui.theme.DiarySpacing
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import dev.mydiary.domain.model.Entry
import dev.mydiary.domain.model.Block
import kotlinx.coroutines.CancellationException
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import dev.mydiary.domain.model.BlockKind
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.mydiary.presentation.ui.components.*
import dev.mydiary.presentation.ui.theme.*
import dev.mydiary.presentation.viewmodel.EntryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun EntryScreen(vm: EntryViewModel, initial: Entry?, openRelated: (String) -> Unit, back: () -> Unit, edit: (String) -> Unit, onTagClick: (String) -> Unit) {
    PaperTheme(LocalPaper.current) { EntryPage(vm, initial, openRelated, back, edit, onTagClick) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntryPage(vm: EntryViewModel, initial: Entry?, openRelated: (String) -> Unit, back: () -> Unit, edit: (String) -> Unit, onTagClick: (String) -> Unit) {
    val entry by vm.entry.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val saving by vm.busy.collectAsStateWithLifecycle()
    val busy = saving || entry == null
    val page = entry ?: initial?.takeIf { error == null }
    var confirm by remember { mutableStateOf(false) }
    var showInsights by remember { mutableStateOf(false) }
    if (showInsights && page != null) {
        InsightsSheet(vm, page, saving, { showInsights = false }) {
            showInsights = false
            openRelated(it)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.reload() }
    Scaffold(modifier = Modifier.journalBackground(), containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            JournalHeader(pageTools = true, title = { Text(tr("Страница дневника", "Diary page"), style = MaterialTheme.typography.titleMedium) },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back")) } },
                actions = {
                    FavoriteButton(page?.favorite == true, enabled = !busy, toggle = vm::toggleFavorite)
                    PageActions(vm, busy, back, remove = { confirm = true }) { showInsights = true }
                    FilledIconButton(enabled = !busy, onClick = { entry?.id?.let(edit) }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Edit, tr("Редактировать", "Edit"), Modifier.size(21.dp))
                    }
                })
        }) { padding ->
        NotebookPaper(padding) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = pageInsets,
                verticalArrangement = Arrangement.spacedBy(DiarySpacing.block)) {
                if (error != null) item { ErrorText(error) }
                page?.let { e ->
                    pageContent(e, busy, onTagClick, attachment = { ReaderAttachment(vm, it) }, toggle = vm::toggleTask)
                }
            }
        }
        val versions by vm.versions.collectAsStateWithLifecycle()
        val preview by vm.preview.collectAsStateWithLifecycle()
        DisposableEffect(vm) { onDispose { vm.closeHistory() } }
        versions?.let { history ->
            fun dismiss() { if (!busy) { if (preview == null) vm.closeHistory() else vm.preview.value = null } }
            AlertDialog(onDismissRequest = ::dismiss, title = { Text(preview?.let { dateLabel(it.savedAt) } ?: tr("История изменений", "Version history")) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ErrorText(error)
                        val e = preview?.page
                        if (e == null) {
                            Text(if (history.isEmpty()) tr("Здесь появятся предыдущие версии после изменения записи.", "Previous versions will appear here after editing.") else tr("Хранится до 20 предыдущих версий. Выберите одну для просмотра.", "Up to 20 previous versions. Select one to preview."))
                            history.forEach { version ->
                                OutlinedButton({ vm.select(version) }, Modifier.fillMaxWidth(), enabled = !busy) {
                                    Column(Modifier.fillMaxWidth()) {
                                        Text(dateLabel(version.savedAt))
                                        Text(version.page.title.ifBlank { version.page.body }.ifBlank { tr("Без заголовка", "Untitled") },
                                            style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                                    }
                                }
                            }
                        } else {
                            Text(tr("Текущая версия останется в истории.", "The current version will stay in your history."), style = MaterialTheme.typography.labelMedium)
                            Text(e.mood.emoji + "  " + e.title, style = MaterialTheme.typography.titleMedium)
                            if (e.tags.isNotEmpty()) Text(e.tags.joinToString(" ") { "#$it" })
                            val style = e.pageStyle.applyTo(MaterialTheme.typography.bodyLarge)
                            if (e.body.isNotEmpty()) Text(styledBody(e.body, e.formatting), style = style)
                            e.blocks.forEach { b -> when (b.kind) {
                                BlockKind.AUDIO -> VoicePlayer(b.jpeg)
                                BlockKind.PHOTO, BlockKind.DRAWING -> PhotoBlock(b.jpeg)
                                BlockKind.DIVIDER -> PageDivider()
                                BlockKind.QUOTE -> QuotePanel { Text(styledBody(b.text, b.marks), Modifier.padding(12.dp), style = style) }
                                BlockKind.TEXT -> Text(styledBody(b.text, b.marks), style = style)
                                BlockKind.TASK -> Text((if (b.checked) "☑ " else "☐ ") + b.text)
                            } }
                        }
                    }
                }, confirmButton = {
                    if (preview != null) TextButton(vm::revert, enabled = !busy) { Text(tr("Восстановить версию", "Restore version")) }
                }, dismissButton = { TextButton(::dismiss, enabled = !busy) { Text(if (preview == null) tr("Закрыть", "Close") else tr("Назад", "Back")) } })
        }
        if (confirm) AlertDialog(onDismissRequest = { confirm = false }, icon = { Icon(Icons.Rounded.DeleteOutline, null) }, title = { Text(tr("Переместить в корзину?", "Move to trash?")) },
            text = { Text(tr("Запись можно восстановить из корзины в течение 30 дней.", "You can restore this entry within 30 days.")) },
            confirmButton = { TextButton(enabled = !busy, onClick = { vm.delete { confirm = false; back() } }) { Text(tr("Удалить", "Delete"), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(tr("Оставить", "Keep")) } })
    }
}

@Composable
private fun ReaderAttachment(vm: EntryViewModel, block: Block) {
    var failed by remember(block.id) { mutableStateOf(false) }
    val bytes by produceState(block.jpeg, vm, block.id, block.jpeg) {
        if (block.jpeg == null) {
            try {
                value = vm.attachment(block.id)
                failed = value == null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            }
        }
    }
    when {
        failed -> Text(tr("Вложение недоступно", "Attachment unavailable"))
        bytes == null -> Spacer(Modifier.height(if (block.kind.image) 90.dp else 60.dp))
        block.kind.image -> PhotoBlock(bytes)
        else -> VoicePlayer(bytes)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InsightsSheet(vm: EntryViewModel, page: Entry, busy: Boolean, close: () -> Unit, open: (String) -> Unit) {
    var result by remember { mutableStateOf<dev.mydiary.domain.model.Insights?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(page.id) {
        try { result = vm.insights(page) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
        catch (_: LinkageError) { failed = true }
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("Анализ записи", "Entry insights"), style = MaterialTheme.typography.headlineSmall)
            Text(tr("Анализ на телефоне · до 365 последних записей этого дневника", "On-device analysis of the last 365 entries in this diary"), style = MaterialTheme.typography.bodySmall)
            val data = result
            when {
                failed -> Text(tr("Не удалось выполнить анализ. Откройте страницу ещё раз.", "Analysis failed. Reopen the page to retry."))
                data == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                data.quotes.isEmpty() -> Text(tr("Добавьте текст для анализа.", "Add text for analysis."))
                else -> {
                    Text(tr("Главное из записи", "Highlights"), style = MaterialTheme.typography.titleMedium)
                    SelectionContainer { Text(data.quotes.joinToString("\n\n")) }
                    if (data.suggestions.isNotEmpty()) {
                        Text(tr("Предложенные теги", "Suggested tags"), style = MaterialTheme.typography.titleMedium)
                        for (tag in data.suggestions) {
                            val added = tag in page.tags
                            FilterChip(added, { vm.addTag(tag) }, { Text("#$tag") }, enabled = !busy && !added,
                                leadingIcon = { Icon(if (added) Icons.Rounded.Check else Icons.Rounded.Add, null) })
                        }
                    }
                    Text(tr("Похожие записи", "Related entries"), style = MaterialTheme.typography.titleMedium)
                    if (data.related.isEmpty()) Text(tr("Похожих записей пока нет.", "No related entries yet."))
                    for (related in data.related) {
                        FilledTonalButton({ open(related.id) }, Modifier.fillMaxWidth(), enabled = !busy) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(related.title.ifBlank { related.body }.take(100), maxLines = 2)
                                Text(dateLabel(related.createdAt), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}


internal val pageInsets = PaddingValues(start = DiarySpacing.leafMargin, end = DiarySpacing.leafMargin,
    top = 18.dp, bottom = 192.dp)

internal fun androidx.compose.foundation.lazy.LazyListScope.pageContent(
    e: Entry, busy: Boolean, onTagClick: ((String) -> Unit)?,
    attachment: @Composable (Block) -> Unit, toggle: (String) -> Unit
) {
    val tasks = e.blocks.filter { it.kind == BlockKind.TASK }
    item(key = "header") {
        PageHeading(e.createdAt, e.mood, e.pageStyle.sticker)
    }
    val decorations = e.pageStyle.decorations.groupBy { sticker ->
        sticker.anchor.takeIf { id -> e.blocks.any { it.id == id } } ?: "body"
    }
    val main = decorations["body"].orEmpty()
    if (e.title.isNotBlank() || e.body.isNotBlank() || main.isNotEmpty()) item(key = "body") {
        StickerSection(main) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(DiarySpacing.block)) {
                if (e.title.isNotBlank() || main.isNotEmpty()) SelectionContainer {
                    Text(e.title, Modifier.heightIn(min = if (main.isEmpty()) 0.dp else DiarySpacing.touch)
                        .padding(top = 10.dp).semantics { heading() }, style = LocalHeadingStyle.current.entryTitle)
                }
                if (e.body.isNotBlank()) {
                    val style = e.pageStyle.applyTo(MaterialTheme.typography.bodyLarge)
                    SelectionContainer { Text(styledBody(e.body, e.formatting),
                        Modifier.fillMaxWidth().padding(top = if (e.title.isBlank() && main.isEmpty()) 10.dp else 0.dp), style = style) }
                }
            }
        }
    }
    items(e.blocks, key = { "block-${it.id}" }, contentType = { it.kind }) { block ->
        StickerSection(decorations[block.id].orEmpty()) {
            val style = e.pageStyle.applyTo(MaterialTheme.typography.bodyLarge)
            if (block.id == tasks.firstOrNull()?.id) {
                TaskProgress(tasks.count { it.checked }, tasks.size, expanded = true)
            }
            when (block.kind) {
                BlockKind.AUDIO, BlockKind.PHOTO, BlockKind.DRAWING -> attachment(block)
                BlockKind.DIVIDER -> PageDivider()
                BlockKind.QUOTE -> QuotePanel {
                    SelectionContainer { Text(styledBody(block.text, block.marks), Modifier.padding(12.dp), style = style) }
                }
                BlockKind.TEXT -> SelectionContainer { Text(styledBody(block.text, block.marks), Modifier.fillMaxWidth(), style = style) }
                BlockKind.TASK -> Row(Modifier.fillMaxWidth().toggleable(block.checked, enabled = !busy,
                    role = androidx.compose.ui.semantics.Role.Checkbox) { toggle(block.id) }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(block.checked, null)
                    Spacer(Modifier.width(12.dp))
                    val ink by animateColorAsState(
                        if (block.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        tween(180), label = "taskText")
                    Text(styledBody(block.text, block.marks), style = style, color = ink,
                        textDecoration = if (block.checked) TextDecoration.LineThrough else null)
                }
            }
        }
    }
    if (e.tags.isNotEmpty()) item(key = "tags") { TagChips(e.tags, onTagClick = onTagClick) }
    item(key = "reading-time") {
        ReadingTime(e, Modifier.padding(top = 6.dp))
    }
}
