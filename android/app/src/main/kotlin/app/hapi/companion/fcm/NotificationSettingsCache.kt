package app.hapi.companion.fcm

import app.hapi.companion.feature.settings.NotificationSettings

/**
 * 通知偏好的同步快照（2026-11-03）。
 *
 * `FirebaseMessagingService.onMessageReceived` 不是挂起函数，DataStore 是异步的，
 * 而通知必须在几毫秒内建好。`AppGraph` 在进程启动时收集 [NotificationPrefs] 的
 * 一条流写到这里，发通知时直接读这个 volatile。
 *
 * 冷启动的第一条推送可能读到默认值（全开、锁屏隐私开）：宁可多提醒一次，
 * 也不能因为读设置慢而漏提醒。
 */
object NotificationSettingsCache {
    @Volatile
    var current: NotificationSettings = NotificationSettings()
}
