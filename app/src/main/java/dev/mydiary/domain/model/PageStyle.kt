package dev.mydiary.domain.model

import dev.mydiary.tr

enum class PageFont(private val caption: () -> String) {
    DEFAULT({ tr("Обычный", "Default") }), SERIF({ tr("Книжный", "Book") }), MONO({ tr("Моно", "Mono") }),
    SCRIPT({ tr("От руки", "Script") }), CONDENSED({ tr("Узкий", "Condensed") }), LIGHT({ tr("Лёгкий", "Light") }),
    DISPLAY({ tr("Акцентный", "Display") }), SLAB({ tr("Печатный", "Slab") }), ITALIC({ tr("Наклонный", "Italic") });

    val label get() = caption()
}
enum class PageAlign { LEFT, CENTER, RIGHT }

// x is a fraction of the available width, y and size are in dp from the section top.
data class PageSticker(val key: String, val x: Float = .9f, val y: Int = 32,
    val size: Int = 84, val anchor: String = "body") {
    fun encode() = "$key,$x,$y,$size,$anchor"

    companion object {
        private val token = Regex("[a-zA-Z0-9_-]{1,80}")
        fun decode(value: String): PageSticker? {
            val parts = value.split(',')
            if (parts.size != 5 || !token.matches(parts[0]) || !token.matches(parts[4])) return null
            return PageSticker(parts[0],
                parts[1].toFloatOrNull()?.takeIf { it in 0f..1f } ?: return null,
                parts[2].toIntOrNull()?.takeIf { it in 0..1_000_000 } ?: return null,
                parts[3].toIntOrNull()?.takeIf { it in 48..144 } ?: return null, parts[4])
        }
    }
}

val moodCats = setOf("cool", "smile", "laugh", "sad", "tear", "cry", "angry", "calm", "neutral", "love", "sleepy", "surprised")

data class PageStyle(
    val font: PageFont = PageFont.DEFAULT,
    val align: PageAlign = PageAlign.LEFT,
    val heading: Int = 0,
    val emptyInk: Set<Ink> = emptySet(),
    val sticker: String? = null,
    val decorations: List<PageSticker> = emptyList()
) {
    fun encode() = listOf(font.name, align.name, heading.toString(), emptyInk.joinToString(",") { it.name }).joinToString("|") +
        when {
            decorations.isNotEmpty() -> "|${sticker.orEmpty()}|" + decorations.joinToString(";") { it.encode() }
            sticker != null -> "|$sticker"
            else -> ""
        }
    companion object {
        private val plain = PageStyle()
        private val encodedPlain = plain.encode()
        fun decode(raw: String): PageStyle {
            if (raw.isEmpty() || raw == encodedPlain) return plain
            val parts = raw.split('|')
            val old = parts.getOrNull(4)?.takeIf { it.isNotBlank() }
            val placed = parts.getOrNull(5).orEmpty().split(';').mapNotNull(PageSticker::decode)
            return PageStyle(
                PageFont.entries.find { it.name == parts.getOrNull(0) } ?: PageFont.DEFAULT,
                PageAlign.entries.find { it.name == parts.getOrNull(1) } ?: PageAlign.LEFT,
                parts.getOrNull(2)?.toIntOrNull()?.takeIf { it in 0..3 } ?: 0,
                Ink.entries.filter { it.name in parts.getOrNull(3).orEmpty().split(',') }.toSet(),
                old?.takeIf { it in moodCats },
                if (old != null && old !in moodCats && parts.size == 5) listOf(PageSticker(old)) else placed
            )
        }
    }
}
