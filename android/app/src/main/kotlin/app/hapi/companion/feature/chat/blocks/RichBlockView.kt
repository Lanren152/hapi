package app.hapi.companion.feature.chat.blocks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.feature.chat.LocalChatMedia
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.companion.ui.components.HapiPrimaryButton
import app.hapi.companion.ui.components.HapiSecondaryButton
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.TableActionButtons
import app.hapi.companion.ui.markdown.Markdown
import app.hapi.companion.ui.markdown.RichBlock
import app.hapi.companion.ui.markdown.RichBlockAction
import app.hapi.companion.ui.markdown.RichBlockActionStyle
import app.hapi.companion.ui.markdown.RichBlockAlign
import app.hapi.companion.ui.markdown.RichBlockChartTone
import app.hapi.companion.ui.markdown.RichBlockChartType
import app.hapi.companion.ui.markdown.RichBlockDocumentPart
import app.hapi.companion.ui.markdown.RichBlockProgressStatus
import app.hapi.companion.ui.markdown.RichBlockTone
import app.hapi.companion.ui.markdown.splitRichBlockMarkdown
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.spacing
import coil.compose.SubcomposeAsyncImage
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import kotlin.math.abs

/**
 * Render an assistant Markdown message, replacing valid `hapi-block` fences with
 * native cards. Invalid, oversized, unknown or half-fenced blocks stay in the
 * Markdown stream and therefore keep the existing CodeBlock fallback.
 */
@Composable
fun RichBlockMarkdown(
    text: String,
    onAction: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
    onOpenArtifact: ((String) -> Unit)? = null,
) {
    val parts = remember(text) { splitRichBlockMarkdown(text) }
    if (parts.size == 1 && parts[0] is RichBlockDocumentPart.Markdown) {
        Markdown(text = text, modifier = modifier)
        return
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        parts.forEach { part ->
            when (part) {
                is RichBlockDocumentPart.Markdown -> {
                    if (part.text.isNotBlank()) {
                        Markdown(text = part.text, modifier = Modifier.fillMaxWidth())
                    }
                }

                is RichBlockDocumentPart.Rich -> RichBlockView(
                    block = part.block,
                    onAction = onAction,
                    onOpenArtifact = onOpenArtifact,
                )
            }
        }
    }
}

// 数据可视化专用分类色板：按明度阶梯排序，第一条最深，后续依次变浅。
// 不放主题 token，因为细线需要固定的灰度差；显式 tone 仍走语义色。
private val ChartPaletteLight = listOf(
    Color(0xFF8C3B2E),
    Color(0xFF4F7DAE),
    Color(0xFFA8843F),
    Color(0xFF7D7D7D),
)
private val ChartPaletteDark = listOf(
    Color(0xFFF0A090),
    Color(0xFFA8C6E8),
    Color(0xFFE0C27A),
    Color(0xFFC0C0C0),
)

@Composable
internal fun RichBlockView(
    block: RichBlock,
    onAction: ((String) -> Unit)?,
    onOpenArtifact: ((String) -> Unit)?,
) {
    when (block) {
        is RichBlock.Metric -> RichMetric(block)
        is RichBlock.Metrics -> RichMetrics(block)
        is RichBlock.Progress -> RichProgress(block)
        is RichBlock.Timeline -> RichTimeline(block)
        is RichBlock.Ranking -> RichRanking(block)
        is RichBlock.Table -> RichTable(block)
        is RichBlock.Callout -> RichCallout(block)
        is RichBlock.Actions -> RichActions(block, onAction)
        is RichBlock.Citations -> RichCitations(block)
        is RichBlock.Qr -> RichQr(block)
        is RichBlock.Link -> RichLink(block)
        is RichBlock.Source -> RichSource(block)
        is RichBlock.Footnotes -> RichFootnotes(block)
        is RichBlock.Gallery -> RichGallery(block)
        is RichBlock.Tags -> RichTags(block)
        is RichBlock.Details -> RichDetails(block)
        is RichBlock.Comparison -> RichComparison(block)
        is RichBlock.Chart -> RichChart(block)
        is RichBlock.Artifact -> RichArtifact(block, onOpenArtifact)
    }
}

