package app.hapi.companion.feature.chat.blocks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.feature.chat.LocalChatMedia
import app.hapi.companion.feature.files.FilePreviewDialog
import app.hapi.companion.feature.files.SharedFileFetch
import app.hapi.companion.feature.files.autoDownloadAllowed
import app.hapi.companion.feature.files.canPreviewFile
import app.hapi.companion.feature.files.formatFileSize
import app.hapi.companion.feature.files.mimeTypeFor
import app.hapi.companion.feature.files.saveToDownloads
import app.hapi.companion.feature.files.sharedFileDownloadUrl
import app.hapi.companion.ui.components.HapiDownloadIcon
import app.hapi.companion.ui.components.HapiFullscreenOverlay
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
import app.hapi.companion.ui.markdown.RichBlockColumn
import app.hapi.companion.ui.markdown.RichBlockDocumentPart
import app.hapi.companion.ui.markdown.RichBlockProgressStatus
import app.hapi.companion.ui.markdown.RichBlockRow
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
import kotlinx.coroutines.launch

/**
 * 当前 Agent 回合之后的下一条真实用户回复（由转录分组按历史算出）。
 * 非空时一次性 `choice` / `confirm` 卡片按已发送锁定，避免列表回收、切会话或
 * 重进后本地 remember 状态丢失，已经选过的卡片又变回可点。
 */
val LocalRichBlockResolvedMessage = compositionLocalOf<String?> { null }

