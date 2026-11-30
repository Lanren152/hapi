package app.hapi.companion.fcm

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import app.hapi.companion.MainActivity
import app.hapi.companion.R
import app.hapi.companion.feature.settings.NotificationSettings
import app.hapi.data.push.PushPayload
import app.hapi.data.push.PushSeverity
import app.hapi.data.push.PushType

/**
 * Builds and updates the OS notifications behind FCM pushes (B-M4a).
 *
 * Identity: every notification for a session+type pair shares the tag
 * `type-<sessionId>` ([PushPayload.notificationTag]) and one fixed id — a
 * newer push *coalesces* (replaces) the previous one, and the action workers
 * update the same slot through pending → done/failed states.
 *
 * Actions (contract v1, known types only):
 *  - `permission-request` → Allow / Deny → [NotificationActionReceiver] →
 *    expedited [PermissionActionWorker].
 *  - `ready` / `task-notification` → inline Reply (RemoteInput) →
 *    [SendMessageWorker]; plus a mark-as-read style Dismiss.
 *
 * Unknown types / contract versions render title+body with tap-to-open only.
 */
object PushNotifications {

    /** Single id; per-notification identity comes from the tag. */
    private const val NOTIFICATION_ID = 0x4150 // 'HP'

    /** Internal intent route for notification taps (no public URI on purpose). */
    const val ACTION_OPEN_SESSION = "app.hapi.companion.action.OPEN_SESSION"
    const val EXTRA_SESSION_ID = "app.hapi.companion.extra.SESSION_ID"

    /** 日程通知的点击路由：打开日程页（2026-11-24）。 */
    const val ACTION_OPEN_SCHEDULE = "app.hapi.companion.action.OPEN_SCHEDULE"
    const val ACTION_DIAGNOSE_SCHEDULE = "app.hapi.companion.action.DIAGNOSE_SCHEDULE"
    const val EXTRA_SCHEDULE_ID = "app.hapi.companion.extra.SCHEDULE_ID"

    const val KEY_REMOTE_INPUT = "hapi_reply"

    /** Severity accents per `hub/src/fcm/fcmService.ts` (blue/green/amber/red). */
    private fun severityColor(severity: PushSeverity?): Int? = when (severity) {
        PushSeverity.INFO -> 0xFF3B82F6.toInt()
        PushSeverity.SUCCESS -> 0xFF22C55E.toInt()
        PushSeverity.WARNING -> 0xFFF59E0B.toInt()
        PushSeverity.ERROR -> 0xFFEF4444.toInt()
        null -> null
    }

    /**
     * Renders [payload] (already past the suppress-when-open check).
     *
     * [settings] 决定两件事：这类推送要不要弹（[NotificationSettings.allows]），
     * 以及通知里能暴露多少内容。通知平时是 `VISIBILITY_PRIVATE`；开了锁屏隐私
     * 再挂一份白板 `publicVersion`，锁屏上由系统自动换过去——不能在发通知那一刻
     * 判断「现在锁没锁」，用户可能之后才锁屏。
     */
    fun show(
        context: Context,
        payload: PushPayload,
        settings: NotificationSettings = NotificationSettings(),
    ) {
        if (!settings.allows(payload.type)) return
        val body = if (settings.replyPreview) payload.displayBody else hiddenBody(context, payload)
        val builder = baseBuilder(context, payload.channelId, payload.sessionId)
            .setContentTitle(payload.displayTitle)
            .setContentText(firstLine(body))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setSubText(payload.sessionName?.takeIf { it != payload.displayTitle })
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)

        if (settings.lockScreenPrivacy) {
            builder.setPublicVersion(publicVersion(context, payload))
        }

        severityColor(payload.severity)?.let(builder::setColor)

        if (payload.supportsActions) {
            when (payload.type) {
                PushType.PERMISSION_REQUEST -> addPermissionActions(context, builder, payload)
                PushType.READY, PushType.TASK_NOTIFICATION -> addReplyActions(context, builder, payload)
                PushType.INPUT_REQUEST, null -> Unit
            }
        }

