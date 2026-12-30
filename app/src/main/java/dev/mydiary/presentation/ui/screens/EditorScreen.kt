package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import dev.mydiary.presentation.ui.theme.LocalHeadingStyle
import dev.mydiary.presentation.ui.theme.DiarySpacing
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mydiary.domain.model.*
import dev.mydiary.presentation.ui.components.*
import dev.mydiary.presentation.ui.theme.*
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.mydiary.presentation.viewmodel.EditorViewModel
import java.time.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(vm: EditorViewModel, choosePhoto: (String?, Int?) -> Unit, back: () -> Unit, saved: (String) -> Unit) {
    var picker by rememberSaveable { mutableStateOf(false) }
    PaperTheme(LocalPaper.current) {
        EditorPage(vm, choosePhoto, back, saved) { picker = true }
    }
    if (picker) PaperPicker(LocalPaper.current, LocalChangePaper.current) { picker = false }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun EditorPage(vm: EditorViewModel, choosePhoto: (String?, Int?) -> Unit, back: () -> Unit,
    saved: (String) -> Unit, choosePaper: () -> Unit) {
    val autosaved by vm.autosaved.collectAsStateWithLifecycle()
    var preview by rememberSaveable { mutableStateOf(false) }
    var templates by remember { mutableStateOf(false) }
    var inserting by remember { mutableStateOf(false) }
    var ordering by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    val window = LocalActivity.current?.window
    if (fullscreen && window != null) DisposableEffect(window) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val behavior = controller.systemBarsBehavior
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = behavior
        }
    }
    val entry by vm.entry.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val e = entry
    val canUndo by vm.canUndo.collectAsStateWithLifecycle()
    val canRedo by vm.canRedo.collectAsStateWithLifecycle()
    val primary = remember(e?.id) {
        e?.let { BodyEditor(it) { text, marks -> vm.change(if (text == vm.entry.value?.body) null else "body") { page -> page.copy(body = text, formatting = marks) } } }
    }
    var active by remember { mutableStateOf<String?>(null) }
    var pendingFocus by remember { mutableStateOf<String?>(null) }
    val fields = mutableMapOf<String, BodyEditor>()
    val requesters = mutableMapOf<String, FocusRequester>()
    if (e != null && primary != null) {
        LaunchedEffect(e.body, e.formatting, e.pageStyle) { primary.sync(e.body, e.formatting, e.pageStyle.emptyInk) }
        e.blocks.filter { !it.kind.media && it.kind != BlockKind.DIVIDER }.forEach { block -> key(block.id) {
            val field = remember { BodyEditor(e.copy(body = block.text, formatting = block.marks)) { text, marks ->
                val typing = vm.entry.value?.blocks?.find { it.id == block.id }?.text != text
                vm.updateBlock(block.id, if (typing) block.id else null) { it.copy(text = text, marks = marks) }
            } }
            LaunchedEffect(block.text, block.marks, e.pageStyle) { field.sync(block.text, block.marks, e.pageStyle.emptyInk) }
            fields[block.id] = field
            requesters[block.id] = remember { FocusRequester() }
        } }
    }
    val editor = fields[active] ?: primary
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    var capture by remember { mutableStateOf<Pair<BlockKind, String?>?>(null) }
    capture?.let { (kind, after) ->
        val attach: (ByteArray) -> Unit = {
            vm.add(Block(kind, jpeg = it), after)
            capture = null
        }
        if (kind == BlockKind.AUDIO) VoiceDialog({ capture = null }, attach)
        else DrawingDialog({ capture = null }, attach)
    }
    fun insert(kind: BlockKind, after: String? = null) {
        if (kind == BlockKind.PHOTO) { choosePhoto(after, if (after == null) null else editor?.value?.selection?.max); return }
        if (kind.media) {
            focus.clearFocus()
            keyboard?.hide()
            capture = kind to after
            return
        }
        val block = Block(kind)
        vm.add(block, after)
        if (kind != BlockKind.DIVIDER) pendingFocus = block.id
    }
    var writing by remember { mutableStateOf(false) }
    var tagBase by remember { mutableStateOf<List<String>?>(null) }
    var tagText by remember { mutableStateOf("") }
    val tagFocus = remember { FocusRequester() }
    val bodyFocus = remember { FocusRequester() }
    val density = LocalDensity.current
    val imeHeight = with(density) { WindowInsets.ime.getBottom(this).toDp() }
    val navigationHeight = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val imeVisible = imeHeight > navigationHeight
    var fontPanel by remember { mutableStateOf(false) }
    var panelHeight by remember { mutableStateOf(300.dp) }
    fun resumeWriting() {
        fontPanel = false
        (requesters[active] ?: bodyFocus).requestFocus()
        keyboard?.show()
    }
    fun tagInput(base: List<String>, initial: String) {
        fontPanel = false
        tagBase = base
        tagText = initial
    }
    var showDate by remember { mutableStateOf(false) }
    var showStickers by remember { mutableStateOf(false) }
    val layout = remember { StickerLayout() }
    val ids = remember(e?.blocks) { e?.blocks.orEmpty().mapTo(mutableSetOf()) { it.id } }
    fun decorate(change: MutableList<PageSticker>.() -> Unit) {
        vm.change { page ->
            val items = page.pageStyle.decorations.toMutableList().apply(change)
            page.copy(pageStyle = page.pageStyle.copy(decorations = items))
        }
    }
    var showMood by remember { mutableStateOf(false) }
    var moreMoods by remember { mutableStateOf(false) }
    fun selectMood(mood: Mood, sticker: String?) {
        vm.selectMood(mood, sticker, rememberStyle = moreMoods)
        showMood = false
        moreMoods = false
    }
    BackHandler {
        when {
            preview -> preview = false
            fontPanel -> resumeWriting()
            fullscreen -> fullscreen = false
            else -> vm.leave(back)
        }
    }
    val writingColors = TextFieldDefaults.colors(
        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
        disabledContainerColor = Color.Transparent, errorContainerColor = Color.Transparent,
        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent, errorIndicatorColor = Color.Transparent
    )
    fun closeInput() {
        focus.clearFocus()
        keyboard?.hide()
        fontPanel = false
    }
    Scaffold(modifier = Modifier.journalBackground(), containerColor = androidx.compose.ui.graphics.Color.Transparent, topBar = {
        Column {
            if (preview) {
                JournalHeader(title = { Text(tr("Предпросмотр", "Preview"), style = MaterialTheme.typography.titleMedium) },
                    navigationIcon = { IconButton({ preview = false }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("К редактированию", "Back to editor")) } },
                    actions = { TextButton({ preview = false }) { Text(tr("Изменить", "Edit")) } })
            } else if (fullscreen) {
                Row(Modifier.fillMaxWidth().statusBarsPadding(), horizontalArrangement = Arrangement.End) {
                    IconButton({ fullscreen = false }) { Icon(Icons.Rounded.FullscreenExit, tr("Выйти из полноэкранного режима", "Exit full screen")) }
                }
            } else JournalHeader(pageTools = true, title = { Text(if (entry?.draft == true) tr("Новая страница", "New page") else tr("Редактирование", "Editing"), style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = { vm.leave(back) }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back")) } },
                actions = {
                    IconButton(enabled = canUndo && !busy, onClick = { tagBase = null; vm.undo() }) { Icon(Icons.AutoMirrored.Rounded.Undo, tr("Отменить действие", "Undo")) }
                    IconButton(enabled = canRedo && !busy, onClick = { tagBase = null; vm.redo() }) { Icon(Icons.AutoMirrored.Rounded.Redo, tr("Повторить действие", "Redo")) }
                    Button(enabled = !busy && e?.hasContent == true, onClick = { vm.save { entry?.id?.let(saved) } }, modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) { Text(tr("Сохранить", "Save"), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                })
            if (e != null && error != null) {
                Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { ErrorText(error) }
                }
            }
        }
    }, bottomBar = {
        if (preview) return@Scaffold
        val bottomInsets = if (fontPanel) WindowInsets.navigationBars else WindowInsets.ime.union(WindowInsets.navigationBars)
        Box(Modifier.fillMaxWidth().windowInsetsPadding(bottomInsets), contentAlignment = Alignment.BottomCenter) {
            if (!imeVisible && !fontPanel && !fullscreen && e != null) {
                EditorShelf(enabled = !busy, canReorder = e.blocks.size + (if (e.body.isEmpty()) 0 else 1) > 1,
                    add = { closeInput(); inserting = true }, paper = { closeInput(); choosePaper() },
                    template = { closeInput(); templates = true }, order = { closeInput(); ordering = true },
                    expand = { fullscreen = true })
            }
            AnimatedVisibility(visible = fontPanel && editor != null && e != null,
                enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn()) {
                if (e == null) return@AnimatedVisibility
                val maxHeight = LocalConfiguration.current.screenHeightDp.dp * .56f
                FontPanel(e, update = { page -> vm.change { page } },
                    keyboard = ::resumeWriting, modifier = Modifier.fillMaxWidth().height(panelHeight.coerceAtMost(maxHeight)))
            }
            if (!fontPanel && editor != null && writing && !busy) {
                Column(Modifier.widthIn(max = DiarySpacing.readingWidth), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!editor.value.selection.collapsed) {
                        Surface(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                            shape = MaterialTheme.shapes.large, tonalElevation = 6.dp, shadowElevation = 4.dp) {
                            Box(Modifier.padding(5.dp)) { InkRow(editor::active, editor::toggle) }
                        }
                    }
                    if (imeVisible) WritingTools(editor, insert = { insert(it, active ?: "") }, openFormatting = {
                        panelHeight = (imeHeight - navigationHeight).coerceAtLeast(270.dp)
                        focus.clearFocus()
                        keyboard?.hide()
                        fontPanel = true
                    }, addTag = { tagInput(e?.tags.orEmpty(), "") }, canAddTag = e?.tags.orEmpty().size < Tags.MAX_COUNT)
                }
            }
        }
    }) { padding ->
        if (e == null || primary == null) { Box(Modifier.padding(padding).padding(24.dp)) { if (error != null) ErrorText(error) else CircularProgressIndicator() }; return@Scaffold }
        NotebookPaper(padding) {
            if (preview) {
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = pageInsets,
                    verticalArrangement = Arrangement.spacedBy(DiarySpacing.block)
                ) {
                    pageContent(e, true, null, attachment = {
                        if (it.kind.image) PhotoBlock(it.jpeg) else VoicePlayer(it.jpeg)
                    }, toggle = {})
                }
            } else Column(Modifier.fillMaxSize().verticalScroll(scroll)
                .padding(horizontal = DiarySpacing.leafMargin).padding(top = 18.dp, bottom = 60.dp),
                verticalArrangement = Arrangement.spacedBy(DiarySpacing.block)) {
                if (!fullscreen) PageHeading(e.createdAt, e.mood, e.pageStyle.sticker,
                    changeDate = { if (!busy) { closeInput(); showDate = true } },
                    changeMood = { if (!busy) { closeInput(); showMood = true } },
                    moodMenu = {
                        QuickMoodMenu(showMood, e.mood, e.pageStyle.sticker, dismiss = { showMood = false },
                            more = { showMood = false; moreMoods = true }, choose = ::selectMood)
                    }) {
                    IconButton({
                        closeInput()
                        preview = true
                    }, enabled = !busy, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Visibility, tr("Предпросмотр", "Preview"), Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val decorations = e.pageStyle.decorations
                val bottom = decorations.maxOfOrNull {
                    (layout.top(it.anchor) / density.density + it.y + it.size).dp
                } ?: 0.dp
                Box(Modifier.fillMaxWidth().heightIn(min = if (decorations.isEmpty()) 0.dp else maxOf(330.dp, bottom))) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(DiarySpacing.block)) {
                        val titleStyle = LocalHeadingStyle.current.entryTitle
                        val ink = MaterialTheme.colorScheme.onSurface
                        val cursor = SolidColor(MaterialTheme.colorScheme.primary)
                        BasicTextField(value = e.title, onValueChange = { value -> vm.change("title") { it.copy(title = value) } },
                            modifier = Modifier.fillMaxWidth().heightIn(min = DiarySpacing.touch).padding(top = 10.dp)
                                .semantics { contentDescription = tr("Заголовок записи", "Entry title") }
                                .onFocusChanged { if (it.isFocused) fontPanel = false },
                            textStyle = titleStyle.copy(color = ink), cursorBrush = cursor, enabled = !busy, maxLines = 3,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { bodyFocus.requestFocus() }),
                            decorationBox = { inner -> PaperInput(e.title.isEmpty(), tr("Заголовок", "Title"), titleStyle, inner) })
                        val styled = styledBody(primary.value.text, primary.marks)
                        val bodyStyle = e.pageStyle.applyTo(MaterialTheme.typography.bodyLarge)
                        BasicTextField(value = primary.value, onValueChange = primary::edit,
                            visualTransformation = VisualTransformation { TransformedText(if (it.text == styled.text) styled else it, OffsetMapping.Identity) },
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = tr("Текст записи", "Entry text") }
                                .heightIn(min = if (e.blocks.isEmpty()) 156.dp else DiarySpacing.touch).focusRequester(bodyFocus)
                                .onFocusChanged {
                                    writing = it.isFocused
                                    if (it.isFocused) { active = null; tagBase = null; fontPanel = false }
                                },
                            enabled = !busy, textStyle = bodyStyle.copy(color = ink), cursorBrush = cursor,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            decorationBox = { inner ->
                                PaperInput(primary.value.text.isEmpty(), tr("Что хочется запомнить сегодня?", "What would you like to remember today?"), bodyStyle, inner)
                            })
                        e.blocks.forEachIndexed { index, block -> key(block.id) {
                            var menu by remember { mutableStateOf(false) }
                            Row(Modifier.fillMaxWidth().then(layout.block(block.id)), verticalAlignment = Alignment.Top) {
                                if (block.kind == BlockKind.TASK) Checkbox(block.checked, enabled = !busy,
                                    onCheckedChange = { checked -> vm.updateBlock(block.id) { it.copy(checked = checked) } })
                                Box(Modifier.weight(1f)) {
                                    if (block.kind == BlockKind.DIVIDER) PageDivider()
                                    else if (block.kind.image) PhotoBlock(block.jpeg)
                                    else if (block.kind == BlockKind.AUDIO) VoicePlayer(block.jpeg)
                                    else {
                                        val field = fields.getValue(block.id)
                                        val requester = requesters.getValue(block.id)
                                        val visual = styledBody(field.value.text, field.marks)
                                        val task = block.kind == BlockKind.TASK
                                        @Composable fun Field() {
                                            TextField(field.value, field::edit, Modifier.fillMaxWidth().focusRequester(requester).onFocusChanged {
                                                if (it.isFocused) { active = block.id; tagBase = null; fontPanel = false; writing = true }
                                                else if (active == block.id) writing = false
                                            }, enabled = !busy, singleLine = task, colors = writingColors,
                                                textStyle = e.pageStyle.applyTo(MaterialTheme.typography.bodyLarge),
                                                visualTransformation = VisualTransformation { TransformedText(if (it.text == visual.text) visual else it, OffsetMapping.Identity) },
                                                placeholder = { Text(if (task) tr("Задача", "Task") else if (block.kind == BlockKind.QUOTE) tr("Цитата", "Quote") else tr("Продолжите текст…", "Continue writing…")) },
                                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences,
                                                    imeAction = if (task) ImeAction.Next else ImeAction.Default),
                                                keyboardActions = KeyboardActions(onNext = { insert(if (block.text.isBlank()) BlockKind.TEXT else BlockKind.TASK, block.id) }))
                                        }
                                        if (block.kind == BlockKind.QUOTE) QuotePanel { Field() } else Field()
                                        LaunchedEffect(pendingFocus) {
                                            if (pendingFocus == block.id) { requester.requestFocus(); keyboard?.show(); pendingFocus = null }
                                        }
                                    }
                                }
                                Box {
                                    IconButton({ menu = true }, enabled = !busy) { Icon(Icons.Rounded.MoreVert, tr("Действия с блоком", "Block actions")) }
                                    DropdownMenu(menu, { menu = false }) {
                                        if (index > 0) DropdownMenuItem({ Text(tr("Переместить выше", "Move up")) }, { menu = false; vm.move(block.id, -1) })
                                        if (index < e.blocks.lastIndex) DropdownMenuItem({ Text(tr("Переместить ниже", "Move down")) }, { menu = false; vm.move(block.id, 1) })
                                        DropdownMenuItem({ Text(tr("Удалить блок", "Delete block"), color = MaterialTheme.colorScheme.error) }, {
                                            menu = false
                                            vm.change { page -> page.copy(blocks = page.blocks.filterNot { it.id == block.id }) }
                                        })
                                    }
                                }
                            }
                        } }
                    }
                    StickerLayer(decorations, layout, ids) { index, sticker ->
                        decorate { if (sticker == null) removeAt(index) else this[index] = sticker }
                    }
                }
                val base = tagBase
                if ((base ?: e.tags).isNotEmpty()) TagChips(base ?: e.tags, onTagClick = { tag -> tagInput(e.tags - tag, tag) })
                if (base != null) {
                    OutlinedTextField(value = tagText, onValueChange = { raw ->
                        tagText = raw.take(Tags.MAX_LENGTH)
                        vm.change { it.copy(tags = Tags.normalize(base + tagText)) }
                    }, modifier = Modifier.widthIn(max = 220.dp).focusRequester(tagFocus),
                        label = { Text(tr("Тег", "Tag")) }, singleLine = true, shape = MaterialTheme.shapes.medium,
                        leadingIcon = { Icon(Icons.Rounded.Tag, null) },
                        trailingIcon = { IconButton(onClick = { tagBase = null; bodyFocus.requestFocus() }) {
                            Icon(Icons.Rounded.Check, tr("Готово", "Done"))
                        } }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { tagBase = null; bodyFocus.requestFocus() }))
                    LaunchedEffect(base) { tagFocus.requestFocus() }
                }
                if (!fullscreen) FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    ReadingTime(e, Modifier.align(Alignment.CenterVertically))
                    SavedIndicator(autosaved && error == null && e.hasContent)
                }
            }
        }
        if (inserting) InsertSheet({ inserting = false }, stickers = { inserting = false; showStickers = true }) { kind ->
            inserting = false
            insert(kind)
        }
        if (templates) TemplateSheet({ templates = false }) { template ->
            vm.change { it.withTemplate(template) }
            templates = false
        }
        if (ordering) OrderSheet(e, { ordering = false }) { reordered -> vm.change { reordered } }
        if (showStickers) ModalBottomSheet(onDismissRequest = { showStickers = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            PageStickerPicker { key ->
                val n = e.pageStyle.decorations.size
                val x = listOf(.93f, .48f, .03f)[n % 3]
                val y = scroll.value + (68 + (n / 3 % 2) * 94) * density.density
                decorate { add(layout.place(PageSticker(key), x, y, density.density, ids)) }
                showStickers = false
            }
        }
        if (moreMoods) ModalBottomSheet(onDismissRequest = { moreMoods = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            MoodPicker(e.mood, e.pageStyle.sticker, ::selectMood)
            Spacer(Modifier.height(20.dp))
        }
        if (showDate) {
            val local = Instant.ofEpochMilli(e.createdAt).atZone(ZoneId.systemDefault())
            val picker = rememberDatePickerState(initialSelectedDateMillis = local.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            DatePickerDialog(onDismissRequest = { showDate = false }, confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { millis ->
                        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        vm.change { it.copy(createdAt = date.atTime(local.toLocalTime()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()) }
                    }; showDate = false
                }) { Text(tr("Выбрать", "Choose")) }
            }, dismissButton = { TextButton(onClick = { showDate = false }) { Text(tr("Отмена", "Cancel")) } }) { DatePicker(picker) }
        }
    }
}

@Composable
private fun PaperInput(empty: Boolean, hint: String, style: TextStyle, field: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        if (empty) Text(hint, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        field()
    }
}
