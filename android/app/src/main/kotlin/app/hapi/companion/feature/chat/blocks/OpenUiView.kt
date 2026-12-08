package app.hapi.companion.feature.chat.blocks

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hapi.companion.di.LocalSessionLinkOpener
import app.hapi.companion.feature.chat.internalSessionId
import app.hapi.companion.feature.files.SharedFileFetch
import app.hapi.companion.feature.files.saveToDownloads
import app.hapi.companion.ui.components.FullTextCopyIcon
import app.hapi.companion.ui.components.HapiDropdownMenu
import app.hapi.companion.ui.components.HapiPrimaryButton
import app.hapi.companion.ui.components.HapiSecondaryButton
import app.hapi.companion.ui.components.rememberFullTextCopy
import app.hapi.companion.ui.components.rememberHapiMenuAnchor
import app.hapi.companion.ui.markdown.OpenUiAction
import app.hapi.companion.ui.markdown.OpenUiButtonStyle
import app.hapi.companion.ui.markdown.OpenUiNode
import app.hapi.companion.ui.markdown.OpenUiRow
import app.hapi.companion.ui.markdown.OpenUiStatus
import app.hapi.companion.ui.markdown.OpenUiTextStyle
import app.hapi.companion.ui.markdown.OpenUiValue
import app.hapi.companion.ui.markdown.OpenUiSwitchable
import app.hapi.companion.ui.markdown.OpenUiView
import app.hapi.companion.ui.markdown.RichBlock
import app.hapi.companion.ui.markdown.RichBlockChartPoint
import app.hapi.companion.ui.markdown.RichBlockChartSeries
import app.hapi.companion.ui.markdown.RichBlockChartType
import app.hapi.companion.ui.markdown.RichBlockColumn
import app.hapi.companion.ui.markdown.RichBlockRow
import app.hapi.companion.ui.markdown.RichBlockTone
import app.hapi.companion.ui.markdown.openUiCopyText
import app.hapi.companion.ui.markdown.openUiSwitchables
import app.hapi.companion.ui.markdown.openUiViewsFor
import app.hapi.companion.ui.markdown.renderOpenUi
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.radii
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.launch

/** 卡片级动作：整卡导出与纯文本，挂在 `Panel` 的动作条上，数据组件自己不再带工具条。 */
internal data class OpenUiCardActions(
    val copyText: String,
    val fileName: String,
    val produce: suspend () -> ByteArray?,
    /** 导出取图的那两帧为真：动作条先藏起来，导出的图里不留按钮。 */
    val isCapturing: () -> Boolean = { false },
)

private val LocalOpenUiCardActions = compositionLocalOf<OpenUiCardActions?> { null }

/**
 * openui/v0.2 renderer.
 *
 * 一张卡只有一个表面：`Panel` 负责框、标题和动作条，里面的组件全是裸的。
 * 数据组件先按数据形状挑形态（见 [resolveView]），用户点「版式」可以当场换，
 * 换的只是渲染，不重新请求模型。
 */
