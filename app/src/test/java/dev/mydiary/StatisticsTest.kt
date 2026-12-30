package dev.mydiary

import dev.mydiary.domain.model.*
import dev.mydiary.reminder.nextReminder
import java.time.*
import org.junit.Assert.assertEquals
import org.junit.Test

class StatisticsTest {
    @Test fun yearIncludesLeapDayAndLocalMidnight() {
        val zone = ZoneId.of("Asia/Yekaterinburg")
        fun page(day: String) = Entry(day, "", "text", LocalDate.parse(day).atStartOfDay(zone).toInstant().toEpochMilli())
        val pages = listOf("2023-12-31","2024-01-01","2024-02-28","2024-02-29","2024-03-01","2024-12-31","2025-01-01").map(::page)
        val stats = yearStats(pages + page("2024-06-01").copy(draft = true), 2024, zone)
        assertEquals(5, stats.activeDays)
        assertEquals(3, stats.longestStreak)
        assertEquals(5, stats.pages.size)
    }

    @Test fun localDaysAndStreaks() {
        val zone = ZoneId.of("Asia/Yekaterinburg")
        val today = LocalDate.of(2026, 1, 3)
        fun page(ago: Long) = Entry("$ago", "", "text",
            today.minusDays(ago).atStartOfDay(zone).toInstant().toEpochMilli())
        val entries = listOf(page(6), page(7), page(0), page(1), page(2), page(-1),
            page(1).copy(id = "extra", mood = Mood.SMILE), page(3).copy(draft = true), page(4).copy(deletedAt = 1))
        val stats = diaryStats(entries, today, zone, 7)
        assertEquals(5, stats.pages.size)
        assertEquals(4, stats.activeDays)
        assertEquals(3, stats.longestStreak)
        assertEquals(2, stats.weekdays[DayOfWeek.FRIDAY])
        assertEquals(4, stats.moods[Mood.CALM]?.size)
        assertEquals(0, diaryStats(emptyList(), today, zone, 7).longestStreak)
    }

    @Test fun remindersFollowLocalClockAcrossDst() {
        val evening = ZonedDateTime.parse("2026-03-28T21:00:00+01:00[Europe/Berlin]")
        assertEquals(evening, nextReminder(evening.minusMinutes(1), LocalTime.of(21, 0)))
        assertEquals(evening.plusHours(23), nextReminder(evening, LocalTime.of(21, 0)))
        assertEquals(LocalTime.of(3, 30), nextReminder(evening, LocalTime.of(2, 30)).toLocalTime())
    }
}
