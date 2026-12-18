package app.hapi.companion.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 昼夜光轨（2026-12-13）：位置只跟本地时间走，颜色留给各家族。 */
class HapiDayLightTest {

    @Test
    fun `track follows the sun from bottom left to top right and back`() {
        val dawn = hapiDayLightPosition(6f)
        assertEquals(0.06f, dawn.x, 0.01f)
        assertEquals(0.6125f, dawn.y, 0.01f)

        val morning = hapiDayLightPosition(9.5f)
        assertEquals(0.10f, morning.x, 0.01f)
        assertEquals(0.28f, morning.y, 0.01f)

        val afternoon = hapiDayLightPosition(14.5f)
        assertEquals(0.445f, afternoon.x, 0.01f)
        assertEquals(0.135f, afternoon.y, 0.01f)

        val evening = hapiDayLightPosition(18f)
        assertEquals(0.795f, evening.x, 0.01f)
        assertEquals(0.345f, evening.y, 0.01f)

        val night = hapiDayLightPosition(22f)
        assertEquals(0.88f, night.x, 0.01f)
        assertEquals(0.84f, night.y, 0.01f)
    }

    @Test
    fun `small hours wrap to the tail of the track`() {
        val twoAm = hapiDayLightPosition(2f)
        val twentySix = hapiDayLightPosition(26f)
        assertEquals(twoAm.x, twentySix.x, 0.0001f)
        assertEquals(twoAm.y, twentySix.y, 0.0001f)
        assertEquals(0.40f, twoAm.x, 0.01f)
        assertEquals(0.865f, twoAm.y, 0.01f)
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
        assertColor(0xFF96AED2, hapiDaySkyTint(5f))
        assertColor(0xFFA9C4E4, hapiDaySkyTint(6.5f))
        assertColor(0xFFE3CBB7, hapiDaySkyTint(7.5f))
        assertColor(0xFFFFE5BA, hapiDaySkyTint(9f))
        assertColor(0xFFFFFFFF, hapiDaySkyTint(12f))
        assertColor(0xFFFFC79A, hapiDaySkyTint(17.5f))
        assertColor(0xFFF6A092, hapiDaySkyTint(19f))
        assertColor(0xFFBDA8CE, hapiDaySkyTint(20.5f))
        assertColor(0xFF99A6CC, hapiDaySkyTint(22f))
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
        // 彩度计算（2026-12-14）：正午彩度 0，日落晚霞彩度最高，黄昏落回 0.25 以内。
        assertEquals(0f, hapiSkyColorfulness(hapiDaySkyTint(12f)), 0.001f)
        assertTrue(hapiSkyColorfulness(hapiDaySkyTint(19f)) > 0.35f)
        assertTrue(hapiSkyColorfulness(hapiDaySkyTint(20.5f)) < 0.25f)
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
        // 流星（V3 独立层）：14–22 秒一颗、首颗 2.5–4.5 秒，头尾都在屏内，透明度有界，时间轴回绕后一致。
        assertNull(hapiMeteorAt(0f))
        assertNull(hapiMeteorAt(-3f))
        var seen = 0
        var sampleT: Float? = null
        var t = 0f
        while (t < METEOR_LOOP_SECONDS) {
            val frame = hapiMeteorAt(t)
            if (frame != null) {
                seen++
                if (sampleT == null && frame.alpha > 0.2f) sampleT = t
                assertTrue("alpha at $t", frame.alpha in 0f..1f)
                assertTrue("head x at $t", frame.headX in -0.1f..1.1f)
                assertTrue("head y at $t", frame.headY in -0.1f..1.1f)
                assertTrue("tail x at $t", frame.tailX in -0.1f..1.1f)
                assertTrue("tail y at $t", frame.tailY in -0.1f..1.1f)
            }
            t += 0.05f
        }
        // 1800 秒 / 平均 18 秒 ≈ 100 颗，每颗约 1.07 秒（~21 个采样点）→ 约 1700–2600。
        assertTrue("流星出现次数 $seen", seen in 1500..2800)
        // 跨周期回绕按浮点容差比对：sampleT + 1800f 取模会带一点单精度尾数误差。
        val probeT = requireNotNull(sampleT) { "expected at least one meteor sample" }
        val first = hapiMeteorAt(probeT)
        val wrapped = hapiMeteorAt(probeT + METEOR_LOOP_SECONDS)
        assertNotNull(first)
        assertNotNull(wrapped)
        assertEquals(first!!.tailX, wrapped!!.tailX, 0.001f)
        assertEquals(first.tailY, wrapped.tailY, 0.001f)
        assertEquals(first.headX, wrapped.headX, 0.001f)
        assertEquals(first.headY, wrapped.headY, 0.001f)
        assertEquals(first.alpha, wrapped.alpha, 0.001f)
    }

    @Test
    fun `big dipper keeps seven primary stars plus alcor and rotates over 24 hours`() {
        val ninePm = bigDipperStarsAt(21f)
        val threeAm = bigDipperStarsAt(27f)
        assertEquals(8, ninePm.size)
        assertEquals(7, ninePm.count { !it.isAlcor })
        assertEquals(1, ninePm.count { it.isAlcor })
        ninePm.forEach { star ->
            assertTrue("dipper x in bounds: ${star.x}", star.x in 0.45f..0.98f)
            assertTrue("dipper y in upper sky: ${star.y}", star.y in 0.05f..0.42f)
        }
        // 6 小时旋转 90° 后坐标发生明显周日视运动位移，且 24 小时后回到原位。
        assertTrue(kotlin.math.abs(ninePm.first().x - threeAm.first().x) > 0.02f)
        val nextDay = bigDipperStarsAt(45f)
        assertEquals(ninePm.first().x, nextDay.first().x, 0.0001f)
        assertEquals(ninePm.first().y, nextDay.first().y, 0.0001f)
    }

    @Test
    fun `big dipper lines breathe on cycle peaks and stay subtle at rest`() {
        assertEquals(0f, bigDipperLineAlpha(10f, 0f), 0.0001f)
        val rest = bigDipperLineAlpha(12f, 0.78f)
        val peak = bigDipperLineAlpha(1.6f, 0.78f)
        val nextCyclePeak = bigDipperLineAlpha(37.6f, 0.78f)
        assertTrue("rest alpha $rest should stay subtle", rest in 0.01f..0.04f)
        assertTrue("peak alpha $peak should brighten above rest", peak > rest * 3f)
        assertEquals(peak, nextCyclePeak, 0.001f)
    }

    @Test
    fun `sun elevation shadow scale tightens at noon and lengthens at dawn and dusk`() {
        val noon = hapiLightAt(12.5f)
        val morning = hapiLightAt(7.5f)
        val dusk = hapiLightAt(18.5f)
        assertEquals(0.78f, noon.shadowScale, 0.01f)
        assertTrue("morning shadow ${morning.shadowScale} > noon", morning.shadowScale > noon.shadowScale + 0.3f)
        assertTrue("dusk shadow ${dusk.shadowScale} > noon", dusk.shadowScale > noon.shadowScale + 0.3f)
    }
}
