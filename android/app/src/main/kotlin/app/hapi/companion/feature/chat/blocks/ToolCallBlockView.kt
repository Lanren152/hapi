package app.hapi.companion.feature.chat.blocks

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.companion.ui.components.HapiTextButton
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
                    animationSpec = app.hapi.companion.ui.theme.Motion.Springs.smooth(),
                ) + androidx.compose.animation.fadeIn(
                    animationSpec = app.hapi.companion.ui.theme.Motion.effects(
                        app.hapi.companion.ui.theme.Motion.Quick,
                    ),
                ),
                exit = androidx.compose.animation.shrinkVertically(
                    animationSpec = app.hapi.companion.ui.theme.Motion.Springs.smooth(),
                ) + androidx.compose.animation.fadeOut(
                    animationSpec = app.hapi.companion.ui.theme.Motion.effects(
                        app.hapi.companion.ui.theme.Motion.Quick,
                    ),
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
                        shape = RoundedCornerShape(MaterialTheme.radii.block),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = androidx.compose.foundation.BorderStroke(
                            0.5.dp,
                            MaterialTheme.hapiSemantic.attention.copy(alpha = 0.55f),
                        ),
                    ) {
                        Column {
                            Text(
                                stringResource(R.string.chat_tool_awaiting_approval),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                            HapiTextButton(onClick = { inspection?.openTool(block.id) }) {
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
                HapiTextButton(onClick = { inspection?.openTool(block.id) }) {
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
        // 终态也给一句文字：状态章只是视觉，读屏只听终态（2026-11-23）。
        ToolState.COMPLETED -> stringResource(R.string.chat_tool_status_done)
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
            if (!stacked) SummaryStatus(state, expanded, probeId)
        }
        if (stacked) SummaryStatus(state, expanded, probeId)
    }
}

@Composable
private fun SummaryStatus(state: String, expanded: Boolean?, markId: String?) {
    Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        val transitioned = remember(markId, state) {
            markId != null && StatusMarkPlayed.consumeTransition("tool:" + markId, state)
        }
        if (state == ToolState.COMPLETED) {
            // 终态勾常驻；动画只在亲眼看到 running→completed 时播一次。
            StatusMark(animationKey = "done:$markId", play = transitioned) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.hapiSemantic.success,
                    modifier = Modifier.size(12.dp),
                )
            }
        } else {
            StatusMark(
                animationKey = "status:$markId:$state",
                play = transitioned && state == ToolState.ERROR,
            ) {
                ToolStatusIndicator(state)
            }
        }
        // 展开箭头是装饰：整行已有 stateDescription 报状态，读屏不该多停一次。
        if (expanded != null) {
            val chevronRotation by animateFloatAsState(
                targetValue = if (expanded) 180f else 0f,
                animationSpec = Motion.Springs.smooth<Float>(),
                label = "tool-summary-chevron",
            )
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .padding(start = 6.dp)
                    .size(16.dp)
                    .graphicsLayer { rotationZ = chevronRotation }
                    .clearAndSetSemantics {},
            )
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .padding(start = 6.dp)
                    .size(16.dp)
                    .clearAndSetSemantics {},
            )
        }
    }
}

/**
 * 状态章去重（2026-11-23）。
 *
 * 只播**亲眼看到的状态迁移**：
 * - 第一次见到某个 id 的终态（冷启动/直接翻到旧历史）不算迁移，不播；
 * - 行被 LazyColumn 回收后再次组合，lastStatus 已是终态，不播；
 * - 进程内记一次，翻页、重进会话都不重播。
 */
internal object StatusMarkPlayed {
    private val lastStatus = HashMap<String, String>()
    private val played = HashSet<String>()

    /** 记录当前状态（pending/running…），不触发动画。 */
    fun observe(id: String, status: String) {
        lastStatus[id] = status
    }

    /** true = 从别的状态迁到 [status]，且这个组合还没播过。 */
    fun consumeTransition(id: String, status: String): Boolean {
        val previous = lastStatus.put(id, status)
        if (previous == null || previous == status) return false
        return played.add("$id|$status")
    }
}

/**
 * 状态章的一次性入场：160ms 淡入 + 0.9→1 缩放（在 120–180ms 区间内）。
 *
 * - [play] = false 或系统关动画时直接静止终态；
 * - 只做绘制层 alpha/scale，不改变布局，不注册语义；读屏仍只读旁边的文字。
 */
@Composable
internal fun StatusMark(
    animationKey: Any?,
    play: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val progress = remember(animationKey) {
        Animatable(if (play && ValueAnimator.areAnimatorsEnabled()) 0f else 1f)
    }
    LaunchedEffect(animationKey) {
        if (progress.value < 1f) {
            progress.animateTo(1f, Motion.Springs.snappy<Float>())
        }
    }
    Box(
        modifier = modifier.graphicsLayer {
            alpha = progress.value
            val scale = 0.9f + 0.1f * progress.value
            scaleX = scale
            scaleY = scale
        },
    ) {
        content()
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
        "pending" -> {
            // 只读路径也记一笔 pending，随后变成终态时同一套状态章才有「迁移」可播。
            LaunchedEffect(permission.id) {
                StatusMarkPlayed.observe("perm:" + permission.id, "pending")
            }
            PlainSurface(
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
        }
        "approved" -> PermissionLine(
            stringResource(R.string.chat_tool_approved) + (permission.mode?.let { " · $it" } ?: ""),
            markKey = permission.id,
        )
        "denied" -> PermissionLine(
            stringResource(R.string.chat_tool_denied) + (permission.reason?.let { " · $it" } ?: ""),
            error = true,
            markKey = permission.id,
        )
        "resolved" -> PermissionLine(stringResource(R.string.chat_tool_resolved))
        "canceled" -> PermissionLine(stringResource(R.string.chat_tool_canceled))
    }
}

@Composable
private fun PermissionLine(text: String, error: Boolean = false, markKey: String? = null) {
    val markStatus = if (error) "denied" else "approved"
    val play = remember(markKey, markStatus) {
        markKey != null && StatusMarkPlayed.consumeTransition("perm:" + markKey, markStatus)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 6.dp),
    ) {
        if (markKey != null) {
            StatusMark(
                animationKey = "perm:$markKey:$markStatus",
                play = play,
                modifier = Modifier.padding(end = 4.dp),
            ) {
                Icon(
                    imageVector = if (error) Icons.Filled.Close else Icons.Filled.Check,
                    contentDescription = null,
                    tint = if (error) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.hapiSemantic.success
                    },
                    modifier = Modifier.size(12.dp),
                )
            }
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.hapi.hint,
        )
    }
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
