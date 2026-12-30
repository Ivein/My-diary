package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mydiary.domain.model.*
import dev.mydiary.presentation.ui.components.ErrorText
import dev.mydiary.presentation.viewmodel.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

private val longDate = DateTimeFormatter.ofPattern("d MMMM yyyy", dev.mydiary.diaryLocale)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CollectionPage(title: String, back: () -> Unit, content: LazyListScope.() -> Unit) {
    Scaffold(modifier = Modifier.journalBackground(), containerColor = androidx.compose.ui.graphics.Color.Transparent, topBar = {
        JournalHeader(title = { Text(title) }, navigationIcon = {
            IconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back")) }
        })
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
internal fun BooksScreen(vm: EntriesViewModel, back: () -> Unit) {
    val books by vm.books.collectAsStateWithLifecycle()
    val busy by vm.changing.collectAsStateWithLifecycle()
    val error by vm.bookError.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Notebook?>(null) }
    var name by remember { mutableStateOf("") }
    fun edit(book: Notebook) {
        vm.bookError.value = null
        editing = book
        name = book.displayName
    }
    CollectionPage(tr("Дневники", "Diaries"), back) {
        item {
            Text(tr("У каждого дневника своя лента, календарь и статистика. PIN и резервная копия общие.", "Each diary has its own feed, calendar and statistics. All diaries share a PIN and backup."),
                Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Button({ edit(Notebook("", "", false)) }, Modifier.padding(horizontal = 16.dp).fillMaxWidth(), enabled = !busy) {
                Icon(Icons.Rounded.Add, null)
                Text(tr("Новый дневник", "New diary"))
            }
        }
        if (error != null && editing == null) item { ErrorText(error) }
        items(books, key = { it.id }) { book ->
            val colors = MaterialTheme.colorScheme
            Card(onClick = { if (book.active) back() else vm.switchBook(book.id, back) },
                enabled = !busy, modifier = Modifier.padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(containerColor = if (book.active) colors.primaryContainer else colors.surfaceContainer)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.Book, null, Modifier.size(36.dp), tint = colors.primary)
                    Column(Modifier.weight(1f)) {
                        Text(book.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(if (book.active) tr("Выбран", "Selected") else tr("Открыть", "Open"), style = MaterialTheme.typography.labelMedium)
                    }
                    IconButton({ edit(book) }, enabled = !busy) { Icon(Icons.Rounded.Edit, tr("Переименовать ${book.displayName}", "Rename ${book.displayName}")) }
                }
            }
        }
    }
    editing?.let { book ->
        val create = book.id.isEmpty()
        AlertDialog(onDismissRequest = { if (!busy) editing = null }, title = { Text(if (create) tr("Новый дневник", "New diary") else tr("Переименовать", "Rename")) },
            text = {
                Column {
                    OutlinedTextField(name, { name = it.take(36); vm.bookError.value = null },
                        singleLine = true, label = { Text(tr("Название дневника", "Diary name")) })
                    ErrorText(error)
                }
            }, confirmButton = {
                TextButton({
                    vm.nameBook(book.id.takeIf { !create }, name) {
                        editing = null
                        if (create) back()
                    }
                }, enabled = !busy && name.isNotBlank()) { Text(if (create) tr("Создать", "Create") else tr("Сохранить", "Save")) }
            }, dismissButton = { TextButton({ editing = null }, enabled = !busy) { Text(tr("Отмена", "Cancel")) } })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageActions(vm: EntryViewModel, busy: Boolean, back: () -> Unit, remove: () -> Unit, analyze: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf<LocalDate?>(null) }
    Box {
        IconButton({ menu = true }, enabled = !busy, modifier = Modifier.size(48.dp)) { Icon(Icons.Rounded.MoreHoriz, tr("Действия с записью", "Entry actions")) }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text(tr("История изменений", "Version history")) }, { menu = false; vm.history() },
                leadingIcon = { Icon(Icons.Rounded.History, null) })
            DropdownMenuItem({ Text(tr("Анализ записи", "Entry insights")) }, { menu = false; analyze() },
                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null) })
            DropdownMenuItem({ Text(tr("В другой дневник", "Move to another diary")) }, { menu = false; moving = true },
                leadingIcon = { Icon(Icons.Rounded.DriveFileMove, null) })
            DropdownMenuItem({ Text(tr("В капсулу времени", "Add to time capsule")) }, { menu = false; choosing = true },
                leadingIcon = { Icon(Icons.Rounded.HourglassEmpty, null) })
            HorizontalDivider()
            DropdownMenuItem({ Text(tr("В корзину", "Move to trash"), color = MaterialTheme.colorScheme.error) },
                { menu = false; remove() },
                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) })
        }
    }
    if (moving) {
        val books by vm.books.collectAsStateWithLifecycle(initialValue = emptyList())
        AlertDialog(onDismissRequest = { moving = false }, title = { Text(tr("В другой дневник", "Move to another diary")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (books.size == 1) Text(tr("Сначала создайте ещё один дневник в разделе «Дневники».", "Create another diary in Diaries first."))
                    books.filterNot { it.active }.forEach { book ->
                        OutlinedButton({ moving = false; vm.move(book.id, back) }, Modifier.fillMaxWidth()) { Text(book.displayName) }
                    }
                }
            }, confirmButton = { TextButton({ moving = false }) { Text(tr("Отмена", "Cancel")) } })
    }
    if (choosing) {
        val tomorrow = remember { LocalDate.now().plusDays(1) }
        val state = rememberDatePickerState(initialSelectedDateMillis = tomorrow.toEpochDay() * 86400000L,
            selectableDates = remember { object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= tomorrow.toEpochDay() * 86400000L
            } })
        DatePickerDialog(onDismissRequest = { choosing = false }, confirmButton = {
            TextButton({
                date = state.selectedDateMillis?.let { LocalDate.ofEpochDay(it / 86400000L) }
                choosing = false
            }, enabled = state.selectedDateMillis != null) { Text(tr("Далее", "Next")) }
        }, dismissButton = { TextButton({ choosing = false }) { Text(tr("Отмена", "Cancel")) } }) {
            DatePicker(state, title = { Text(tr("Дата открытия", "Opening date"), Modifier.padding(20.dp)) })
        }
    }
    date?.let { target ->
        AlertDialog(onDismissRequest = { date = null }, title = { Text(tr("Запечатать запись?", "Seal entry?")) },
            text = { Text(tr("Запись исчезнет из ленты, поиска и экспорта. С ${target.format(longDate)} её можно будет открыть в разделе «Капсула времени». Дата определяется по календарю телефона.", "This hides the entry from your feed, search and exports. Open it in Time capsule from ${target.format(longDate)}, based on your phone’s calendar.")) },
            confirmButton = { Button({ date = null; vm.seal(target, back) }, enabled = !busy) { Text(tr("Запечатать", "Seal")) } },
            dismissButton = { TextButton({ date = null }) { Text(tr("Отмена", "Cancel")) } })
    }
}

