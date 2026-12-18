package app.hapi.companion.feature.chat

import app.hapi.companion.ui.components.AgentMascotState
import app.hapi.companion.ui.components.MascotToolKind
import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.ChatBlock
import app.hapi.protocol.chat.CliOutputBlock
import app.hapi.protocol.chat.ToolCallBlock
import app.hapi.protocol.chat.ToolGroupBlock
import app.hapi.protocol.chat.ToolState
import app.hapi.protocol.chat.UserTextBlock
import app.hapi.protocol.chat.VisibleChatBlock
import app.hapi.protocol.chat.getInputStringAny
import app.hapi.protocol.chat.isEligibleForToolGrouping

/**
 * 单轮过程摘要（用于二级「本会话过程总览」与三级「单轮步骤详情」）。
 *
 * 在 `ChatViewModel` 后台管线中基于未裁剪的 `visibleBlocks` 计算，
 * 避免 `TranscriptProjection` 清空 `ToolGroupBlock.tools` 与 `ToolCallBlock.children` 导致计数归零。
 */
data class TurnProcessSummary(
    val turnId: String,
    val turnNumber: Int,
    val promptPreview: String?,
    val thinkingCount: Int,
    val toolCount: Int,
    val terminalCount: Int,
    val running: Boolean,
    val needsApproval: Boolean,
    val liveActivityLabel: String?,
    /** 该轮所有过程步骤（按真实时间正序：思考 / 工具 / 工具组 / 终端 / 过程碎嘴子）。 */
    val steps: List<VisibleChatBlock>,
    /** 归属该轮的全部块 ID（用于搜索命中隐藏过程块时定位跳转）。 */
    val blockIds: Set<String>,
    val createdAt: Long,
    val lastActivityAt: Long,
) {
    val totalSteps: Int get() = thinkingCount + toolCount + terminalCount
}

/** 顶栏吉祥物与双态胶囊所需的聚合状态（纯 Kotlin，便于 JVM 单测）。 */
data class ChatMascotUiState(
    val mascotState: AgentMascotState = AgentMascotState.Idle,
    val liveActivityLabel: String? = null,
    val pendingCount: Int = 0,
    val pendingPreview: String? = null,
)

/**
 * 过程聚合器（V4）：基于未裁剪的 `visibleBlocks` 生成倒序回合列表（最新一轮排最顶）。
 */
internal fun buildTurnProcessSummaries(
    visibleBlocks: List<VisibleChatBlock>,
    thinking: Boolean,
    pendingApprovals: List<PendingApprovalUi> = emptyList(),
): List<TurnProcessSummary> {
    val unique = visibleBlocks.distinctById { it.stableId }
    val chronological = mutableListOf<TurnProcessSummary>()
    var pendingUserPrompt: String? = null
    val turnBlocks = mutableListOf<VisibleChatBlock>()

    fun flushTurn() {
        if (turnBlocks.isEmpty()) return
        val lastProcessIdx = turnBlocks.indexOfLast(::isTurnProcessStep)
        val steps = mutableListOf<VisibleChatBlock>()
        var thinkingCount = 0
        var toolCount = 0
        var terminalCount = 0
        val blockIds = mutableSetOf<String>()

        turnBlocks.forEachIndexed { idx, block ->
            blockIds += block.stableId
            when (block) {
                is AgentReasoningBlock -> {
                    thinkingCount += 1
                    steps += block
                }
                is CliOutputBlock -> {
                    terminalCount += 1
                    steps += block
                }
                is ToolGroupBlock -> {
                    val members = block.tools.distinctById { it.id }
                    toolCount += if (members.isNotEmpty()) members.size else block.summary.totalTools
                    members.forEach { blockIds += it.stableId }
                    steps += block
                }
                is ToolCallBlock -> {
                    toolCount += 1
                    block.children.forEach { blockIds += it.stableId }
                    steps += block
                }
                is AgentTextBlock -> {
                    // 最后一个过程块之前的过渡碎嘴子一并收进过程步骤详情
                    if (lastProcessIdx >= 0 && idx < lastProcessIdx) {
                        steps += block
                    }
                }
                else -> Unit
            }
        }

        if (thinkingCount + toolCount + terminalCount > 0) {
            val turnId = turnBlocks.first().stableId
            val createdAt = turnBlocks.firstNotNullOfOrNull { (it as? ChatBlock)?.createdAt }
                ?: (turnBlocks.firstOrNull() as? ToolGroupBlock)?.createdAt
                ?: 0L
            val latestAt = lastActivityAt(turnBlocks)
            val turnNeedsApproval = turnBlocks.any(::blockNeedsApproval)
            val liveLabel = extractLiveActivityFromBlocks(turnBlocks)
            chronological += TurnProcessSummary(
                turnId = turnId,
                turnNumber = chronological.size + 1,
                promptPreview = pendingUserPrompt,
                thinkingCount = thinkingCount,
                toolCount = toolCount,
                terminalCount = terminalCount,
                running = false,
                needsApproval = turnNeedsApproval,
                liveActivityLabel = liveLabel,
                steps = steps,
                blockIds = blockIds,
                createdAt = createdAt,
                lastActivityAt = latestAt,
            )
        }
        turnBlocks.clear()
        pendingUserPrompt = null
    }

    var tailIsAgent = false
    unique.forEach { block ->
        if (block is UserTextBlock) {
            flushTurn()
            pendingUserPrompt = block.text.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() }
                ?.take(80)
            tailIsAgent = false
        } else {
            turnBlocks += block
            tailIsAgent = true
        }
    }
    flushTurn()

    if (chronological.isNotEmpty() && tailIsAgent) {
        val last = chronological.last()
        val tailHasPending = last.needsApproval || pendingApprovals.isNotEmpty()
        chronological[chronological.lastIndex] = last.copy(
            running = thinking,
            needsApproval = tailHasPending,
        )
    }

    return chronological.asReversed()
}