@Composable
internal fun OpenUiBlockView(
    source: String,
    onAction: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val state = remember(source) { mutableStateMapOf<String, OpenUiValue>() }
    val views = remember(source) { mutableStateMapOf<String, OpenUiView>() }
    var revision by remember(source) { mutableIntStateOf(0) }
    val uriHandler = LocalUriHandler.current
    val openSession = LocalSessionLinkOpener.current
    val evaluation = remember(source, revision) { renderOpenUi(source, state.toMap()) }

    fun apply(action: OpenUiAction) {
        when (action) {
            is OpenUiAction.Send -> onAction?.invoke(action.message)
            is OpenUiAction.Open -> {
                // 会话内链先给应用内导航：卡片上的按钮不该把用户踢出 App 再回来。
                // 其余 http(s)/hapi:// 交给系统，失败不抛。
                val sessionId = openUiSessionId(action.url)
                if (sessionId != null && openSession != null) {
                    openSession.invoke(sessionId)
                } else {
                    runCatching { uriHandler.openUri(action.url) }
                }
            }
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
    if (root == null) {
        OpenUiFallback(source)
        return
    }

    // 导出：绘制时把整张卡录进 GraphicsLayer，导出时直接取图。和 RichChart 同一套手法。
    val captureLayer = rememberGraphicsLayer()
    val captureBackground = MaterialTheme.colorScheme.background
    var capturing by remember(source) { mutableStateOf(false) }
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
    val cardTitle = (root as? OpenUiNode.Panel)?.title?.takeIf { it.isNotBlank() } ?: "卡片"
    val cardActions = remember(source, cardTitle) {
        OpenUiCardActions(
            copyText = openUiCopyText(source),
            fileName = cardTitle.replace(Regex("[/\\\\:*?\"<>|]"), "_") + ".png",
            produce = {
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
            },
            isCapturing = { capturing },
        )
    }
    val switchables = remember(root) { openUiSwitchables(root) }
    val override = { key: String -> views[key] }
    CompositionLocalProvider(LocalOpenUiCardActions provides cardActions) {
        Column(
            modifier = modifier.fillMaxWidth().then(captureModifier),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OpenUiNodeView(
                node = root,
                path = "0",
                onAction = { apply(it) },
                viewOverrides = override,
                onPickView = { key, view ->
                    views[key] = view
                    revision += 1
                },
                switchableViews = switchables.associateBy { it.key },
            )
        }
    }
}

@Composable
private fun OpenUiNodeView(
    node: OpenUiNode,
    path: String,
    onAction: (OpenUiAction) -> Unit,
    viewOverrides: (String) -> OpenUiView?,
    onPickView: (String, OpenUiView) -> Unit,
    switchableViews: Map<String, OpenUiSwitchable>,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = true,
) {
    val child: @Composable (Int, OpenUiNode, Modifier) -> Unit = { index, item, m ->
        OpenUiNodeView(
            node = item,
            path = "$path.$index",
            onAction = onAction,
            viewOverrides = viewOverrides,
            onPickView = onPickView,
            switchableViews = switchableViews,
            modifier = m,
        )
    }

    when (node) {
        is OpenUiNode.Panel -> {
            // 菜单里要给当前生效的版式打勾：没手动选过时应当勾在自动算出来的那个上。
            val activeViews = node.children.mapIndexed { index, item ->
                val childPath = "$path.$index"
                childPath to resolveView(item, viewOverrides(childPath))
            }.toMap()
            PanelSurface(
                title = node.title,
                switchables = switchableViews,
                current = viewOverrides,
                activeViews = activeViews,
                onPickView = onPickView,
            ) {
                node.children.forEachIndexed { index, item -> child(index, item, Modifier) }
            }
        }

        is OpenUiNode.Section -> Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.hapi.divider)
            if (node.title != null) {
                Text(
                    text = node.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.hapi.hint,
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 4.dp)
                        .semantics { heading() },
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                node.children.forEachIndexed { index, item -> child(index, item, Modifier) }
            }
        }

        is OpenUiNode.RowNode -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(node.gap.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            node.children.forEachIndexed { index, item ->
                val styled = if (item is OpenUiNode.Button && index > 0 &&
                    item.style == OpenUiButtonStyle.PRIMARY
                ) {
                    item.copy(style = OpenUiButtonStyle.SECONDARY)
                } else {
                    item
                }
                val weight = if (styled is OpenUiNode.Button) Modifier.weight(1f) else Modifier
                OpenUiNodeView(
                    node = styled,
                    path = "$path.$index",
                    onAction = onAction,
                    viewOverrides = viewOverrides,
                    onPickView = onPickView,
                    switchableViews = switchableViews,
                    modifier = weight,
                    fillWidth = false,
                )
            }
        }

        is OpenUiNode.Text -> Text(
            text = node.text,
            style = when (node.style) {
                // 结论行要和正文拉开一档：同样 14sp 只差字重，手机上一眼分不出来
                // （2026-12-08 真机截图确认）。
                OpenUiTextStyle.LEAD -> MaterialTheme.typography.titleMedium
                OpenUiTextStyle.BODY -> MaterialTheme.typography.bodyMedium
                OpenUiTextStyle.LABEL -> MaterialTheme.typography.labelMedium
                OpenUiTextStyle.MONO -> MaterialTheme.typography.bodySmall
            },
            color = node.tone?.let { richToneColor(it) } ?: MaterialTheme.colorScheme.onSurface,
            fontFamily = if (node.style == OpenUiTextStyle.MONO) FontFamily.Monospace else null,
            fontWeight = if (node.style == OpenUiTextStyle.LEAD) FontWeight.SemiBold else null,
            lineHeight = if (node.style == OpenUiTextStyle.LEAD) 24.sp else TextUnit.Unspecified,
            modifier = Modifier.fillMaxWidth(),
        )

        is OpenUiNode.Badge -> OpenUiTag(node.text, node.tone)

        is OpenUiNode.Note -> NoteBlock(node)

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

        is OpenUiNode.Compare -> DataSection(node.title) {
            when (val view = resolveView(node, viewOverrides(path))) {
                OpenUiView.GROUPED_BAR, OpenUiView.BAR -> CompareBars(node)
                OpenUiView.DELTA -> DeltaRows(node)
                else -> CompareTable(node)
            }
        }

        is OpenUiNode.Trend -> DataSection(node.title) {
            val view = resolveView(node, viewOverrides(path))
            RichChart(
                node.toChart(
                    when (view) {
                        OpenUiView.AREA -> OpenUiView.AREA
                        OpenUiView.BAR -> OpenUiView.BAR
                        else -> OpenUiView.LINE
                    },
                ),
                showChrome = false,
            )
        }

        is OpenUiNode.Rank -> DataSection(node.title) {
            when (resolveView(node, viewOverrides(path))) {
                OpenUiView.BAR -> RichChart(node.toRankChart(), showChrome = false)
                OpenUiView.TABLE -> RichTable(node.toTable(node.unit), showChrome = false)
                else -> RankBars(node.items, node.unit)
            }
        }

        is OpenUiNode.Breakdown -> DataSection(node.title) {
            when (resolveView(node, viewOverrides(path))) {
                OpenUiView.STACKED_BAR -> RichChart(node.toBreakdownChart(OpenUiView.STACKED_BAR), showChrome = false)
                OpenUiView.TABLE -> RichTable(node.toTable(node.unit), showChrome = false)
                else -> RichChart(node.toBreakdownChart(OpenUiView.DONUT), showChrome = false)
            }
        }

        is OpenUiNode.Kpi -> DataSection(node.title) {
            when (resolveView(node, viewOverrides(path))) {
                OpenUiView.CARDS -> KpiCards(node.items)
                else -> KpiInline(node.items)
            }
        }

        is OpenUiNode.Table -> DataSection(node.title) {
            RichTable(node.toRichTable(), showChrome = false)
        }

        is OpenUiNode.Timeline -> DataSection(node.title) {
            when (resolveView(node, viewOverrides(path))) {
                OpenUiView.STEPS -> StepRows(node.items, numbered = true)
                else -> TimelineRows(node.items)
            }
        }

        is OpenUiNode.Progress -> DataSection(node.title) {
            val view = resolveView(node, viewOverrides(path))
            if (view == OpenUiView.RING || node.items.isEmpty()) {
                ProgressRing(node.value ?: 0.0)
            } else {
                StepRows(node.items, numbered = false, statuses = true)
            }
        }

        is OpenUiNode.Unsupported -> OpenUiPlaceholder(node.name, node.reason)
    }
}

