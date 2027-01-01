package app.hapi.companion.feature.chat.composer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import app.hapi.companion.ui.components.HapiDropdownMenu
import app.hapi.companion.ui.components.rememberHapiMenuAnchor
import app.hapi.companion.ui.components.LocalHapiPageHazeState
import app.hapi.companion.ui.components.PlainSurface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.feature.chat.QueuedRowUi
import app.hapi.companion.feature.chat.mergeEligibleCount
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.companion.ui.theme.HapiGlassBackdrop
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.spacing
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.companion.ui.components.HapiMenuItem
import java.text.DateFormat
import java.util.Date

/**
 * Floating bar above the composer for queued (uninvoked) sends — the Compose
 * twin of `QueuedMessagesBar.tsx`. Per row: Steer (while a turn is active),
 * Edit (cancel + prefill composer) and Cancel. Rows without a server echo yet
 * (`id == localId`) keep their actions disabled until the SSE echo lands.
 *
 * 定时行把原来的按钮条收成一个「⋯」菜单：取消和改期都是低频且有破坏性的动作，
 * 三个文字按钮再叠加时间副标题，手机宽度放不下。
 */
@Composable
fun QueuedMessagesBar(
    rows: List<QueuedRowUi>,
    onSteer: (messageId: String) -> Unit,
    onRetry: (messageId: String) -> Unit,
    onEdit: (messageId: String) -> Unit,
    onCancel: (messageId: String) -> Unit,
    modifier: Modifier = Modifier,
    onMerge: () -> Unit = {},
    /** 队列操作飞行中：合并按钮禁用，别让用户点两次。 */
    mergePending: Boolean = false,
    /** 定时行改期：取消旧行后按新时间重发。 */
    onReschedule: (messageId: String, atMillis: Long) -> Unit = { _, _ -> },
    /** 带附件的定时行不能改期，交给上层提示。 */
    onRescheduleBlocked: () -> Unit = {},
) {
    // 面板目标放在条上而不是行里：行会被 SSE 刷新/重排，面板不能跟着行一起没了。
    var scheduleTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(rows) {
        if (scheduleTargetId != null && rows.none { it.id == scheduleTargetId }) {
            scheduleTargetId = null
        }
    }
    // 退出动画期间 rows 已经清空，但要把最后一版内容留在屏上收回去。
    var lastRows by remember { mutableStateOf(rows) }
    LaunchedEffect(rows) {
        if (rows.isNotEmpty()) lastRows = rows
    }
    val shownRows = if (rows.isNotEmpty()) rows else lastRows
    // 「合并」门槛：**至少两条**能合（网页同款）。不够就不显示按钮。
    val mergeable = mergeEligibleCount(shownRows)
    val requestReschedule: (QueuedRowUi) -> Unit = { row ->
        if (row.attachmentNames.isEmpty()) {
            scheduleTargetId = row.id
        } else {
            onRescheduleBlocked()
        }
    }

    AnimatedVisibility(
        visible = rows.isNotEmpty(),
        enter = Motion.bannerEnter,
        exit = Motion.bannerExit,
    ) {
        // V2.1（2026-12-13 曹大人）：待发送条同样浮在消息列表上方，用和状态
        // 胶囊、输入条一样的玻璃；不再是一条压在页面上的内嵌卡，滚动的正文
        // 从它下面和两侧的缝里穿过去。行间仍用发丝线分隔。
        val shape = RoundedCornerShape(MaterialTheme.radii.card)
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = MaterialTheme.spacing.xl, vertical = MaterialTheme.spacing.xs)
                .clip(shape),
        ) {
            // 底板一层、内容一层（2026-12-14）：折射只弯底板，排队条的文字
            // 和按钮保持平直。
            HapiGlassBackdrop(
                shape = shape,
                lensRadius = MaterialTheme.radii.card,
                lensEdge = 8.dp,
                hazeState = LocalHapiPageHazeState.current,
                blurRadius = 12.dp,
                refract = true,
            )
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = MaterialTheme.spacing.xl, end = MaterialTheme.spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (shownRows.size == 1) {
                            stringResource(R.string.chat_queued_one)
                        } else {
                            stringResource(R.string.chat_queued_many, shownRows.size)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.hapi.hint,
                        modifier = Modifier.weight(1f),
                    )
                    if (mergeable >= 2) {
                        HapiTextButton(
                            onClick = onMerge,
                            enabled = !mergePending,
                            modifier = Modifier.testTag("chat-queued-merge"),
                        ) {
                            Text(stringResource(R.string.chat_queued_merge))
                        }
                    }
                }
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                    modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xl),
                )
                Column(
                    modifier = Modifier
                        .heightIn(max = 160.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = MaterialTheme.spacing.xxs),
                ) {
                    shownRows.forEachIndexed { index, row ->
                        // 行会按触发时间重排；不给 key 的话「⋯」的开合状态会跟着位置跑到别的行上。
                        key(row.id) {
                            if (index > 0) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                                    modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xl),
                                )
                            }
                            QueuedRow(row, onSteer, onRetry, onEdit, onCancel, requestReschedule, onRescheduleBlocked)
                        }
                    }
                }
            }
        }
    }

    scheduleTargetId?.let { id ->
        // 复用输入条的定时面板：预设、日期范围、滚轮和「直接输入」都是同一套，
        // 改期不该出现第二份时间选择器。
        ScheduleSendSheet(
            onDismiss = { scheduleTargetId = null },
            onPick = { at ->
                scheduleTargetId = null
                onReschedule(id, at)
            },
        )
    }
}

