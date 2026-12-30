package dev.mydiary.domain.model

import dev.mydiary.tr

private val wordPattern = Regex("""[\p{L}\p{N}]+(?:[-’'][\p{L}\p{N}]+)*""")

internal fun Entry.wordCount(): Int {
    fun count(text: String) = wordPattern.findAll(text).count()
    return count(title) + count(body) + blocks.sumOf { count(it.text) }
}

internal enum class PageTemplate(private val caption: () -> String, private val prompts: () -> List<String>) {
    DAY({ tr("Итоги дня", "Daily reflection") }, { listOf(tr("Что запомнилось сегодня?", "What stood out today?"), tr("Что я чувствую?", "How do I feel?"), tr("Что хочу взять с собой в завтра?", "What do I want to carry into tomorrow?")) }),
    THANKS({ tr("Благодарность", "Gratitude") }, { listOf(tr("Кому я благодарен?", "Who am I grateful for?"), tr("Какая мелочь меня порадовала?", "What small thing brought me joy?"), tr("За что я могу поблагодарить себя?", "What can I thank myself for?")) }),
    PLAN({ tr("Планы на завтра", "Tomorrow’s plans") }, { listOf(tr("Главное дело", "Top priority"), tr("Время для себя", "Time for myself"), tr("Что можно отложить?", "What can wait?")) }),
    TRIP({ tr("Путешествие", "Travel") }, { listOf(tr("Где я сейчас?", "Where am I now?"), tr("Люди и встречи", "People and encounters"), tr("Момент, который хочется запомнить", "A moment to remember")) });

    val label get() = caption()
    val questions get() = prompts()
}

internal fun Entry.withTemplate(template: PageTemplate): Entry {
    val prompts = template.questions.map {
        Block(BlockKind.TEXT, "$it\n", marks = listOf(BodyFormat(Ink.BOLD, 0, it.length)))
    }
    return if (body.isEmpty() && blocks.isEmpty())
        copy(body = prompts.first().text, formatting = prompts.first().marks, blocks = prompts.drop(1))
    else copy(blocks = blocks + prompts)
}

// An empty anchor means the first paragraph. A null anchor appends at the end.
// Split only after successful import, so cancelling the picker never changes a page.
internal fun Entry.insertPhoto(photo: Block, anchor: String?, offset: Int?): Entry {
    val index = blocks.indexOfFirst { it.id == anchor }
    if (anchor == null || (anchor.isNotEmpty() && index < 0)) return copy(blocks = blocks + photo)
    val target = blocks.getOrNull(index)
    val text = target?.text ?: body
    val marks = target?.marks ?: formatting
    val list = blocks.toMutableList()
    list.add(index + 1, photo)
    if (offset == null || offset !in text.indices || target?.kind == BlockKind.TASK) return copy(blocks = list)
    val split = if (offset > 0 && text[offset].isLowSurrogate() && text[offset-1].isHighSurrogate()) offset - 1 else offset
    if (split == 0 && target != null) {
        list.add(index, list.removeAt(index + 1))
        return copy(blocks = list)
    }
    val left = marks.filter { it.start < split }.map { it.copy(end = minOf(it.end, split)) }
    val right = marks.filter { it.end > split }.map { it.copy(start = maxOf(0, it.start - split), end = it.end - split) }
    list.add(index + 2, Block(target?.kind ?: BlockKind.TEXT, text.substring(split), marks = right))
    if (target == null) return copy(body = text.take(split), formatting = left, blocks = list)
    list[index] = target.copy(text = text.take(split), marks = left)
    return copy(blocks = list)
}

internal fun Entry.movableBlocks() = if (body.isEmpty()) blocks else
    listOf(Block(BlockKind.TEXT, body, marks = formatting)) + blocks

internal fun Entry.reordered(items: List<Block>): Entry {
    val first = items.firstOrNull()?.takeIf { it.kind == BlockKind.TEXT }
    return copy(body = first?.text.orEmpty(), formatting = first?.marks.orEmpty(),
        blocks = if (first == null) items else items.drop(1))
}
