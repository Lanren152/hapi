package app.hapi.companion.feature.settings

import app.hapi.data.push.PushType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 通知开关的分发规则（2026-11-03，2026-11-25 分类定稿）。
 *
 * 各类事件各管各的：关掉「回复完成」不该连审批提醒一起关掉——那是两件
 * 后果完全不同的事。`task-notification` 并入「回复完成」这一类，未知类型
 * 放行，交给默认渠道。
 */
class NotificationSettingsTest {

    @Test
    fun everyEventIsIndependent() {
        assertFalse(NotificationSettings(ready = false).allows(PushType.READY))
        assertTrue(NotificationSettings(ready = false).allows(PushType.PERMISSION_REQUEST))

        assertFalse(NotificationSettings(permissionRequests = false).allows(PushType.PERMISSION_REQUEST))
        assertTrue(NotificationSettings(permissionRequests = false).allows(PushType.INPUT_REQUEST))

        assertFalse(NotificationSettings(inputRequests = false).allows(PushType.INPUT_REQUEST))
        assertTrue(NotificationSettings(inputRequests = false).allows(PushType.READY))
    }

    @Test
    fun taskNotificationsFollowTheReadySwitch() {
        assertFalse(NotificationSettings(ready = false).allows(PushType.TASK_NOTIFICATION))
        assertTrue(NotificationSettings(ready = true).allows(PushType.TASK_NOTIFICATION))
    }

    @Test
    fun defaultsAllowEverythingAndProtectTheLockScreen() {
        val settings = NotificationSettings()
        PushType.entries.forEach { assertTrue(settings.allows(it)) }
        assertTrue(settings.lockScreenPrivacy)
        assertTrue(settings.replyPreview)
        assertTrue(settings.backgroundNotifications)
        assertTrue(settings.scheduleReminders)
        assertTrue(settings.scheduleFailures)
        assertTrue(settings.scheduleDigest)
    }

    @Test
    fun unknownTypesAreNeverDropped() {
        assertTrue(NotificationSettings(ready = false).allows(null))
    }
}