@Composable
private fun RichMetric(block: RichBlock.Metric) {
    RichCard {
        if (block.title != null || block.tone != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                block.title?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.hapi.hint,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() },
                    )
                } ?: Spacer(Modifier.weight(1f))
                block.tone?.takeIf { it != RichBlockTone.NEUTRAL }?.let { tone ->
                    RichToneTag(tone)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = block.value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            block.delta?.let { delta ->
                Spacer(Modifier.width(8.dp))
                Text(
                    text = delta,
                    style = MaterialTheme.typography.labelLarge,
                    color = block.tone?.let { richToneColor(it) }
                        ?: MaterialTheme.hapi.hint,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun RichTable(block: RichBlock.Table) {
    var sortKey by rememberSaveable(block.title) { mutableStateOf<String?>(null) }
    var sortAscending by rememberSaveable(block.title) { mutableStateOf(true) }
    var query by rememberSaveable(block.title) { mutableStateOf("") }
    var previewOpen by rememberSaveable(block.title) { mutableStateOf(false) }
    val visibleRows = remember(block.rows, sortKey, sortAscending, query) {
        var rows = block.rows
        if (query.isNotBlank()) {
            rows = rows.filter { row ->
                block.columns.any { column ->
                    row.cells[column.key].orEmpty().contains(query, ignoreCase = true)
                }
            }
        }
        val key = sortKey
        if (key != null) {
            rows = rows.sortedWith { left, right ->
                val result = compareTableCells(left.cells[key], right.cells[key])
                if (sortAscending) result else -result
            }
        }
        rows
    }

    RichCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            block.title?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.hapi.hint,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
            } ?: Spacer(Modifier.weight(1f))
            if (block.columns.size > 1) {
                TableActionButtons(
                    onPreview = { previewOpen = true },
                    copyText = remember(block) { block.toTsv() },
                )
            }
        }
        if (block.filterable) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                label = { Text(stringResource(R.string.rich_table_filter)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
            )
        }
        if (block.sortable) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                block.columns.forEach { column ->
                    val selected = sortKey == column.key
                    FilterChip(
                        selected = selected,
                        onClick = {
                            if (selected) {
                                sortAscending = !sortAscending
                            } else {
                                sortKey = column.key
                                sortAscending = true
                            }
                        },
                        label = {
                            Text(
                                text = column.label + if (selected) {
                                    if (sortAscending) " ↑" else " ↓"
                                } else {
                                    ""
                                },
                            )
                        },
                    )
                }
            }
        }
        val measurer = rememberTextMeasurer()
        val cellPaddingPx = with(LocalDensity.current) { 16.dp.roundToPx() }
        val bodyStyle = MaterialTheme.typography.bodySmall
        // 每列按最长内容量自然宽度，不被屏幕宽度压缩。
        val naturalWidths = remember(block, visibleRows, bodyStyle) {
            block.columns.map { column ->
                val texts = ArrayList<String>(visibleRows.size + 1)
                texts.add(column.label)
                visibleRows.forEach { texts.add(it.cells[column.key].orEmpty()) }
                val widest = texts.maxOfOrNull { text ->
                    measurer.measure(
                        text = AnnotatedString(text),
                        style = bodyStyle,
                        softWrap = false,
                    ).size.width
                } ?: 0
                widest + cellPaddingPx
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val density = LocalDensity.current
            val minCell = with(density) { 72.dp.roundToPx() }
            val available = if (constraints.maxWidth == Constraints.Infinity) 0 else constraints.maxWidth
            val totalNatural = naturalWidths.sum()
            val widthsPx = if (available > 0 && totalNatural in 1 until available) {
                // 总宽小于屏幕：按自然宽度比例放大，占满但不留白。
                IntArray(naturalWidths.size) { index ->
                    maxOf(minCell, naturalWidths[index] * available / totalNatural)
                }
            } else {
                // 总宽超出屏幕：保持自然宽度，横向滚动，不硬折行。
                IntArray(naturalWidths.size) { index -> maxOf(minCell, naturalWidths[index]) }
            }
            val needsScroll = available > 0 && widthsPx.sum() > available
            Column(
                Modifier.then(
                    if (needsScroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier,
                ),
            ) {
                Row(
                    modifier = Modifier
                        .background(MaterialTheme.hapi.tableHeaderBackground),
                ) {
                    block.columns.forEachIndexed { index, column ->
                        RichTableCell(
                            text = column.label,
                            align = column.align,
                            isHeader = true,
                            cellWidth = with(density) { widthsPx[index].toDp() },
                        )
                    }
                }
                if (visibleRows.isEmpty()) {
                    Text(
                        text = stringResource(R.string.rich_table_no_rows),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.hapi.hint,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                visibleRows.forEachIndexed { index, row ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.hapi.divider)
                    }
                    Row {
                        block.columns.forEachIndexed { columnIndex, column ->
                            RichTableCell(
                                text = row.cells[column.key].orEmpty(),
                                align = column.align,
                                isHeader = false,
                                cellWidth = with(density) { widthsPx[columnIndex].toDp() },
                            )
                        }
                    }
                }
            }
        }
    }
    if (previewOpen) {
        RichTablePreviewDialog(block = block, onDismiss = { previewOpen = false })
    }
}

