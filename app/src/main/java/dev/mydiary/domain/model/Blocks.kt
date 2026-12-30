package dev.mydiary.domain.model

import dev.mydiary.tr

import java.util.UUID

enum class BlockKind { TEXT, TASK, PHOTO, DRAWING, AUDIO, QUOTE, DIVIDER;
    val image get() = this == PHOTO || this == DRAWING
    val media get() = image || this == AUDIO
}

data class Block(
    val kind: BlockKind,
    val text: String = "",
    val checked: Boolean = false,
    val id: String = UUID.randomUUID().toString(),
    // Immutable media bytes. The original JPEG column also stores short AAC/M4A clips.
    val jpeg: ByteArray? = null,
    val marks: List<BodyFormat> = emptyList(),
    val stagedPhoto: (() -> ByteArray)? = null
) {
    fun photoBytes(): ByteArray? = jpeg ?: stagedPhoto?.invoke()
    val plain get() = when (kind) {
        BlockKind.TASK -> (if (checked) "☑ " else "☐ ") + text
        BlockKind.PHOTO -> tr("📷 Фото", "📷 Photo")
        BlockKind.DRAWING -> tr("Рисунок", "Drawing")
        BlockKind.AUDIO -> tr("Аудиозапись", "Audio recording")
        BlockKind.QUOTE -> "«$text»"
        BlockKind.DIVIDER -> "—  ✦  —"
        BlockKind.TEXT -> text
    }
}

val Entry.hasContent get() = pageStyle.decorations.isNotEmpty() || title.isNotBlank() || body.isNotBlank() ||
    blocks.any { it.kind.media || it.text.isNotBlank() }
val Entry.preview get() = (listOf(body) + blocks.map { it.plain }).filter { it.isNotEmpty() }.joinToString("\n")

// Keep readable text in the FTS column. Offsets count UTF-16 units just like Compose.
object BlockLayout {
    fun encode(e: Entry) = if (e.blocks.isEmpty()) "" else buildString {
        append(e.body.length)
        for (b in e.blocks) {
            append('\n')
            append(listOf(b.kind.name, b.id, b.checked.toString(), b.text.length.toString(), BodyFormat.encode(b.marks)).joinToString("|"))
        }
    }
    fun flatten(e: Entry) = buildString {
        append(e.body)
        e.blocks.forEach { append('\n'); append(it.text) }
    }
    fun decode(body: String, layout: String): Pair<String, List<Block>> {
        if (layout.isEmpty()) return body to emptyList()
        val lines = layout.lines()
        var pos = lines.first().toInt()
        val first = body.substring(0, pos)
        val blocks = lines.drop(1).map { row ->
            val f = row.split('|', limit = 5)
            require(body[pos++] == '\n')
            val text = body.substring(pos, pos + f[3].toInt())
            pos += text.length
            Block(BlockKind.valueOf(f[0]), text, f[2].toBooleanStrict(), f[1], marks = BodyFormat.decode(f[4], text.length))
        }
        require(pos == body.length)
        return first to blocks
    }
}

class EditHistory {
    private val previous = ArrayDeque<Entry>()
    private val next = ArrayDeque<Entry>()
    val canUndo get() = previous.isNotEmpty()
    val canRedo get() = next.isNotEmpty()
    private var lastField: String? = null
    private var lastTime = 0L
    fun record(before: Entry, field: String? = null, time: Long = System.nanoTime()) {
        if (field == null || field != lastField || time - lastTime > 700_000_000L) {
            previous.addLast(before)
            if (previous.size > 50) previous.removeFirst()
        }
        lastTime = time
        lastField = field
        next.clear()
    }
    fun undo(current: Entry): Entry? = previous.removeLastOrNull()?.also { next.addLast(current); lastField = null }
    fun redo(current: Entry): Entry? = next.removeLastOrNull()?.also { previous.addLast(current); lastField = null }
}

fun Entry.wholeActive(ink: Ink): Boolean {
    val fields = listOf(body to formatting) + blocks.map { it.text to it.marks }
    val filled = fields.filter { it.first.isNotEmpty() }
    return if (filled.isEmpty()) ink in pageStyle.emptyInk else filled.all { (text, marks) ->
        marks.any { it.ink == ink && it.start == 0 && it.end == text.length }
    }
}

fun Entry.restyle(style: PageStyle, clear: Set<Ink> = emptySet(), toggle: Ink? = null): Entry {
    val enable = toggle != null && !wholeActive(toggle)
    fun apply(text: String, marks: List<BodyFormat>) = marks.filterNot { it.ink in clear || it.ink == toggle } +
        if (enable && text.isNotEmpty()) listOf(BodyFormat(requireNotNull(toggle), 0, text.length)) else emptyList()
    val defaults = style.emptyInk - clear
    return copy(pageStyle = style.copy(emptyInk = when {
        toggle == null -> defaults
        enable -> defaults + toggle
        else -> defaults - toggle
    }), formatting = apply(body, formatting), blocks = blocks.map { it.copy(marks = apply(it.text, it.marks)) })
}
