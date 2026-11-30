package app.hapi.companion.feature.schedule

import app.hapi.protocol.wire.Schedule

/** 任务页两档（2026-11-25）：进行中 / 已停用（含已隐藏）。 */
enum class ScheduleScope {
    ACTIVE,
    PAUSED,
}

/**
 * 自动化任务分类（206）：Windows 的「登录触发」和「间隔触发」属于后台服务，
 * 主列表默认隐藏；其余（含所有手填 / Agent 任务）都算自动化任务。
 */
enum class ScheduleSurface {
    AUTOMATION,
    BACKGROUND_SERVICE,
}

fun Schedule.surface(): ScheduleSurface = when {
    isWindows && (kind == Schedule.KIND_LOGON || kind == Schedule.KIND_INTERVAL) ->
        ScheduleSurface.BACKGROUND_SERVICE

    else -> ScheduleSurface.AUTOMATION
}

/** 主列表输入：默认只给自动化任务；开关打开时才带上后台服务。 */
fun List<Schedule>.forMainList(showBackgroundServices: Boolean): List<Schedule> =
    if (showBackgroundServices) {
        this
    } else {
        filter { it.surface() == ScheduleSurface.AUTOMATION }
    }

/** 列表行的一眼类型：Agent 任务 / Windows 任务 / 提醒 / 产出报告。 */
enum class ScheduleRowKind {
    AGENT,
    WINDOWS,
    REMINDER,
    REPORT,
}

/**
 * 行的类型投影。[hasReport] 独立于主类型：Agent 和 Windows 任务也可能有产出，
 * 列表用第二个小标记表达，不把主类型挤掉。
 */
data class ScheduleRowType(
    val kind: ScheduleRowKind,
    val hasReport: Boolean,
)

fun Schedule.rowType(): ScheduleRowType {
    val hasReport = !outputPath.isNullOrBlank() || followUp?.hasAny == true
    val kind = when {
        isWindows -> ScheduleRowKind.WINDOWS
        isAgentRoutine -> ScheduleRowKind.AGENT
        hasReport -> ScheduleRowKind.REPORT
        else -> ScheduleRowKind.REMINDER
    }
    return ScheduleRowType(kind = kind, hasReport = hasReport)
}

/**
 * 任务列表分档（209）：已隐藏行单独成档，行主操作是「恢复」。
 * 隐藏不看后台服务开关；开关只决定未隐藏的后台服务是否进列表。
 * 已隐藏行不再重复出现在其它档里。
 */
data class ScheduleListBuckets(
    val active: List<Schedule> = emptyList(),
    val paused: List<Schedule> = emptyList(),
    val backgroundActive: List<Schedule> = emptyList(),
    val backgroundPaused: List<Schedule> = emptyList(),
    val hidden: List<Schedule> = emptyList(),
)

fun scheduleListBuckets(
    all: List<Schedule>,
    query: String,
    showBackgroundServices: Boolean,
): ScheduleListBuckets {
    val hidden = all
        .filter { it.ignored && scheduleMatchesQuery(it, query) }
        .sortedBy { it.displayTitle() }
    val visible = all.filter { !it.ignored }
    val foreground = visible
        .filter { it.surface() == ScheduleSurface.AUTOMATION }
        .filter { scheduleMatchesQuery(it, query) }
    val background = if (showBackgroundServices) {
        visible
            .filter { it.surface() == ScheduleSurface.BACKGROUND_SERVICE }
            .filter { scheduleMatchesQuery(it, query) }
    } else {
        emptyList()
    }
    return ScheduleListBuckets(
        active = foreground.filter { it.enabled },
        paused = foreground
            .filter { !it.enabled }
            .sortedBy { it.displayTitle() },
        backgroundActive = background
            .filter { it.enabled }
            .sortedBy { it.displayTitle() },
        backgroundPaused = background
            .filter { !it.enabled }
            .sortedBy { it.displayTitle() },
        hidden = hidden,
    )
}

/** 行内主操作（白话动词）。停用始终在 ⋯ 里，不做行内主操作。 */
enum class SchedulePrimaryAction {
    NONE,
    SEE_REASON,
    START,
    VIEW,
    RESTORE,
}

