package app.hapi.companion.ui.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.hapi.companion.R
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.companion.di.LocalMessageTextScale
import app.hapi.companion.ui.components.CollapsibleDetailSection
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.hapi.companion.ui.theme.HapiExtendedColors
import app.hapi.companion.ui.theme.hapi
import app.hapi.protocol.markdown.HrefDecision
import app.hapi.protocol.markdown.HrefPolicy
import app.hapi.protocol.markdown.MarkdownTransforms
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text as MdText
import org.commonmark.node.ThematicBreak

// ── Link handling ────────────────────────────────────────────────────────────

/**
 * Receives clicks on markdown links. The chat screen provides a confirm-aware
 * URL opener (`rememberChatLinkHandler`); file taps route to the session file
 * viewer once it exists (M4).
 */
interface MarkdownLinkHandler {
    /** A workspace file citation (`src/a.ts`, `hub/src/x.ts:345`, ...). */
    fun onFilePath(path: String, line: Int?)

    /**
     * A URL whose [HrefPolicy] decision is [HrefDecision.Allowed] or
     * [HrefDecision.ConfirmFirst]; blocked destinations never reach here --
     * they render as inert text.
     */
    fun onUrl(url: String, decision: HrefDecision)
}

private object NoOpMarkdownLinkHandler : MarkdownLinkHandler {
    override fun onFilePath(path: String, line: Int?) = Unit
    override fun onUrl(url: String, decision: HrefDecision) = Unit
}

val LocalMarkdownLinkHandler = staticCompositionLocalOf<MarkdownLinkHandler> { NoOpMarkdownLinkHandler }

// ── Entry point ──────────────────────────────────────────────────────────────

/**
 * Renders chat markdown with the shared HAPI pipeline: source transforms and
 * parser configuration come from `:core:protocol` ([MarkdownTransforms.parse]:
 * table repair, GFM tables/strikethrough/autolink, indented code disabled),
 * then this walker maps the AST to Compose. Unknown fences (mermaid, math)
 * degrade to plain [CodeBlock]s per the v1 plan; html blocks fall back to
 * monospace text.
 */
@Composable
fun Markdown(text: String, modifier: Modifier = Modifier) {
    val cache = LocalMarkdownRenderCache.current
    val parsed = if (cache == null) {
        remember(text) { prepareDocument(text) }
    } else {
        // Ready hits have no placeholder frame when a LazyColumn cell returns.
        // A miss retains the previous revision until background parsing settles.
        val prepared by produceState(cache.cached(text), text, cache) {
            value = withContext(Dispatchers.Default) { cache.document(text) }
        }
        cache.cached(text) ?: prepared
    }
    val scale = LocalMessageTextScale.current.coerceIn(0.8f, 1.4f)
    val baseStyle = MaterialTheme.typography.bodyLarge.copy(
        fontSize = 16.sp * scale,
        lineHeight = 24.sp * scale,
    )
    CompositionLocalProvider(LocalTextStyle provides baseStyle) {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (parsed != null) MarkdownBlockChildren(parsed.document, parsed)
            else Text(text)
        }
    }
}

/** Parsed AST plus the task-list markers stripped out of it (identity-keyed). */
internal class ParsedMarkdown(val document: Node, val taskMarkers: Map<Node, Boolean>)

/**
 * 顶层 markdown 块数量（转录区「拆行」用，2026-10-08）。
 *
 * 缓存命中即返回真实块数；**未命中先返回 1**（整篇当一片渲染）。解析在后台
 * 落地后块数变化，转录区会重建行——最终态正确即可。
 */
