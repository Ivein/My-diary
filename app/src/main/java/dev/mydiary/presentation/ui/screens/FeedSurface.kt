package dev.mydiary.presentation.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.mydiary.presentation.ui.theme.DiaryScene
import dev.mydiary.presentation.ui.theme.LocalDiaryScene
import kotlin.math.roundToInt

// Each row gives evenly spaced colour stops across the screen. The GPU interpolates
// the tiny colour grid in both directions, without a full-screen bitmap or blur.
private fun palette(columns: Int, vararg stops: Long): ImageBitmap {
    require(stops.size % columns == 0)
    return Bitmap.createBitmap(IntArray(stops.size) { stops[it].toInt() }, columns, stops.size / columns, Bitmap.Config.ARGB_8888).asImageBitmap()
}

private val daylight by lazy {
    palette(7,
        0xFFE5EFFD, 0xFFEDF4FB, 0xFFF1F7FB, 0xFFE9F2FA, 0xFFE7F3F7, 0xFFE7F2F2, 0xFFE7F3F2,
        0xFFE6EFFD, 0xFFE9F4FA, 0xFFE9F5FA, 0xFFEAF3FA, 0xFFE7F2F6, 0xFFE7F3F2, 0xFFE7F4F0,
        0xFFE1EFFD, 0xFFE3F4FC, 0xFFE4F3FA, 0xFFE7F3F9, 0xFFE5F2F4, 0xFFE7F3F0, 0xFFE9F4F0,
        0xFFE5F5FC, 0xFFE6F6FA, 0xFFE9F5FB, 0xFFE9F4F7, 0xFFE7F4F1, 0xFFE8F5F0, 0xFFEAF5F1,
        0xFFE5F4F8, 0xFFE6F5FA, 0xFFE8F3F9, 0xFFE8F3F3, 0xFFE7F3ED, 0xFFE8F4EF, 0xFFE8F3F0,
        0xFFE8F4FC, 0xFFE7F3FC, 0xFFE6F1F6, 0xFFEAF1EF, 0xFFEEF4EB, 0xFFF0F5EB, 0xFFEEF4EE,
        0xFFE4F5FD, 0xFFE3F4FB, 0xFFE7F5F7, 0xFFEBF6F2, 0xFFF3F6EE, 0xFFF7F7EE, 0xFFF6F7ED,
        0xFFE2F3FE, 0xFFE3F3FC, 0xFFE8F6F8, 0xFFEDF7F4, 0xFFF3F7F1, 0xFFF9F8ED, 0xFFFCF9EC,
        0xFFE1F2FE, 0xFFE2F2FC, 0xFFE8F5FB, 0xFFEFF6F5, 0xFFF6F8F1, 0xFFFCF8ED, 0xFFFDF9ED,
        0xFFE0F1FE, 0xFFE2F1FD, 0xFFE7F3FB, 0xFFF0F6F5, 0xFFF6F8F1, 0xFFFCF8ED, 0xFFFDF9ED
    )
}

private val moonlight by lazy {
    palette(7,
        0xFF252B47, 0xFF212946, 0xFF142940, 0xFF0F314A, 0xFF0E2D43, 0xFF0E2538, 0xFF112535,
        0xFF302E50, 0xFF222843, 0xFF142537, 0xFF0F273C, 0xFF0E2C42, 0xFF0D2438, 0xFF0F2032,
        0xFF202742, 0xFF172439, 0xFF112235, 0xFF102133, 0xFF102236, 0xFF102134, 0xFF102233,
        0xFF1F2640, 0xFF18233A, 0xFF122335, 0xFF102032, 0xFF101F33, 0xFF0F2033, 0xFF102636,
        0xFF212B48, 0xFF142335, 0xFF102032, 0xFF0F1F32, 0xFF101F33, 0xFF102437, 0xFF112D3B,
        0xFF1B2942, 0xFF122133, 0xFF101F32, 0xFF0F1F32, 0xFF101F33, 0xFF102336, 0xFF112D3B,
        0xFF14293A, 0xFF142B3A, 0xFF102335, 0xFF0F1F32, 0xFF18223A, 0xFF242D4A, 0xFF1B2B40,
        0xFF193749, 0xFF142D3B, 0xFF102334, 0xFF0F1E31, 0xFF1D243E, 0xFF292847, 0xFF262948,
        0xFF163640, 0xFF122C39, 0xFF0F2233, 0xFF0F1E32, 0xFF1A233C, 0xFF2C2C4C, 0xFF2D2D4E,
        0xFF13333D, 0xFF112A38, 0xFF0E2132, 0xFF0F1E32, 0xFF18223A, 0xFF2F2E50, 0xFF2D2D4E
    )
}

