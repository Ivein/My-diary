package dev.mydiary.presentation.ui.components

import dev.mydiary.tr

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.*
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.delay

private fun clock(ms: Int) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

private class Capture {
    private var recorder: MediaRecorder? = null
    private var output: RandomAccessFile? = null

    @Suppress("DEPRECATION")
    fun start(context: Context, failed: () -> Unit) {
        val temp = File.createTempFile("voice", ".m4a", context.cacheDir)
        // Unlink before writing any audio. The file exists only while its descriptors are open.
        output = RandomAccessFile(temp, "rw")
        check(temp.delete())
        val mic = if (android.os.Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        recorder = mic
        mic.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioChannels(1)
            setAudioSamplingRate(44100)
            setAudioEncodingBitRate(48000)
            setMaxFileSize(850000L)
            setOutputFile(requireNotNull(output).fd)
            setOnErrorListener { source, _, _ -> if (source === recorder) failed() }
            prepare()
            start()
        }
    }

    fun finish(): ByteArray {
        requireNotNull(recorder).stop()
        val file = requireNotNull(output)
        check(file.length() in 1..950000L)
        file.seek(0)
        return ByteArray(file.length().toInt()).also { file.readFully(it) }
    }

    fun close() {
        val active = recorder
        recorder = null
        runCatching { active?.release() }
        runCatching { output?.close() }
        output = null
    }
}

@Composable
internal fun VoiceDialog(cancel: () -> Unit, attach: (ByteArray) -> Unit) {
    val context = LocalContext.current
    val capture = remember { Capture() }
    var recording by remember { mutableStateOf(false) }
    var elapsed by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    fun fail() {
        capture.close()
        recording = false
        error = tr("Не удалось записать звук. Проверьте доступ к микрофону и повторите.", "Recording failed. Check microphone access and try again.")
    }
    fun start() {
        error = null
        elapsed = 0
        try {
            capture.start(context, ::fail)
            recording = true
        } catch (_: Exception) { fail() }
    }
    fun finish() {
        recording = false
        try { attach(capture.finish()) } catch (_: Exception) { fail() }
        finally { capture.close() }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) start() else error = tr("Для записи разрешите доступ к микрофону.", "Allow microphone access to record.")
    }
    DisposableEffect(capture) { onDispose { capture.close() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { capture.close(); recording = false }
    LaunchedEffect(recording) {
        if (recording) {
            val since = SystemClock.elapsedRealtime()
            while (recording && elapsed < 90000) {
                delay(150)
                elapsed = (SystemClock.elapsedRealtime() - since).toInt()
            }
            if (recording) finish()
        }
    }
    AlertDialog(onDismissRequest = cancel, icon = { Icon(Icons.Rounded.Mic, null) },
        title = { Text(if (recording) tr("Идёт запись", "Recording") else tr("Аудиозапись", "Audio recording")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (recording) {
                    Text(clock(elapsed) + " / 1:30", style = MaterialTheme.typography.headlineMedium)
                    LinearProgressIndicator(progress = { elapsed / 90000f })
                } else Text(tr("До 90 секунд. В конце запись прикрепится автоматически. При сворачивании незавершённая запись отменится.", "Up to 90 seconds. The recording attaches automatically at the end. Leaving the app cancels unfinished recordings."))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(enabled = !recording || elapsed >= 1000, onClick = {
                if (recording) finish()
                else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
                else permission.launch(Manifest.permission.RECORD_AUDIO)
            }) { Text(if (recording) tr("Прикрепить", "Attach") else tr("Начать", "Start")) }
        }, dismissButton = { TextButton(cancel) { Text(tr("Отмена", "Cancel")) } })
}

internal class ClipSource(private val bytes: ByteArray) : MediaDataSource() {
    override fun getSize() = bytes.size.toLong()
    override fun close() = Unit
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position < 0 || position >= bytes.size) return -1
        val count = minOf(size, bytes.size - position.toInt())
        bytes.copyInto(buffer, offset, position.toInt(), position.toInt() + count)
        return count
    }
}

@Composable
internal fun VoicePlayer(bytes: ByteArray?) = key(bytes) {
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(bytes == null) }
    var position by remember { mutableIntStateOf(0) }
    var length by remember { mutableIntStateOf(0) }
    fun release() {
        val old = player
        player = null
        old?.release()
        playing = false
        position = 0
    }
    DisposableEffect(Unit) { onDispose { release() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { release() }
    LaunchedEffect(playing) {
        while (playing) {
            position = runCatching { player?.currentPosition }.getOrNull() ?: 0
            delay(200)
        }
    }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(enabled = !failed && (player == null || length > 0), onClick = {
                try {
                    val current = player
                    if (current == null) {
                        length = 0
                        val audio = MediaPlayer()
                        player = audio
                        audio.setDataSource(ClipSource(requireNotNull(bytes)))
                        audio.setOnPreparedListener {
                            if (it === player) {
                                length = it.duration
                                it.start()
                                playing = true
                            }
                        }
                        audio.setOnCompletionListener { if (it === player) release() }
                        audio.setOnErrorListener { p, _, _ -> if (p === player) { release(); failed = true }; true }
                        audio.prepareAsync()
                    } else {
                        if (playing) current.pause() else current.start()
                        playing = !playing
                    }
                } catch (_: Exception) { release(); failed = true }
            }) { Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) tr("Пауза", "Pause") else tr("Воспроизвести", "Play")) }
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(when {
                    failed -> tr("Аудио недоступно", "Audio unavailable")
                    length > 0 -> clock(position) + " / " + clock(length)
                    else -> tr("Аудиозапись", "Audio recording")
                }, style = MaterialTheme.typography.labelLarge)
                LinearProgressIndicator(progress = { position.toFloat() / length.coerceAtLeast(1) }, Modifier.fillMaxWidth())
            }
        }
    }
}
