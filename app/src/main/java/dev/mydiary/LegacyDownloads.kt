package dev.mydiary

import java.io.File

// Only the two private download paths used in version 2.1.
internal fun removeLegacyDownloads(directory: File) {
    val name = "qwen35-00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4"
    for (suffix in listOf(".gguf", ".part")) {
        val file = File(directory, name + suffix)
        if (file.isFile) file.delete()
    }
}