internal fun markdownPieceCount(text: String, cache: MarkdownRenderCache?): Int {
    // 先看**记过账的**片数：树可能已经被 LRU 挤走，但片数不能跟着忘——忘了就会
    // 从 N 片塌回 1 片，行 key 改变、转录区锚点失效（见 MarkdownRenderCache 的注释）。
    cache?.knownPieceCount(text)?.let { return it }
    // **不能**在树被挤走时返回 1（2026-10-25 设备日志坐实）：一个回合会从 N 段
    // 塌成 1 段，行 key 全变、锚点失效，屏幕当场换内容。
    // 宁可现解析一次（`document` 会解析并放回缓存），也要让片数只增不减。
    val parsed = cache?.document(text) ?: return 1
    var count = 0
    var child = parsed.document.firstChild
    while (child != null) {
        count++
        child = child.next
    }
    val pieces = count.coerceAtLeast(1)
    cache.rememberPieceCount(text, pieces)
    return pieces
}

/**
 * 顶层第 [index] 个块的**纯文本**（长按菜单的「引用这一段」用，2026-10-10）。
 *
 * 缓存未命中或越界返回 null——调用方按「这一片没有可引用文本」处理。长按是交互
 * 路径，不在这里顺手触发解析。
 */
internal fun markdownPieceText(cache: MarkdownRenderCache?, text: String, index: Int): String? {
    val parsed = cache?.cached(text) ?: return null
    var child = parsed.document.firstChild
    var i = 0
    while (child != null && i < index) {
        child = child.next
        i++
    }
    val node = child ?: return null
    return nodePlainText(node).takeIf { it.isNotEmpty() }
}

/**
 * 节点及其后代的纯文本：走 markdown 的字面量，软/硬换行与代码块还原成换行，
 * 内联 HTML 原样保留；图片取 alt（文本在它的子节点里）。逐行清掉行尾空白。
 */
internal fun nodePlainText(node: Node): String {
    val out = StringBuilder()
    fun visit(current: Node) {
        when (current) {
            is MdText -> out.append(current.literal)
            is Code -> out.append(current.literal)
            is SoftLineBreak, is HardLineBreak -> out.append('\n')
            is FencedCodeBlock -> out.append('\n').append(current.literal?.trimEnd().orEmpty()).append('\n')
            is IndentedCodeBlock -> out.append('\n').append(current.literal?.trimEnd().orEmpty()).append('\n')
            is HtmlInline -> out.append(current.literal)
            is HtmlBlock -> out.append('\n').append(current.literal?.trimEnd().orEmpty()).append('\n')
            else -> Unit
        }
        var child = current.firstChild
        while (child != null) {
            visit(child)
            child = child.next
        }
    }
    visit(node)
    return out.toString().lines().joinToString("\n") { it.trimEnd() }.trim()
}

/**
 * 只渲染 markdown 文档的第 [index] 个顶层块——拆行后每个自然段/标题/表格/
 * 代码块各自成为一个 LazyColumn 行，读屏焦点走到哪，列表就能滚到哪
 * （「一整个回合 = 一个超高行」时滚动请求不生效，见 A11yFocusScrollTest）。
 *
 * 兜底与 [Markdown] 一致：缓存未命中或 index 越界时整篇渲染，等解析落地后
 * 自动拆开。
 */
@Composable
internal fun MarkdownPiece(text: String, index: Int, modifier: Modifier = Modifier) {
    val cache = LocalMarkdownRenderCache.current
    val parsed = if (cache == null) {
        remember(text) { prepareDocument(text) }
    } else {
        val prepared by produceState(cache.cached(text), text, cache) {
            value = withContext(Dispatchers.Default) { cache.document(text) }
        }
        cache.cached(text) ?: prepared
    }
    val block = remember(parsed, index) {
        var child = parsed?.document?.firstChild
        var i = 0
        while (child != null && i < index) {
            child = child.next
            i++
        }
        child
    }
    if (parsed == null || block == null) {
        Markdown(text, modifier)
        return
    }
    val scale = LocalMessageTextScale.current.coerceIn(0.8f, 1.4f)
    val baseStyle = MaterialTheme.typography.bodyLarge.copy(
        fontSize = 16.sp * scale,
        lineHeight = 24.sp * scale,
    )
    CompositionLocalProvider(LocalTextStyle provides baseStyle) {
        Column(modifier = modifier) { MarkdownBlock(block, parsed) }
    }
}

