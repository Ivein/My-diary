package dev.mydiary

import android.os.SystemClock
import android.util.Log
import dev.mydiary.data.local.PinCrypto
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import org.junit.Assert.*
import org.junit.Test

class PinCompatibilityTest {
    @Test fun nativeImplementationMatchesExistingFormat() {
        assertTrue(PinCrypto.nativeAvailable)
        assertEquals(600_000, PinCrypto.ITERATIONS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        for (sample in listOf("0123", "01234", "123456")) {
            val salt = PinCrypto.newSalt()
            val spec = PBEKeySpec(sample.toCharArray(), salt, 600_000, 256)
            val start = SystemClock.elapsedRealtime()
            val expected = try { factory.generateSecret(spec).encoded } finally { spec.clearPassword() }
            val pin = sample.toCharArray()
            val middle = SystemClock.elapsedRealtime()
            val actual = PinCrypto.derive(pin, salt)
            val end = SystemClock.elapsedRealtime()
            assertArrayEquals(expected, actual)
            assertTrue(pin.all { it == '\u0000' })
            Log.i("PinComparison", "system=${middle - start}ms native=${end - middle}ms")
        }
    }
}