/**
 * 客户端挑形态：用户当场选的 > 模型指定的 > 按数据形状自动。
 * 自动规则写在一个地方：数据少出图，数据多走表，屏幕窄优先表。
 */
@Composable
private fun resolveView(node: OpenUiNode, override: OpenUiView?): OpenUiView {
    if (override != null && override != OpenUiView.AUTO) return override
    val declared = declaredView(node)
    if (declared != OpenUiView.AUTO) return declared
    val narrow = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 380
    return when (node) {
        is OpenUiNode.Compare -> if (node.metrics.size <= 4 && node.objects.size <= 3) OpenUiView.TABLE else OpenUiView.GROUPED_BAR
        is OpenUiNode.Trend -> if (node.data.size <= 12) OpenUiView.LINE else OpenUiView.BAR
        is OpenUiNode.Rank -> if (narrow) OpenUiView.TABLE else OpenUiView.BARS
        is OpenUiNode.Breakdown -> if (node.items.size <= 6) OpenUiView.DONUT else OpenUiView.STACKED_BAR
        is OpenUiNode.Kpi -> OpenUiView.INLINE
        is OpenUiNode.Table -> OpenUiView.TABLE
        is OpenUiNode.Timeline -> OpenUiView.TIMELINE
        is OpenUiNode.Progress -> if (node.items.isEmpty()) OpenUiView.RING else OpenUiView.STEPS
        else -> OpenUiView.AUTO
    }
}

