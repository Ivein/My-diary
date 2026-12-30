package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.*
import dev.mydiary.presentation.ui.theme.DiarySpacing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.luminance
import dev.mydiary.domain.model.*
import dev.mydiary.presentation.ui.components.*
import dev.mydiary.presentation.ui.theme.*
import dev.mydiary.presentation.viewmodel.EntriesViewModel
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val timestamp = DateTimeFormatter.ofPattern("MMM · HH:mm", dev.mydiary.diaryLocale)
private val paragraphBreak = Regex("[\\r\\n]\\s*")

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun DiaryCard(entry: Entry, open: () -> Unit, vm: EntriesViewModel,
    mode: FeedMode = FeedMode.CLASSIC, actions: Boolean = false, shortcuts: (() -> Unit)? = null) {
    val zone = ZoneId.systemDefault()
    val date = remember(entry.createdAt, zone) { Instant.ofEpochMilli(entry.createdAt).atZone(zone) }
    val dateLabel = remember(date) { date.format(timestamp) }
    val photos = remember(entry.blocks) { entry.blocks.filter { it.kind.image } }
    val tasks = remember(entry.blocks) { entry.blocks.filter { it.kind == BlockKind.TASK } }
    val compact = mode == FeedMode.COMPACT
    val gallery = mode == FeedMode.GALLERY && photos.isNotEmpty()
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(if (compact) 19.dp else 24.dp)
    val surface = when (LocalDiaryScene.current) {
        DiaryScene.NIGHT_SAKURA -> Color.Transparent
        DiaryScene.SPRING -> if (colors.surface == Color.White) Color(0xFFFEFEFE) else colors.surfaceContainerLow
        else -> colors.surfaceContainerLow
    }
    val ribbon = dev.mydiary.presentation.ui.components.dateRibbon(date.dayOfWeek)
    val stackTime = LocalDensity.current.fontScale > 1.3f || LocalConfiguration.current.screenWidthDp < 350 || entry.draft
    var confirmDiscard by remember(entry.id) { mutableStateOf(false) }
    if (confirmDiscard) AlertDialog(onDismissRequest = { confirmDiscard = false },
        title = { Text(tr("Переместить черновик в корзину?", "Move draft to trash?")) },
        text = { Text(tr("Его можно восстановить в течение 30 дней.", "You can restore it within 30 days.")) },
        confirmButton = { TextButton({ confirmDiscard = false; vm.discard(entry.id) }) { Text(tr("В корзину", "Move to trash"), color = colors.error) } },
        dismissButton = { TextButton({ confirmDiscard = false }) { Text(tr("Оставить", "Keep")) } })
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = DiarySpacing.feedMargin).padding(bottom = 11.5.dp)
        .diarySurface(shape, compact),
        shape = shape, colors = CardDefaults.cardColors(containerColor = surface, contentColor = colors.onSurface)) {
        Column(Modifier.fillMaxWidth().combinedClickable(onClickLabel = if (entry.draft) tr("Продолжить черновик", "Continue draft") else tr("Открыть запись", "Open entry"),
            onClick = open, onLongClickLabel = if (shortcuts != null) tr("Быстрые действия", "Quick actions") else null,
            onLongClick = shortcuts)) {
            if (gallery) PhotoStrip(entry.id, photos, vm, true)
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                .padding(top = if (compact) 8.dp else 7.dp, bottom = if (compact) 8.dp else if (entry.tags.isNotEmpty()) (if (actions) 7.dp else 17.dp) else 19.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Align the controls with the day digits, excluding the pastel underline.
                    val lift = 2.dp
                    Column(Modifier.heightIn(min = 48.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(date.dayOfMonth.toString().padStart(2, '0'), fontWeight = FontWeight.ExtraBold,
                            fontFamily = CardTypeface, letterSpacing = (-.5).sp,
                            style = MaterialTheme.typography.headlineMedium,
                            fontSize = if (compact) 25.sp else 33.sp, lineHeight = if (compact) 28.sp else 39.sp)
                        Spacer(Modifier.width(if (compact) 33.dp else 45.dp).height(if (compact) 4.dp else 7.dp)
                            .background(ribbon, RoundedCornerShape(50)))
                    }
                    if (stackTime) Spacer(Modifier.weight(1f)) else Text(dateLabel, Modifier.weight(1f).padding(horizontal = 9.dp).offset(y = -lift),
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = CardTypeface, fontWeight = FontWeight.Medium,
                            fontSize = 14.sp, letterSpacing = .1.sp, lineHeight = 18.sp),
                        color = colors.onSurfaceVariant)
                    if (actions && entry.draft) IconButton({ confirmDiscard = true }) {
                        Icon(Icons.Rounded.DeleteOutline, tr("В корзину", "Move to trash"))
                    }
                    if (actions) Box(Modifier.offset(x = (-1.5).dp, y = -lift)) {
                        FavoriteButton(entry.favorite) { vm.toggleFavorite(entry) }
                    }
                    EntryMood(entry.mood, entry.pageStyle.sticker, if (entry.pageStyle.sticker == null) 28 else 38,
                        Modifier.offset(x = 1.dp, y = (-1.5).dp))
                }
                if (stackTime) Text(dateLabel, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                if (entry.draft) Text(tr("Черновик", "Draft"), style = MaterialTheme.typography.labelMedium, color = colors.primary)
                if (entry.title.isNotBlank()) Text(entry.title, style = LocalHeadingStyle.current.card,
                    maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
                if (!compact || entry.title.isBlank()) {
                    val preview = cardPreview(entry)
                    if (preview.isNotBlank()) {
                        Text(preview, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = CardTypeface, fontWeight = FontWeight.Medium,
                                fontSize = 14.sp, letterSpacing = .2.sp, lineHeight = 19.sp),
                            maxLines = if (compact || gallery) 1 else 2, overflow = TextOverflow.Ellipsis,
                            color = colors.onSurfaceVariant)
                    } else if (compact && photos.isNotEmpty()) {
                        Text(tr("Изображения · ${photos.size}", "Images · ${photos.size}"), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                val clips = entry.blocks.count { it.kind == BlockKind.AUDIO }
                if (clips > 0) Text(tr("Аудиозаписи · $clips", "Recordings · $clips"), color = colors.primary, style = MaterialTheme.typography.labelLarge)
                if (!compact && !gallery && photos.isNotEmpty()) PhotoStrip(entry.id, photos, vm, false)
                if (!compact && (tasks.isNotEmpty() || entry.tags.isNotEmpty())) {
                    Row(Modifier.fillMaxWidth().padding(top = if (entry.tags.isNotEmpty() && !actions) 4.5.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                        TagChips(entry.tags.take(3), if (actions) vm::selectTag else null, Modifier.weight(1f))
                        TaskProgress(tasks.count { it.checked }, tasks.size)
                    }
                }
            }
        }
    }
}

@Composable
private fun cardPreview(entry: Entry): AnnotatedString {
    val block = entry.blocks.firstOrNull { (it.kind == BlockKind.TEXT || it.kind == BlockKind.QUOTE) && it.text.isNotBlank() }
        ?: entry.blocks.firstOrNull { it.kind == BlockKind.TASK && it.text.isNotBlank() }
    val source = if (entry.body.isNotBlank()) styledBody(entry.body, entry.formatting)
        else if (block != null) styledBody(block.text, block.marks) else return AnnotatedString("")
    // Keep span offsets valid when collapsing paragraph breaks in the excerpt.
    return remember(source) {
        buildAnnotatedString {
            var start = 0
            for (match in paragraphBreak.findAll(source.text)) {
                append(source.subSequence(start, match.range.first))
                if (length > 0) append(" ")
                start = match.range.last + 1
            }
            append(source.subSequence(start, source.length))
        }
    }
}

@Composable
private fun PhotoStrip(entryId: String, photos: List<Block>, vm: EntriesViewModel, gallery: Boolean) {
    val cache = LocalThumbnails.current
    val visible = if (gallery) 1 else minOf(4, photos.size)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        photos.take(visible).forEachIndexed { index, block ->
            key(entryId, block.id, gallery) {
                var missing by remember { mutableStateOf(false) }
                val image by produceState<ImageBitmap?>(null) {
                    try {
                        value = cache.load(entryId, block.id, if (gallery) 1024 else 384) { vm.photo(entryId, block.id) }
                        missing = value == null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        missing = true
                    }
                }
                val bounds = if (gallery) Modifier.weight(1f).aspectRatio(1.9f)
                    else Modifier.weight(1f).height(if (visible == 1) 112.dp else 78.dp).clip(MaterialTheme.shapes.medium)
                Box(bounds.background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                    image?.let { Image(it, tr("Фото ${index + 1} из ${photos.size}", "Photo ${index + 1} of ${photos.size}"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    if (missing) Icon(Icons.Rounded.BrokenImage, tr("Фото недоступно", "Photo unavailable"))
                    if (index == visible - 1 && photos.size > visible) {
                        Text("+${photos.size - visible}", Modifier.align(Alignment.BottomEnd).padding(6.dp)
                            .background(Color.Black.copy(alpha = .6f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp), color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
