package app.hapi.companion.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 212：日期 / 时间选择器的纯逻辑。
 *
 * 新建表单、修改时间弹层、聊天定时发送都走 [parsePickerTime] /
 * [formatPickerTime]，星期与每月日期也共用同一组函数，样式之外行为也一致。
 */
class HapiDateTimePickerLogicTest {

    @Test
    fun `weekday picker toggles multi select`() {
        var selected = emptySet<Int>()
        selected = weekdayToggled(selected, 1)
        assertEquals(setOf(1), selected)
        selected = weekdayToggled(selected, 3)
        assertEquals(setOf(1, 3), selected)
        selected = weekdayToggled(selected, 1)
        assertEquals(setOf(3), selected)
        selected = emptySet()
        (1..7).forEach { day -> selected = weekdayToggled(selected, day) }
        assertEquals((1..7).toSet(), selected)
    }

    @Test
    fun `month day accepts only 1 to 31`() {
        assertTrue(isValidMonthDay(1))
        assertTrue(isValidMonthDay(31))
        assertFalse(isValidMonthDay(0))
        assertFalse(isValidMonthDay(32))
        assertFalse(isValidMonthDay(null))
    }

    @Test
    fun `time is written back as two digit HH MM`() {
        assertEquals("09:05", formatPickerTime(9, 5))
        assertEquals("00:00", formatPickerTime(0, 0))
        assertEquals("23:59", formatPickerTime(23, 59))
        // 越界按边界收，不产生非法字符串。
        assertEquals("00:00", formatPickerTime(-1, -1))
        assertEquals("23:59", formatPickerTime(99, 99))
    }

    @Test
    fun `picker time seeds from schedule text and round trips`() {
        val seeded = parsePickerTime("18:30")
        assertEquals(PickerTime(18, 30), seeded)
        assertEquals("18:30", formatPickerTime(seeded.hour, seeded.minute))
        // 旧的 HH:MM 输入框没有了；空值/坏值按 09:00 起（新建默认）。
        assertEquals(PickerTime(9, 0), parsePickerTime(null))
        assertEquals(PickerTime(9, 0), parsePickerTime(""))
        assertEquals(PickerTime(9, 0), parsePickerTime("9:00"))
        assertEquals(PickerTime(9, 0), parsePickerTime("24:00"))
    }
}
