package dev.mydiary

import dev.mydiary.data.remote.*
import org.junit.Assert.*
import org.junit.Test

class CopyStoreTest {
    @Test fun retentionIsScopedAndDeduplicated() {
        val owner = CopyNames.owner()
        val files = (0..5).map { requireNotNull(CopyNames.parse("Diary-170000000000$it-$owner-${"f".repeat(64)}.db", "$it")) }
        assertNotNull(CopyNames.parse(files.first().name.removeSuffix(".db") + ".mydiary", "new"))
        val foreign = files.first().copy(owner = "000000000000", id = "other")
        assertEquals(files.take(3).reversed(), CopyNames.expired(files + foreign + files.last(), owner, 3))
        assertEquals(listOf(files[1]), CopyNames.expired(files, owner, 3, setOf(files[0].name, files[2].name)))
        assertNull(CopyNames.parse("../" + files.first().name, "bad"))
        assertNull(CopyNames.parse("diary.db", "bad"))
    }
    @Test fun rejectUnsafeUrls() {
        listOf("http://server/", "https://a:b@server/", "https://server/?token=abc", "https://server/#foo").forEach {
            assertTrue(runCatching { webDavFolder(it) }.isFailure)
        }
        assertEquals("https://server/my%20folder/", webDavFolder("https://server/my folder").toString())
    }
    @Test fun checksumAndLength() {
        val data = ByteArray(4096)
        assertTrue(runCatching { data.take(4095).toByteArray().inputStream().transferChecked() }.isFailure)
        val digest = data.inputStream().transferChecked()
        assertEquals(64, digest.length)
        data[4095] = 1
        assertNotEquals(digest, data.inputStream().transferChecked())
    }
}
