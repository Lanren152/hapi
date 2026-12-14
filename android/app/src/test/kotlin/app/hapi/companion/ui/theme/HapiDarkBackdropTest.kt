package app.hapi.companion.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 深色背景发脏回归（2026-12-14）。
 *
 * 18:50 的晚霞红按 40% 混进深墨绿底色，补色中和成灰褐泥渍；超大主光半径
 * 与 3% 颗粒再把它摊成整屏灰雾。这里钉住四条：深色天色表只走冷色、深色
 * 主光不再被彩度提亮、颗粒压回 1.5%、主光半径收到 0.58。
 */
class HapiDarkBackdropTest {

    private val backdrop = hapiThemeTokens(HapiPalette.GRAPHITE, dark = true).backdrop

    @Test
    fun `dark graphite backdrop keeps the dirty filters off`() {
        assertEquals(0f, backdrop.daySkyAlphaLift, 0f)
        assertEquals(0.28f, backdrop.daySkyMix, 0.001f)
        assertTrue("grain ${backdrop.grainAlpha}", backdrop.grainAlpha <= 0.02f)
        val main = backdrop.lights.first()
        assertTrue("main radius ${main.radius}", main.radius <= 0.6f)
    }

    @Test
    fun `dark sky at sunset is cool instead of coral`() {
        val sunset = hapiDaySkyTint(18.8f, dark = true)
        assertTrue("red ${sunset.red} vs blue ${sunset.blue}", sunset.blue > sunset.red)
        assertTrue(hapiSkyColorfulness(sunset) < 0.4f)
        val morning = hapiDaySkyTint(8f, dark = true)
        assertTrue("morning blue ${morning.blue} vs red ${morning.red}", morning.blue > morning.red)
    }

    @Test
    fun `dark sky never crosses into green-red mud hues`() {
        // 全天扫一遍：要么是低彩度近白（正午/午后），要么偏冷（红不超过蓝）。
        var hour = 0f
        while (hour < 24f) {
            val c = hapiDaySkyTint(hour, dark = true)
            val warm = c.red - c.blue
            assertTrue(
                "hour $hour colorfulness ${hapiSkyColorfulness(c)} warm $warm",
                hapiSkyColorfulness(c) < 0.1f || warm <= 0.02f,
            )
            hour += 0.25f
        }
    }
}
