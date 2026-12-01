package app.hapi.companion.feature.chat.blocks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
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
import app.hapi.companion.ui.markdown.RichBlockTone
import app.hapi.companion.ui.markdown.splitRichBlockMarkdown
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.spacing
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
        is RichBlock.Table -> RichTable(block)
        is RichBlock.Callout -> RichCallout(block)
        is RichBlock.Actions -> RichActions(block, onAction)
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
            block.rows.forEachIndexed { index, row ->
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
    val primary = MaterialTheme.colorScheme.primary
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
    val values = block.data.flatMap { point -> point.values.values.filterNotNull() }
    val maxValue = maxOf(0.0, values.maxOrNull() ?: 0.0)
    val minValue = minOf(0.0, values.minOrNull() ?: 0.0)
    val span = (maxValue - minValue).takeIf { it > 0.0 } ?: 1.0
    val description = remember(block) { chartDescription(block) }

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
                .height(168.dp)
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
                val y = top + plotHeight * index / 3f
                drawLine(
                    color = gridColor.copy(alpha = 0.55f),
                    start = Offset(left, y),
                    end = Offset(left + plotWidth, y),
                    strokeWidth = 1f,
                )
            }

            val zeroY = yFor(0.0).coerceIn(top, top + plotHeight)
            drawLine(
                color = gridColor,
                start = Offset(left, zeroY),
                end = Offset(left + plotWidth, zeroY),
                strokeWidth = 1.5f,
            )

            val groupWidth = plotWidth / block.data.size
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
            Column(Modifier.weight(1f)) {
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
            modifier = Modifier.padding(14.dp),
            content = content,
        )
    }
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
