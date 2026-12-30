package dev.mydiary.presentation.ui.components

import dev.mydiary.tr

import androidx.compose.runtime.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import dev.mydiary.domain.model.*

enum class ListMarker(val symbol: String, private val caption: () -> String) {
    DOT("•", { tr("Точки", "Bullets") }), NUMBER("1.", { tr("Номера", "Numbers") }), TRIANGLE("▸", { tr("Треугольники", "Triangles") }), SQUARE("▪", { tr("Квадраты", "Squares") }),
    ARROW("→", { tr("Стрелки", "Arrows") }), DIAMOND("◆", { tr("Ромбы", "Diamonds") }), STAR("★", { tr("Звёзды", "Stars") });

    val label get() = caption()

    fun prefix(number: Int) = if (this == NUMBER) "$number. " else "$symbol "
}

private val markerPattern = Regex("""^(?:(\d{1,8})\.|[•▸▪→◆★]) """)
private fun lineStart(text: String, offset: Int) = text.lastIndexOf('\n', offset - 1) + 1
private fun lineEnd(text: String, offset: Int) = text.indexOf('\n', offset).let { if (it < 0) text.length else it }

class BodyEditor(entry: Entry, private val persist: (String, List<BodyFormat>) -> Unit) {
    var value by mutableStateOf(TextFieldValue(entry.body))
        private set
    var marks by mutableStateOf(entry.formatting)
        private set
    private var typing by mutableStateOf<Set<Ink>?>(null)

    private var emptyInk by mutableStateOf(entry.pageStyle.emptyInk)
    fun sync(text: String, styles: List<BodyFormat>, defaults: Set<Ink>) {
        emptyInk = defaults
        if (value.text == text && marks == styles) return
        value = TextFieldValue(text, TextRange(value.selection.end.coerceAtMost(text.length)))
        marks = styles
        typing = null
    }

    fun wholeActive(ink: Ink) = if (value.text.isEmpty()) ink in emptyInk
        else marks.any { it.ink == ink && it.start == 0 && it.end == value.text.length }

    fun toggleWhole(ink: Ink): Set<Ink> {
        val enable = !wholeActive(ink)
        emptyInk = if (enable) emptyInk + ink else emptyInk - ink
        marks = marks.filter { it.ink != ink } + if (enable && value.text.isNotEmpty())
            listOf(BodyFormat(ink, 0, value.text.length)) else emptyList()
        typing = null
        persist(value.text, marks)
        return emptyInk
    }

    fun clearLegacyStyles(kinds: Set<Ink>) {
        marks = marks.filterNot { it.ink in kinds }
        typing = typing?.minus(kinds)
        persist(value.text, marks)
    }

    fun active(ink: Ink): Boolean {
        val range = value.selection
        if (!range.collapsed) return marks.any { it.ink == ink && it.start <= range.min && it.end >= range.max }
        typing?.let { return ink in it }
        if (value.text.isEmpty()) return ink in emptyInk
        val index = (range.start - 1).coerceAtLeast(0)
        return marks.any { it.ink == ink && index in it.start until it.end }
    }

    fun toggle(ink: Ink) {
        val range = value.selection
        val remove = active(ink)
        if (range.collapsed) {
            val current = Ink.entries.filter(::active).toSet()
            typing = if (remove) current - ink else current + ink
            return
        }
        val affected = if (ink in markerInks) markerInks else setOf(ink)
        val others = marks.filter { it.ink !in affected }
        val remaining = marks.filter { it.ink in affected }.flatMap { outside(it, range.min, range.max, 0) }
        marks = merge(others + remaining + if (remove) emptyList() else listOf(BodyFormat(ink, range.min, range.max)))
        persist(value.text, marks)
    }

    private fun outside(mark: BodyFormat, start: Int, end: Int, shift: Int): List<BodyFormat> = buildList {
        if (mark.start < start) add(mark.copy(end = minOf(start, mark.end)))
        if (mark.end > end) add(mark.copy(start = maxOf(end, mark.start) + shift, end = mark.end + shift))
    }

    private fun merge(all: List<BodyFormat>): List<BodyFormat> = buildList {
        for (mark in all.sortedWith(compareBy({ it.ink.ordinal }, { it.start }))) {
            val last = lastOrNull()
            if (last != null && last.ink == mark.ink && mark.start <= last.end) {
                set(lastIndex, last.copy(end = maxOf(last.end, mark.end)))
            } else add(mark)
        }
    }

