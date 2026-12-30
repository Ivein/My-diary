package dev.mydiary.domain.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class DiaryStats(
    val pages: List<Entry>,
    val activeDays: Int,
    val longestStreak: Int,
    val weekdays: Map<DayOfWeek, Int>,
    val moods: Map<Mood, List<Entry>>
)

fun diaryStats(entries: List<Entry>, today: LocalDate, zone: ZoneId, days: Int): DiaryStats {
    val start = today.minusDays(days - 1L).atStartOfDay(zone).toInstant().toEpochMilli()
    val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val pages = entries.filter { !it.draft && it.deletedAt == null && it.createdAt in start until end }
    val dates = pages.map { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }
    val active = dates.toSortedSet()
    var best = 0
    var streak = 0
    var previous: LocalDate? = null
    for (date in active) {
        streak = if (previous?.plusDays(1) == date) streak + 1 else 1
        best = maxOf(best, streak)
        previous = date
    }
    return DiaryStats(pages, active.size, best, dates.groupingBy { it.dayOfWeek }.eachCount(),
        pages.groupBy { it.mood })
}

fun yearStats(entries: List<Entry>, year: Int, zone: ZoneId): DiaryStats {
    val end = LocalDate.of(year, 12, 31)
    return diaryStats(entries, end, zone, end.lengthOfYear())
}
