package app.hapi.companion.feature.chat.composer

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CursorDragGuardTest {

    @Test
    fun `dragging with unchanged text rejects selection change`() {
        assertFalse(shouldAcceptCursorSelection(dragging = true, previousText = "abc", nextText = "abc"))
    }

    @Test
    fun `dragging still accepts real text changes`() {
        assertTrue(shouldAcceptCursorSelection(dragging = true, previousText = "abc", nextText = "abcd"))
    }

    @Test
    fun `tap positioning is accepted when not dragging`() {
        assertTrue(shouldAcceptCursorSelection(dragging = false, previousText = "abc", nextText = "abc"))
    }

    @Test
    fun `accessibility selection passes when no raw pointer drag is active`() {
        val guard = CursorDragGuardState()
        val previous = TextFieldValue("abc", TextRange(1))
        val accessibilitySelection = TextFieldValue("abc", TextRange(2))
        assertEquals(accessibilitySelection, guard.filter(previous, accessibilitySelection))
    }

    @Test
    fun `raw pointer drag rejects selection only change`() {
        val guard = CursorDragGuardState()
        guard.dragging = true
        val previous = TextFieldValue("abc", TextRange(1))
        val pointerSelection = TextFieldValue("abc", TextRange(2))
        assertEquals(previous, guard.filter(previous, pointerSelection))
    }
}
