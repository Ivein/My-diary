package dev.mydiary

import dev.mydiary.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class EditorToolsTest {
    private val page = Entry("1", "", "чай и кофе", 0L, formatting = listOf(BodyFormat(Ink.MINT, 0, 10)))
    private val photo = Block(BlockKind.PHOTO, jpeg = byteArrayOf(1))

    @Test fun splitPhotoKeepsMarks() {
        val result = page.insertPhoto(photo, "", 4)
        assertEquals("чай ", result.body)
        assertEquals(4, result.formatting.single().end)
        assertEquals(photo, result.blocks.first())
        assertEquals("и кофе", result.blocks.last().text)
        assertEquals(BodyFormat(Ink.MINT, 0, 6), result.blocks.last().marks.single())
    }
    @Test fun quoteAndDividerRoundTrip() {
        val quote = Block(BlockKind.QUOTE, "Привет", marks = listOf(BodyFormat(Ink.SKY, 1, 6)))
        val result = page.copy(blocks = listOf(quote, Block(BlockKind.DIVIDER))).insertPhoto(photo, quote.id, 2)
        assertEquals("ивет", result.blocks[2].text)
        assertEquals(BlockKind.QUOTE, result.blocks[2].kind)
        val clean = result.copy(blocks = result.blocks.map { it.copy(jpeg = null) })
        assertEquals(clean.body to clean.blocks, BlockLayout.decode(BlockLayout.flatten(clean), BlockLayout.encode(clean)))
    }
    @Test fun templateReorderAndUndo() {
        val next = page.withTemplate(PageTemplate.DAY)
        assertEquals(page.body, next.body)
        val swapped = next.reordered(next.movableBlocks().reversed())
        assertEquals(page.body, swapped.blocks.last().text)
        assertEquals(page.formatting, swapped.blocks.last().marks)
        val history = EditHistory()
        history.record(next)
        assertEquals(next, history.undo(swapped))
    }
    @Test fun wordsExcludeMediaAndDivider() {
        assertEquals(3, page.copy(blocks = listOf(photo, Block(BlockKind.DIVIDER))).wordCount())
        assertEquals(2, page.copy(body = "Санкт-Петербург, 2026!").wordCount())
    }
}
