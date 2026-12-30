package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.mydiary.presentation.ui.theme.*

@Composable
internal fun HeadingPicker() {
    val current = LocalHeadingStyle.current
    val select = LocalSelectHeading.current
    val colors = MaterialTheme.colorScheme
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(DiarySpacing.compact)) {
        HeadingStyle.entries.forEach { style ->
            val selected = current == style
            Surface(
                modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                    .selectable(selected, role = Role.RadioButton, onClick = { select(style) }),
                color = if (selected) colors.primaryContainer else colors.surface,
                contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface
            ) {
                Row(Modifier.padding(horizontal = DiarySpacing.block, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${style.label} · ${style.face}", style = MaterialTheme.typography.labelMedium,
                            color = if (selected) colors.primary else colors.onSurfaceVariant)
                        Text(tr("Вечер у озера", "Evening by the lake"), style = style.card)
                    }
                    RadioButton(selected, onClick = null, modifier = Modifier.padding(start = DiarySpacing.compact))
                }
            }
        }
    }
}
