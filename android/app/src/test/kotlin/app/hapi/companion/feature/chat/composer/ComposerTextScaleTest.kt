package app.hapi.companion.feature.chat.composer

import kotlin.test.Test
import kotlin.test.assertEquals

class ComposerTextScaleTest {
    @Test
    fun `font shrinks near the six line limit`() {
        assertEquals(0, nextComposerFontStep(1, 0))
        assertEquals(0, nextComposerFontStep(4, 0))
        assertEquals(1, nextComposerFontStep(5, 0))
        assertEquals(2, nextComposerFontStep(6, 1))
    }

    @Test
    fun `font uses hysteresis instead of oscillating`() {
        assertEquals(2, nextComposerFontStep(5, 2))
        assertEquals(1, nextComposerFontStep(4, 2))
        assertEquals(1, nextComposerFontStep(4, 1))
        assertEquals(0, nextComposerFontStep(3, 1))
    }

    @Test
    fun `invalid steps are clamped`() {
        assertEquals(1, nextComposerFontStep(5, -1))
        assertEquals(2, nextComposerFontStep(5, 99))
    }
}
