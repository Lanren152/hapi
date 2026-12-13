package app.hapi.companion.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    private fun assertColor(hex: Long, actual: Color) {
        assertEquals("red", ((hex shr 16) and 0xFF).toFloat() / 255f, actual.red, 0.02f)
        assertEquals("green", ((hex shr 8) and 0xFF).toFloat() / 255f, actual.green, 0.02f)
        assertEquals("blue", (hex and 0xFF).toFloat() / 255f, actual.blue, 0.02f)
    }

    @Test
    fun `sky tint walks blue to gold to white and back through dusk`() {
        // 一天的天色（2026-12-13）：夜蓝 → 晨蓝 → 日出橙 → 金白 → 正午白 →
        // 暖白 → 暖黄 → 日落橙红 → 黄昏紫 → 夜蓝。
        assertColor(0xFF8FA6CC, hapiDaySkyTint(5f))
        assertColor(0xFFA9C4E4, hapiDaySkyTint(6.5f))
        assertColor(0xFFFFCFA1, hapiDaySkyTint(7.5f))
        assertColor(0xFFFFF0D2, hapiDaySkyTint(9f))
        assertColor(0xFFFFFFFF, hapiDaySkyTint(12f))
        assertColor(0xFFFFDFAE, hapiDaySkyTint(17.5f))
        assertColor(0xFFFFB58C, hapiDaySkyTint(19f))
        assertColor(0xFFCDB0D2, hapiDaySkyTint(20.5f))
        assertColor(0xFF9AAFD4, hapiDaySkyTint(22f))
    }

    @Test
    fun `sky tint wraps past midnight`() {
        val beforeDawn = hapiDaySkyTint(2.5f)
        val sameAsTomorrow = hapiDaySkyTint(26.5f)
        assertEquals(sameAsTomorrow.red, beforeDawn.red, 0.001f)
        assertEquals(sameAsTomorrow.green, beforeDawn.green, 0.001f)
        assertEquals(sameAsTomorrow.blue, beforeDawn.blue, 0.001f)
    }

    @Test
    fun `noon is colorless and dusk carries the most color`() {
        // 深色季按彩度补亮度（2026-12-13）：正午彩度 0，深色模式中午保持
        // 月光白；日落橙红彩度最高，补得最多，仍守在 +30% 上限内。
        assertEquals(0f, hapiSkyColorfulness(hapiDaySkyTint(12f)), 0.001f)
        assertTrue(hapiSkyColorfulness(hapiDaySkyTint(19f)) > 0.4f)
        assertTrue(hapiSkyColorfulness(hapiDaySkyTint(20.5f)) < 0.2f)
        var hour = 0f
        while (hour < 24f) {
            val colorfulness = hapiSkyColorfulness(hapiDaySkyTint(hour))
            assertTrue("colorfulness at $hour", colorfulness in 0f..1f)
            hour += 0.25f
        }
    }

    @Test
    fun `stars only show in the real night hours`() {
        // 星光跟钟点走（2026-12-13）：正午和白天没有，夜里才有，
        // 傍晚 19:30 淡入、21 点全亮，凌晨 5:30 前退完。
        assertEquals(0f, hapiStarVisibility(12f), 0.001f)
        assertEquals(0f, hapiStarVisibility(19f), 0.001f)
        assertEquals(0f, hapiStarVisibility(5.5f), 0.001f)
        assertEquals(0.5f, hapiStarVisibility(20.25f), 0.001f)
        assertEquals(1f, hapiStarVisibility(21f), 0.001f)
        assertEquals(1f, hapiStarVisibility(2f), 0.001f)
        assertEquals(0.5f, hapiStarVisibility(4.75f), 0.001f)
        assertEquals(1f, hapiStarVisibility(26.5f), 0.001f)
    }

    @Test
    fun `meteors cross the sky on their own schedule`() {
        // 流星（2026-12-13 曹大人要；2026-12-14 V2 §P0.6 放宽节奏）：
        // 30–45 秒一颗、首颗 6–10 秒，头尾都在屏内，透明度有界，时间轴回绕后一致。
        assertNull(hapiMeteorAt(0f))
        assertNull(hapiMeteorAt(-3f))
        var seen = 0
        var t = 0f
        while (t < METEOR_LOOP_SECONDS) {
            val frame = hapiMeteorAt(t)
            if (frame != null) {
                seen++
                assertTrue("alpha at $t", frame.alpha in 0f..1f)
                assertTrue("head x at $t", frame.headX in -0.1f..1.1f)
                assertTrue("head y at $t", frame.headY in -0.1f..1.1f)
                assertTrue("tail x at $t", frame.tailX in -0.1f..1.1f)
                assertTrue("tail y at $t", frame.tailY in -0.1f..1.1f)
            }
            t += 0.05f
        }
        // 1800 秒 / 平均 37.5 秒 ≈ 48 颗，每颗约 1 秒（20 个采样点）→ 约 900–1100。
        assertTrue("流星出现次数 $seen", seen in 600..1700)
        assertEquals(hapiMeteorAt(10.5f), hapiMeteorAt(10.5f + METEOR_LOOP_SECONDS))
    }
}
