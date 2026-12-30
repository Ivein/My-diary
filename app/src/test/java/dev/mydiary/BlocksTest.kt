package dev.mydiary

import dev.mydiary.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class BlocksTest {
    private val page = Entry("a", "", "Первый\n🌙", 1L, blocks = listOf(
        Block(BlockKind.TEXT, "два|\nтри", marks = listOf(BodyFormat(Ink.BOLD, 0, 3))),
        Block(BlockKind.PHOTO), Block(BlockKind.TASK, "Погулять", true)))
    @Test fun mediaOnlyPageIsValidAndMetadataIsLightweight() {
        for (kind in listOf(BlockKind.DRAWING, BlockKind.AUDIO)) {
            val block = Block(kind, jpeg = byteArrayOf(1,2,3))
            val entry = page.copy(body = "", blocks = listOf(block))
            assertTrue(entry.hasContent)
            val (_, blocks) = BlockLayout.decode(BlockLayout.flatten(entry), BlockLayout.encode(entry))
            assertEquals(block.copy(jpeg = null), blocks.single())
        }
    }
    @Test fun roundTrip() {
        val (first, blocks) = BlockLayout.decode(BlockLayout.flatten(page), BlockLayout.encode(page))
        assertEquals(page.body, first)
        assertEquals(page.blocks, blocks)
        assertEquals("старый текст", BlockLayout.decode("старый текст", "").first)
        assertTrue(page.preview.contains("☑ Погулять"))
        assertTrue(page.copy(body = "", blocks = listOf(page.blocks[1])).hasContent)
    }
    @Test fun pageStyleCoversEveryBlock() {
        val bold = page.restyle(page.pageStyle, toggle = Ink.BOLD)
        assertTrue(bold.wholeActive(Ink.BOLD))
        assertEquals(1, bold.blocks.last().marks.size)
        assertFalse(bold.restyle(bold.pageStyle, toggle = Ink.BOLD).wholeActive(Ink.BOLD))
    }
    @Test fun typingGroupsAndNewEditsClearRedo() {
        val h = EditHistory()
        h.record(page, "body", 0)
        h.record(page.copy(body = "1"), "body", 25)
        val last = page.copy(body = "12")
        assertEquals(page, h.undo(last))
        assertFalse(h.canUndo)
        assertEquals(last, h.redo(page))
        h.undo(last)
        h.record(page)
        assertFalse(h.canRedo)
    }
}
