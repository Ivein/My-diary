package dev.mydiary.data.export

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import dev.mydiary.data.local.BackupCrypto
import dev.mydiary.data.local.encodedLength
import dev.mydiary.tr
import java.io.DataInputStream
import java.io.InputStream

/** For choosing the fields to display only. SQLCipher and the authenticated container
 * are checked separately on the exact bytes used for installation. */
internal data class BackupHeader(val name: String, val enhanced: Boolean, val bytes: Long?) {
    companion object {
        fun read(resolver: ContentResolver, uri: Uri): BackupHeader {
            var name = uri.lastPathSegment?.substringAfterLast('/') ?: "My diary"
            var size: Long? = null
            runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
                    if (it.moveToFirst()) {
                        name = it.getString(0) ?: name
                        if (!it.isNull(1)) size = it.getLong(1).takeIf { n -> n > 0 }
                    }
                }
            }
            return requireNotNull(resolver.openInputStream(uri)).use { inspect(name, size, it) }
        }

        fun inspect(name: String, size: Long?, input: InputStream): BackupHeader {
            val stream = DataInputStream(input)
            val prefix = ByteArray(8)
            try { stream.readFully(prefix) } catch (_: java.io.EOFException) {
                throw IllegalArgumentException(tr("Файл пуст или обрезан. Выберите полную копию.", "Empty or truncated file. Choose a complete backup."))
            }
            val enhanced = prefix.copyOf(7).contentEquals("MYDIARY".toByteArray())
            if (enhanced) {
                require(prefix[7].toInt() == 1) {
                    tr("Для этой версии копии обновите My diary.", "Update My diary to open this backup version.")
                }
                val length = try {
                    stream.readFully(ByteArray(35))
                    stream.readLong()
                } catch (_: java.io.EOFException) {
                    throw IllegalArgumentException(tr("Не хватает данных в заголовке. Скачайте копию заново.", "Incomplete header. Download the backup again."))
                }
                require(length in 4096L..BackupCrypto.MAX_DB &&
                    (size == null || size == encodedLength(length))) {
                    tr("Размер копии не совпадает с заголовком. Скачайте файл заново.",
                        "Backup size does not match its header. Download the file again.")
                }
            } else {
                // SQLCipher starts with a random salt. Only opening the DB can confirm this candidate.
                val signature = prefix.decodeToString()
                val other = listOf("SQLite", "%PDF", "PK\u0003\u0004", "GIF8", "RIFF", "<!DOCT", "<html")
                require(other.none { signature.startsWith(it, true) } &&
                    !(size == null && name.endsWith(".mydiary", true)) &&
                    (size == null || (size in 4096L..BackupCrypto.MAX_DB && size % 512L == 0L))) {
                    tr("Нужна резервная копия My diary в формате .db или .mydiary. Для PDF и TXT используйте импорт.",
                        "Select a My diary .db or .mydiary backup. Use Import for PDF and TXT.")
                }
            }
            return BackupHeader(name, enhanced, size)
        }
    }
}
