package dev.mydiary.presentation.ui.screens

import androidx.compose.foundation.background
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.mydiary.presentation.ui.theme.*

@Composable
internal fun Modifier.journalBackground(): Modifier {
    val colors = MaterialTheme.colorScheme
    val scene = LocalDiaryScene.current
    if (scene == DiaryScene.NIGHT_SAKURA) {
        return background(remember { Brush.linearGradient(listOf(
            Color(0xFF322D50), Color(0xFF11263A), Color(0xFF0E1C2D), Color(0xFF122F3D), Color(0xFF332D50)
        )) })
    }
    val spring = scene == DiaryScene.SPRING
    return background(remember(colors.background, colors.surfaceContainerHigh, spring) {
        Brush.linearGradient(if (spring)
            listOf(Color(0xFFE4EEFF), Color(0xFFE2F4FD), Color(0xFFEAF5EE), Color(0xFFFFF8E8))
        else listOf(colors.background, androidx.compose.ui.graphics.lerp(colors.background, colors.surfaceContainerHigh, .24f), colors.background))
    })
}

@Composable
internal fun JournalHeader(
    title: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit,
    pageTools: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val bounds = if (pageTools) Modifier.widthIn(max = DiarySpacing.readingWidth + 24.dp) else Modifier
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        BoxWithConstraints(bounds.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
            WindowInsetsSides.Horizontal + WindowInsetsSides.Top
        )).padding(horizontal = 12.dp, vertical = 8.dp)) {
            val compact = pageTools && maxWidth < 260.dp + 118.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, content = navigationIcon)
                    Box(Modifier.weight(1f).padding(horizontal = 10.dp).semantics { heading() }) {
                        ProvideTextStyle(MaterialTheme.typography.titleLarge, title)
                    }
                    if (!compact) Row(verticalAlignment = Alignment.CenterVertically, content = actions)
                }
                if (compact) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically, content = actions)
            }
        }
    }
}
