package app.hapi.companion.feature.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import app.hapi.data.push.PushPayload
import app.hapi.data.push.PushType
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 通知偏好（2026-11-03，2026-11-25 分类定稿）。
 *
 * 分类固定为六类 App 开关 + 一个后台总开关：
 *  - 需要你处理：[permissionRequests] / [inputRequests]（系统渠道均为 HIGH）；
 *  - 回复完成：[ready]（DEFAULT，task-notification 也归这一类）；
 *  - 定时任务：[scheduleReminders]（到点/完成）、[scheduleFailures]（失败）、
 *    [scheduleDigest]（每日汇总，独立 LOW 渠道）；
 *  - 后台：[backgroundNotifications] 总开关，控制本地前台服务常开/停止。
 *
 * 后台常驻通知（前台服务自己的那条 MIN 通知）不是用户分类，不给开关。
 *
 * 通知是在 [app.hapi.companion.fcm.PushNotifications] 里建的，那个对象拿不到
 * Compose 的 ViewModel，所以设置值由 `AppGraph` 收集进
 * [app.hapi.companion.fcm.NotificationSettingsCache]，FCM 服务同步读缓存。
 *
 * **锁屏隐私**用系统机制实现：通知平时是 `VISIBILITY_PRIVATE`，开启隐私时
 * 再给一份 `publicVersion`——锁屏上系统自动换成那份不含内容的白板。
 * 不能在发通知那一刻判断「现在锁没锁」，因为用户可能之后才锁屏。
 */
data class NotificationSettings(
    val permissionRequests: Boolean = true,
    val inputRequests: Boolean = true,
    val ready: Boolean = true,
    /** 锁屏上不显示对话内容（标题保留，正文换成「有新消息」）。 */
    val lockScreenPrivacy: Boolean = true,
    /** 通知正文带上回复的开头；关掉只留一句「回复完成」这类。 */
    val replyPreview: Boolean = true,
    /**
     * 后台通知总开关（2026-11-25）：开着 = 本地前台服务常开，退到后台
     * 保持 hub 连接；关掉 = 停服务，不再发任何本地通知。
     */
    val backgroundNotifications: Boolean = true,
    /** 定时任务：到点提醒 + 运行完成。 */
    val scheduleReminders: Boolean = true,
    /** 定时任务：运行失败 / 超时。 */
    val scheduleFailures: Boolean = true,
    /** 定时任务：每日汇总。 */
    val scheduleDigest: Boolean = true,
) {
    /** 这类推送要不要弹。未知类型照旧放行，交给默认渠道。 */
    fun allows(type: PushType?): Boolean = when (type) {
        PushType.PERMISSION_REQUEST -> permissionRequests
        PushType.INPUT_REQUEST -> inputRequests
        PushType.READY, PushType.TASK_NOTIFICATION -> ready
        null -> true
    }

    /**
     * 日程通知按**渠道**分别判开关：失败关了不影响到点/汇总，汇总关了
     * 也不影响另外两类。未知渠道放行。
     */
    fun allowsScheduleChannel(channelId: String): Boolean = when (channelId) {
        PushPayload.CHANNEL_SCHEDULE_REMINDERS -> scheduleReminders
        PushPayload.CHANNEL_SCHEDULE_FAILURES -> scheduleFailures
        PushPayload.CHANNEL_SCHEDULE_DIGEST -> scheduleDigest
        else -> true
    }
}

/** 通知开关的持久化，跟主题 / 对话显示共用 `hapi_prefs`。 */
class NotificationPrefs(private val dataStore: DataStore<Preferences>) {

    val settings: Flow<NotificationSettings> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs ->
            NotificationSettings(
                permissionRequests = prefs[PERMISSION] ?: true,
                inputRequests = prefs[INPUT] ?: true,
                ready = prefs[READY] ?: true,
                lockScreenPrivacy = prefs[LOCK_PRIVACY] ?: true,
                replyPreview = prefs[REPLY_PREVIEW] ?: true,
                backgroundNotifications = prefs[BACKGROUND] ?: true,
                scheduleReminders = prefs[SCHEDULE_REMINDERS] ?: true,
                scheduleFailures = prefs[SCHEDULE_FAILURES] ?: true,
                scheduleDigest = prefs[SCHEDULE_DIGEST] ?: true,
            )
        }
        .distinctUntilChanged()

    suspend fun setPermissionRequests(value: Boolean) = put(PERMISSION, value)
    suspend fun setInputRequests(value: Boolean) = put(INPUT, value)
    suspend fun setReady(value: Boolean) = put(READY, value)
    suspend fun setLockScreenPrivacy(value: Boolean) = put(LOCK_PRIVACY, value)
    suspend fun setReplyPreview(value: Boolean) = put(REPLY_PREVIEW, value)

    /** 后台通知总开关：服务订阅这条偏好，关掉会自行停止。 */
    suspend fun setBackgroundNotifications(value: Boolean) = put(BACKGROUND, value)

    suspend fun setScheduleReminders(value: Boolean) = put(SCHEDULE_REMINDERS, value)
    suspend fun setScheduleFailures(value: Boolean) = put(SCHEDULE_FAILURES, value)
    suspend fun setScheduleDigest(value: Boolean) = put(SCHEDULE_DIGEST, value)

    private suspend fun put(key: Preferences.Key<Boolean>, value: Boolean) {
        dataStore.edit { it[key] = value }
    }

    private companion object {
        val PERMISSION = booleanPreferencesKey("notify_permission_requests")
        val INPUT = booleanPreferencesKey("notify_input_requests")
        val READY = booleanPreferencesKey("notify_ready")
        val LOCK_PRIVACY = booleanPreferencesKey("notify_lock_privacy")
        val REPLY_PREVIEW = booleanPreferencesKey("notify_reply_preview")

        /** 新键（2026-11-25）：旧的 `notify_background_service` 不再读取。 */
        val BACKGROUND = booleanPreferencesKey("notify_background_notifications")

        val SCHEDULE_REMINDERS = booleanPreferencesKey("notify_schedule")
        val SCHEDULE_FAILURES = booleanPreferencesKey("notify_schedule_failures")
        val SCHEDULE_DIGEST = booleanPreferencesKey("notify_schedule_digest")
    }
}
