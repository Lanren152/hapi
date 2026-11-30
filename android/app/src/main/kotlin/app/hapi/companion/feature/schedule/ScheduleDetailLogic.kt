package app.hapi.companion.feature.schedule

import app.hapi.protocol.chat.NormalizedAgentContent
import app.hapi.protocol.chat.NormalizedMessage
import app.hapi.protocol.chat.normalizeDecryptedMessage
import app.hapi.protocol.wire.DecryptedMessage
import app.hapi.protocol.wire.RoutineResult
import app.hapi.protocol.wire.RoutineResultOutcome
import app.hapi.protocol.wire.Schedule
import app.hapi.protocol.wire.ScheduleFollowUp
import app.hapi.protocol.wire.ScheduleRun
import app.hapi.protocol.wire.SessionSummary
import java.time.OffsetDateTime
import java.util.Locale

/**
 * 任务详情页（2026-11-26）的纯逻辑：卡片选择、回复节选、产出列表、
 * 运行位置与诊断去处。全部可在 JVM 单测里覆盖，Compose 只负责渲染。
 */

/** 「最近结果」按任务性质分三种卡片。 */
enum class ScheduleResultCard {
    /** Agent 例程：只展示一次主结果，优先最新回复，缺失时用运行摘要。 */
    AGENT,

    /** Windows 任务或有产出目录：今日新增 + 最近文件 + 待办标签。 */
    OUTPUT,

    /** 纯提醒：明说没有产出。 */
    REMINDER,
}

fun scheduleResultCard(schedule: Schedule): ScheduleResultCard = when {
    schedule.isAgentRoutine -> ScheduleResultCard.AGENT
    schedule.isWindows || !schedule.outputPath.isNullOrBlank() || schedule.followUp != null ->
        ScheduleResultCard.OUTPUT

    else -> ScheduleResultCard.REMINDER
}

/** 详情头部的「上次成功」：运行历史优先，Windows 行退回 LastTaskResult。 */
fun lastSuccessAt(schedule: Schedule, runs: List<ScheduleRun>): Long? =
    runs.firstOrNull { it.status == ScheduleRun.STATUS_SUCCESS }?.startedAt
        ?: schedule.lastRunAt?.takeIf { schedule.lastResult == 0L }

/**
 * 运行窗口：优先任务上绑定的会话；「自动（首次运行创建）」的任务在
 * 第一次运行后由 hub 写回 targetSessionId，历史记录里的 sessionId 是兜底。
 */
fun runWindowSessionId(schedule: Schedule, runs: List<ScheduleRun>): String? =
    schedule.targetSessionId?.takeIf { it.isNotBlank() }
        ?: runs.firstNotNullOfOrNull { it.sessionId?.takeIf(String::isNotBlank) }

/** 自动工作窗口：hub 用 routineScheduleId 标记，主会话列表里仍隐藏。 */
fun routineWorkspaceForSchedule(
    scheduleId: String,
    sessions: List<SessionSummary>,
    targetSessionId: String? = null,
): SessionSummary? = sessions.firstOrNull { session ->
    session.metadata?.routineWorkspace == true &&
        session.metadata?.routineScheduleId == scheduleId
} ?: targetSessionId
    ?.takeIf { it.isNotBlank() }
    ?.let { id -> sessions.firstOrNull { it.id == id && it.metadata?.routineWorkspace == true } }

/** 自动工作窗口的直接子任务；保留归档记录用于追溯，按更新时间倒序。 */
fun routineChildTasks(
    workspace: SessionSummary?,
    sessions: List<SessionSummary>,
): List<SessionSummary> = workspace?.let { parent ->
    sessions.filter { session ->
        session.metadata?.parentSessionId == parent.id
    }.sortedByDescending { it.updatedAt }
}.orEmpty()

