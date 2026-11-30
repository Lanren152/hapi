package app.hapi.companion.feature.schedule

import android.content.Context

/**
 * 提醒类例程会话的「目标会话」本地记录（2026-11-24 P3）。
 *
 * hub 只允许 `targetSessionId` 存在于 Agent 例程（提醒类带 target 会被拒），
 * 所以提醒用户手选的会话存本机：key = schedule id，下次进入直接续上。
 */
class RoutineChatPrefs(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun get(scheduleId: String): String? =
        prefs.getString(scheduleId, null)?.takeIf { it.isNotBlank() }

    fun set(scheduleId: String, sessionId: String) {
        prefs.edit().putString(scheduleId, sessionId).apply()
    }

    fun clear(scheduleId: String) {
        prefs.edit().remove(scheduleId).apply()
    }

    private companion object {
        const val PREFS = "hapi_routine_chat_targets"
    }
}
