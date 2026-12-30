package dev.mydiary

import dev.mydiary.domain.model.*
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class DecorationTest {
    @Test fun overlappingRangesMatchPerCharacterFormatting() {
        val random = Random(155)
        repeat(100) {
            val marks = List(random.nextInt(50)) {
                val start = random.nextInt(64)
                BodyFormat(listOf(Ink.BOLD, Ink.UNDERLINE, Ink.STRIKE).random(random), start, random.nextInt(start + 1, 65))
            }
            val result = Array(64) { false to false }
            forEachDecoration(marks) { start, end, underline, strike ->
                assertTrue(start < end)
                for (i in start until end) {
                    assertEquals(false to false, result[i])
                    result[i] = underline to strike
                }
            }
            result.forEachIndexed { i, actual ->
                val active = marks.filter { i in it.start until it.end }.map { it.ink }
                assertEquals((Ink.UNDERLINE in active) to (Ink.STRIKE in active), actual)
            }
        }
    }
}
