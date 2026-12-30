package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import kotlin.math.abs

internal fun extendPath(path: String, node: Int): String {
    if (node.digitToChar() in path) return path
    val last = path.lastOrNull()?.digitToInt() ?: return node.toString()
    val dx = abs(last % 3 - node % 3)
    val dy = abs(last / 3 - node / 3)
    val middle = (node + last) / 2
    return if (dx != 1 && dy != 1 && middle.digitToChar() !in path)
        path + middle + node else path + node
}

@Composable internal fun PatternPad(enabled: Boolean, finish: (String) -> Unit) {
    val submit by rememberUpdatedState(finish)
    var trail by remember(enabled) { mutableStateOf("") }
    var tip by remember(enabled) { mutableStateOf(Offset.Zero) }
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.widthIn(max = 268.dp).fillMaxWidth().aspectRatio(1f)
        .semantics { contentDescription = tr("Графический ключ, сетка три на три", "Unlock pattern, three by three grid") }
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            val step = size.width / 3f
            fun hit(p: Offset) {
                tip = p
                val col = (p.x / step).toInt()
                val row = (p.y / step).toInt()
                if (col in 0..2 && row in 0..2 &&
                    (p - Offset((col + .5f)*step, (row + .5f)*step)).getDistance() < step*.34f)
                    trail = extendPath(trail, row*3 + col)
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                hit(down.position)
                if (trail.isEmpty()) return@awaitEachGesture
                down.consume()
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val point = event.changes.singleOrNull() ?: break
                        if (point.id != down.id || point.isConsumed) break
                        hit(point.position)
                        point.consume()
                        if (!point.pressed) { submit(trail); break }
                    }
                } finally { trail = "" }
            }
        }) {
        val step = size.width / 3f
        fun center(i: Int) = Offset((i % 3 + .5f)*step, (i / 3 + .5f)*step)
        trail.forEachIndexed { i, c ->
            val next = trail.getOrNull(i+1)?.let { center(it.digitToInt()) } ?: tip
            drawLine(colors.primary.copy(alpha = .7f), center(c.digitToInt()), next, 4.dp.toPx(), StrokeCap.Round)
        }
        for (i in 0..8) {
            val active = i.digitToChar() in trail
            drawCircle(if (active) colors.primary.copy(alpha = .16f) else colors.surfaceContainerHighest,
                step*.25f, center(i))
            drawCircle(if (active) colors.primary else colors.onSurfaceVariant, step*.086f, center(i))
        }
    }
}

@Composable internal fun LoginSettings(pattern: Boolean, change: (String, String?) -> Unit) {
    var mode by remember { mutableStateOf<Boolean?>(null) }
    SettingsCard(tr("Способ входа", "Unlock method")) {
        Text(if (pattern) tr("Графический ключ", "Pattern") else "PIN", style = MaterialTheme.typography.titleMedium)
        Text(tr("После 5 ошибок вход блокируется на 30 секунд. Каждая следующая ошибка добавляет 30 секунд, максимум 10 минут.", "Five failed attempts lock the diary for 30 seconds. Each further failure adds 30 seconds, up to 10 minutes."),
            style = MaterialTheme.typography.bodySmall)
        OutlinedButton({ mode = true }) { Text(if (pattern) tr("Изменить графический ключ", "Change pattern") else tr("Настроить графический ключ", "Set up pattern")) }
        if (pattern) TextButton({ mode = false }) { Text(tr("Перейти на PIN", "Switch to PIN")) }
    }
    val enroll = mode ?: return
    var first by remember { mutableStateOf("") }
    var confirmed by remember { mutableStateOf(false) }
    var warning by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    val verify = !enroll || confirmed
    AlertDialog(onDismissRequest = { mode = null },
        title = { Text(if (!enroll) tr("Перейти на PIN", "Switch to PIN") else tr("Графический ключ", "Pattern")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!verify) {
                    Text(if (first.isEmpty()) tr("Соедините от 4 до 9 точек одним движением", "Connect 4 to 9 dots in one stroke") else tr("Повторите рисунок", "Repeat the pattern"))
                    PatternPad(true) { path ->
                        warning = ""
                        when {
                            path.length < 4 -> warning = tr("Нужно не меньше четырёх точек", "Connect at least four dots")
                            first.isEmpty() -> first = path
                            path == first -> confirmed = true
                            else -> { first = ""; warning = tr("Рисунки не совпали. Начните заново.", "Patterns differ. Start again.") }
                        }
                    }
                    if (warning.isNotEmpty()) Text(warning, color = MaterialTheme.colorScheme.error)
                } else {
                    Text(if (enroll) tr("Подтвердите изменение. PIN останется для резервного входа и восстановления копий.", "Confirm the change. Keep your PIN for backup access and restoring copies.")
                        else tr("Введите действующий PIN. Графический ключ будет удалён.", "Enter your current PIN to remove the pattern."))
                    OutlinedTextField(pin, { if (it.length <= 6 && it.all { c -> c in '0'..'9' }) pin = it },
                        label = { Text(tr("Текущий PIN", "Current PIN")) }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                }
            }
        }, confirmButton = {
            if (verify) Button(enabled = pin.length in 4..6, onClick = {
                change(pin, first.takeIf { enroll })
                mode = null
            }) { Text(tr("Подтвердить", "Confirm")) }
        }, dismissButton = { TextButton({ mode = null }) { Text(tr("Отмена", "Cancel")) } })
}