private val TASK_MARKER = Regex("""^\[([ xX])\]\s+""")

/**
 * Parse + normalize GFM task-list items (`- [x] done`): the textual marker is
 * removed from the first text node and remembered per list item, so the walker
 * can draw a checkbox prefix (the task extension jar is not needed for this).
 */
internal fun prepareDocument(text: String): ParsedMarkdown {
    val document = MarkdownTransforms.parse(text)
    val markers = HashMap<Node, Boolean>()
    var node: Node? = document
    val stack = ArrayDeque<Node>()
    while (node != null) {
        if (node is ListItem) {
            val firstText = (node.firstChild as? Paragraph)?.firstChild as? MdText
            val literal = firstText?.literal
            val match = literal?.let { TASK_MARKER.find(it) }
            if (firstText != null && match != null) {
                markers[node] = match.groupValues[1] != " "
                firstText.literal = literal.removeRange(match.range)
            }
        }
        var child = node.firstChild
        while (child != null) {
            stack.addLast(child)
            child = child.next
        }
        node = stack.removeLastOrNull()
    }
    return ParsedMarkdown(document, markers)
}

// ── Block rendering ──────────────────────────────────────────────────────────

@Composable
private fun MarkdownBlockChildren(parent: Node, parsed: ParsedMarkdown) {
    var child = parent.firstChild
    while (child != null) {
        MarkdownBlock(child, parsed)
        child = child.next
    }
}

@Composable
private fun MarkdownBlock(node: Node, parsed: ParsedMarkdown) {
    when (node) {
        is Paragraph -> if (looksLikeMachineBlock(node)) {
            // 纯机器内容（路径清单 / 日志 / 堆栈 / 十六进制），不是人话。
            // 平铺会把正文淹掉，折成一行，需要时再展开。
            CollapsibleDetailSection(
                title = stringResource(R.string.detail_section_raw),
                itemCount = 1,
            ) {
                MarkdownInlineText(node)
            }
        } else {
            MarkdownInlineText(node)
        }
        // heading() 让读屏的「按标题跳转」手势能直接落到长回复的各段落标题上。
        is Heading -> Box(Modifier.semantics { heading() }) {
            MarkdownInlineText(node, style = headingStyle(node.level))
        }
        is BlockQuote -> MarkdownBlockQuote(node, parsed)
        is BulletList -> MarkdownList(node, ordered = false, parsed = parsed)
        is OrderedList -> MarkdownList(node, ordered = true, parsed = parsed)
        is FencedCodeBlock -> CodeBlock(
            code = node.literal.orEmpty().trimEnd('\n'),
            language = node.info?.trim()?.takeWhile { !it.isWhitespace() }?.ifEmpty { null },
        )
        is IndentedCodeBlock -> CodeBlock(code = node.literal.orEmpty().trimEnd('\n'), language = null)
        is TableBlock -> MarkdownTable(node)
        is ThematicBreak -> HorizontalDivider(color = MaterialTheme.hapi.divider)
        is HtmlBlock -> HtmlBlockFallback(node.literal.orEmpty())
        else -> if (node.firstChild != null) MarkdownBlockChildren(node, parsed)
    }
}

@Composable
private fun headingStyle(level: Int): TextStyle {
    // Chat headings are compact (web: 1.05rem..0.88rem semibold).
    val base = LocalTextStyle.current
    val size = when (level) {
        1 -> 18.sp
        2 -> 17.sp
        3 -> 16.sp
        else -> 15.sp
    }
    return base.copy(fontSize = size, lineHeight = size * 1.4, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun MarkdownBlockQuote(node: BlockQuote, parsed: ParsedMarkdown) {
    val colors = MaterialTheme.hapi
    Row(
        modifier = Modifier
            .height(IntrinsicSize.Min)
            // 带形状的 background 代替 Modifier.clip：长引用块不留超大裁剪层，
            // 层内段落才点得到（见 PlainSurface 的说明）。
            .background(colors.blockquoteBackground, RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp)),
    ) {
        Box(
            Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(colors.blockquoteBar),
        )
        CompositionLocalProvider(LocalContentColor provides colors.blockquoteForeground) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MarkdownBlockChildren(node, parsed)
            }
        }
    }
}