        notify(context, payload.notificationTag, builder.build())
    }

    /**
     * 本地日程通知（2026-11-24）：日程没有 sessionId，不走 [PushPayload]，
     * 但复用同一套构建器、锁屏隐私和通知权限判断。
     *
     * 渠道由调用方选：[PushPayload.CHANNEL_SCHEDULE_REMINDERS]（到点/完成，
     * DEFAULT）、[PushPayload.CHANNEL_SCHEDULE_FAILURES]（失败，HIGH）或
     * [PushPayload.CHANNEL_SCHEDULE_DIGEST]（每日汇总，LOW）。每个渠道有
     * 自己的 App 开关，见 [NotificationSettings.allowsScheduleChannel]。
     */
    fun showSchedule(
        context: Context,
        tag: String,
        channelId: String,
        title: String,
        text: String,
        severity: PushSeverity?,
        settings: NotificationSettings,
        scheduleId: String? = null,
        openSessionId: String? = null,
        diagnoseScheduleId: String? = null,
    ) {
        if (!settings.allowsScheduleChannel(channelId)) return
        val builder = baseBuilder(context, channelId, sessionId = null)
            .setContentTitle(title)
            .setContentText(firstLine(text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openScheduleIntent(context, scheduleId))
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        if (settings.lockScreenPrivacy) {
            builder.setPublicVersion(schedulePublicVersion(context, channelId, scheduleId))
        }
        severityColor(severity)?.let(builder::setColor)
        // Agent 例程完成：给一个直接回会话的动作（别的通知点开是例程详情）。
        if (openSessionId != null) {
            builder.addAction(
                NotificationCompat.Action.Builder(
                    /* icon = */ 0,
                    context.getString(R.string.notif_action_open_session),
                    openSessionIntent(context, openSessionId),
                ).build(),
            )
        }
        // 失败通知：一键回 App 打开详情并弹「让 Agent 诊断」的会话选择器。
        if (diagnoseScheduleId != null) {
            builder.addAction(
                NotificationCompat.Action.Builder(
                    /* icon = */ 0,
                    context.getString(R.string.schedule_diagnose_action),
                    openScheduleIntent(context, diagnoseScheduleId, action = ACTION_DIAGNOSE_SCHEDULE),
                ).build(),
            )
        }
        notify(context, tag, builder.build())
    }

    /** 锁屏版：只有 App 名和一句「有新消息」，不带任务名。 */
    private fun schedulePublicVersion(
        context: Context,
        channelId: String,
        scheduleId: String?,
    ): Notification =
        NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_hapi)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.notif_lock_hidden))
            .apply { setContentIntent(openScheduleIntent(context, scheduleId)) }
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .build()

    private fun openScheduleIntent(
        context: Context,
        scheduleId: String?,
        action: String = ACTION_OPEN_SCHEDULE,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(action)
            .apply { scheduleId?.let { putExtra(EXTRA_SCHEDULE_ID, it) } }
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context,
            requestCode(action, slot = scheduleId?.hashCode() ?: 0),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * 锁屏上看到的那一版：只留 App 名和一句「有新消息」，会话名、正文、操作按钮
     * 全部不出现。点它照旧能进到那条会话。
     */
    private fun publicVersion(context: Context, payload: PushPayload): Notification =
        NotificationCompat.Builder(context, payload.channelId)
            .setSmallIcon(R.drawable.ic_stat_hapi)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.notif_lock_hidden))
            .apply { setContentIntent(openSessionIntent(context, payload.sessionId)) }
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .build()

    /** 关掉「附带回复的开头」后的正文：说清是什么事，不带一句内容。 */
    private fun hiddenBody(context: Context, payload: PushPayload): String = when (payload.type) {
        PushType.PERMISSION_REQUEST -> context.getString(R.string.notif_hidden_permission)
        PushType.INPUT_REQUEST -> context.getString(R.string.notif_hidden_input)
        PushType.READY -> context.getString(R.string.notif_hidden_ready)
        PushType.TASK_NOTIFICATION -> context.getString(R.string.notif_hidden_task)
        null -> context.getString(R.string.notif_hidden_generic)
    }

    // ------------------------------------------------------ action updates --

    /** Replaces the notification with an in-progress state (actions removed). */
    fun showActionProgress(
        context: Context,
        tag: String,
        sessionId: String?,
        channelId: String,
        title: String,
        text: String,
    ) {
        val builder = baseBuilder(context, channelId, sessionId)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(0, 0, true)
        notify(context, tag, builder.build())
    }

    /**
     * Terminal state after a worker finished. Success-ish results self-expire
     * ([Notification.Builder.setTimeoutAfter]); failures stay until dismissed.
     */
    fun showActionResult(
        context: Context,
        tag: String,
        sessionId: String?,
        channelId: String,
        title: String,
        text: String,
        autoExpire: Boolean,
    ) {
        val builder = baseBuilder(context, channelId, sessionId)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
        if (autoExpire) builder.setTimeoutAfter(RESULT_TIMEOUT_MS)
        notify(context, tag, builder.build())
    }

    fun cancel(context: Context, tag: String) {
        NotificationManagerCompat.from(context).cancel(tag, NOTIFICATION_ID)
    }

    // ------------------------------------------------------------- helpers --

    private fun baseBuilder(context: Context, channelId: String, sessionId: String?) =
        NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_hapi)
            .apply { sessionId?.let { setContentIntent(openSessionIntent(context, it)) } }

    private fun notify(context: Context, tag: String, notification: Notification) {
        val manager = NotificationManagerCompat.from(context)
        // POST_NOTIFICATIONS may be ungranted (API 33+) — notify() would be
        // silently dropped anyway; skipping keeps lint honest and explicit.
        if (!manager.areNotificationsEnabled()) return
        try {
            manager.notify(tag, NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked between check and post: nothing to show.
        }
    }

    /**
     * Tap-through: an explicit intent into [MainActivity] carrying the
     * session id — MainActivity feeds it to the existing navigation flow
     * (`AppGraph.pendingOpenSessionId`). Deliberately *not* a URI deep link:
     * this route is internal, nothing external should be able to speak it.
     */
    private fun openSessionIntent(context: Context, sessionId: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(ACTION_OPEN_SESSION)
            .putExtra(EXTRA_SESSION_ID, sessionId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context,
            requestCode(sessionId, slot = 0),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun addPermissionActions(
        context: Context,
        builder: NotificationCompat.Builder,
        payload: PushPayload,
    ) {
        val requestId = payload.requestId ?: return
        builder.addAction(
            NotificationCompat.Action.Builder(
                /* icon = */ 0,
                context.getString(R.string.notif_action_allow),
                actionIntent(context, NotificationActionReceiver.ACTION_APPROVE, payload, requestId, slot = 1),
            ).build()
        )
        builder.addAction(
            NotificationCompat.Action.Builder(
                /* icon = */ 0,
                context.getString(R.string.notif_action_deny),
                actionIntent(context, NotificationActionReceiver.ACTION_DENY, payload, requestId, slot = 2),
            ).build()
        )
    }

    private fun addReplyActions(
        context: Context,
        builder: NotificationCompat.Builder,
        payload: PushPayload,
    ) {
        val remoteInput = RemoteInput.Builder(KEY_REMOTE_INPUT)
            .setLabel(context.getString(R.string.notif_reply_hint))
            .build()
        builder.addAction(
            NotificationCompat.Action.Builder(
                /* icon = */ 0,
                context.getString(R.string.notif_action_reply),
                actionIntent(
                    context,
                    NotificationActionReceiver.ACTION_REPLY,
                    payload,
                    requestId = null,
                    slot = 3,
                    // RemoteInput results must be attachable → mutable.
                    mutable = true,
                ),
            ).addRemoteInput(remoteInput).setAllowGeneratedReplies(false).build()
        )
        builder.addAction(
            NotificationCompat.Action.Builder(
                /* icon = */ 0,
                context.getString(R.string.notif_action_dismiss),
                actionIntent(context, NotificationActionReceiver.ACTION_DISMISS, payload, requestId = null, slot = 4),
            ).build()
        )
    }

    private fun actionIntent(
        context: Context,
        action: String,
        payload: PushPayload,
        requestId: String?,
        slot: Int,
        mutable: Boolean = false,
    ): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(action)
            .putExtra(NotificationActionReceiver.EXTRA_SESSION_ID, payload.sessionId)
            .putExtra(NotificationActionReceiver.EXTRA_TAG, payload.notificationTag)
            .putExtra(NotificationActionReceiver.EXTRA_CHANNEL_ID, payload.channelId)
            .putExtra(NotificationActionReceiver.EXTRA_TITLE, payload.displayTitle)
            .apply { requestId?.let { putExtra(NotificationActionReceiver.EXTRA_REQUEST_ID, it) } }
        val mutability = if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(
            context,
            requestCode(payload.notificationTag, slot),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or mutability,
        )
    }

    /** Distinct PendingIntents per (tag, action-slot) so extras never collide. */
    private fun requestCode(key: String, slot: Int): Int = key.hashCode() * 31 + slot

    private fun firstLine(text: String): String = text.lineSequence().firstOrNull().orEmpty()

    private const val RESULT_TIMEOUT_MS = 5_000L
}
