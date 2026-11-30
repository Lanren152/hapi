package app.hapi.companion.feature.schedule

import app.hapi.protocol.wire.EventTrigger
import app.hapi.protocol.wire.Schedule

/** 事件日志触发只属于 Agent 任务；Windows 镜像任务不走这里。 */
fun scheduleSupportsEventTrigger(schedule: Schedule): Boolean =
    !schedule.isWindows && schedule.runMode == Schedule.RUN_MODE_AGENT

data class EventTriggerFormErrors(
    val logName: Boolean = false,
    val eventId: Boolean = false,
    val cooldown: Boolean = false,
) {
    val any: Boolean get() = logName || eventId || cooldown
}

/** 日志名非空；事件 ID 可空，填了就必须是 0–65535；冷却 1–3600 秒。 */
fun eventTriggerFormErrors(
    logName: String,
    eventIdText: String,
    cooldownSecondsText: String,
): EventTriggerFormErrors {
    val idText = eventIdText.trim()
    val eventIdValid = idText.isEmpty() || idText.toIntOrNull()?.let { it in 0..65535 } == true
    val seconds = cooldownSecondsText.trim().toIntOrNull()
    return EventTriggerFormErrors(
        logName = logName.isBlank(),
        eventId = !eventIdValid,
        cooldown = seconds == null || seconds !in 1..3600,
    )
}

/** 校验通过时构造请求；provider 空串归一成 null，level 必须属于契约枚举。 */
fun buildEventTrigger(
    logName: String,
    provider: String,
    eventIdText: String,
    level: String?,
    cooldownSecondsText: String,
    enabled: Boolean,
): EventTrigger? {
    if (eventTriggerFormErrors(logName, eventIdText, cooldownSecondsText).any) return null
    if (level != null && level !in EventTrigger.LEVEL_VALUES) return null
    val seconds = cooldownSecondsText.trim().toInt()
    return EventTrigger(
        logName = logName.trim(),
        provider = provider.trim().takeIf { it.isNotEmpty() },
        eventId = eventIdText.trim().toIntOrNull(),
        level = level,
        cooldownMs = seconds * 1_000,
        enabled = enabled,
    )
}
