package app.hapi.companion.feature.chat

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 按日期查找的日历（2026-10-18，照微信「按日期查找」）。
 *
 * 格子算错一格，用户点「8月15日」就会跳到 8月14日或 8月16日——比没有这个功能更糟。
 * 所以这里钉住三件事：**每天出现且只出现一次**、**第一格落在正确的星期**、
 * **有消息的日子才算亮**。
 */
class ChatHistoryCalendarTest {

    private fun daysIn(year: Int, month: Int): Int = Calendar.getInstance().apply {
        clear()
        set(year, month - 1, 1)
    }.getActualMaximum(Calendar.DAY_OF_MONTH)

    /** 该月 1 号是周几（Calendar.SUNDAY = 1）。 */
    private fun firstWeekday(year: Int, month: Int): Int = Calendar.getInstance().apply {
        clear()
        set(year, month - 1, 1)
    }.get(Calendar.DAY_OF_WEEK)

    @Test fun everyDayAppearsExactlyOnceAndRowsAreFullWeeks() {
        for (month in 1..12) {
            val grid = buildMonth(2026, month, emptyMap(), todayKey = "1999-01-01")
            assertTrue("每行必须是 7 格（$month 月）", grid.weeks.all { it.size == 7 })
            val days = grid.weeks.flatten().filterNotNull().map { it.dayOfMonth }
            assertEquals("$month 月的天数不对", (1..daysIn(2026, month)).toList(), days)
        }
    }

    @Test fun firstDayLandsOnTheRightWeekdayColumn() {
        for (month in 1..12) {
            val grid = buildMonth(2026, month, emptyMap(), todayKey = "1999-01-01")
            val leading = grid.weeks.first().takeWhile { it == null }.size
            // 周日打头：周日的列号是 0。
            assertEquals(
                "$month 月 1 号的列位不对",
                firstWeekday(2026, month) - Calendar.SUNDAY,
                leading,
            )
            assertNotNull("1 号必须出现", grid.weeks.first()[leading])
            assertEquals(1, grid.weeks.first()[leading]!!.dayOfMonth)
        }
    }

    @Test fun onlyDaysWithMessagesAreLit() {
        val counts = mapOf("2026-08-15" to 3, "2026-08-09" to 1)
        val grid = buildMonth(2026, 8, counts, todayKey = "2026-08-09")

        val byDay = grid.weeks.flatten().filterNotNull().associateBy { it.dayOfMonth }
        assertTrue("有消息的日子要亮", byDay.getValue(15).hasMessages)
        assertEquals(3, byDay.getValue(15).count)
        assertTrue("没有消息的日子不许亮", !byDay.getValue(14).hasMessages)
        assertTrue("今天要标出来", byDay.getValue(9).isToday)
        assertTrue("不是今天的别标", !byDay.getValue(15).isToday)
    }

    @Test fun monthsRunFromTheOldestMessageToThisMonth() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.OCTOBER, 18, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val counts = mapOf("2026-08-15" to 1, "2026-10-18" to 2)

        val months = calendarMonths(counts, nowMs = now)

        assertEquals(listOf(8, 9, 10), months.map { it.month })
        assertEquals(listOf(2026, 2026, 2026), months.map { it.year })
    }

    @Test fun noMessagesMeansNoCalendar() {
        assertTrue(calendarMonths(emptyMap(), nowMs = System.currentTimeMillis()).isEmpty())
    }

    /** 跨年：从去年 12 月排到今年 1 月，中间不许断。 */
    @Test fun monthsCrossTheYearBoundary() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.JANUARY, 5, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val months = calendarMonths(mapOf("2025-12-30" to 1), nowMs = now)
        assertEquals(listOf(2025 to 12, 2026 to 1), months.map { it.year to it.month })
    }

    /** 文件按月分组：新的月份在上，同月内新的文件在上。 */
    @Test fun filesAreGroupedByMonthNewestFirst() {
        val files = listOf(
            ChatFileHit("b1", "i1", "a.pdf", "application/pdf", monthOf(2026, 8, 9)),
            ChatFileHit("b2", "i2", "b.pdf", "application/pdf", monthOf(2026, 9, 22)),
            ChatFileHit("b3", "i3", "c.pdf", "application/pdf", monthOf(2026, 9, 11)),
            ChatFileHit("b4", "i4", "d.pdf", "application/pdf", monthOf(2026, 8, 15)),
        )

        val grouped = filesByMonth(files)

        assertEquals(listOf("2026 年 9 月", "2026 年 8 月"), grouped.map { it.first })
        assertEquals(listOf("b2", "b3"), grouped[0].second.map { it.blockId })
        assertEquals(listOf("b4", "b1"), grouped[1].second.map { it.blockId })
    }

    private fun monthOf(year: Int, month: Int, day: Int): Long = Calendar.getInstance().apply {
        clear()
        set(year, month - 1, day, 12, 0, 0)
    }.timeInMillis
}
