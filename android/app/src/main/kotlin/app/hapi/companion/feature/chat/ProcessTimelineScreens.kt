package app.hapi.companion.feature.chat

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.feature.chat.blocks.AgentReasoningBlockView
import app.hapi.companion.feature.chat.blocks.CliOutputBlockView
import app.hapi.companion.feature.chat.blocks.ToolGroupBlockView
import app.hapi.companion.ui.components.AgentMascot
import app.hapi.companion.ui.components.CollapsibleDetailSection
import app.hapi.companion.ui.components.HapiFloatingTopBar
import app.hapi.companion.ui.components.HapiOverlayScaffold
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.hapiPageHazeSource
import app.hapi.companion.ui.components.hapiPressScale
import app.hapi.companion.ui.theme.HapiTypography
import app.hapi.companion.ui.theme.LocalAmbientMotion
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.ReadingColumn
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiCardColor
import app.hapi.companion.ui.theme.hapiLightGlassCard
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.spacing
import app.hapi.protocol.catalog.Flavors
import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.CliOutputBlock
import app.hapi.protocol.chat.ToolGroupBlock

/**
 * 二级页：本会话过程总览（`turns` 路由）。
 *
 * 顶部居中 64dp 放大版吉祥物舞台（含 Agent 名称、原顶栏会话元信息副标题与汇总统计），
 * 下方倒序展示各回合轻玻璃卡片，最新或运行中的回合排最顶。
 */
