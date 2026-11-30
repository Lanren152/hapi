package app.hapi.companion.feature.schedule

import app.hapi.protocol.wire.Schedule
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.min

/**
 * 日程页（时间管理）的纯计算（2026-11-25，target 201）。
 *
 * 所有「某天有哪些任务」的判断都集中在这里，UI 只负责渲染；日期按 hub 的
 * serverNow 换算到本地时区，避免手机和电脑跨天不一致。
 */

/** 时间轴行状态。 */
enum class ScheduleTimelineStatus {
    SUCCESS,
    FAILED,
    RUNNING,
    UPCOMING,
    OVERDUE,
    DISABLED,
}

data class ScheduleTimelineItem(
    val schedule: Schedule,
    val minuteOfDay: Int,
    val status: ScheduleTimelineStatus,
)

/** 周条一格的聚合：总数 / 失败数 / 待运行数。 */
data class ScheduleDayStatus(
    val total: Int,
    val failures: Int,
    val upcoming: Int,
)

/** 「下一件」：最早一条未发生的启用任务。 */
data class ScheduleNextUp(
    val schedule: Schedule,
    val nextAt: Long,
    val overdue: Boolean,
)

private val AT_TIME_PATTERN = Regex("^([01]\\d|2[0-3]):([0-5]\\d)$")

private fun parseMinuteOfDay(atTime: String?): Int? {
    val match = AT_TIME_PATTERN.find(atTime ?: return null) ?: return null
    return match.groupValues[1].toInt() * 60 + match.groupValues[2].toInt()
}

/**
 * 这条任务的触发规则是否命中某一天。
 *
 * 与 hub `scheduleTime.ts` 对齐：monthly 的 day 取 `min(monthDay, 当月天数)`，
 * 所以「每月 31 号」在 4 月落在 30 号、2 月落在 28/29 号（短月策略）。
 * interval / logon 不进时间轴；once 只命中它那一次发生的日期。
 */
fun scheduleHitsDate(schedule: Schedule, date: LocalDate, zone: ZoneId): Boolean =
    when (schedule.kind) {
        Schedule.KIND_DAILY -> true
        Schedule.KIND_WEEKLY -> date.dayOfWeek.value in schedule.weekdayList
        Schedule.KIND_MONTHLY -> {
            val day = schedule.monthDay ?: return false
            date.dayOfMonth == min(day, date.lengthOfMonth())
        }

        Schedule.KIND_ONCE -> {
            val at = schedule.nextAt ?: schedule.lastFiredAt ?: return false
            Instant.ofEpochMilli(at).atZone(zone).toLocalDate() == date
        }

        else -> false
    }

/** 任务在当天的时间（分钟）；once 用 nextAt/lastFiredAt 的时刻。 */
fun scheduleMinuteOfDay(schedule: Schedule, zone: ZoneId): Int? =
    parseMinuteOfDay(schedule.atTime)
        ?: (schedule.nextAt ?: schedule.lastFiredAt)?.let { epoch ->
            val time = Instant.ofEpochMilli(epoch).atZone(zone).toLocalTime()
            time.hour * 60 + time.minute
        }

private fun statusFor(
    schedule: Schedule,
    date: LocalDate,
    minuteOfDay: Int,
    today: LocalDate,
    nowMinute: Int,
    zone: ZoneId,
): ScheduleTimelineStatus {
    if (!schedule.enabled) return ScheduleTimelineStatus.DISABLED
    val runDate = schedule.lastRunAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
    if (runDate == date) {
        when {
            schedule.lastResult == WIN_TASK_RUNNING_RESULT -> return ScheduleTimelineStatus.RUNNING
            windowsResultFailed(schedule.lastResult) -> return ScheduleTimelineStatus.FAILED
            schedule.lastResult == 0L -> return ScheduleTimelineStatus.SUCCESS
        }
    }
    return if (date > today || (date == today && minuteOfDay > nowMinute)) {
        ScheduleTimelineStatus.UPCOMING
    } else {
        ScheduleTimelineStatus.OVERDUE
    }
}