@Composable
internal fun CapsulesScreen(vm: EntriesViewModel, back: () -> Unit, open: (String) -> Unit) {
    val items by vm.capsules.collectAsStateWithLifecycle()
    val busy by vm.changing.collectAsStateWithLifecycle()
    val error by vm.bookError.collectAsStateWithLifecycle()
    val (today, zone) = rememberDiaryCalendar()
    LaunchedEffect(Unit) { vm.bookError.value = null }
    CollectionPage(tr("Капсула времени", "Time capsule"), back) {
        item {
            Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.MailOutline, null, Modifier.size(36.dp))
                    Text(tr("Письмо себе в будущее", "A letter to your future self"), style = MaterialTheme.typography.titleLarge)
                    Text(tr("Откройте сохранённую запись, нажмите ⋮ рядом с датой и выберите «В капсулу времени».", "Open a saved entry, tap ⋮ by the date and choose Add to time capsule."))
                    ErrorText(error)
                }
            }
        }
        if (items.isEmpty()) item { Text(tr("Пока нет запечатанных записей", "No sealed entries yet"), Modifier.padding(20.dp)) }
        items(items, key = { it.id }) { capsule ->
            val date = LocalDate.ofEpochDay(capsule.opensOn)
            val ready = !today.isBefore(date)
            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr("Запись от ", "Entry from ") + Instant.ofEpochMilli(capsule.createdAt).atZone(zone).format(longDate),
                        style = MaterialTheme.typography.bodyMedium)
                    Text(if (ready) tr("Пора открыть", "Ready to open") else tr("Откроется ${date.format(longDate)}", "Opens ${date.format(longDate)}"),
                        style = MaterialTheme.typography.titleMedium)
                    if (ready) Button({ vm.release(capsule.id) { open(capsule.id) } }, enabled = !busy) { Text(tr("Открыть запись", "Open entry")) }
                }
            }
        }
    }
}
