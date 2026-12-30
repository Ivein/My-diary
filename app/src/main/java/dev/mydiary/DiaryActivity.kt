package dev.mydiary

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import javax.inject.Inject
import dev.mydiary.data.local.DiarySession
import dev.mydiary.presentation.ui.DiaryApp
import dev.mydiary.presentation.ui.theme.DiaryTheme
import dev.mydiary.presentation.viewmodel.AppViewModel

abstract class DiaryActivity : FragmentActivity() {
    @Inject lateinit var session: DiarySession
    protected val vm: AppViewModel by viewModels()
    protected abstract fun driveAction(action: String)

    private val importFile = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { files -> if (files.isNotEmpty()) vm.parseImport(files.map { it.toString() }) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (android.os.Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (android.os.Build.VERSION.SDK_INT >= 29) window.decorView.isForceDarkAllowed = false
        enableEdgeToEdge()
        setContent { DiaryTheme { DiaryApp(vm,
            chooseFile = { importFile.launch(arrayOf("application/pdf", "text/plain", "application/octet-stream", "application/zip", "application/x-zip-compressed", "*/*")) },
            driveAction = ::driveAction, biometric = ::biometric) } }
    }
    private fun biometric(enable: Boolean) {
        if (BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) != BiometricManager.BIOMETRIC_SUCCESS) {
            vm.message(tr("Надёжная биометрия недоступна. Добавьте отпечаток или используйте PIN.", "Strong biometrics unavailable. Add a fingerprint or use your PIN.")); return
        }
        val cipher = runCatching { if (enable) session.vault.biometricEncryptCipher() else session.vault.biometricDecryptCipher() }
            .getOrElse { vm.disableBiometric(); vm.message(tr("Биометрия изменилась. Войдите по PIN и включите её заново.", "Biometric settings changed. Sign in with your PIN and enable biometrics again.")); return }
        lateinit var prompt: BiometricPrompt
        prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationFailed() {
                if (!enable && vm.biometricMiss()) prompt.cancelAuthentication()
            }
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val authenticated = result.cryptoObject?.cipher ?: return
                vm.authenticated {
                    if (enable) { session.wrapBiometric(authenticated); vm.message(tr("Биометрическая блокировка включена", "Biometric lock enabled")) }
                    else session.unlockBiometric(session.vault.unwrapBiometric(authenticated))
                }
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON && errorCode != BiometricPrompt.ERROR_USER_CANCELED && errorCode != BiometricPrompt.ERROR_CANCELED) vm.message(tr("Не удалось подтвердить биометрию. Используйте PIN.", "Could not verify biometrics. Use your PIN."))
            }
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(if (enable) tr("Включить вход по биометрии", "Enable biometric unlock") else tr("Открыть My diary", "Unlock My diary"))
            .setSubtitle(tr("Личный дневник", "Personal diary")).setNegativeButtonText(tr("Отмена", "Cancel"))
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG).build(), BiometricPrompt.CryptoObject(cipher))
    }
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.lock()
    }
}
