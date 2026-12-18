package app.hapi.companion.feature.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import app.hapi.companion.R
import app.hapi.companion.feature.chat.blocks.AgentEventBlockView
import app.hapi.companion.feature.chat.blocks.AgentReasoningBlockView
import app.hapi.companion.feature.chat.blocks.CliOutputBlockView
import app.hapi.companion.feature.chat.blocks.ImageStackView
import app.hapi.companion.feature.chat.blocks.LocalGroupExpansion
import app.hapi.companion.feature.chat.blocks.ReasoningBody
import app.hapi.companion.ui.components.CollapsibleDetailSection
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.companion.ui.components.TapProbe
import app.hapi.companion.ui.components.hapiPressScale
import app.hapi.companion.ui.components.probeShort
import app.hapi.companion.ui.markdown.MarkdownPiece
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.protocol.chat.AgentEventBlock
import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.CliOutputBlock

/**
 * 一次 Agent 回复直接铺在画布上（2026-12-10 起唯一排版，旧的气泡款已删）。
 *
 * 正文（agent 文本 / 思考 / 事件 / CLI 输出）不再套外层气泡；工具调用照旧
 * 平铺（`flat = true`）。
 *
 * 焦点规则不变：容器不注册手势也不产生语义节点，正文里的**每个自然段仍是
 * 各自的焦点**；只有工具摘要行、链接、尾部的复制按钮是可点元素。
 *
 * 过程两档折叠（2026-12-15）：第一层「过程」行默认收起；点开后第二层顶部是
 * 「思考 N 次」+「查看思考」按钮，思考正文按下按钮才铺开；工具、终端照常各占一行。
 */
/**
 * 拆行后的「回合片」渲染（2026-10-08）。
 *
 * 每片是独立的 LazyColumn 行；行距（与上一个转录行之间）留在内容之外，
 * 与列表间距一致。
 *
 * 焦点规则不变：正文里的每个自然段仍是各自的焦点，
 * 只有工具摘要行、链接、尾部的复制按钮是可点元素。
 */
@Composable
internal fun TurnPieceView(
    item: TurnPieceItem,
    basePath: String?,
    processSteps: Int?,
    /** 「⋯」入口（读屏路径）：打开这一回合的操作菜单。 */
    onMore: (() -> Unit)? = null,
) {
    val hapi = MaterialTheme.hapi
    val first = item.pieceIndex == 0
    val last = item.pieceIndex == item.pieceCount - 1

    val body: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 8.dp,
                    end = 8.dp,
                    // 气泡内边距只在首/末片出现；片与片之间的间距由上一片的
                    // gapAboveDp 还原（回合内 6dp、markdown 块之间 10dp）。
                    top = if (first) 8.dp else item.gapAboveDp.dp,
                    bottom = if (last) 8.dp else 0.dp,
                ),
        ) {
            val block = item.block
            val piece = item.markdownPiece
            when {
                // 过程第二层顶部「思考 N 次」+ 查看/收起思考（2026-12-15）。
                item.thinkingHeader != null -> ProcessThinkingHeaderRow(item.thinkingHeader)
                // 「过程」折叠行（2026-10-10）：思考/工具/终端收成一行，
                // 点一下就地铺开（子行由转录区拼在它后面）。
                item.processFold != null -> ProcessFoldRow(item.processFold)
                // 展开的工具组尾部：进独立群组页的入口（保留原来的浏览能力）。
                item.groupBrowser != null -> GroupBrowserRow(item.groupBrowser)
                // 过程区的碎嘴子（2026-12-09）：复用折叠行的次级文字色，
                // 字号不动，靠颜色与正文拉开层次。
                piece != null && block is AgentTextBlock -> {
                    val content: @Composable () -> Unit = {
                        MarkdownPiece(
                            text = block.text,
                            index = piece,
                            modifier = Modifier.fillMaxWidth().padding(6.dp),
                        )
                    }
                    if (item.chatter) {
                        CompositionLocalProvider(LocalContentColor provides hapi.hint) { content() }
                    } else {
                        content()
                    }
                }
                // 连续图片的堆叠卡（2026-12-09）：照微信，当前这张居中、邻居露边。
                item.imageStack != null -> ImageStackView(
                    images = item.imageStack,
                    modifier = Modifier.fillMaxWidth().padding(6.dp),
                )
                // 「查看思考」展开的思考正文：永久展开、引用式竖线 + 弱化色，
                // 不再套第二层折叠。
                item.revealedThinking && block is AgentReasoningBlock -> ReasoningBody(
                    block = block,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                )
                // 思考只有**一层**折叠（A8，2026-11-22）：里面再套一层
                // CollapsibleDetailSection 会让读者点两次才看到内容。
                block is AgentReasoningBlock -> AgentReasoningBlockView(block)
                block is AgentEventBlock -> AgentEventBlockView(block)
                block is CliOutputBlock -> CollapsibleDetailSection(
                    title = stringResource(R.string.detail_section_terminal),
                    itemCount = 1,
                ) {
                    CliOutputBlockView(block)
                }
                else -> ChatBlockCard(
                    block = block,
                    basePath = basePath,
                    processSteps = processSteps,
                    flat = true,
                )
            }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        if (first) Spacer(Modifier.height(10.dp))
        // 正文直接铺在画布上（2026-12-10 起唯一排版）：没有外层气泡。
        Column(Modifier.fillMaxWidth(), content = { body() })
        // 操作行放在气泡**外面**（2026-11-11 曹大人）：用户消息的「⋯」和时间
        // 一直在气泡下方，Agent 却包在卡片里，两种消息读起来不统一。
        // 2026-11-23：尾行固定为「复制 → ⋯ → 时间」。
        if (item.showTail) {
            Spacer(Modifier.height(6.dp))
            MessageActions(
                text = item.copyText,
                createdAt = item.lastActivityAt,
                probeId = item.turnId,
                onMore = onMore,
                alignTimeEnd = true,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp),
            )
        }
    }
}

