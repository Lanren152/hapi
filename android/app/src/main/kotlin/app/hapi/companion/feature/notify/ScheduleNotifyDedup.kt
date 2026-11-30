package app.hapi.companion.feature.notify

import android.content.Context

/** 去重状态的窄接口（生产用 SharedPreferences，单测用内存实现）。 */
internal interface NotifyDedupStore {
    /** 该 key 上次通知的时间戳；从未通知过返回 null。 */
    fun last(key: String): Long?
    fun put(key: String, atMs: Long)
}

internal class SharedPrefsDedupStore(
    context: Context,
    prefsName: String,
) : NotifyDedupStore {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override fun last(key: String): Long? =
        if (prefs.contains(key)) prefs.getLong(key, Long.MIN_VALUE) else null

    override fun put(key: String, atMs: Long) {
        prefs.edit().putLong(key, atMs).apply()
    }
}

/**
 * 日程通知去重（2026-11-24，2026-11-25 加终态窗口）。
 *
 * 普通事件按事件时间戳去重：同一个 dueAt/finishedAt 只发一次（SSE 重连
 * 可能重放）。终态额外带 [TERMINAL_WINDOW_MS] 窗口：同一次失败如果从
 * `schedule-failed` 和 `schedule-run-finished` 两条事件各来一遍，时间戳
 * 可能差几毫秒，窗口把它们并成一条。
 */
internal class ScheduleNotifyDedup(private val store: NotifyDedupStore) {

    fun shouldNotify(key: String, atMs: Long, windowMs: Long = 0L): Boolean {
        val last = store.last(key)
        if (last != null) {
            if (atMs <= last) return false
            if (windowMs > 0 && atMs - last < windowMs) return false
        }
        store.put(key, atMs)
        return true
    }

    /** 只发一次（每日汇总：同一天重放不再发）。 */
    fun markOnce(key: String, atMs: Long = System.currentTimeMillis()): Boolean {
        if (store.last(key) != null) return false
        store.put(key, atMs)
        return true
    }

    companion object {
        /** 同一次运行的两条终态事件通常相隔毫秒级；5 秒足够并掉。 */
        const val TERMINAL_WINDOW_MS = 5_000L
    }
}
