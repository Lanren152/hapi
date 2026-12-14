package app.hapi.companion.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.components.A11yCacheRepair
import app.hapi.companion.ui.components.HapiModalBottomSheet
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.rememberHapiSheetState
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.companion.ui.theme.spacing
import app.hapi.companion.ui.components.HapiTextButton

/**
 * 待授权面板（2026-12-09）：从状态条「等待授权」直接打开。
 *
 * 为什么要有这一页：聊天里那张审批卡依赖 reducer 把请求挂到工具块上；
 * agy / MCP 这类请求可能因为没有对应工具消息、或落在窗口之外而根本
 * 没有卡，点「跳到审批」等于跳到空处。这里直接读 `agentState.requests`，
 * 每条请求都能在手机上批准或拒绝，和卡上的动作走同一套 [resolvePermission]。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PendingApprovalsSheet(
    requests: List<PendingApprovalUi>,
    onAllow: (String) -> Unit,
    onDeny: (String) -> Unit,
    onDismiss: () -> Unit,
) {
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("header") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.chat_pending_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.chat_pending_sheet_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.hapi.hint,
                    )
                }
            }
            requests.forEach { request ->
                item(request.id) {
                    PendingApprovalCard(
                        request = request,
                        onAllow = { onAllow(request.id) },
                        onDeny = { onDeny(request.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingApprovalCard(
    request: PendingApprovalUi,
    onAllow: () -> Unit,
    onDeny: () -> Unit,
) {
    PlainSurface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(MaterialTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
        ) {
            Text(
                text = request.tool,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            request.preview?.takeIf { it.isNotBlank() }?.let { preview ->
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                HapiTextButton(onClick = onDeny) {
                    Text(
                        text = stringResource(R.string.chat_perm_deny),
                        color = MaterialTheme.hapiSemantic.danger,
                    )
                }
                Button(
                    onClick = onAllow,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.hapi.progress,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text(stringResource(R.string.chat_perm_allow))
                }
            }
        }
    }
}
