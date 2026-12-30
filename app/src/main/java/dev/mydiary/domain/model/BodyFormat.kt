package dev.mydiary.domain.model

import dev.mydiary.tr

enum class Ink(private val caption: () -> String) {
    BOLD({ tr("Полужирный", "Bold") }), ITALIC({ tr("Курсив", "Italic") }), UNDERLINE({ tr("Подчёркивание", "Underline") }), STRIKE({ tr("Зачёркивание", "Strikethrough") }),
    HIGHLIGHT({ tr("Выделение цветом", "Highlight") }), ACCENT({ tr("Цвет текста", "Text color") }), LARGE({ tr("Крупный текст", "Large text") }),
    SERIF({ tr("С засечками", "Serif") }), SCRIPT({ tr("Рукописный", "Handwriting") }), ROSE({ tr("Розовый", "Pink") }), HONEY({ tr("Медовый", "Honey") }), MINT({ tr("Мятный", "Mint") }), SKY({ tr("Голубой", "Sky blue") });

    val label get() = caption()
}

internal val markerInks = setOf(Ink.HIGHLIGHT, Ink.ROSE, Ink.HONEY, Ink.MINT, Ink.SKY)

data class BodyFormat(val ink: Ink, val start: Int, val end: Int) {
    companion object {
        fun encode(marks: List<BodyFormat>) = marks.joinToString(";") { "${it.ink.name}:${it.start}:${it.end}" }
        fun decode(raw: String, length: Int): List<BodyFormat> = if (raw.isEmpty()) emptyList() else raw.split(';').mapNotNull { item ->
            val fields = item.split(':')
            if (fields.size != 3) return@mapNotNull null
            val ink = Ink.entries.find { it.name == fields[0] } ?: return@mapNotNull null
            val start = fields[1].toIntOrNull() ?: return@mapNotNull null
            val end = fields[2].toIntOrNull() ?: return@mapNotNull null
            if (start >= 0 && start < end && end <= length) BodyFormat(ink, start, end) else null
        }
    }
}

// Accumulate changes at each boundary, including overlapping ranges of the same kind.
internal fun forEachDecoration(marks: List<BodyFormat>, emit: (Int, Int, Boolean, Boolean) -> Unit) {
    if (marks.isEmpty()) return
    class Delta(var underline: Int = 0, var strike: Int = 0)
    val changes = sortedMapOf<Int, Delta>()
    for (mark in marks) {
        if (mark.ink != Ink.UNDERLINE && mark.ink != Ink.STRIKE) continue
        val start = changes.getOrPut(mark.start) { Delta() }
        val end = changes.getOrPut(mark.end) { Delta() }
        if (mark.ink == Ink.UNDERLINE) {
            start.underline++
            end.underline--
        } else {
            start.strike++
            end.strike--
        }
    }
    var previous = 0
    var underline = 0
    var strike = 0
    for ((offset, delta) in changes) {
        if (underline > 0 || strike > 0) emit(previous, offset, underline > 0, strike > 0)
        underline += delta.underline
        strike += delta.strike
        previous = offset
    }
}
