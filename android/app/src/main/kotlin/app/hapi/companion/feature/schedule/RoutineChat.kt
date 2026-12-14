package app.hapi.companion.feature.schedule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.companion.ui.theme.hapiCardColor
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.protocol.wire.Schedule

/**
 * 例程会话顶部的上下文卡（2026-11-24 P3）：名称、触发、指令摘要 +
 * 查看配置 / 表单编辑 / 立即运行；下方提示「描述你想怎么改」。
 */
@Composable
fun RoutineContextCard(
    schedule: Schedule,
    onOpenConfig: () -> Unit,
    onEdit: () -> Unit,
    onRunNow: () -> Unit,
) {
    PlainSurface(
        color = hapiCardColor(MaterialTheme.colorScheme.surfaceContainerLow),
        border = hapiCardBorder(),
        shape = RoundedCornerShape(MaterialTheme.radii.card),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                schedule.displayTitle(),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                routineTriggerText(schedule),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            schedule.prompt?.takeIf { it.isNotBlank() }?.let { prompt ->
                Text(
                    prompt,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                HapiTextButton(onClick = onOpenConfig) {
                    Text(stringResource(R.string.schedule_routine_view_config))
                }
                HapiTextButton(onClick = onEdit) {
                    Text(stringResource(R.string.schedule_routine_form_edit))
                }
                if (schedule.isManual) {
                    HapiTextButton(onClick = onRunNow) {
                        Text(stringResource(R.string.schedule_run_now))
                    }
                }
            }
            Text(
                stringResource(R.string.schedule_routine_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** 非 composable 的触发摘要（给会话上下文/卡片用）。 */
fun routineTriggerText(schedule: Schedule): String {
    val time = schedule.atTime ?: "--:--"
    return when (schedule.kind) {
        Schedule.KIND_WEEKLY -> "每周 ${schedule.weekdayList.sorted().joinToString(",")} $time"
        Schedule.KIND_MONTHLY -> "每月 ${schedule.monthDay ?: 1} 日 $time"
        Schedule.KIND_INTERVAL -> {
            val ms = schedule.intervalMs ?: 0L
            val minutes = ms / 60_000L
            if (minutes >= 60 && minutes % 60 == 0L) "每 ${minutes / 60} 小时" else "每 $minutes 分钟"
        }
        Schedule.KIND_LOGON -> "登录触发"
        Schedule.KIND_ONCE -> "一次性"
        else -> "每天 $time"
    }
}

/**
 * 例程会话首条消息前的上下文（Agent 读的中文指令，不做 UI 翻译）。
 * 用户第一条消息发出时由 ChatViewModel 附在正文前，只附带一次。
 */
fun routinePreamble(schedule: Schedule): String = buildString {
    appendLine("【任务上下文】你在和一个自动化任务对话。")
    appendLine("id: ${schedule.id}")
    appendLine("名称: ${schedule.displayTitle()}")
    if (schedule.showsTechnicalName()) appendLine("技术名: ${schedule.title}")
    appendLine("触发: ${routineTriggerText(schedule)}")
    appendLine("类型: ${if (schedule.isAgentRoutine) "Agent 任务" else "提醒"}")
    schedule.targetSessionId?.let { appendLine("目标会话: $it") }
    schedule.prompt?.takeIf { it.isNotBlank() }?.let { appendLine("prompt: $it") }
    schedule.outputPath?.takeIf { it.isNotBlank() }?.let { appendLine("产出目录: $it") }
    appendLine("用户接下来会描述修改需求。请先用 schedule 工具 list 确认，再用 update 修改；删除或暂停需要复述确认。")
}

/** 例程已被删除/列表还没加载到：给出返回入口。 */
@Composable
fun RoutineMissing(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.schedule_routine_missing),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(12.dp))
        HapiTextButton(onClick = onBack) {
            Text(stringResource(R.string.settings_back))
        }
    }
}

/** 提醒类还没有目标会话：先选一个，再建立例程会话。 */
@Composable
fun RoutineTargetPrompt(
    schedule: Schedule,
    onChoose: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = androidx.compose.ui.Alignment.Start,
    ) {
        Text(
            schedule.displayTitle(),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            routineTriggerText(schedule),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.schedule_routine_choose_target),
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HapiTextButton(onClick = onChoose) {
                Text(stringResource(R.string.schedule_conversation_target_choose))
            }
            HapiTextButton(onClick = onBack) {
                Text(stringResource(R.string.settings_back))
            }
        }
    }
}