@Composable
private fun MarkdownList(list: Node, ordered: Boolean, parsed: ParsedMarkdown) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        var index = (list as? OrderedList)?.markerStartNumber ?: 1
        var item = list.firstChild
        while (item != null) {
            if (item is ListItem) {
                val task = parsed.taskMarkers[item]
                val marker = when {
                    task == true -> "☑" // checked box
                    task == false -> "☐" // empty box
                    ordered -> "$index."
                    else -> "•" // bullet
                }
                MarkdownListItem(item, marker, parsed)
                index += 1
            }
            item = item.next
        }
    }
}

@Composable
private fun MarkdownListItem(item: ListItem, marker: String, parsed: ParsedMarkdown) {
    // 普通圆点只是装饰：读屏不该为每个列表项多停一次「•」。
    // 有序号与任务框（☑/☐）带信息，保留可读。
    val decorative = marker == "•"
    Row {
        Text(
            text = marker,
            style = LocalTextStyle.current,
            color = MaterialTheme.hapi.hint,
            modifier = Modifier
                .widthIn(min = 22.dp)
                .padding(end = 4.dp)
                .then(if (decorative) Modifier.clearAndSetSemantics {} else Modifier),
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            MarkdownBlockChildren(item, parsed)
        }
    }
}

@Composable
private fun HtmlBlockFallback(literal: String) {
    Text(
        text = literal.trimEnd('\n'),
        style = LocalTextStyle.current.copy(
            fontFamily = FontFamily.Monospace,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        ),
        color = MaterialTheme.hapi.hint,
    )
}

// ── Table rendering ──────────────────────────────────────────────────────────

private class TableRowModel(val isHeader: Boolean, val cells: List<TableCell>)

@Composable
private fun MarkdownTable(table: TableBlock) {
    val colors = MaterialTheme.hapi
    val display = LocalChatDisplay.current
    val rows = remember(table) { collectTableRows(table) }
    if (rows.isEmpty()) return
    val columnCount = rows.maxOf { it.cells.size }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val baseCellStyle = LocalTextStyle.current.copy(fontSize = 16.sp, lineHeight = 24.sp)
    val cellPadding = with(density) { 20.dp.roundToPx() }
    val cellCap = with(density) { 320.dp.roundToPx() }
    val minCell = with(density) { 48.dp.roundToPx() }
    val columnWidths = remember(rows, baseCellStyle, cellCap) {
        naturalTableWidths(rows, columnCount, measurer, baseCellStyle, cellPadding, cellCap, minCell)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        // 宽表恢复「自然列宽 + 内部横向拖动」（2026-10-08 曹大人定稿）：之前为了
        // 读屏把列压进屏幕宽度，内容一多表格就被拉得极长、操作效率很差；他实测
        // 横向拖动下读屏操作无缝。窄表仍然不留任何滚动容器（无谓的滚动会截断
        // 触摸探索的悬停命中）。想看细节时走「表格预览」全屏页。
        val available = constraints.maxWidth
        val needsScroll = available != Constraints.Infinity && columnWidths.sum() > available
        val scrollState = rememberScrollState()
        var previewOpen by rememberSaveable { mutableStateOf(false) }

        Column {
            if (needsScroll && display.tablePreview) {
                TextButton(
                    onClick = { previewOpen = true },
                    modifier = Modifier.testTag("table-preview-open"),
                ) {
                    Text(stringResource(R.string.table_preview_open))
                }
            }
            Box(
                modifier = Modifier
                    // 带形状的 background 代替 Modifier.clip：长表格不留超大裁剪层，
                    // 表格文字与链接才点得到（见 PlainSurface 的说明）。
                    .background(colors.tableBackground, RoundedCornerShape(12.dp))
                    .then(if (needsScroll) Modifier.horizontalScroll(scrollState) else Modifier),
            ) {
                TableGrid(rows, columnCount, columnWidths, colors)
            }
        }
        if (previewOpen) TablePreviewDialog(table, onDismiss = { previewOpen = false })
    }
}

