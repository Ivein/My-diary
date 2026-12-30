package dev.mydiary.presentation.ui.components
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.mydiary.domain.model.Mood
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
fun dateLabel(time: Long): String = DateTimeFormatter.ofPattern("d MMMM yyyy · HH:mm", Locale.forLanguageTag("ru"))
    .format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))
@Composable fun MoodBadge(mood: Mood) {
    Surface(color = Color(mood.color).copy(alpha = .17f), shape = MaterialTheme.shapes.large) {
        Text("${mood.emoji}  ${mood.label}", modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
    }
}
@Composable fun ErrorText(error: String?) { error?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) } }