/** 推导当前顶栏吉祥物 5 态情绪与实时动作文案。 */
internal fun resolveMascotState(
    thinking: Boolean,
    pendingApprovals: List<PendingApprovalUi>,
    visibleBlocks: List<VisibleChatBlock>,
): ChatMascotUiState {
    if (pendingApprovals.isNotEmpty()) {
        val first = pendingApprovals.first()
        return ChatMascotUiState(
            mascotState = AgentMascotState.NeedsAttention,
            liveActivityLabel = first.tool,
            pendingCount = pendingApprovals.size,
            pendingPreview = first.preview,
        )
    }
    val pendingBlock = visibleBlocks.lastOrNull(::blockNeedsApproval) as? ToolCallBlock
    if (pendingBlock != null) {
        return ChatMascotUiState(
            mascotState = AgentMascotState.NeedsAttention,
            liveActivityLabel = pendingBlock.tool.name,
            pendingCount = 1,
            pendingPreview = extractToolTargetPreview(pendingBlock),
        )
    }
    if (!thinking) {
        return ChatMascotUiState(mascotState = AgentMascotState.Idle)
    }

    val activeTool = findLatestRunningTool(visibleBlocks)
    if (activeTool != null) {
        val kind = classifyMascotToolKind(activeTool.tool.name)
        val target = extractToolTargetPreview(activeTool)
        val label = if (target != null) "${activeTool.tool.name} · $target" else activeTool.tool.name
        return ChatMascotUiState(
            mascotState = AgentMascotState.Working(kind),
            liveActivityLabel = label,
        )
    }
    val runningGroup = visibleBlocks.lastOrNull { it is ToolGroupBlock && it.summary.runningCount > 0 } as? ToolGroupBlock
    if (runningGroup != null) {
        val groupTool = runningGroup.tools.lastOrNull { it.tool.state == ToolState.RUNNING }
            ?: runningGroup.tools.lastOrNull()
        val kind = groupTool?.let { classifyMascotToolKind(it.tool.name) } ?: MascotToolKind.EditCommand
        val label = runningGroup.activityTitle?.takeIf { it.isNotBlank() }
            ?: groupTool?.let { t ->
                val target = extractToolTargetPreview(t)
                if (target != null) "${t.tool.name} · $target" else t.tool.name
            }
        return ChatMascotUiState(
            mascotState = AgentMascotState.Working(kind),
            liveActivityLabel = label,
        )
    }

    return ChatMascotUiState(mascotState = AgentMascotState.Thinking)
}