/** Active hub origin, used to keep shared-file downloads on LAN / Tailscale. */
internal val LocalChatHubUrl = staticCompositionLocalOf<String?> { null }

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
    onDownloadArtifact: (suspend (String, String) -> Boolean)? = null,
    onShareArtifact: (suspend (String, String) -> Boolean)? = null,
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
                    onDownloadArtifact = onDownloadArtifact,
                    onShareArtifact = onShareArtifact,
                )

                is RichBlockDocumentPart.Ui -> OpenUiBlockView(
                    source = part.source,
                    onAction = onAction,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** 图表系列色，按索引取；分组条、图例这些不走 Chart 的组件靠它对齐颜色。 */
@Composable
internal fun richSeriesColor(index: Int): Color {
    val palette = MaterialTheme.hapi.chartSeries
    if (palette.isEmpty()) return MaterialTheme.colorScheme.primary
    return palette[index % palette.size]
}

@Composable
internal fun RichBlockView(
    block: RichBlock,
    onAction: ((String) -> Unit)?,
    onOpenArtifact: ((String) -> Unit)?,
    onDownloadArtifact: (suspend (String, String) -> Boolean)? = null,
    onShareArtifact: (suspend (String, String) -> Boolean)? = null,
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
        is RichBlock.Choice -> RichChoice(block, onAction)
        is RichBlock.Confirm -> RichConfirm(block, onAction)
        is RichBlock.Citations -> RichCitations(block)
        is RichBlock.Qr -> RichQr(block)
        is RichBlock.Link -> RichLink(block)
        is RichBlock.File -> RichFileCard(block)
        is RichBlock.Source -> RichSource(block)
        is RichBlock.Footnotes -> RichFootnotes(block)
        is RichBlock.Gallery -> RichGallery(block)
        is RichBlock.Tags -> RichTags(block)
        is RichBlock.Details -> RichDetails(block)
        is RichBlock.Comparison -> RichComparison(block)
        is RichBlock.Chart -> RichChart(block)
        is RichBlock.Artifact -> RichArtifact(block, onOpenArtifact, onDownloadArtifact, onShareArtifact)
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
internal fun RichTable(block: RichBlock.Table, showChrome: Boolean = true) {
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

    BlockFrame(showChrome) {
        if (showChrome) Row(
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
            if (showChrome && block.columns.size > 1) {
                TableActionButtons(
                    onPreview = { previewOpen = true },
                    copyText = remember(block) { block.toTsv() },
                )
                val csv = remember(block, visibleRows) { tableCsv(block.columns, visibleRows) }
                ExportActions(
                    fileName = (block.title?.takeIf { it.isNotBlank() } ?: "表格") + ".csv",
                    mime = "text/csv",
                    downloadLabel = stringResource(R.string.rich_table_download),
                    shareLabel = stringResource(R.string.rich_table_share),
                    produce = { csv.toByteArray(Charsets.UTF_8) },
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
                    app.hapi.companion.ui.components.HapiFilterChip(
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
    HapiFullscreenOverlay(
        onDismissRequest = onDismiss,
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
                        painter = painterResource(R.drawable.ic_close_stroke),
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
internal fun RichChart(block: RichBlock.Chart, showChrome: Boolean = true) {
    val primary = MaterialTheme.hapi.link
    val danger = MaterialTheme.hapiSemantic.danger
    val neutral = MaterialTheme.hapi.hint
    // 用 | 拼接保存隐藏系列，rememberSaveable 对 Set 不保证可序列化。
    var hiddenRaw by rememberSaveable(block.title) { mutableStateOf("") }
    // 点一下柱子或折线看具体数值（2026-12-08）：只读数，不动数据；-1 表示没选。
    var selectedIndex by rememberSaveable(block.title) { mutableIntStateOf(-1) }
    val hiddenSeries = remember(hiddenRaw) {
        hiddenRaw.split('|').filter { it.isNotEmpty() }.toSet()
    }
    val visibleSeries = block.series.filter { it.key !in hiddenSeries }
    val colors = block.series.mapIndexed { index, series ->
        when (series.tone) {
            RichBlockChartTone.DANGER -> danger
            RichBlockChartTone.NEUTRAL -> neutral
            else -> richSeriesColor(index)
        }
    }
    val gridColor = MaterialTheme.hapi.divider
    val compact = block.compact
    val palette = MaterialTheme.hapi.chartSeries.ifEmpty { listOf(MaterialTheme.colorScheme.primary) }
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

    // 图表导出（2026-12-07）：绘制时把整张卡片录进 GraphicsLayer，导出时直接取图，
    // 不受卡片是否滚动出屏幕影响。注意必须用 DrawScope.record 的成员形式，
    // 它会临时把外层 DrawScope 的画布切到图层上，drawContent 才画得进图层。
    val captureLayer = rememberGraphicsLayer()
    val captureBackground = MaterialTheme.colorScheme.background
    // 平时正常绘制，只有导出那一两帧才录图层：图层里垫了不透明底色，
    // 常开会把深色底块画到卡片上，所以按需录制。
    var capturing by remember { mutableStateOf(false) }
    val captureModifier = Modifier.drawWithContent {
        if (capturing) {
            captureLayer.record {
                drawRect(captureBackground)
                this@drawWithContent.drawContent()
            }
            drawLayer(captureLayer)
        } else {
            this@drawWithContent.drawContent()
        }
    }
    val chartFileName = remember(block.title) {
        val base = block.title.takeIf { it.isNotBlank() } ?: "图表"
        base.replace(Regex("[/\\\\:*?\"<>|]"), "_") + ".png"
    }
    val chartBytes: suspend () -> ByteArray? = {
        runCatching {
            capturing = true
            // 等两帧：第一帧重绘并把内容录进图层，第二帧保证录制已完成。
            withFrameNanos {}
            withFrameNanos {}
            val bitmap = captureLayer.toImageBitmap().asAndroidBitmap()
            capturing = false
            java.io.ByteArrayOutputStream().use { out ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
        }.also { capturing = false }.getOrNull()
    }
    val chartActions: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.End) {
            ExportActions(
                fileName = chartFileName,
                mime = "image/png",
                downloadLabel = stringResource(R.string.rich_chart_download),
                shareLabel = stringResource(R.string.rich_chart_share),
                produce = chartBytes,
            )
        }
    }

    if (block.chartType == RichBlockChartType.HEATMAP) {
        val heatValues = block.data.flatMap { point -> point.values.values.filterNotNull() }
        val heatMax = heatValues.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
        BlockFrame(showChrome) {
            Box(Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().then(captureModifier)) {
                if (showChrome) Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = block.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 96.dp)
                            .semantics { heading() },
                    )
                }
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
                Box(Modifier.align(Alignment.TopEnd)) { if (showChrome) chartActions() }
            }
        }
        return
    }

    BlockFrame(showChrome) {
        Box(Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().then(captureModifier)) {
            if (showChrome) Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = block.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 96.dp)
                        .semantics { heading() },
                )
            }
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
                                text = formatAxisValue(maxValue - span * index / 3.0, span),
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
                // 读数只对坐标轴型图表有意义；饼图、环图、仪表盘的点位不按 x 排列。
                val selectable = block.data.isNotEmpty() &&
                    block.chartType != RichBlockChartType.PIE &&
                    block.chartType != RichBlockChartType.DONUT &&
                    block.chartType != RichBlockChartType.GAUGE
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (selectable) {
                                Modifier.pointerInput(block.data.size) {
                                    detectTapGestures { offset ->
                                        val leftPx = 4.dp.toPx()
                                        val rightPx = 4.dp.toPx()
                                        val plot = (size.width - leftPx - rightPx).coerceAtLeast(1f)
                                        val step = plot / block.data.size
                                        val index = ((offset.x - leftPx) / step).toInt()
                                            .coerceIn(0, block.data.lastIndex)
                                        selectedIndex = if (selectedIndex == index) -1 else index
                                    }
                                }
                            } else {
                                Modifier
                            },
                        ),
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
                // 选中的那一点：一条竖线，折线图上再给每个可见系列套一个圈。
                if (selectedIndex in block.data.indices) {
                    val x = left + groupWidth * (selectedIndex + 0.5f)
                    drawLine(
                        color = primary.copy(alpha = 0.45f),
                        start = Offset(x, top),
                        end = Offset(x, top + plotHeight),
                        strokeWidth = 1.5f,
                    )
                    if (block.chartType != RichBlockChartType.BAR) {
                        block.series.forEachIndexed { seriesIndex, series ->
                            if (series.key in hiddenSeries) return@forEachIndexed
                            val value = block.data[selectedIndex].values[series.key] ?: return@forEachIndexed
                            val center = Offset(x, yFor(value))
                            drawCircle(color = captureBackground, radius = 5.5.dp.toPx(), center = center)
                            drawCircle(color = colors[seriesIndex], radius = 4.dp.toPx(), center = center)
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
                    // 点选后的读数：放在横轴下面，读屏用 liveRegion 报出来。
                    block.data.getOrNull(selectedIndex)?.let { point ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = buildString {
                                append(point.x)
                                block.series.forEach { series ->
                                    if (series.key in hiddenSeries) return@forEach
                                    val value = point.values[series.key] ?: return@forEach
                                    append(" · ")
                                    if (block.series.size > 1) append(series.label).append(' ')
                                    append(formatChartValue(value)).append(block.unit.orEmpty())
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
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
            Box(Modifier.align(Alignment.TopEnd)) { if (showChrome) chartActions() }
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
            // 720px 编码：屏幕上缩到 200dp 显示，导出时二维码仍够清晰。
            BarcodeEncoder().encodeBitmap(block.text, BarcodeFormat.QR_CODE, 720, 720)
        }.getOrNull()
    }
    val qrFileName = remember(block.title, block.label) {
        val base = block.title?.takeIf { it.isNotBlank() }
            ?: block.label?.takeIf { it.isNotBlank() }
            ?: "二维码"
        base.replace(Regex("[/\\\\:*?\"<>|]"), "_") + ".png"
    }
    RichCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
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
            if (bitmap != null) {
                ExportActions(
                    fileName = qrFileName,
                    mime = "image/png",
                    downloadLabel = stringResource(R.string.rich_qr_download),
                    shareLabel = stringResource(R.string.rich_qr_share),
                    produce = {
                        runCatching {
                            java.io.ByteArrayOutputStream().use { out ->
                                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                                out.toByteArray()
                            }
                        }.getOrNull()
                    },
                )
            }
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

private enum class FileTransfer { IDLE, RUNNING, DONE, FAILED }

/**
 * 文件下载卡片（2026-12-07，2026-12-10 改为本地副本库）。
 *
 * 自动下载开启时，卡片一出现就把文件落到本地副本（仅 Wi-Fi 默认开）；
 * 下载归 SharedFileStore 管，**退出聊天页、自动换线路都不中断**，回来时
 * 进度和结果都还在。整行点按 = 打开；右侧两个图标 = 保存到系统「下载」
 * （从本地副本复制，不再重新下）与分享。
 */
@Composable
private fun RichFileCard(block: RichBlock.File) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = LocalChatSnackbar.current
    val hubUrl = LocalChatHubUrl.current
    val media = LocalChatMedia.current
    val store = media.sharedFiles
    val display = app.hapi.companion.di.LocalChatDisplay.current
    val downloadUrl = remember(block.url, hubUrl) { sharedFileDownloadUrl(block.url, hubUrl) }
    val mime = remember(block.fileName) { mimeTypeFor(block.fileName) }
    val style = fileTypeStyle(block.fileName, mime)
    // 库按**原始能力链接**存：换线路后仍是同一份，重试自动改写 origin。
    var localFile by remember(block.url, store) { mutableStateOf(store?.fileFor(block.url)) }
    var saveState by remember(block.url) { mutableStateOf(FileTransfer.IDLE) }
    var shareState by remember(block.url) { mutableStateOf(FileTransfer.IDLE) }
    var menuOpen by remember(block.url) { mutableStateOf(false) }
    var previewFile by remember(block.url) { mutableStateOf<java.io.File?>(null) }
    val canPreview = remember(block.fileName, mime) { canPreviewFile(block.fileName, mime) }
    val progressFlow = remember(block.url, store) {
        store?.progressFor(block.url) ?: kotlinx.coroutines.flow.MutableStateFlow<Int?>(null)
    }
    val progress: Int? by progressFlow.collectAsState()
    val running = progress != null
    val sizeText = remember(block.size) { formatFileSize(block.size) }
    val meta = listOfNotNull(style.label, sizeText, block.description).joinToString(" · ")
    val failedText = stringResource(R.string.rich_file_download_failed)
    val saveLabel = stringResource(R.string.rich_file_save)

    fun notify(text: String) {
        val host = snackbar
        if (host == null) {
            android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
        } else {
            scope.launch { host.showSnackbar(text) }
        }
    }

    // 自动下载：退页面不取消（任务在库自己的作用域里跑），回来接上同一个任务。
    LaunchedEffect(block.url, store, display.autoDownloadFiles, display.autoDownloadWifiOnly) {
        val library = store ?: return@LaunchedEffect
        if (!display.autoDownloadFiles || localFile != null) return@LaunchedEffect
        if (!autoDownloadAllowed(context, display.autoDownloadWifiOnly)) return@LaunchedEffect
        val file = library.request(block.url, block.fileName, block.size ?: 0L).await()
        if (file != null) localFile = file
    }

    // 进度归零后补一次对账：任务可能在页面不在时已经下完。
    LaunchedEffect(progress, block.url) {
        if (progress == null && localFile == null) {
            localFile = store?.fileFor(block.url)
        }
    }

    /** 确保本地有一份，然后把它交给 [onReady]（可能先下载）。 */
    fun ensureLocal(onReady: (java.io.File?) -> Unit) {
        localFile?.let { onReady(it); return }
        val library = store
        if (library == null) {
            // 预览/测试环境没有库：落一份缓存给预览/分享/打开用。
            scope.launch {
                val file = runCatching {
                    SharedFileFetch.cacheForShare(
                        context,
                        downloadUrl,
                        block.fileName,
                        block.size ?: 0L,
                    ) { _, _ -> }
                }.getOrNull()
                onReady(file)
            }
            return
        }
        scope.launch {
            val file = library.request(block.url, block.fileName, block.size ?: 0L).await()
            if (file != null) localFile = file
            onReady(file)
        }
    }

    fun openFile() {
        ensureLocal { file ->
            if (file != null) {
                SharedFileFetch.openWith(context, file, mime)
            } else {
                notify(failedText)
            }
        }
    }

    fun previewFileInApp() {
        ensureLocal { file ->
            if (file != null) {
                previewFile = file
            } else {
                notify(failedText)
            }
        }
    }

    /** 保存到系统「下载」：从本地副本复制，不重新走网络。 */
    fun saveToSystemDownloads() {
        if (saveState == FileTransfer.RUNNING) return
        saveState = FileTransfer.RUNNING
        ensureLocal { file ->
            if (file == null) {
                saveState = FileTransfer.FAILED
                notify(failedText)
                return@ensureLocal
            }
            scope.launch {
                val ok = runCatching { SharedFileFetch.saveLocalToDownloads(context, file, block.fileName) }
                    .getOrDefault(false)
                saveState = if (ok) FileTransfer.DONE else FileTransfer.FAILED
                notify(
                    if (ok) context.getString(R.string.rich_file_saved_path, block.fileName) else failedText,
                )
            }
        }
    }

    fun startShare() {
        if (shareState == FileTransfer.RUNNING) return
        shareState = FileTransfer.RUNNING
        ensureLocal { file ->
            if (file != null) {
                SharedFileFetch.share(context, file, mime)
                shareState = FileTransfer.IDLE
            } else {
                shareState = FileTransfer.FAILED
                notify(failedText)
            }
        }
    }

    RichCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) {
                    if (canPreview) previewFileInApp() else openFile()
                }
                .heightIn(min = 64.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(style.color, RoundedCornerShape(MaterialTheme.radii.small)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = style.badge,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = block.title ?: block.fileName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            ArtifactIconButton(
                icon = if (saveState == FileTransfer.DONE) Icons.Filled.Check else HapiDownloadIcon,
                description = when {
                    running -> stringResource(R.string.rich_file_downloading)
                    saveState == FileTransfer.DONE -> stringResource(R.string.rich_file_downloaded)
                    saveState == FileTransfer.FAILED -> stringResource(R.string.rich_file_download_failed)
                    else -> saveLabel
                },
                running = running || saveState == FileTransfer.RUNNING,
                tint = when {
                    saveState == FileTransfer.DONE -> MaterialTheme.colorScheme.primary
                    saveState == FileTransfer.FAILED -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                onClick = { saveToSystemDownloads() },
            )
            ArtifactIconButton(
                icon = Icons.Filled.Share,
                description = stringResource(R.string.rich_file_share),
                running = shareState == FileTransfer.RUNNING,
                tint = if (shareState == FileTransfer.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                onClick = { startShare() },
            )
            ArtifactIconButton(
                icon = Icons.Filled.MoreVert,
                description = stringResource(R.string.media_more_actions),
                running = false,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = { menuOpen = true },
            )
        }
        if (running) {
            MediaDownloadProgress(percent = progress)
        }
    }

    if (menuOpen) {
        FileActionsMenu(
            fileName = block.fileName,
            onDismiss = { menuOpen = false },
            onPreview = if (canPreview) {
                {
                    menuOpen = false
                    previewFileInApp()
                }
            } else {
                null
            },
            onOpen = {
                menuOpen = false
                openFile()
            },
            onSave = {
                menuOpen = false
                saveToSystemDownloads()
            },
            onShare = {
                menuOpen = false
                startShare()
            },
        )
    }

    previewFile?.let { file ->
        FilePreviewDialog(
            file = file,
            fileName = block.fileName,
            mime = mime,
            onDismiss = { previewFile = null },
        )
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
        androidx.compose.animation.AnimatedVisibility(
            visible = expanded,
            enter = app.hapi.companion.ui.theme.Motion.bannerEnter,
            exit = app.hapi.companion.ui.theme.Motion.bannerExit,
        ) {
            Column {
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

private fun formatChartValue(value: Double): String = when {
    // 负数零会让刻度出现「-0.0」，先归一。
    abs(value) < 1e-9 -> "0"
    value % 1.0 == 0.0 -> value.toLong().toString()
    else -> "%.1f".format(value)
}

/**
 * 坐标轴刻度按跨度的数量级取整：跨度 83 出 83/56/28/0，跨度 3 才保留一位小数。
 * 上万走「万」、上亿走「亿」，否则 41000000 这种会把轴标签撑出画布。
 * 具体刻度由 [formatChartValue] 的柱值格式管，这里只管轴。
 */
internal fun formatAxisValue(value: Double, span: Double): String {
    val step = (span / 3.0).takeIf { it > 0.0 } ?: 1.0
    val snapped = if (abs(value) < step / 20.0) 0.0 else value
    if (span >= 1e4) {
        if (snapped == 0.0) return "0"
        val (unit, suffix) = if (span >= 1e8) 1e8 to "亿" else 1e4 to "万"
        val scaled = snapped / unit
        val text = if (abs(scaled) >= 100) "%.0f".format(scaled) else "%.1f".format(scaled)
        return text.removeSuffix(".0") + suffix
    }
    val decimals = when {
        step >= 1.0 -> 0
        step >= 0.1 -> 1
        else -> 2
    }
    return "%.${decimals}f".format(snapped)
}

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
        // 一个动作用满宽，两个横排，三个及以上竖排（DESIGN §4.8）。
        val pair = block.actions.size == 2 && block.actions.all { it.label.length <= 12 }
        if (pair) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                block.actions.forEach { action ->
                    RichActionButton(
                        action = action,
                        onAction = onAction,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        } else {
            block.actions.forEachIndexed { index, action ->
                if (index > 0) Spacer(Modifier.height(8.dp))
                RichActionButton(action = action, onAction = onAction)
            }
        }
    }
}

/**
 * 待决定的问题：选项即按钮，点一下就把这句话发回去（2026-12-07）。
 * 发完锁住整块，避免读屏用户重复触发送出两次；「已发送」走 polite 播报。
 */
@Composable
private fun RichChoice(block: RichBlock.Choice, onAction: ((String) -> Unit)?) {
    val resolvedMessage = LocalRichBlockResolvedMessage.current
    var sent by rememberSaveable(block) { mutableStateOf<String?>(null) }
    var draft by rememberSaveable(block) { mutableStateOf("") }
    val sentMessage = sent ?: resolvedMessage
    val canSend = onAction != null && sentMessage == null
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
        Text(
            text = block.question,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { heading() },
        )
        Spacer(Modifier.height(10.dp))
        block.options.forEach { option ->
            val send = {
                if (canSend) {
                    sent = option.message
                    onAction?.invoke(option.message)
                }
            }
            if (option.style == RichBlockActionStyle.PRIMARY) {
                HapiPrimaryButton(
                    text = option.label,
                    onClick = send,
                    enabled = canSend,
                    modifier = Modifier.fillMaxWidth().testTag("rich-choice-option-${option.id}"),
                )
            } else {
                HapiSecondaryButton(
                    text = option.label,
                    onClick = send,
                    enabled = canSend,
                    modifier = Modifier.fillMaxWidth().testTag("rich-choice-option-${option.id}"),
                )
            }
            option.description?.let {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.hapi.hint,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        if (block.freeText) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                enabled = canSend,
                label = {
                    Text(block.freeTextLabel ?: stringResource(R.string.rich_choice_free_text))
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            HapiSecondaryButton(
                text = stringResource(R.string.rich_choice_send),
                onClick = {
                    if (canSend && draft.isNotBlank()) {
                        val message = draft.trim()
                        sent = message
                        onAction?.invoke(message)
                    }
                },
                enabled = canSend && draft.isNotBlank(),
                modifier = Modifier.fillMaxWidth().testTag("rich-choice-send"),
            )
        }
        sentMessage?.let { message ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.rich_choice_sent, message),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rich-choice-sent")
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

/** 危险动作确认：取消在左、先落焦点；确认默认危险色。 */
@Composable
private fun RichConfirm(block: RichBlock.Confirm, onAction: ((String) -> Unit)?) {
    val resolvedMessage = LocalRichBlockResolvedMessage.current
    var sent by rememberSaveable(block) { mutableStateOf<String?>(null) }
    val sentMessage = sent ?: resolvedMessage
    val canSend = onAction != null && sentMessage == null
    val cancelLabel = block.cancelLabel ?: stringResource(R.string.rich_confirm_cancel)
    fun fire(message: String) {
        if (!canSend) return
        sent = message
        onAction?.invoke(message)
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
        Text(
            text = block.question,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { heading() },
        )
        block.detail?.let {
            Spacer(Modifier.height(4.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = if (block.danger) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
        Spacer(Modifier.height(12.dp))
        HapiSecondaryButton(
            text = cancelLabel,
            onClick = { fire(block.cancelMessage ?: cancelLabel) },
            enabled = canSend,
            modifier = Modifier.fillMaxWidth().testTag("rich-confirm-cancel"),
        )
        Spacer(Modifier.height(8.dp))
        val confirm = { fire(block.confirmMessage) }
        if (block.danger) {
            HapiSecondaryButton(
                text = block.confirmLabel,
                onClick = confirm,
                enabled = canSend,
                contentColor = MaterialTheme.colorScheme.error,
                modifier = Modifier.fillMaxWidth().testTag("rich-confirm-confirm"),
            )
        } else {
            HapiPrimaryButton(
                text = block.confirmLabel,
                onClick = confirm,
                enabled = canSend,
                modifier = Modifier.fillMaxWidth().testTag("rich-confirm-confirm"),
            )
        }
        sentMessage?.let { message ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.rich_choice_sent, message),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rich-confirm-sent")
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

private enum class ArtifactTransfer { IDLE, RUNNING, DONE, FAILED }

/**
 * 文本产物卡片（2026-12-07 定稿）：打开报告是唯一主按钮，下载/分享收成两侧
 * 的小图标。图标视觉 22dp、命中区 48dp；下载完成后图标变勾，失败变错误色，
 * 状态直接长在卡片上，不依赖聊天页的 Snackbar。
 */
@Composable
private fun RichArtifact(
    block: RichBlock.Artifact,
    onOpen: ((String) -> Unit)?,
    onDownload: (suspend (String, String) -> Boolean)?,
    onShare: (suspend (String, String) -> Boolean)?,
) {
    val scope = rememberCoroutineScope()
    val fileName = remember(block.path) {
        block.path.substringAfterLast('/').takeIf { it.isNotBlank() } ?: "artifact"
    }
    var download by remember(block.path) { mutableStateOf(ArtifactTransfer.IDLE) }
    var share by remember(block.path) { mutableStateOf(ArtifactTransfer.IDLE) }
    RichCard {
        Row(verticalAlignment = Alignment.Top) {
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
            if (onDownload != null) {
                ArtifactIconButton(
                    icon = when (download) {
                        ArtifactTransfer.DONE -> Icons.Filled.Check
                        else -> HapiDownloadIcon
                    },
                    description = stringResource(
                        when (download) {
                            ArtifactTransfer.IDLE -> R.string.rich_artifact_download
                            ArtifactTransfer.RUNNING -> R.string.rich_artifact_downloading
                            ArtifactTransfer.DONE -> R.string.rich_artifact_downloaded
                            ArtifactTransfer.FAILED -> R.string.rich_artifact_download_failed
                        },
                    ),
                    running = download == ArtifactTransfer.RUNNING,
                    tint = when (download) {
                        ArtifactTransfer.DONE -> MaterialTheme.colorScheme.primary
                        ArtifactTransfer.FAILED -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    onClick = {
                        if (download == ArtifactTransfer.RUNNING) return@ArtifactIconButton
                        if (download == ArtifactTransfer.DONE) return@ArtifactIconButton
                        scope.launch {
                            download = ArtifactTransfer.RUNNING
                            val ok = runCatching { onDownload(block.path, fileName) }
                                .getOrDefault(false)
                            download = if (ok) ArtifactTransfer.DONE else ArtifactTransfer.FAILED
                        }
                    },
                )
            }
            if (onShare != null) {
                ArtifactIconButton(
                    icon = Icons.Filled.Share,
                    description = stringResource(R.string.rich_artifact_share),
                    running = share == ArtifactTransfer.RUNNING,
                    tint = if (share == ArtifactTransfer.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    onClick = {
                        if (share == ArtifactTransfer.RUNNING) return@ArtifactIconButton
                        scope.launch {
                            share = ArtifactTransfer.RUNNING
                            val ok = runCatching { onShare(block.path, fileName) }
                                .getOrDefault(false)
                            share = if (ok) ArtifactTransfer.IDLE else ArtifactTransfer.FAILED
                        }
                    },
                )
            }
        }
        if (onOpen != null) {
            Spacer(Modifier.height(10.dp))
            HapiPrimaryButton(
                text = stringResource(R.string.rich_artifact_open),
                onClick = { onOpen(block.path) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ArtifactIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    running: Boolean,
    tint: Color,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = !running,
        modifier = Modifier.size(48.dp),
    ) {
        if (running) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** 表格 → CSV（RFC4180：逗号/引号/换行转义），导出当前看到的行列。 */
internal fun tableCsv(columns: List<RichBlockColumn>, rows: List<RichBlockRow>): String {
    fun cell(value: String?): String {
        val text = value.orEmpty()
        return if (text.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + text.replace("\"", "\"\"") + "\""
        } else {
            text
        }
    }
    return buildString {
        append(columns.joinToString(",") { cell(it.label) })
        append("\r\n")
        rows.forEach { row ->
            append(columns.joinToString(",") { column -> cell(row.cells[column.key]) })
            append("\r\n")
        }
    }
}

/**
 * 数据产物（表格/图表/二维码）的下载 + 分享：字节在点按时才生成（图表要截屏），
 * 下载进系统下载目录，分享走缓存副本；状态直接长在图标上。
 */
@Composable
private fun ExportActions(
    fileName: String,
    mime: String,
    downloadLabel: String,
    shareLabel: String,
    produce: suspend () -> ByteArray?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var save by remember(fileName) { mutableStateOf(ArtifactTransfer.IDLE) }
    var share by remember(fileName) { mutableStateOf(ArtifactTransfer.IDLE) }

    ArtifactIconButton(
        icon = if (save == ArtifactTransfer.DONE) Icons.Filled.Check else HapiDownloadIcon,
        description = downloadLabel,
        running = save == ArtifactTransfer.RUNNING,
        tint = when (save) {
            ArtifactTransfer.DONE -> MaterialTheme.colorScheme.primary
            ArtifactTransfer.FAILED -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        onClick = {
            if (save == ArtifactTransfer.RUNNING || save == ArtifactTransfer.DONE) return@ArtifactIconButton
            scope.launch {
                save = ArtifactTransfer.RUNNING
                val bytes = runCatching { produce() }.getOrNull()
                val ok = bytes != null && saveToDownloads(context, fileName, mime) { out ->
                    out.write(bytes)
                    true
                }
                save = if (ok) ArtifactTransfer.DONE else ArtifactTransfer.FAILED
            }
        },
    )
    ArtifactIconButton(
        icon = Icons.Filled.Share,
        description = shareLabel,
        running = share == ArtifactTransfer.RUNNING,
        tint = if (share == ArtifactTransfer.FAILED) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        onClick = {
            if (share == ArtifactTransfer.RUNNING) return@ArtifactIconButton
            scope.launch {
                share = ArtifactTransfer.RUNNING
                val bytes = runCatching { produce() }.getOrNull()
                val ok = bytes != null &&
                    runCatching { SharedFileFetch.shareBytes(context, fileName, mime, bytes) }
                        .getOrDefault(false)
                share = if (ok) ArtifactTransfer.IDLE else ArtifactTransfer.FAILED
            }
        },
    )
}

@Composable
private fun RichActionButton(
    action: RichBlockAction,
    onAction: ((String) -> Unit)?,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val enabled = onAction != null
    val onClick: () -> Unit = {
        if (onAction != null) onAction(action.message)
    }
    when (action.style) {
        RichBlockActionStyle.PRIMARY -> HapiPrimaryButton(
            text = action.label,
            onClick = onClick,
            enabled = enabled,
            modifier = modifier,
        )

        RichBlockActionStyle.DANGER -> HapiSecondaryButton(
            text = action.label,
            onClick = onClick,
            enabled = enabled,
            contentColor = MaterialTheme.hapiSemantic.danger,
            modifier = modifier,
        )

        RichBlockActionStyle.DEFAULT -> HapiSecondaryButton(
            text = action.label,
            onClick = onClick,
            enabled = enabled,
            modifier = modifier,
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

/**
 * 卡片外壳 or 裸容器。openui 的 `Panel` 是唯一表面，里面的表格和图表不能再叠一层框，
 * 所以这两个渲染器都要能在无壳模式下工作。
 */
@Composable
private fun BlockFrame(showChrome: Boolean, content: @Composable ColumnScope.() -> Unit) {
    if (showChrome) {
        RichCard { content() }
    } else {
        Column(modifier = Modifier.fillMaxWidth()) { content() }
    }
}

@Composable
internal fun RichCard(
    mergeSemantics: Boolean = false,
    border: BorderStroke? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 2026-12-10：阅读排版是唯一排版——浅底色 + 细边框把块和正文分开，不加阴影。
    val shape = RoundedCornerShape(MaterialTheme.radii.card)
    PlainSurface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = border ?: BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = shape,
        modifier = Modifier
            .fillMaxWidth()
            .then(modifier),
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
internal fun richToneColor(tone: RichBlockTone): Color = when (tone) {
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