/** 「后台任务派发了 N 个」只数未归档子任务；归档记录仍保留在展开列表里追溯。 */
fun routineChildTaskCount(
    workspace: SessionSummary?,
    sessions: List<SessionSummary>,
): Int = routineChildTasks(workspace, sessions).count { session ->
    session.metadata?.lifecycleState != "archived"
}

/** 自动工作窗口优先；没有 routine 标记时回退原有 target/run 窗口逻辑。 */
fun detailWindowSessionId(
    schedule: Schedule,
    runs: List<ScheduleRun>,
    sessions: List<SessionSummary>,
): String? = routineWorkspaceForSchedule(schedule.id, sessions, schedule.targetSessionId)?.id
    ?: runWindowSessionId(schedule, runs)

/**
 * 详情主结果只认「最新一次成功运行」携带的 routine-result。
 * 最新 run 失败/超时/运行中时返回 null，禁止继承上一次成功的结果。
 */
fun routineResultForDisplay(runs: List<ScheduleRun>): RoutineResult? {
    val latest = runs.firstOrNull() ?: return null
    if (latest.status != ScheduleRun.STATUS_SUCCESS) return null
    return latest.result
}

/** 历史行：有 routine-result 用 conclusion/outcome；没有时回退 summary。 */
data class ScheduleRunHistoryContent(
    val conclusion: String? = null,
    val outcome: RoutineResultOutcome? = null,
    val fallbackSummary: String? = null,
)

fun scheduleRunHistoryContent(run: ScheduleRun): ScheduleRunHistoryContent {
    val result = run.result
    return if (result != null) {
        ScheduleRunHistoryContent(
            conclusion = result.conclusion.takeIf { it.isNotBlank() },
            outcome = result.outcome,
        )
    } else {
        ScheduleRunHistoryContent(
            fallbackSummary = run.summary?.takeIf { it.isNotBlank() },
        )
    }
}

/** routine-result 的 ISO offset 时间转 epoch ms；格式异常时返回 null。 */
fun routineGeneratedAtMillis(generatedAt: String): Long? = runCatching {
    OffsetDateTime.parse(generatedAt).toInstant().toEpochMilli()
}.getOrNull()

// ------------------------------------------------------------ 回复节选 --

const val REPLY_EXCERPT_MAX_CHARS: Int = 300
const val REPLY_EXCERPT_MAX_LINES: Int = 6

/**
 * 最新 Agent 回复的节选：去 Markdown、压空行，最多 6 行 / 300 字，
 * 超了加省略号。纯空白 / 纯附件回复返回 null（页面显示「还没有回复」）。
 */
fun agentReplyExcerpt(raw: String?): String? {
    val cleaned = raw?.let(::stripMarkdown)?.trim().orEmpty()
    if (cleaned.isEmpty()) return null
    val allLines = cleaned.lineSequence().filter { it.isNotBlank() }.toList()
    if (allLines.isEmpty()) return null
    val kept = allLines.take(REPLY_EXCERPT_MAX_LINES).joinToString("\n")
    val overChars = kept.length > REPLY_EXCERPT_MAX_CHARS
    val truncated = overChars || allLines.size > REPLY_EXCERPT_MAX_LINES
    val body = if (overChars) kept.take(REPLY_EXCERPT_MAX_CHARS).trimEnd() else kept
    return if (truncated) "$body…" else body
}

/**
 * 摘要与最新回复是否在说同一件事。
 *
 * 去掉 Markdown、空白和标点后比较；完全相同、短文本被长文本包含，或前 85%
 * 相同都算重复。短于 20 字的文本不做模糊匹配，避免「完成」「失败」这类短句误伤。
 */
fun resultTextsOverlap(first: String?, second: String?): Boolean {
    val a = resultTextKey(first) ?: return false
    val b = resultTextKey(second) ?: return false
    if (a == b) return true
    val shorter = if (a.length <= b.length) a else b
    val longer = if (a.length <= b.length) b else a
    if (shorter.length < 20) return false
    if (longer.contains(shorter)) return true
    var prefix = 0
    while (prefix < shorter.length && shorter[prefix] == longer[prefix]) prefix++
    return prefix >= 20 && prefix.toDouble() / shorter.length >= 0.85
}

