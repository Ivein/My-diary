package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mydiary.domain.model.*
import dev.mydiary.presentation.ui.components.LocalThumbnails
import dev.mydiary.presentation.viewmodel.EntriesViewModel
import kotlinx.coroutines.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MediaLibrary(vm: EntriesViewModel, back: () -> Unit, open: (Entry) -> Unit) {
    BackHandler(onBack = back)
    val cache = LocalThumbnails.current
    val pages by vm.allEntries.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf<BlockKind?>(null) }
    val media = remember(pages, filter) {
        pages.flatMap { page -> page.blocks.filter { it.kind.media && (filter == null || it.kind == filter) }.map { page to it } }
    }
    val date = remember { DateTimeFormatter.ofPattern("dd.MM.yyyy").withZone(ZoneId.systemDefault()) }
    Scaffold(modifier = Modifier.journalBackground(), containerColor = androidx.compose.ui.graphics.Color.Transparent, topBar = {
        JournalHeader(title = { Text(tr("Медиатека", "Media library")) }, navigationIcon = {
            IconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back")) }
        })
    }) { padding ->
        Column(Modifier.padding(padding).padding(horizontal = 12.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(null to tr("Все", "All"), BlockKind.PHOTO to tr("Фото", "Photo"), BlockKind.DRAWING to tr("Рисунки", "Drawings"), BlockKind.AUDIO to tr("Аудио", "Audio")).forEach { (kind, label) ->
                    FilterChip(filter == kind, { filter = kind }, { Text(label) })
                }
            }
            if (media.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(tr("Здесь появятся вложения из записей", "Attachments will appear here"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyVerticalGrid(GridCells.Adaptive(140.dp), contentPadding = PaddingValues(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(media, key = { (page, block) -> page.id + "/" + block.id }) { (page, block) ->
                    Card(onClick = { open(page) }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1.25f).background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center) {
                            if (block.kind.image) {
                                var missing by remember { mutableStateOf(false) }
                                val image by produceState<ImageBitmap?>(null) {
                                    try {
                                        value = cache.load(page.id, block.id, 512) { vm.photo(page.id, block.id) }
                                        missing = value == null
                                    } catch (e: CancellationException) { throw e }
                                    catch (_: Exception) { missing = true }
                                }
                                image?.let { Image(it, block.plain, Modifier.fillMaxSize(),
                                    contentScale = if (block.kind == BlockKind.DRAWING) ContentScale.Fit else ContentScale.Crop) }
                                if (missing) Icon(Icons.Rounded.BrokenImage, tr("Нет изображения", "No image"))
                            } else Icon(Icons.Rounded.GraphicEq, tr("Аудиозапись", "Audio recording"), Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Text(page.title.ifBlank { block.plain }, Modifier.padding(start = 10.dp, top = 8.dp, end = 10.dp),
                            style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        Text(date.format(Instant.ofEpochMilli(page.createdAt)), Modifier.padding(start = 10.dp, bottom = 10.dp),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
