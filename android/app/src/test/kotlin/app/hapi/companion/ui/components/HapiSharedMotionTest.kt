package app.hapi.companion.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HapiSharedMotionTest {

    @Test
    fun `press scale only applies to enabled buttons while motion is allowed`() {
        // V2 §P0.3（2026-12-14）：小控件 0.97、大控件 0.985，按压覆膜 8%。
        assertEquals(HAPI_PRESS_SCALE, hapiPressScaleTarget(pressed = true, enabled = true, motionEnabled = true))
        assertEquals(0.97f, HAPI_PRESS_SCALE)
        assertEquals(1f, hapiPressScaleTarget(pressed = false, enabled = true, motionEnabled = true))
        assertEquals(1f, hapiPressScaleTarget(pressed = true, enabled = false, motionEnabled = true))
        assertEquals(1f, hapiPressScaleTarget(pressed = true, enabled = true, motionEnabled = false))
        // 图片这类大面积目标用轻按压：0.985，缩太多会晃眼。
        assertEquals(
            0.985f,
            hapiPressScaleTarget(pressed = true, enabled = true, motionEnabled = true, scale = HAPI_PRESS_SCALE_LARGE),
        )
        assertEquals(0.08f, HAPI_PRESS_GLOW_ALPHA)
    }

    @Test
    fun `dropdown items use sixty millisecond stagger unless reduced motion is on`() {
        assertEquals(0, dropdownStaggerDelayMillis(0, reducedMotion = true))
        assertEquals(0, dropdownStaggerDelayMillis(3, reducedMotion = true))
        assertEquals(0, dropdownStaggerDelayMillis(0, reducedMotion = false))
        assertEquals(60, dropdownStaggerDelayMillis(1, reducedMotion = false))
        assertEquals(180, dropdownStaggerDelayMillis(3, reducedMotion = false))
    }

    @Test
    fun `status pill caps display at 99 plus and keeps spoken text`() {
        val capped = hapiStatusPillContent("已归档 128 个")
        assertEquals("已归档 99+ 个", capped.displayText)
        assertEquals("已归档 128 个", capped.spokenText)
        assertEquals(128L, capped.count)

        val normal = hapiStatusPillContent("3 个运行中")
        assertEquals("3 个运行中", normal.displayText)
        assertEquals(3L, normal.count)
    }

    @Test
    fun `status pill treats zero count as hidden while keeping the original text`() {
        val zero = hapiStatusPillContent("0 个运行中")
        assertEquals("0 个运行中", zero.displayText)
        assertEquals("0 个运行中", zero.spokenText)
        assertEquals(0L, zero.count)

        val label = hapiStatusPillContent("运行中")
        assertEquals("运行中", label.displayText)
        assertEquals(null, label.count)
    }

    @Test
    fun `dropdown enter progresses from first item to last`() {
        val count = 4
        assertTrue((0..count - 1).all { dropdownItemProgress(0f, it, count, entering = true) == 0f })
        assertTrue((0..count - 1).all { dropdownItemProgress(1f, it, count, entering = true) == 1f })

        val first = dropdownItemProgress(0.2f, 0, count, entering = true)
        val second = dropdownItemProgress(0.2f, 1, count, entering = true)
        assertTrue(first > second)
    }

    @Test
    fun `dropdown exit reverses from last item to first`() {
        val count = 4
        val first = dropdownItemProgress(0.8f, 0, count, entering = false)
        val last = dropdownItemProgress(0.8f, count - 1, count, entering = false)
        assertTrue(last < first)
        assertTrue((0..count - 1).all { dropdownItemProgress(0f, it, count, entering = false) == 0f })
    }
}