@Composable
internal fun SessionProcessOverviewScreen(
    state: ChatUiState,
    onOpenTurn: (String) -> Unit,
    onClose: () -> Unit,
) {
    val turns = state.turnProcesses
    val totalThinking = remember(turns) { turns.sumOf { it.thinkingCount } }
    val totalTools = remember(turns) { turns.sumOf { it.toolCount } }
    val agentName = state.flavor?.takeIf { it.isNotBlank() }?.let { Flavors.label(it) }
        ?: stringResource(R.string.process_overview_default_agent)
    val summaryStats = if (state.hasMore) {
        stringResource(R.string.process_overview_stats_loaded, turns.size, totalThinking, totalTools)
    } else {
        stringResource(R.string.process_overview_stats_total, turns.size, totalThinking, totalTools)
    }

    HapiOverlayScaffold(
        floatingTopBar = true,
        topBar = {
            HapiFloatingTopBar(
                title = "",
                hideTitleCapsule = true,
                navigation = {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("process-overview-close")) {
                        Icon(
                            painterResource(R.drawable.ic_close_stroke),
                            contentDescription = stringResource(R.string.chat_close_reader),
                        )
                    }
                },
            )
        },
    ) { padding ->
        ReadingColumn(Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .hapiPageHazeSource()
                    .testTag("process-overview-list"),
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = 28.dp,
                    start = MaterialTheme.spacing.xl,
                    end = MaterialTheme.spacing.xl,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "stage") {
                    val ambientMotion = LocalAmbientMotion.current && ValueAnimator.areAnimatorsEnabled()
                    val mascotScale = remember { Animatable(if (ambientMotion) 0.56f else 1f) }
                    LaunchedEffect(ambientMotion) {
                        if (ambientMotion) {
                            mascotScale.animateTo(1f, Motion.Springs.smooth())
                        } else {
                            mascotScale.snapTo(1f)
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AgentMascot(
                            flavor = state.flavor,
                            state = state.mascot.mascotState,
                            size = 64.dp,
                            online = null,
                            modifier = Modifier.graphicsLayer {
                                scaleX = mascotScale.value
                                scaleY = mascotScale.value
                                transformOrigin = TransformOrigin(0.5f, 0f)
                            },
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = agentName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        state.header.subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        val statusText = if (state.header.thinking) {
                            state.mascot.liveActivityLabel?.let {
                                stringResource(R.string.process_overview_running_activity, it)
                            } ?: stringResource(R.string.process_overview_running_tools, totalTools)
                        } else {
                            summaryStats
                        }
                        Text(
                            text = statusText,
                            style = HapiTypography.monoLabel(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (turns.isEmpty()) {
                    item(key = "empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.process_overview_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    items(turns, key = { it.turnId }) { turn ->
                        TurnProcessCard(
                            turn = turn,
                            onClick = { onOpenTurn(turn.turnId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TurnProcessCard(
    turn: TurnProcessSummary,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(MaterialTheme.radii.card)
    val interaction = remember { MutableInteractionSource() }
    val glass = MaterialTheme.hapi.glassSurface != null
    val title = turn.promptPreview
        ?: stringResource(R.string.process_turn_fallback_title, turn.turnNumber)
    val counts = listOfNotNull(
        stringResource(R.string.process_thinking, turn.thinkingCount).takeIf { turn.thinkingCount > 0 },
        stringResource(R.string.process_tools, turn.toolCount).takeIf { turn.toolCount > 0 },
        stringResource(R.string.process_terminal, turn.terminalCount).takeIf { turn.terminalCount > 0 },
    ).joinToString(" · ")

    PlainSurface(
        shape = shape,
        color = if (glass) Color.Transparent else hapiCardColor(MaterialTheme.colorScheme.surfaceContainerLow),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (glass) Modifier.hapiLightGlassCard(shape = shape) else Modifier)
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .hapiPressScale(interaction, glowShape = shape)
            .testTag("process-turn-card-${turn.turnId}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                when {
                    turn.needsApproval -> {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.hapiSemantic.attention),
                        )
                    }
                    turn.running -> {
                        RunningDots()
                    }
                    turn.lastActivityAt > 0L -> {
                        Text(
                            text = rememberMessageTimestamp(turn.lastActivityAt),
                            style = HapiTypography.monoLabel(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (counts.isNotEmpty()) {
                Text(
                    text = counts,
                    style = HapiTypography.monoLabel(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (turn.running && !turn.liveActivityLabel.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.process_turn_live_subtitle, turn.liveActivityLabel),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapiSemantic.running,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 三级页：单轮步骤详情（`turn/{turnId}` 路由）。
 *
 * 按真实时间正序展示该轮全部思考、工具调用、工具组、终端输出与过渡文字；
 * 点按单条工具或工具组直接衔接 `ChatHost` 既有 `tool/{id}`、`process/{id}`、`group/{id}` 路由。
 */
@Composable
internal fun TurnProcessDetailScreen(
    turn: TurnProcessSummary?,
    basePath: String?,
    processSteps: Map<String, Int>,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    val title = turn?.promptPreview
        ?: turn?.let { stringResource(R.string.process_turn_fallback_title, it.turnNumber) }
        ?: stringResource(R.string.process_fold_label)

    HapiOverlayScaffold(
        floatingTopBar = true,
        topBar = {
            HapiFloatingTopBar(
                title = title,
                navigation = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("process-detail-back")) {
                        Icon(
                            painterResource(R.drawable.ic_arrow_back_stroke),
                            contentDescription = stringResource(R.string.chat_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("process-detail-close")) {
                        Icon(
                            painterResource(R.drawable.ic_close_stroke),
                            contentDescription = stringResource(R.string.chat_close_reader),
                        )
                    }
                },
            )
        },
    ) { padding ->
        ReadingColumn(Modifier.fillMaxSize()) {
            if (turn == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.process_turn_missing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                val steps = remember(turn.steps) { turn.steps.distinctById { it.stableId } }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .hapiPageHazeSource()
                        .testTag("process-detail-list"),
                    contentPadding = PaddingValues(
                        top = padding.calculateTopPadding() + 8.dp,
                        bottom = 28.dp,
                        start = MaterialTheme.spacing.lg,
                        end = MaterialTheme.spacing.lg,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (turn.running) {
                        item(key = "live-header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .semantics(mergeDescendants = true) {},
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = turn.liveActivityLabel?.let {
                                        stringResource(R.string.process_turn_live_subtitle, it)
                                    } ?: stringResource(R.string.process_fold_running),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.hapiSemantic.running,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                RunningDots()
                            }
                        }
                    }

                    items(steps, key = { it.stableId }, contentType = { it.contentKind }) { step ->
                        when (step) {
                            is AgentReasoningBlock -> AgentReasoningBlockView(step)
                            is CliOutputBlock -> CollapsibleDetailSection(
                                title = stringResource(R.string.detail_section_terminal),
                                itemCount = 1,
                            ) {
                                CliOutputBlockView(step)
                            }
                            is ToolGroupBlock -> ToolGroupBlockView(
                                block = step,
                                basePath = basePath,
                                flat = false,
                            )
                            is AgentTextBlock -> {
                                CompositionLocalProvider(LocalContentColor provides MaterialTheme.hapi.hint) {
                                    ChatBlockCard(
                                        block = step,
                                        basePath = basePath,
                                        processSteps = null,
                                        flat = true,
                                    )
                                }
                            }
                            else -> ChatBlockCard(
                                block = step,
                                basePath = basePath,
                                processSteps = processSteps[step.stableId],
                                flat = true,
                            )
                        }
                    }
                }
            }
        }
    }
}
