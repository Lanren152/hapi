package app.hapi.companion.feature.settings

import app.hapi.data.push.PushPayload
import app.hapi.data.push.PushType
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 通知开关的纯逻辑单测（2026-11-25）：App 开关抑制发送、六类分类互相
 * 独立、task-notification 归入「回复完成」。
 */
class NotificationSettingsRoutingTest {

    @Test
    fun `each app switch suppresses only its own event`() {
        assertFalse(NotificationSettings(permissionRequests = false).allows(PushType.PERMISSION_REQUEST))
        assertTrue(NotificationSettings(permissionRequests = false).allows(PushType.INPUT_REQUEST))
        assertTrue(NotificationSettings(permissionRequests = false).allows(PushType.READY))

        assertFalse(NotificationSettings(inputRequests = false).allows(PushType.INPUT_REQUEST))
        assertTrue(NotificationSettings(inputRequests = false).allows(PushType.PERMISSION_REQUEST))

        assertFalse(NotificationSettings(ready = false).allows(PushType.READY))
        assertFalse(NotificationSettings(ready = false).allows(PushType.TASK_NOTIFICATION))
        assertTrue(NotificationSettings(ready = false).allows(PushType.INPUT_REQUEST))
    }

    @Test
    fun `unknown types are never suppressed by category switches`() {
        val settings = NotificationSettings(
            permissionRequests = false,
            inputRequests = false,
            ready = false,
        )
        assertTrue(settings.allows(null))
    }

    @Test
    fun `schedule channels have independent switches`() {
        val remindersOff = NotificationSettings(scheduleReminders = false)
        assertFalse(remindersOff.allowsScheduleChannel(PushPayload.CHANNEL_SCHEDULE_REMINDERS))
        assertTrue(remindersOff.allowsScheduleChannel(PushPayload.CHANNEL_SCHEDULE_FAILURES))
        assertTrue(remindersOff.allowsScheduleChannel(PushPayload.CHANNEL_SCHEDULE_DIGEST))

        val failuresOff = NotificationSettings(scheduleFailures = false)
        assertFalse(failuresOff.allowsScheduleChannel(PushPayload.CHANNEL_SCHEDULE_FAILURES))
        assertTrue(failuresOff.allowsScheduleChannel(PushPayload.CHANNEL_SCHEDULE_REMINDERS))
        assertTrue(failuresOff.allowsScheduleChannel(PushPayload.CHANNEL_SCHEDULE_DIGEST))

        val digestOff = NotificationSettings(scheduleDigest = false)
        assertFalse(digestOff.allowsScheduleChannel(PushPayload.CHANNEL_SCHEDULE_DIGEST))
        assertTrue(digestOff.allowsScheduleChannel(PushPayload.CHANNEL_SCHEDULE_REMINDERS))
        assertTrue(digestOff.allowsScheduleChannel(PushPayload.CHANNEL_SCHEDULE_FAILURES))
    }

    @Test
    fun `unknown schedule channel is allowed`() {
        assertTrue(NotificationSettings().allowsScheduleChannel("mystery_channel"))
    }
}
