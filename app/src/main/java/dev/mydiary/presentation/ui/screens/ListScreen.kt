package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import androidx.activity.compose.BackHandler
import androidx.compose.ui.text.style.TextAlign
import dev.mydiary.presentation.ui.theme.DiarySpacing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import java.time.LocalDate
import java.time.LocalTime
import dev.mydiary.presentation.ui.components.SceneLandscape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import dev.mydiary.presentation.ui.theme.CardTypeface
import androidx.compose.ui.text.font.FontWeight
import dev.mydiary.presentation.ui.theme.DiaryScene
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import dev.mydiary.presentation.ui.theme.LocalDiaryScene
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mydiary.domain.model.*
import dev.mydiary.presentation.ui.components.*
import dev.mydiary.presentation.viewmodel.EntriesViewModel
import java.time.Instant
import kotlinx.coroutines.flow.MutableSharedFlow

@Composable
fun ListScreen(vm: EntriesViewModel, section: (String) -> Unit, library: () -> Unit, create: (Long) -> Unit, open: (Entry) -> Unit, edit: (Entry) -> Unit, settings: () -> Unit, onThisDay: () -> Unit) {
    val books by vm.books.collectAsStateWithLifecycle()
    val book = books.firstOrNull { it.active }
    val query by vm.query.collectAsStateWithLifecycle()
    val scope by vm.scope.collectAsStateWithLifecycle()
    val selectedMood by vm.mood.collectAsStateWithLifecycle()
    val selectedTag by vm.tag.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    val filtered = scope.active || query.isNotBlank() || selectedMood != null || selectedTag != null
    val (tab, setTab) = rememberSaveable { mutableStateOf(DiaryTab.FEED) }
    val showMemories = tab == DiaryTab.FEED && !searchOpen && !filtered
    val memories = rememberMemories(vm, showMemories)
    var collapsed by rememberSaveable(memories.day.toString()) { mutableStateOf(false) }
    var chosenDay by rememberSaveable { mutableStateOf<String?>(null) }
    val day = chosenDay?.let(LocalDate::parse) ?: memories.day
    val zone = memories.zone
    fun newPage() {
        val date = if (tab == DiaryTab.CALENDAR) day else LocalDate.now(zone)
        create(date.atTime(LocalTime.now(zone)).atZone(zone).toInstant().toEpochMilli())
    }
    val listStates = DiaryTab.entries.associateWith { key(it) { rememberLazyListState() } }
    var quickPage by remember { mutableStateOf<Entry?>(null) }
    quickPage?.let { page ->
        PageShortcuts(page, { quickPage = null }, { edit(page) }, { vm.toggleFavorite(page) }) {
            chosenDay = Instant.ofEpochMilli(page.createdAt).atZone(zone).toLocalDate().toString()
            listStates.getValue(DiaryTab.CALENDAR).requestScrollToItem(0)
            setTab(DiaryTab.CALENDAR)
            searchOpen = false
            vm.resetFilters()
        }
    }
    fun selectTab(next: DiaryTab) {
        setTab(next)
        searchOpen = false
        vm.resetFilters()
    }
    BackHandler(enabled = tab != DiaryTab.FEED || searchOpen || filtered) {
        if (searchOpen || filtered) selectTab(tab) else selectTab(DiaryTab.FEED)
    }
    val scrollToTop = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    if (pickerOpen) ScenePicker { pickerOpen = false }
    LaunchedEffect(selectedTag) {
        if (selectedTag != null && !searchOpen) {
            setTab(DiaryTab.FEED)
            listStates.getValue(DiaryTab.FEED).requestScrollToItem(0)
        }
    }
    DiaryMenu(section, settings, library = library, trash = { selectTab(DiaryTab.TRASH) }, themes = { pickerOpen = true }) { mode, menu ->
        Box(Modifier.fillMaxSize().feedBackground(), contentAlignment = Alignment.TopCenter) {
            Scaffold(
                modifier = Modifier.widthIn(max = DiarySpacing.readingWidth),
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                bottomBar = {
                    DiaryNavigation(tab, { next ->
                        if (next == tab && tab != DiaryTab.STATS && !searchOpen && !filtered) {
                            scrollToTop.tryEmit(Unit)
                        } else selectTab(next)
                    }, ::newPage)
                }
            ) { padding ->
                SectionSwitch(tab, { it.ordinal }) { tab ->
                    if (tab == DiaryTab.STATS) {
                        Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
                            StatisticsScreen(vm, back = { selectTab(DiaryTab.FEED) }, open = open)
                        }
                        return@SectionSwitch
                    }
                    val listState = listStates.getValue(tab)
                    LaunchedEffect(listState) {
                        scrollToTop.collect { listState.animateScrollToItem(0) }
                    }
                    if (tab == DiaryTab.TRASH) {
                        val deleted by vm.trash.collectAsStateWithLifecycle()
                        LazyColumn(Modifier.fillMaxSize().padding(padding), state = listState,
                            contentPadding = PaddingValues(bottom = 16.dp)) {
                            item(key = "trash-header") {
                                JournalHeader(title = { Text(DiaryTab.TRASH.title) }, navigationIcon = {
                                    IconButton({ selectTab(DiaryTab.FEED) }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back")) }
                                })
                            }
                            error?.let { item { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) } }
                            trashItems(deleted, vm::restore, vm::purge)
                        }
                        return@SectionSwitch
                    }
                    val paged = tab == DiaryTab.FEED && !filtered
                    val source = if (paged) vm.feed else vm.entries
                    val rows = key(source) { source.collectAsStateWithLifecycle().value }
                    val entries = if (rows.firstOrNull()?.bookId == book?.id) rows else emptyList()
                    if (paged && entries.isNotEmpty()) {
                        LaunchedEffect(listState, entries.size) {
                            snapshotFlow {
                                val layout = listState.layoutInfo
                                val last = layout.visibleItemsInfo.lastOrNull()?.index
                                last != null && layout.totalItemsCount >= entries.size && last >= layout.totalItemsCount - 12
                            }.collect { nearEnd -> if (nearEnd) vm.loadMore(entries.size) }
                        }
                    }
                    val groups = remember(entries, zone, tab) {
                        if (tab != DiaryTab.FEED && tab != DiaryTab.FAVORITES) return@remember emptyMap<Int, List<Entry>>()
                        val pages = if (tab == DiaryTab.FAVORITES) entries.filter { it.favorite } else entries
                        pages.groupBy { Instant.ofEpochMilli(it.createdAt).atZone(zone).year }
                    }
                    val days = remember(entries, zone, tab) {
                        if (tab == DiaryTab.CALENDAR) entries.groupBy { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }
                        else emptyMap()
                    }
                    LazyColumn(Modifier.fillMaxSize().padding(padding), state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
                        item(key = "header") {
                            if (tab == DiaryTab.FEED) {
                                LandscapeHeader(book?.displayName ?: tr("Мои страницы", "My pages"), books.size > 1, menu, { pickerOpen = true }, {
                                    if (searchOpen || filtered) selectTab(tab) else searchOpen = true
                                }, searchOpen || filtered, groups.keys.firstOrNull()?.takeIf { !filtered && !searchOpen && memories.entries.isEmpty() })
                            } else {
                                JournalHeader(title = { Text(tab.title) }, navigationIcon = {
                                    IconButton(menu) { Icon(Icons.Rounded.Menu, tr("Меню", "Menu")) }
                                }) {
                                    IconButton({
                                        if (searchOpen || filtered) selectTab(tab) else searchOpen = true
                                    }) {
                                        Icon(if (searchOpen || filtered) Icons.Rounded.Close else Icons.Rounded.Search,
                                            if (searchOpen || filtered) tr("Закрыть поиск и сбросить фильтры", "Close search and reset filters") else tr("Поиск и фильтры", "Search and filters"))
                                    }
                                }
                            }
                        }
                        if (showMemories && memories.entries.isNotEmpty()) item(key = "memories") {
                            MemoriesBanner(memories.entries.size, collapsed, { collapsed = true }, onThisDay)
                        }
                        if (searchOpen || filtered) item(key = "filters") {
                            val tags by vm.tags.collectAsStateWithLifecycle()
                            Column {
                                OutlinedTextField(value = query, onValueChange = { vm.query.value = it }, modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 6.dp),
                                    label = { Text(tr("Поиск", "Search")) }, placeholder = { Text(tr("По тексту и тегам…", "Search text and tags…")) }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true,
                                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Rounded.Close, tr("Очистить поиск", "Clear search")) } },
                                    shape = RoundedCornerShape(20.dp))
                                LazyRow(contentPadding = PaddingValues(horizontal = 22.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    item { FilterChip(selected = selectedMood == null, onClick = { vm.mood.value = null }, label = { Text(tr("Все", "All")) }) }
                                    items(Mood.entries) { mood ->
                                        FilterChip(selected = selectedMood == mood, onClick = { vm.mood.value = if (selectedMood == mood) null else mood },
                                            label = { MoodOrb(mood, size = 24) }, modifier = Modifier.semantics { contentDescription = tr("Фильтр настроения: ${mood.label}", "Mood filter: ${mood.label}") })
                                    }
                                }
                                SearchOptions(scope) { vm.scope.value = it }
                                if (tags.isNotEmpty() || selectedTag != null) {
                                    LazyRow(contentPadding = PaddingValues(horizontal = 22.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        item { FilterChip(selected = selectedTag == null, onClick = { vm.selectTag(null) }, label = { Text(tr("Все теги", "All tags")) }) }
                                        if (selectedTag != null && selectedTag !in tags) item { InputChip(selected = true, onClick = { vm.selectTag(null) }, label = { Text("#$selectedTag ×") }) }
                                        items(tags, key = { it }) { tag -> FilterChip(selected = selectedTag == tag, onClick = { vm.selectTag(if (selectedTag == tag) null else tag) }, label = { Text("#$tag") }) }
                                    }
                                }
                            }
                        }
                        error?.let { item { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) } }
                        if (tab == DiaryTab.CALENDAR) {
                            item { DiaryCalendar(day, memories.day, days) { chosenDay = it.toString() } }
                            val selected = days[day].orEmpty()
                            if (selected.isEmpty()) item {
                                Text(if (filtered) tr("Пока ничего не найдено", "Nothing found yet") else tr("На этот день записей нет. Нажмите «+», чтобы добавить.", "No entries for this day. Tap + to add one."),
                                    Modifier.padding(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            items(selected, key = { it.id }) { entry ->
                                DiaryCard(entry, { open(entry) }, vm, mode, actions = true, shortcuts = { quickPage = entry })
                            }
                            return@LazyColumn
                        }
                        if (groups.isEmpty() && book != null && error == null) item {
                            val stars = tab == DiaryTab.FAVORITES
                            EmptyJournal(filtered, stars, transfer = { section("import") }) {
                                when {
                                    filtered -> selectTab(tab)
                                    stars -> selectTab(DiaryTab.FEED)
                                    else -> newPage()
                                }
                            }
                        }
                        groups.forEach { (year, pages) ->
                            if (tab != DiaryTab.FEED || filtered || searchOpen || memories.entries.isNotEmpty() || year != groups.keys.first()) {
                                item(key = "year-$year") {
                                    YearHeading(year, Modifier.padding(start = 22.dp, top = 6.dp, bottom = 8.dp))
                                }
                            }
                            items(pages, key = { it.id }) { entry ->
                                DiaryCard(entry, { open(entry) }, vm, mode, actions = true, shortcuts = { quickPage = entry })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyJournal(filtered: Boolean, favorites: Boolean, transfer: () -> Unit, action: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    val title = when {
        filtered -> tr("Совпадений нет", "No matches")
        favorites -> tr("В избранном пока пусто", "No favorites yet")
        else -> tr("Как прошёл день?", "How was your day?")
    }
    val hint = when {
        filtered -> tr("Попробуйте другой запрос или снимите фильтры.", "Try another search or clear the filters.")
        favorites -> tr("Нажмите на звезду у записи, чтобы вернуться к ней позже.", "Tap the star on an entry to find it here later.")
        large -> tr("Заголовок можно пропустить.", "The title is optional.")
        else -> tr("Начните с одной мысли. Заголовок можно пропустить.", "Start with a thought. The title is optional.")
    }
    val icon = when {
        filtered -> Icons.Rounded.SearchOff
        favorites -> Icons.Rounded.StarBorder
        else -> Icons.AutoMirrored.Rounded.MenuBook
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = DiarySpacing.feedMargin, vertical = 8.dp)
        .background(colors.surface, MaterialTheme.shapes.large).padding(horizontal = if (large) 14.dp else 24.dp, vertical = if (large) 16.dp else 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!large) Box(Modifier.size(64.dp).background(colors.primaryContainer, RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(32.dp), tint = colors.onPrimaryContainer)
        }
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(hint, Modifier.widthIn(max = 320.dp), textAlign = TextAlign.Center, color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium)
        Button(action, Modifier.padding(top = 6.dp).heightIn(min = 50.dp),
            contentPadding = PaddingValues(horizontal = if (large) 12.dp else 24.dp, vertical = 10.dp)) {
            Text(when {
                filtered -> tr("Сбросить поиск", "Reset search")
                favorites -> tr("К записям", "Back to entries")
                else -> tr("Написать первую запись", "Write your first entry")
            }, textAlign = TextAlign.Center)
        }
        if (!filtered && !favorites) OutlinedButton(transfer) {
            Icon(Icons.Rounded.FileOpen, null)
            Spacer(Modifier.width(8.dp))
            Text(tr("Перенести записи", "Import entries"))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageShortcuts(page: Entry, close: () -> Unit, edit: () -> Unit, favorite: () -> Unit, calendar: () -> Unit) {
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
            Text(dateLabel(page.createdAt), Modifier.padding(12.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            listOf(Triple(if (page.draft) tr("Продолжить черновик", "Continue draft") else tr("Редактировать", "Edit"), Icons.Rounded.Edit, edit),
                Triple(if (page.favorite) tr("Убрать из избранного", "Remove from favorites") else tr("В избранное", "Add to favorites"),
                    if (page.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, favorite),
                Triple(tr("Показать в календаре", "Show in calendar"), Icons.Rounded.CalendarMonth, calendar)
            ).forEach { (label, icon, action) ->
                TextButton({ close(); action() }, Modifier.fillMaxWidth()) {
                    Icon(icon, null)
                    Text(label, Modifier.weight(1f).padding(12.dp))
                }
            }
        }
    }
}

@Composable
private fun YearHeading(year: Int, modifier: Modifier = Modifier) {
    Text(year.toString(), modifier.semantics { heading() }, fontFamily = CardTypeface,
        fontWeight = FontWeight.SemiBold, fontSize = 17.5.sp, lineHeight = 21.sp,
        letterSpacing = 0.sp, maxLines = 1)
}

@Composable
private fun LandscapeHeader(title: String, multipleBooks: Boolean, menu: () -> Unit, themes: () -> Unit, search: () -> Unit, searching: Boolean, year: Int?) {
    val scene = LocalDiaryScene.current
    Column(Modifier.testTag("diary-header").statusBarsPadding().padding(horizontal = 12.dp).padding(top = 3.dp)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 60.dp, max = 112.dp).aspectRatio(5.37f)
            .clip(RoundedCornerShape(46)).clickable(onClickLabel = tr("Сменить тему", "Change theme"), onClick = themes)
            .semantics { contentDescription = tr("Тема дневника", "Diary theme") }) {
            SceneLandscape(Modifier.matchParentSize(), contentScale = ContentScale.Crop, banner = true)
            val veil = when {
                scene == DiaryScene.SPRING -> Color.White.copy(alpha = .18f)
                scene == DiaryScene.NIGHT_SAKURA -> Color(0xFF182C54).copy(alpha = .045f)
                else -> Color.Transparent
            }
            if (veil != Color.Transparent) Spacer(Modifier.matchParentSize().background(veil))
        }
        Row(Modifier.fillMaxWidth().padding(start = 10.dp).heightIn(min = DiarySpacing.touch),
            verticalAlignment = Alignment.CenterVertically) {
            if (year != null) YearHeading(year)
            if (year == null || multipleBooks || title != tr("Мои страницы", "My pages")) {
                Text(title, Modifier.weight(1f).padding(start = if (year == null) 0.dp else 12.dp),
                    maxLines = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f) 2 else 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = if (year == null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium)
            } else Spacer(Modifier.weight(1f))
            val tint = MaterialTheme.colorScheme.onSurfaceVariant
            IconButton(search, modifier = Modifier.size(DiarySpacing.touch)) {
                Icon(if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                    if (searching) tr("Закрыть поиск и сбросить фильтры", "Close search and reset filters") else tr("Поиск и фильтры", "Search and filters"),
                    Modifier.size(22.dp), tint = tint)
            }
            IconButton(menu, modifier = Modifier.size(DiarySpacing.touch)) {
                Icon(Icons.Rounded.Menu, tr("Меню", "Menu"), Modifier.size(22.dp), tint = tint)
            }
        }
    }
}
