package dev.mydiary

import dev.mydiary.data.importer.*
import java.time.*
import dev.mydiary.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class MyDiaryPdfTest {
    private val zone = ZoneId.of("Asia/Yekaterinburg")
    private fun line(text: String, y: Int, size: Int = 10, right: Int = 200) =
        PdfLine(text, y.toFloat(), size.toFloat(), right.toFloat(), 595f)

    @Test fun splitEntryTagsAndNextDate() {
        val pdf = MyDiaryPdf(zone)
        pdf.page(listOf(line("17 Dec 2026", 72, 22), line("Зима", 128, 16), line("На улице", 758, right = 520)))
        pdf.page(listOf(line("снег.", 60), line("Ура!", 98), line("# Погода", 715, 9)))
        pdf.page(listOf(line("16 дек. 2026", 72, 22), line("День", 128, 16), line("17 Dec 2026", 158)))
        val result = pdf.result().entries
        assertEquals(2, result.size)
        assertEquals("На улице снег.\n\nУра!", result[0].body)
        assertEquals(listOf("погода"), result[0].tags)
        assertEquals("День", result[1].title)
        assertEquals("17 Dec 2026", result[1].body)
        assertEquals(Instant.parse("2026-12-15T19:00:00Z").toEpochMilli(), result[1].createdAt)
    }

    @Test fun keepListAfterFullWidthLine() {
        val pdf = MyDiaryPdf(zone)
        pdf.page(listOf(line("17 Dec 2026", 72, 22), line("Планы", 128, 16),
            line("1. Первый", 158, right = 520), line("2. Второй", 174, right = 520),
            line("• Третий", 190)))
        assertEquals("1. Первый\n2. Второй\n• Третий", pdf.result().entries.single().body)
    }

    @Test fun differentPhotosSurviveIdenticalPages() {
        val pdf = MyDiaryPdf(zone)
        for (photo in listOf("one", "two", "one")) {
            pdf.page(listOf(line("17 Dec 2026", 72, 22), line("Зима", 128, 16)),
                listOf(Block(BlockKind.PHOTO, id = photo)))
        }
        val entries = pdf.result().entries
        assertEquals(listOf("one", "two"), entries.map { it.blocks.single().id })
        assertTrue(entries.all { it.timeUnknown && it.moodUnknown })
    }

    @Test fun missingTextAndUnknownHeadersDoNotInventDates() {
        assertTrue(runCatching { MyDiaryPdf(zone).result() }.isFailure)
        assertTrue(runCatching { MyDiaryPdf(zone).page(listOf(line("Заголовок", 72, 22))) }.isFailure)
        assertTrue(runCatching { MyDiaryPdf(zone).page(listOf(line("31 Feb 2026", 72, 22))) }.isFailure)
    }
}