private fun resultTextKey(raw: String?): String? = raw
    ?.let(::stripMarkdown)
    ?.lowercase()
    ?.replace(Regex("[\\s\\p{Punct}，。！？；：、]+"), "")
    ?.takeIf { it.isNotEmpty() }

/**
 * 把 Markdown 压成能直接读的纯文本：去掉代码围栏行、图片/链接语法、
 * 行内反引号、标题/引用/列表记号、强调符号与 HTML 标签，保留代码内容。
 */
fun stripMarkdown(text: String): String {
    var value = text.replace("\r\n", "\n")
    value = value.lineSequence()
        .filterNot { line ->
            val trimmed = line.trimStart()
            trimmed.startsWith("```") || trimmed.startsWith("~~~")
        }
        .joinToString("\n")
    value = value.replace(Regex("!\\[([^\\]]*)]\\([^)]*\\)"), "$1")
    value = value.replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
    value = value.replace(Regex("`([^`]+)`"), "$1")
    value = value.replace(Regex("(?m)^\\s{0,3}#{1,6}\\s+"), "")
    value = value.replace(Regex("(?m)^\\s{0,3}>\\s?"), "")
    value = value.replace(Regex("(?m)^\\s*[-*+]\\s+"), "")
    value = value.replace(Regex("(?m)^\\s*\\d+[.)]\\s+"), "")
    value = value.replace("**", "").replace("__", "")
    value = value.replace(Regex("<[^>]+>"), "")
    return value.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")
        .replace(Regex("[ \\t]{2,}"), " ")
}

/**
 * 最新 Agent 回复的节选：从最新一页消息里倒着找第一条非 sidechain 的
 * Agent 文本，去 Markdown 后截断。纯附件回复 / 没有回复返回 null。
 */
fun latestAgentText(messages: List<DecryptedMessage>, since: Long? = null): String? =
    messages.asReversed().firstNotNullOfOrNull { message ->
        if (since != null && message.createdAt < since) return@firstNotNullOfOrNull null
        val normalized = normalizeDecryptedMessage(message) as? NormalizedMessage.Agent
            ?: return@firstNotNullOfOrNull null
        if (normalized.isSidechain) return@firstNotNullOfOrNull null
        val text = normalized.content
            .filterIsInstance<NormalizedAgentContent.Text>()
            .joinToString("\n") { it.text }
        agentReplyExcerpt(text)
    }

// ------------------------------------------------------------ 产出列表 --

/** 一个产出文件在详情里的展示文本。 */
data class RecentOutputDisplay(
    val name: String,
    val timeText: String,
    val sizeText: String,
)

/**
 * followUp.recentOutputs 的展示投影。旧 hub 不返回该字段 / 文件名为空
 * 时返回空列表，页面只保留「今日新增」数量，不崩。
 *
 * inline：页面传进来的 timeText 会调用 @Composable 的日期标签，必须内联
 * 才能保留组合上下文。
 */
inline fun recentOutputDisplays(
    followUp: ScheduleFollowUp?,
    timeText: (Long) -> String,
    sizeText: (Long) -> String = ::formatOutputSize,
    limit: Int = 3,
): List<RecentOutputDisplay> =
    followUp?.recentOutputs.orEmpty()
        .filter { it.name.isNotBlank() }
        .take(limit)
        .map { output ->
            RecentOutputDisplay(
                name = output.name,
                timeText = timeText(output.modifiedAt),
                sizeText = sizeText(output.size),
            )
        }