/**
 * 顶栏双态胶囊文案推导（含进入会话前 2 秒标题护窗）。
 *
 * 规则：
 * 1. 前 2 秒护窗期间强制显示会话标题（吉祥物本体视觉状态与琥珀脉冲仍保持实时）。
 * 2. 2 秒后若处于断线重连，优先显示重连提示。
 * 3. 否则按吉祥物状态展示待审批 / 工具动作 / 思考中 / 待机会话标题。
 */
internal fun resolveTopBarCapsuleLabel(
    title: String,
    mascotState: ChatMascotUiState,
    showTitleGraceWindow: Boolean,
    reconnecting: Boolean,
    reconnectingLabel: String,
    thinkingLabel: String,
    workingFallbackLabel: String,
    attentionLabel: String,
): String {
    if (showTitleGraceWindow && title.isNotBlank()) return title
    if (reconnecting) return reconnectingLabel
    return when (mascotState.mascotState) {
        AgentMascotState.NeedsAttention -> attentionLabel
        is AgentMascotState.Working -> mascotState.liveActivityLabel?.takeIf { it.isNotBlank() }
            ?: workingFallbackLabel
        AgentMascotState.Thinking -> thinkingLabel
        AgentMascotState.Idle, AgentMascotState.Done -> title
    }
}

/** 搜索命中被一级流隐藏的过程块时，定位它所属的回合 ID，便于直达三级详情。 */
internal fun findTurnIdForBlock(turns: List<TurnProcessSummary>, blockId: String): String? =
    turns.firstOrNull { blockId in it.blockIds }?.turnId

internal fun classifyMascotToolKind(toolName: String): MascotToolKind {
    val lower = toolName.trim().lowercase()
    return when {
        lower in setOf("read", "glob", "grep", "ls", "find", "search", "websearch", "webfetch", "list_dir", "search_text") ||
            lower.contains("read") ||
            lower.contains("search") ||
            lower.contains("grep") ||
            lower.contains("glob") ||
            lower.contains("list") -> MascotToolKind.ReadSearch
        else -> MascotToolKind.EditCommand
    }
}

private fun isTurnProcessStep(block: VisibleChatBlock): Boolean = when (block) {
    is AgentReasoningBlock, is CliOutputBlock, is ToolGroupBlock -> true
    is ToolCallBlock -> isEligibleForToolGrouping(block)
    else -> false
}

private fun blockNeedsApproval(block: VisibleChatBlock): Boolean =
    block is ToolCallBlock && block.tool.permission?.status == "pending"

private fun findLatestRunningTool(blocks: List<VisibleChatBlock>): ToolCallBlock? {
    for (i in blocks.lastIndex downTo 0) {
        when (val b = blocks[i]) {
            is UserTextBlock -> return null
            is ToolCallBlock -> if (b.tool.state == ToolState.RUNNING) return b
            is ToolGroupBlock -> {
                val running = b.tools.lastOrNull { it.tool.state == ToolState.RUNNING }
                if (running != null) return running
            }
            else -> Unit
        }
    }
    return null
}

private fun extractLiveActivityFromBlocks(blocks: List<VisibleChatBlock>): String? {
    val running = findLatestRunningTool(blocks)
    if (running != null) {
        val target = extractToolTargetPreview(running)
        return if (target != null) "${running.tool.name} · $target" else running.tool.name
    }
    val group = blocks.lastOrNull { it is ToolGroupBlock && it.summary.runningCount > 0 } as? ToolGroupBlock
    return group?.activityTitle?.takeIf { it.isNotBlank() }
}

private fun extractToolTargetPreview(block: ToolCallBlock): String? {
    val raw = getInputStringAny(
        block.tool.input,
        listOf("file_path", "path", "notebook_path", "pattern", "command", "query", "url"),
    )?.trim()?.takeIf { it.isNotEmpty() } ?: block.tool.description?.trim()?.takeIf { it.isNotEmpty() }
    if (raw == null) return null
    val normalized = raw.replace('\\', '/')
    val short = if ('/' in normalized && !normalized.contains(' ')) {
        normalized.substringAfterLast('/').ifBlank { normalized }
    } else {
        raw.lineSequence().first().trim()
    }
    return short.take(36)
}