    private fun replace(start: Int, end: Int, insert: String, inks: Set<Ink>) {
        marks = merge(marks.flatMap { outside(it, start, end, insert.length - (end - start)) } +
            if (insert.isEmpty()) emptyList() else inks.map { BodyFormat(it, start, start + insert.length) })
        value = TextFieldValue(value.text.replaceRange(start, end, insert), TextRange(start + insert.length))
    }

    fun edit(next: TextFieldValue) {
        val old = value
        if (old.text == next.text) {
            if (old.selection != next.selection) typing = null
            value = next
            return
        }
        // Prefer the IME cursor when repeated letters make the edited range ambiguous.
        val delta = next.text.length - old.text.length
        val caret = next.selection.end
        var end = (caret - delta).coerceIn(0, old.text.length)
        var newEnd = caret
        if (old.text.substring(end) != next.text.substring(newEnd)) {
            end = old.text.length
            newEnd = next.text.length
            while (end > old.selection.max && newEnd > 0 && old.text[end - 1] == next.text[newEnd - 1]) {
                end--; newEnd--
            }
        }
        var start = 0
        while (start < minOf(end, newEnd, old.selection.min) && old.text[start] == next.text[start]) start++
        // Composition updates and edits elsewhere may share text beyond the old cursor.
        if (start == old.selection.min && end != old.selection.max) {
            while (start < minOf(end, newEnd) && old.text[start] == next.text[start]) start++
        }
        val inserted = next.text.substring(start, newEnd)
        val inks = Ink.entries.filter(::active).toSet()
        if (inserted == "\n" && start == end) {
            val first = lineStart(old.text, start)
            val line = old.text.substring(first, start)
            val marker = markerPattern.find(line)
            if (marker != null) {
                if (line == marker.value) replace(first, start, "", emptySet())
                else {
                    val n = marker.groupValues[1].toIntOrNull()
                    replace(start, end, "\n" + (n?.let { "${it + 1}. " } ?: marker.value), emptySet())
                    if (n != null) numberFollowing(value.selection.end, n + 2)
                }
                typing = inks
                persist(value.text, marks)
                return
            }
        }
        replace(start, end, inserted, inks)
        value = next
        persist(next.text, marks)
    }

    /** Refresh subsequent numbers after splitting or inserting a numbered item. */
    private fun numberFollowing(after: Int, firstNumber: Int) {
        val caret = value.selection
        var offset = lineEnd(value.text, after) + 1
        var number = firstNumber
        while (offset < value.text.length) {
            val end = lineEnd(value.text, offset)
            val prefix = markerPattern.find(value.text.substring(offset, end)) ?: break
            if (prefix.groupValues[1].isEmpty()) break
            val desired = "${number++}. "
            if (prefix.value != desired) replace(offset, offset + prefix.value.length, desired, emptySet())
            offset = lineEnd(value.text, offset) + 1
        }
        value = value.copy(selection = caret)
    }

    fun list(marker: ListMarker) {
        val old = value
        val first = lineStart(old.text, old.selection.min)
        val lastChar = if (old.selection.collapsed) old.selection.end else old.selection.max - 1
        val lines = old.text.substring(first, lineEnd(old.text, lastChar)).split('\n')
        val remove = lines.all { line ->
            val match = markerPattern.find(line)
            match != null && (match.value == marker.prefix(1) || marker == ListMarker.NUMBER && match.groupValues[1].isNotEmpty())
        }
        val previous = if (first > 0) old.text.substring(lineStart(old.text, first - 1), first - 1) else ""
        val firstNumber = (markerPattern.find(previous)?.groupValues?.get(1)?.toIntOrNull() ?: 0) + 1
        var offset = first
        var cursor = old.selection.max
        lines.forEachIndexed { index, line ->
            val count = markerPattern.find(line)?.value?.length ?: 0
            val prefix = if (remove) "" else marker.prefix(firstNumber + index)
            replace(offset, offset + count, prefix, emptySet())
            cursor = if (cursor >= offset + count) cursor + prefix.length - count else offset + prefix.length
            offset += line.length - count + prefix.length + 1
        }
        value = value.copy(selection = TextRange(cursor))
        if (marker == ListMarker.NUMBER && !remove) numberFollowing(cursor, firstNumber + lines.size)
        typing = null
        persist(value.text, marks)
    }
}