@Composable
private fun QueuedRow(
    row: QueuedRowUi,
    onSteer: (String) -> Unit,
    onRetry: (String) -> Unit,
    onEdit: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRescheduleRequest: (QueuedRowUi) -> Unit,
    onRescheduleBlocked: () -> Unit,
) {
    PlainSurface(
        // 父级内嵌卡负责背景与边框；行本身透明，行间只用发丝线分隔。
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = MaterialTheme.spacing.xl, end = MaterialTheme.spacing.xxs, top = MaterialTheme.spacing.xs, bottom = MaterialTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.text.ifEmpty { row.attachmentNames.joinToString(", ") },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (row.delivering) {
                    Text(
                        text = stringResource(R.string.chat_queued_delivering),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("chat-queued-delivering-status"),
                    )
                } else if (row.indeterminate) {
                    Text(
                        text = stringResource(R.string.chat_queued_unknown),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.hapi.hint,
                        modifier = Modifier.testTag("chat-queued-indeterminate-status"),
                    )
                }
                row.scheduledAt?.let { scheduledAt ->
                    Text(
                        text = stringResource(
                            R.string.chat_queued_scheduled,
                            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(scheduledAt)),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.hapi.hint,
                    )
                }
            }
            if (row.delivering) {
                Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp).clearAndSetSemantics {},
                        strokeWidth = 2.dp,
                    )
                }
            } else if (row.indeterminate) {
                HapiTextButton(
                    onClick = { onRetry(row.id) },
                    enabled = row.canAct,
                    modifier = Modifier.testTag("chat-queued-retry"),
                ) {
                    Text(stringResource(R.string.chat_queued_retry))
                }
            } else if (row.scheduledAt != null) {
                // 已触发/已发送的行不会进队列（invokedAt 一旦落盘就离开 isQueuedForInvocation），
                // 所以这里只剩「还没到点」的行，改期/取消是安全的。
                ScheduledRowActions(
                    row = row,
                    onEdit = onEdit,
                    onCancel = onCancel,
                    onRescheduleRequest = onRescheduleRequest,
                    onRescheduleBlocked = onRescheduleBlocked,
                )
            } else {
                ActiveRowActions(row = row, onSteer = onSteer, onEdit = onEdit, onCancel = onCancel)
            }
        }
    }
}

/**
 * 普通排队行也收成「⋯」（2026-11-06）：三个文字按钮把正文挤成两行。
 * 定时行有改期，普通行有引导，两套菜单只是条目不同。
 */
