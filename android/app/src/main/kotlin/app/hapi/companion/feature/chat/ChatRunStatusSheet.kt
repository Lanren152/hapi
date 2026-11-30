package app.hapi.companion.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import app.hapi.companion.ui.components.HapiModalBottomSheet
import app.hapi.companion.ui.components.rememberHapiSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.components.A11yCacheRepair
import app.hapi.companion.ui.theme.HapiTypography
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.protocol.chat.formatDuration
import app.hapi.protocol.wire.TodoItem
import java.text.NumberFormat
import kotlinx.coroutines.delay

/**
 * 运行状态面板（2026-11-10，对齐网页 `SessionStatusPanel`）。
 *
 * 放在底部弹层而不是常驻卡片：手机屏幕短，目标/待办/子代理/后台命令四项
 * 全铺出来会挤掉聊天正文。入口是输入框上方状态条里的「状态」，摘要仍在
 * 状态条上（例如「2 个后台任务运行中」）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatRunStatusSheet(
    status: ChatRunStatusUi,
    onDismiss: () -> Unit,
) {
    val hasLiveElapsed = status.terminals.any { it.startedAt != null } ||
        status.subagents.any { it.endedAt == null && it.startedAt != null }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(hasLiveElapsed) {
        if (!hasLiveElapsed) return@LaunchedEffect
        while (true) {
            delay(1_000)
            now = System.currentTimeMillis()
        }
    }

    HapiModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberHapiSheetState(skipPartiallyExpanded = true),
    ) {
        A11yCacheRepair()
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item("header") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.chat_run_status_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.chat_run_status_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.hapi.hint,
                    )
                }
            }
            status.goal?.let { goal ->
                item("goal") { GoalSection(goal) }
            }
            if (status.todos.isNotEmpty()) {
                item("tasks") { TasksSection(status.todos) }
            }
            if (status.subagents.isNotEmpty()) {
                item("subagents") { SubagentsSection(status.subagents, now) }
            }
            if (status.terminals.isNotEmpty()) {
                item("terminals") { TerminalsSection(status.terminals, now) }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = HapiTypography.eyebrow,
        color = MaterialTheme.hapi.hint,
        modifier = Modifier.padding(bottom = 6.dp),
    )
}

@Composable
private fun GoalSection(goal: ChatGoalUi) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(stringResource(R.string.chat_run_status_goal))
        Text(
            text = goal.objective,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
        )
        val statusText = goalStatusLabel(goal.status)
        val durationText = if (goal.timeUsedSeconds > 0) {
            formatDuration(goal.timeUsedSeconds * 1_000)
        } else {
            null
        }
        val tokenText = if (goal.tokensUsed > 0 || goal.tokenBudget != null) {
            tokensLabel(goal.tokensUsed, goal.tokenBudget)
        } else {
            null
        }
        Text(
            text = listOfNotNull(statusText, durationText, tokenText).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.hapi.hint,
        )
    }
}

@Composable
private fun TasksSection(todos: List<TodoItem>) {
    val completed = todos.count { it.status == "completed" }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionTitle(
            stringResource(R.string.chat_run_status_tasks_count, completed, todos.size),
        )
        todos.forEach { todo ->
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = when (todo.status) {
                        "completed" -> "✓"
                        "in_progress" -> "▶"
                        else -> "○"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = when (todo.status) {
                        "completed" -> MaterialTheme.hapiSemantic.success
                        "in_progress" -> MaterialTheme.hapiSemantic.running
                        else -> MaterialTheme.hapi.hint
                    },
                )
                Text(
                    text = todo.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (todo.status == "completed") {
                        MaterialTheme.hapi.hint
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    textDecoration = if (todo.status == "completed") {
                        TextDecoration.LineThrough
                    } else {
                        null
                    },
                )
            }
        }
    }
}

@Composable
private fun SubagentsSection(subagents: List<ChatSubagentUi>, now: Long) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(stringResource(R.string.chat_run_status_subagents))
        subagents.forEach { subagent ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Spacer(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .then(
                                Modifier.background(
                                    when (subagent.state) {
                                        "error" -> MaterialTheme.colorScheme.error
                                        "waiting" -> MaterialTheme.hapiSemantic.attention
                                        else -> MaterialTheme.hapiSemantic.running
                                    },
                                ),
                            ),
                    )
                    Text(
                        text = subagent.title,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    val elapsed = elapsedSince(subagent.startedAt, subagent.endedAt ?: now)
                    Text(
                        text = listOfNotNull(subagentStateLabel(subagent.state), elapsed)
                            .joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.hapi.hint,
                    )
                }
                subagent.detail?.let { detail ->
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.hapi.hint,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TerminalsSection(terminals: List<ChatTerminalUi>, now: Long) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(stringResource(R.string.chat_run_status_terminals))
        terminals.forEach { terminal ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = terminal.command,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = listOfNotNull(
                    terminal.cwd,
                    elapsedSince(terminal.startedAt, now),
                ).joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.hapi.hint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun goalStatusLabel(status: String): String = stringResource(
    when (status) {
        "active" -> R.string.chat_run_goal_active
        "paused" -> R.string.chat_run_goal_paused
        "budgetLimited" -> R.string.chat_run_goal_budget_limited
        "usageLimited" -> R.string.chat_run_goal_usage_limited
        "blocked" -> R.string.chat_run_goal_blocked
        "complete" -> R.string.chat_run_goal_complete
        else -> R.string.chat_run_goal_active
    },
)

@Composable
private fun subagentStateLabel(state: String): String = stringResource(
    when (state) {
        "error" -> R.string.chat_run_subagent_error
        "waiting" -> R.string.chat_run_subagent_waiting
        else -> R.string.chat_run_subagent_running
    },
)

@Composable
private fun tokensLabel(used: Double, budget: Double?): String {
    val format = NumberFormat.getIntegerInstance()
    val usedText = format.format(used.toLong())
    return if (budget != null && budget > 0) {
        stringResource(
            R.string.chat_run_tokens_budget,
            usedText,
            format.format(budget.toLong()),
        )
    } else {
        stringResource(R.string.chat_run_tokens_used, usedText)
    }
}

private fun elapsedSince(startedAt: Long?, endedAt: Long): String? {
    if (startedAt == null || startedAt <= 0) return null
    return formatDuration((endedAt - startedAt).coerceAtLeast(0).toDouble())
}
