package app.hapi.companion.feature.chat

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.HapiGlassBackdrop
import app.hapi.companion.R
import app.hapi.companion.feature.chat.share.ShareTurnDialog
import app.hapi.companion.feature.chat.share.ShareTurnSelection
import app.hapi.companion.ui.components.CLIPBOARD_TEXT_LIMIT
import app.hapi.companion.ui.components.FullTextActionResult
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.hapiPageHazeSource
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import app.hapi.companion.ui.components.copyOrExportText
import app.hapi.companion.ui.components.exportFullText
import app.hapi.companion.ui.components.TapProbe
import app.hapi.companion.ui.components.TapProbeOverlay
import app.hapi.companion.ui.components.probeBounds
import app.hapi.companion.ui.components.probeShort
import app.hapi.companion.ui.components.probeTouch
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.spacing
import app.hapi.companion.ui.components.tapProbeListener
import app.hapi.companion.ui.components.notifyA11ySubtreeChanged
import app.hapi.companion.ui.components.HapiAlertDialog
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.data.store.ChatHistoryPagingState
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.ToolCallBlock
import app.hapi.protocol.chat.CliOutputBlock
import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.ChatBlock
import app.hapi.protocol.chat.ToolGroupBlock
import app.hapi.protocol.chat.UserTextBlock
import app.hapi.protocol.chat.VisibleChatBlock
import app.hapi.protocol.chat.GeneratedImageBlock
import app.hapi.protocol.chat.isEligibleForToolGrouping
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val HISTORY_KEY = "chat-history-control"

/** 转录行之间的间距（原 LazyColumn spacedBy；拆行后由每行自己加）。 */
private val RowGap = 10.dp

/** 过程第二层头行 id 后缀 = `${foldId}#thinking`；思考正文行 id 再跟 `-${stableId}`。 */
private const val THINKING_HEADER_SUFFIX = "#thinking"

/** 一行在 LazyColumn 视口坐标系里的纵向范围（像素）。 */
internal data class ThinkingCollapseRowSpan(val key: String, val top: Int, val bottom: Int)

/**
 * 底部「收起思考」浮层应针对哪个过程折叠行（2026-12-16）：
 *
 * 思考正文行（`${foldId}#thinking-${stableId}`）在可用视口内可见、而它顶部那行
 * （`${foldId}#thinking`，带「收起思考」按钮）已滚出可用视口上方时，返回该 foldId；
 * 头行仍可见（+按钮就在眼前）或思考正文已滚出视口时返回 null。
 */
internal fun thinkingCollapseFoldId(
    spans: List<ThinkingCollapseRowSpan>,
    visibleTop: Int,
    visibleBottom: Int,
): String? {
    val headerIds = mutableSetOf<String>()
    val bodyIds = mutableListOf<String>()
    spans.forEach { span ->
        if (span.bottom <= visibleTop || span.top >= visibleBottom) return@forEach
        val key = span.key
        if (key.endsWith(THINKING_HEADER_SUFFIX)) {
            headerIds += key.removeSuffix(THINKING_HEADER_SUFFIX)
        } else {
            val marker = "$THINKING_HEADER_SUFFIX-"
            val cut = key.indexOf(marker)
            if (cut > 0) bodyIds += key.substring(0, cut)
        }
    }
    return bodyIds.firstOrNull { it !in headerIds }
}

/** 过程展开后的一行及其所属过程折叠行；isFoldRow = 该行的「过程」折叠按钮本身。 */
internal data class ProcessCollapseRowSpan(
    val key: String,
    val top: Int,
    val bottom: Int,
    val foldId: String,
    val isFoldRow: Boolean = false,
)

/**
 * 底部「收起过程」浮层应针对哪个过程折叠行（2026-12-16）：
 *
 * 过程区已展开，其「过程」折叠行（`${foldId}#fold`，点它收起整段过程）已滚出
 * 可用视口上方，而它下面至少还有一行（思考头、思考正文、工具、终端）留在视口内
 * 时，返回该 foldId；折叠行本身仍可见（收起按钮就在眼前）或子行都已滚出视口时
 * 返回 null。这样滚到工具列表或回复时，右下角仍能一键收起整段过程。
 */
internal fun processCollapseFoldId(
    spans: List<ProcessCollapseRowSpan>,
    visibleTop: Int,
    visibleBottom: Int,
): String? {
    val visibleFoldRows = mutableSetOf<String>()
    val visibleChildren = mutableSetOf<String>()
    spans.forEach { span ->
        if (span.bottom <= visibleTop || span.top >= visibleBottom) return@forEach
        if (span.isFoldRow) {
            visibleFoldRows += span.foldId
        } else {
            visibleChildren += span.foldId
        }
    }
    return spans.firstOrNull {
        !it.isFoldRow && it.foldId in visibleChildren && it.foldId !in visibleFoldRows
    }?.foldId
}

/** 布局最后变化之后，等这么久没再变，就认为稳定、清一次读屏缓存。 */
private const val LayoutSettleDelayMillis = 500L

internal sealed interface TranscriptItem {
    val id: String
    val contentKind: String
}

internal data class SingleItem(val block: VisibleChatBlock) : TranscriptItem {
    override val id: String get() = block.stableId
    override val contentKind: String get() = block.contentKind
}

/**
 * Agent 回合的一「片」（2026-10-08 拆行）。
 *
 * 视觉上仍是**同一个气泡**：[pieceIndex]/[pieceCount] 决定这片画哪段圆角，
 * 片与片在列表里紧挨着（间距由片内 padding 还原），所以看起来没变；
 * 但每片是独立的 LazyColumn 行——读屏焦点走到哪，列表能把哪滚进视野
 * （「一整个回合 = 一个超高行」时滚动请求不生效，见 A11yFocusScrollTest）。
 *
 * 一个回合被拆成：思路/工具等每个整块一片；文本块按**顶层 markdown 块**
 * （自然段、标题、列表、表格、代码块…）各一片。
 */
internal data class TurnPieceItem(
    /** 回合标识 = 回合内第一个块的 stableId（与旧 AgentGroupItem.id 一致）。 */
    val turnId: String,
    val pieceIndex: Int,
    val pieceCount: Int,
    val block: VisibleChatBlock,
    /** 非空 = 该文本块的第 N 个顶层 markdown 块；空 = 整块渲染。 */
    val markdownPiece: Int?,
    /** 与上一片之间的间距（dp）：10 = markdown 块之间/行之间，6 = 回合内块之间。 */
    val gapAboveDp: Int,
    val showTail: Boolean,
    /** 回合正文全文，尾部复制按钮用。 */
    val copyText: String,
    val createdAt: Long,
    /** 回合最近活动时间（工具完成晚于创建，尾部时间取最大值）。 */
    val lastActivityAt: Long,
    /** 非空 = 这一片是「单独页面查看全部」入口（展开的工具组尾部，2026-10-09）。 */
    val groupBrowser: GroupBrowserEntry? = null,
    /** 非空 = 这一片是「过程」折叠行（思考/工具/终端，2026-10-10）。 */
    val processFold: ProcessFoldEntry? = null,
    /** 过程区的碎嘴子：次级文字色渲染（2026-12-09）。 */
    val chatter: Boolean = false,
    /** 非空 = 连续图片的堆叠卡，列表按时间顺序，最后一张是最新。 */
    val imageStack: List<GeneratedImageBlock>? = null,
    /** 非空 = 过程第二层顶部「思考 N 次」头行（查看/收起思考）。 */
    val thinkingHeader: ThinkingHeaderEntry? = null,
    /** true = 由「查看思考」展开的思考正文（永久展开，不再套折叠）。 */
    val revealedThinking: Boolean = false,
    /** 非空 = 这一片属于该过程折叠行（展开后的头行/思考正文/工具/终端子行）。 */
    val foldOwnerId: String? = null,
    /** 合成行的显式键（避免片序号变化导致复用错位）；null = 沿用 turnId/#序号。 */
    val rowKey: String? = null,
) : TranscriptItem {
    override val id: String get() = rowKey ?: if (pieceIndex == 0) turnId else "$turnId#$pieceIndex"
    override val contentKind: String get() = "turn-piece"
}

private data class TurnUnit(
    val block: VisibleChatBlock,
    val piece: Int?,
    /** 「单独页面查看全部」入口片；不参与 copyText/尾部操作的计算。 */
    val browser: Boolean = false,
    /** 非空 = 这一格是「过程」折叠行；展开时把 children 接回它后面。 */
    val foldRun: FoldRun? = null,
    /**
     * 过程区里的「碎嘴子」（2026-12-09）：分界点之前的 Agent 正文，
     * 用次级文字色渲染，跟正文区分开。正文本身不带这个标记。
     */
    val chatter: Boolean = false,
    /** 非空 = 连续图片叠成的堆叠卡；block 是其中最新的一张。 */
    val imageStack: List<GeneratedImageBlock>? = null,
    /** 过程第二层顶部「思考 N 次」头行（合成行，不参与复制正文）。 */
    val thinkingHeader: ThinkingHeaderEntry? = null,
    /** 第二层「查看思考」展开的思考正文。 */
    val revealedThinking: Boolean = false,
    /** 非空 = 这一格是某个过程折叠行展开后的子行（归属该 foldId）。 */
    val foldOwnerId: String? = null,
    /** 合成行的显式行键。 */
    val rowKey: String? = null,
)

