package dev.mydiary.data.export

import androidx.annotation.Keep
import java.io.Closeable

@Keep
internal class NativeExport : Closeable {
    companion object {
        init { System.loadLibrary("diaryexport") }
    }

    // Owned by JNI for the lifetime of this export only.
    private var handle: Long = 0
    private external fun start()
    external fun encode(kind: String, data: ByteArray): ByteArray
    external fun copyBackup(source: Int, target: Int, meter: dev.mydiary.data.local.BackupMeter)
    external override fun close()

    init { start() }
}
