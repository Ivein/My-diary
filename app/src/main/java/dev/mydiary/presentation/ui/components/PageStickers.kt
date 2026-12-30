package dev.mydiary.presentation.ui.components

import dev.mydiary.tr

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.mydiary.domain.model.PageSticker
import kotlin.math.roundToInt

// Section offsets are local to the scrolling paper. The reader can still lazily load photos.
internal class StickerLayout {
    private val tops = mutableStateMapOf<String, Float>()
    fun block(id: String) = Modifier.onPlaced { tops[id] = it.positionInParent().y }
    fun top(anchor: String) = tops[anchor] ?: 0f
    fun place(s: PageSticker, x: Float, y: Float, density: Float, ids: Set<String>): PageSticker {
        val anchor = tops.entries.filter { it.key in ids && it.value <= y }.maxByOrNull { it.value }?.key ?: "body"
        return s.copy(x = x.coerceIn(0f, 1f), anchor = anchor,
            y = ((y - top(anchor)) / density).roundToInt().coerceAtLeast(0))
    }
}

@Composable
internal fun StickerSection(items: List<PageSticker>, content: @Composable () -> Unit) {
    if (items.isEmpty()) { content(); return }
    Box(Modifier.fillMaxWidth().heightIn(min = items.maxOf { it.y + it.size }.dp)) {
        Column(Modifier.fillMaxWidth()) { content() }
        items.forEach { item ->
            val asset = byKey[item.key] ?: return@forEach
            BoxWithConstraints(Modifier.matchParentSize()) {
                Image(painterResource(asset.image), tr("На странице: ${asset.label}", "On page: ${asset.label}"),
                    Modifier.offset(x = (maxWidth - item.size.dp) * item.x, y = item.y.dp).size(item.size.dp))
            }
        }
    }
}

@Composable
internal fun BoxScope.StickerLayer(items: List<PageSticker>, layout: StickerLayout, ids: Set<String>,
    update: (Int, PageSticker?) -> Unit) {
    if (items.isEmpty()) return
    val density = LocalDensity.current.density
    BoxWithConstraints(Modifier.matchParentSize()) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        items.forEachIndexed { index, item ->
            val asset = byKey[item.key] ?: return@forEachIndexed
            key(index, item) {
                var menu by remember { mutableStateOf(false) }
                var drag by remember { mutableStateOf(Offset.Zero) }
                val travel = (width - item.size * density).coerceAtLeast(1f)
                val maxY = (height - item.size * density).coerceAtLeast(0f)
                val left = travel * item.x
                val top = (layout.top(item.anchor) + item.y * density).coerceAtMost(maxY)
                fun position() = Offset((left + drag.x).coerceIn(0f, travel), (top + drag.y).coerceIn(0f, maxY))
                Box(Modifier.zIndex(if (drag != Offset.Zero) items.size.toFloat() else index.toFloat())
                    .offset { val p = position(); IntOffset(p.x.roundToInt(), p.y.roundToInt()) }
                    .size(item.size.dp)
                    .pointerInput(left, top, travel, maxY, ids) {
                        detectDragGestures(onDragCancel = { drag = Offset.Zero }, onDragEnd = {
                            val p = position()
                            drag = Offset.Zero
                            update(index, layout.place(item, p.x / travel, p.y, density, ids))
                        }) { change, delta -> change.consume(); drag += delta }
                    }.clickable(onClickLabel = tr("Размер или удаление", "Size or removal")) { menu = true }) {
                    Image(painterResource(asset.image), tr("На странице: ${asset.label}", "On page: ${asset.label}"), Modifier.fillMaxSize())
                    DropdownMenu(menu, { menu = false }) {
                        for ((size, label) in listOf(56 to tr("Маленький", "Small"), 84 to tr("Средний", "Medium"), 124 to tr("Большой", "Large"))) {
                            DropdownMenuItem({ Text(label) }, enabled = item.size != size, onClick = {
                                menu = false
                                update(index, item.copy(size = size))
                            })
                        }
                        HorizontalDivider()
                        DropdownMenuItem({ Text(tr("Убрать стикер", "Remove sticker"), color = MaterialTheme.colorScheme.error) },
                            onClick = { menu = false; update(index, null) })
                    }
                }
            }
        }
    }
}
