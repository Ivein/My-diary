package dev.mydiary

import dev.mydiary.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class TagsTest {
    @Test fun parsesSeparatorsHashtagsAndDuplicates() {
        assertEquals(listOf("работа", "семья", "поездка", "день", "отдых"), Tags.parse("#Работа, семья, РАБОТА; #поездка\n#день #отдых"))
    }
    @Test fun canonicalUnicodeWhitespaceAndRoundTrip() {
        val tags = Tags.normalize(listOf(" #ＷＯＲＫ ", "семейный   отдых", "", "WORK"))
        assertEquals(listOf("work", "семейный отдых"), tags)
        assertEquals(tags, Tags.decode(Tags.encode(tags)))
        assertEquals(emptyList<String>(), Tags.decode(""))
    }
    @Test fun tagCountAndLengthAreBounded() {
        val result = Tags.normalize((1..30).map { "$it".repeat(50) })
        assertEquals(Tags.MAX_COUNT, result.size)
        assertTrue(result.all { it.length <= Tags.MAX_LENGTH })
    }
    @Test fun diaryMoodsAreAvailable() {
        assertEquals(listOf("😎", "🙂", "😆", "😔", "😢", "😭", "😠", "😌", "😐", "🥰"), Mood.entries.map { it.emoji })
        assertEquals(Mood.SMILE, Mood.fromStored("JOY"))
        assertEquals(Mood.SMILE, Mood.fromStored("LOVE"))
        assertEquals(Mood.CALM, Mood.fromStored("TIRED"))
        assertEquals(Mood.CALM, Mood.fromStored("THOUGHTFUL"))
    }
}