fun schedulePrimaryAction(state: ScheduleRowState): SchedulePrimaryAction = when (state) {
    ScheduleRowState.FAILED -> SchedulePrimaryAction.SEE_REASON
    ScheduleRowState.DISABLED -> SchedulePrimaryAction.START
    ScheduleRowState.RUNNING -> SchedulePrimaryAction.VIEW
    ScheduleRowState.IGNORED -> SchedulePrimaryAction.RESTORE
    ScheduleRowState.NORMAL -> SchedulePrimaryAction.NONE
}

/** 行状态（决定行内主操作与状态章）。 */
enum class ScheduleRowState {
    IGNORED,
    FAILED,
    DISABLED,
    RUNNING,
    NORMAL,
}

const val WIN_TASK_RUNNING_RESULT: Long = 267009L
const val WIN_TASK_NEVER_RUN_RESULT: Long = 267011L
const val WIN_TASK_STOPPED_RESULT: Long = 267014L
const val WIN_TASK_TERMINATED_RESULT: Long = 3221225786L

/** 常见 Windows 失败码的人话分类（T-03）；原始码只留在技术信息。 */
enum class WindowsFailureKind {
    FILE_IN_USE,
    ACCESS_DENIED,
    TASK_REFUSED,
    SCRIPT,
    GENERIC,
}

fun windowsFailureKind(result: Long): WindowsFailureKind = when (result) {
    2147942432L -> WindowsFailureKind.FILE_IN_USE // 0x80070020
    2147942405L -> WindowsFailureKind.ACCESS_DENIED // 0x80070005
    2147946720L -> WindowsFailureKind.TASK_REFUSED // 0x800710E0
    1L -> WindowsFailureKind.SCRIPT
    else -> WindowsFailureKind.GENERIC
}

/** Windows 失败语义：0 成功、运行中/未运行/已停止之外的非零都算失败。 */
fun windowsResultFailed(result: Long?): Boolean =
    result != null && result != 0L &&
        result != WIN_TASK_RUNNING_RESULT &&
        result != WIN_TASK_NEVER_RUN_RESULT &&
        result != WIN_TASK_STOPPED_RESULT &&
        result != WIN_TASK_TERMINATED_RESULT

fun scheduleRowState(schedule: Schedule, runningSince: Long?): ScheduleRowState = when {
    schedule.ignored -> ScheduleRowState.IGNORED
    !schedule.enabled -> ScheduleRowState.DISABLED
    runningSince != null || schedule.lastResult == WIN_TASK_RUNNING_RESULT -> ScheduleRowState.RUNNING
    windowsResultFailed(schedule.lastResult) -> ScheduleRowState.FAILED
    else -> ScheduleRowState.NORMAL
}

/** 需处理：已启用且失败，或已启用但明显错过 nextAt。停用是用户的显式选择，不算待办。 */
fun scheduleNeedsAttention(schedule: Schedule, serverNow: Long): Boolean {
    if (schedule.ignored || !schedule.enabled) return false
    if (windowsResultFailed(schedule.lastResult)) return true
    val nextAt = schedule.nextAt ?: return false
    return serverNow - nextAt > Schedule.MISSED_GRACE_MS
}

fun scheduleMatchesScope(schedule: Schedule, scope: ScheduleScope, serverNow: Long): Boolean =
    when (scope) {
        ScheduleScope.ACTIVE -> !schedule.ignored && schedule.enabled
        ScheduleScope.PAUSED -> schedule.ignored || !schedule.enabled
    }

/** 需要处理条：只数进行中的失败/错过任务。 */
fun needsAttentionCount(schedules: List<Schedule>, serverNow: Long): Int =
    schedules.count { scheduleNeedsAttention(it, serverNow) }

/** 搜索命中：别名/技术名/用途。 */
fun scheduleMatchesQuery(schedule: Schedule, query: String): Boolean {
    val needle = query.trim()
    if (needle.isEmpty()) return true
    val haystack = listOf(
        schedule.displayTitle(),
        schedule.title,
        schedule.description.orEmpty(),
    ).joinToString("\n")
    return haystack.contains(needle, ignoreCase = true)
}

