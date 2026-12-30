package dev.mydiary

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import dev.mydiary.domain.repository.BackupRepository
import java.util.Optional
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

// The first database open can race the background warm-up.
internal val sqlCipherLoaded by lazy { System.loadLibrary("sqlcipher") }

@HiltAndroidApp
class DiaryApplication : Application() {
    @Inject lateinit var drive: Optional<BackupRepository>

    override fun onCreate() {
        super.onCreate()
        val abandonedExports = databaseList().filter { it.startsWith("export-") && it.endsWith(".db") }
        CoroutineScope(Dispatchers.IO).launch {
            abandonedExports.forEach { deleteDatabase(it) }
            sqlCipherLoaded
            drive.ifPresent { it.schedule() }
            dev.mydiary.data.export.CloudShare.cleanup(this@DiaryApplication)
            removeLegacyDownloads(noBackupFilesDir)
            deleteSharedPreferences("qwen")
        }
    }
}
