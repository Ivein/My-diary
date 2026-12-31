package dev.mydiary.data.local

import dev.mydiary.tr

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricPrompt
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** Private preferences contain ciphertext only. AES keys are non-exportable Keystore keys. */
@Singleton
class KeyVault @Inject constructor(@ApplicationContext context: Context) {
    companion object { internal const val BACKUP = "backupProfileV1" }
    val protectedBackups get() = prefs.contains(BACKUP)
    internal fun removeBackupKey() {
        check(prefs.edit().remove(BACKUP).commit())
        dropBackupAlias()
    }
    internal fun backupKeyLost() = protectedBackups && runCatching {
        val data = requireNotNull(read(BACKUP))
        try { data.size != 48 } finally { data.fill(0) }
    }.getOrDefault(true)
    internal fun dropBackupAlias() {
        if (store.containsAlias("diary.backups")) store.deleteEntry("diary.backups")
    }
    private fun storageKey(name: String) = key(if (name == BACKUP) "diary.backups" else "diary.metadata")
    private val boot = android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1)
    private val prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE)
    private val store get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun key(alias: String, biometric: Boolean = false): SecretKey {
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val builder = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        if (biometric) builder.setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(true)
        generator.init(builder.build())
        return generator.generateKey()
    }
    private fun encode(value: ByteArray) = Base64.encodeToString(value, Base64.NO_WRAP)
    private fun decode(value: String) = Base64.decode(value, Base64.NO_WRAP)
    fun seal(name: String, value: ByteArray) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, storageKey(name))
        check(prefs.edit().putString(name, encode(cipher.iv + cipher.doFinal(value))).commit())
    }
    fun read(name: String): ByteArray? {
        val blob = prefs.getString(name, null)?.let(::decode) ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, storageKey(name), GCMParameterSpec(128, blob.copyOfRange(0, 12)))
        return cipher.doFinal(blob.copyOfRange(12, blob.size))
    }
    fun biometricEncryptCipher(): Cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(Cipher.ENCRYPT_MODE, key("diary.biometric", true))
    }
    fun saveBiometric(cipher: Cipher, raw: ByteArray) {
        check(prefs.edit().putString("biometric", encode(cipher.iv + cipher.doFinal(raw))).commit())
    }
    fun biometricDecryptCipher(): Cipher {
        val blob = decode(requireNotNull(prefs.getString("biometric", null)))
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key("diary.biometric", true), GCMParameterSpec(128, blob.copyOfRange(0, 12)))
        }
    }
    fun unwrapBiometric(cipher: Cipher): ByteArray {
        val blob = decode(requireNotNull(prefs.getString("biometric", null)))
        return cipher.doFinal(blob.copyOfRange(12, blob.size))
    }
    fun biometricEnabled() = prefs.contains("biometric")
    fun disableBiometric() {
        prefs.edit().remove("biometric").commit()
        if (store.containsAlias("diary.biometric")) store.deleteEntry("diary.biometric")
    }
    fun syncLinked() = prefs.contains("deviceSync")
    fun forgetSync() { prefs.edit().remove("deviceSync").commit() }
    fun forgetDav() { forgetSync(); prefs.edit().remove("dav").apply() }
    fun hasPattern() = prefs.contains("pattern")
    fun removePattern() { check(prefs.edit().remove("pattern").commit()) }
    fun remainingMs(): Long {
        val remaining = if (boot >= 0 && prefs.getInt("lockBoot", -2) == boot)
            prefs.getLong("lockElapsed", 0) - android.os.SystemClock.elapsedRealtime()
        else blockedUntil - System.currentTimeMillis()
        return remaining.coerceIn(0L, 600_000L)
    }
    fun checkAccess() = check(remainingMs() == 0L) { tr("Вход временно заблокирован.", "Temporarily locked.") }

    @Synchronized fun failed() {
        if (remainingMs() > 0) return
        val count = (failedAttempts + 1).coerceAtMost(24)
        val duration = lockDuration(count)
        val edit = prefs.edit().putInt("failures", count)
        if (duration > 0) edit.putLong("blockedUntil", System.currentTimeMillis() + duration)
            .putInt("lockBoot", boot).putLong("lockElapsed", android.os.SystemClock.elapsedRealtime() + duration)
        check(edit.commit())
    }
    @Synchronized fun resetAttempts() {
        if (failedAttempts != 0 || blockedUntil != 0L) {
            prefs.edit().remove("failures").remove("blockedUntil").remove("lockBoot").remove("lockElapsed").commit()
        }
    }
    fun clearPinMetadata() { removePattern(); resetAttempts(); forgetSync(); check(prefs.edit().remove("verifier").remove("salt").remove("biometric").commit()); disableBiometric() }
    var failedAttempts: Int
        get() = prefs.getInt("failures", 0)
        set(value) { prefs.edit().putInt("failures", value).commit() }
    var blockedUntil: Long
        get() = prefs.getLong("blockedUntil", 0)
        set(value) { prefs.edit().putLong("blockedUntil", value).commit() }
}
