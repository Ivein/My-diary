package dev.mydiary.data.local

import android.content.Context
import android.graphics.*
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Never copy EXIF location or cache plaintext.
suspend fun importPhoto(context: Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
    fun stream() = requireNotNull(context.contentResolver.openInputStream(uri))
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true; inSampleSize = 1 }
    stream().use { BitmapFactory.decodeStream(it, null, options) }
    val longest = maxOf(options.outWidth, options.outHeight)
    require(longest in 1..65536)
    options.inJustDecodeBounds = false
    while (longest / options.inSampleSize > 2048) options.inSampleSize *= 2
    val orientation = runCatching {
        stream().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
    }.getOrDefault(1)
    val matrix = Matrix().apply {
        when (orientation) {
            3, 4 -> setRotate(180f)
            5, 6 -> setRotate(90f)
            7, 8 -> setRotate(-90f)
        }
        if (orientation in listOf(2, 4, 5, 7)) postScale(-1f, 1f)
    }
    val src = requireNotNull(stream().use { BitmapFactory.decodeStream(it, null, options) })
    val image = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    if (image !== src) src.recycle()
    return@withContext diaryJpeg(image)
}

// Takes ownership of the decoded image, including on compression failure.
internal fun diaryJpeg(image: Bitmap, recycle: Boolean = true): ByteArray {
    try {
        val out = ByteArrayOutputStream()
        for (quality in listOf(88, 75, 60, 45, 30)) {
            out.reset()
            check(image.compress(Bitmap.CompressFormat.JPEG, quality, out))
            if (out.size() <= 1_300_000) break
        }
        require(out.size() <= 1_300_000)
        return out.toByteArray()
    } finally { if (recycle) image.recycle() }
}
