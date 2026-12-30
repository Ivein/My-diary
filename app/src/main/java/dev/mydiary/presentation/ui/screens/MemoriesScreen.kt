package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import android.content.*
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mydiary.domain.model.Entry
import dev.mydiary.presentation.viewmodel.EntriesViewModel
import java.time.*

internal data class Memories(val day: LocalDate, val zone: ZoneId, val entries: List<Entry>)

@Composable
internal fun rememberDiaryCalendar(): Pair<LocalDate, ZoneId> {
    val context = LocalContext.current
    fun localCalendar() = ZoneId.systemDefault().let { LocalDate.now(it) to it }
    var calendar by remember { mutableStateOf(localCalendar()) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { calendar = localCalendar() }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        calendar = localCalendar()
        onDispose { context.unregisterReceiver(receiver) }
    }
    return calendar
}

@Composable
internal fun rememberMemories(vm: EntriesViewModel, enabled: Boolean = true): Memories {
    val calendar = rememberDiaryCalendar()
    val (day, zone) = calendar
    val entries = if (enabled) key(day, zone) {
        remember(vm, day, zone) { vm.memories(day, zone) }.collectAsStateWithLifecycle(emptyList()).value
    } else emptyList()
    return remember(entries, calendar) { Memories(day, zone, entries) }
}

internal fun entryCount(n: Int): String {
    if (dev.mydiary.english) return if (n == 1) "1 entry" else "$n entries"
    return "$n ${quantityWord(n, "запись", "записи", "записей")}"
}

private fun quantityWord(n: Int, one: String, few: String, many: String) = when {
    n % 100 in 11..14 -> many
    n % 10 == 1 -> one
    n % 10 in 2..4 -> few
    else -> many
}

@Composable
internal fun MemoriesBanner(count: Int, collapsed: Boolean, collapse: () -> Unit, open: () -> Unit) {
    Card(onClick = open, modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)
        .animateContentSize(tween(190)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(14.dp)) {
        if (collapsed) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Event, null, tint = MaterialTheme.colorScheme.primary)
                Text(tr("В этот день · ${entryCount(count)}", "On this day · ${entryCount(count)}"), Modifier.weight(1f).padding(horizontal = 10.dp))
                Icon(Icons.Rounded.ChevronRight, null)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(bottomEnd = 12.dp)) {
                    Text(tr("В этот день", "On this day"), Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = collapse) { Icon(Icons.Rounded.Close, tr("Свернуть воспоминания", "Collapse memories"), Modifier.size(18.dp)) }
            }
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 20.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(tr("${entryCount(count)} за этот день в прошлые годы", "${entryCount(count)} on this day in previous years"), Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium)
                Text("🗓️", Modifier.padding(start = 12.dp), fontSize = 38.sp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoriesScreen(vm: EntriesViewModel, back: () -> Unit, open: (Entry) -> Unit) {
    val memories = rememberMemories(vm)
    val groups = remember(memories) {
        memories.entries.groupBy { Instant.ofEpochMilli(it.createdAt).atZone(memories.zone).year }
    }
    Scaffold(modifier = Modifier.journalBackground(), containerColor = androidx.compose.ui.graphics.Color.Transparent, topBar = {
        JournalHeader(title = { Text(tr("В этот день", "On this day"), style = MaterialTheme.typography.titleLarge) }, navigationIcon = {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back")) }
        })
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (groups.isEmpty()) item { Text(tr("За этот день пока нет записей из прошлых лет.", "No entries from previous years for this day."), Modifier.padding(16.dp)) }
            groups.forEach { (year, entries) ->
                item(key = "year-$year") {
                    val elapsed = memories.day.year - year
                    Row(Modifier.padding(start = 16.dp, top = 16.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Icons.Rounded.Schedule, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(tr("$elapsed ${quantityWord(elapsed, "год", "года", "лет")} назад",
                            if (elapsed == 1) "1 year ago" else "$elapsed years ago"),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(entries, key = { it.id }) { entry -> DiaryCard(entry, { open(entry) }, vm, FeedMode.COMPACT) }
            }
        }
    }
}
