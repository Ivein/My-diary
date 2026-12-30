package dev.mydiary

import dev.mydiary.data.local.*
import dev.mydiary.presentation.ui.components.*
import dev.mydiary.presentation.ui.screens.extendPath
import java.time.DayOfWeek
import org.junit.Assert.*
import org.junit.Test

class AccessTest {
    @Test fun weekends() {
        assertEquals(listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
            DayOfWeek.values().filter { DEFAULT_WEEKEND.isWeekend(it) })
        assertTrue(1.isWeekend(DayOfWeek.MONDAY))
        assertFalse(1.isWeekend(DayOfWeek.SUNDAY))
    }

    @Test fun paths() {
        assertEquals("012", extendPath("0", 2))
        assertEquals("048", extendPath("0", 8))
        assertEquals("047", extendPath("047", 0))
        assertEquals("07", extendPath("0", 7))
        assertFalse(PatternLock.valid("016"))
        assertFalse(PatternLock.valid("0117"))
        assertTrue(PatternLock.valid("01478"))
    }

    @Test fun delays() {
        assertEquals(0L, lockDuration(4))
        assertEquals(30_000L, lockDuration(5))
        assertEquals(60_000L, lockDuration(6))
        assertEquals(600_000L, lockDuration(100))
    }
}
