package dev.mydiary

import dev.mydiary.data.importer.*
import dev.mydiary.domain.model.Mood
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneOffset

class PdfMoodTest {
    private fun face(curve: Int): IntArray {
        val pixels = IntArray(10000) { 0xffffb150.toInt() }
        for (y in 0..99) for (x in 0..99) {
            val eye = y in 38..46 && (x in 25..33 || x in 67..75)
            val mouth = 70 - curve * (x - 50) * (x - 50) / 32
            if (eye || (x in 34..66 && y in mouth..mouth + 3)) pixels[y * 100 + x] = 0xff000000.toInt()
        }
        return pixels
    }

    @Test fun mouthSeparatesNeutralSmileAndSad() {
        assertEquals(Mood.NEUTRAL, pdfMood(face(0), 100, 100))
        assertEquals(Mood.SMILE, pdfMood(face(1), 100, 100))
        assertEquals(Mood.SAD, pdfMood(face(-1), 100, 100))
        assertNull(pdfMood(IntArray(10000) { 0xffffb150.toInt() }, 100, 100))
    }

    @Test fun pinkFaceNeedsThreeHearts() {
        val pixels = face(1)
        for (i in pixels.indices) if (pixels[i] != 0xff000000.toInt()) pixels[i] = 0xfff1acc0.toInt()
        assertNull(pdfMood(pixels, 100, 100))
        for ((x, y) in listOf(70 to 12, 12 to 50, 76 to 73)) {
            for (dy in 0..8) for (dx in 0..8) pixels[(y + dy)*100 + x + dx] = 0xfff5526f.toInt()
        }
        assertEquals(Mood.AFFECTION, pdfMood(pixels, 100, 100))
        assertEquals(Mood.AFFECTION, Mood.fromStored(Mood.AFFECTION.name))
    }

    @Test fun continuationDoesNotChangeMoodAndNextPageDoesNotInheritIt() {
        fun header(day: Int) = listOf(PdfLine("$day Dec 2026",72f,22f,120f,595f),
            PdfLine("Test",128f,16f,120f,595f))
        val pdf = MyDiaryPdf(ZoneOffset.UTC)
        pdf.page(header(17), badge = Mood.NEUTRAL)
        pdf.page(listOf(PdfLine("More", 50f,10f,120f,595f)), badge = Mood.ANGRY)
        pdf.page(header(16))
        pdf.page(header(15), badge = Mood.SMILE)
        assertEquals(listOf(Mood.NEUTRAL, Mood.CALM, Mood.SMILE), pdf.result().entries.map { it.mood })
    }
}
