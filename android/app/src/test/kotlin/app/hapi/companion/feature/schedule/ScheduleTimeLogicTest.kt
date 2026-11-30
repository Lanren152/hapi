package app.hapi.companion.feature.schedule

import app.hapi.protocol.wire.HapiJson
import app.hapi.protocol.wire.Schedule
import app.hapi.protocol.wire.ScheduleRetimePayload
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 日程页（target 201）日期命中、时间轴状态、下一件与周条聚合。
 */
class ScheduleTimeLogicTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun epoch(date: LocalDate, hour: Int = 0, minute: Int = 0): Long =
        LocalDateTime.of(date.year, date.monthValue, date.dayOfMonth, hour, minute)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

    private fun schedule(
        id: String = "s1",
        kind: String = Schedule.KIND_DAILY,
        atTime: String? = "09:00",
        weekdays: String? = null,
        monthDay: Int? = null,
        enabled: Boolean = true,
        ignored: Boolean = false,
        lastResult: Long? = null,
        lastRunAt: Long? = null,
        nextAt: Long? = null,
        lastFiredAt: Long? = null,
        triggerType: String? = null,
        source: String = Schedule.SOURCE_MANUAL,
    ) = Schedule(
        id = id,
        source = source,
        title = "Routine $id",
        kind = kind,
        atTime = atTime,
        weekdays = weekdays?.let { JsonPrimitive(it) },
        monthDay = monthDay,
        enabled = enabled,
        ignored = ignored,
        lastResult = lastResult,
        lastRunAt = lastRunAt,
        nextAt = nextAt,
        lastFiredAt = lastFiredAt,
        triggerType = triggerType,
    )

    @Test
    fun `daily weekly monthly and once match the expected dates`() {
        val date = LocalDate.of(2026, 11, 25) // Wednesday
        assertTrue(scheduleHitsDate(schedule(), date, zone))
        assertTrue(
            scheduleHitsDate(
                schedule(kind = Schedule.KIND_WEEKLY, weekdays = "1,3,5"),
                date,
                zone,
            ),
        )
        assertFalse(
            scheduleHitsDate(
                schedule(kind = Schedule.KIND_WEEKLY, weekdays = "2,4"),
                date,
                zone,
            ),
        )
        assertTrue(
            scheduleHitsDate(
                schedule(kind = Schedule.KIND_MONTHLY, monthDay = 25),
                date,
                zone,
            ),
        )
        assertFalse(
            scheduleHitsDate(
                schedule(kind = Schedule.KIND_MONTHLY, monthDay = 26),
                date,
                zone,
            ),
        )
        assertTrue(
            scheduleHitsDate(
                schedule(kind = Schedule.KIND_ONCE, atTime = null, nextAt = epoch(date, 15, 30)),
                date,
                zone,
            ),
        )
        assertFalse(
            scheduleHitsDate(
                schedule(kind = Schedule.KIND_ONCE, atTime = null, nextAt = epoch(date.plusDays(1))),
                date,
                zone,
            ),
        )
        assertFalse(scheduleHitsDate(schedule(kind = Schedule.KIND_INTERVAL), date, zone))
        assertFalse(scheduleHitsDate(schedule(kind = Schedule.KIND_LOGON), date, zone))
    }

    @Test
    fun `monthly clamps to the last day of short months`() {
        val april = LocalDate.of(2026, 4, 30)
        val february = LocalDate.of(2026, 2, 28)
        val monthly31 = schedule(kind = Schedule.KIND_MONTHLY, monthDay = 31)
        assertTrue(scheduleHitsDate(monthly31, april, zone))
        assertTrue(scheduleHitsDate(monthly31, february, zone))
        assertFalse(scheduleHitsDate(monthly31, LocalDate.of(2026, 4, 29), zone))

        val monthly30 = schedule(kind = Schedule.KIND_MONTHLY, monthDay = 30)
        assertTrue(scheduleHitsDate(monthly30, february, zone))
        assertFalse(scheduleHitsDate(monthly30, LocalDate.of(2026, 2, 27), zone))

        // 闰年 2 月 29 号存在时不应被压到 28。
        val leapFebruary = LocalDate.of(2028, 2, 29)
        assertTrue(scheduleHitsDate(monthly31, leapFebruary, zone))
    }

    @Test
    fun `timeline sorts by time and marks statuses`() {
        val date = LocalDate.of(2026, 11, 25)
        val now = epoch(date, 10, 0)
        val rows = listOf(
            schedule(id = "later", atTime = "11:30"),
            schedule(
                id = "success",
                atTime = "08:00",
                lastRunAt = epoch(date, 8, 0),
                lastResult = 0L,
            ),
            schedule(
                id = "failed",
                atTime = "09:00",
                lastRunAt = epoch(date, 9, 0),
                lastResult = 1L,
            ),
            schedule(id = "overdue", atTime = "07:00"),
            schedule(id = "off", atTime = "12:00", enabled = false),
            schedule(
                id = "running",
                atTime = "10:00",
                lastRunAt = epoch(date, 10, 0),
                lastResult = WIN_TASK_RUNNING_RESULT,
            ),
            schedule(id = "hidden", atTime = "13:00", ignored = true),
            schedule(id = "interval", kind = Schedule.KIND_INTERVAL, atTime = null),
            schedule(id = "weeklyOther", kind = Schedule.KIND_WEEKLY, weekdays = "1", atTime = "14:00"),
        )
        val items = timelineForDate(rows, date, now, zone)
        // 已停用 / 已收纳的不进时间轴，状态枚举保留但不再出现。
        assertEquals(
            listOf("overdue", "success", "failed", "running", "later"),
            items.map { it.schedule.id },
        )
        assertTrue(items.none { it.schedule.id == "off" || it.schedule.id == "hidden" })
        assertEquals(ScheduleTimelineStatus.OVERDUE, items.first().status)
        assertEquals(
            ScheduleTimelineStatus.SUCCESS,
            items.first { it.schedule.id == "success" }.status,
        )
        assertEquals(
            ScheduleTimelineStatus.FAILED,
            items.first { it.schedule.id == "failed" }.status,
        )
        assertEquals(
            ScheduleTimelineStatus.RUNNING,
            items.first { it.schedule.id == "running" }.status,
        )
        assertEquals(
            ScheduleTimelineStatus.UPCOMING,
            items.first { it.schedule.id == "later" }.status,
        )
    }

    @Test
    fun `day status aggregates totals failures and upcoming`() {
        val date = LocalDate.of(2026, 11, 25)
        val now = epoch(date, 10, 0)
        val rows = listOf(
            schedule(id = "a", atTime = "09:00", lastResult = 1L, lastRunAt = epoch(date, 9, 0)),
            schedule(id = "b", atTime = "11:00"),
            schedule(id = "c", atTime = "12:00", enabled = false),
            schedule(id = "d", atTime = "13:00", ignored = true),
        )
        val status = dayStatus(rows, date, now, zone)
        assertEquals(2, status.total)
        assertEquals(1, status.failures)
        assertEquals(1, status.upcoming)
    }

    @Test
    fun `day count matches the rendered timeline and skips disabled or ignored`() {
        val date = LocalDate.of(2026, 11, 25)
        val now = epoch(date, 10, 0)
        val rows = listOf(
            schedule(id = "a", atTime = "09:00"),
            schedule(id = "b", atTime = "11:00"),
            schedule(id = "off", atTime = "08:00", enabled = false),
            schedule(id = "hidden", atTime = "12:00", ignored = true),
        )
        val items = timelineForDate(rows, date, now, zone)
        val status = dayStatus(rows, date, now, zone)
        // 周条计数与点进去的行数必须一致。
        assertEquals(items.size, status.total)
        assertEquals(2, status.total)
        assertEquals(listOf("a", "b"), items.map { it.schedule.id })
    }

    @Test
    fun `next up picks the earliest enabled visible schedule`() {
        val now = 1_800_000_000_000L
        val rows = listOf(
            schedule(id = "late", nextAt = now + 7_200_000L),
            schedule(id = "next", nextAt = now + 1_800_000L),
            schedule(id = "off", nextAt = now + 600_000L, enabled = false),
            schedule(id = "hidden", nextAt = now + 300_000L, ignored = true),
            schedule(id = "chain", nextAt = now + 60_000L, triggerType = Schedule.TRIGGER_AFTER),
            schedule(id = "interval", kind = Schedule.KIND_INTERVAL, atTime = null, nextAt = now + 60_000L),
            schedule(id = "logon", kind = Schedule.KIND_LOGON, atTime = null, nextAt = now + 120_000L),
            schedule(id = "noNext"),
        )
        val next = nextUpSchedule(rows, now)
        assertEquals("next", next?.schedule?.id)
        assertFalse(next!!.overdue)

        // once 保留：一次性任务可以成为下一件。
        val onceNext = nextUpSchedule(
            listOf(
                schedule(id = "once", kind = Schedule.KIND_ONCE, atTime = null, nextAt = now + 60_000L),
                schedule(id = "daily", nextAt = now + 600_000L),
            ),
            now,
        )
        assertEquals("once", onceNext?.schedule?.id)

        val overdue = nextUpSchedule(
            listOf(schedule(id = "past", nextAt = now - 60_000L)),
            now,
        )
        assertEquals("past", overdue?.schedule?.id)
        assertTrue(overdue!!.overdue)

        assertNull(nextUpSchedule(listOf(schedule(id = "off", enabled = false, nextAt = now + 1)), now))
    }

    @Test
    fun `week starts on Monday`() {
        val wednesday = LocalDate.of(2026, 11, 25)
        val days = weekDates(wednesday)
        assertEquals(LocalDate.of(2026, 11, 23), days.first())
        assertEquals(LocalDate.of(2026, 11, 29), days.last())
        assertEquals(7, days.size)
        assertEquals(java.time.DayOfWeek.MONDAY, days.first().dayOfWeek)
    }

    @Test
    fun `retime supports wall-clock once interval and logon`() {
        assertTrue(scheduleSupportsRetime(schedule()))
        assertTrue(scheduleSupportsRetime(schedule(kind = Schedule.KIND_WEEKLY, weekdays = "1")))
        assertTrue(scheduleSupportsRetime(schedule(kind = Schedule.KIND_MONTHLY, monthDay = 1)))
        assertTrue(scheduleSupportsRetime(schedule(kind = Schedule.KIND_ONCE, atTime = null)))
        assertTrue(scheduleSupportsRetime(schedule(kind = Schedule.KIND_INTERVAL, atTime = null)))
        assertTrue(scheduleSupportsRetime(schedule(kind = Schedule.KIND_LOGON, atTime = null)))
    }

    @Test
    fun `interval minutes accept only positive whole values`() {
        assertEquals(30 * 60_000L, intervalMinutesToMs("30"))
        assertEquals(1 * 60_000L, intervalMinutesToMs(" 1 "))
        assertNull(intervalMinutesToMs(""))
        assertNull(intervalMinutesToMs("0"))
        assertNull(intervalMinutesToMs("-5"))
        assertNull(intervalMinutesToMs("1.5"))
        assertNull(intervalMinutesToMs("abc"))
    }

    @Test
    fun `logon delay accepts whole minutes from zero to one day`() {
        assertEquals(0L, logonDelayMinutesToMs("0"))
        assertEquals(30 * 60_000L, logonDelayMinutesToMs("30"))
        assertEquals(1440 * 60_000L, logonDelayMinutesToMs("1440"))
        assertNull(logonDelayMinutesToMs(""))
        assertNull(logonDelayMinutesToMs("-1"))
        assertNull(logonDelayMinutesToMs("1441"))
        assertNull(logonDelayMinutesToMs("1.5"))
    }

    @Test
    fun `retime payload keeps old fields and omits unused new ones`() {
        val daily = HapiJson.encodeToString(ScheduleRetimePayload(atTime = "09:00"))
        assertTrue(daily.contains("\"atTime\":\"09:00\""))
        assertFalse(daily.contains("nextAt"))
        assertFalse(daily.contains("intervalMs"))
        assertFalse(daily.contains("logonDelayMs"))

        val once = HapiJson.encodeToString(ScheduleRetimePayload(nextAt = 123_456L))
        assertTrue(once.contains("\"nextAt\":123456"))
        assertFalse(once.contains("atTime"))

        val interval = HapiJson.encodeToString(ScheduleRetimePayload(intervalMs = 1_800_000L))
        assertTrue(interval.contains("\"intervalMs\":1800000"))
        assertFalse(interval.contains("atTime"))

        val logon = HapiJson.encodeToString(ScheduleRetimePayload(logonDelayMs = 0L))
        assertTrue(logon.contains("\"logonDelayMs\":0"))
        assertFalse(logon.contains("atTime"))
        assertFalse(logon.contains("intervalMs"))
    }
}