/** 「过程」折叠行的展示信息（一回合里一段连续的过程块）。 */
internal data class ProcessFoldEntry(
    val id: String,
    val thinking: Int,
    val tools: Int,
    val terminal: Int,
    /** 这一回合还在跑（2026-12-09）：折叠行尾部显示跑动三点。 */
    val running: Boolean = false,
)

/** 过程第二层顶部「思考 N 次」行：foldId 指向它所属的过程折叠行。 */
internal data class ThinkingHeaderEntry(
    val foldId: String,
    val count: Int,
)

/** 一段连续「过程」（思考/工具/工具组/终端）的折叠载荷。 */
private data class FoldRun(
    val id: String,
    val thinking: Int,
    val tools: Int,
    val terminal: Int,
    val children: List<TurnUnit>,
)

/**
 * 过程块：思考 / 终端 / 工具组 / **可分组**的工具调用。
 *
 * 不满足 [isEligibleForToolGrouping] 的工具**不参与折叠**（2026-10-11）：待批准的
 * 权限卡（`permission.status == "pending"`）、AskUserQuestion / request_user_input、
 * 子代理 / 计划 / 里程碑工具。这些工具的操作按钮就长在**工具卡内部**
 * （`ToolCallBlockView` 的 `PendingPermissionFooter`），折进「过程」行 = 把批准按钮
 * 藏起来，用户找不到卡就卡死了。判定复用工具组那套，两个口径天然一致
 * （网页端同款修法，见 `web/src/chat/toolGroups.ts`）。
 *
 * [ToolGroupBlock] 永远可以折：分组本身已经过滤过资格（`getGroupingFamily` 返回
 * null 的工具根本进不了组）。
 */
private fun isProcessBlock(block: VisibleChatBlock): Boolean = when (block) {
    is AgentReasoningBlock, is CliOutputBlock, is ToolGroupBlock -> true
    is ToolCallBlock -> isEligibleForToolGrouping(block)
    else -> false
}

/**
 * 一回合的过程区重排（2026-12-09 初版；2026-12-15 补图片提前归位；2026-12-17 改回按时间分段折叠）：
 *
 * 1. **按真实时间分段**：连续的过程块（思考/可折叠工具/工具组/终端）收成各自的一行
 *    折叠；中间遇到回复文字、图片、不可折叠的交互卡就断开。这样发生在提问卡/正文
 *    之前的过程折在它们上方，之后的过程折在它们下方，不会把折叠行统一拖到回合末尾。
 * 2. **不折的东西原地不动**：回复文字、不可折叠卡（待批准权限、提问、子代理等——
 *    按钮长在卡内部，折起来就点不到）、非图片媒体照原顺序留在流里。
 * 3. **图片归上方视觉区**（2026-12-15）：过程段内（或紧贴过程段边界）的图片（`image/…`）
 *    图片提到该段折叠行上方并参与照片堆叠，display_image 刚发完时不会先落到折叠行
 *    下面、等下一块过程到达才跳上去。被正文或不可折叠卡隔开的图片按原顺序留在原地。
 * 4. **碎嘴子**：最后一个过程块之前的 Agent 正文打上 [TurnUnit.chatter]（次级文字色），
 *    最后一段过程之后的正文是正常正文色。
 * 5. **兜底**：回合里没有过程块时原样返回。
 */
private fun restructureTurn(turn: List<TurnUnit>): List<TurnUnit> {
    val lastProcessIndex = turn.indexOfLast { isProcessBlock(it.block) }
    if (lastProcessIndex < 0) return turn

    fun isImageUnit(unit: TurnUnit): Boolean {
        val block = unit.block
        return block is GeneratedImageBlock && block.mimeType.orEmpty().startsWith("image/")
    }

    val out = mutableListOf<TurnUnit>()
    var index = 0
    var foldOrdinal = 0
    while (index < turn.size) {
        val unit = turn[index]
        if (isProcessBlock(unit.block) || isImageUnit(unit)) {
            val segment = mutableListOf<TurnUnit>()
            while (index < turn.size && (isProcessBlock(turn[index].block) || isImageUnit(turn[index]))) {
                segment += turn[index]
                index += 1
            }
            val run = segment.filter { isProcessBlock(it.block) }
            val images = segment
                .filter { !isProcessBlock(it.block) }
                .map { it.copy(chatter = false, imageStack = null) }
            if (images.isNotEmpty()) out += mergeImageStacks(images)
            if (run.isNotEmpty()) {
                // 第一段沿用旧 id（process:<回合首块>）保持已有展开状态不失效；后续段
                // 用各自首个过程块的 stableId，稳定且不重复。
                val id = if (foldOrdinal == 0) {
                    "process:${turn.first().block.stableId}"
                } else {
                    "process:${run.first().block.stableId}"
                }
                foldOrdinal += 1
                val thinking = run.count { it.block is AgentReasoningBlock }
                val tools = run.sumOf { child ->
                    when (val block = child.block) {
                        is ToolCallBlock -> 1
                        is ToolGroupBlock -> block.tools.distinctById { it.id }.size
                        else -> 0
                    }
                }
                val terminal = run.count { it.block is CliOutputBlock }
                out += TurnUnit(
                    block = run.first().block,
                    piece = null,
                    foldRun = FoldRun(id, thinking, tools, terminal, run.toList()),
                )
            }
        } else {
            out += unit.copy(
                chatter = unit.block is AgentTextBlock && index < lastProcessIndex,
                imageStack = null,
            )
            index += 1
        }
    }
    return out
}

/**
 * 过程区里连续的图片并成一张堆叠卡（2026-12-09）：显示最新一张，左右滑动翻页。
 * 单张不套卡，仍走原来的单图渲染；视频/音频/文件不参与堆叠。
 */
private fun mergeImageStacks(units: List<TurnUnit>): List<TurnUnit> {
    val out = mutableListOf<TurnUnit>()
    val stack = mutableListOf<GeneratedImageBlock>()
    fun flush() {
        when (stack.size) {
            0 -> Unit
            1 -> out += TurnUnit(block = stack.single(), piece = null, chatter = false)
            else -> out += TurnUnit(
                block = stack.last(),
                piece = null,
                imageStack = stack.toList(),
            )
        }
        stack.clear()
    }
    units.forEach { unit ->
        val image = unit.block as? GeneratedImageBlock
        if (image != null && image.mimeType.orEmpty().startsWith("image/")) {
            stack += image
        } else {
            flush()
            out += unit
        }
    }
    flush()
    return out
}

/** 展开工具组尾部「单独页面查看全部」入口：(组 id, 工具数)。 */
internal data class GroupBrowserEntry(val groupId: String, val toolCount: Int)

