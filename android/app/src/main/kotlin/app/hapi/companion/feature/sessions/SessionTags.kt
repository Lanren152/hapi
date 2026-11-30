package app.hapi.companion.feature.sessions

/**
 * 会话标记（2026-11-25）：防止把任务管家 / 任务目标会话误删。
 *
 * 数据全部来自本机已有信息：
 * - 管家会话 id 来自 ScheduleButlerStore；
 * - 任务目标会话来自日程列表的 `targetSessionId`；
 * - 运行记录会话来自本进程打开过的运行历史（[ScheduleListStore.runSessionIds]）。
 */
enum class SessionTag {
    BUTLER,
    TASK,
}

fun sessionTagFor(
    sessionId: String,
    butlerSessionId: String?,
    taskTargetIds: Set<String>,
    runSessionIds: Set<String> = emptySet(),
): SessionTag? = when {
    sessionId == butlerSessionId -> SessionTag.BUTLER
    sessionId in taskTargetIds || sessionId in runSessionIds -> SessionTag.TASK
    else -> null
}

/** 由日程列表 + 管家 prefs + 本进程运行记录，算出有标记的会话。 */
fun buildSessionTags(
    schedules: List<app.hapi.protocol.wire.Schedule>,
    butlerSessionId: String?,
    runSessionIds: Set<String> = emptySet(),
): Map<String, SessionTag> {
    val targets = schedules.mapNotNull { it.targetSessionId }.toSet()
    return (targets + runSessionIds + listOfNotNull(butlerSessionId))
        .mapNotNull { id ->
            sessionTagFor(id, butlerSessionId, targets, runSessionIds)?.let { id to it }
        }
        .toMap()
}
