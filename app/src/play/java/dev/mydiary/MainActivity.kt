package dev.mydiary

import android.os.Bundle
import javax.inject.Inject
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.AuthorizationResult
import dagger.hilt.android.AndroidEntryPoint
import dev.mydiary.data.remote.DriveBackupManager

@AndroidEntryPoint
class MainActivity : DiaryActivity() {
    @Inject lateinit var drive: DriveBackupManager
    private var pendingDriveAction = "connect"
    private val authorization = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.data == null) vm.message(tr("Подключение Google Drive отменено.", "Google Drive connection canceled."))
        else try {
            finishAuthorization(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(result.data))
        } catch (e: Exception) { driveFailed(e) }
    }
    private fun driveFailed(e: Exception) {
        val reason = drive.authorizationError(e)
        drive.recordError(reason)
        vm.refresh()
        vm.message(reason)
    }
    private fun finishAuthorization(result: AuthorizationResult) {
        val token = drive.authorized(result, connecting = pendingDriveAction == "connect")
        vm.refresh()
        when (pendingDriveAction) {
            "backup" -> vm.authenticated { drive.backup(token); vm.message(tr("Копия сохранена в Google Drive", "Backup saved to Google Drive")) }
            "restore", "legacy" -> vm.loadAuthorizedBackups { drive.backups(token) }
            "automatic" -> { vm.automatic(true); vm.message(tr("Автобэкап включён", "Automatic backups enabled")) }
            else -> vm.message(tr("Google Drive подключён", "Google Drive connected"))
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        pendingDriveAction = savedInstanceState?.getString("driveAction") ?: "connect"
        super.onCreate(savedInstanceState)
    }

    override fun driveAction(action: String) {
        pendingDriveAction = action
        val availability = com.google.android.gms.common.GoogleApiAvailability.getInstance()
        val code = availability.isGooglePlayServicesAvailable(this)
        if (code != com.google.android.gms.common.ConnectionResult.SUCCESS) {
            val reason = tr("Сервисы Google недоступны (${availability.getErrorString(code)}). Можно использовать файл или WebDAV.", "Google services unavailable (${availability.getErrorString(code)}). Use a file or WebDAV.")
            drive.recordError(reason)
            vm.refresh()
            vm.message(reason)
            return
        }
        Identity.getAuthorizationClient(this).authorize(drive.request(usePreviousAccount = action != "connect", legacy = action == "legacy")).addOnSuccessListener { result ->
            if (isFinishing || isDestroyed) return@addOnSuccessListener
            try {
                if (result.hasResolution()) {
                    val intent = requireNotNull(result.pendingIntent)
                    authorization.launch(IntentSenderRequest.Builder(intent.intentSender).build())
                } else finishAuthorization(result)
            } catch (e: Exception) { driveFailed(e) }
        }.addOnFailureListener { driveFailed(it) }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("driveAction", pendingDriveAction)
        super.onSaveInstanceState(outState)
    }
}
