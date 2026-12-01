package app.hapi.companion.feature.chat.blocks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.feature.chat.LocalChatMedia
import app.hapi.companion.ui.components.HapiPrimaryButton
import app.hapi.companion.ui.components.HapiSecondaryButton
import app.hapi.companion.ui.components.PlainSurface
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
import coil.compose.AsyncImage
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

@Composable
private fun RichBlockView(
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
    RichCard(mergeSemantics = true) {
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
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            Row(
                modifier = Modifier
                    .background(MaterialTheme.hapi.tableHeaderBackground)
                    .clearAndSetSemantics {
                        contentDescription = block.columns.joinToString("；") { it.label }
                    },
            ) {
                block.columns.forEach { column ->
                    RichTableCell(
                        text = column.label,
                        align = column.align,
                        isHeader = true,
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
                Row(
                    modifier = Modifier.clearAndSetSemantics {
                        contentDescription = block.columns.joinToString("；") { column ->
                            "${column.label} ${row.cells[column.key].orEmpty()}"
                        }
                    },
                ) {
                    block.columns.forEach { column ->
                        RichTableCell(
                            text = row.cells[column.key].orEmpty(),
                            align = column.align,
                            isHeader = false,
                        )
                    }
                }
            }
        }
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
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .width(112.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun RichChart(block: RichBlock.Chart) {
    val primary = MaterialTheme.hapi.link
    val danger = MaterialTheme.hapiSemantic.danger
    val neutral = MaterialTheme.hapi.hint
    val colors = block.series.map { series ->
        when (series.tone) {
            RichBlockChartTone.PRIMARY -> primary
            RichBlockChartTone.DANGER -> danger
            RichBlockChartTone.NEUTRAL -> neutral
        }
    }
    val gridColor = MaterialTheme.hapi.divider
    val compact = block.compact
    val sliceColors = listOf(
        primary,
        danger,
        neutral,
        primary.copy(alpha = 0.55f),
        danger.copy(alpha = 0.55f),
        neutral.copy(alpha = 0.55f),
    )
    val values = block.data.flatMap { point -> point.values.values.filterNotNull() }
    val maxValue = maxOf(0.0, values.maxOrNull() ?: 0.0)
    val minValue = minOf(0.0, values.minOrNull() ?: 0.0)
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
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 64.dp else 168.dp)
                .clearAndSetSemantics { contentDescription = description },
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
                block.chartType != RichBlockChartType.DONUT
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
                                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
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
                                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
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
                Row(Modifier.fillMaxWidth()) {
                    block.data.forEach { point ->
                        Text(
                            text = point.x,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.hapi.hint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    block.series.forEachIndexed { index, series ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .background(colors[index], CircleShape),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = series.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.hapi.hint,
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
    RichCard(mergeSemantics = true) {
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
        block.items.chunked(2).forEachIndexed { rowIndex, row ->
            if (rowIndex > 0) Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                row.forEach { item ->
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.hapi.hint,
                        )
                        Text(
                            text = item.value,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        item.delta?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.labelSmall,
                                color = item.tone?.let { tone -> directionColor(tone) } ?: MaterialTheme.hapi.hint,
                                maxLines = 1,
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
                if (row.size == 1) Spacer(Modifier.weight(1f))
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
    RichCard(mergeSemantics = true) {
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
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { (percent / 100.0).toFloat() },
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
                        .padding(vertical = 3.dp),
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
    RichCard(mergeSemantics = true) {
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
    RichCard(mergeSemantics = true) {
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
    RichCard(mergeSemantics = true) {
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
    RichCard(mergeSemantics = true) {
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
                        AsyncImage(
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
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .clearAndSetSemantics {
                    contentDescription = block.items.joinToString("，") { it.label }
                },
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
    RichCard(mergeSemantics = true) {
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
    border: BorderStroke = hapiCardBorder(),
    content: @Composable ColumnScope.() -> Unit,
) {
    PlainSurface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = border,
        shape = RoundedCornerShape(MaterialTheme.radii.card),
        modifier = Modifier.fillMaxWidth(),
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
