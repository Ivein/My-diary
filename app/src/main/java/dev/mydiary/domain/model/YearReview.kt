package dev.mydiary.domain.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class SearchScope(
    val period: ClosedRange<LocalDate>? = null,
    val attachments: Set<BlockKind> = emptySet()
) {
    val active get() = period != null || attachments.isNotEmpty()
    val mask get() = (if (BlockKind.PHOTO in attachments) 1 else 0) or
        (if (BlockKind.DRAWING in attachments) 2 else 0) or (if (BlockKind.AUDIO in attachments) 4 else 0)
    fun start(zone: ZoneId) = period?.start?.atStartOfDay(zone)?.toInstant()?.toEpochMilli() ?: Long.MIN_VALUE
    fun end(zone: ZoneId) = period?.endInclusive?.plusDays(1)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli() ?: Long.MAX_VALUE
}

internal data class MonthReview(val month: Int, val happy: Int, val calm: Int, val difficult: Int, val best: Boolean) {
    val size get() = happy + calm + difficult
}

internal data class YearReview(
    val year: Int, val stats: DiaryStats, val words: Int, val months: List<MonthReview>,
    val days: Map<LocalDate, Int>, val tags: List<Pair<String, Int>>,
    val photos: List<Pair<Entry, Block>>, val dates: Map<String, LocalDate>
)

private external fun summarizeYear(rows: IntArray, fields: Array<String>, tags: Int): IntArray

internal fun reviewYear(entries: List<Entry>, year: Int, zone: ZoneId): YearReview {
    val stats = yearStats(entries, year, zone)
    val ids = linkedMapOf<String, Int>()
    val dates = mutableMapOf<String, LocalDate>()
    val photos = mutableListOf<Pair<Entry, Block>>()
    val fields = mutableListOf<String>()
    val rows = IntArray(stats.pages.sumOf { 4 + it.tags.size })
    var pos = 0
    for (page in stats.pages) {
        val date = Instant.ofEpochMilli(page.createdAt).atZone(zone).toLocalDate()
        dates[page.id] = date
        rows[pos++] = date.dayOfYear - 1
        rows[pos++] = date.monthValue - 1
        rows[pos++] = when (page.mood) {
            Mood.AFFECTION, Mood.COOL, Mood.SMILE, Mood.LAUGH -> 0
            Mood.CALM, Mood.NEUTRAL -> 1
            else -> 2
        }
        rows[pos++] = page.tags.size
        for (tag in page.tags) rows[pos++] = ids.getOrPut(tag) { ids.size }
        if (page.title.isNotEmpty()) fields.add(page.title)
        if (page.body.isNotEmpty()) fields.add(page.body)
        for (block in page.blocks) {
            if (block.kind == BlockKind.PHOTO) photos.add(page to block)
            if (!block.kind.media && block.text.isNotEmpty()) fields.add(block.text)
        }
    }
    System.loadLibrary("diaryrecap")
    val counts = summarizeYear(rows, fields.toTypedArray(), ids.size)
    val dayOffset = 2 + 12 * 3
    val tagOffset = dayOffset + 366
    check(counts.size == tagOffset + ids.size)
    val months = List(12) { month ->
        val i = 2 + 3 * month
        MonthReview(month + 1, counts[i], counts[i+1], counts[i+2], counts[1] and (1 shl month) != 0)
    }
    val start = LocalDate.of(year, 1, 1)
    val days = (0 until start.lengthOfYear()).associate { start.plusDays(it.toLong()) to counts[dayOffset + it] }
    val tags = ids.map { (name, index) -> name to counts[tagOffset + index] }
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
    return YearReview(year, stats, counts[0], months, days, tags, photos, dates)
}
