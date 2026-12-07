package app.hapi.companion.feature.chat.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.components.HapiPrimaryButton
import app.hapi.companion.ui.components.HapiSecondaryButton
import app.hapi.companion.ui.markdown.OpenUiAction
import app.hapi.companion.ui.markdown.OpenUiButtonStyle
import app.hapi.companion.ui.markdown.OpenUiNode
import app.hapi.companion.ui.markdown.OpenUiTextStyle
import app.hapi.companion.ui.markdown.OpenUiValue
import app.hapi.companion.ui.markdown.RichBlock
import app.hapi.companion.ui.markdown.RichBlockChartPoint
import app.hapi.companion.ui.markdown.RichBlockChartSeries
import app.hapi.companion.ui.markdown.RichBlockColumn
import app.hapi.companion.ui.markdown.RichBlockMetricItem
import app.hapi.companion.ui.markdown.RichBlockRow
import app.hapi.companion.ui.markdown.RichBlockTone
import app.hapi.companion.ui.markdown.renderOpenUi
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.radii

/**
 * openui/v0.1 renderer. The tree comes from [renderOpenUi]; local `$state` lives
 * here so a button can flip a view without asking the model again.
 *
 * A node it does not understand draws a labelled placeholder instead of taking
 * the message down, matching the OpenUI degradation contract.
 */
@Composable
internal fun OpenUiBlockView(
    source: String,
    onAction: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val state = remember(source) { mutableStateMapOf<String, OpenUiValue>() }
    var revision by remember(source) { mutableIntStateOf(0) }
    val uriHandler = LocalUriHandler.current
    val evaluation = remember(source, revision) {
        renderOpenUi(source, state.toMap())
    }

    fun apply(action: OpenUiAction) {
        when (action) {
            is OpenUiAction.Send -> onAction?.invoke(action.message)
            is OpenUiAction.Open -> runCatching { uriHandler.openUri(action.url) }
            is OpenUiAction.Set -> {
                state[action.name] = action.value
                revision += 1
            }

            is OpenUiAction.Reset -> {
                action.names.forEach { state.remove(it) }
                revision += 1
            }
        }
    }

    val root = evaluation.root
    when (root) {
        null -> OpenUiFallback(source)
        else -> Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OpenUiNodeView(root, onAction = { apply(it) })
        }
    }
}

@Composable
private fun OpenUiNodeView(
    node: OpenUiNode,
    onAction: (OpenUiAction) -> Unit,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = true,
) {
    when (node) {
        is OpenUiNode.Stack -> Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(node.gap.dp),
        ) {
            node.children.forEach { OpenUiNodeView(it, onAction) }
        }

        is OpenUiNode.Row -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(node.gap.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            node.children.forEachIndexed { index, child ->
                // Buttons share the row instead of each claiming the full width,
                // and only the first one keeps the primary colour.
                val styled = if (child is OpenUiNode.Button && index > 0 &&
                    child.style == OpenUiButtonStyle.PRIMARY
                ) {
                    child.copy(style = OpenUiButtonStyle.SECONDARY)
                } else {
                    child
                }
                val weight = if (styled is OpenUiNode.Button) Modifier.weight(1f) else Modifier
                OpenUiNodeView(styled, onAction, modifier = weight, fillWidth = false)
            }
        }

        is OpenUiNode.Card -> RichCard {
            node.title?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.hapi.hint,
                    modifier = Modifier
                        .padding(bottom = 6.dp)
                        .semantics { heading() },
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                node.children.forEach { OpenUiNodeView(it, onAction) }
            }
        }

        is OpenUiNode.Text -> Text(
            text = node.text,
            style = when (node.style) {
                OpenUiTextStyle.BODY -> MaterialTheme.typography.bodyMedium
                OpenUiTextStyle.LABEL -> MaterialTheme.typography.labelMedium
                OpenUiTextStyle.MONO -> MaterialTheme.typography.bodySmall
            },
            color = node.tone?.let { richToneColor(it) } ?: MaterialTheme.colorScheme.onSurface,
            fontFamily = if (node.style == OpenUiTextStyle.MONO) FontFamily.Monospace else null,
            modifier = Modifier.fillMaxWidth(),
        )

        is OpenUiNode.Heading -> Text(
            text = node.text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { heading() },
        )

        is OpenUiNode.Badge -> OpenUiTag(node.text, node.tone)
        is OpenUiNode.Callout -> OpenUiCallout(node)
        is OpenUiNode.Button -> when (node.style) {
            OpenUiButtonStyle.PRIMARY -> HapiPrimaryButton(
                text = node.label,
                onClick = { node.action?.let(onAction) },
                enabled = node.action != null,
                modifier = if (fillWidth) Modifier.fillMaxWidth() else modifier,
            )

            OpenUiButtonStyle.SECONDARY -> HapiSecondaryButton(
                text = node.label,
                onClick = { node.action?.let(onAction) },
                enabled = node.action != null,
                modifier = if (fillWidth) Modifier.fillMaxWidth() else modifier,
            )
        }

        is OpenUiNode.Table -> RichBlockView(
            block = node.toRichTable(),
            onAction = null,
            onOpenArtifact = null,
        )

        is OpenUiNode.Chart -> RichBlockView(
            block = node.toRichChart(),
            onAction = null,
            onOpenArtifact = null,
        )

        is OpenUiNode.Metric -> RichBlockView(
            block = RichBlock.Metric(
                title = node.label,
                value = node.value,
                delta = node.delta,
                tone = node.tone,
            ),
            onAction = null,
            onOpenArtifact = null,
        )

        is OpenUiNode.Metrics -> RichBlockView(
            block = RichBlock.Metrics(
                title = node.title,
                items = node.items.map { item ->
                    RichBlockMetricItem(
                        label = item.label,
                        value = item.value,
                        delta = item.delta,
                        tone = item.tone,
                        spark = null,
                    )
                },
            ),
            onAction = null,
            onOpenArtifact = null,
        )

        is OpenUiNode.Unsupported -> OpenUiPlaceholder(node.name, node.reason)
    }
}