@Composable
private fun RichTablePreviewDialog(block: RichBlock.Table, onDismiss: () -> Unit) {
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
                    text = block.title ?: stringResource(R.string.table_preview_title),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.chat_close_reader),
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.hapi.divider)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(8.dp),
            ) {
                Column {
                    Row(Modifier.background(MaterialTheme.hapi.tableHeaderBackground)) {
                        block.columns.forEach { column ->
                            PreviewCell(text = column.label, isHeader = true)
                        }
                    }
                    block.rows.forEach { row ->
                        HorizontalDivider(color = MaterialTheme.hapi.divider)
                        Row {
                            block.columns.forEach { column ->
                                PreviewCell(text = row.cells[column.key].orEmpty(), isHeader = false)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewCell(text: String, isHeader: Boolean) {
    Text(
        text = text,
        style = if (isHeader) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyLarge,
        fontWeight = if (isHeader) FontWeight.SemiBold else null,
        color = if (isHeader) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .width(160.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

private fun RichBlock.Table.toTsv(): String = buildString {
    append(columns.joinToString("\t") { it.label })
    rows.forEach { row ->
        append('\n')
        append(columns.joinToString("\t") { row.cells[it.key].orEmpty() })
    }
}

private fun compareTableCells(left: String?, right: String?): Int {
    val a = left.orEmpty()
    val b = right.orEmpty()
    val numberA = a.replace(",", "").toDoubleOrNull()
    val numberB = b.replace(",", "").toDoubleOrNull()
    return if (numberA != null && numberB != null) {
        numberA.compareTo(numberB)
    } else {
        a.compareTo(b, ignoreCase = true)
    }
}

@Composable
private fun RichTableCell(
    text: String,
    align: RichBlockAlign,
    isHeader: Boolean,
    cellWidth: Dp,
) {
    Text(
        text = text,
        style = if (isHeader) {
            MaterialTheme.typography.labelMedium
        } else {
            MaterialTheme.typography.bodySmall
        },
        fontWeight = if (isHeader) FontWeight.SemiBold else null,
        color = if (isHeader) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = when (align) {
            RichBlockAlign.LEFT -> TextAlign.Start
            RichBlockAlign.CENTER -> TextAlign.Center
            RichBlockAlign.RIGHT -> TextAlign.End
        },
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .width(cellWidth)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun RichChart(block: RichBlock.Chart) {
    val primary = MaterialTheme.hapi.link
    val danger = MaterialTheme.hapiSemantic.danger
    val neutral = MaterialTheme.hapi.hint
    // 多系列用明度阶梯区分：第一条最深，后续依次变浅；深色主题反向。
    val palette = if (MaterialTheme.hapi.isDark) ChartPaletteDark else ChartPaletteLight
    // 用 | 拼接保存隐藏系列，rememberSaveable 对 Set 不保证可序列化。
    var hiddenRaw by rememberSaveable(block.title) { mutableStateOf("") }
    val hiddenSeries = remember(hiddenRaw) {
        hiddenRaw.split('|').filter { it.isNotEmpty() }.toSet()
    }
    val visibleSeries = block.series.filter { it.key !in hiddenSeries }
    val colors = block.series.mapIndexed { index, series ->
        when (series.tone) {
            RichBlockChartTone.DANGER -> danger
            RichBlockChartTone.NEUTRAL -> neutral
            else -> palette[index % palette.size]
        }
    }
    val gridColor = MaterialTheme.hapi.divider
    val compact = block.compact
    val sliceColors = palette + palette.map { it.copy(alpha = 0.55f) }
    val visibleValues = block.data.flatMap { point ->
        visibleSeries.mapNotNull { series -> point.values[series.key] }
    }
    val values = visibleValues.ifEmpty {
        block.data.flatMap { point -> point.values.values.filterNotNull() }
    }
    val rawMin = values.minOrNull() ?: 0.0
    val rawMax = values.maxOrNull() ?: 0.0
    // 柱状/面积必须从 0 起，否则柱高比例失真；折线/散点按数据区间放大波动细节。
    val zeroBased = block.chartType == RichBlockChartType.BAR ||
        block.chartType == RichBlockChartType.STACKED_BAR ||
        block.chartType == RichBlockChartType.AREA
    val baseMin = if (zeroBased) minOf(0.0, rawMin) else rawMin
    val baseMax = if (zeroBased) maxOf(0.0, rawMax) else rawMax
    val baseSpan = (baseMax - baseMin).takeIf { it > 0.0 } ?: 1.0
    val pad = if (zeroBased) 0.0 else baseSpan * 0.08
    val maxValue = baseMax + pad
    val minValue = baseMin - pad
    val span = (maxValue - minValue).takeIf { it > 0.0 } ?: 1.0
    val description = remember(block) { chartDescription(block) }

    if (block.chartType == RichBlockChartType.HEATMAP) {
        val heatValues = block.data.flatMap { point -> point.values.values.filterNotNull() }
        val heatMax = heatValues.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
        RichCard {
            Text(
                text = block.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(8.dp))
            block.series.forEach { series ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = series.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.hapi.hint,
                        modifier = Modifier.width(64.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    block.data.forEach { point ->
                        val value = point.values[series.key]
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(1.dp)
                                .height(30.dp)
                                .background(
                                    primary.copy(alpha = if (value == null) 0.04f else (0.08f + 0.82f * (value / heatMax).coerceIn(0.0, 1.0)).toFloat()),
                                    RoundedCornerShape(4.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = value?.let(::formatChartValue) ?: "—",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (value != null && value / heatMax > 0.55) Color.White else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 64.dp)) {
                block.data.forEach { point ->
                    Text(
                        text = point.x,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.hapi.hint,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        return
    }

    RichCard {
        Text(
            text = block.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(10.dp))
        val chartHeight = if (compact) 64.dp else 168.dp
        val showAxis = block.chartType != RichBlockChartType.PIE &&
            block.chartType != RichBlockChartType.DONUT &&
            block.chartType != RichBlockChartType.GAUGE
        Row(Modifier.fillMaxWidth().height(chartHeight)) {
            if (showAxis) {
                Column(
                    modifier = Modifier
                        .width(46.dp)
                        .fillMaxHeight()
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    repeat(4) { index ->
                        Text(
                            text = formatChartValue(maxValue - span * index / 3.0),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.hapi.hint,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                            // 刻度是公用信息，数值已在每个柱子的播报里。
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
            Canvas(
                modifier = Modifier.fillMaxSize(),
            ) {
            val left = 4.dp.toPx()
            val right = 4.dp.toPx()
            val top = 8.dp.toPx()
            val bottom = 8.dp.toPx()
            val plotWidth = (size.width - left - right).coerceAtLeast(1f)
            val plotHeight = (size.height - top - bottom).coerceAtLeast(1f)
            fun yFor(value: Double): Float =
                top + ((maxValue - value) / span * plotHeight).toFloat()

            repeat(4) { index ->
                if (block.chartType != RichBlockChartType.PIE &&
                    block.chartType != RichBlockChartType.DONUT
                ) {
                    val y = top + plotHeight * index / 3f
                    drawLine(
                        color = gridColor.copy(alpha = 0.55f),
                        start = Offset(left, y),
                        end = Offset(left + plotWidth, y),
                        strokeWidth = 1f,
                    )
                }
            }

            val zeroY = yFor(0.0).coerceIn(top, top + plotHeight)
            if (block.chartType != RichBlockChartType.PIE &&
                block.chartType != RichBlockChartType.DONUT &&
                minValue <= 0.0 && maxValue >= 0.0
            ) {
                drawLine(
                    color = gridColor,
                    start = Offset(left, zeroY),
                    end = Offset(left + plotWidth, zeroY),
                    strokeWidth = 1.5f,
                )
            }

            val groupWidth = plotWidth / block.data.size
            block.annotations.forEach { annotation ->
                val index = block.data.indexOfFirst { it.x == annotation.x }
                if (index >= 0) {
                    val x = left + groupWidth * (index + 0.5f)
                    drawLine(
                        color = danger.copy(alpha = 0.55f),
                        start = Offset(x, top),
                        end = Offset(x, top + plotHeight),
                        strokeWidth = 1.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
                    )
                }
            }
            when (block.chartType) {
                RichBlockChartType.BAR -> {
                    val barWidth = (groupWidth * 0.68f / block.series.size).coerceAtLeast(2f)
                    val totalWidth = barWidth * block.series.size
                    block.data.forEachIndexed { index, point ->
                        val center = left + groupWidth * (index + 0.5f)
                        val start = center - totalWidth / 2f
                        block.series.forEachIndexed { seriesIndex, series ->
                            if (series.key in hiddenSeries) return@forEachIndexed
                            val value = point.values[series.key] ?: return@forEachIndexed
                            val y = yFor(value)
                            drawRect(
                                color = colors[seriesIndex],
                                topLeft = Offset(start + seriesIndex * barWidth, minOf(y, zeroY)),
                                size = Size(
                                    width = (barWidth * 0.82f).coerceAtLeast(1f),
                                    height = abs(zeroY - y).coerceAtLeast(1f),
                                ),
                            )
                        }
                    }
                }

                RichBlockChartType.GAUGE -> {
                    val value = block.data.firstOrNull()?.values?.values?.firstOrNull { it != null } ?: 0.0
                    val gaugeMin = block.min ?: 0.0
                    val gaugeMax = block.max ?: 100.0
                    val gaugeRange = (gaugeMax - gaugeMin).takeIf { it != 0.0 } ?: 1.0
                    val fraction = ((value - gaugeMin) / gaugeRange).coerceIn(0.0, 1.0)
                    val radius = minOf(size.width, size.height) * 0.38f
                    val center = Offset(size.width / 2f, size.height * 0.55f)
                    drawArc(
                        color = gridColor,
                        startAngle = 135f,
                        sweepAngle = 270f,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = 18.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = primary,
                        startAngle = 135f,
                        sweepAngle = (270f * fraction).toFloat(),
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = 18.dp.toPx(), cap = StrokeCap.Round),
                    )
                }

                RichBlockChartType.SCATTER -> {
                    val xs = block.data.mapNotNull { it.x.toDoubleOrNull() }
                    val minX = xs.minOrNull() ?: 0.0
                    val maxX = xs.maxOrNull() ?: 1.0
                    val xSpan = (maxX - minX).takeIf { it > 0.0 } ?: 1.0
                    block.series.forEachIndexed { seriesIndex, series ->
                        if (series.key in hiddenSeries) return@forEachIndexed
                        block.data.forEach { point ->
                            val xValue = point.x.toDoubleOrNull() ?: return@forEach
                            val yValue = point.values[series.key] ?: return@forEach
                            val px = left + ((xValue - minX) / xSpan * plotWidth).toFloat()
                            val py = yFor(yValue)
                            drawCircle(
                                color = colors[seriesIndex],
                                radius = 5.dp.toPx(),
                                center = Offset(px, py),
                            )
                        }
                    }
                }

                RichBlockChartType.HEATMAP -> Unit

                RichBlockChartType.PIE,
                RichBlockChartType.DONUT -> {
                    val series = block.series.firstOrNull()
                    val total = block.data.sumOf { point -> point.values[series?.key] ?: 0.0 }
                    val radius = minOf(size.width, size.height) * 0.42f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    var startAngle = -90f
                    if (total <= 0.0) {
                        drawCircle(
                            color = gridColor,
                            radius = radius,
                            center = center,
                            style = Stroke(width = radius * 0.45f),
                        )
                    } else {
                        block.data.forEachIndexed { index, point ->
                            val value = point.values[series?.key] ?: 0.0
                            if (value <= 0.0) return@forEachIndexed
                            val sweep = (value / total * 360.0).toFloat()
                            val arcColor = sliceColors[index % sliceColors.size]
                            if (block.chartType == RichBlockChartType.PIE) {
                                drawArc(
                                    color = arcColor,
                                    startAngle = startAngle,
                                    sweepAngle = sweep,
                                    useCenter = true,
                                    topLeft = Offset(center.x - radius, center.y - radius),
                                    size = Size(radius * 2f, radius * 2f),
                                )
                            } else {
                                drawArc(
                                    color = arcColor,
                                    startAngle = startAngle,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    topLeft = Offset(center.x - radius, center.y - radius),
                                    size = Size(radius * 2f, radius * 2f),
                                    style = Stroke(width = radius * 0.45f),
                                )
                            }
                            startAngle += sweep
                        }
                    }
                }

                RichBlockChartType.STACKED_BAR -> {
                    val barWidth = (groupWidth * 0.56f).coerceAtLeast(2f)
                    block.data.forEachIndexed { index, point ->
                        val start = left + groupWidth * (index + 0.5f) - barWidth / 2f
                        var cursor = 0.0
                        block.series.forEachIndexed { seriesIndex, series ->
                            if (series.key in hiddenSeries) return@forEachIndexed
                            val value = point.values[series.key] ?: return@forEachIndexed
                            if (value <= 0.0) return@forEachIndexed
                            val from = yFor(cursor)
                            cursor += value
                            val to = yFor(cursor)
                            drawRect(
                                color = colors[seriesIndex],
                                topLeft = Offset(start, minOf(from, to)),
                                size = Size(barWidth, abs(to - from).coerceAtLeast(1f)),
                            )
                        }
                    }
                }

                RichBlockChartType.AREA -> {
                    block.series.forEachIndexed { seriesIndex, series ->
                        if (series.key in hiddenSeries) return@forEachIndexed
                        val points = block.data.mapIndexedNotNull { index, point ->
                            val value = point.values[series.key] ?: return@mapIndexedNotNull null
                            Offset(left + groupWidth * (index + 0.5f), yFor(value))
                        }
                        if (points.isNotEmpty()) {
                            val fill = Path().apply {
                                moveTo(points.first().x, zeroY)
                                points.forEach { lineTo(it.x, it.y) }
                                lineTo(points.last().x, zeroY)
                                close()
                            }
                            drawPath(fill, colors[seriesIndex].copy(alpha = 0.16f))
                            val line = Path().apply {
                                moveTo(points.first().x, points.first().y)
                                points.drop(1).forEach { lineTo(it.x, it.y) }
                            }
                            drawPath(
                                path = line,
                                color = colors[seriesIndex],
                                style = Stroke(width = (if (seriesIndex == 0) 2.5.dp else 2.dp).toPx(), cap = StrokeCap.Round),
                            )
                            points.forEach { point ->
                                drawCircle(
                                    color = colors[seriesIndex],
                                    radius = 3.dp.toPx(),
                                    center = point,
                                )
                            }
                        }
                    }
                }

                RichBlockChartType.LINE -> {
                    block.series.forEachIndexed { seriesIndex, series ->
                        if (series.key in hiddenSeries) return@forEachIndexed
                        val path = Path()
                        var started = false
                        block.data.forEachIndexed { index, point ->
                            val value = point.values[series.key] ?: return@forEachIndexed
                            val x = left + groupWidth * (index + 0.5f)
                            val y = yFor(value)
                            if (started) path.lineTo(x, y) else {
                                path.moveTo(x, y)
                                started = true
                            }
                        }
                        if (started) {
                            drawPath(
                                path = path,
                                color = colors[seriesIndex],
                                style = Stroke(width = (if (seriesIndex == 0) 2.5.dp else 2.dp).toPx(), cap = StrokeCap.Round),
                            )
                        }
                        block.data.forEachIndexed { index, point ->
                            val value = point.values[series.key] ?: return@forEachIndexed
                            drawCircle(
                                color = colors[seriesIndex],
                                radius = 3.dp.toPx(),
                                center = Offset(left + groupWidth * (index + 0.5f), yFor(value)),
                            )
                        }
                    }
                }
            }
            }
            // 每个柱子一个焦点：读「横坐标，系列，数值」；坐标轴和图例不重复播报。
            Row(Modifier.fillMaxSize()) {
                block.data.forEach { point ->
                    Row(Modifier.weight(1f).fillMaxHeight()) {
                        block.series.forEach { series ->
                            if (series.key in hiddenSeries) return@forEach
                            val value = point.values[series.key]
                            val label = buildString {
                                append(point.x)
                                if (block.series.size > 1) append("，").append(series.label)
                                value?.let {
                                    append("，").append(formatChartValue(it)).append(block.unit.orEmpty())
                                }
                            }
                            Box(
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clearAndSetSemantics { contentDescription = label },
                            )
                        }
                    }
                }
            }
            }
        }
        if (!compact) {
            if (block.chartType == RichBlockChartType.GAUGE) {
                val value = block.data.firstOrNull()?.values?.values?.firstOrNull { it != null }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = buildString {
                            value?.let { append(formatChartValue(it)) }
                            block.unit?.let { append(it) }
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    block.series.firstOrNull()?.label?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.hapi.hint,
                        )
                    }
                }
            } else if (block.chartType == RichBlockChartType.PIE ||
                block.chartType == RichBlockChartType.DONUT
            ) {
                val series = block.series.firstOrNull()
                val total = block.data.sumOf { point -> point.values[series?.key] ?: 0.0 }
                Spacer(Modifier.height(8.dp))
                block.data.forEachIndexed { index, point ->
                    val value = point.values[series?.key] ?: 0.0
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .background(sliceColors[index % sliceColors.size], CircleShape),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = point.x,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = buildString {
                                append(formatChartValue(value))
                                block.unit?.let { append(it) }
                                if (total > 0.0) append(" · ").append("%.1f".format(value / total * 100)).append('%')
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.hapi.hint,
                        )
                    }
                }
            } else {
                // 点太多时逐点标会全部被截成「12-…」。最多保留 4 个标签，
                // 按等距抽首、中、尾，让每个标签有足够宽度显示完整时间。
                val labelStep = if (block.data.size <= 4) {
                    1
                } else {
                    ((block.data.size - 1) / 3.0).let { Math.ceil(it).toInt() }.coerceAtLeast(1)
                }
                Row(Modifier.fillMaxWidth()) {
                    block.data.forEachIndexed { index, point ->
                        if (index % labelStep == 0 || index == block.data.lastIndex) {
                            Text(
                                text = point.x,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.hapi.hint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                // 横坐标已并入每个柱子的播报，避免再念一遍。
                                modifier = Modifier.weight(1f).clearAndSetSemantics {},
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    block.series.forEachIndexed { index, series ->
                        val visible = series.key !in hiddenSeries
                        val multi = block.series.size > 1
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(enabled = multi, role = Role.Button) {
                                    if (!multi) return@clickable
                                    hiddenRaw = if (visible) {
                                        // 至少保留一条可见曲线，避免出现空图。
                                        if (block.series.size - hiddenSeries.size <= 1) hiddenRaw
                                        else (hiddenSeries + series.key).joinToString("|")
                                    } else {
                                        (hiddenSeries - series.key).joinToString("|")
                                    }
                                }
                                .semantics {
                                    contentDescription = if (multi) {
                                        "${series.label}，${if (visible) "已显示" else "已隐藏"}，双击切换"
                                    } else {
                                        series.label
                                    }
                                },
                        ) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .background(
                                        colors[index].copy(alpha = if (visible) 1f else 0.35f),
                                        CircleShape,
                                    ),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = series.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (visible) {
                                    MaterialTheme.hapi.hint
                                } else {
                                    MaterialTheme.hapi.hint.copy(alpha = 0.4f)
                                },
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                        }
                    }
                }
                block.unit?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.rich_chart_unit, it),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.hapi.hint,
                    )
                }
            }
        }
        if (block.annotations.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.hapi.divider)
            block.annotations.forEach { annotation ->
                Text(
                    text = "${annotation.x} · ${annotation.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
    }
}

private fun chartDescription(block: RichBlock.Chart): String = buildString {
    append(block.title)
    block.data.forEach { point ->
        append("；").append(point.x)
        block.series.forEach { series ->
            point.values[series.key]?.let { value ->
                append(' ').append(series.label).append(' ')
                append(if (value % 1.0 == 0.0) value.toLong().toString() else "%.1f".format(value))
                block.unit?.let { append(it) }
            }
        }
    }
}

@Composable
private fun RichMetrics(block: RichBlock.Metrics) {
    RichCard {
        block.title?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .semantics { heading() },
            )
        }
        // 1 个和 3 个都做成通栏居中；3 个纵排、行间加分隔线；
        // 5 个用 2+2+1，末行通栏；其余按两列排。
        val stacked = block.items.size == 1 || block.items.size == 3
        val columns = if (stacked) 1 else 2
        val fullWidthLastRow = block.items.size == 5
        block.items.chunked(columns).forEachIndexed { rowIndex, row ->
            if (rowIndex > 0) {
                if (stacked) {
                    HorizontalDivider(
                        color = MaterialTheme.hapi.hint.copy(alpha = 0.30f),
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                } else {
                    Spacer(Modifier.height(12.dp))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                row.forEach { item ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = if (stacked) Alignment.CenterHorizontally else Alignment.Start,
                    ) {
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.hapi.hint,
                            textAlign = if (stacked) TextAlign.Center else null,
                        )
                        Text(
                            text = item.value,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = if (stacked) TextAlign.Center else null,
                        )
                        item.delta?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.labelSmall,
                                color = item.tone?.let { tone -> directionColor(tone) } ?: MaterialTheme.hapi.hint,
                                maxLines = 1,
                                textAlign = if (stacked) TextAlign.Center else null,
                            )
                        }
                        item.spark?.let { spark ->
                            MetricSparkline(
                                values = spark,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(28.dp)
                                    .padding(top = 2.dp),
                            )
                        }
                    }
                }
                if (!stacked && row.size == 1 && !fullWidthLastRow) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MetricSparkline(values: List<Double>, modifier: Modifier = Modifier) {
    val color = MaterialTheme.hapi.link
    val description = remember(values) {
        "趋势 " + values.joinToString(" → ") { formatChartValue(it) }
    }
    Canvas(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
    ) {
        if (values.size < 2) return@Canvas
        val min = values.minOrNull() ?: 0.0
        val max = values.maxOrNull() ?: 1.0
        val span = (max - min).takeIf { it > 0.0 } ?: 1.0
        val path = Path()
        values.forEachIndexed { index, value ->
            val x = size.width * index / (values.size - 1)
            val y = (size.height - ((value - min) / span * size.height)).toFloat()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun RichProgress(block: RichBlock.Progress) {
    RichCard {
        block.title?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .semantics { heading() },
            )
        }
        block.percent?.let { percent ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = block.label ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${formatPercent(percent)}%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.hapi.progress,
                )
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { (percent / 100.0).toFloat() },
                color = MaterialTheme.hapi.progress,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
            )
        }
        block.detail?.let {
            Spacer(Modifier.height(6.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapi.hint,
            )
        }
        if (block.steps.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            block.steps.forEach { step ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        // 一步一个焦点，读屏念「已完成：解析」，不再拆成符号和文字两次。
                        .clearAndSetSemantics {
                            contentDescription = "${progressStatusText(step.status)}：${step.label}"
                        },
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = progressGlyph(step.status),
                        style = MaterialTheme.typography.bodySmall,
                        color = progressColor(step.status),
                        modifier = Modifier.width(24.dp),
                    )
                    Text(
                        text = step.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (step.status == RichBlockProgressStatus.PENDING) {
                            MaterialTheme.hapi.hint
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RichTimeline(block: RichBlock.Timeline) {
    RichCard {
        block.title?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .semantics { heading() },
            )
        }
        block.items.forEachIndexed { index, item ->
            if (index > 0) Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = item.time.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                    modifier = Modifier.width(56.dp),
                )
                Box(
                    modifier = Modifier
                        .padding(top = 5.dp)
                        .size(8.dp)
                        .background(
                            item.tone?.let { tone -> directionColor(tone) } ?: MaterialTheme.hapi.hint,
                            CircleShape,
                        ),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    item.body?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RichRanking(block: RichBlock.Ranking) {
    RichCard {
        block.title?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .semantics { heading() },
            )
        }
        block.items.forEachIndexed { index, item ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.hapi.divider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${index + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.hapi.hint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(24.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    item.delta?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = item.tone?.let { tone -> directionColor(tone) } ?: MaterialTheme.hapi.hint,
                        )
                    }
                }
                Text(
                    text = item.value + block.unit.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = item.tone?.let { tone -> directionColor(tone) } ?: MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun RichCitations(block: RichBlock.Citations) {
    val uriHandler = LocalUriHandler.current
    RichCard {
        block.title?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .semantics { heading() },
            )
        }
        block.items.forEachIndexed { index, item ->
            if (index > 0) Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = "[${index + 1}]",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                    modifier = Modifier.width(28.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.url != null) {
                            MaterialTheme.hapi.link
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = if (item.url != null) {
                            Modifier.clickable(role = Role.Button) { uriHandler.openUri(item.url) }
                        } else {
                            Modifier
                        },
                    )
                    item.snippet?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RichQr(block: RichBlock.Qr) {
    val bitmap = remember(block.text) {
        runCatching {
            BarcodeEncoder().encodeBitmap(block.text, BarcodeFormat.QR_CODE, 240, 240)
        }.getOrNull()
    }
    RichCard {
        block.title?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .semantics { heading() },
            )
        }
        if (bitmap == null) {
            Text(
                text = block.text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.hapi.hint,
            )
        } else {
            androidx.compose.foundation.Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = block.label ?: block.text,
                modifier = Modifier
                    .size(200.dp)
                    .align(Alignment.CenterHorizontally),
            )
        }
        block.label?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun RichLink(block: RichBlock.Link) {
    val uriHandler = LocalUriHandler.current
    RichCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { uriHandler.openUri(block.url) },
        ) {
            block.site?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                )
            }
            Text(
                text = block.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.hapi.link,
                modifier = Modifier.padding(top = 2.dp),
            )
            block.description?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Text(
                text = block.url,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapi.hint,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun RichSource(block: RichBlock.Source) {
    val uriHandler = LocalUriHandler.current
    RichCard {
        block.title?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier.semantics { heading() },
            )
        }
        Text(
            text = block.text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (block.url != null) {
                        Modifier.clickable(role = Role.Button) { uriHandler.openUri(block.url) }
                    } else {
                        Modifier
                    },
                ),
        )
    }
}

@Composable
private fun RichFootnotes(block: RichBlock.Footnotes) {
    val uriHandler = LocalUriHandler.current
    RichCard {
        block.title?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .semantics { heading() },
            )
        }
        block.items.forEachIndexed { index, item ->
            Row(Modifier.padding(vertical = 2.dp)) {
                Text(
                    text = "[${index + 1}]",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                    modifier = Modifier.width(28.dp),
                )
                Text(
                    text = item.text,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = if (item.url != null) {
                        Modifier.clickable(role = Role.Button) { uriHandler.openUri(item.url) }
                    } else {
                        Modifier
                    },
                )
            }
        }
    }
}

@Composable
private fun RichGallery(block: RichBlock.Gallery) {
    val media = LocalChatMedia.current
    val loader = media.markdownImageLoader
    var viewerOpen by remember { mutableStateOf(false) }
    var startIndex by remember { mutableStateOf(0) }
    RichCard {
        block.title?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .semantics { heading() },
            )
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            block.items.forEachIndexed { index, item ->
                Column(
                    Modifier
                        .width(160.dp)
                        .semantics(mergeDescendants = true) {},
                ) {
                    if (loader == null) {
                        Text(
                            text = item.alt ?: item.caption ?: "image",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.hapi.hint,
                        )
                    } else {
                        SubcomposeAsyncImage(
                            model = item.url,
                            contentDescription = item.alt ?: item.caption,
                            imageLoader = loader,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                                .clip(RoundedCornerShape(MaterialTheme.radii.block))
                                .clickable(role = Role.Button) {
                                    startIndex = index
                                    viewerOpen = true
                                },
                            loading = { ImageLoadingPlaceholder(height = 100.dp) },
                            error = { ImageLoadFailedPlaceholder(height = 100.dp) },
                        )
                    }
                    item.caption?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.hapi.hint,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
    if (viewerOpen && loader != null) {
        val entries = block.items.mapIndexed { index, item ->
            ChatImageEntry(imageId = "${block.title.orEmpty()}:$index", fileName = item.alt ?: "image")
        }
        ImageGalleryDialog(
            entries = entries,
            startIndex = startIndex,
            imageLoader = loader,
            modelOf = { entry ->
                val index = entry.imageId.substringAfterLast(':').toIntOrNull() ?: 0
                block.items.getOrNull(index)?.url
            },
            onDismiss = { viewerOpen = false },
        )
    }
}

@Composable
private fun RichTags(block: RichBlock.Tags) {
    RichCard {
        block.title?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .semantics { heading() },
            )
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            block.items.forEach { item ->
                val color = item.tone?.let { tone -> directionColor(tone) } ?: MaterialTheme.hapi.hint
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = color,
                    modifier = Modifier
                        .border(0.5.dp, color.copy(alpha = 0.55f), RoundedCornerShape(50))
                        .background(color.copy(alpha = 0.08f), RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun RichDetails(block: RichBlock.Details) {
    var expanded by rememberSaveable(block.title) { mutableStateOf(false) }
    RichCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = block.title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            Text(
                text = stringResource(if (expanded) R.string.rich_details_collapse else R.string.rich_details_expand),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapi.hint,
            )
        }
        if (expanded) {
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.hapi.divider)
            Spacer(Modifier.height(6.dp))
            Text(
                text = block.body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RichComparison(block: RichBlock.Comparison) {
    RichCard {
        block.title?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .semantics { heading() },
            )
        }
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1.1f))
            block.columns.forEach { column ->
                Text(
                    text = column,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 4.dp),
                )
            }
        }
        block.rows.forEach { row ->
            HorizontalDivider(color = MaterialTheme.hapi.divider)
            Row(Modifier.fillMaxWidth()) {
                Text(
                    text = row.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                    modifier = Modifier
                        .weight(1.1f)
                        .padding(vertical = 6.dp),
                )
                row.values.forEach { value ->
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 6.dp),
                    )
                }
            }
        }
    }
}

private fun formatPercent(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else "%.1f".format(value)

private fun formatChartValue(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else "%.1f".format(value)

private fun progressGlyph(status: RichBlockProgressStatus): String = when (status) {
    RichBlockProgressStatus.DONE -> "✓"
    RichBlockProgressStatus.ACTIVE -> "◐"
    RichBlockProgressStatus.ERROR -> "!"
    RichBlockProgressStatus.PENDING -> "○"
}

private fun progressStatusText(status: RichBlockProgressStatus): String = when (status) {
    RichBlockProgressStatus.DONE -> "已完成"
    RichBlockProgressStatus.ACTIVE -> "进行中"
    RichBlockProgressStatus.ERROR -> "失败"
    RichBlockProgressStatus.PENDING -> "未开始"
}

@Composable
private fun progressColor(status: RichBlockProgressStatus): Color = when (status) {
    RichBlockProgressStatus.DONE -> MaterialTheme.hapiSemantic.success
    RichBlockProgressStatus.ACTIVE -> MaterialTheme.colorScheme.primary
    RichBlockProgressStatus.ERROR -> MaterialTheme.hapiSemantic.danger
    RichBlockProgressStatus.PENDING -> MaterialTheme.hapi.hint
}

@Composable
private fun RichCallout(block: RichBlock.Callout) {
    val toneColor = richToneColor(block.tone)
    RichCard(border = BorderStroke(0.5.dp, toneColor.copy(alpha = 0.55f))) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RichToneTag(block.tone)
            block.title?.let {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.titleSmall,
                    color = toneColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = block.body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun RichActions(block: RichBlock.Actions, onAction: ((String) -> Unit)?) {
    RichCard {
        block.title?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .semantics { heading() },
            )
        }
        block.actions.forEachIndexed { index, action ->
            if (index > 0) Spacer(Modifier.height(8.dp))
            RichActionButton(action = action, onAction = onAction)
        }
    }
}

@Composable
private fun RichArtifact(block: RichBlock.Artifact, onOpen: ((String) -> Unit)?) {
    RichCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) {},
            ) {
                Text(
                    text = block.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() },
                )
                block.summary?.let {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${block.kind.name.lowercase()} · ${block.path}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
            }
            Text(
                text = stringResource(R.string.rich_artifact_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        if (onOpen != null) {
            Spacer(Modifier.height(10.dp))
            HapiSecondaryButton(
                text = stringResource(R.string.rich_artifact_open),
                onClick = { onOpen(block.path) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun RichActionButton(action: RichBlockAction, onAction: ((String) -> Unit)?) {
    val enabled = onAction != null
    val onClick: () -> Unit = {
        if (onAction != null) onAction(action.message)
    }
    when (action.style) {
        RichBlockActionStyle.PRIMARY -> HapiPrimaryButton(
            text = action.label,
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )

        RichBlockActionStyle.DANGER -> HapiSecondaryButton(
            text = action.label,
            onClick = onClick,
            enabled = enabled,
            contentColor = MaterialTheme.hapiSemantic.danger,
            modifier = Modifier.fillMaxWidth(),
        )

        RichBlockActionStyle.DEFAULT -> HapiSecondaryButton(
            text = action.label,
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun RichToneTag(tone: RichBlockTone) {
    val color = richToneColor(tone)
    Text(
        text = stringResource(richToneLabelRes(tone)),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        modifier = Modifier
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .border(0.5.dp, color.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp),
    )
}

@Composable
private fun RichCard(
    mergeSemantics: Boolean = false,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val display = LocalChatDisplay.current
    val readingMode = display.readingMode
    val floating = readingMode && display.readingRichBlocksFloating
    val shape = RoundedCornerShape(MaterialTheme.radii.card)
    val effectiveBorder = border ?: when {
        floating -> BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        // 阅读模式：用浅底色把块和正文分开，边框收细，不抢正文。
        readingMode -> BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
        else -> BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline)
    }
    PlainSurface(
        color = when {
            floating -> MaterialTheme.colorScheme.surfaceContainerHigh
            readingMode -> MaterialTheme.colorScheme.surfaceContainerLow
            else -> MaterialTheme.colorScheme.surfaceContainerLowest
        },
        border = effectiveBorder,
        shape = shape,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (floating) Modifier.shadow(2.dp, shape, clip = false) else Modifier),
    ) {
        Column(
            modifier = Modifier
                .padding(14.dp)
                .then(
                    if (mergeSemantics) Modifier.semantics(mergeDescendants = true) {} else Modifier,
                ),
            content = content,
        )
    }
}

@Composable
private fun directionColor(tone: RichBlockTone): Color = when (tone) {
    RichBlockTone.POSITIVE,
    RichBlockTone.SUCCESS,
    RichBlockTone.INFO,
    -> MaterialTheme.hapi.link
    RichBlockTone.NEGATIVE,
    RichBlockTone.DANGER,
    -> MaterialTheme.hapiSemantic.danger
    RichBlockTone.WARNING,
    RichBlockTone.NEUTRAL,
    -> MaterialTheme.hapi.hint
}

@Composable
private fun richToneColor(tone: RichBlockTone): Color = when (tone) {
    RichBlockTone.NEUTRAL,
    RichBlockTone.INFO,
    -> MaterialTheme.colorScheme.onSurfaceVariant
    RichBlockTone.POSITIVE,
    RichBlockTone.SUCCESS,
    -> MaterialTheme.hapiSemantic.success
    RichBlockTone.NEGATIVE,
    RichBlockTone.DANGER,
    -> MaterialTheme.hapiSemantic.danger
    RichBlockTone.WARNING -> MaterialTheme.hapiSemantic.attention
}

private fun richToneLabelRes(tone: RichBlockTone): Int = when (tone) {
    RichBlockTone.NEUTRAL -> R.string.rich_block_tone_neutral
    RichBlockTone.POSITIVE -> R.string.rich_block_tone_positive
    RichBlockTone.NEGATIVE -> R.string.rich_block_tone_negative
    RichBlockTone.INFO -> R.string.rich_block_tone_info
    RichBlockTone.WARNING -> R.string.rich_block_tone_warning
    RichBlockTone.DANGER -> R.string.rich_block_tone_danger
    RichBlockTone.SUCCESS -> R.string.rich_block_tone_success
}
