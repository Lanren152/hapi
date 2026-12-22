package app.hapi.companion.feature.chat.blocks

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoPlayerLogicTest {

    @Test
    fun formatVideoClockPadsMinutesAndSeconds() {
        assertEquals("00:00", formatVideoClock(0L))
        assertEquals("00:00", formatVideoClock(-500L))
        assertEquals("00:09", formatVideoClock(9_900L))
        assertEquals("01:12", formatVideoClock(72_000L))
        assertEquals("12:34", formatVideoClock(754_000L))
    }

    @Test
    fun formatVideoClockHandlesHours() {
        assertEquals("1:00:00", formatVideoClock(3_600_000L))
        assertEquals("1:05:09", formatVideoClock(3_909_000L))
    }

    @Test
    fun computeVideoSeekTargetClampsToBounds() {
        assertEquals(0L, computeVideoSeekTargetMs(currentMs = 4_000L, deltaMs = -10_000L, durationMs = 60_000L))
        assertEquals(15_000L, computeVideoSeekTargetMs(currentMs = 25_000L, deltaMs = -10_000L, durationMs = 60_000L))
        assertEquals(60_000L, computeVideoSeekTargetMs(currentMs = 55_000L, deltaMs = 10_000L, durationMs = 60_000L))
        assertEquals(0L, computeVideoSeekTargetMs(currentMs = 0L, deltaMs = 10_000L, durationMs = 0L))
    }
}
