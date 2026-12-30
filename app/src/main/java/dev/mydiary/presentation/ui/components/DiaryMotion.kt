package dev.mydiary.presentation.ui.components

import dev.mydiary.tr

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp

// Rasterize the thin strokes once in software so low-density GPUs without
// multisampling keep partial coverage at the edges. Animate the cached result.
internal fun Modifier.smoothGlyph(paint: DrawScope.() -> Unit): Modifier = drawWithCache {
    val bitmap = ImageBitmap(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
    CanvasDrawScope().draw(this, layoutDirection, androidx.compose.ui.graphics.Canvas(bitmap), size, paint)
    onDrawBehind { drawImage(bitmap) }
}

// Animate state changes only. Newly composed cards start in their settled state.
@Composable
internal fun FavoriteButton(favorite: Boolean, enabled: Boolean = true, toggle: () -> Unit) {
    val progress = animateFloatAsState(if (favorite) 1f else 0f, tween(240), label = "favorite")
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    val ink = when {
        favorite -> if (dark) Color(0xFFFFCD69) else Color(0xFFA25A00)
        dark -> Color.White
        else -> Color(0xFF080709)
    }
    val label = if (favorite) tr("Убрать из избранного", "Remove from favorites") else tr("В избранное", "Add to favorites")
    IconButton(onClick = toggle, enabled = enabled, modifier = Modifier.size(48.dp).semantics { contentDescription = label; stateDescription = if (favorite) tr("В избранном", "Favorite") else tr("Не в избранном", "Not a favorite") }) {
        Box(Modifier.size(18.dp).graphicsLayer {
            val t = progress.value
            val pulse = 4f * t * (1f - t)
            scaleX = 1f + pulse * if (favorite) .22f else -.12f
            scaleY = scaleX
            rotationZ = -10f * pulse
        }.smoothGlyph {
            val u = size.minDimension / 24f
            val star = Path().apply {
                moveTo(12*u, .9f*u)
                lineTo(15.55f*u, 8*u)
                lineTo(23.35f*u, 9.15f*u)
                lineTo(17.7f*u, 14.7f*u)
                lineTo(19.05f*u, 22.55f*u)
                lineTo(12*u, 18.85f*u)
                lineTo(4.95f*u, 22.55f*u)
                lineTo(6.3f*u, 14.7f*u)
                lineTo(.65f*u, 9.15f*u)
                lineTo(8.45f*u, 8*u)
                close()
            }
            val outline = Stroke(width = (if (dark) 1.9f else 1.98f) * u,
                join = StrokeJoin.Round, pathEffect = PathEffect.cornerPathEffect(1.12f * u))
            if (favorite) drawPath(star, ink)
            drawPath(star, ink, style = outline)
        })
    }
}

@Composable
internal fun TaskProgress(done: Int, total: Int, expanded: Boolean = false) {
    if (total == 0) return
    val fraction = animateFloatAsState(done.toFloat() / total, tween(230), label = "tasks")
    val colors = MaterialTheme.colorScheme
    val complete = done == total
    val description = tr("Выполнено задач: $done из $total", "Tasks completed: $done of $total")
    Row(Modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(15.dp)) {
                val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(colors.outlineVariant, style = stroke)
                drawArc(colors.primary, -90f, 360f * fraction.value, false, style = stroke)
            }
            if (complete) Icon(Icons.Rounded.Check, null, Modifier.size(12.dp), tint = colors.primary)
        }
        if (expanded) {
            Text(if (complete) tr("Все задачи выполнены", "All tasks complete") else tr("Задачи", "Tasks"), Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium)
        }
        Text("$done/$total", style = MaterialTheme.typography.labelLarge, color = colors.primary)
    }
}

@Composable
internal fun SavedIndicator(visible: Boolean, modifier: Modifier = Modifier) {
    // Reserve the line even while typing to keep the scroll position stable.
    Box(modifier.heightIn(min = 30.dp), contentAlignment = Alignment.CenterEnd) {
        AnimatedVisibility(visible, enter = fadeIn(tween(160)) +
            slideInVertically(tween(160)) { it / 4 }, exit = ExitTransition.None) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Text(tr("Сохранено ✓", "Saved ✓"), Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
