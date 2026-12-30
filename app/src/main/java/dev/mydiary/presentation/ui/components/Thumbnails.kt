package dev.mydiary.presentation.ui.components

import android.util.LruCache
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

// Scoped to the unlocked UI. Media blocks have immutable ids and contents.
internal val LocalThumbnails = staticCompositionLocalOf<Thumbnails> { error("Missing thumbnail scope") }

internal class Thumbnails {
    private data class Key(val entry: String, val block: String, val size: Int)
    private val decoding = Semaphore(2)
    private val capacity = minOf(8L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 24).toInt()
    private val images = object : LruCache<Key, ImageBitmap>(capacity) {
        override fun sizeOf(key: Key, value: ImageBitmap) = value.asAndroidBitmap().allocationByteCount
    }

    suspend fun load(entry: String, block: String, size: Int, read: suspend () -> ByteArray?): ImageBitmap? {
        val key = Key(entry, block, size)
        images.get(key)?.let { return it }
        return decoding.withPermit {
            images.get(key)?.let { return@withPermit it }
            val bytes = read() ?: return@withPermit null
            withContext(Dispatchers.Default) { decodePhoto(bytes, size) }?.also { images.put(key, it) }
        }
    }
}