/** 某天的时间轴（忽略已收纳；已停用保留，状态标「已停用」）。 */
fun timelineForDate(
    schedules: List<Schedule>,
    date: LocalDate,
    serverNow: Long,
    zone: ZoneId,
): List<ScheduleTimelineItem> {
    val now = Instant.ofEpochMilli(serverNow).atZone(zone)
    val today = now.toLocalDate()
    val nowMinute = now.toLocalTime().let { it.hour * 60 + it.minute }
    // 停用 / 收纳的任务只在例程页管理，日程页的时间轴与周条计数都不再展示。
    return schedules.asSequence()
        .filter { it.enabled && !it.ignored && scheduleHitsDate(it, date, zone) }
        .mapNotNull { schedule ->
            scheduleMinuteOfDay(schedule, zone)?.let { minute ->
                ScheduleTimelineItem(
                    schedule = schedule,
                    minuteOfDay = minute,
                    status = statusFor(schedule, date, minute, today, nowMinute, zone),
                )
            }
        }
        .sortedWith(compareBy({ it.minuteOfDay }, { it.schedule.displayTitle() }))
        .toList()
}

fun dayStatus(
    schedules: List<Schedule>,
    date: LocalDate,
    serverNow: Long,
    zone: ZoneId,
): ScheduleDayStatus {
    val items = timelineForDate(schedules, date, serverNow, zone)
    return ScheduleDayStatus(
        total = items.size,
        failures = items.count { it.status == ScheduleTimelineStatus.FAILED },
        upcoming = items.count {
            it.status == ScheduleTimelineStatus.UPCOMING ||
                it.status == ScheduleTimelineStatus.RUNNING
        },
    )
}

/** 「下一件」：启用、未收纳、有 nextAt 的最早一条；已过点会打 overdue。 */
fun nextUpSchedule(schedules: List<Schedule>, serverNow: Long): ScheduleNextUp? {
    // interval（每 N 分钟）和 logon（登录触发）永远压在头上，不能代表「下一件」；
    // once 保留——一次性任务正是用户最需要看到的下一件。
    val best = schedules.asSequence()
        .filter {
            it.enabled && !it.ignored && !it.isAfterTrigger &&
                it.kind != Schedule.KIND_INTERVAL &&
                it.kind != Schedule.KIND_LOGON
        }
        .mapNotNull { schedule -> schedule.nextAt?.let { schedule to it } }
        .minByOrNull { it.second }
        ?: return null
    return ScheduleNextUp(
        schedule = best.first,
        nextAt = best.second,
        overdue = best.second < serverNow,
    )
}

/** 周一起的一周。 */
fun weekDates(anchor: LocalDate): List<LocalDate> {
    val monday = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return (0..6).map { monday.plusDays(it.toLong()) }
}

/**
 * 手机端改时间支持 daily/weekly/monthly/once/interval/logon。
 * logon 只改「登录后延迟」，没有墙钟字段。
 */
fun scheduleSupportsRetime(schedule: Schedule): Boolean =
    schedule.kind == Schedule.KIND_DAILY ||
        schedule.kind == Schedule.KIND_WEEKLY ||
        schedule.kind == Schedule.KIND_MONTHLY ||
        schedule.kind == Schedule.KIND_ONCE ||
        schedule.kind == Schedule.KIND_INTERVAL ||
        schedule.kind == Schedule.KIND_LOGON

/** 间隔输入（分钟，正整数）→ 毫秒；非正整数或溢出返回 null。 */
fun intervalMinutesToMs(text: String): Long? {
    val minutes = text.trim().toLongOrNull() ?: return null
    if (minutes <= 0 || minutes > Long.MAX_VALUE / 60_000L) return null
    return minutes * 60_000L
}

/** 登录延迟（分钟，0–1440）→ 毫秒；0 表示登录后立即。 */
fun logonDelayMinutesToMs(text: String): Long? {
    val minutes = text.trim().toLongOrNull() ?: return null
    if (minutes !in 0..1440) return null
    return minutes * 60_000L
}