internal fun groupTranscriptItems(
    blocks: List<VisibleChatBlock>,
    markdownPieceCount: (String) -> Int = { 1 },
    /** 就地展开的工具组/过程折叠行 id（2026-10-09 起）：子行拼进同一个回合气泡。 */
    expandedGroups: Set<String> = emptySet(),
    /** 已点「查看思考」的过程折叠行 id：展开时在思考头下方铺出思考正文（2026-12-15）。 */
    revealedThinking: Set<String> = emptySet(),
    /** 会话是否正在跑（2026-12-09）：给尾部回合的过程折叠行点亮跑动三点。 */
    thinking: Boolean = false,
): List<TranscriptItem> {
    // 行 id 就是 key：重复 id 会让 LazyColumn 直接抛异常闪退（重放/窗口合并会重复投递）。
    val unique = blocks.distinctById { it.stableId }
    val result = mutableListOf<TranscriptItem>()
    val turn = mutableListOf<TurnUnit>()
    // 尾部回合是不是还在跑：只有「最后一块是 agent 回合」且该回合有过程折叠行，
    // 才在那一行尾部显示进度。用户消息一进来就清掉，不会错误点亮上一轮。
    var tailIsAgent = false
    var tailFoldIndex = -1
    fun flushTurn() {
        if (turn.isEmpty()) return
        val turnId = turn.first().block.stableId
        // 拆行后 `turn` 是**片**列表：一个文本块按顶层 markdown 块切成 N 片，每片都
        // 指向同一个 AgentTextBlock。必须先按 stableId 去重，否则复制按钮吐出的正文
        // 会被拼 N 遍（段落越多重复越多）。
        val turnBlocks = turn.map { it.block }.distinctById { it.stableId }
        // A7：复制 = 正文 + assistant 终端输出 + Codex 评审；推理/工具/用户命令排除。
        val copyText = responseCopyText(turnBlocks)
        val createdAt = turnBlocks.firstOrNull { it is ChatBlock }
            ?.let { (it as ChatBlock).createdAt } ?: 0L
        val latestActivity = lastActivityAt(turnBlocks)
        // 过程重排（2026-12-17）：按真实时间分段折叠；展开的折叠行再把子行接回来。
        // 第二层（2026-12-15）：展开过程行后，顶部先给「思考 N 次」头行（有思考
        // 才给），点了「查看思考」才在头行下方铺出思考正文（保持原时间顺序）；
        // 工具行与终端行按原有顺序留在下面，不因展开思考而移位。
        val foldedUnits = restructureTurn(turn)
        val units = mutableListOf<TurnUnit>()
        foldedUnits.forEach { unit ->
            units += unit
            val run = unit.foldRun
            if (run != null && run.id in expandedGroups) {
                val reasoning = run.children.filter { it.block is AgentReasoningBlock }
                val terminal = run.children.filter { it.block is CliOutputBlock }
                val others = run.children.filter {
                    it.block !is AgentReasoningBlock && it.block !is CliOutputBlock
                }
                if (run.thinking > 0) {
                    units += TurnUnit(
                        block = reasoning.first().block,
                        piece = null,
                        thinkingHeader = ThinkingHeaderEntry(run.id, run.thinking),
                        foldOwnerId = run.id,
                        rowKey = "${run.id}#thinking",
                    )
                    if (run.id in revealedThinking) {
                        reasoning.forEach { child ->
                            units += child.copy(
                                revealedThinking = true,
                                foldOwnerId = run.id,
                                rowKey = "${run.id}#thinking-${child.block.stableId}",
                            )
                        }
                    }
                }
                units += others.map { it.copy(foldOwnerId = run.id) }
                units += terminal.map { it.copy(foldOwnerId = run.id) }
            }
        }

        val count = units.size
        // 尾部「查看全部」入口不算正文：复制/摘要等尾操作仍挂在最后一个正文片上。
        val lastContent = units.indexOfLast { !it.browser }
        var foldIndex = -1
        units.forEachIndexed { index, unit ->
            val previous = units.getOrNull(index - 1)
            val gap = when {
                index == 0 -> 10
                previous?.piece != null && unit.piece != null -> 10
                else -> 6
            }
            if (unit.foldRun != null) foldIndex = result.size
            // 稳定行键按块/片本身生成，不随收起/展开过程行、查看思考而变化，
            // 第二层开合时 LazyColumn 的其余行不会因为片序号平移而重建或跳位。
            val stableKey = unit.rowKey
                ?: unit.foldRun?.let { "${it.id}#fold" }
                ?: when {
                    unit.browser -> "${unit.block.stableId}#browser"
                    unit.piece != null -> "${unit.block.stableId}#piece${unit.piece}"
                    else -> unit.block.stableId
                }
            result += TurnPieceItem(
                turnId = turnId, pieceIndex = index, pieceCount = count,
                block = unit.block, markdownPiece = unit.piece,
                gapAboveDp = gap, showTail = index == lastContent,
                copyText = copyText, createdAt = createdAt, lastActivityAt = latestActivity,
                groupBrowser = if (unit.browser) {
                    GroupBrowserEntry(unit.block.stableId, (unit.block as? ToolGroupBlock)?.summary?.totalTools ?: 0)
                } else {
                    null
                },
                processFold = unit.foldRun?.let {
                    ProcessFoldEntry(it.id, it.thinking, it.tools, it.terminal)
                },
                chatter = unit.chatter,
                imageStack = unit.imageStack,
                thinkingHeader = unit.thinkingHeader,
                revealedThinking = unit.revealedThinking,
                foldOwnerId = unit.foldOwnerId,
                rowKey = stableKey,
            )
        }
        tailIsAgent = true
        tailFoldIndex = foldIndex
        turn.clear()
    }
    unique.forEach { block ->
        if (block is UserTextBlock) {
            flushTurn()
            result += SingleItem(block)
            // 新用户消息之后的不是「正在跑的回合」，清掉尾部标记。
            tailIsAgent = false
            tailFoldIndex = -1
            return@forEach
        }
        // 展开的工具组：头部行 + 每条工具一行 + 尾部入口，全部拼进同一个气泡。
        // 子行就是普通工具行（flat），点击进各自详情——与单独工具调用同一条老路径。
        if (block is ToolGroupBlock && block.id in expandedGroups) {
            turn += TurnUnit(block, null)
            block.tools.distinctById { it.id }.forEach { tool -> turn += TurnUnit(tool, null) }
            turn += TurnUnit(block, null, browser = true)
            return@forEach
        }
        val pieces = if (block is AgentTextBlock) markdownPieceCount(block.text).coerceAtLeast(1) else 1
        repeat(pieces) { index ->
            turn += TurnUnit(block, if (block is AgentTextBlock) index else null)
        }
    }
    flushTurn()
    // 会话正在跑、且尾部是 agent 回合：点亮那一行「过程」的跑动三点。
    if (thinking && tailIsAgent && tailFoldIndex >= 0) {
        (result.getOrNull(tailFoldIndex) as? TurnPieceItem)?.let { item ->
            result[tailFoldIndex] = item.copy(
                processFold = item.processFold?.copy(running = true),
            )
        }
    }
    return result
}

/**
 * 自由复制的选择域（2026-10-11）。
 *
 * 开着时把内容包进一个 [SelectionContainer]：所有段落注册到**同一个**
 * SelectionRegistrar，跨段拖选才成立（每片各自一个容器的话只能选一段，这正是
 * 上一版的毛病）。探针实测：`SelectionContainer` **不合并后代语义**，段落仍是
 * 各自独立的节点，只多一层可聚焦容器——「一个自然段 = 一个焦点」的契约不破。
 *
 * 关着时原样透传，语义树一个节点都不加。
 */
@Composable
private fun FreeCopyScope(enabled: Boolean, content: @Composable () -> Unit) {
    if (enabled) SelectionContainer(content = content) else content()
}

/**
 * 行 → 操作菜单载荷。回合片取**这一片**的纯文本（缓存没命中就没有引用项）；用户
 * 消息取整条 + 它的 localId（分叉落点）。
 */
private fun TranscriptItem.toActionTarget(
    cache: app.hapi.companion.ui.markdown.MarkdownRenderCache?,
): MessageActionTarget? = when (this) {
    is TurnPieceItem -> MessageActionTarget.Turn(
        turnId = turnId,
        replyText = copyText,
        paragraph = (block as? AgentTextBlock)?.let { text ->
            markdownPiece?.let { piece -> app.hapi.companion.ui.markdown.markdownPieceText(cache, text.text, piece) }
        },
        anchor = block,
    )
    is SingleItem -> (block as? UserTextBlock)?.let { MessageActionTarget.User(localId = it.localId, text = it.text) }
    else -> null
}

/**
 * 聊天页给输入条玻璃用的采样源（2026-12-13）：转录区登记自己，
 * 输入条在底下取同一份画面做模糊——字从玻璃后面过时是化开的。
 */
internal val LocalChatComposerHaze = staticCompositionLocalOf<HazeState?> { null }

/** Positive-order keys preserve the TOP reading anchor, including tall rows
 * whose bottom is still streaming. No prepend invokes scrollToItem. */