/** 自然列宽：按最长单元格测量，列宽上限 [cellCap]、下限 [minCell]。 */
private fun naturalTableWidths(
    rows: List<TableRowModel>,
    columnCount: Int,
    measurer: TextMeasurer,
    baseCellStyle: TextStyle,
    cellPadding: Int,
    cellCap: Int,
    minCell: Int,
): IntArray {
    val widths = IntArray(columnCount)
    for (r in rows.indices) {
        for (c in 0 until columnCount) {
            val cell = rows[r].cells.getOrNull(c) ?: continue
            val style = if (rows[r].isHeader) {
                baseCellStyle.copy(fontWeight = FontWeight.SemiBold)
            } else {
                baseCellStyle
            }
            val measured = measurer.measure(
                text = AnnotatedString(nodeText(cell).trim()),
                style = style,
                softWrap = false,
            )
            widths[c] = maxOf(widths[c], minOf(measured.size.width + cellPadding, cellCap))
        }
    }
    for (c in 0 until columnCount) widths[c] = widths[c].coerceAtLeast(minCell)
    return widths
}

/**
 * 全屏表格预览（2026-10-08）：整屏宽高、横竖都能拖，**支持横屏**——主 Activity
 * 已声明 configChanges，转屏不重建，这个弹窗原地重排。
 */
@Composable
private fun TablePreviewDialog(table: TableBlock, onDismiss: () -> Unit) {
    val colors = MaterialTheme.hapi
    val rows = remember(table) { collectTableRows(table) }
    if (rows.isEmpty()) return
    val columnCount = rows.maxOf { it.cells.size }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val baseCellStyle = LocalTextStyle.current.copy(fontSize = 16.sp, lineHeight = 24.sp)
    val cellPadding = with(density) { 20.dp.roundToPx() }
    // 预览列宽上限更宽：整屏 + 横屏时能一口气放下更长的单元格。
    val cellCap = with(density) { 520.dp.roundToPx() }
    val minCell = with(density) { 48.dp.roundToPx() }
    val columnWidths = remember(rows, baseCellStyle, cellCap) {
        naturalTableWidths(rows, columnCount, measurer, baseCellStyle, cellPadding, cellCap, minCell)
    }
    val horizontal = rememberScrollState()
    val vertical = rememberScrollState()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .systemBarsPadding(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.table_preview_title),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("table-preview-close")) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.chat_close_reader),
                    )
                }
            }
            HorizontalDivider(color = colors.divider)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(vertical)
                    .horizontalScroll(horizontal)
                    .padding(8.dp),
            ) {
                Box(Modifier.background(colors.tableBackground, RoundedCornerShape(12.dp))) {
                    TableGrid(rows, columnCount, columnWidths, colors)
                }
            }
        }
    }
}

private fun collectTableRows(table: TableBlock): List<TableRowModel> {
    val rows = mutableListOf<TableRowModel>()
    var section = table.firstChild
    while (section != null) {
        val isHeader = section is TableHead
        var row = section.firstChild
        while (row != null) {
            if (row is TableRow) {
                val cells = mutableListOf<TableCell>()
                var cell = row.firstChild
                while (cell != null) {
                    if (cell is TableCell) cells.add(cell)
                    cell = cell.next
                }
                rows.add(TableRowModel(isHeader, cells))
            }
            row = row.next
        }
        section = section.next
    }
    return rows
}

/**
 * Content-sized grid: column widths come from the widest cell (capped so long
 * prose wraps), row backgrounds/dividers are dedicated measurables sized after
 * the cells, placed behind them. The whole grid lives in a horizontal scroller.
 */
