package dev.mydiary.data.importer

import dev.mydiary.tr

import dev.mydiary.domain.model.Block
import dev.mydiary.domain.model.BlockKind
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/** Only the preview owns the file descriptor. Unlink it immediately so a process death releases the file. */
internal class ImportPhotos(cache: File) : Closeable {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val file = File.createTempFile("preview-", ".bin", cache).let { path ->
        val handle = RandomAccessFile(path, "rw")
        if (!path.delete()) {
            handle.close()
            error(tr("Не удалось создать временное хранилище фотографий", "Could not prepare temporary photo storage"))
        }
        handle
    }
    private val photos = mutableMapOf<String, Block>()

    fun stage(bytes: ByteArray): Block {
        val id = UUID.nameUUIDFromBytes(bytes).toString()
        return photos.getOrPut(id) {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(bytes)
            val offset = file.filePointer
            val length = encrypted.size
            file.write(encrypted)
            Block(BlockKind.PHOTO, id = id, stagedPhoto = { read(offset, length, iv) })
        }
    }

    private fun read(offset: Long, length: Int, iv: ByteArray): ByteArray {
        val bytes = ByteArray(length)
        synchronized(file) {
            file.seek(offset)
            file.readFully(bytes)
        }
        return Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            doFinal(bytes)
        }
    }

    override fun close() = synchronized(file) { file.close() }
}
