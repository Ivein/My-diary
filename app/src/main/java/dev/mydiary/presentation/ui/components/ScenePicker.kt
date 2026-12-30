package dev.mydiary.presentation.ui.components

import dev.mydiary.tr

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.mydiary.presentation.ui.theme.*

@Composable
fun ScenePicker(dismiss: () -> Unit) {
    val active = LocalDiaryScene.current
    val select = LocalSelectScene.current
    var night by rememberSaveable { mutableStateOf(active.night) }
    val scenes = remember(night) { DiaryScene.entries.filter { it.night == night } }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(16.dp).widthIn(max = 540.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.background) {
            BoxWithConstraints(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                val columns = if (maxWidth < 258.dp || LocalDensity.current.fontScale > 1.35f) 1 else 2
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Тема дневника", "Diary theme"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = dismiss) { Text(tr("Закрыть", "Close")) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !night, onClick = { night = false }, label = { Text(tr("Дневные", "Day")) })
                        FilterChip(selected = night, onClick = { night = true }, label = { Text(tr("Ночные", "Night")) })
                    }
                    key(night) {
                        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                            .selectableGroup().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (pair in scenes.chunked(columns)) {
                                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    for (scene in pair) {
                                        val chosen = active == scene
                                        Surface(Modifier.weight(1f).fillMaxHeight(),
                                            shape = MaterialTheme.shapes.medium, color = scene.page,
                                            border = if (chosen) BorderStroke(2.dp, scene.accent) else null) {
                                            Column(Modifier.selectable(chosen, role = Role.RadioButton, onClick = {
                                                select(scene)
                                                dismiss()
                                            })) {
                                                Box {
                                                    Image(painterResource(scene.image), null,
                                                        Modifier.fillMaxWidth().aspectRatio(480f / 204f), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                                                    if (chosen) Surface(
                                                        Modifier.align(Alignment.TopEnd).padding(6.dp),
                                                        shape = androidx.compose.foundation.shape.CircleShape,
                                                        color = scene.accent, contentColor = scene.page
                                                    ) {
                                                        Icon(Icons.Rounded.Check, null, Modifier.size(24.dp).padding(3.dp))
                                                    }
                                                }
                                                Text(scene.label, Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                                    style = MaterialTheme.typography.labelLarge, color = scene.accent)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
