package dev.mydiary.presentation.ui.components

import dev.mydiary.tr

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun PhotoBlock(bytes: ByteArray?) {
    if (bytes == null) { Text(tr("Фото недоступно", "Photo unavailable")); return }
    var expanded by remember { mutableStateOf(false) }
    val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, bytes, expanded) {
        value = withContext(Dispatchers.Default) {
            decodePhoto(bytes, if (expanded) 2048 else 960)
        }
    }
    val bitmap = image
    if (bitmap == null) Spacer(Modifier.height(90.dp)) else {
        Image(bitmap, tr("Фотография", "Photo"), Modifier.fillMaxWidth().heightIn(max = 340.dp)
            .clip(MaterialTheme.shapes.large).clickable { expanded = true }, contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        if (expanded) Dialog(onDismissRequest = { expanded = false }) {
            Image(bitmap, tr("Закрыть фотографию", "Close photo"), Modifier.fillMaxWidth().clickable { expanded = false })
        }
    }
}

internal fun decodePhoto(bytes: ByteArray, maxSize: Int): androidx.compose.ui.graphics.ImageBitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > maxSize) options.inSampleSize *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}