private val glass by lazy {
    palette(3,
        0xA330405A, 0xA3324059, 0xA32D3951,
        0xA329374D, 0xA32B354C, 0xA326334A,
        0xA32C3951, 0xA329364D, 0xA32C364E
    )
}

private fun Modifier.gradientGrid(grid: ImageBitmap) = drawWithCache {
    // Place the centres of the first and last samples on the edges.
    val x = (size.width / (2 * (grid.width - 1))).roundToInt()
    val y = (size.height / (2 * (grid.height - 1))).roundToInt()
    val offset = IntOffset(-x, -y)
    val bounds = IntSize(size.width.roundToInt() + 2 * x, size.height.roundToInt() + 2 * y)
    onDrawBehind {
        clipRect { drawImage(grid, dstOffset = offset, dstSize = bounds) }
    }
}

@Composable
internal fun Modifier.feedBackground(): Modifier = when (LocalDiaryScene.current) {
    DiaryScene.NIGHT_SAKURA -> gradientGrid(moonlight)
    DiaryScene.SPRING -> gradientGrid(daylight)
    else -> journalBackground()
}

// Render one small, transparent-centred shadow per colour and radius. Only the
// straight edges stretch, so photos, tags and large type never distort the corners.
private const val margin = 32
private fun shadowMask(radius: Int, night: Boolean): ImageBitmap {
    val side = 2 * (margin + radius) + 2
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val start = margin.toFloat()
    val end = side - start
    val r = radius.toFloat()
    // The antialiased edge retains a fraction of the fill after clearing.
    // Match its colour to the paper instead of letting black fringe the corners.
    paint.color = if (night) 0xFF233044.toInt() else 0xFFF2F7FA.toInt()
    paint.setShadowLayer(17f, 0f, 7f, if (night) 0x4804000B else 0x11444551)
    canvas.drawRoundRect(start, start, end, end, r, r, paint)
    paint.clearShadowLayer()
    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    canvas.drawRoundRect(start, start, end, end, r, r, paint)
    return bitmap.asImageBitmap()
}

private val lightShadow by lazy { shadowMask(24, false) }
private val nightShadow by lazy { shadowMask(24, true) }
private val compactLightShadow by lazy { shadowMask(19, false) }
private val compactNightShadow by lazy { shadowMask(19, true) }

private fun Modifier.softShadow(mask: ImageBitmap) = drawWithCache {
    val corner = (mask.width - 2) / 2
    val inset = margin.dp.roundToPx()
    val radius = (corner - margin).dp.roundToPx().coerceAtMost(size.minDimension.toInt() / 2)
    val source = intArrayOf(0, corner, corner + 2, mask.width)
    fun cuts(length: Int) = intArrayOf(-inset, radius, length - radius, length + inset)
    val horizontal = cuts(size.width.roundToInt())
    val vertical = cuts(size.height.roundToInt())
    onDrawBehind {
        for (row in 0..2) for (col in 0..2) {
            if (row == 1 && col == 1) continue
            drawImage(mask, IntOffset(source[col], source[row]),
                IntSize(source[col+1] - source[col], source[row+1] - source[row]),
                IntOffset(horizontal[col], vertical[row]),
                IntSize(horizontal[col+1] - horizontal[col], vertical[row+1] - vertical[row]))
        }
    }
}

@Composable
internal fun Modifier.diarySurface(shape: RoundedCornerShape, compact: Boolean): Modifier {
    val scene = LocalDiaryScene.current
    val night = scene == DiaryScene.NIGHT_SAKURA
    if (!night && scene != DiaryScene.SPRING) {
        return shadow(3.dp, shape, ambientColor = Color(0x30274157), spotColor = Color(0x30274157))
    }
    val mask = when {
        compact && night -> compactNightShadow
        compact -> compactLightShadow
        night -> nightShadow
        else -> lightShadow
    }
    val shaded = softShadow(mask)
    return if (night) shaded.clip(shape).gradientGrid(glass) else shaded
}
