package app.hapi.companion.feature.schedule

import android.content.Context

/**
 * 例程「完成后通知」的本地开关（2026-11-24）。
 *
 * hub 的 schedule 契约目前没有 notify 字段（`.strict()` 会拒绝未知键），
 * 这枚偏好只影响本机通知：key = schedule id；没存过就跟随全局「日程提醒」。
 */
class ScheduleNotifyPrefs(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** null = 没设置过（默认通知）。 */
    fun get(scheduleId: String): Boolean? =
        if (prefs.contains(scheduleId)) prefs.getBoolean(scheduleId, true) else null

    fun set(scheduleId: String, enabled: Boolean) {
        prefs.edit().putBoolean(scheduleId, enabled).apply()
    }

    fun clear(scheduleId: String) {
        prefs.edit().remove(scheduleId).apply()
    }

    private companion object {
        const val PREFS = "hapi_schedule_notify"
    }
}
