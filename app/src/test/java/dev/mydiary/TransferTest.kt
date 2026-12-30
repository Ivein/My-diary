package dev.mydiary

import dev.mydiary.data.importer.*
import dev.mydiary.domain.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class TransferTest {
    private val zone = ZoneOffset.UTC
    private val day = Instant.parse("2026-12-16T00:00:00Z").toEpochMilli()
    private val page = Entry("pdf", "Winter", "One two", day, Mood.AFFECTION, tags = listOf("snow"))
    private val pdf = ImportPreview(listOf(page), pdf = true)
    private fun parse(clock: String) = MyDiaryParser().parseText(
        "2026/12/16$clock\n\nWinter\nOne\ntwo\n${"-".repeat(45)}".byteInputStream(), 0, zone)

    @Test fun preserveClockAndParagraphs() {
        val txt = parse(" 9:17:53")
        val item = combineExports(pdf, txt, zone).entries.single()
        assertEquals(page.copy(body = "One\ntwo", createdAt = Instant.parse("2026-12-16T09:17:53Z").toEpochMilli()), item)
        assertEquals(day, page.updatedTime(item, zone))
        assertEquals(item.createdAt, page.copy(timeUnknown = true).updatedTime(item, zone))
        assertEquals(item.createdAt, item.updatedTime(page, zone))
        assertEquals(day, combineExports(pdf, parse(""), zone).entries.single().createdAt)
    }

    @Test fun listsMatchAcrossFormatsAndOnReimport() {
        val plain = "Планы\nПешком\n\u200B\u200BКофе 1.5\n\u200BПарк"
        val txt = MyDiaryParser().parseText(
            "2026/12/16 09:17:53\n\nWinter\n$plain\n---------------------------------------------".byteInputStream(), 0, zone)
        for (list in listOf("1. Пешком\n2.Кофе 1.5\n3) Парк", "• Пешком\n▪ Кофе 1.5\n● Парк",
            "(1) Пешком\n  - Кофе 1.5\n* Парк")) {
            val visible = page.copy(body = "Планы\n$list", timeUnknown = true)
            val merged = combineExports(ImportPreview(listOf(visible)), txt, zone)
            assertTrue(merged.reviewIds.isEmpty())
            val entry = merged.entries.single()
            assertEquals(visible.body, entry.body)
            assertEquals(txt.entries.single().createdAt, entry.createdAt)
            assertEquals(txt.entries.single().transferKey(zone), entry.transferKey(zone))
            assertEquals(visible.transferKey(zone), entry.transferKey(zone))
        }
    }

    @Test fun keepNumbersAndDifferentListContentsDistinct() {
        fun key(body: String) = page.copy(body = body).transferKey(zone)
        assertNotEquals(key("12.05.2026"), key("13.05.2026"))
        assertNotEquals(key("1.5 литра"), key("2.5 литра"))
        assertNotEquals(key("1. Чай\n2. Кофе"), key("1. Чай\n2. Сок"))
        assertNotEquals(key("1. Чай 2"), key("1. Чай 3"))
        assertNotEquals(key("-10 градусов"), key("10 градусов"))
    }

    @Test fun conflictingExplicitNumbersRequireReview() {
        val left = pdf.copy(entries = listOf(page.copy(body = "1. День")))
        val right = ImportPreview(listOf(page.copy(id = "txt", body = "2. День")))
        val merged = combineExports(left, right, zone)
        assertEquals(setOf("pdf", "txt"), merged.reviewIds)
        assertEquals(2, merged.entries.size)
    }

    @Test fun midnightAndAbsentTimeAreDistinct() {
        assertTrue(combineExports(pdf, parse(""), zone).entries.single().timeUnknown)
        assertFalse(combineExports(pdf, parse(" 00:00"), zone).entries.single().timeUnknown)
        val different = page.copy(body = "Onetwo")
        assertEquals(2, combineExports(ImportPreview(listOf(different)), parse(" 10:00"), zone).entries.size)
    }

    @Test fun txtLargerThanTwentyMiB() {
        val section = "a".repeat(1024)
        val data = buildString {
            repeat(2100) { index ->
                append("2026/12/16\n\nNote $index\n")
                repeat(10) { appendLine(section) }
                appendLine("-".repeat(45))
            }
        }
        assertTrue(data.length > 20 * 1024 * 1024)
        val entries = MyDiaryParser().parseText(data.byteInputStream(), 0, zone).entries
        assertEquals(2100, entries.size)
        assertEquals("Note 2099", entries.last().title)
    }

    @Test fun neverGuessBetweenTwoTimes() {
        val txt = ImportPreview(parse(" 10:00").entries + parse(" 18:00").entries)
        val merged = combineExports(pdf, txt, zone)
        assertEquals(3, merged.entries.size)
        assertEquals(3, merged.reviewIds.size)
        assertTrue(merged.warnings.any { "Несколько совпадений" in it })
    }
}
