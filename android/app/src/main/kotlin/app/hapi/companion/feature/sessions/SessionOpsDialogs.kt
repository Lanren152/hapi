package app.hapi.companion.feature.sessions

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import app.hapi.companion.R
import app.hapi.companion.ui.components.HapiModalBottomSheet
import app.hapi.companion.ui.components.SheetAction
import app.hapi.companion.ui.components.SheetActionEmphasis
import app.hapi.companion.ui.components.SheetActionGroup
import app.hapi.companion.ui.theme.HapiTheme

/**
 * Session-op confirmation dialogs (B-M3ce), shared by the session-list sheet
 * and the chat top-bar overflow menu.
 */

/** Rename prompt: prefilled text field, confirm disabled while blank (hub: 1–255 chars). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun RenameSessionDialog(
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    // 2026-12-08：输入类弹层也统一到底部卡面，和范围/确认弹层一套材质。
    HapiModalBottomSheet(onDismissRequest = onDismiss, opaque = true) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            Text(
                text = stringResource(R.string.sessions_rename_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(255) },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.sessions_rename_placeholder)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rename-field"),
                // 默认名是按发送内容第一句起的，往往要整条换掉；
                // 一键清空比长按全选快（2026-11-02 曹大人提）。
                trailingIcon = if (name.isEmpty()) {
                    null
                } else {
                    {
                        IconButton(
                            onClick = { name = "" },
                            modifier = Modifier.testTag("rename-clear"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Clear,
                                contentDescription = stringResource(R.string.sessions_rename_clear),
                            )
                        }
                    }
                },
            )
            Spacer(Modifier.height(20.dp))
            // 两个动作横排：左取消、右确定（DESIGN §4.8）。
            SheetActionGroup(
                actions = listOf(
                    SheetAction(
                        label = stringResource(R.string.sessions_cancel),
                        emphasis = SheetActionEmphasis.Secondary,
                        onClick = onDismiss,
                    ),
                    SheetAction(
                        label = stringResource(R.string.sessions_action_rename),
                        emphasis = SheetActionEmphasis.Primary,
                        enabled = name.isNotBlank(),
                        onClick = { onConfirm(name.trim()) },
                    ),
                ),
            )
        }
    }
}

/**
 * Delete confirmation — destructive and irreversible on the hub.
 *
 * [warning] 非空（任务管家 / 任务目标会话）时先展示提醒，确认后再走一步
 * 「再次确认」，避免把任务依赖的会话误删。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DeleteSessionDialog(
    sessionTitle: String,
    onConfirm: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    warning: String? = null,
) {
    var confirmAgain by remember { mutableStateOf(false) }
    var deleteLocalRecords by remember { mutableStateOf(false) }
    val stepTwo = warning != null && confirmAgain
    // 2026-12-08：确认流程统一到底部卡面；任务会话的两步确认保留。
    HapiModalBottomSheet(onDismissRequest = onDismiss, opaque = true) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            if (stepTwo) {
                Text(
                    text = stringResource(R.string.sessions_confirm_again),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = warning ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("session-mark-warning"),
                )
                LocalDeleteRecordsRow(
                    checked = deleteLocalRecords,
                    onCheckedChange = { deleteLocalRecords = it },
                )
                Spacer(Modifier.height(20.dp))
                SheetActionGroup(
                    actions = listOf(
                        SheetAction(
                            label = stringResource(R.string.sessions_cancel),
                            emphasis = SheetActionEmphasis.Secondary,
                            onClick = onDismiss,
                        ),
                        SheetAction(
                            label = stringResource(R.string.sessions_delete_confirm_again),
                            emphasis = SheetActionEmphasis.Destructive,
                            onClick = { onConfirm(deleteLocalRecords) },
                        ),
                    ),
                )
            } else {
                Text(
                    text = stringResource(R.string.sessions_scope_delete_title, sessionTitle),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.sessions_delete_message, sessionTitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                warning?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("session-mark-warning"),
                    )
                }
                LocalDeleteRecordsRow(
                    checked = deleteLocalRecords,
                    onCheckedChange = { deleteLocalRecords = it },
                )
                Spacer(Modifier.height(20.dp))
                SheetActionGroup(
                    actions = listOf(
                        SheetAction(
                            label = stringResource(R.string.sessions_cancel),
                            emphasis = SheetActionEmphasis.Secondary,
                            onClick = onDismiss,
                        ),
                        SheetAction(
                            label = stringResource(R.string.sessions_action_delete),
                            emphasis = SheetActionEmphasis.Destructive,
                            onClick = {
                                if (warning != null) confirmAgain = true else onConfirm(deleteLocalRecords)
                            },
                        ),
                    ),
                )
            }
        }
    }
}

/** 删除确认里的本地记录勾选框；默认不勾，避免误删不可还原的历史。 */
@Composable
private fun LocalDeleteRecordsRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        app.hapi.companion.ui.components.HapiCheckbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag("delete-local-records"),
        )
        Text(
            text = stringResource(R.string.sessions_delete_local_records),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * 归档/删除的范围确认（2026-11-15）：只处理这一条，还是连同子会话一起。
 *
 * 两个选项做成对话框正文里的整行按钮，底部只留一个「取消」；子会话数量
 * 和「无法处理」的数量由调用方算好，这里只负责呈现。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SessionScopeDialog(
    title: String,
    body: String,
    note: String?,
    singleLabel: String,
    cascadeLabel: String?,
    cascadeEnabled: Boolean,
    destructive: Boolean,
    onSingle: (Boolean) -> Unit,
    onCascade: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    /** 任务管家 / 任务目标会话：先提醒，再要求二次确认。 */
    warning: String? = null,
) {
    // null = 第一步；false = 待确认单条；true = 待确认级联。
    var pendingCascade by remember { mutableStateOf<Boolean?>(null) }
    var deleteLocalRecords by remember { mutableStateOf(false) }

    // 2026-12-08：从 AlertDialog 改成底部弹层。系统对话框的白底绿字和整个 App
    // 的玻璃卡面完全不是一套语言，同一件事在两处出现两种长相。
    if (warning != null && pendingCascade != null) {
        HapiModalBottomSheet(onDismissRequest = onDismiss, opaque = true) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
            ) {
                Text(
                    text = stringResource(R.string.sessions_confirm_again),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = warning,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("session-mark-warning"),
                )
                Spacer(Modifier.height(20.dp))
                SheetActionGroup(
                    actions = listOf(
                        SheetAction(
                            label = stringResource(R.string.sessions_cancel),
                            emphasis = SheetActionEmphasis.Secondary,
                            onClick = onDismiss,
                        ),
                        SheetAction(
                            label = stringResource(R.string.session_mark_confirm),
                            emphasis = if (destructive) {
                                SheetActionEmphasis.Destructive
                            } else {
                                SheetActionEmphasis.Primary
                            },
                            onClick = {
                                val cascade = pendingCascade == true
                                pendingCascade = null
                                if (cascade) onCascade(deleteLocalRecords) else onSingle(deleteLocalRecords)
                            },
                        ),
                    ),
                )
            }
        }
        return
    }

    HapiModalBottomSheet(onDismissRequest = onDismiss, opaque = true) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            note?.let {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            warning?.let {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("session-mark-warning"),
                )
            }
            if (destructive) {
                Spacer(Modifier.height(6.dp))
                LocalDeleteRecordsRow(
                    checked = deleteLocalRecords,
                    onCheckedChange = { deleteLocalRecords = it },
                )
            }
            Spacer(Modifier.height(20.dp))
            // 两个动作横排；带「连同子会话」时变三排竖列（DESIGN §4.8）。
            val emphasis = if (destructive) SheetActionEmphasis.Destructive else SheetActionEmphasis.Primary
            val singleAction = SheetAction(
                label = singleLabel,
                emphasis = emphasis,
                onClick = {
                    if (warning != null) pendingCascade = false else onSingle(deleteLocalRecords)
                },
            )
            val cancelAction = SheetAction(
                label = stringResource(R.string.sessions_cancel),
                emphasis = SheetActionEmphasis.Secondary,
                onClick = onDismiss,
            )
            if (cascadeLabel == null) {
                SheetActionGroup(actions = listOf(cancelAction, singleAction))
            } else {
                SheetActionGroup(
                    actions = listOf(
                        singleAction,
                        SheetAction(
                            label = cascadeLabel,
                            emphasis = emphasis,
                            enabled = cascadeEnabled,
                            onClick = {
                                if (warning != null) pendingCascade = true else onCascade(deleteLocalRecords)
                            },
                        ),
                        cancelAction,
                    ),
                )
            }
        }
    }
}

// -------------------------------------------------------------- previews --

@Preview
@Composable
private fun RenameSessionDialogPreview() {
    HapiTheme {
        RenameSessionDialog(initialName = "Fixture sweep", onConfirm = {}, onDismiss = {})
    }
}

@Preview
@Composable
private fun DeleteSessionDialogPreview() {
    HapiTheme {
        DeleteSessionDialog(sessionTitle = "Fixture sweep", onConfirm = { _ -> }, onDismiss = {})
    }
}
