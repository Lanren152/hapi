package app.hapi.companion.feature.notify

import app.hapi.companion.feature.settings.NotificationSettings
import app.hapi.data.push.PushPayload
import app.hapi.protocol.wire.Schedule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 日程通知的路由与去重（2026-11-25）：digest 独立渠道、失败只发一条、
 * 纯提醒成功不再补完成。
 */
class ScheduleNotifyPolicyTest {

    private class FakeStore : NotifyDedupStore {
        val values = mutableMapOf<String, Long>()
        override fun last(key: String): Long? = values[key]
        override fun put(key: String, atMs: Long) {
            values[key] = atMs
        }
    }

    // --------------------------------------------------------------- routing --

    @Test
    fun `digest routes to its own channel even when reminders are off`() {
        val settings = NotificationSettings(scheduleReminders = false, scheduleDigest = true)
        assertEquals(
            PushPayload.CHANNEL_SCHEDULE_DIGEST,
            ScheduleNotifyPolicy.channel(ScheduleAlertKind.DIGEST, settings),
        )
    }

    @Test
    fun `digest switch off suppresses only the digest`() {
        val settings = NotificationSettings(scheduleDigest = false)
        assertNull(ScheduleNotifyPolicy.channel(ScheduleAlertKind.DIGEST, settings))
        assertEquals(
            PushPayload.CHANNEL_SCHEDULE_REMINDERS,
            ScheduleNotifyPolicy.channel(ScheduleAlertKind.DUE, settings),
        )
        assertEquals(
            PushPayload.CHANNEL_SCHEDULE_FAILURES,
            ScheduleNotifyPolicy.channel(ScheduleAlertKind.FAILED, settings),
        )
    }

    @Test
    fun `failure routes to the failure channel and never to reminders`() {
        val settings = NotificationSettings()
        val channel = ScheduleNotifyPolicy.channel(ScheduleAlertKind.FAILED, settings)
        assertEquals(PushPayload.CHANNEL_SCHEDULE_FAILURES, channel)
        assertTrue(NotificationSettings(scheduleFailures = false).let {
            ScheduleNotifyPolicy.channel(ScheduleAlertKind.FAILED, it) == null
        })
    }

    @Test
    fun `reminders switch covers due and completed`() {
        val off = NotificationSettings(scheduleReminders = false)
        assertNull(ScheduleNotifyPolicy.channel(ScheduleAlertKind.DUE, off))
        assertNull(ScheduleNotifyPolicy.channel(ScheduleAlertKind.COMPLETED, off))
    }

    // ----------------------------------------------------- completion policy --

    @Test
    fun `a failed run never turns into a completion`() {
        // 失败/超时永远走失败通知，即使 runMode 是纯提醒。
        assertTrue(ScheduleNotifyPolicy.shouldNotifyCompletion(Schedule.RUN_MODE_REMINDER, failed = true))
        assertTrue(ScheduleNotifyPolicy.shouldNotifyCompletion(Schedule.RUN_MODE_AGENT, failed = true))
    }

    @Test
    fun `a reminder success is not followed by a completion notification`() {
        assertFalse(ScheduleNotifyPolicy.shouldNotifyCompletion(Schedule.RUN_MODE_REMINDER, failed = false))
        assertTrue(ScheduleNotifyPolicy.shouldNotifyCompletion(Schedule.RUN_MODE_AGENT, failed = false))
        // 旧数据没有 runMode：按非提醒处理，完成通知照发。
        assertTrue(ScheduleNotifyPolicy.shouldNotifyCompletion(null, failed = false))
    }

    // ----------------------------------------------------------------- dedup --

    @Test
    fun `one failure arriving as two events notifies once`() {
        val dedup = ScheduleNotifyDedup(FakeStore())
        val key = ScheduleNotifyPolicy.terminalKey("sched-1")
        // schedule-failed 先到；schedule-run-finished 几毫秒后到（同一次失败）。
        assertTrue(dedup.shouldNotify(key, 1_000L, ScheduleNotifyDedup.TERMINAL_WINDOW_MS))
        assertFalse(dedup.shouldNotify(key, 1_003L, ScheduleNotifyDedup.TERMINAL_WINDOW_MS))
    }

    @Test
    fun `a genuinely later run notifies again`() {
        val dedup = ScheduleNotifyDedup(FakeStore())
        val key = ScheduleNotifyPolicy.terminalKey("sched-1")
        assertTrue(dedup.shouldNotify(key, 1_000L, ScheduleNotifyDedup.TERMINAL_WINDOW_MS))
        assertTrue(dedup.shouldNotify(key, 61_000L, ScheduleNotifyDedup.TERMINAL_WINDOW_MS))
    }

    @Test
    fun `replayed event with the same timestamp notifies once`() {
        val dedup = ScheduleNotifyDedup(FakeStore())
        val key = ScheduleNotifyPolicy.dueKey("sched-1")
        assertTrue(dedup.shouldNotify(key, 5_000L))
        assertFalse(dedup.shouldNotify(key, 5_000L))
    }

    @Test
    fun `digest is marked once per day`() {
        val dedup = ScheduleNotifyDedup(FakeStore())
        assertTrue(dedup.markOnce(ScheduleNotifyPolicy.digestKey("2026-11-25")))
        assertFalse(dedup.markOnce(ScheduleNotifyPolicy.digestKey("2026-11-25")))
        assertTrue(dedup.markOnce(ScheduleNotifyPolicy.digestKey("2026-11-26")))
    }
}
