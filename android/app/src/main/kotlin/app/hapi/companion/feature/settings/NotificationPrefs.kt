package app.hapi.companion.feature.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import app.hapi.data.push.PushType
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 通知偏好（2026-11-03）。
 *
 * 之前这四类推送各有一条系统通知通道，App 里**没有任何一页能看能调**：
 * 想关掉「回复完成」的提醒，只能去系统设置里猜哪条通道对应哪个事件。
 * 这里把开关收进 App，推送到达时按 [allows] 决定要不要出声。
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
    val taskNotifications: Boolean = true,
    /** 锁屏上不显示对话内容（标题保留，正文换成「有新消息」）。 */
    val lockScreenPrivacy: Boolean = true,
    /** 通知正文带上回复的开头；关掉只留一句「回复完成」这类。 */
    val replyPreview: Boolean = true,
) {
    /** 这类推送要不要弹。未知类型照旧放行，交给系统的默认通道。 */
    fun allows(type: PushType?): Boolean = when (type) {
        PushType.PERMISSION_REQUEST -> permissionRequests
        PushType.INPUT_REQUEST -> inputRequests
        PushType.READY -> ready
        PushType.TASK_NOTIFICATION -> taskNotifications
        null -> true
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
                taskNotifications = prefs[TASK] ?: true,
                lockScreenPrivacy = prefs[LOCK_PRIVACY] ?: true,
                replyPreview = prefs[REPLY_PREVIEW] ?: true,
            )
        }
        .distinctUntilChanged()

    suspend fun setPermissionRequests(value: Boolean) = put(PERMISSION, value)
    suspend fun setInputRequests(value: Boolean) = put(INPUT, value)
    suspend fun setReady(value: Boolean) = put(READY, value)
    suspend fun setTaskNotifications(value: Boolean) = put(TASK, value)
    suspend fun setLockScreenPrivacy(value: Boolean) = put(LOCK_PRIVACY, value)
    suspend fun setReplyPreview(value: Boolean) = put(REPLY_PREVIEW, value)

    private suspend fun put(key: Preferences.Key<Boolean>, value: Boolean) {
        dataStore.edit { it[key] = value }
    }

    private companion object {
        val PERMISSION = booleanPreferencesKey("notify_permission_requests")
        val INPUT = booleanPreferencesKey("notify_input_requests")
        val READY = booleanPreferencesKey("notify_ready")
        val TASK = booleanPreferencesKey("notify_tasks")
        val LOCK_PRIVACY = booleanPreferencesKey("notify_lock_privacy")
        val REPLY_PREVIEW = booleanPreferencesKey("notify_reply_preview")
    }
}
