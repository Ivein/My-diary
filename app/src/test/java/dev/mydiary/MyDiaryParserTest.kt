package dev.mydiary
import dev.mydiary.data.importer.MyDiaryParser
import org.junit.Assert.*
import org.junit.Test
import java.time.*
import java.util.zip.*
import java.io.ByteArrayOutputStream

class MyDiaryParserTest {
    private val parser = MyDiaryParser()
    private val zone = ZoneId.of("UTC")
    private fun parse(text: String) = parser.parse(text.toByteArray(), "export.txt", 1234L, zone)
    @Test fun myDiaryDividersKeepDatesInsideParagraphs() {
        val rule = "-".repeat(45)
        val text = "\n2026/12/16\n\nЗима\nСнег\n\n2025/03/01\n$rule\nПродолжение\n$rule\n\n2026/12/14\n\nЛес\nУтро\n\n$rule"
        val result = parse(text)
        assertTrue(result.warnings.isEmpty())
        assertEquals(listOf("Зима", "Лес"), result.entries.map { it.title })
        assertEquals(listOf("Снег\n\n2025/03/01\n$rule\nПродолжение", "Утро"), result.entries.map { it.body })
        assertEquals(Instant.parse("2026-12-16T00:00:00Z").toEpochMilli(), result.entries.first().createdAt)
        assertEquals(result.entries, parse("\uFEFF" + text.replace("\n", "\r\n")).entries)
        assertEquals(result.entries.last(), parse("2026/12/14\n\nЛес\nУтро\n$rule\n").entries.single())
    }
    @Test fun myDiaryRejectsImpossibleDates() {
        assertTrue(runCatching { parse("2026/02/29\n\nДень\nТекст\n" + "-".repeat(45)) }.isFailure)
    }
    @Test fun titleThenDatePreservesParagraphs() {
        val result = parse("Первая запись\n01.12.2026 18:30\nПервый абзац\n\nВторой абзац\n\nВторая запись\n02.12.2026 09:00\nПродолжение")
        assertEquals(2, result.entries.size)
        assertEquals("Первая запись", result.entries[0].title)
        assertEquals("Первый абзац\n\nВторой абзац", result.entries[0].body)
        assertEquals("Вторая запись", result.entries[1].title)
        assertEquals(Instant.parse("2026-12-01T18:30:00Z").toEpochMilli(), result.entries[0].createdAt)
    }
    @Test fun dateThenTitlePreservesDatesAndText() {
        val result = parse("2026-12-01\nПрогулка\nКрасивый день\n\n2026-12-02\nУтро\nКофе")
        assertEquals(listOf("Прогулка", "Утро"), result.entries.map { it.title })
        assertEquals("Красивый день", result.entries[0].body)
    }
    @Test fun bomAndWindowsNewlines() {
        assertEquals("День", parse("\uFEFFДень\r\n02.12.2026\r\nТекст").entries.single().title)
    }
    @Test fun localizedDate() {
        assertEquals(Instant.parse("2026-12-02T10:15:00Z").toEpochMilli(), parse("Зима\n2 декабря 2026 10:15\nСнег").entries.single().createdAt)
    }
    @Test fun repeatedImportUsesStableIds() {
        val text = "День\n02.12.2026\nТекст"
        assertEquals(parse(text).entries, parse(text).entries)
    }
    @Test fun unrecognizedDateStillHasStableIdentity() {
        val bytes = "Название\nТекст".toByteArray()
        assertEquals(parser.parse(bytes, "a.txt", 100).entries.single().id, parser.parse(bytes, "a.txt", 200).entries.single().id)
    }
    @Test fun unknownFormatWarnsWithoutDiscardingContent() {
        val result = parse("Название\nТекст\n\nЕщё абзац")
        assertTrue(result.warnings.isNotEmpty())
        assertEquals("Текст\n\nЕщё абзац", result.entries.single().body)
    }
    @Test fun corruptBkpHasActionableMessage() {
        val error = runCatching { parser.parse("SQLite format 3".toByteArray(), "test.bkp", 0L) }.exceptionOrNull()
        assertEquals(MyDiaryParser.BKP_MESSAGE, error?.message)
    }
    @Test fun zipBkpWithTextCanBeReadWithoutExtraction() {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("../../export.txt"))
            zip.write("День\n02.12.2026\nТекст".toByteArray()); zip.closeEntry()
        }
        assertEquals("День", parser.parse(output.toByteArray(), "backup.bkp", 0L, zone).entries.single().title)
    }
    @Test fun emptyAndBinaryFilesAreRejected() {
        assertTrue(runCatching { parse("") }.isFailure)
        assertTrue(runCatching { parse("bad\u0000data") }.isFailure)
    }
    @Test fun invalidDateDoesNotSilentlyNormalize() {
        assertTrue(parse("День\n31.02.2026\nТекст").warnings.isNotEmpty())
    }
}