@Composable
private fun ActiveRowActions(
    row: QueuedRowUi,
    onSteer: (String) -> Unit,
    onEdit: (String) -> Unit,
    onCancel: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val moreLabel = stringResource(R.string.chat_queued_more_actions)
    val menuAnchor = rememberHapiMenuAnchor()
    Box(menuAnchor.modifier) {
        HapiTextButton(
            onClick = { open = true },
            enabled = row.canAct,
            modifier = Modifier.semantics { contentDescription = moreLabel },
        ) {
            // 「⋯」只是视觉符号：按钮已有 contentDescription，别再让读屏念一遍省略号。
            Text("⋯", modifier = Modifier.clearAndSetSemantics {})
        }
        HapiDropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            anchor = menuAnchor.bounds,
        ) {
            if (row.canSteer) {
                HapiMenuItem(
                    text = { Text(stringResource(R.string.chat_queued_steer)) },
                    onClick = { open = false; onSteer(row.id) },
                )
            }
            HapiMenuItem(
                text = { Text(stringResource(R.string.chat_queued_edit)) },
                enabled = row.canAct,
                onClick = { open = false; onEdit(row.id) },
            )
            HapiMenuItem(
                text = { Text(stringResource(R.string.chat_cancel), color = MaterialTheme.colorScheme.error) },
                enabled = row.canAct,
                onClick = { open = false; onCancel(row.id) },
            )
        }
    }
}

/**
 * 定时行的操作入口。收成「⋯」菜单有两个原因：
 * 1. 行里已经有时间副标题，再平铺三个按钮会把正文挤成一条缝；
 * 2. 读屏用户拿不到长按，聚焦按钮加菜单是唯一稳定的入口。
 */
@Composable
private fun ScheduledRowActions(
    row: QueuedRowUi,
    onEdit: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRescheduleRequest: (QueuedRowUi) -> Unit,
    onRescheduleBlocked: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val moreLabel = stringResource(R.string.chat_queued_more_actions)
    val menuAnchor = rememberHapiMenuAnchor()
    Box(menuAnchor.modifier) {
        HapiTextButton(
            onClick = { open = true },
            enabled = row.canAct,
            modifier = Modifier
                .testTag("chat-queued-more")
                .semantics { contentDescription = moreLabel },
        ) {
            // 「⋯」只是视觉符号：按钮已有 contentDescription，别再让读屏念一遍省略号。
            Text("⋯", modifier = Modifier.clearAndSetSemantics {})
        }
        HapiDropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            anchor = menuAnchor.bounds,
        ) {
            HapiMenuItem(
                text = { Text(stringResource(R.string.chat_queued_reschedule)) },
                modifier = Modifier.testTag("chat-queued-reschedule"),
                enabled = row.canAct,
                onClick = {
                    open = false
                    if (row.attachmentNames.isEmpty()) {
                        onRescheduleRequest(row)
                    } else {
                        onRescheduleBlocked()
                    }
                },
            )
            HapiMenuItem(
                text = { Text(stringResource(R.string.chat_queued_edit)) },
                modifier = Modifier.testTag("chat-queued-edit-scheduled"),
                enabled = row.canAct,
                onClick = {
                    open = false
                    onEdit(row.id)
                },
            )
            HapiMenuItem(
                text = {
                    Text(
                        text = stringResource(R.string.chat_queued_cancel_scheduled),
                        color = MaterialTheme.colorScheme.error,
                    )
                },
                modifier = Modifier.testTag("chat-queued-cancel-scheduled"),
                enabled = row.canAct,
                onClick = {
                    open = false
                    onCancel(row.id)
                },
            )
        }
    }
}

// -------------------------------------------------------------- previews --

@Preview(showBackground = true)
@Composable
private fun QueuedMessagesBarPreview() {
    HapiTheme {
        Surface {
            QueuedMessagesBar(
                rows = listOf(
                    QueuedRowUi(
                        id = "m1", localId = "l1",
                        text = "Also add tests for the pagination edge cases",
                        attachmentNames = emptyList(),
                        scheduledAt = null, canAct = true, canSteer = true,
                    ),
                    QueuedRowUi(
                        id = "l2", localId = "l2",
                        text = "Waiting for server echo…",
                        attachmentNames = emptyList(),
                        scheduledAt = null, canAct = false, canSteer = false,
                    ),
                    QueuedRowUi(
                        id = "m3", localId = "l3",
                        text = "Ship it",
                        attachmentNames = listOf("notes.txt"),
                        scheduledAt = System.currentTimeMillis() + 3_600_000,
                        canAct = true, canSteer = false,
                    ),
                ),
                onSteer = {}, onRetry = {}, onEdit = {}, onCancel = {},
            )
        }
    }
}
