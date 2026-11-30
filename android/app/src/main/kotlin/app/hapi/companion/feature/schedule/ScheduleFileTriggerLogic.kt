package app.hapi.companion.feature.schedule

import app.hapi.protocol.wire.FileTrigger
import app.hapi.protocol.wire.Schedule

/** 文件变化触发只属于 Agent 任务；Windows 镜像任务由电脑侧自己管理。 */
fun scheduleSupportsFileTrigger(schedule: Schedule): Boolean =
    !schedule.isWindows && schedule.runMode == Schedule.RUN_MODE_AGENT

/** 表单校验结果；字段名为 true 表示该字段有错。 */
data class FileTriggerFormErrors(
    val path: Boolean = false,
    val pattern: Boolean = false,
    val events: Boolean = false,
    val debounce: Boolean = false,
) {
    val any: Boolean get() = path || pattern || events || debounce
}

/** 路径/规则非空、事件合法且至少一个、防抖 1–60 秒。 */
fun fileTriggerFormErrors(
    path: String,
    pattern: String,
    events: Set<String>,
    debounceSecondsText: String,
): FileTriggerFormErrors {
    val seconds = debounceSecondsText.trim().toIntOrNull()
    return FileTriggerFormErrors(
        path = path.isBlank(),
        pattern = pattern.isBlank(),
        events = events.isEmpty() || events.any { it !in FileTrigger.EVENT_VALUES },
        debounce = seconds == null || seconds !in 1..60,
    )
}

/** 校验通过时构造请求；事件按 created/modified/deleted 固定顺序提交。 */
fun buildFileTrigger(
    path: String,
    pattern: String,
    events: Set<String>,
    debounceSecondsText: String,
    enabled: Boolean,
): FileTrigger? {
    if (fileTriggerFormErrors(path, pattern, events, debounceSecondsText).any) return null
    val seconds = debounceSecondsText.trim().toInt()
    return FileTrigger(
        path = path.trim(),
        pattern = pattern.trim(),
        events = FileTrigger.EVENT_VALUES.filter { it in events },
        debounceMs = seconds * 1_000,
        enabled = enabled,
    )
}
