package dev.mydiary.data.local

import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** This envelope is additionally sealed by KeyVault and never travels with backups. */
internal object PatternLock {
    fun valid(path: String) = path.length in 4..9 && path.all { it in '0'..'8' } &&
        path.toSet().size == path.length

    private fun cipher(mode: Int, path: String, salt: ByteArray, nonce: ByteArray? = null): Cipher {
        require(valid(path))
        val bytes = PinCrypto.derive(path.toCharArray(), salt)
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                val key = SecretKeySpec(bytes, "AES")
                if (nonce == null) init(mode, key) else init(mode, key, GCMParameterSpec(128, nonce))
            }
        } finally { bytes.fill(0) }
    }

    fun wrap(path: String, raw: ByteArray): ByteArray {
        val salt = PinCrypto.newSalt()
        val cipher = cipher(Cipher.ENCRYPT_MODE, path, salt)
        check(cipher.iv.size == 12)
        return salt + cipher.iv + cipher.doFinal(raw)
    }

    fun unwrap(path: String, blob: ByteArray): ByteArray =
        cipher(Cipher.DECRYPT_MODE, path, blob.copyOfRange(0, 16), blob.copyOfRange(16, 28))
            .doFinal(blob, 28, blob.size - 28)
}

internal fun lockDuration(attempts: Int) = 30_000L * (attempts - 4).coerceIn(0, 20)