@Composable
private fun TableGrid(
    rows: List<TableRowModel>,
    columnCount: Int,
    columnWidths: IntArray,
    colors: HapiExtendedColors,
) {
    val cellStyle = LocalTextStyle.current.copy(fontSize = 16.sp, lineHeight = 24.sp)
    Layout(
        content = {
            rows.forEachIndexed { r, row ->
                Box(
                    Modifier
                        .layoutId("bg:$r")
                        .background(if (row.isHeader) colors.tableHeaderBackground else colors.tableBackground),
                )
                row.cells.forEachIndexed { c, cell ->
                    val alignment = cell.alignment
                    Box(
                        modifier = Modifier
                            .layoutId("cell:$r:$c")
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = when (alignment) {
                            TableCell.Alignment.CENTER -> Alignment.TopCenter
                            TableCell.Alignment.RIGHT -> Alignment.TopEnd
                            else -> Alignment.TopStart
                        },
                    ) {
                        MarkdownInlineText(
                            cell,
                            style = if (row.isHeader) cellStyle.copy(fontWeight = FontWeight.SemiBold) else cellStyle,
                            textAlign = when (alignment) {
                                TableCell.Alignment.CENTER -> TextAlign.Center
                                TableCell.Alignment.RIGHT -> TextAlign.End
                                else -> TextAlign.Start
                            },
                        )
                    }
                }
            }
        },
    ) { measurables, _ ->
        val cells = Array(rows.size) { arrayOfNulls<Measurable>(columnCount) }
        val backgrounds = arrayOfNulls<Measurable>(rows.size)
        for (measurable in measurables) {
            val id = measurable.layoutId as String
            val parts = id.split(':')
            when (parts[0]) {
                "bg" -> backgrounds[parts[1].toInt()] = measurable
                "cell" -> cells[parts[1].toInt()][parts[2].toInt()] = measurable
            }
        }

        val tableWidth = columnWidths.sum()

        val placeables = Array(rows.size) { arrayOfNulls<Placeable>(columnCount) }
        val rowHeights = IntArray(rows.size)
        for (r in rows.indices) {
            for (c in 0 until columnCount) {
                val cell = cells[r][c] ?: continue
                val placeable = cell.measure(
                    Constraints(minWidth = columnWidths[c], maxWidth = columnWidths[c]),
                )
                placeables[r][c] = placeable
                rowHeights[r] = maxOf(rowHeights[r], placeable.height)
            }
        }
        val backgroundPlaceables = Array(rows.size) { r ->
            backgrounds[r]?.measure(Constraints.fixed(tableWidth, rowHeights[r]))
        }

        val tableHeight = rowHeights.sum()
        layout(tableWidth, tableHeight) {
            var y = 0
            for (r in rows.indices) {
                backgroundPlaceables[r]?.place(0, y)
                var x = 0
                for (c in 0 until columnCount) {
                    placeables[r][c]?.place(x, y)
                    x += columnWidths[c]
                }
                y += rowHeights[r]
            }
        }
    }
}

// ── Inline rendering ─────────────────────────────────────────────────────────

/**
 * 这一段是不是「纯机器内容」。
 *
 * **判定用结构特征，绝不用关键词**。理由：`文件已保存到 C:/app.apk` 可能
 * 正是用户要的答案，看到路径就藏会误伤正文。
 *
 * 只有同时满足下面几条才认定为机器块：
 * - 至少 3 行，或单行很长；太短不值得折叠；
 * - 不含句末标点（。！？.!?）收尾的自然语言句子；
 * - 每一行都「像机器输出」：带路径/十六进制/命令提示符/堆栈帧/JSON 片段，
 *   或者绝大多数行是短符号行。
 *
 * 只要出现一个像人话的句子，就返回 false，原样显示。
 */
