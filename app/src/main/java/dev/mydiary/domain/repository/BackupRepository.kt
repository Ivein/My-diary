package dev.mydiary.domain.repository
import dev.mydiary.domain.model.DriveBackup
interface BackupRepository {
    var automatic: Boolean
    val lastBackup: Long
    val lastError: String?
    fun schedule()
    fun signature(): String
    fun signedIn(): Boolean
    suspend fun backup()
    suspend fun backups(): List<DriveBackup>
    suspend fun enhanced(backup: DriveBackup): Boolean
    suspend fun download(backup: DriveBackup): java.io.File
    suspend fun restore(backup: DriveBackup, pin: CharArray)
}
