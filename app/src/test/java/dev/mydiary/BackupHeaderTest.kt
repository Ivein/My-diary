package dev.mydiary

import dev.mydiary.data.export.BackupHeader
import org.junit.Test
import java.nio.ByteBuffer

class BackupHeaderTest {
    @Test fun detectAndRejectInvalidHeaders() {
        val header = ByteBuffer.allocate(51).put("MYDIARY".toByteArray()).put(1).put(ByteArray(35)).putLong(4096).array()
        check(BackupHeader.inspect("renamed.db", 4163L, header.inputStream()).enhanced)
        check(!BackupHeader.inspect("old.db", 4096L, ByteArray(8).inputStream()).enhanced)
        check(runCatching { BackupHeader.inspect("short.mydiary", 4162L, header.inputStream()) }.isFailure)
        check(runCatching { BackupHeader.inspect("other.mydiary", null, ByteArray(8).inputStream()) }.isFailure)
        header[7] = 2
        check(runCatching { BackupHeader.inspect("new.mydiary", null, header.inputStream()) }.isFailure)
    }
}
