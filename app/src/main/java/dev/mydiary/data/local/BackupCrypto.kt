package dev.mydiary.data.local

import androidx.annotation.Keep
import dev.mydiary.tr
import java.io.File
import java.nio.CharBuffer
import java.security.MessageDigest

/** v1 wraps the intact SQLCipher database. Only the wrapped profile lives on this device. */
@Keep
internal object BackupCrypto {
    const val MAX_BYTES = 512L * 1024 * 1024 + 51 + 2048 * 16
    private val magic = "MYDIARY".toByteArray(Charsets.US_ASCII)
    init { System.loadLibrary("diarypin") }
    private external fun deriveKey(password: ByteArray, salt: ByteArray): ByteArray?
    private external fun transform(input: String, output: String, secret: ByteArray, seal: Boolean): Boolean

    private inline fun <T> withPassword(chars: CharArray, block: (ByteArray) -> T): T {
        try {
            require(chars.size in 1..256)
            val encoded = Charsets.UTF_8.newEncoder().encode(CharBuffer.wrap(chars))
            try {
                val bytes = ByteArray(encoded.remaining())
                try { encoded.get(bytes); return block(bytes) } finally { bytes.fill(0) }
            } finally { if (encoded.hasArray()) encoded.array().fill(0) }
        } finally { chars.fill('\u0000') }
    }

    private fun profile(chars: CharArray, salt: ByteArray) = withPassword(chars) { password ->
        val key = checkNotNull(deriveKey(password, salt)) { tr("Не удалось создать ключ", "Could not derive backup key") }
        try { salt + key } finally { key.fill(0) }
    }

    fun configure(vault: KeyVault, old: CharArray, replacement: CharArray?) {
        if (vault.protectedBackups) {
            val saved = requireNotNull(vault.read(KeyVault.BACKUP))
            try {
                val candidate = profile(old, saved.copyOf(16))
                try { require(MessageDigest.isEqual(candidate, saved)) {
                    tr("Проверьте текущий пароль копий", "Check your current backup password")
                } } finally { candidate.fill(0) }
            } finally { saved.fill(0) }
        }
        if (replacement == null) {
            vault.removeBackupKey()
        } else {
            require(replacement.size in 12..256 && replacement.any { !it.isWhitespace() })
            val data = profile(replacement, PinCrypto.newSalt())
            try { vault.seal(KeyVault.BACKUP, data) } finally { data.fill(0) }
        }
    }

    fun encrypt(vault: KeyVault, source: File, output: File) {
        val data = checkNotNull(vault.read(KeyVault.BACKUP))
        try { check(transform(source.path, output.path, data, true)) {
            tr("Не удалось зашифровать копию. Проверьте свободное место.", "Cannot protect backup. Check available space.")
        } } finally { data.fill(0) }
    }

    fun unpack(source: File, target: File, secret: CharArray) {
        require(source.length() in 4096L..MAX_BYTES)
        val prefix = ByteArray(magic.size)
        source.inputStream().use { java.io.DataInputStream(it).readFully(prefix) }
        if (prefix.contentEquals(magic)) {
            withPassword(secret) { check(transform(source.path, target.path, it, false)) }
        } else {
            require(source.length() <= 512L * 1024 * 1024)
            source.copyTo(target, true)
        }
    }
}