@Composable
internal fun ChatTranscript(
    state: ChatUiState,
    paging: ChatHistoryPagingState,
    jumpToken: Long,
    jumpingLatest: Boolean,
    onViewport: (Boolean, Boolean, Boolean) -> Unit,
    onLayout: (Long, Boolean) -> Unit,
    onRetryHistory: () -> Unit,
    onJumpToLatest: () -> Unit = {},
    /** 「引用这一段」：把引用块插进输入框（ChatScreen 接到 ViewModel）。 */
    onQuote: (String) -> Unit = {},
    /** 分叉：null = 从当前状态分叉，非空 = 从那条用户消息之前分叉。 */
    onFork: (String?) -> Unit = {},
    /**
     * 现在不能分叉（2026-12-13）：会话还在跑，或者有排队消息。hub 对这两种
     * 情况一律 409，照着发请求只会得到「分叉失败」。先在确认框里说清原因，
     * 等它停下来再让他点。
     */
    forkBlocked: Boolean = false,
    /** 转录区空着但还有更早的历史时，自动再翻一页（见下面的 LaunchedEffect）。 */
    onNeedOlder: () -> Unit = {},
    /**
     * 「跳到某条消息」的请求（blockId + 去重令牌）。
     *
     * 由**转录区自己**把 blockId 换算成行号：一个回合被拆成多片，
     * 块序号和行号对不上，外面算不准（2026-10-22 修正）。
     */
    jumpRequest: Pair<String, Long>? = null,
    /** 顶栏浮层高度：列表用它做 contentPadding，消息才能从顶栏背后穿过去。 */
    topInset: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(0f),
    /**
     * 底部浮层高度（2026-12-13 曹大人）：状态胶囊、待发送条和输入条现在各自
     * 浮在列表上方，列表一直铺到屏幕底。留白按这一簇的实测高度给，滚到最底
     * 时最后一行才不会被压住。
     */
    bottomInset: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(0f),
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    readingState: TranscriptReadingState = rememberTranscriptReadingState(state.sessionId),
) {
    val rowState = rememberSaveableStateHolder()
    val stateKeys = remember(state.sessionId) { mutableSetOf<String>() }
    val markdownCache = app.hapi.companion.ui.markdown.LocalMarkdownRenderCache.current
    // 就地展开的工具组（点组头切换；按会话恢复）。
    var expandedGroups by rememberSaveable(state.sessionId) { mutableStateOf(emptyList<String>()) }
    // 已点「查看思考」的过程折叠行（收起过程行时一并清掉）。
    var revealedThinking by rememberSaveable(state.sessionId) { mutableStateOf(emptyList<String>()) }
    // 长按 / 点尾部「⋯」打开的操作菜单：记住对着哪一片（2026-10-10）。
    var actionTarget by remember(state.sessionId) { mutableStateOf<MessageActionTarget?>(null) }
    var shareTurnBlock by remember(state.sessionId) { mutableStateOf<VisibleChatBlock?>(null) }
    // 文本选择（2026-10-11 引入，2026-12-04 改为常驻）：整个转录区包进一个
    // SelectionContainer，所有段落归同一个选择域 → **能跨段拖选**。探针实测过：
    // SelectionContainer 不合并后代语义，「一个自然段 = 一个焦点」的契约不破。
    // 长按正文现在直接落到系统选择，操作菜单只留尾部「⋯」。
    // 分叉确认（不可逆 + 会开新会话，按网页版的做法先问一句）。
    var forkConfirm by remember(state.sessionId) { mutableStateOf<(() -> Unit)?>(null) }
    // 图片查看器（2026-10-18）：**记在这里，不记在行里**。原来开关长在
    // GeneratedImageBlockView 自己的 remember 上，也就是记在 LazyColumn 的某一行；
    // 新回复一来转录滚到底，那一行离开组合，查看器跟着没、人被拽到新消息上。
    // 提到列表外之后，行被回收、历史翻页都不影响。
    var galleryImageId by rememberSaveable(state.sessionId) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val rawRows = remember(
        state.blocks,
        markdownCache,
        expandedGroups,
        revealedThinking,
        state.header.thinking,
    ) {
        groupTranscriptItems(
            state.blocks,
            { text -> app.hapi.companion.ui.markdown.markdownPieceCount(text, markdownCache) },
            expandedGroups.toSet(),
            revealedThinking = revealedThinking.toSet(),
            thinking = state.header.thinking,
        )
    }
    // 窗口偶尔会**瞬间清空**或**尾部同步期短暂缩窗**（热进旧快照 → 异步同步重整窗口），
    // LazyColumn 一空或突然缩窗，滚动位置就会归零或露出偏上的旧上下文。
    // 空窗与尾部同步/重置缩窗期间继续持有上一帧的行，等新尾部完整落地再一次性切换。
    var stickyRows by remember(state.sessionId) { mutableStateOf(rawRows) }
    val transientShrink = (state.isSyncingTail || state.requiresLatestReset) &&
        stickyRows.isNotEmpty() &&
        (rawRows.isEmpty() || rawRows.size < stickyRows.size)
    if (rawRows.isNotEmpty() && !transientShrink) stickyRows = rawRows
    val rows = if ((rawRows.isEmpty() && stickyRows.isNotEmpty() && state.hasMore) || transientShrink) {
        stickyRows
    } else {
        rawRows
    }
    // 「首帧跳位」修复（2026-10-09 用户实测）：LazyColumn 的初始布局在顶部
    // （上面还露着「加载更早的消息」），尾随校正随后才把视图拽到最新——用户
    // 看到的是一段文字先跳一下。落位前把转录区透明，落位即原样显示；本来
    // 就在尾部（无需校正）或用户在翻历史（位置来自记忆）立刻可见。
    // V2.1：取消热进会话首帧抢跑放行，严格等到尾部校正协程确认真正落底后再淡出横条纹骨架，
    // 避免长会话先露出偏上的过往旧上下文再猛跳底部；翻历史模式（!followsTail）直接可见。
    var tailSettled by remember(state.sessionId) {
        mutableStateOf(!readingState.followsTail)
    }
    // 方案 A（2026-12-15 微上浮轻淡入）：
    // - 超过 250ms 仍未落底（慢网冷进）才显示骨架，正常/热进会话不闪灰条；
    // - 落底放行时统一走 180ms（Motion.PageEasing）微上浮（12dp → 0dp）+ 淡入（0 → 1），
    //   在 graphicsLayer 内完成零重排，彻底消除「先空屏、再硬弹」。
    var skeletonEverShown by remember(state.sessionId) { mutableStateOf(false) }
    LaunchedEffect(state.sessionId, tailSettled) {
        if (!tailSettled) {
            delay(250L)
            if (!tailSettled) {
                skeletonEverShown = true
            }
        }
    }
    val transcriptReveal by animateFloatAsState(
        targetValue = if (tailSettled) 1f else 0f,
        animationSpec = tween(durationMillis = 180, easing = Motion.PageEasing),
        label = "transcript-reveal",
    )
    val transcriptAlpha = transcriptReveal
    // 保险丝：任何异常路径下最多 1200ms 也放开，绝不把内容永久藏住（手机正常
    // 路径几十毫秒就落位，这个数只兜病态情况）。
    LaunchedEffect(state.sessionId) {
        kotlinx.coroutines.withTimeoutOrNull(1200) {
            snapshotFlow { tailSettled }.first { it }
        }
        tailSettled = true
    }
    val heights = remember(state.sessionId) { mutableMapOf<String, Int>() }
    val density = LocalDensity.current
    val estimatedHeight = with(density) { 100.dp.roundToPx() }
    val spacing = with(density) { 10.dp.roundToPx() }
    val headerHeight = with(density) { 44.dp.roundToPx() }
    val scope = rememberCoroutineScope()
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    // 读屏缓存修复的「布局稳定」触发（见 notifyA11ySubtreeChanged）：
    // 任何一行的尺寸真正变化过（新消息上屏、代码高亮异步落地、图片解码完成、
    // 折叠展开）就在这里打点，防抖 500ms 后主动清一次读屏的节点缓存。
    // 滚动浏览不改变任何数据版本号、定时阶梯不会重启——这条路径专补它漏掉的
    // 「滚动时新合成内容的事件风暴」。
    //
    // 用 SharedFlow 而不是组合状态：打点在**布局阶段**发生，写组合状态会反过来
    // 触发重组合；tryEmit 不碰快照系统，转录区滚动时依旧零重组合。
    val layoutSettle = remember {
        MutableSharedFlow<Unit>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    }
    val settleView = LocalView.current
    LaunchedEffect(layoutSettle) {
        layoutSettle.collectLatest {
            delay(LayoutSettleDelayMillis)
            notifyA11ySubtreeChanged(settleView, "layout settled")
        }
    }
    // Restore intent with LazyListState, otherwise the first tail effect
    // overwrites a saved history position on navigation/activity recreation.
    var followsTail by readingState::followsTail
    var consumedJumpToken by rememberSaveable(state.sessionId) { mutableLongStateOf(0) }
    var correctingTail by remember(state.sessionId) { mutableStateOf(false) }
    val currentRows by rememberUpdatedState(rows)
    val rowIDs = remember(rows) { rows.mapTo(mutableSetOf()) { it.id } }
    val currentIDs by rememberUpdatedState(rowIDs)
    val currentState by rememberUpdatedState(state)
    val currentJumpToken by rememberUpdatedState(jumpToken)
    val reportViewport by rememberUpdatedState(onViewport)
    val reportLayout by rememberUpdatedState(onLayout)

    LaunchedEffect(state.sessionId, listState) {
        var lastVersion = -1L
        var readerWasScrolling = false
        var previousIDs = emptySet<String>()
        var previousVisibleHeight = 0
        var lastReadingDemand: Pair<Boolean, Boolean>? = null
        snapshotFlow {
            val info = listState.layoutInfo
            val current = currentRows
            val height = info.viewportEndOffset - info.viewportStartOffset
            // Wait until visible keys occupy their NEW indices. A same-size
            // bounded-window replacement is not identified by count alone.
            val matches = info.totalItemsCount == current.size + 1 &&
                info.visibleItemsInfo.all { item ->
                    if (item.index == 0) item.key == HISTORY_KEY
                    else current.getOrNull(item.index - 1)?.id == item.key
                }
            var distance = listState.firstVisibleItemScrollOffset
            for (index in 0 until listState.firstVisibleItemIndex) {
                distance += if (index == 0) headerHeight + spacing
                    else (heights[current.getOrNull(index - 1)?.id] ?: estimatedHeight) + spacing
                if (distance > height) break
            }
            val short = !listState.canScrollBackward && !listState.canScrollForward
            LayoutReport(
                version = currentState.historyVersion,
                matches = matches && height > 0 && info.visibleItemsInfo.isNotEmpty(),
                short = short,
                nearTop = !listState.canScrollBackward || distance <= height,
                atBottom = !listState.canScrollForward,
                scrolling = listState.isScrollInProgress,
                ownScroll = correctingTail,
                following = followsTail,
                ids = currentIDs,
                visibleHeight = info.visibleItemsInfo.sumOf { it.size },
            )
        }.collect { report ->
            if (!report.matches) return@collect
            if (report.scrolling && !report.ownScroll) {
                readerWasScrolling = true
                followsTail = false
            } else if (!report.scrolling && readerWasScrolling) {
                followsTail = report.atBottom
                readerWasScrolling = false
            }
            val demand = followsTail to (report.short || (!followsTail && report.nearTop))
            // 历史需求是**一次性**的（VM 拿到一页就清掉），所以还要加一条：读者**手还在滑**
            // 的时候才继续报。否则「停在顶部」这件事本身就是永久为真的条件（视口第一项是
            // 「加载更早消息」表头、`canScrollBackward` 恒 false），需求永不解除 →
            // 一页接一页把整段历史抽干、每页换掉整个窗口 = 快速闪动
            // （2026-10-12 曹大人实测 + 日志坐实）。
            // 内容**短到根本滑不动**（两个方向都不能滚）时，需求必须一直存在：
            // 这不是「停在顶部」那种会永久为真的条件，而是一个会自己消失的状态
            // ——补到能滑就不短了。2026-10-23 日志坐实：翻一页之后需求被清掉，
            // 之后再没人重新提，于是永远停在那一条消息上。
            val keepPulling = demand.second &&
                (report.short || (report.scrolling && !report.ownScroll))
            if (demand != lastReadingDemand || keepPulling) {
                lastReadingDemand = demand
                DiagnosticTrace.log(
                    "report",
                    "follows=$followsTail short=${report.short} nearTop=${report.nearTop} " +
                        "scrolling=${report.scrolling} own=${report.ownScroll} " +
                        "back=${listState.canScrollBackward} fwd=${listState.canScrollForward} " +
                        "visibleH=${report.visibleHeight}",
                )
                reportViewport(demand.first, demand.second, report.short)
            }
            if (report.version != lastVersion) {
                val progress = report.ids.any { it !in previousIDs } ||
                    (report.ids == previousIDs && report.visibleHeight > previousVisibleHeight + 1)
                lastVersion = report.version
                reportLayout(report.version, progress)
            }
            previousIDs = report.ids
            previousVisibleHeight = report.visibleHeight
        }
    }

    LaunchedEffect(isDragged) {
        if (isDragged) {
            followsTail = false
            // Publish history mode at gesture start, before a live update can
            // use tail-mode trimming while the reader is moving away.
            // snapshotFlow observes followsTail and reports actual demand;
            // do not cancel a valid near-top load on every new finger-down.
        }
    }
    var animateNextJumpToTail by remember(state.sessionId) { mutableStateOf(false) }
    LaunchedEffect(state.sessionId, jumpToken) {
        if (jumpToken > 0 && jumpToken != consumedJumpToken) {
            followsTail = true
            animateNextJumpToTail = true
        }
        // Tokens are scoped to the ViewModel; it may restart at zero after
        // process recreation. Rebase without treating zero as a jump.
        consumedJumpToken = jumpToken
    }

    // layoutInfo changes on every scroll frame. Reading it in composition
    // invalidates the ENTIRE transcript, even while browsing old messages.
    // Observe tail geometry in an effect instead; drop geometry observation
    // altogether while not following. collectLatest cancels our correction
    // immediately when a reader takes over the scroll.
    LaunchedEffect(state.sessionId, listState) {
        snapshotFlow {
            if (!followsTail || isDragged) null else {
                val info = listState.layoutInfo
                val lastIndex = currentRows.size
                TailLayout(
                    lastIndex = lastIndex,
                    itemCount = info.totalItemsCount,
                    viewportHeight = info.viewportSize.height,
                    lastHeight = info.visibleItemsInfo.lastOrNull()?.takeIf { it.index == lastIndex }?.size,
                    canScrollForward = listState.canScrollForward,
                    messagesVersion = currentState.messagesVersion,
                    jumpToken = currentJumpToken,
                )
            }
        }.collectLatest { tail ->
            if (tail == null || tail.lastIndex == 0 || tail.viewportHeight == 0 ||
                tail.itemCount != tail.lastIndex + 1) return@collectLatest
            // 窗口停在过往历史等待重拉最新尾部时，不提前放行旧画面，继续保持骨架遮罩。
            if (currentState.requiresLatestReset) return@collectLatest
            if (!tail.canScrollForward && tail.lastHeight != null) {
                // 已经贴底（内容不足一屏、或校正早已完成）：直接放行显示。
                animateNextJumpToTail = false
                tailSettled = true
                return@collectLatest
            }
            // Geometry notifications can arrive during placement. Queue the
            // correction outside that pass; scrollToItem forces remeasurement.
            withContext(Dispatchers.Main) {
                if (!followsTail || isDragged) return@withContext
                val shouldAnimate = animateNextJumpToTail
                animateNextJumpToTail = false
                correctingTail = true
                try {
                    if (shouldAnimate) {
                        // 点击「回到底部」：15 行以内直接平滑滚底，超过 15 行先静默跳至倒数第 6 行，
                        // 再平滑刹停落底，兼顾空间方位感与长列表流畅度。
                        val distance = tail.lastIndex - listState.firstVisibleItemIndex
                        if (distance > 15) {
                            listState.scrollToItem((tail.lastIndex - 6).coerceAtLeast(0))
                        }
                        listState.animateScrollToItem(tail.lastIndex, Int.MAX_VALUE)
                    } else {
                        // Includes the fixed history header. The large offset
                        // clamps to the end even for a multi-screen last message.
                        listState.scrollToItem(tail.lastIndex, Int.MAX_VALUE)
                    }
                    // 落位完成——这时候才让转录区可见（不再有"跳一下"）。
                    tailSettled = true
                } finally {
                    correctingTail = false
                }
            }
        }
    }
    // 历史预置补偿。
    //
    // 更早的消息是插在列表**前面**的（表头行 index 0 之下）。读者滑到顶时，视口第一项
    // 常常就是那个「加载更早消息」表头行——它的 key 永远不动，LazyColumn 的自动锚点
    // 就永远「没移动」，于是新加载的整页直接**顶替掉读者眼前的东西**，屏上就是闪动
    // （2026-10-12 曹大人实测 + 日志坐实：每次加载 rows 剧烈变化而 firstIndex 恒为 0）。
    //
    // **只在 LazyColumn 没保住读者位置时才补**：按 key 锚点本来是 Compose 的活，大多数
    // 预置它自己就处理好了（`prependPreservesLatestReaderPositionWithBoundedWindowTrimming`
    // 钉的就是这个）——那时候再推一次就是推过头。所以先看「视口顶部那条消息还是不是
    // 原来那条」，是就不动。
    //
    // 2026-10-23 重做：锚点在**组合阶段**抄（那时布局还是上一帧的，必然是预置前的），
    // 补偿改用 `requestScrollToItem`——它在**下一次测量**时生效，屏幕上不会出现
    // 错位的那一帧，也不会跟用户正在进行的滑动打架。
    // 旧实现读的是 LaunchedEffect 里的 `layoutInfo`，可能已经是新布局，
    // 判断失真 + `scrollToItem` 直接跳变，表现就是「一闪、被拽到很上面」。
    val anchor = remember { AnchorSnapshot() }
    // 内容短到滑不动时，一页一页补，直到能滑或者历史翻完。
    //
    // 病根（2026-10-23 设备日志坐实）：历史需求是**一次性**的，补完一页就被清掉；
    // 而视口报告只在「值变了」时才吐新值——内容还是那几行，值没变，
    // 于是再也没人重新提需求，永远停在那一条消息上。
    //
    // 所以这里跟着 `historyVersion` 一起看：每补一页就重新判断一次，
    // 判断结果还是「短」就再补。补到能滑，`short` 变 false，循环自然停。
    val hasMoreState by rememberUpdatedState(state.hasMore)
    val historyVersionState by rememberUpdatedState(state.historyVersion)
    LaunchedEffect(state.sessionId) {
        snapshotFlow {
            val short = !listState.canScrollBackward && !listState.canScrollForward
            Triple(short, historyVersionState, listState.layoutInfo.totalItemsCount)
        }.distinctUntilChanged().collect { (short, _, _) ->
            if (short && hasMoreState) onNeedOlder()
        }
    }
    // 预置补偿：数据已经是新的、布局还是旧的，就在**这一帧**把位置请求好。
    //
    // 锚点必须**现读**：用户在滑的时候不会触发重组，任何「组合时抄下来留着下次用」
    // 的快照都会停在很久以前的位置（第一版就是这么错的，测试里视口被甩到了列表另一头）。
    // 这里读到的 `layoutInfo` 是本帧测量之前的值，也就是预置前的视口——正是要的那个。
    val headRowId = rows.firstOrNull()?.id
    val changed = anchor.headRowId != null && (headRowId != anchor.headRowId || rows.size != anchor.rowCount)

    // 视口锚点**持续跟踪**，不在组合时现读。
    // 插入新页的那一帧，`layoutInfo` 还是上一套行，里面的 key 在新列表里
    // 根本找不到（设备日志：`top=3c74ac04-…:0 block=null req=-1`）。
    // 跟踪时只记「在当时的行列表里找得到」的位置——换页瞬间那些旧 key 不会被
    // 记进来，留下的仍然是换页前读者真正看着的那一行。
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val top = info.visibleItemsInfo.firstOrNull { it.index > 0 && it.offset + it.size > 0 }
            Triple(top?.key, top?.let { -it.offset } ?: 0, info.visibleItemsInfo.size)
        }.collect { (key, offset, _) ->
            if (key != null) {
                val index = currentRows.indexOfFirst { it.id == key }
                if (index >= 0) {
                    anchor.topRowId = key
                    anchor.topOffset = offset
                    anchor.topBlockId = currentRows[index].blockStableId
                    anchor.topRowIndex = index
                }
            }
        }
    }

    var topKey: Any? = null
    var anchorBlockDebug: String? = null
    var requestedTo = -1
    // 走的是哪条兜底：row / block / nearest / none。日志里一眼看出锚点是怎么没的。
    var resolvedVia = "none"
    if (changed && !followsTail) {
        val targetRow = anchor.topRowId
        val targetBlock = anchor.topBlockId
        topKey = targetRow
        anchorBlockDebug = targetBlock
        if (targetRow != null) {
            // 先按行 id 精确找（保住片内位置），找不到再退回消息 block id。
            var newIndex = rows.indexOfFirst { it.id == targetRow }
            resolvedVia = "row"
            if (newIndex < 0 && targetBlock != null) {
                newIndex = rows.indexOfFirst { it.blockStableId == targetBlock }
                resolvedVia = "block"
            }
            if (newIndex < 0) {
                // 锚点那一行和它的消息都没了（分片合并、折进「过程」行）。
                // 退到**离它最近**的幸存行。不能取「第一个还活着的行」——
                // 那是整段已加载内容的上边界，离读者可能几十行；表现就是从中间
                // 被一把拽到上面（2026-11-03：第三次兜底一直取 indexOfFirst）。
                resolvedVia = "nearest"
                nearestSurvivingRowId(anchor.previousRowIds, anchor.topRowIndex, rows.map { it.id })?.let { id ->
                    newIndex = rows.indexOfFirst { it.id == id }
                }
            }
            if (newIndex >= 0) {
                requestedTo = newIndex + 1
                listState.requestScrollToItem(newIndex + 1, anchor.topOffset)
            } else {
                resolvedVia = "none"
            }
        }
    }
    if (changed || headRowId != anchor.headRowId) {
        // 诊断探针：谁在动视口、动到哪。
        DiagnosticTrace.log(
            "rows",
            "n=${rows.size} head=$headRowId follows=$followsTail " +
                "changed=$changed prevHead=${anchor.headRowId} " +
                "first=${listState.firstVisibleItemIndex}±${listState.firstVisibleItemScrollOffset} " +
                "top=$topKey block=$anchorBlockDebug via=$resolvedVia req=$requestedTo " +
                "visible=" + listState.layoutInfo.visibleItemsInfo.take(3).joinToString(",") {
                    "${it.key}@${it.offset}"
                },
        )
    }
    anchor.headRowId = headRowId
    anchor.rowCount = rows.size
    anchor.previousRowIds = rows.map { it.id }

    LaunchedEffect(rows) {
        val live = rows.mapTo(mutableSetOf()) { it.id }
        heights.keys.retainAll(live)
        // Inspectors own their state; only retained transcript rows need leases here.
        val retained = live
        (stateKeys - retained).forEach(rowState::removeState)
        stateKeys.retainAll(retained)
        stateKeys.addAll(retained)
        // 注意：D2 区域表**不能**在这里清空——静止节点不会再次触发
        // onGloballyPositioned，清空后就再也没有人重新注册了（实测 viewport=none）。
        // 过期条目只影响 hit 标注的噪音，不影响 FIRE 证据。
    }

    // 本会话里 agent 生成的全部图片（按顺序）——查看器左右翻页用（微信式）。
    // distinctBy：同一条消息被流式快照重复投影时，imageId 会重复；Pager 的
    // key 重复会直接抛 IllegalArgumentException，新图进来时尤其容易撞上。
    val imageGallery = remember(state.blocks) {
        state.blocks.filterIsInstance<app.hapi.protocol.chat.GeneratedImageBlock>()
            .distinctBy { it.imageId }
            .map { app.hapi.companion.feature.chat.blocks.ChatImageEntry(it.imageId, it.fileName) }
    }
    val groupExpansion = remember(expandedGroups, revealedThinking) {
        app.hapi.companion.feature.chat.blocks.GroupExpansion(
            expanded = expandedGroups.toSet(),
            toggle = { id ->
                val collapsing = expandedGroups.contains(id)
                expandedGroups = if (collapsing) expandedGroups - id else expandedGroups + id
                // 收起过程行时把它「展开思考」的状态一并清掉，下次打开回到摘要态。
                if (collapsing) revealedThinking = revealedThinking - id
                // 行数变了：收起时行是「变少」的，没有行触发 onSizeChanged，这里主动
                // 走一次布局稳定触发器，别让读屏摸到已经删掉的子行（展开时同理兜底）。
                layoutSettle.tryEmit(Unit)
            },
            revealedThinking = revealedThinking.toSet(),
            toggleThinking = { id ->
                revealedThinking = if (revealedThinking.contains(id)) {
                    revealedThinking - id
                } else {
                    revealedThinking + id
                }
                layoutSettle.tryEmit(Unit)
            },
        )
    }
    // 聊天记录点了某一条：等它进窗口后滚到对应行。
    // 2026-12-13：调用方拿到 `ensureMessageLoaded` 的 true 就发请求，但屏幕这边
    // collect 到的 state 可能还落后一帧——只按 jumpRequest 触发一次会「行还没到
    // → index = -1 → 什么都不做」，表现就是点了不跳。改成挂一个待跳目标，
    // rows 每次更新都再找一遍，找到了才消费。
    var pendingJumpId by remember(state.sessionId) { mutableStateOf<String?>(null) }
    var highlightRowId by remember(state.sessionId) { mutableStateOf<String?>(null) }
    val highlightAlpha = remember(state.sessionId) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(jumpRequest) { pendingJumpId = jumpRequest?.first }
    LaunchedEffect(pendingJumpId, rows) {
        val blockId = pendingJumpId ?: return@LaunchedEffect
        val index = rows.indexOfFirst { row ->
            row.id == blockId || (row as? TurnPieceItem)?.block?.stableId == blockId
        }
        if (index >= 0) {
            val targetId = rows[index].id
            listState.scrollToItem(index + 1)
            pendingJumpId = null
            highlightRowId = targetId
        }
    }
    LaunchedEffect(highlightRowId) {
        if (highlightRowId == null) return@LaunchedEffect
        highlightAlpha.snapTo(0.24f)
        highlightAlpha.animateTo(0f, tween(durationMillis = 700, easing = Motion.Effects))
        highlightRowId = null
    }
    // 转录区里最后一个回合的 id —— 「从这里分叉」只挂在它身上。
    val lastTurnId = remember(rows) { rows.filterIsInstance<TurnPieceItem>().lastOrNull()?.turnId }
    // 「复制」这条退路只有一份：剪贴板塞得下就直接写，太大就退回系统分享
    // （与尾部复制按钮同一条路）。
    val chatSnackbar = app.hapi.companion.feature.chat.blocks.LocalChatSnackbar.current
    val showNotice: (String) -> Unit = { msg ->
        if (chatSnackbar != null) {
            scope.launch { chatSnackbar.showSnackbar(msg) }
        } else {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }
    val copyText: (String) -> Unit = { text ->
        scope.launch {
            if (copyOrExportText(context, text) == FullTextActionResult.Copied) {
                showNotice(context.getString(R.string.chat_copied))
            } else {
                runCatching { exportFullText(context, text) }.onFailure {
                    showNotice(context.getString(R.string.chat_export_retry))
                }
            }
        }
    }
    val openImageGallery = remember(state.sessionId) { { imageId: String -> galleryImageId = imageId } }
    CompositionLocalProvider(
        app.hapi.companion.feature.chat.blocks.LocalChatImageGallery provides imageGallery,
        app.hapi.companion.feature.chat.blocks.LocalGroupExpansion provides groupExpansion,
        app.hapi.companion.feature.chat.blocks.LocalImageGalleryOpener provides openImageGallery,
    ) {
    // 整个转录区（含行与浮层）归一个系统选择域，长按正文即选字，跨段拖选靠它。
    FreeCopyScope(enabled = true) {
    // V2.1（2026-12-13 曹大人）：底部 28dp 渐隐删除。底部改成独立的悬浮玻璃，
    // 正文本来就要从缝里穿过去，再压一层暗带只会把「穿过」读成「掉进去」。
    Box(
        modifier
            .fillMaxSize()
            .probeBounds("viewport")
            .tapProbeListener(),
    ) {
        // M-41：首屏主信息始终完全不透明；仅在真正等待超过 250ms 显示过骨架时，
        // 才按 1 - transcriptAlpha 同步淡出骨架。
        if (skeletonEverShown && transcriptAlpha < 0.99f) {
            ChatSkeleton(Modifier.fillMaxSize().alpha(1f - transcriptAlpha))
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                // 顶栏与输入条共用同一份页面模糊采样源，避免同一转录区登记两套 Haze 重复离屏采样。
                .hapiPageHazeSource()
                // 方案 A：落位前透明，落底后 180ms 微上浮（12dp → 0dp）+ 淡入，纯绘制层零重排。
                .graphicsLayer {
                    alpha = transcriptAlpha
                    translationY = (1f - transcriptReveal) * 12.dp.toPx()
                }
                .testTag("chat-transcript"),
            contentPadding = PaddingValues(
                // 顶部让出浮层顶栏：静止时第一条消息在顶栏下面，滚动后从顶栏背后穿过。
                top = 10.dp + topInset,
                // 让出底部那一簇浮层，再多 6dp：滚到最底时最后一行贴着缝的上沿。
                bottom = 10.dp + bottomInset,
            ),
            // 行距由每行自己加（拆行后同回合的片之间是片内 padding，不能再被
            // 列表统一间距隔开）；仅保留「内容不足一屏时贴底」的对齐。
            verticalArrangement = Arrangement.Bottom,
        ) {
            item(key = HISTORY_KEY, contentType = HISTORY_KEY) {
                HistoryControl(paging.phase, state.hasMore, state.isSyncingTail, onRetryHistory)
            }
            items(rows, key = { it.id }, contentType = { it.contentKind }) { row ->
                rowState.SaveableStateProvider(row.id) {
                    val isFoldChild = (row as? TurnPieceItem)?.foldOwnerId != null
                    val isHighlighted = row.id == highlightRowId
                    val highlightColor = MaterialTheme.colorScheme.primary
                    // 新消息入场动画随阅读模式定稿删除（2026-12-10）：普通行直接终态上屏；
                    // 过程与思考子行展开/收起仅做轻量淡入淡出（关闭 placementSpec 避免长列表重排）。
                    val rowModifier = Modifier
                        .let { mod ->
                            if (isFoldChild) {
                                mod.animateItem(
                                    fadeInSpec = tween(Motion.Quick),
                                    fadeOutSpec = tween(Motion.Micro),
                                    placementSpec = null,
                                )
                            } else {
                                mod
                            }
                        }
                        .let { mod ->
                            if (isHighlighted) {
                                mod.drawBehind {
                                    val a = highlightAlpha.value
                                    if (a > 0.001f) {
                                        drawRoundRect(
                                            color = highlightColor.copy(alpha = a),
                                            cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                                        )
                                    }
                                }
                            } else {
                                mod
                            }
                        }
                        .onSizeChanged {
                            heights[row.id] = it.height
                            // 布局动过 → 重新计时防抖，稳定后再清一次读屏缓存。
                            layoutSettle.tryEmit(Unit)
                        }
                        .testTag("chat-row-" + row.id)
                        .probeBounds("row:" + probeShort(row.id))
                        .probeTouch("row:" + probeShort(row.id))
                        // 长按不再弹菜单（2026-12-04）：正文常驻在同一个选择容器里，
                        // 长按直接落到系统文字选择。操作统一走尾部「⋯」。
                    app.hapi.companion.ui.theme.ReadingColumn(modifier = rowModifier) {
                        when (row) {
                            is SingleItem -> Column(Modifier.fillMaxWidth()) {
                                Spacer(Modifier.height(RowGap))
                                ChatBlockCard(
                                    block = row.block,
                                    basePath = state.basePath,
                                    processSteps = state.processSteps[row.id],
                                    // 用户消息同样给「⋯」：长按够不到的读屏用户要靠它
                                    // 才能走到「从这条分叉」。
                                    onMore = {
                                        TapProbe.record("FIRE more:" + probeShort(row.id))
                                        actionTarget = row.toActionTarget(markdownCache)
                                    },
                                )
                            }
                            is TurnPieceItem -> TurnPieceView(
                                item = row,
                                basePath = state.basePath,
                                processSteps = state.processSteps[row.block.stableId],
                                // 尾部「⋯」：长按对触摸探索不可发现，读屏用户
                                // 只有这条可聚焦的路能打开同一个菜单。
                                onMore = if (row.showTail) {
                                    {
                                        TapProbe.record("FIRE more:" + probeShort(row.turnId))
                                        actionTarget = row.toActionTarget(markdownCache)
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }
        }
        // 尾部「⋯」打开的操作菜单（2026-10-10；长按入口 2026-12-04 取消）。
        actionTarget?.let { target ->
            val actions = when (target) {
                is MessageActionTarget.Turn -> turnMessageActions(
                    target = target,
                    // 只有**最后一段**才给「从这里分叉」——那等于「从当前状态另开一条」，
                    // 挂在中间某段上语义就是错的（网页版同样只在最新的回合边界给）。
                    canForkHere = state.forkCurrent && lastTurnId == target.turnId,
                    onCopyReply = { copyText(target.replyText) },
                    onQuote = onQuote,
                    onFork = { forkConfirm = { onFork(null) } },
                    onShareImage = if (ShareTurnSelection.canAnchorShareTurn(target.anchor)) {
                        { shareTurnBlock = target.anchor }
                    } else {
                        null
                    },
                )
                is MessageActionTarget.User -> userMessageActions(
                    target = target,
                    canFork = state.forkAtMessage && target.localId in state.historyPoints,
                    onCopy = { copyText(target.text) },
                    onQuote = { onQuote(target.text) },
                    onFork = { forkConfirm = { onFork(target.localId) } },
                )
            }
            MessageActionSheet(actions = actions, onDismiss = { actionTarget = null })
        }
        // 分享回合图：菜单选中后弹预览对话框，图片由纯 Kotlin 排版绘制。
        shareTurnBlock?.let { block ->
            ShareTurnDialog(
                target = block,
                blocks = state.blocks,
                info = state.shareTurnInfo,
                onDismiss = { shareTurnBlock = null },
            )
        }
        // 分叉不可逆、会开新会话：先确认一句（网页版也是先弹确认）。
        // 会话还在跑或有排队消息时 hub 必回 409（2026-12-13 曹大人报「点分叉
        // 就失败」）：这时不装样子，确认框直接说明原因，只留「知道了」。
        forkConfirm?.let { fork ->
            HapiAlertDialog(
                onDismissRequest = { forkConfirm = null },
                title = {
                    Text(
                        stringResource(
                            if (forkBlocked) R.string.chat_fork_blocked_title
                            else R.string.chat_fork_confirm_title,
                        ),
                    )
                },
                text = {
                    Text(
                        stringResource(
                            if (forkBlocked) R.string.chat_fork_blocked_body
                            else R.string.chat_fork_confirm_body,
                        ),
                    )
                },
                confirmButton = {
                    HapiTextButton(
                        onClick = {
                            forkConfirm = null
                            if (!forkBlocked) fork()
                        },
                        modifier = Modifier.testTag("chat-fork-confirm"),
                    ) {
                        Text(
                            stringResource(
                                if (forkBlocked) android.R.string.ok
                                else R.string.chat_fork_confirm_ok,
                            ),
                        )
                    }
                },
                dismissButton = {
                    // 阻塞态只有一个「知道了」，不留第二个按钮。
                    if (!forkBlocked) {
                        HapiTextButton(onClick = { forkConfirm = null }) {
                            Text(stringResource(android.R.string.cancel))
                        }
                    }
                },
            )
        }
        // 「回到底部」（2026-10-09 曹大人定稿：保留这个、删掉回到未读）。
        // 只**真正离开底部一屏以上**才出现：按估算滚动高度累加，累到 2 屏即可
        // 定论，不扫全历史——轻扫一下就弹按钮的旧毛病不再犯。
        val jumpGeometry by produceState(false to false, listState) {
            snapshotFlow {
                val info = listState.layoutInfo
                val viewport = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1)
                val offset = listState.firstVisibleItemScrollOffset
                val enough = offset + 2 * viewport
                var below = 0
                var index = listState.firstVisibleItemIndex
                while (index < currentRows.size && below < enough) {
                    below += (heights[currentRows[index]?.id] ?: estimatedHeight) + spacing
                    index += 1
                }
                val distanceFromBottom = (below - offset - viewport).coerceAtLeast(0)
                (distanceFromBottom >= viewport) to listState.canScrollForward
            }.distinctUntilChanged().collect { value = it }
        }
        val (awayFromBottom, canScrollForward) = jumpGeometry
        val showJump = state.requiresLatestReset || jumpingLatest ||
            (!followsTail && canScrollForward && awayFromBottom)
        // 思考正文底部的「收起思考」跟随视口（2026-12-16）：头行滚出可用视口上方、
        // 思考正文仍在视口内时，底部补一颗与顶部按钮同一个状态源的浮层胶囊。
        // 「收起过程」跟随视口（2026-12-16 补）：过程展开后折叠行本身滚出视口上方、
        // 只要下面还有子行（思考头/思考正文/工具/终端）可见，就补一颗收起整段过程的
        // 胶囊——滚到工具列表或回复时也能一键收起，不必先滚回顶部。
        val density = LocalDensity.current
        val foldRowMeta = remember(rows) {
            rows.mapNotNull { row ->
                val piece = row as? TurnPieceItem ?: return@mapNotNull null
                val foldId = piece.processFold?.id ?: piece.foldOwnerId ?: return@mapNotNull null
                piece.id to (foldId to (piece.processFold != null))
            }.toMap()
        }
        val thinkingCollapseFold by produceState<String?>(null, listState, topInset, bottomInset) {
            val topPx = with(density) { topInset.toPx() }
            val bottomPx = with(density) { bottomInset.toPx() }
            snapshotFlow {
                val info = listState.layoutInfo
                val visibleBottom = info.viewportEndOffset - bottomPx
                val spans = info.visibleItemsInfo.mapNotNull { item ->
                    val key = item.key as? String ?: return@mapNotNull null
                    ThinkingCollapseRowSpan(key, item.offset, item.offset + item.size)
                }
                thinkingCollapseFoldId(spans, topPx.toInt(), visibleBottom.toInt())
            }.distinctUntilChanged().collect { value = it }
        }
        val processCollapseFold by produceState<String?>(
            null, listState, topInset, bottomInset, foldRowMeta,
        ) {
            val topPx = with(density) { topInset.toPx() }
            val bottomPx = with(density) { bottomInset.toPx() }
            snapshotFlow {
                val info = listState.layoutInfo
                val visibleBottom = info.viewportEndOffset - bottomPx
                val spans = info.visibleItemsInfo.mapNotNull { item ->
                    val key = item.key as? String ?: return@mapNotNull null
                    val meta = foldRowMeta[key] ?: return@mapNotNull null
                    ProcessCollapseRowSpan(
                        key = key,
                        top = item.offset,
                        bottom = item.offset + item.size,
                        foldId = meta.first,
                        isFoldRow = meta.second,
                    )
                }
                processCollapseFoldId(spans, topPx.toInt(), visibleBottom.toInt())
            }.distinctUntilChanged().collect { value = it }
        }
        // 同一时间只出一颗收起胶囊：思考正文在屏内先给「收起思考」（只收思考正文），
        // 其余场景给「收起过程」（收起整段过程，含思考与工具）。
        val collapseTarget: CollapsePillTarget? = when {
            thinkingCollapseFold != null -> CollapsePillTarget.Thinking(thinkingCollapseFold!!)
            processCollapseFold != null -> CollapsePillTarget.Process(processCollapseFold!!)
            else -> null
        }
        var lastCollapseTarget by remember { mutableStateOf<CollapsePillTarget?>(null) }
        if (collapseTarget != null) lastCollapseTarget = collapseTarget
        // 「回到底部」进出用淡入 + 上浮（2026-11-11）：原来 `if (showJump)`
        // 一帧出现/消失，像贴纸。
        // 2026-12-16：底边距让开底部悬浮的状态胶囊+输入条一簇，不再被它们盖住。
        AnimatedVisibility(
            visible = showJump,
            enter = fadeIn(tween(Motion.Quick)) + slideInVertically(tween(Motion.Quick)) { it / 3 },
            exit = fadeOut(tween(Motion.Micro)) + slideOutVertically(tween(Motion.Quick)) { it / 3 },
            modifier = Modifier.align(Alignment.BottomEnd).padding(
                end = MaterialTheme.spacing.xl,
                bottom = bottomInset + MaterialTheme.spacing.md,
            ),
        ) {
            TranscriptFloatingPill(
                onClick = onJumpToLatest,
                enabled = !jumpingLatest,
                testTag = "chat-latest",
            ) {
                if (jumpingLatest) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.chat_back_to_latest))
            }
        }
        val collapsePillOffset by animateDpAsState(
            targetValue = if (showJump) 56.dp else 0.dp,
            animationSpec = Motion.Springs.smooth(),
            label = "collapse-pill-offset",
        )
        AnimatedVisibility(
            visible = collapseTarget != null,
            enter = fadeIn(tween(Motion.Quick)) + slideInVertically(tween(Motion.Quick)) { it / 3 },
            exit = fadeOut(tween(Motion.Micro)) + slideOutVertically(tween(Motion.Quick)) { it / 3 },
            modifier = Modifier.align(Alignment.BottomEnd).padding(
                end = MaterialTheme.spacing.xl,
                // 两颗浮动胶囊同时在时，收起胶囊通过弹簧平滑让位到回到最新上方。
                bottom = bottomInset + MaterialTheme.spacing.md + collapsePillOffset,
            ),
        ) {
            val target = collapseTarget ?: lastCollapseTarget
            if (target != null) {
                val thinking = target is CollapsePillTarget.Thinking
                TranscriptFloatingPill(
                    onClick = {
                        if (collapseTarget == target) {
                            if (thinking) {
                                groupExpansion.toggleThinking?.invoke(target.foldId)
                            } else {
                                groupExpansion.toggle?.invoke(target.foldId)
                            }
                        }
                    },
                    enabled = collapseTarget == target,
                    testTag = if (thinking) "chat-thinking-collapse" else "chat-process-collapse",
                ) {
                    Text(
                        stringResource(
                            if (thinking) R.string.process_thinking_hide
                            else R.string.process_fold_collapse,
                        ),
                    )
                }
            }
        }
        // D2 诊断面板：只读悬浮，不拦截触摸、不进读屏树。
        TapProbeOverlay(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = MaterialTheme.spacing.xl, top = 64.dp),
        )
    }
    }
    }

    // 图片查看器：挂在转录区**外面**。新消息滚掉图片那行、翻历史换窗口，它都不掉。
    val galleryMedia = LocalChatMedia.current
    galleryImageId?.let { openId ->
        val entryIndex = imageGallery.indexOfFirst { it.imageId == openId }
        if (entryIndex >= 0 && galleryMedia.imageLoader != null) {
            app.hapi.companion.feature.chat.blocks.ImageGalleryDialog(
                entries = imageGallery,
                startIndex = entryIndex,
                imageLoader = galleryMedia.imageLoader,
                modelOf = { entry -> galleryMedia.modelOf(entry.imageId, entry.fileName) },
                onDismiss = { galleryImageId = null },
                onShare = { entry ->
                    scope.launch {
                        app.hapi.companion.feature.chat.blocks.shareChatImage(context, galleryMedia, entry)
                    }
                },
            )
        }
    }
}

/** 预置补偿只记「上一帧的表头 id」；视口位置每帧现读，不留快照。 */
/** 行所属消息的稳定 id：分片/分组怎么重组都不会变。 */
private val TranscriptItem.blockStableId: String?
    get() = when (this) {
        is TurnPieceItem -> block.stableId
        is SingleItem -> block.stableId
    }

private class AnchorSnapshot {
    var headRowId: String? = null
    var rowCount: Int = -1
    /** 视口顶部那一行（持续跟踪，换页时用它把读者钉在原地）。 */
    var topRowId: Any? = null
    var topBlockId: String? = null
    var topOffset: Int = 0
    /** 锚点在**上一帧**行列表里的下标，兜底时从它往两边找最近的幸存行。 */
    var topRowIndex: Int = 0
    /** 上一帧整份行 id（按列表顺序）。 */
    var previousRowIds: List<String> = emptyList()
}

/**
 * 锚点那一行消失时，从它在旧列表里的位置往两边找**最近的**幸存行。
 *
 * 旧实现取的是「第一个还活着的行」——那是已加载内容的上边界，离读者可能
 * 几十行，补偿一落地就是从中间被拽回上面。这里按距离由近到远找，先看上面
 * 再看下面（读者看的那一行更可能是被并进上面那一段）。
 *
 * @param previous 旧列表的行 id（顺序）
 * @param from 锚点在旧列表里的下标
 * @param current 新列表的行 id
 * @return 最近的幸存行 id；一个都没有时返回 null
 */
internal fun nearestSurvivingRowId(previous: List<String>, from: Int, current: List<String>): String? {
    if (previous.isEmpty() || current.isEmpty()) return null
    val alive = current.toHashSet()
    val origin = from.coerceIn(0, previous.lastIndex)
    if (previous[origin] in alive) return previous[origin]
    val max = maxOf(origin, previous.lastIndex - origin)
    for (step in 1..max) {
        val above = origin - step
        if (above >= 0 && previous[above] in alive) return previous[above]
        val below = origin + step
        if (below <= previous.lastIndex && previous[below] in alive) return previous[below]
    }
    return null
}

private data class LayoutReport(
    val version: Long,
    val matches: Boolean,
    val short: Boolean,
    val nearTop: Boolean,
    val atBottom: Boolean,
    val scrolling: Boolean,
    val ownScroll: Boolean,
    val following: Boolean,
    val ids: Set<String>,
    val visibleHeight: Int,
)

private data class TailLayout(
    val lastIndex: Int,
    val itemCount: Int,
    val viewportHeight: Int,
    val lastHeight: Int?,
    val canScrollForward: Boolean,
    val messagesVersion: Long,
    val jumpToken: Long,
)

@Composable
private fun HistoryControl(
    phase: ChatHistoryPagingState.Phase,
    hasMore: Boolean,
    syncing: Boolean,
    onClick: () -> Unit,
) {
    val busy = phase == ChatHistoryPagingState.Phase.Loading ||
        phase == ChatHistoryPagingState.Phase.Retrying || phase is ChatHistoryPagingState.Phase.AwaitingLayout
    HapiTextButton(
        onClick = onClick, enabled = hasMore && !busy && !syncing,
        // 48dp 触摸目标（原 44dp）：长列表顶上的窄条，读屏/手指都不好够。
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("chat-history"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md)) {
            if (hasMore && busy) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            Text(
                stringResource(when {
                    !hasMore -> R.string.chat_history_beginning
                    busy -> R.string.chat_loading_older
                    phase == ChatHistoryPagingState.Phase.Failed -> R.string.chat_history_retry
                    phase == ChatHistoryPagingState.Phase.Paused -> R.string.chat_history_continue
                    hasMore -> R.string.chat_history_load
                    else -> R.string.chat_history_beginning
                }),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

/**
 * 会话首帧骨架：聊天页在滚到最新前不画旧一屏，用与消息同形的占位承接
 * 页面推入，避免"先看到旧对话再跳到最新"。读屏由 ChatScreen 的 InlineLoading
 * 播报；骨架本身不注册语义，也不拦截触摸。
 */
@Composable
internal fun ChatSkeleton(modifier: Modifier = Modifier) {
    val block = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = MaterialTheme.spacing.xxxl,
                end = MaterialTheme.spacing.xxxl,
                top = 96.dp,
                bottom = 28.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xl),
    ) {
        Box(
            Modifier
                .fillMaxWidth(0.46f)
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(block),
        )
        Box(
            Modifier
                .fillMaxWidth(0.90f)
                .height(96.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(block),
        )
        Box(
            Modifier
                .fillMaxWidth(0.66f)
                .height(58.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(block),
        )
        Box(
            Modifier
                .fillMaxWidth(0.78f)
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(block),
        )
        Box(
            Modifier
                .fillMaxWidth(0.52f)
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(block),
        )
    }
}

/** 右下角收起胶囊当前针对的目标：收思考正文（第二层）或收整段过程。 */
private sealed interface CollapsePillTarget {
    val foldId: String
    data class Thinking(override val foldId: String) : CollapsePillTarget
    data class Process(override val foldId: String) : CollapsePillTarget
}

/**
 * 聊天转录区右下角的浮动玻璃胶囊（2026-12-16：回到最新 / 收起思考 / 收起过程共用）：
 * 第二档高透玻璃底板 + 轻投影，底板与文字分层（折射只弯底板）。
 * 触控下限 48dp；文字与读屏语义由 [HapiTextButton] 提供。
 */
@Composable
private fun TranscriptFloatingPill(
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val pillShape = androidx.compose.foundation.shape.CircleShape
    val glass = MaterialTheme.hapi.glassSurface != null
    val backdrop: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)? =
        if (glass) {
            {
                HapiGlassBackdrop(
                    shape = pillShape,
                    lensRadius = 24.dp,
                    lensEdge = 6.dp,
                    blurRadius = 12.dp,
                    hazeState = app.hapi.companion.ui.components.LocalHapiPageHazeState.current,
                    refract = true,
                )
            }
        } else {
            null
        }
    PlainSurface(
        color = if (glass) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = pillShape,
        backdrop = backdrop,
        modifier = modifier,
    ) {
        HapiTextButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.testTag(testTag).heightIn(min = 48.dp),
        ) {
            content()
        }
    }
}
