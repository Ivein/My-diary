package dev.mydiary.data.local

import androidx.annotation.Keep
import dev.mydiary.tr
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.withContext
import java.io.*
import java.util.concurrent.CancellationException

data class BackupStep(val stage: String, val done: Long, val total: Long, val cancellable: Boolean)

@Keep
internal class BackupMeter(private val report: (BackupStep) -> Unit = {}) {
    companion object {
        private val current = ThreadLocal<BackupMeter>()
        fun stage(name: String) = (current.get() ?: BackupMeter()).apply {
            stage = name
            last = -1L
            update(0, 0)
        }
        suspend fun run(meter: BackupMeter, action: suspend () -> Unit) =
            withContext(current.asContextElement(meter)) { action() }
    }
    @Volatile private var cancelled = false
    private var committed = false
    private var stage = ""
    private var last = -1L
    @Synchronized fun cancel() { if (!committed) cancelled = true }
    @Synchronized fun finish() {
        checkActive()
        committed = true
        report(BackupStep(tr("Завершение", "Finishing"), 0, 0, false))
    }
    fun checkActive() { if (cancelled) throw CancellationException() }
    // JNI calls synchronously on an IO thread. Return cancellation across the native boundary.
    fun tick(done: Long, total: Long): Boolean {
        if (cancelled) return false
        val now = System.nanoTime()
        if (last == -1L || done == total || done == 0L || now - last > 100_000_000L) {
            report(BackupStep(stage, done, total, !committed))
            last = now
        }
        return !cancelled
    }
    fun update(done: Long, total: Long) { if (!tick(done, total)) checkActive() }
    fun copy(input: InputStream, output: OutputStream, length: Long, space: File? = null) {
        val buffer = ByteArray(256 * 1024)
        var done = 0L
        var nextCheck = 0L
        while (true) {
            update(done, length)
            val n = input.read(buffer)
            if (n < 0) break
            if (space != null && done >= nextCheck) {
                requireSpace(space, n.toLong())
                nextCheck = done + 4L * 1024 * 1024
            }
            output.write(buffer, 0, n)
            done += n
        }
        if (length > 0 && done != length) throw IOException(tr("Неполная копия", "Incomplete backup"))
    }
}

internal fun requireSpace(dir: File, bytes: Long) {
    check(bytes <= dir.usableSpace - 8L * 1024 * 1024) {
        tr("Недостаточно места. Освободите место для копии и повторите попытку.",
           "Not enough free space for the backup. Free up space and retry.")
    }
}
