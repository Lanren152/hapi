package app.hapi.companion.feature.chat.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hapi.companion.R
import app.hapi.companion.feature.chat.LocalChatInteractions
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.StatusDot
import app.hapi.companion.ui.components.TapProbe
import app.hapi.companion.ui.components.probeBounds
import app.hapi.companion.ui.components.probeShort
import app.hapi.companion.ui.components.probeTouch
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.protocol.chat.ChatToolCall
import app.hapi.protocol.chat.ToolCallBlock
import app.hapi.protocol.chat.ToolPermission
import app.hapi.protocol.chat.ToolState
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Conversation summary; ordinary payloads and sidechains live in screen-owned
 * destinations. Plan proposals start expanded inline before approval controls
 * and retain explicit folding across input updates.
 */
@Composable
fun ToolCallBlockView(
    block: ToolCallBlock,
    basePath: String?,
    modifier: Modifier = Modifier,
    processSteps: Int? = null,
    /** Inside an agent bubble: no card chrome, just the summary row. */
    flat: Boolean = false,
) {
    val tool = block.tool
    val resources = LocalContext.current.resources
    val presentation = remember(tool.name, tool.input, tool.description, basePath, resources) {
        app.hapi.companion.feature.chat.toolSummaryPresentation(tool, basePath, resources)
    }
    val inspection = app.hapi.companion.feature.chat.LocalChatInspection.current
    val steps = processSteps ?: block.children.size.takeIf { app.hapi.companion.feature.chat.opensToolProcess(block) }
    val planProposal = isPlanProposalTool(tool.name)
    // An output-first placeholder can acquire its real tool name later. Open a
    // newly recognized plan, but retain explicit folding across input updates.
    var expanded by rememberSaveable(block.id, planProposal) { mutableStateOf(planProposal) }

    PlainSurface(
        shape = RoundedCornerShape(if (flat) MaterialTheme.radii.small else MaterialTheme.radii.block),
        color = if (flat) androidx.compose.ui.graphics.Color.Transparent
        else app.hapi.companion.ui.theme.hapiCardColor(MaterialTheme.colorScheme.surfaceContainerLow),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = if (flat) null else app.hapi.companion.ui.theme.hapiCardBorder(),
        modifier = modifier
            .fillMaxWidth()
            .probeBounds("tool:" + probeShort(block.id)),
    ) {
        Column {
            ToolSummaryRow(
                presentation, tool.state, expanded = expanded.takeIf { planProposal },
                onClick = {
                    TapProbe.record("FIRE tool:" + probeShort(block.id))
                    if (planProposal) expanded = !expanded else inspection?.openTool(block.id)
                },
                probeId = block.id,
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = planProposal && expanded,
                enter = androidx.compose.animation.expandVertically(
                    animationSpec = app.hapi.companion.ui.theme.Motion.enter(app.hapi.companion.ui.theme.Motion.Collapse),
                ) + androidx.compose.animation.fadeIn(
                    animationSpec = app.hapi.companion.ui.theme.Motion.enter(app.hapi.companion.ui.theme.Motion.Collapse),
                ),
                exit = androidx.compose.animation.shrinkVertically(
                    animationSpec = app.hapi.companion.ui.theme.Motion.enter(app.hapi.companion.ui.theme.Motion.Collapse),
                ) + androidx.compose.animation.fadeOut(
                    animationSpec = app.hapi.companion.ui.theme.Motion.enter(app.hapi.companion.ui.theme.Motion.Collapse),
                ),
            ) {
                ToolCallBody(
                    tool = tool,
                    basePath = basePath,
                    modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                )
            }

            if (planProposalMarkdown(tool) != null) {
                LocalChatInteractions.current?.let { interactions ->
                    CodexPlanActionsView(planId = tool.id, interactions = interactions)
                }
            }

            tool.permission?.let { permission ->
                val interactions = LocalChatInteractions.current
                if (permission.status == "pending" && interactions != null) {
                    PlainSurface(
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f),
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    ) {
                        Column {
                            Text(
                                stringResource(R.string.chat_tool_awaiting_approval),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                            androidx.compose.material3.TextButton(onClick = { inspection?.openTool(block.id) }) {
                                Text(stringResource(R.string.chat_view_full_input))
                            }
                            PendingPermissionFooter(
                                tool = tool, requestId = permission.id, flavor = interactions.flavor,
                                override = interactions.permissionOverrides[permission.id],
                                onAction = interactions.resolvePermission,
                            )
                        }
                    }
                } else PermissionStateRow(permission)
            }
            if (steps != null) {
                androidx.compose.material3.TextButton(onClick = { inspection?.openTool(block.id) }) {
                    Text(stringResource(R.string.chat_view_process, steps))
                }
            }
        }
    }
}

