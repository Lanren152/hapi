package app.hapi.companion.feature.settings

import app.hapi.data.push.PushType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 通知开关的分发规则（2026-11-03）。
 *
 * 四个事件各管各的：关掉「回复完成」不该连审批提醒一起关掉——那是两件
 * 后果完全不同的事。未知类型放行，交给系统通道。
 */
class NotificationSettingsTest {

    @Test
    fun everyEventIsIndependent() {
        assertFalse(NotificationSettings(ready = false).allows(PushType.READY))
        assertTrue(NotificationSettings(ready = false).allows(PushType.PERMISSION_REQUEST))

        assertFalse(NotificationSettings(permissionRequests = false).allows(PushType.PERMISSION_REQUEST))
        assertTrue(NotificationSettings(permissionRequests = false).allows(PushType.INPUT_REQUEST))

        assertFalse(NotificationSettings(inputRequests = false).allows(PushType.INPUT_REQUEST))
        assertTrue(NotificationSettings(inputRequests = false).allows(PushType.TASK_NOTIFICATION))

        assertFalse(NotificationSettings(taskNotifications = false).allows(PushType.TASK_NOTIFICATION))
        assertTrue(NotificationSettings(taskNotifications = false).allows(PushType.READY))
    }

    @Test
    fun defaultsAllowEverythingAndProtectTheLockScreen() {
        val settings = NotificationSettings()
        PushType.entries.forEach { assertTrue(settings.allows(it)) }
        assertTrue(settings.lockScreenPrivacy)
        assertTrue(settings.replyPreview)
    }

    @Test
    fun unknownTypesAreNeverDropped() {
        assertTrue(NotificationSettings(ready = false, taskNotifications = false).allows(null))
    }
}