private fun looksLikeMachineBlock(node: Node): Boolean {
    val text = nodeText(node).trim()
    if (text.isEmpty()) return false
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val singleLineLong = lines.size == 1 && text.length >= 240
    if (lines.size < 3 && !singleLineLong) return false

    var machineLines = 0
    var humanSentences = 0
    for (line in lines) {
        if (PROSE_SENTENCE_END.containsMatchIn(line) && line.count { it == ' ' } >= 3) {
            humanSentences++
        }
        if (MACHINE_LINE_HINT.containsMatchIn(line)) {
            machineLines++
        }
    }
    if (humanSentences > 0) return false
    return machineLines >= lines.size * 0.6
}

/** 句末标点：出现它、且空格够多，才算是自然语言句子。 */
private val PROSE_SENTENCE_END = Regex("[。！？!?]|\\.[ )\\n]|,\\s")

/** 机器输出的行特征：路径、十六进制、提示符、堆栈帧、键值对、JSON 片段。 */
private val MACHINE_LINE_HINT = Regex(
    "([A-Za-z]:[\\\\/]|/[\\w.-]+/|^\\s*\\$ |^\\s*> |0x[0-9a-fA-F]+|" +
        "\\bat\\s+[\\w.$]+\\(|^\\s*[{}]\\s*$|^\\s*\"[\\w-]+\"\\s*:|" +
        "[0-9a-fA-F]{16,}|\\bBUILD SUCCESSFUL\\b|\\bBUILD FAILED\\b|^\\s*[-+]\\s)",
)

private fun nodeText(node: Node): String {
    val builder = StringBuilder()
    var child = node.firstChild
    while (child != null) {
        if (child is MdText) builder.append(child.literal)
        else builder.append(nodeText(child))
        child = child.next
    }
    return builder.toString()
}

@Composable
private fun MarkdownInlineText(
    parent: Node,
    style: TextStyle = LocalTextStyle.current,
    textAlign: TextAlign? = null,
) {
    val handler = LocalMarkdownLinkHandler.current
    val colors = MaterialTheme.hapi
    val annotated = remember(parent, colors, handler) {
        buildAnnotatedString {
            appendInlineChildren(parent, InlineContext(colors, handler), insideLink = false)
        }
    }
    Text(
        text = annotated,
        style = if (textAlign != null) style.copy(textAlign = textAlign) else style,
    )
}

private class InlineContext(val colors: HapiExtendedColors, val handler: MarkdownLinkHandler) {
    val linkStyles = TextLinkStyles(
        style = SpanStyle(
            color = colors.link,
            fontWeight = FontWeight.Medium,
            textDecoration = TextDecoration.Underline,
        ),
    )
    val codeSpanStyle = SpanStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 0.9375.em,
        background = colors.inlineCodeBackground,
        color = colors.inlineCodeForeground,
    )
}

private fun AnnotatedString.Builder.appendInlineChildren(
    parent: Node,
    ctx: InlineContext,
    insideLink: Boolean,
) {
    var node = parent.firstChild
    while (node != null) {
        appendInlineNode(node, ctx, insideLink)
        node = node.next
    }
}

private fun AnnotatedString.Builder.appendInlineNode(node: Node, ctx: InlineContext, insideLink: Boolean) {
    when (node) {
        is MdText -> {
            val literal = node.literal.orEmpty()
            if (insideLink) append(literal) else appendTextWithFilePaths(literal, ctx)
        }
        // Soft breaks collapse to spaces on the assistant surface (web parity;
        // user prompts get a breaks-preserving variant later).
        is SoftLineBreak -> append(' ')
        is HardLineBreak -> append('\n')
        is Emphasis -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
            appendInlineChildren(node, ctx, insideLink)
        }
        is StrongEmphasis -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
            appendInlineChildren(node, ctx, insideLink)
        }
        is Strikethrough -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
            appendInlineChildren(node, ctx, insideLink)
        }
        is Code -> appendInlineCode(node.literal.orEmpty(), ctx, insideLink)
        is Link -> if (insideLink) appendInlineChildren(node, ctx, true) else appendLink(node, ctx)
        is Image -> appendImageFallback(node, ctx)
        is HtmlInline -> append(node.literal.orEmpty())
        else -> appendInlineChildren(node, ctx, insideLink)
    }
}