@Composable
internal fun ToolSummaryRow(
    presentation: app.hapi.companion.feature.chat.ToolCardPresentation,
    state: String,
    expanded: Boolean? = null,
    onClick: () -> Unit,
    probeId: String? = null,
    /** 附加状态（如群组行「已展开/已折叠」），拼在工具状态后面给读屏。 */
    expansionLabel: String? = null,
) {
    val stacked = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f
    // 运行态的转圈没有任何语义，读屏听不到「还在跑」；把状态挂到整行的
    // stateDescription 上，焦点扫到工具行就会带上状态。
    val stateLabel = when (state) {
        ToolState.RUNNING -> stringResource(R.string.chat_tool_status_running)
        ToolState.PENDING -> stringResource(R.string.chat_tool_status_pending)
        ToolState.ERROR -> stringResource(R.string.chat_tool_status_error)
        else -> null
    }
    val described = listOfNotNull(stateLabel, expansionLabel).joinToString(" · ").takeIf { it.isNotEmpty() }
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .semantics { described?.let { stateDescription = it } }
            .then(Modifier.heightIn(min = 48.dp))
            .probeTouch("trow:" + probeShort(probeId))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 24dp 的图标块：阅读模式下没有卡片，工具行需要一个视觉锚点，
            // 否则一串文字浮在灰底上，看着空。经典模式里它也让行更整齐。
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(24.dp)
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        RoundedCornerShape(7.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = presentation.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(presentation.title, style = MaterialTheme.typography.bodyMedium, maxLines = if (stacked) 2 else 1, overflow = TextOverflow.Ellipsis)
                presentation.subtitle?.let {
                    Text(it, style = app.hapi.companion.ui.theme.HapiTypography.caption,
                        color = MaterialTheme.hapi.hint, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!stacked) SummaryStatus(state, expanded)
        }
        if (stacked) SummaryStatus(state, expanded)
    }
}

@Composable
private fun SummaryStatus(state: String, expanded: Boolean?) {
    Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (state != ToolState.COMPLETED) ToolStatusIndicator(state)
        Text(if (expanded == true) "⌄" else "›", modifier = Modifier.padding(start = 8.dp), color = MaterialTheme.hapi.hint)
    }
}

/**
 * 工具行的状态指示。
 *
 * 与状态栏共用同一套语义：**颜色只在圆点上**，文字用常规前景色。
 * 以前这里是转圈 + 两种药丸 + 对勾混用，同一件事有好几种样子；现在统一成
 * 「圆点 + 文字」。
 */
@Composable
internal fun ToolStatusIndicator(state: String) {
    val label: String
    val color: androidx.compose.ui.graphics.Color
    val pulsing: Boolean
    when (state) {
        ToolState.RUNNING -> {
            label = stringResource(R.string.chat_tool_status_running)
            color = MaterialTheme.hapiSemantic.running
            pulsing = true
        }
        ToolState.PENDING -> {
            label = stringResource(R.string.chat_tool_status_pending)
            color = MaterialTheme.hapiSemantic.attention
            pulsing = false
        }
        ToolState.ERROR -> {
            label = stringResource(R.string.chat_tool_status_error)
            color = MaterialTheme.hapiSemantic.danger
            pulsing = false
        }
        else -> {
            label = stringResource(R.string.chat_tool_status_done)
            color = MaterialTheme.hapiSemantic.success
            pulsing = false
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StatusDot(color = color, pulsing = pulsing, size = 8.dp)
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/**
 * Read-only permission verdict: highlighted banner while pending (renders
 * only without a [LocalChatInteractions] provider — previews/tests; the live
 * chat replaces it with [PendingPermissionFooter]), subdued line once decided.
 */
@Composable
private fun PermissionStateRow(permission: ToolPermission) {
    when (permission.status) {
        "pending" -> PlainSurface(
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text(
                    text = stringResource(R.string.chat_tool_awaiting_approval_badge),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        "approved" -> PermissionLine(
            stringResource(R.string.chat_tool_approved) + (permission.mode?.let { " · $it" } ?: ""),
        )
        "denied" -> PermissionLine(
            stringResource(R.string.chat_tool_denied) + (permission.reason?.let { " · $it" } ?: ""),
            error = true,
        )
        "resolved" -> PermissionLine(stringResource(R.string.chat_tool_resolved))
        "canceled" -> PermissionLine(stringResource(R.string.chat_tool_canceled))
    }
}

@Composable
private fun PermissionLine(text: String, error: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.hapi.hint,
        modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 6.dp),
    )
}

// -------------------------------------------------------------- previews --

internal fun previewToolCall(
    id: String,
    name: String,
    state: String = ToolState.COMPLETED,
    input: Map<String, String> = emptyMap(),
    permission: ToolPermission? = null,
): ToolCallBlock = ToolCallBlock(
    id = id,
    localId = null,
    createdAt = 0,
    invokedAt = null,
    tool = ChatToolCall(
        id = id,
        name = name,
        state = state,
        input = JsonObject(input.mapValues { (_, value) -> JsonPrimitive(value) }),
        createdAt = 0,
        description = null,
        permission = permission,
    ),
    children = emptyList(),
    meta = null,
)

@Preview(showBackground = true)
@Composable
private fun ToolCallBlockPreview() {
    HapiTheme {
        PlainSurface(
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RectangleShape,
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ToolCallBlockView(
                    previewToolCall("t1", "Bash", ToolState.RUNNING, mapOf("command" to "bun test --watch")),
                    basePath = null,
                )
                ToolCallBlockView(
                    previewToolCall("t2", "Read", input = mapOf("file_path" to "/repo/web/src/chat/reducer.ts")),
                    basePath = "/repo",
                )
                ToolCallBlockView(
                    previewToolCall(
                        "t3",
                        "Bash",
                        ToolState.PENDING,
                        mapOf("command" to "rm -rf build"),
                        permission = ToolPermission(
                            id = "p1",
                            status = "pending",
                            presence = setOf("id", "status"),
                        ),
                    ),
                    basePath = null,
                )
            }
        }
    }
}
