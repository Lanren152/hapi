package app.hapi.companion.feature.sessions

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import app.hapi.companion.R
import app.hapi.companion.ui.theme.HapiTheme

/**
 * Session-op confirmation dialogs (B-M3ce), shared by the session-list sheet
 * and the chat top-bar overflow menu.
 */

/** Rename prompt: prefilled text field, confirm disabled while blank (hub: 1–255 chars). */
@Composable
fun RenameSessionDialog(
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sessions_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(255) },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.sessions_rename_placeholder)) },
                modifier = androidx.compose.ui.Modifier.testTag("rename-field"),
                // 默认名是按发送内容第一句起的，往往要整条换掉；
                // 一键清空比长按全选快（2026-11-02 曹大人提）。
                trailingIcon = if (name.isEmpty()) {
                    null
                } else {
                    {
                        IconButton(
                            onClick = { name = "" },
                            modifier = androidx.compose.ui.Modifier.testTag("rename-clear"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Clear,
                                contentDescription = stringResource(R.string.sessions_rename_clear),
                            )
                        }
                    }
                },
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onConfirm(name.trim()) },
            ) { Text(stringResource(R.string.sessions_action_rename)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.sessions_cancel)) }
        },
    )
}

/**
 * Delete confirmation — destructive and irreversible on the hub.
 *
 * [warning] 非空（任务管家 / 任务目标会话）时先展示提醒，确认后再走一步
 * 「再次确认」，避免把任务依赖的会话误删。
 */
@Composable
fun DeleteSessionDialog(
    sessionTitle: String,
    onConfirm: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    warning: String? = null,
) {
    var confirmAgain by remember { mutableStateOf(false) }
    var deleteLocalRecords by remember { mutableStateOf(false) }
    if (warning != null && confirmAgain) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.sessions_confirm_again)) },
            text = {
                Column {
                    Text(warning, modifier = Modifier.testTag("session-mark-warning"))
                    LocalDeleteRecordsRow(
                        checked = deleteLocalRecords,
                        onCheckedChange = { deleteLocalRecords = it },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { onConfirm(deleteLocalRecords) }) {
                    Text(
                        stringResource(R.string.sessions_delete_confirm_again),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.sessions_cancel)) }
            },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sessions_delete_title)) },
        text = {
            Column {
                Text(stringResource(R.string.sessions_delete_message, sessionTitle))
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
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (warning != null) confirmAgain = true else onConfirm(deleteLocalRecords)
                },
            ) {
                Text(
                    stringResource(R.string.sessions_action_delete),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.sessions_cancel)) }
        },
    )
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
        Checkbox(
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
    val accent = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    // null = 第一步；false = 待确认单条；true = 待确认级联。
    var pendingCascade by remember { mutableStateOf<Boolean?>(null) }
    var deleteLocalRecords by remember { mutableStateOf(false) }
    if (warning != null && pendingCascade != null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.sessions_confirm_again)) },
            text = { Text(warning, modifier = Modifier.testTag("session-mark-warning")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cascade = pendingCascade == true
                        pendingCascade = null
                        if (cascade) onCascade(deleteLocalRecords) else onSingle(deleteLocalRecords)
                    },
                ) {
                    // 第二步只做「确认/取消」，不再复用第一步的动作标签——那会把
                    // 「仅删除这一条」写在真正要级联执行的按钮上。
                    Text(stringResource(R.string.session_mark_confirm), color = accent)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.sessions_cancel)) }
            },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(body)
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
                    LocalDeleteRecordsRow(
                        checked = deleteLocalRecords,
                        onCheckedChange = { deleteLocalRecords = it },
                    )
                }
                Spacer(Modifier.height(14.dp))
                ScopeOption(
                    label = singleLabel,
                    color = accent,
                    enabled = true,
                    onClick = {
                        if (warning != null) pendingCascade = false else onSingle(deleteLocalRecords)
                    },
                )
                if (cascadeLabel != null) {
                    Spacer(Modifier.height(4.dp))
                    ScopeOption(
                        label = cascadeLabel,
                        color = accent,
                        enabled = cascadeEnabled,
                        onClick = {
                            if (warning != null) pendingCascade = true else onCascade(deleteLocalRecords)
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.sessions_cancel)) }
        },
    )
}

@Composable
private fun ScopeOption(label: String, color: Color, enabled: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Text(
            text = label,
            color = if (enabled) color else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth(),
        )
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
