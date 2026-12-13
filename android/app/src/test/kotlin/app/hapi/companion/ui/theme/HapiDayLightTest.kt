package app.hapi.companion.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 昼夜光轨（2026-12-13）：位置只跟本地时间走，颜色留给各家族。 */
class HapiDayLightTest {

    @Test
    fun `track follows the sun from bottom left to top right and back`() {
        val dawn = hapiDayLightPosition(6f)
        assertEquals(0.18f, dawn.x, 0.01f)
        assertEquals(0.92f, dawn.y, 0.01f)

        val morning = hapiDayLightPosition(9.5f)
        assertEquals(0.22f, morning.x, 0.01f)
        assertEquals(0.10f, morning.y, 0.01f)

        val afternoon = hapiDayLightPosition(14.5f)
        assertEquals(0.80f, afternoon.x, 0.01f)
        assertEquals(0.12f, afternoon.y, 0.01f)

        val evening = hapiDayLightPosition(18f)
        assertEquals(0.86f, evening.x, 0.01f)
        assertEquals(0.62f, evening.y, 0.01f)

        val night = hapiDayLightPosition(22f)
        assertEquals(0.80f, night.x, 0.01f)
        assertEquals(0.90f, night.y, 0.01f)
    }

    @Test
    fun `small hours wrap to the tail of the track`() {
        val twoAm = hapiDayLightPosition(2f)
        val twentySix = hapiDayLightPosition(26f)
        assertEquals(twoAm.x, twentySix.x, 0.0001f)
        assertEquals(twoAm.y, twentySix.y, 0.0001f)
        assertEquals(0.20f, twoAm.x, 0.01f)
        assertEquals(0.95f, twoAm.y, 0.01f)
    }

    @Test
    fun `positions stay inside the screen at every hour`() {
        var hour = 0f
        while (hour < 24f) {
            val p = hapiDayLightPosition(hour)
            assertTrue("x at $hour", p.x in 0f..1f)
            assertTrue("y at $hour", p.y in 0f..1f)
            hour += 0.25f
        }
    }

    @Test
    fun `evening warmth peaks at eight in the evening`() {
        assertEquals(0f, hapiEveningWarmth(12f), 0.001f)
        assertEquals(0f, hapiEveningWarmth(17f), 0.001f)
        assertEquals(1f, hapiEveningWarmth(20f), 0.001f)
        assertEquals(0f, hapiEveningWarmth(23f), 0.001f)
        val rising = hapiEveningWarmth(18.5f)
        assertTrue(rising in 0.4f..0.6f)
    }

    @Test
    fun `local day hours carry minutes and wrap at midnight`() {
        val zone = java.time.ZoneId.of("Asia/Shanghai")
        val nineThirty = java.time.ZonedDateTime.of(2026, 12, 13, 9, 30, 0, 0, zone)
        assertEquals(9.5f, localDayHours(nineThirty.toInstant().toEpochMilli(), zone), 0.001f)

        val midnight = java.time.ZonedDateTime.of(2026, 12, 14, 0, 0, 0, 0, zone)
        assertEquals(0f, localDayHours(midnight.toInstant().toEpochMilli(), zone), 0.001f)
    }
}
