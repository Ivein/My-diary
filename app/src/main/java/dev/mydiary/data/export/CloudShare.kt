package dev.mydiary.data.export

import dev.mydiary.tr
import dev.mydiary.data.local.BackupAction
import dev.mydiary.data.local.BackupPlace

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import dev.mydiary.data.local.DiarySession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

class BackupFileProvider : FileProvider()

internal object CloudShare {
    private fun directory(context: Context) = File(context.cacheDir, "shared-backups")
    private val lifetime = TimeUnit.DAYS.toMillis(1)

    fun cleanup(context: Context, now: Long = System.currentTimeMillis()) {
        directory(context).listFiles()?.forEach { file ->
            if (file.isFile && file.name.startsWith("MyDiary-") && file.extension in setOf("db", "mydiary") &&
                now - file.lastModified() >= lifetime) file.delete()
        }
    }

    suspend fun prepare(context: Context, session: DiarySession): Intent = withContext(Dispatchers.IO) {
        val dir = directory(context)
        check(dir.isDirectory || dir.mkdirs()) { tr("Не удалось подготовить папку для отправки", "Could not prepare the sharing folder") }
        cleanup(context)
        session.history.track(BackupAction.SHARE, BackupPlace.ANDROID) {
            val snapshot = session.snapshot()
            try {
                val time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss"))
                val file = File(dir, "MyDiary-$time-${java.util.UUID.randomUUID().toString().take(8)}.${snapshot.extension}")
                // Both paths belong to the app cache. The live database is never exposed.
                check(snapshot.renameTo(file)) { tr("Не удалось подготовить файл копии", "Could not prepare the backup file") }
                try {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.backups", file)
                    WorkManager.getInstance(context).enqueue(
                        OneTimeWorkRequestBuilder<ShareCleanupWorker>().setInitialDelay(1, TimeUnit.DAYS).build()
                    )
                    Intent(Intent.ACTION_SEND).apply {
                        type = "application/octet-stream"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newRawUri(file.name, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        session.history.add(BackupAction.SHARE, BackupPlace.ANDROID, file.length(), file.extension == "mydiary")
                    }
                } catch (e: Exception) { file.delete(); throw e }
            } finally { snapshot.delete() }
        }
    }
}

class ShareCleanupWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        CloudShare.cleanup(applicationContext)
        return Result.success()
    }
}