/** Columns land in declaration order; rows are padded and clipped to match. */
private fun OpenUiNode.Table.toRichTable(): RichBlock.Table {
    val keys = columns.indices.map { "c$it" }
    return RichBlock.Table(
        title = title,
        columns = columns.mapIndexed { index, label -> RichBlockColumn(key = keys[index], label = label) },
        rows = rows.map { row ->
            RichBlockRow(keys.indices.associate { index -> keys[index] to row.getOrElse(index) { "" } })
        },
        sortable = sortable,
        filterable = filterable,
    )
}

private fun OpenUiNode.Chart.toRichChart(): RichBlock.Chart {
    val resolved = series.mapIndexed { index, label ->
        RichBlockChartSeries(key = "s$index", label = label)
    }
    val points = data.mapNotNull { row ->
        val x = row.firstOrNull() ?: return@mapNotNull null
        RichBlockChartPoint(
            x = x,
            values = resolved.indices.associate { index ->
                resolved[index].key to row.getOrNull(index + 1)?.toDoubleOrNull()
            },
        )
    }
    return RichBlock.Chart(
        title = title.orEmpty(),
        chartType = chartType,
        xKey = "x",
        series = resolved,
        data = points,
        unit = unit,
        compact = false,
        min = null,
        max = null,
        annotations = emptyList(),
    )
}

@Composable
private fun OpenUiTag(text: String, tone: RichBlockTone?) {
    val color = tone?.let { richToneColor(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = Modifier
            .border(0.5.dp, color.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
    }
}

@Composable
private fun OpenUiCallout(node: OpenUiNode.Callout) {
    val color = richToneColor(node.tone)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(color.copy(alpha = 0.10f), RoundedCornerShape(MaterialTheme.radii.block))
            .border(0.5.dp, color.copy(alpha = 0.35f), RoundedCornerShape(MaterialTheme.radii.block))
            .padding(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            node.title?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelLarge,
                    color = color,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = node.body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun OpenUiPlaceholder(name: String, reason: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                0.5.dp,
                MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(MaterialTheme.radii.block),
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "暂不支持的组件",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = "$name · $reason",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.hapi.hint,
            fontFamily = FontFamily.Monospace,
        )
    }
}

/** Nothing renderable: keep the raw source visible instead of an empty gap. */
@Composable
private fun OpenUiFallback(source: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                0.5.dp,
                MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(MaterialTheme.radii.block),
            )
            .padding(12.dp),
    ) {
        Column {
            Text(
                text = "界面无法渲染",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = source.take(600),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapi.hint,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}
