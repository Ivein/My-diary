package dev.mydiary.data.remote

import dev.mydiary.tr
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DriveDependencies { fun drive(): DriveBackupManager }

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val manager = EntryPointAccessors.fromApplication(applicationContext, DriveDependencies::class.java).drive()
        if (!manager.automatic) return Result.success()
        return try { manager.backup(); Result.success() }
        catch (e: CancellationException) { throw e }
        catch (e: DriveAuthException) { manager.recordError(e.message); Result.failure() }
        catch (e: Exception) {
            manager.recordError(tr("Не удалось создать автоматическую копию. Проверьте сеть и повторите в настройках.", "Automatic backup failed. Check your connection and retry in Settings."))
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}