private fun declaredView(node: OpenUiNode): OpenUiView = when (node) {
    is OpenUiNode.Compare -> node.view
    is OpenUiNode.Trend -> node.view
    is OpenUiNode.Rank -> node.view
    is OpenUiNode.Breakdown -> node.view
    is OpenUiNode.Kpi -> node.view
    is OpenUiNode.Table -> node.view
    is OpenUiNode.Timeline -> node.view
    is OpenUiNode.Progress -> node.view
    else -> OpenUiView.AUTO
}

/**
 * `@OpenUrl` 里指向本机会话的两种写法（`/sessions/<id>`、`hapi://sessions/<id>`），
 * 统一折成会话 id；不是会话链接返回 null，仍走外链。
 */
private fun openUiSessionId(url: String): String? {
    val path = when {
        url.startsWith("/sessions/") -> url
        url.startsWith("hapi://sessions/") -> "/" + url.removePrefix("hapi://")
        else -> return null
    }
    return internalSessionId(path)
}

// ---------------------------------------------------------------- containers

/**
 * 卡片动作收进一个「⋯」菜单：标题比四个图标值钱，动作一个不少。
 * 保存和分享走和图表卡同一套落盘、分享链路。
 */
@Composable
private fun CardActionMenu(actions: OpenUiCardActions) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    val copyState = rememberFullTextCopy(actions.copyText, revertAfterMs = 1500)

    suspend fun save(fileName: String, bytes: ByteArray?) {
        if (bytes == null) {
            Toast.makeText(context, "导出失败", Toast.LENGTH_SHORT).show()
            return
        }
        val ok = saveToDownloads(context, fileName, "image/png") { out ->
            out.write(bytes)
            true
        }
        Toast.makeText(
            context,
            if (ok) "已保存到下载目录" else "保存失败",
            Toast.LENGTH_SHORT,
        ).show()
    }

    val menuAnchor = rememberHapiMenuAnchor()
    Box(menuAnchor.modifier) {
        IconButton(onClick = { open = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = "卡片动作",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HapiDropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            anchor = menuAnchor.bounds,
        ) {
            DropdownMenuItem(
                text = { Text(if (copyState.copied) "已复制" else "复制文本") },
                onClick = {
                    copyState.invoke()
                    open = false
                },
            )
            DropdownMenuItem(
                text = { Text("保存图片") },
                onClick = {
                    open = false
                    scope.launch {
                        save(actions.fileName, runCatching { actions.produce() }.getOrNull())
                    }
                },
            )
            DropdownMenuItem(
                text = { Text("分享图片") },
                onClick = {
                    open = false
                    scope.launch {
                        val bytes = runCatching { actions.produce() }.getOrNull() ?: return@launch
                        runCatching { SharedFileFetch.shareBytes(context, actions.fileName, "image/png", bytes) }
                    }
                },
            )
        }
    }
}

