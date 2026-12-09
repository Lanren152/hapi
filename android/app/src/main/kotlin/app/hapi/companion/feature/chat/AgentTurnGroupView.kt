package app.hapi.companion.feature.chat

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.companion.feature.chat.blocks.AgentEventBlockView
import app.hapi.companion.feature.chat.blocks.AgentReasoningBlockView
import app.hapi.companion.feature.chat.blocks.CliOutputBlockView
import app.hapi.companion.feature.chat.blocks.ImageStackView
import app.hapi.companion.ui.components.CollapsibleDetailSection
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.TapProbe
import app.hapi.companion.ui.components.probeShort
import app.hapi.companion.ui.markdown.MarkdownPiece
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.protocol.chat.AgentEventBlock
import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.ChatBlock
import app.hapi.protocol.chat.CliOutputBlock
import app.hapi.protocol.chat.VisibleChatBlock

/**
 * 一次 Agent 回复 = 一个一级大气泡。
 *
 * 层次（用户定稿）：
 * - **一级气泡**：整轮回复的外壳，浅色描边感的大圆角（左下角收窄成尾巴）。
 * - **二级气泡**：正文（agent 文本 / 思考 / 事件 / CLI 输出）各自一个内凹小气泡，
 *   与一级底色差一档，形成「凹陷」的层次。
 * - **工具调用**：直接在**一级气泡这一层**平铺显示（`flat = true`），不再套二级气泡。
 *
 * 焦点规则不变：气泡用 [PlainSurface] 自绘（没有 `pointerInput`、没有语义容器），
 * 正文里的**每个自然段仍是各自的焦点**；只有工具摘要行、链接、尾部的复制按钮是
 * 可点元素。
 *
 * 设置里的「只听回复正文」打开后，思考与终端输出折叠为一行摘要——长会话里读屏
 * 不再被大段执行细节淹没，只听 Agent 真正说的话。
 */
/**
 * 拆行后的「回合片」渲染（2026-10-08）。
 *
 * 每片是独立的 LazyColumn 行；气泡背景按片拼接——首片画上圆角、末片画下圆角、
 * 中间为方角，片与片紧挨着，视觉上与拆行前的一整个气泡一致。
 * 行距（与上一个转录行之间）留在**气泡之外**，与旧的列表间距相同。
 *
 * 焦点规则不变：气泡用 [PlainSurface] 自绘，正文里的每个自然段仍是各自的焦点，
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
    val display = LocalChatDisplay.current
    val hapi = MaterialTheme.hapi
    val proseOnly = display.proseOnly
    val first = item.pieceIndex == 0
    val last = item.pieceIndex == item.pieceCount - 1
    val shape = when {
        item.pieceCount == 1 -> RoundedCornerShape(
            topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 4.dp,
        )
        first -> RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
        last -> RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 4.dp)
        else -> RectangleShape
    }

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
                // 思考只有**一层**折叠（A8，2026-11-22）：里面再套一层
                // CollapsibleDetailSection 会让读者点两次才看到内容。
                block is AgentReasoningBlock -> if (proseOnly) {
                    FoldedProseLine(stringResource(R.string.chat_folded_reasoning))
                } else {
                    AgentReasoningBlockView(block)
                }
                block is AgentEventBlock -> AgentEventBlockView(block)
                block is CliOutputBlock -> if (proseOnly) {
                    FoldedProseLine(stringResource(R.string.chat_folded_output))
                } else {
                    CollapsibleDetailSection(
                        title = stringResource(R.string.detail_section_terminal),
                        itemCount = 1,
                    ) {
                        CliOutputBlockView(block)
                    }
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
        if (display.bubbles && !display.readingMode) {
            // 加一道 0.5dp 描边（2026-11-11 曹大人反馈「Agent 背景没变化」）：
            // 浅色主题里纸白卡压在近白页面上只有 1.2:1，没有描边就看不见边界，
            // 开关阅读模式看起来像什么都没发生。
            PlainSurface(
                color = hapi.agentBubble,
                contentColor = hapi.onAgentBubble,
                shape = shape,
                border = app.hapi.companion.ui.theme.hapiCardBorder(),
                modifier = Modifier.fillMaxWidth(),
                content = body,
            )
        } else {
            // Full-width mode: no outer bubble, prose stays on the canvas.
            Column(Modifier.fillMaxWidth(), content = { body() })
        }
        // 操作行放在气泡**外面**（2026-11-11 曹大人）：用户消息的「⋯」和时间
        // 一直在气泡下方，Agent 却包在卡片里，两种消息读起来不统一。
        // 2026-11-23：尾行固定为「复制 → ⋯ → 时间」；回复详情收进 ⋯ 菜单。
        if (item.showTail) {
            Spacer(Modifier.height(6.dp))
            MessageActions(
                text = item.copyText,
                createdAt = item.lastActivityAt,
                probeId = item.turnId,
                onMore = onMore,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/**
 * 「过程」折叠行：▸ 过程 · 思考 N · 工具 M（· 终端 K），点一下切换展开/折叠。
 * 读屏经 stateDescription 报「已展开/已折叠」；与工具组行同一套交互。
 */
@Composable
private fun ProcessFoldRow(fold: app.hapi.companion.feature.chat.ProcessFoldEntry) {
    val expansion = app.hapi.companion.feature.chat.blocks.LocalGroupExpansion.current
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
    val spokenState = if (fold.running) {
        stateLabel + " " + stringResource(R.string.process_fold_running)
    } else {
        stateLabel
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expansion?.toggle(fold.id) }
            .semantics { stateDescription = spokenState }
            .heightIn(min = 48.dp)
            .testTag("process-fold-" + fold.id)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 箭头是装饰：展开状态由整行的 stateDescription 报，读屏不再单独念 ▸/▾。
        Text(
            text = if (expanded) "▾" else "▸",
            modifier = Modifier.padding(end = 4.dp).clearAndSetSemantics {},
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.hapi.hint,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.hapi.hint,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        // 还在跑：三个点依次点亮（2026-12-09，曹大人要的「123123」节拍）。
        // 纯装饰，不重复进入读屏——「进行中」已由 stateDescription 报。
        if (fold.running) RunningDots()
    }
}

/** 跑动三点：一秒一轮，1→2→3 依次亮。 */
@Composable
private fun RunningDots() {
    val transition = rememberInfiniteTransition(label = "process-dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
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
            val alpha = (1f - kotlin.math.abs(phase - index)).coerceIn(0.2f, 1f)
            androidx.compose.foundation.layout.Box(
                Modifier
                    .size(4.dp)
                    .background(color.copy(alpha = alpha), CircleShape),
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
    TextButton(
        onClick = {
            TapProbe.record("FIRE group-browser:" + probeShort(entry.groupId))
            inspection?.openGroup(entry.groupId)
        },
        modifier = Modifier.testTag("chat-group-browser-" + entry.groupId),
    ) {
        Text(stringResource(R.string.chat_group_open_browser, entry.toolCount))
    }
}

/**
 * 「只听回复正文」模式下被折叠掉的一段内容：一行灰色小字说明这里原本有什么，
 * 只占一个焦点，不再朗读全文。
 */
@Composable
private fun FoldedProseLine(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.hapi.hint,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
    )
}
