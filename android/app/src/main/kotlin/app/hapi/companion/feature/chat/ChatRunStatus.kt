package app.hapi.companion.feature.chat

import app.hapi.protocol.chat.ToolCallBlock
import app.hapi.protocol.chat.ToolGroupBlock
import app.hapi.protocol.chat.ToolState
import app.hapi.protocol.chat.VisibleChatBlock
import app.hapi.protocol.chat.getInputStringAny
import app.hapi.protocol.chat.isSubagentToolName
import app.hapi.protocol.wire.BackgroundTask
import app.hapi.protocol.wire.TodoItem
import app.hapi.protocol.wire.doubleOrNull
import app.hapi.protocol.wire.stringOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** 网页 `SessionStatusPanel` 的目标段。 */
data class ChatGoalUi(
    val objective: String,
    /** `active | paused | budgetLimited | usageLimited | blocked | complete`. */
    val status: String,
    val tokensUsed: Double = 0.0,
    val tokenBudget: Double? = null,
    val timeUsedSeconds: Double = 0.0,
)

data class ChatSubagentUi(
    val id: String,
    val title: String,
    val detail: String?,
    /** `running | waiting | error`. */
    val state: String,
    val startedAt: Long?,
    val endedAt: Long?,
)

data class ChatTerminalUi(
    val id: String,
    val command: String,
    val cwd: String?,
    val startedAt: Long?,
)

/** 目标 / 待办 / 子代理 / 后台终端，全是本轮会话的实时状态。 */
data class ChatRunStatusUi(
    val goal: ChatGoalUi?,
    val todos: List<TodoItem>,
    val subagents: List<ChatSubagentUi>,
    val terminals: List<ChatTerminalUi>,
) {
    val isEmpty: Boolean
        get() = goal == null && todos.isEmpty() && subagents.isEmpty() && terminals.isEmpty()
}

private val GOAL_STATUSES = setOf(
    "active", "paused", "budgetLimited", "usageLimited", "blocked", "complete",
)

/**
 * 网页 `web/src/chat/sessionStatus.ts` 的安卓移植：把消息块和会话详情拼成
 * 一张运行状态表。纯函数，pipeline 线程调用，不碰 Compose 状态。
 */
internal fun buildChatRunStatus(
    goal: JsonObject?,
    todos: List<TodoItem>?,
    blocks: List<VisibleChatBlock>,
    backgroundTasks: List<BackgroundTask>?,
): ChatRunStatusUi? {
    val tools = collectToolBlocks(blocks)
    val data = ChatRunStatusUi(
        goal = parseGoal(goal),
        todos = todos.orEmpty(),
        subagents = tools.mapNotNull(::subagentFromBlock),
        terminals = buildBackgroundTerminals(tools, backgroundTasks.orEmpty()),
    )
    return data.takeUnless { it.isEmpty }
}

private fun parseGoal(goal: JsonObject?): ChatGoalUi? {
    if (goal == null) return null
    val objective = goal["objective"].stringOrNull ?: return null
    val status = goal["status"].stringOrNull ?: return null
    if (status !in GOAL_STATUSES) return null
    return ChatGoalUi(
        objective = objective,
        status = status,
        tokensUsed = goal["tokensUsed"].doubleOrNull ?: goal["tokens_used"].doubleOrNull ?: 0.0,
        tokenBudget = goal["tokenBudget"].doubleOrNull ?: goal["token_budget"].doubleOrNull,
        timeUsedSeconds = goal["timeUsedSeconds"].doubleOrNull
            ?: goal["time_used_seconds"].doubleOrNull
            ?: 0.0,
    )
}

private fun collectToolBlocks(blocks: List<VisibleChatBlock>): List<ToolCallBlock> {
    val out = ArrayList<ToolCallBlock>()
    fun visit(block: VisibleChatBlock) {
        when (block) {
            is ToolCallBlock -> {
                out += block
                block.children.forEach(::visit)
            }
            is ToolGroupBlock -> block.tools.forEach { tool ->
                out += tool
                tool.children.forEach(::visit)
            }
            else -> Unit
        }
    }
    blocks.forEach(::visit)
    return out
}

private fun subagentFromBlock(block: ToolCallBlock): ChatSubagentUi? {
    val tool = block.tool
    if (tool.name != "CodexAgent" && !isSubagentToolName(tool.name)) return null
    if (tool.state == ToolState.COMPLETED) return null

    val latestChild = block.children.lastOrNull()
    val activity = (latestChild as? ToolCallBlock)?.let { it.tool.nativeTitle ?: it.tool.name }
    val waiting = tool.state == ToolState.PENDING
        || activity?.lowercase()?.startsWith("waiting") == true
    val startedAt = tool.startedAt?.toLong()
        ?: if (tool.state == ToolState.PENDING) null else block.createdAt
    val endedAt = if (tool.state == ToolState.ERROR) {
        tool.completedAt?.toLong() ?: tool.startedAt?.toLong() ?: block.createdAt
    } else {
        null
    }
    return ChatSubagentUi(
        id = tool.id,
        title = subagentTitle(block),
        detail = activity,
        state = when {
            tool.state == ToolState.ERROR -> "error"
            waiting -> "waiting"
            else -> "running"
        },
        startedAt = startedAt,
        endedAt = endedAt,
    )
}

private fun subagentTitle(block: ToolCallBlock): String {
    val input = block.tool.input
    val explicit = getInputStringAny(input, listOf("description", "summary", "title"))
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
        ?.take(100)
    if (!explicit.isNullOrEmpty()) return explicit
    val prompt = getInputStringAny(input, listOf("prompt", "message"))
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
        ?.take(100)
    if (!prompt.isNullOrEmpty()) return prompt
    return getInputStringAny(input, listOf("subagent_type", "agent_type")) ?: "Agent"
}

private fun buildBackgroundTerminals(
    tools: List<ToolCallBlock>,
    tasks: List<BackgroundTask>,
): List<ChatTerminalUi> = tasks.map { task ->
    val launch = if (task.type == "local_bash" && task.id.isNotEmpty()) {
        Regex("background[^\\n]*\\bID: ${Regex.escape(task.id)}(?![\\w-])")
    } else {
        null
    }
    val block = launch?.let { pattern ->
        tools.firstOrNull { it.tool.name == "Bash" && matchesText(it.tool.result, pattern) }
    }
    ChatTerminalUi(
        id = task.id,
        command = commandFromInput(block?.tool?.input)
            ?: task.description.takeIf { it.isNotBlank() }
            ?: task.type,
        cwd = getInputStringAny(
            block?.tool?.input,
            listOf("cwd", "workdir", "path"),
        ),
        startedAt = block?.tool?.startedAt?.toLong() ?: block?.createdAt,
    )
}

private fun commandFromInput(input: JsonElement?): String? {
    val command = getInputStringAny(input, listOf("command", "cmd"))
    if (!command.isNullOrBlank()) return command
    val array = (input as? JsonObject)?.get("command") as? JsonArray ?: return null
    val parts = array.mapNotNull { element ->
        (element as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" ")
}

private fun matchesText(value: JsonElement?, pattern: Regex): Boolean = when (value) {
    is JsonPrimitive -> value.takeIf { it.isString }?.contentOrNull?.let(pattern::containsMatchIn) == true
    is JsonArray -> value.any { matchesText(it, pattern) }
    is JsonObject -> value.values.any { matchesText(it, pattern) }
    else -> false
}
