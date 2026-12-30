package dev.mydiary

import dev.mydiary.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class PageStickerTest {
    @Test fun legacyDecorationsMoveOnlyOnce() {
        val old = PageStyle.decode("SERIF|CENTER|1||mono_daisy")
        assertNull(old.sticker)
        assertEquals(PageFont.SERIF, old.font)
        assertEquals(listOf(PageSticker("mono_daisy")), old.decorations)
        assertEquals(old, PageStyle.decode(old.encode()))
        for (cat in moodCats) {
            val style = PageStyle.decode("DEFAULT|LEFT|0||$cat")
            assertEquals(cat, style.sticker)
            assertTrue(style.decorations.isEmpty())
        }
    }

    @Test fun preservePositionSizeAndMood() {
        val items = listOf(PageSticker("rose", 0f, 3, 56), PageSticker("rose", .85f, 20, 124, "photo-id"))
        val style = PageStyle(sticker = "cool", decorations = items)
        assertEquals(style, PageStyle.decode(style.encode()))
        val e = Entry("a", "", "", 10, pageStyle = style)
        assertTrue(e.hasContent)
        assertFalse(e.copy(pageStyle = style.copy(decorations = emptyList())).hasContent)
    }

    @Test fun invalidCoordinatesDoNotAffectOtherStickers() {
        val style = PageStyle.decode("DEFAULT|LEFT|0||smile|rose,NaN,1,84,body;rose,1,-5,84,body;moon,0.9,32,84,body")
        assertEquals("smile", style.sticker)
        assertEquals(listOf(PageSticker("moon")), style.decorations)
    }
}