/** Plain prose: autolink workspace file citations found by the shared detector. */
private fun AnnotatedString.Builder.appendTextWithFilePaths(literal: String, ctx: InlineContext) {
    val links = MarkdownTransforms.detectFilePathLinks(literal)
    if (links.isEmpty()) {
        append(literal)
        return
    }
    var cursor = 0
    for (link in links) {
        if (link.range.first > cursor) append(literal.substring(cursor, link.range.first))
        appendFilePathLink(link.display, link.path, link.line, ctx, monospace = false)
        cursor = link.range.last + 1
    }
    if (cursor < literal.length) append(literal.substring(cursor))
}

private fun AnnotatedString.Builder.appendFilePathLink(
    display: String,
    path: String,
    line: Int?,
    ctx: InlineContext,
    monospace: Boolean,
) {
    val listener = LinkInteractionListener { ctx.handler.onFilePath(path, line) }
    withLink(LinkAnnotation.Clickable("hapi-file:$path", ctx.linkStyles, listener)) {
        if (monospace) {
            withStyle(ctx.codeSpanStyle.copy(color = ctx.colors.link)) { append(display) }
        } else {
            append(display)
        }
    }
}

/** Inline code: whole-value file paths become links, everything else is a code span. */
private fun AnnotatedString.Builder.appendInlineCode(literal: String, ctx: InlineContext, insideLink: Boolean) {
    val whole = if (insideLink) null else MarkdownTransforms.matchWholeFilePath(literal)
    if (whole != null) {
        appendFilePathLink(whole.display, whole.path, whole.line, ctx, monospace = true)
    } else {
        withStyle(ctx.codeSpanStyle) { append(literal) }
    }
}

private fun AnnotatedString.Builder.appendLink(node: Link, ctx: InlineContext) {
    val destination = node.destination.orEmpty()

    // Autolinked URLs (text == destination) may have swallowed trailing CJK
    // punctuation; split it back out as plain text (web parity).
    val onlyChild = node.firstChild
    val isAutolink = onlyChild is MdText && onlyChild.next == null && onlyChild.literal == destination
    if (isAutolink) {
        val split = MarkdownTransforms.stripCjkAutolinkArtifacts(destination)
        appendClassifiedLink(split.url, ctx) { append(split.url) }
        if (split.trailing.isNotEmpty()) append(split.trailing)
        return
    }

    // Explicit [label](relative/file.ext) → session file viewer.
    val filePath = MarkdownTransforms.rewriteExplicitLinkTarget(destination)
    if (filePath != null) {
        val listener = LinkInteractionListener { ctx.handler.onFilePath(filePath, null) }
        withLink(LinkAnnotation.Clickable("hapi-file:$filePath", ctx.linkStyles, listener)) {
            appendInlineChildren(node, ctx, insideLink = true)
        }
        return
    }

    appendClassifiedLink(destination, ctx) { appendInlineChildren(node, ctx, insideLink = true) }
}

/** Apply [HrefPolicy]: blocked → inert hint text; otherwise clickable via the handler. */
private fun AnnotatedString.Builder.appendClassifiedLink(
    url: String,
    ctx: InlineContext,
    content: AnnotatedString.Builder.() -> Unit,
) {
    when (val decision = HrefPolicy.classify(url)) {
        is HrefDecision.Blocked -> withStyle(SpanStyle(color = ctx.colors.hint)) { content() }
        else -> {
            val listener = LinkInteractionListener { ctx.handler.onUrl(url, decision) }
            withLink(LinkAnnotation.Clickable("url:$url", ctx.linkStyles, listener)) { content() }
        }
    }
}

/** No inline image loading in the markdown pass (M2 wires Coil): alt text as a link. */
private fun AnnotatedString.Builder.appendImageFallback(node: Image, ctx: InlineContext) {
    val destination = node.destination.orEmpty()
    appendClassifiedLink(destination, ctx) {
        if (node.firstChild != null) appendInlineChildren(node, ctx, insideLink = true) else append(destination)
    }
}
