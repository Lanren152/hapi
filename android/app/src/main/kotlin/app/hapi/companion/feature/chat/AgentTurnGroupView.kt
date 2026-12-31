package app.hapi.companion.feature.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import app.hapi.companion.R
import app.hapi.companion.feature.chat.blocks.AgentEventBlockView
import app.hapi.companion.feature.chat.blocks.ImageStackView
import app.hapi.companion.feature.chat.blocks.LocalRichBlockResolvedMessage
import app.hapi.companion.feature.chat.blocks.OrchestratorNoticeDeck
import app.hapi.companion.ui.markdown.MarkdownPiece
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiCardColor
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.protocol.chat.AgentEventBlock
import app.hapi.protocol.chat.AgentTextBlock

/**
 * 拆行后的「回合片」渲染（V4 净化版）：
 *
 * 一级聊天流只保留纯对话、图片堆叠、文件/富卡片以及不可折叠的交互卡（待批准权限、
 * 提问卡、计划卡、子代理）。思考/工具/终端过程迁往二级总览与三级单轮详情，尾部通过
 * 轻量「过程 · N 步」直达该轮三级详情。
 */
@Composable
internal fun TurnPieceView(
    item: TurnPieceItem,
    basePath: String?,
    processSteps: Int?,
    /** V4：该轮总过程步数（>0 时在尾行显示轻量直达入口）。 */
    turnProcessStepCount: Int = item.processStepCount,
    /** V4：点击「过程 · N 步」或运行中等待气泡进入该轮三级详情。 */
    onOpenProcess: (() -> Unit)? = null,
    /** 「⋯」入口（读屏路径）：打开这一回合的操作菜单。 */
    onMore: (() -> Unit)? = null,
) {
    val first = item.pieceIndex == 0
    val last = item.pieceIndex == item.pieceCount - 1

    val body: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 8.dp,
                    end = 8.dp,
                    top = if (first) 8.dp else item.gapAboveDp.dp,
                    bottom = if (last) 8.dp else 0.dp,
                ),
        ) {
            val block = item.block
            val piece = item.markdownPiece
            AnimatedContent(
                targetState = item.waitingDots,
                transitionSpec = {
                    val enter = fadeIn(tween(Motion.Standard, easing = Motion.Effects)) +
                        if (!targetState) {
                            slideInVertically(tween(Motion.Standard, easing = Motion.Effects)) { (it / 5).coerceAtMost(24) }
                        } else {
                            scaleIn(initialScale = 0.92f, animationSpec = tween(Motion.Quick, easing = Motion.Effects))
                        }
                    val exit = fadeOut(tween(Motion.Micro, easing = Motion.Effects)) +
                        scaleOut(targetScale = 0.94f, animationSpec = tween(Motion.Micro, easing = Motion.Effects))
                    (enter togetherWith exit).using(
                        SizeTransform(clip = false) { _, _ -> tween(Motion.Standard, easing = Motion.Effects) },
                    )
                },
                label = "turn-waiting-morph",
            ) { isWaiting ->
                when {
                    isWaiting -> {
                        val waitingLabel = if (turnProcessStepCount > 0) {
                            stringResource(R.string.process_tail_steps, turnProcessStepCount)
                        } else {
                            stringResource(R.string.mascot_status_working)
                        }
                        val pillShape = RoundedCornerShape(18.dp)
                        val bubbleFill = hapiCardColor(MaterialTheme.colorScheme.surfaceContainerLow)
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(pillShape)
                                .then(
                                    if (onOpenProcess != null) {
                                        Modifier.clickable(role = Role.Button, onClick = onOpenProcess)
                                    } else {
                                        Modifier
                                    },
                                )
                                .semantics(mergeDescendants = true) {
                                    contentDescription = waitingLabel
                                }
                                .testTag("chat-turn-waiting-" + item.turnId),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(pillShape)
                                    .background(bubbleFill, pillShape)
                                    .border(
                                        BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                                        pillShape,
                                    )
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                WaitingWaveDots()
                            }
                        }
                    }
                    item.processOnly -> {
                        // 纯过程回合（无正文、无交互卡）在尾行展示「过程 · N 步」，正文区域留空。
                    }
                    piece != null && block is AgentTextBlock -> {
                        CompositionLocalProvider(LocalRichBlockResolvedMessage provides item.resolvedActionMessage) {
                            MarkdownPiece(
                                text = block.text,
                                index = piece,
                                modifier = Modifier.fillMaxWidth().padding(6.dp),
                            )
                        }
                    }
                    item.imageStack != null -> ImageStackView(
                        images = item.imageStack,
                        modifier = Modifier.fillMaxWidth().padding(6.dp),
                    )
                    item.noticeDeck != null -> OrchestratorNoticeDeck(
                        blocks = item.noticeDeck,
                        modifier = Modifier.fillMaxWidth().padding(6.dp),
                    )
                    block is AgentEventBlock -> AgentEventBlockView(block)
                    else -> ChatBlockCard(
                        block = block,
                        basePath = basePath,
                        processSteps = processSteps,
                        flat = true,
                        onMore = onMore,
                    )
                }
            }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        if (first) Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth(), content = { body() })
        if (item.showTail) {
            Spacer(Modifier.height(6.dp))
            MessageActions(
                text = item.copyText,
                createdAt = item.lastActivityAt,
                probeId = item.turnId,
                onMore = onMore,
                alignTimeEnd = true,
                processStepCount = turnProcessStepCount,
                onOpenProcess = onOpenProcess,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp),
            )
        }
    }
}

/** 跑动三点（1.2 秒一轮正弦波，三点相位差 120°）。用于二级/三级过程行内。 */
@Composable
internal fun RunningDots(
    dotSize: Dp = 4.dp,
    dotSpacing: Dp = 3.dp,
) {
    val transition = rememberInfiniteTransition(label = "process-dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = Motion.DotsWave, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "process-dots-phase",
    )
    val color = MaterialTheme.hapiSemantic.running
    Row(
        modifier = Modifier.padding(start = 2.dp).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(dotSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { index ->
            val wave = sin(phase - index * (2f * PI.toFloat() / 3f))
            val level = (wave + 1f) / 2f
            Box(
                Modifier
                    .size(dotSize)
                    .graphicsLayer {
                        alpha = 0.35f + 0.65f * level
                        val scale = 0.88f + 0.17f * level
                        scaleX = scale
                        scaleY = scale
                    }
                    .background(color, CircleShape),
            )
        }
    }
}

/**
 * V4.5 Gemini 风格运行中等待气泡三点波浪：
 * 3 颗 7.5dp 圆点自左向右依次放大（0.72 → 1.12，峰值约 8.4dp）并提亮（0.28 → 1.0）。
 */
@Composable
internal fun WaitingWaveDots() {
    val transition = rememberInfiniteTransition(label = "waiting-wave-dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = Motion.DotsWave, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "waiting-wave-phase",
    )
    val dotColor = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier.clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { index ->
            val raw = sin(phase - index * 1.15f)
            val level = ((raw + 1f) * 0.5f).let { it * it }
            Box(
                Modifier
                    .size(7.5.dp)
                    .graphicsLayer {
                        alpha = 0.28f + 0.72f * level
                        val scale = 0.74f + 0.38f * level
                        scaleX = scale
                        scaleY = scale
                    }
                    .background(dotColor, CircleShape),
            )
        }
    }
}