/** 文件大小：B / KB / MB / GB，10 以下保留一位小数。 */
fun formatOutputSize(bytes: Long): String = when {
    bytes < 0 -> "—"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> {
        val kb = bytes / 1024.0
        if (kb >= 10.0) "${bytes / 1024L} KB" else String.format(Locale.ROOT, "%.1f KB", kb)
    }

    bytes < 1024L * 1024L * 1024L -> {
        val mb = bytes / (1024.0 * 1024.0)
        if (mb >= 10.0) {
            "${bytes / (1024L * 1024L)} MB"
        } else {
            String.format(Locale.ROOT, "%.1f MB", mb)
        }
    }

    else -> String.format(Locale.ROOT, "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
}

// ------------------------------------------------------------ 运行位置 --

/** 表单「运行位置」：自动建运行窗口 / 指定已有会话。 */
enum class ScheduleRunTarget {
    AUTO,
    SESSION,
}

/** 新建默认自动；编辑时已有绑定会话就显示「指定会话」。 */
fun initialRunTarget(schedule: Schedule?): ScheduleRunTarget =
    if (schedule?.targetSessionId.isNullOrBlank()) ScheduleRunTarget.AUTO else ScheduleRunTarget.SESSION

/** 只有选了「指定会话」才要求选出会话；自动分支允许 targetSessionId = null。 */
fun targetSelectionMissing(target: ScheduleRunTarget, targetSessionId: String?): Boolean =
    target == ScheduleRunTarget.SESSION && targetSessionId.isNullOrBlank()

// ---------------------------------------------------------- 诊断去处 --

/** 诊断固定发给任务助手；未绑定就返回 NeedsSetup，由页面引导一次。 */
sealed interface DiagnoseDestination {
    data class Butler(val sessionId: String) : DiagnoseDestination
    data object NeedsSetup : DiagnoseDestination
}

fun diagnoseDestination(butlerSessionId: String?): DiagnoseDestination =
    butlerSessionId?.takeIf { it.isNotBlank() }
        ?.let { DiagnoseDestination.Butler(it) }
        ?: DiagnoseDestination.NeedsSetup

// ------------------------------------------------------------ 状态章 --

/** 详情头部的状态章：短词，不带「上次 X」的时间后缀。 */
enum class ScheduleDetailStatus {
    IGNORED,
    DISABLED,
    RUNNING,
    FAILED,
    NEEDS_ATTENTION,
    SUCCESS,
    STOPPED,
    NEVER_RUN,
}

fun scheduleDetailStatus(
    schedule: Schedule,
    runs: List<ScheduleRun>,
    runningSince: Long?,
    serverNow: Long,
): ScheduleDetailStatus {
    if (schedule.ignored) return ScheduleDetailStatus.IGNORED
    if (!schedule.enabled) return ScheduleDetailStatus.DISABLED
    val latest = runs.firstOrNull()
    if (runningSince != null ||
        latest?.status == ScheduleRun.STATUS_RUNNING ||
        schedule.lastResult == WIN_TASK_RUNNING_RESULT
    ) {
        return ScheduleDetailStatus.RUNNING
    }
    val failed = latest?.let {
        it.status == ScheduleRun.STATUS_FAILED || it.status == ScheduleRun.STATUS_TIMEOUT
    } ?: windowsResultFailed(schedule.lastResult)
    if (failed) return ScheduleDetailStatus.FAILED
    val nextAt = schedule.nextAt
    if (nextAt != null && serverNow - nextAt > Schedule.MISSED_GRACE_MS) {
        return ScheduleDetailStatus.NEEDS_ATTENTION
    }
    if (latest?.status == ScheduleRun.STATUS_SUCCESS || schedule.lastResult == 0L) {
        return ScheduleDetailStatus.SUCCESS
    }
    if (schedule.lastResult == WIN_TASK_STOPPED_RESULT ||
        schedule.lastResult == WIN_TASK_TERMINATED_RESULT
    ) {
        return ScheduleDetailStatus.STOPPED
    }
    return ScheduleDetailStatus.NEVER_RUN
}
