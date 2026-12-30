package dev.mydiary

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import dev.mydiary.domain.model.*
import dev.mydiary.presentation.ui.components.*
import org.junit.Assert.*
import org.junit.Test

class BodyEditorTest {
    private fun editor(body: String) = BodyEditor(Entry("test", "", body, 0)) { _, _ -> }

    @Test fun wholePageAndSelectionHaveIndependentScopes() {
        val e = editor("первая строка\nвторая строка")
        e.edit(e.value.copy(selection = TextRange(0, 6)))
        e.toggle(Ink.ITALIC)
        e.toggleWhole(Ink.BOLD)
        assertTrue(e.wholeActive(Ink.BOLD))
        assertFalse(e.wholeActive(Ink.ITALIC))
        assertTrue(BodyFormat(Ink.ITALIC, 0, 6) in e.marks)
        assertTrue(BodyFormat(Ink.BOLD, 0, e.value.text.length) in e.marks)
        e.toggle(Ink.BOLD)
        assertFalse(e.wholeActive(Ink.BOLD))
        assertTrue(BodyFormat(Ink.BOLD, 6, e.value.text.length) in e.marks)
    }

    @Test fun formattingFollowsSelectionAndRepeatedLetters() {
        val e = editor("аааа")
        e.edit(e.value.copy(selection = TextRange(1, 3)))
        e.toggle(Ink.BOLD)
        e.edit(e.value.copy(selection = TextRange(2)))
        e.toggle(Ink.ITALIC)
        e.edit(TextFieldValue("ааааа", TextRange(3)))
        assertEquals(listOf(BodyFormat(Ink.BOLD, 1, 4), BodyFormat(Ink.ITALIC, 2, 3)), e.marks)
        e.edit(e.value.copy(selection = TextRange(1, 4)))
        e.edit(TextFieldValue("аа", TextRange(1)))
        assertTrue(e.marks.isEmpty())
    }

    @Test fun everyListSupportsMultilineContinueExitAndToggle() {
        ListMarker.entries.forEach { marker ->
            val e = editor("раз\nдва")
            e.edit(e.value.copy(selection = TextRange(0, e.value.text.length)))
            e.list(marker)
            val expected = marker.prefix(1) + "раз\n" + marker.prefix(2) + "два"
            assertEquals(expected, e.value.text)
            e.edit(TextFieldValue(expected + "\n", TextRange(expected.length + 1)))
            assertEquals(expected + "\n" + marker.prefix(3), e.value.text)
            e.edit(TextFieldValue(e.value.text + "\n", TextRange(e.value.text.length + 1)))
            assertEquals(expected + "\n", e.value.text)
            e.edit(e.value.copy(selection = TextRange(0, expected.length)))
            e.list(marker)
            assertEquals("раз\nдва\n", e.value.text)
        }
    }

    @Test fun numberingContinuesWhenSplittingInTheMiddle() {
        val e = editor("1. аб\n2. в")
        e.edit(e.value.copy(selection = TextRange(4)))
        e.edit(TextFieldValue("1. а\nб\n2. в", TextRange(5)))
        assertEquals("1. а\n2. б\n3. в", e.value.text)
        assertEquals(TextRange(8), e.value.selection)
    }
}