/**
 * 过程第二层顶部：左边「思考 N 次」，右边「查看思考 / 收起思考」按钮。
 * 只有过程行展开且这一段有思考时才由转录区生成。
 */
@Composable
private fun ProcessThinkingHeaderRow(header: ThinkingHeaderEntry) {
    val expansion = LocalGroupExpansion.current
    val revealed = expansion?.revealedThinking?.contains(header.foldId) == true
    val chevronRotation by animateFloatAsState(
        targetValue = if (revealed) 180f else 0f,
        animationSpec = Motion.Springs.smooth<Float>(),
        label = "process-thinking-chevron",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .heightIn(min = 48.dp)
            .testTag("process-thinking-header-" + header.foldId),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = MaterialTheme.hapi.hint,
            modifier = Modifier
                .size(16.dp)
                .rotate(chevronRotation),
        )
        Text(
            text = stringResource(R.string.process_thinking_count, header.count),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.hapi.hint,
            modifier = Modifier.padding(start = 4.dp).weight(1f),
        )
        HapiTextButton(
            onClick = {
                TapProbe.record("FIRE process-thinking:" + probeShort(header.foldId))
                expansion?.toggleThinking?.invoke(header.foldId)
            },
            modifier = Modifier.heightIn(min = 48.dp)
                .testTag("process-thinking-toggle-" + header.foldId),
        ) {
            AnimatedContent(
                targetState = revealed,
                transitionSpec = {
                    fadeIn(tween(Motion.Quick)) togetherWith fadeOut(tween(Motion.Micro))
                },
                label = "process-thinking-label",
            ) { isRevealed ->
                Text(
                    stringResource(
                        if (isRevealed) R.string.process_thinking_hide else R.string.process_thinking_show,
                    ),
                )
            }
        }
    }
}

/**
 * 「过程」折叠行：▸ 过程 · 思考 N · 工具 M（· 终端 K），点一下切换展开/折叠。
 * 读屏报自然语言摘要与「已展开/已折叠」；与工具组行同一套交互与按压反馈。
 */
