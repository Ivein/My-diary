package dev.mydiary.presentation.ui.components

import dev.mydiary.tr

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

private class Stroke(val color: Color, val width: Float) {
    val path = android.graphics.Path()
    fun draw(canvas: android.graphics.Canvas, paint: Paint) {
        paint.color = color.toArgb()
        paint.strokeWidth = width
        canvas.drawPath(path, paint)
    }
}

private fun brush() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
}

private fun render(lines: List<Stroke>): ByteArray {
    val bitmap = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
    try {
        val surface = android.graphics.Canvas(bitmap)
        surface.drawColor(android.graphics.Color.WHITE)
        val paint = brush()
        lines.forEach { it.draw(surface, paint) }
        return ByteArrayOutputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it))
            it.toByteArray()
        }
    } finally { bitmap.recycle() }
}

@Composable
internal fun DrawingDialog(cancel: () -> Unit, attach: (ByteArray) -> Unit) {
    val palette = listOf(Color(0xff242536), Color(0xff5d52c9), Color(0xff237ede), Color(0xff008563),
        Color(0xffed9a2c), Color(0xffda4261), Color.White)
    var color by remember { mutableStateOf(palette.first()) }
    var width by remember { mutableFloatStateOf(10f) }
    val lines = remember { mutableStateListOf<Stroke>() }
    val paint = remember { brush() }
    var redraw by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = cancel) {
        Surface(shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Рисунок", "Drawing"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton({ lines.removeAt(lines.lastIndex) }, enabled = !saving && lines.isNotEmpty()) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, tr("Отменить штрих", "Undo stroke"))
                    }
                }
                Box(Modifier.weight(1f, fill = false).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.testTag("drawing").aspectRatio(1f).background(Color.White).border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        .pointerInput(saving) {
                            if (saving) return@pointerInput
                            awaitEachGesture {
                                val first = awaitFirstDown()
                                first.consume()
                                val factor = 1024f / size.width
                                val start = first.position * factor
                                val line = Stroke(color, width)
                                line.path.moveTo(start.x, start.y)
                                line.path.rLineTo(.01f, .01f)
                                lines.add(line)
                                drag(first.id) {
                                    val p = it.position * factor
                                    line.path.lineTo(p.x, p.y)
                                    it.consume()
                                    redraw++
                                }
                            }
                        }) {
                        redraw
                        val canvas = drawContext.canvas.nativeCanvas
                        canvas.save()
                        canvas.clipRect(0f, 0f, size.width, size.height)
                        canvas.scale(size.width / 1024, size.height / 1024)
                        lines.forEach { it.draw(canvas, paint) }
                        canvas.restore()
                    }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.SpaceEvenly) {
                    val names = listOf(tr("Графитовый", "Graphite"), tr("Фиолетовый", "Purple"), tr("Синий", "Blue"), tr("Зелёный", "Green"), tr("Оранжевый", "Orange"), tr("Розовый", "Pink"), tr("Ластик", "Eraser"))
                    palette.forEachIndexed { index, tone ->
                        Box(Modifier.size(48.dp).selectable(tone == color, role = Role.RadioButton) { color = tone }
                            .semantics { contentDescription = names[index] }.padding(5.dp)
                            .border(if (tone == color) 3.dp else 1.dp, if (tone == color) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            .padding(4.dp).background(tone, CircleShape), contentAlignment = Alignment.Center) {
                            if (index == palette.lastIndex) Icon(Icons.Rounded.AutoFixNormal, null, tint = Color.Black)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Brush, tr("Толщина кисти", "Brush size"))
                    Slider(width, { width = it }, valueRange = 3f..60f)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(cancel) { Text(tr("Отмена", "Cancel")) }
                    Button(enabled = lines.isNotEmpty() && !saving, onClick = {
                        saving = true
                        val snapshot = lines.map { Stroke(it.color, it.width).apply { path.set(it.path) } }
                        scope.launch { attach(withContext(Dispatchers.Default) { render(snapshot) }) }
                    }) { Text(tr("Прикрепить", "Attach")) }
                }
            }
        }
    }
}