@Composable
private fun PanelSurface(
    title: String?,
    switchables: Map<String, OpenUiSwitchable>,
    current: (String) -> OpenUiView?,
    activeViews: Map<String, OpenUiView>,
    onPickView: (String, OpenUiView) -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val viewMenuAnchor = rememberHapiMenuAnchor()
    val cardActions = LocalOpenUiCardActions.current
    RichCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title.orEmpty(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            // 导出取图时整条动作降到透明：图标留在组合里（导出协程的 scope 不能断），
            // 只是画不进图层，导出的图片里不留按钮和转圈的图标。
            Row(
                modifier = Modifier.alpha(if (cardActions?.isCapturing() == true) 0f else 1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                cardActions?.let { actions -> CardActionMenu(actions) }
                if (switchables.isNotEmpty()) {
                    Box(viewMenuAnchor.modifier) {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                imageVector = Icons.Filled.Menu,
                                contentDescription = "切换版式",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        HapiDropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            anchor = viewMenuAnchor.bounds,
                        ) {
                            switchables.forEach { (key, item) ->
                                val active = current(key) ?: activeViews[key] ?: item.current
                                item.views.forEach { view ->
                                    DropdownMenuItem(
                                        text = { Text("${item.label} · ${viewLabel(view)}") },
                                        trailingIcon = if (view == active) {
                                            { Text("✓", color = MaterialTheme.colorScheme.primary) }
                                        } else {
                                            null
                                        },
                                        onClick = {
                                            onPickView(key, view)
                                            menuOpen = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

/** 数据组件的小标题：卡内不再画框，只有字和间距。 */
@Composable
private fun DataSection(title: String?, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        content()
    }
}

// ---------------------------------------------------------------- data views

/** 指标列数：1 个满宽，2 个两列，3 个三列，4 个及以上 2×2。写死两列时三个指标会缺一角。 */
private fun kpiColumns(count: Int): Int = when {
    count <= 2 -> count.coerceAtLeast(1)
    count == 3 -> 3
    else -> 2
}

/**
 * 指标带：一条横条，数值在上、标签在下，格子之间用细竖线分隔，不带底色。
 * 和小卡片必须一眼能分开——之前两者只差一层背景，切换等于没切（2026-12-08 真机确认）。
 */
@Composable
private fun KpiInline(items: List<OpenUiRow>) {
    val perRow = if (items.size <= 3) items.size.coerceAtLeast(1) else 3
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        items.chunked(perRow).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                row.forEachIndexed { index, item ->
                    if (index > 0) {
                        Box(
                            Modifier
                                .padding(horizontal = 10.dp)
                                .width(1.dp)
                                .height(32.dp)
                                .background(MaterialTheme.hapi.divider),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = item.values.firstOrNull().orEmpty(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = item.values.getOrNull(2)?.let { richToneColor(parseToneOrNull(it)) }
                                ?: MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.hapi.hint,
                        )
                        item.values.getOrNull(1)?.takeIf { it.isNotBlank() }?.let {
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
}

@Composable
private fun KpiCards(items: List<OpenUiRow>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(kpiColumns(items.size)).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { item ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerLow,
                                RoundedCornerShape(MaterialTheme.radii.small),
                            )
                            .padding(10.dp),
                    ) {
                        Column {
                            Text(item.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.hapi.hint)
                            Text(
                                text = item.values.firstOrNull().orEmpty(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RankBars(items: List<OpenUiRow>, unit: String?) {
    val max = items.mapNotNull { it.values.firstOrNull()?.let(::parseNumber) }.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { index, item ->
            val value = item.values.firstOrNull()?.let(::parseNumber) ?: 0.0
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = item.values.firstOrNull().orEmpty() + unit.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(fraction = (value / max).coerceIn(0.02, 1.0).toFloat())
                            .height(8.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                    )
                }
            }
        }
    }
}

@Composable
private fun DeltaRows(node: OpenUiNode.Compare) {
    val objects = node.objects
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        node.metrics.forEach { metric ->
            val first = metric.values.firstOrNull()?.let(::parseNumber)
            val second = metric.values.getOrNull(1)?.let(::parseNumber)
            val delta = if (first != null && second != null) second - first else null
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(metric.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                Text(
                    text = metric.values.joinToString("  /  "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (delta != null && first != null && objects.size >= 2) {
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = formatDeltaText(delta, first),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineRows(items: List<OpenUiRow>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEach { item ->
            Row {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                    modifier = Modifier.widthIn(min = 48.dp),
                )
                Box(
                    Modifier
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                        .size(7.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                )
                Column(Modifier.weight(1f)) {
                    Text(item.values.firstOrNull().orEmpty(), style = MaterialTheme.typography.bodySmall)
                    item.values.getOrNull(1)?.takeIf { it.isNotBlank() }?.let {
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
private fun StepRows(items: List<OpenUiRow>, numbered: Boolean, statuses: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { index, item ->
            val status = if (statuses) parseStatusOrNull(item.values.firstOrNull()) else null
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (numbered) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.hapi.hint,
                        modifier = Modifier.widthIn(min = 18.dp),
                    )
                }
                if (status != null) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .background(statusColor(status), CircleShape),
                    )
                    Spacer(Modifier.size(8.dp))
                }
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status == OpenUiStatus.PENDING) MaterialTheme.hapi.hint else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                item.values.firstOrNull()?.takeIf { !statuses && it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ProgressRing(value: Double) {
    val fraction = (value.coerceIn(0.0, 100.0) / 100.0).toFloat()
    // 和图表 gauge 同一套主题色：以前写死 0x33FFFFFF/0xFF6FCF8E，浅色主题下轨道几乎看不见。
    val ringColor = MaterialTheme.hapi.link
    val trackColor = MaterialTheme.hapi.divider
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(96.dp)) {
                val stroke = 10.dp.toPx()
                drawArc(
                    color = trackColor,
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    style = Stroke(width = stroke),
                )
                drawArc(
                    color = ringColor,
                    startAngle = 135f,
                    sweepAngle = 270f * fraction,
                    useCenter = false,
                    style = Stroke(width = stroke),
                )
            }
            Text(
                text = "${value.toInt()}%",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

// ---------------------------------------------------------------- atoms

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

/** 提示块：左侧一条语义色竖线，不画框，避免和卡片边框打架。 */
@Composable
private fun NoteBlock(node: OpenUiNode.Note) {
    val color = richToneColor(node.tone)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(color.copy(alpha = 0.06f), RoundedCornerShape(6.dp))
            .padding(vertical = 10.dp, horizontal = 10.dp),
    ) {
        Box(
            Modifier
                .widthIn(min = 3.dp)
                .height(18.dp)
                .background(color, RoundedCornerShape(2.dp)),
        )
        Spacer(Modifier.size(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            node.title?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.SemiBold)
            }
            Text(node.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun OpenUiPlaceholder(name: String, reason: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(MaterialTheme.radii.block))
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

@Composable
private fun OpenUiFallback(source: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(MaterialTheme.radii.block))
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

/** 半截 openui 程序的占位：文字比源码安静，卡片写完后原地替换。 */
@Composable
internal fun OpenUiPendingView() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(6.dp)
                .background(MaterialTheme.hapi.hint.copy(alpha = 0.5f), CircleShape),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "卡片生成中…",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.hapi.hint,
        )
    }
}

// ---------------------------------------------------------------- data mapping

/**
 * 分组柱：对比项之间量纲不同（Token / 小时 / 次数），共用一根轴会把小的那条压没。
 * 每个对比项按本行最大值单独归一，真实数值标在条尾，颜色跟图例对应。
 */
@Composable
private fun CompareBars(node: OpenUiNode.Compare) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        node.metrics.forEach { metric ->
            val numbers = metric.values.map { parseNumber(it) }
            val max = numbers.filterNotNull().maxOrNull()?.takeIf { it > 0.0 }
            Column {
                Text(
                    text = metric.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                )
                Spacer(Modifier.height(6.dp))
                node.objects.forEachIndexed { index, name ->
                    val value = numbers.getOrNull(index)
                    val fraction = if (max == null || value == null) {
                        0f
                    } else {
                        (value / max).toFloat().coerceIn(0.02f, 1f)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .background(richSeriesColor(index), CircleShape),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = name,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(68.dp),
                        )
                        Box(
                            Modifier
                                .weight(1f)
                                .height(8.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(fraction = fraction)
                                    .height(8.dp)
                                    .background(richSeriesColor(index), CircleShape),
                            )
                        }
                        Text(
                            text = metric.values.getOrElse(index) { "" },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            modifier = Modifier.widthIn(min = 52.dp).padding(start = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 对比表：首列是对比项，后面每个对象一列，等分宽度，不横向滚动。
 * 明细多列的场景才用 `RichTable`。
 */
@Composable
private fun CompareTable(node: OpenUiNode.Compare) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.hapi.tableHeaderBackground)
                .padding(vertical = 8.dp),
        ) {
            Spacer(Modifier.weight(1f))
            node.objects.forEach { name ->
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        node.metrics.forEachIndexed { index, metric ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.hapi.divider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = metric.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                node.objects.indices.forEach { column ->
                    Text(
                        text = metric.values.getOrElse(column) { "" },
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

private fun OpenUiNode.Trend.toChart(type: OpenUiView): RichBlock.Chart {
    val series = series.mapIndexed { index, label -> RichBlockChartSeries(key = "s$index", label = label) }
    val points = data.map { point ->
        RichBlockChartPoint(
            x = point.label,
            values = series.indices.associate { index ->
                series[index].key to point.values.getOrNull(index)?.let(::parseNumber)
            },
        )
    }
    return RichBlock.Chart(
        title = title.orEmpty(),
        chartType = when (type) {
            OpenUiView.AREA -> RichBlockChartType.AREA
            OpenUiView.BAR -> RichBlockChartType.BAR
            else -> RichBlockChartType.LINE
        },
        xKey = "x",
        series = series,
        data = points,
        unit = unit,
        compact = false,
        min = null,
        max = null,
        annotations = emptyList(),
    )
}

private fun OpenUiNode.Rank.toRankChart(): RichBlock.Chart = RichBlock.Chart(
    title = title.orEmpty(),
    chartType = RichBlockChartType.BAR,
    xKey = "x",
    series = listOf(RichBlockChartSeries(key = "s0", label = title ?: "数值")),
    data = items.map { RichBlockChartPoint(x = it.label, values = mapOf("s0" to it.values.firstOrNull()?.let(::parseNumber))) },
    unit = unit,
    compact = false,
    min = null,
    max = null,
    annotations = emptyList(),
)

private fun OpenUiNode.Breakdown.toBreakdownChart(type: OpenUiView): RichBlock.Chart = RichBlock.Chart(
    title = title.orEmpty(),
    chartType = if (type == OpenUiView.STACKED_BAR) RichBlockChartType.STACKED_BAR else RichBlockChartType.DONUT,
    xKey = "x",
    series = listOf(RichBlockChartSeries(key = "s0", label = title ?: "占比")),
    data = items.map { RichBlockChartPoint(x = it.label, values = mapOf("s0" to abs(it.values.firstOrNull()?.let(::parseNumber) ?: 0.0))) },
    unit = unit,
    compact = false,
    min = null,
    max = null,
    annotations = emptyList(),
)

private fun OpenUiNode.Breakdown.toTable(unit: String?): RichBlock.Table = RichBlock.Table(
    title = null,
    columns = listOf(RichBlockColumn("k", "名称"), RichBlockColumn("v", "数值" + unit.orEmpty())),
    rows = items.map { RichBlockRow(mapOf("k" to it.label, "v" to it.values.firstOrNull().orEmpty())) },
    sortable = true,
    filterable = false,
)

private fun OpenUiNode.Rank.toTable(unit: String?): RichBlock.Table = RichBlock.Table(
    title = null,
    columns = listOf(RichBlockColumn("k", "名称"), RichBlockColumn("v", "数值" + unit.orEmpty())),
    rows = items.map { RichBlockRow(mapOf("k" to it.label, "v" to it.values.firstOrNull().orEmpty())) },
    sortable = true,
    filterable = false,
)

private fun OpenUiNode.Table.toRichTable(): RichBlock.Table {
    val keys = columns.indices.map { "c$it" }
    return RichBlock.Table(
        title = null,
        columns = columns.mapIndexed { index, label -> RichBlockColumn(key = keys[index], label = label) },
        rows = rows.map { row ->
            RichBlockRow(keys.indices.associate { index -> keys[index] to row.getOrElse(index) { "" } })
        },
        sortable = sortable,
        filterable = filterable,
    )
}

// ---------------------------------------------------------------- helpers

/** `18.2M`、`6.5`、`$4.96` 这类值取出数字部分，取不到就当 0。 */
internal fun parseNumber(raw: String): Double {
    val match = Regex("[-+]?[0-9]*\\.?[0-9]+").find(raw.replace(",", "")) ?: return 0.0
    val value = match.value.toDoubleOrNull() ?: return 0.0
    val suffix = raw.lowercase()
    return when {
        suffix.contains('m') && !suffix.contains("ms") -> value * 1_000_000
        suffix.contains('k') -> value * 1_000
        suffix.contains('%') -> value
        else -> value
    }
}

private fun formatDelta(value: Double): String = when {
    abs(value) >= 1e8 -> "%.1f".format(value / 1e8).removeSuffix(".0") + "亿"
    abs(value) >= 1e4 -> "%.0f".format(value / 1e4) + "万"
    abs(value) >= 10 || value % 1.0 == 0.0 -> value.toLong().toString()
    else -> "%.1f".format(value)
}

/**
 * 差值优先给百分比：对比项之间量纲经常不同（Token / 小时 / 次数），
 * 绝对值 -29000000 既读不出来也没法跨行比。基准为 0 时退回绝对值。
 */
private fun formatDeltaText(delta: Double, base: Double): String {
    if (abs(base) > 1e-9) {
        val pct = delta / abs(base) * 100.0
        return (if (pct > 0) "+" else "") + "%.0f%%".format(pct)
    }
    return (if (delta > 0) "+" else "") + formatDelta(delta)
}

private fun parseToneOrNull(value: String): RichBlockTone =
    app.hapi.companion.ui.markdown.parseOpenUiTone(value) ?: RichBlockTone.NEUTRAL

private fun parseStatusOrNull(value: String?): OpenUiStatus? =
    value?.let { app.hapi.companion.ui.markdown.parseOpenUiStatus(it) }

@Composable
private fun statusColor(status: OpenUiStatus): Color = when (status) {
    OpenUiStatus.DONE -> richToneColor(RichBlockTone.SUCCESS)
    OpenUiStatus.ACTIVE -> MaterialTheme.colorScheme.primary
    OpenUiStatus.ERROR -> richToneColor(RichBlockTone.DANGER)
    OpenUiStatus.PENDING -> Color(0x55888888)
}

/** 版式名：给「版式」菜单显示。 */
internal fun viewLabel(view: OpenUiView): String = when (view) {
    OpenUiView.AUTO -> "自动"
    OpenUiView.TABLE -> "表格"
    OpenUiView.COMPACT -> "紧凑"
    OpenUiView.GROUPED_BAR -> "分组柱"
    OpenUiView.BAR -> "柱状"
    OpenUiView.DELTA -> "差值"
    OpenUiView.BARS -> "排行条"
    OpenUiView.LINE -> "折线"
    OpenUiView.AREA -> "面积"
    OpenUiView.DONUT -> "环图"
    OpenUiView.STACKED_BAR -> "堆叠条"
    OpenUiView.INLINE -> "指标带"
    OpenUiView.CARDS -> "小卡片"
    OpenUiView.TIMELINE -> "时间线"
    OpenUiView.STEPS -> "步骤"
    OpenUiView.RING -> "进度环"
}