@Composable
private fun ProcessFoldRow(fold: app.hapi.companion.feature.chat.ProcessFoldEntry) {
    val expansion = LocalGroupExpansion.current
    val expanded = expansion?.expanded?.contains(fold.id) == true
    val stateLabel = stringResource(
        if (expanded) R.string.detail_section_expanded else R.string.detail_section_collapsed,
    )
    val parts = listOfNotNull(
        stringResource(R.string.process_thinking, fold.thinking).takeIf { fold.thinking > 0 },
        stringResource(R.string.process_tools, fold.tools).takeIf { fold.tools > 0 },
        stringResource(R.string.process_terminal, fold.terminal).takeIf { fold.terminal > 0 },
    )
    val label = stringResource(R.string.process_fold_label) + " · " + parts.joinToString(" · ")
    val spokenParts = buildList {
        add(stringResource(R.string.process_fold_label))
        if (fold.thinking > 0) add(stringResource(R.string.process_thinking_count, fold.thinking))
        if (fold.tools > 0) add(stringResource(R.string.process_tools_count, fold.tools))
        if (fold.terminal > 0) add(stringResource(R.string.process_terminal_count, fold.terminal))
    }
    val spokenDescription = spokenParts.joinToString(", ")
    val spokenState = if (fold.running) {
        stateLabel + " " + stringResource(R.string.process_fold_running)
    } else {
        stateLabel
    }
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(16.dp)
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = Motion.Springs.smooth<Float>(),
        label = "process-fold-chevron",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) { expansion?.toggle(fold.id) }
            .hapiPressScale(interaction, glowShape = shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f))
            .semantics {
                contentDescription = spokenDescription
                stateDescription = spokenState
            }
            .heightIn(min = 48.dp)
            .testTag("process-fold-" + fold.id)
            .padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // V2.1：左侧 2.5dp 语义竖条，思考中琥珀、完成主色。
        Box(
            Modifier
                .padding(start = 10.dp, end = 8.dp)
                .width(2.5.dp)
                .height(22.dp)
                .background(
                    if (fold.running) MaterialTheme.hapiSemantic.attention
                    else MaterialTheme.colorScheme.primary,
                    RoundedCornerShape(2.dp),
                ),
        )
        // V2 §P1.5：全 app 箭头统一「下 → 上」180°，SpringSmooth。
        // 箭头是装饰：展开状态由整行的 stateDescription 报。
        Icon(
            imageVector = Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = MaterialTheme.hapi.hint,
            modifier = Modifier
                .size(16.dp)
                .rotate(chevronRotation),
        )
        Text(
            text = label,
            modifier = Modifier.padding(start = 4.dp).clearAndSetSemantics {},
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.hapi.hint,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        // 还在跑：三个点依次点亮（2026-12-09，曹大人要的「123123」节拍）。
        // 纯装饰，不重复进入读屏——「进行中」已由 stateDescription 报。
        // V2 §P2.3：结束时不硬消失，150ms 淡出，和呼吸点的收尾同一条时间线。
        AnimatedVisibility(
            visible = fold.running,
            enter = fadeIn(tween(Motion.Quick)) + scaleIn(
                animationSpec = Motion.Springs.snappy<Float>(),
                initialScale = 0.8f,
            ),
            exit = fadeOut(tween(150)) + scaleOut(
                animationSpec = tween(150),
                targetScale = 0.8f,
            ),
        ) {
            RunningDots()
        }
    }
}

/** 跑动三点（V2 §P0.6，2026-12-14）：1.2 秒一轮正弦波，三点相位差 120°。
 *
 *  旧版是「1→2→3 依次点亮」的锯齿波（900ms），节奏偏抢眼。V2 改成连续波：
 *  透明度在 0.35–1 之间起伏、尺寸在 0.88–1.05 之间呼吸，读起来是「在转」，
 *  而同屏的思考光晕（Breath 2400ms）比它慢一倍，两个节拍不会互相打架。
 */
@Composable
private fun RunningDots() {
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
    val color = androidx.compose.material3.MaterialTheme.hapiSemantic.running
    Row(
        modifier = Modifier.padding(start = 6.dp).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { index ->
            val wave = sin(phase - index * (2f * PI.toFloat() / 3f))
            val level = (wave + 1f) / 2f
            Box(
                Modifier
                    .size(4.dp)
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
 * 展开的工具组尾部入口：点开独立群组页（原来的浏览页，大群组有跳转最新工具）。
 * 展开态下每个子工具行各自点进详情，这一行只负责「整组浏览」这条路不丢。
 */
@Composable
private fun GroupBrowserRow(entry: GroupBrowserEntry) {
    val inspection = LocalChatInspection.current
    HapiTextButton(
        onClick = {
            TapProbe.record("FIRE group-browser:" + probeShort(entry.groupId))
            inspection?.openGroup(entry.groupId)
        },
        modifier = Modifier.testTag("chat-group-browser-" + entry.groupId),
    ) {
        Text(stringResource(R.string.chat_group_open_browser, entry.toolCount))
    }
}
