package dev.mydiary.data.local

import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import java.security.MessageDigest
import java.security.SecureRandom

/** Version 1 backup format: SQLCipher raw AES-256 key + explicit 16-byte salt.
 * Salt is the standard public SQLCipher header. No sidecar is required to restore.
 * These parameters are part of the format: change only with a migration. */
object PinCrypto {
    const val ITERATIONS = 600_000
    fun newSalt() = ByteArray(16).also { SecureRandom().nextBytes(it) }
    private external fun nativeKey(pin: ByteArray, salt: ByteArray, rounds: Int): ByteArray?

    // Refuse to use a missing or incompatible ABI, including in local JVM tests.
    internal val nativeAvailable by lazy {
        try {
            System.loadLibrary("diarypin")
            val probe = nativeKey(byteArrayOf(48, 49, 50, 51), ByteArray(16) { it.toByte() }, 2)
            val expected = "ac65986c87b5175f9fd95a25231f3f30fcac369ba6b782f8e7f16973573b910b"
            probe != null && probe.size == 32 && probe.indices.all { i ->
                probe[i] == expected.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        } catch (_: LinkageError) {
            false
        }
    }

    fun derive(pin: CharArray, salt: ByteArray): ByteArray {
        try {
            require(salt.size == 16)
            if (pin.size in 4..6 && pin.all { it in '0'..'9' } && nativeAvailable) {
                val digits = ByteArray(pin.size) { pin[it].code.toByte() }
                try {
                    nativeKey(digits, salt, ITERATIONS)?.let { if (it.size == 32) return it }
                } finally { digits.fill(0) }
            }
            val spec = PBEKeySpec(pin, salt, ITERATIONS, 256)
            return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
            finally { spec.clearPassword() }
        } finally { pin.fill('\u0000') }
    }
    fun rawPassword(key: ByteArray, salt: ByteArray): ByteArray =
        ("x'" + (key + salt).joinToString("") { "%02x".format(it.toInt() and 255) } + "'").toByteArray(Charsets.US_ASCII)
    fun verifier(key: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256")
        .digest("MyDiary/PIN-verifier/v1".toByteArray() + key)
}
