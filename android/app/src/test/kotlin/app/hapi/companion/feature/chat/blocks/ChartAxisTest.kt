package app.hapi.companion.feature.chat.blocks

import org.junit.Assert.assertEquals
import org.junit.Test

class ChartAxisTest {

    @Test
    fun `large spans use ten-thousands instead of raw integers`() {
        val span = 41_000_000.0
        assertEquals("4100万", formatAxisValue(41_000_000.0, span))
        assertEquals("1367万", formatAxisValue(13_666_667.0, span))
        assertEquals("0", formatAxisValue(0.0, span))
    }

    @Test
    fun `hundred-millions use yi`() {
        assertEquals("1.2亿", formatAxisValue(120_000_000.0, 240_000_000.0))
        assertEquals("2.4亿", formatAxisValue(240_000_000.0, 240_000_000.0))
    }

    @Test
    fun `small spans keep the old rounding`() {
        assertEquals("83", formatAxisValue(83.0, 83.0))
        assertEquals("28", formatAxisValue(27.6, 83.0))
        assertEquals("0", formatAxisValue(0.0, 83.0))
    }
}
