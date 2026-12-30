package dev.mydiary

import dev.mydiary.domain.model.Mood
import dev.mydiary.domain.model.PageTemplate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageTest {
    @Test fun localizedLabelsAreNotFrozenWhenTheLanguageChanges() {
        val original = Locale.getDefault()
        try {
            val mood = Mood.fromStored("SMILE")
            Locale.setDefault(Locale.US)
            assertEquals("Smiling", mood.label)
            assertEquals("What stood out today?", PageTemplate.DAY.questions.first())
            Locale.setDefault(Locale.forLanguageTag("ru-RU"))
            assertEquals("Улыбающийся", mood.label)
            assertEquals("Что запомнилось сегодня?", PageTemplate.DAY.questions.first())
            assertEquals("SMILE", mood.name)
        } finally {
            Locale.setDefault(original)
        }
    }
}
