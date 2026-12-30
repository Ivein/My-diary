package dev.mydiary

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LegacyDownloadsTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun cleanupOnlyRemovesVersion21Downloads() {
        val name = "qwen35-00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4"
        val complete = folder.newFile("$name.gguf")
        val partial = folder.newFile("$name.part")
        val keep = listOf("diary.db", "backup.part", "$name.gguf.bak").map { folder.newFile(it) }
        repeat(2) { removeLegacyDownloads(folder.root) }
        assertFalse(complete.exists())
        assertFalse(partial.exists())
        assertTrue(keep.all { it.isFile })
    }
}