/** 来源标签只在列表存在混合来源时显示。 */
fun showSourceBadges(schedules: List<Schedule>): Boolean =
    schedules.map { it.source }.distinct().size > 1

// ------------------------------------------------------------ 批量模式 --

/** 批量动作（2026-11-25）：只允许可逆的启停 / 收纳恢复，不提供批量运行、删除。 */
enum class ScheduleBatchAction {
    ENABLE,
    DISABLE,
    IGNORE,
    RESTORE,
}

/** 选中集合里真正会被该动作处理的行（例如「启用」只处理已停用的）。 */
fun batchTargets(action: ScheduleBatchAction, selected: List<Schedule>): List<Schedule> =
    when (action) {
        ScheduleBatchAction.ENABLE -> selected.filter { !it.enabled }
        ScheduleBatchAction.DISABLE -> selected.filter { it.enabled }
        ScheduleBatchAction.IGNORE -> selected.filter { !it.ignored }
        ScheduleBatchAction.RESTORE -> selected.filter { it.ignored }
    }

fun batchActionAvailable(action: ScheduleBatchAction, selected: List<Schedule>): Boolean =
    batchTargets(action, selected).isNotEmpty()

/**
 * 右滑只承载收纳 / 恢复（§2.3 方案 B）：返回该行唯一允许的滑动动作。
 */
fun swipeAction(schedule: Schedule): ScheduleBatchAction =
    if (schedule.ignored) ScheduleBatchAction.RESTORE else ScheduleBatchAction.IGNORE

// ------------------------------------------------------ 长期未用建议 --

const val DAY_MS: Long = 24L * 60L * 60L * 1000L

/** 停用 ≥30 天，或启用但 ≥60 天没有运行记录。 */
const val STALE_DISABLED_DAYS: Int = 30
const val STALE_UNRUN_DAYS: Int = 60

/** 建议条数与审阅清单的最低门槛：少于 3 条不打扰。 */
const val STALE_MIN_SUGGESTIONS: Int = 3

enum class StaleReason {
    DISABLED,
    UNRUN,
}

data class StaleSuggestion(
    val schedule: Schedule,
    val reason: StaleReason,
    val days: Int,
)

/**
 * 长期未用判定（§5.2）。失败、需处理、运行中、已收纳、有 pending 命令的行
 * 永远不进建议——避免把需要处理的东西藏起来。
 */
fun staleSuggestion(
    schedule: Schedule,
    serverNow: Long,
    pendingIds: Set<String> = emptySet(),
): StaleSuggestion? {
    if (schedule.ignored) return null
    if (schedule.id in pendingIds) return null
    if (schedule.lastResult == WIN_TASK_RUNNING_RESULT) return null
    if (windowsResultFailed(schedule.lastResult)) return null
    if (scheduleNeedsAttention(schedule, serverNow)) return null

    val reason: StaleReason
    val reference: Long?
    // Windows 镜像的 updatedAt 由采集器每次快照刷新，不能当作“用户最近动过”；
    // 只有手填行才用 updatedAt，Windows 只看 lastRunAt。
    val userEdited = if (schedule.isWindows) null else schedule.updatedAt.takeIf { it > 0L }
    if (!schedule.enabled) {
        reason = StaleReason.DISABLED
        // 用户最近一次动过它的时间：运行、收纳、编辑，取可用值里最新的。
        reference = listOfNotNull(
            schedule.lastRunAt,
            schedule.ignoredAt,
            userEdited,
        ).maxOrNull()
    } else {
        reason = StaleReason.UNRUN
        reference = schedule.lastRunAt ?: userEdited
    }
    if (reference == null || reference <= 0L) return null

    val days = ((serverNow - reference) / DAY_MS).toInt()
    val threshold = if (reason == StaleReason.DISABLED) STALE_DISABLED_DAYS else STALE_UNRUN_DAYS
    return if (days >= threshold) StaleSuggestion(schedule, reason, days) else null
}

fun staleSuggestions(
    schedules: List<Schedule>,
    serverNow: Long,
    pendingIds: Set<String> = emptySet(),
): List<StaleSuggestion> = schedules.mapNotNull { staleSuggestion(it, serverNow, pendingIds) }
