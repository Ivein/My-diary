package dev.mydiary
import dev.mydiary.data.local.PinCrypto
import org.junit.Assert.*
import org.junit.Test
class PinCryptoTest {
    @Test fun saltedDerivationIsDeterministicAndWipesPin() {
        val pin = "123456".toCharArray(); val salt = ByteArray(16) { it.toByte() }
        val key = PinCrypto.derive(pin, salt)
        assertEquals(32, key.size)
        assertTrue(pin.all { it == '\u0000' })
        assertArrayEquals(key, PinCrypto.derive("123456".toCharArray(), salt))
        assertFalse(key.contentEquals(PinCrypto.derive("123456".toCharArray(), ByteArray(16) { 7 })))
        assertFalse(key.contentEquals(PinCrypto.derive("654321".toCharArray(), salt)))
        val raw = PinCrypto.rawPassword(key, salt).toString(Charsets.US_ASCII)
        assertEquals(99, raw.length)
        assertTrue(raw.matches(Regex("x'[0-9a-f]{96}'")))
    }
}
