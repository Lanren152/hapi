package app.hapi.companion.feature.notify

import app.hapi.companion.feature.settings.NotificationSettings
import app.hapi.data.push.PushPayload
import app.hapi.protocol.wire.Schedule

/** 一条日程通知属于哪一类（决定渠道与开关）。 */
internal enum class ScheduleAlertKind { DUE, COMPLETED, FAILED, DIGEST }

/**
 * 日程通知的路由与去重规则（2026-11-25，纯逻辑，方便单测）。
 *
 * 三类提醒各走各的渠道、各受各的 App 开关控制：
 *  - 到点 / 完成 → `schedule_reminders`
 *  - 失败 / 超时 → `schedule_failures`
 *  - 每日汇总 → `schedule_digest`（LOW，独立渠道）
 *
 * 一条失败只发失败通知：终态事件共用一个去重键，`schedule-failed` 与
 * `schedule-run-finished(failed)` 无论先到哪条，都只发一条。
 */
internal object ScheduleNotifyPolicy {

    /** 这类事件应该走哪个渠道；返回 null = App 开关关了，不发。 */
    fun channel(kind: ScheduleAlertKind, settings: NotificationSettings): String? {
        val channel = when (kind) {
            ScheduleAlertKind.DUE, ScheduleAlertKind.COMPLETED ->
                PushPayload.CHANNEL_SCHEDULE_REMINDERS
            ScheduleAlertKind.FAILED -> PushPayload.CHANNEL_SCHEDULE_FAILURES
            ScheduleAlertKind.DIGEST -> PushPayload.CHANNEL_SCHEDULE_DIGEST
        }
        return channel.takeIf(settings::allowsScheduleChannel)
    }

    /**
     * 运行结束事件要不要发通知。
     *
     * 失败/超时永远发（只发失败）；纯提醒（reminder）成功不再补一条「完成」
     * ——到点通知已经提醒过了；Agent 例程成功要发，用户需要知道结果。
     */
    fun shouldNotifyCompletion(runMode: String?, failed: Boolean): Boolean =
        failed || runMode != Schedule.RUN_MODE_REMINDER

    /** 终态去重键：失败与完成、两条失败事件共用，一次运行只发一条。 */
    fun terminalKey(scheduleId: String): String = "terminal:$scheduleId"

    fun dueKey(scheduleId: String): String = "due:$scheduleId"

    /** 每日汇总按 hub 的本地日期键去重：同一天重放只发一次。 */
    fun digestKey(date: String): String = "digest:$date"
}
