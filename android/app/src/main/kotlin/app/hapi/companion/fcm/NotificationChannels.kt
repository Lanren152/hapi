package app.hapi.companion.fcm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import app.hapi.companion.R
import app.hapi.companion.feature.notify.LocalNotifyService
import app.hapi.data.push.PushPayload

/**
 * The app's notification channels, created idempotently on app start
 * (`HapiApp.onCreate`) so they exist before the first FCM message — channel
 * routing itself lives in [PushPayload.channelId]:
 *
 *  - `permission_requests` — HIGH: an agent is blocked on the operator; the
 *    heads-up + sound interruption is the point.
 *  - `input_requests` — HIGH: an agent needs an answer, not tool approval.
 *  - `ready` — DEFAULT: the agent finished and is waiting for input; also the
 *    bucket for `task-notification` and unknown types / contract versions
 *    (never heads-up for those).
 *  - `schedule_reminders` — DEFAULT: schedule due-time and routine completion.
 *  - `schedule_failures` — HIGH: a scheduled task / agent routine failed.
 *  - `schedule_digest` — LOW: the once-a-day summary, deliberately quiet.
 *  - `local_background_listener` — MIN: the foreground-service notification
 *    itself; silent, no badge, not a user-facing category.
 *
 * minSdk is 26, so the channel APIs are unconditionally available. Importance
 * is only a creation-time default — operators can retune per channel in
 * system settings, which is exactly why these are separate channels.
 */
object NotificationChannels {

    /**
     * Pre-2026-11-25 bucket channel. Task notifications and unknown types now
     * route to `ready`; deleting the old channel keeps the user's system
     * notification page at the final seven entries instead of leaving a dead
     * category behind.
     */
    private const val LEGACY_TASK_CHANNEL = "task_notifications"

    fun ensureCreated(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(
                    PushPayload.CHANNEL_PERMISSION_REQUESTS,
                    context.getString(R.string.channel_permission_requests),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = context.getString(R.string.channel_permission_requests_desc)
                },
                NotificationChannel(
                    PushPayload.CHANNEL_INPUT_REQUESTS,
                    context.getString(R.string.channel_input_requests),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = context.getString(R.string.channel_input_requests_desc)
                },
                NotificationChannel(
                    PushPayload.CHANNEL_READY,
                    context.getString(R.string.channel_ready),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = context.getString(R.string.channel_ready_desc)
                },
                // 日程提醒（2026-11-24，本地通知）：到点/完成用 DEFAULT；
                // 失败单独 HIGH——「任务跑挂了」值得一个抬头提醒。
                NotificationChannel(
                    PushPayload.CHANNEL_SCHEDULE_REMINDERS,
                    context.getString(R.string.channel_schedule_reminders),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = context.getString(R.string.channel_schedule_reminders_desc)
                },
                NotificationChannel(
                    PushPayload.CHANNEL_SCHEDULE_FAILURES,
                    context.getString(R.string.channel_schedule_failures),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = context.getString(R.string.channel_schedule_failures_desc)
                },
                // 每日汇总（2026-11-25）：一天一条，LOW——不进抬头、不出声，
                // 想看的自己去通知栏看。
                NotificationChannel(
                    PushPayload.CHANNEL_SCHEDULE_DIGEST,
                    context.getString(R.string.channel_schedule_digest),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.channel_schedule_digest_desc)
                    setShowBadge(false)
                },
                // 后台监听的前台服务渠道（2026-11-24，182 P0）：必须在
                // LocalNotifyService.onCreate 的 startForeground 之前存在，
                // 否则冷启动那一刻通知无处可挂；服务里的 ensureChannel 只兜底。
                // 保持 MIN、无声、无角标，且不作为用户分类出现在设置页。
                NotificationChannel(
                    LocalNotifyService.CHANNEL_ID,
                    context.getString(R.string.notif_local_service_channel),
                    NotificationManager.IMPORTANCE_MIN,
                ).apply {
                    description = context.getString(R.string.notif_local_service_channel_desc)
                    setShowBadge(false)
                    setSound(null, null)
                    enableVibration(false)
                },
            )
        )
        manager.deleteNotificationChannel(LEGACY_TASK_CHANNEL)
    }
}
