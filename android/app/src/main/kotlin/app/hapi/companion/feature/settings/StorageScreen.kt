package app.hapi.companion.feature.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.HapiPrimaryButton
import app.hapi.companion.ui.components.HapiOverlayScaffold
import app.hapi.companion.ui.components.HapiFloatingTopBar
import app.hapi.companion.ui.components.HapiSnackbarHost
import app.hapi.companion.ui.components.hapiOverlayTopBarColors
import app.hapi.companion.ui.components.hapiPageHazeSource
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.feature.shared.InlineLoading
import app.hapi.companion.ui.theme.HapiTypography
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiCardLift
import app.hapi.companion.ui.theme.radii
import app.hapi.protocol.wire.SqliteStorageUsageResponse
import app.hapi.companion.ui.theme.hapiTopBarColors
import app.hapi.companion.ui.theme.spacing
import kotlinx.coroutines.launch

/**
 * Owner-only sqlite storage dashboard (web
 * `web/src/routes/settings/storage.tsx` + `StorageUsagePie` twin): a Canvas
 * donut of db/wal/shm plus legend rows with byte formatting, total and path,
 * and an explicit refresh.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageScreen(
    viewModel: StorageViewModel,
    onBack: () -> Unit,
) {
    LaunchedEffect(viewModel) { viewModel.start() }
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    HapiOverlayScaffold(
        floatingTopBar = true,
        snackbarHost = { HapiSnackbarHost(snackbarHostState) },
        topBar = {
            HapiFloatingTopBar(
                title = "",
                navigation = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painterResource(R.drawable.ic_arrow_back_stroke),
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
                titleContent = {
                    Text(
                        stringResource(R.string.settings_storage),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .hapiPageHazeSource()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = MaterialTheme.spacing.xxl)
                .padding(bottom = MaterialTheme.spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxl),
        ) {
            Spacer(Modifier.height(padding.calculateTopPadding() + MaterialTheme.spacing.sm))
            Text(
                text = stringResource(R.string.settings_storage_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // 手机本地副本（2026-12-09）：和 hub 的 sqlite 占用放在同一页，逐项勾选清理；
            // 放在 sqlite 的加载/错误状态之外，非 owner 或 hub 出错时仍可清理本机。
            val context = androidx.compose.ui.platform.LocalContext.current
            LocalStorageCard(
                cleanup = remember { LocalStorageCleanup(context) },
                onNotice = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
            )
            // 加载 → 内容 / 出错之间淡换（2026-11-04）。按阶段 key，
            // 不按 state 对象：下拉刷新会换新对象，按对象 key 会闪。
            val phase = when (state) {
                is StorageUiState.Loading -> StoragePhase.Loading
                is StorageUiState.Error -> StoragePhase.Error
                is StorageUiState.Data -> StoragePhase.Data
            }
            InlineLoading(
                loading = phase == StoragePhase.Loading,
                label = stringResource(R.string.components_loading_reading),
                slowLabel = stringResource(R.string.components_loading_storage_slow),
            )
            Crossfade(
                targetState = phase,
                animationSpec = tween(Motion.Standard),
                label = "storage-state",
            ) { currentPhase ->
                when (currentPhase) {
                    StoragePhase.Loading -> Unit

                    StoragePhase.Error -> (state as? StorageUiState.Error)?.let { error ->
                        DashboardError(
                            isForbidden = error.isForbidden,
                            message = error.message,
                            onRetry = viewModel::refresh,
                        )
                    }

                    StoragePhase.Data -> (state as? StorageUiState.Data)?.let { data ->
                        // Crossfade 的内容是 Box 叠放：卡和按钮必须包一层 Column，
                        // 否则刷新按钮会浮在说明文字/卡片上面（2026-12-06 报）。
                        Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxl)) {
                            StorageUsageCard(usage = data.usage)
                            HapiPrimaryButton(
                                text = stringResource(
                                    if (data.isRefreshing) R.string.settings_storage_refreshing
                                    else R.string.settings_storage_refresh
                                ),
                                onClick = viewModel::refresh,
                                enabled = !data.isRefreshing,
                                containerColor = MaterialTheme.hapi.progress,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.align(Alignment.End),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Shared owner-gate/error body for both dashboards (usage + storage). */
@Composable
internal fun DashboardError(
    isForbidden: Boolean,
    message: String?,
    onRetry: () -> Unit,
) {
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow
    PlainSurface(
        shape = MaterialTheme.shapes.medium,
        color = cardColor,
        modifier = Modifier.fillMaxWidth().hapiCardLift(cardColor, MaterialTheme.radii.card),
    ) {
        Column(
            modifier = Modifier.padding(MaterialTheme.spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xl),
        ) {
            Text(
                text = stringResource(
                    if (isForbidden) R.string.settings_owner_only else R.string.settings_load_error
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!isForbidden && !message.isNullOrBlank()) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!isForbidden) {
                HapiPrimaryButton(
                    text = stringResource(R.string.settings_retry),
                    onClick = onRetry,
                )
            }
        }
    }
}

/** Donut + legend + total/path rows for one sqlite usage snapshot. */
@Composable
internal fun StorageUsageCard(usage: SqliteStorageUsageResponse, modifier: Modifier = Modifier) {
    val slices = StorageMath.slices(usage)
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow
    PlainSurface(
        shape = MaterialTheme.shapes.medium,
        color = cardColor,
        modifier = modifier.fillMaxWidth().hapiCardLift(cardColor, MaterialTheme.radii.card),
    ) {
        Column(modifier = Modifier.padding(MaterialTheme.spacing.xxl), verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xl)) {
            Text(
                text = stringResource(R.string.settings_storage_chart_title),
                style = MaterialTheme.typography.titleSmall,
            )
            if (slices.isEmpty()) {
                Text(
                    text = stringResource(R.string.settings_storage_chart_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    StorageDonut(slices = slices, modifier = Modifier.size(180.dp))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // Hero number: the one figure the chart exists for.
                        Text(
                            text = UsageMath.formatBytes(usage.totalBytes),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = stringResource(R.string.settings_storage_total),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Column {
                    slices.forEach { slice -> StorageLegendRow(slice) }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LabeledValueRow(
                label = stringResource(R.string.settings_storage_total),
                value = UsageMath.formatBytes(usage.totalBytes),
            )
            Column {
                Text(
                    text = stringResource(R.string.settings_storage_path),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = usage.path,
                    style = HapiTypography.monoLabel(),
                )
            }
        }
    }
}

@Composable
private fun StorageLegendRow(slice: StorageMath.Slice) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = MaterialTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(sliceColor(slice.key), RoundedCornerShape(3.dp)),
        )
        Text(
            text = stringResource(sliceLabelRes(slice.key)),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = MaterialTheme.spacing.lg),
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = "${UsageMath.formatBytes(slice.bytes)} · ${StorageMath.formatPercent(slice.percent)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LabeledValueRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(text = value, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * Slice colors mirror the web formula (link / 55% link–hint mix / hint) in
 * Material tokens, so they track dynamic color and every theme mode. Fixed
 * per entity — a missing wal/shm file never repaints its neighbors — and the
 * legend rows carry identity, so color is never the only channel.
 */
private enum class StoragePhase { Loading, Error, Data }

@Composable
private fun sliceColor(key: StorageMath.SliceKey): Color = when (key) {
    // 蓝→蓝灰→灰的深浅阶梯（2026-12-06 统一进度配色），多段环不外借第二种色相。
    StorageMath.SliceKey.DATABASE -> MaterialTheme.hapi.progress
    StorageMath.SliceKey.WAL -> lerp(
        MaterialTheme.hapi.progress,
        MaterialTheme.colorScheme.onSurfaceVariant,
        0.55f,
    )
    StorageMath.SliceKey.SHM -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun sliceLabelRes(key: StorageMath.SliceKey): Int = when (key) {
    StorageMath.SliceKey.DATABASE -> R.string.settings_storage_database
    StorageMath.SliceKey.WAL -> R.string.settings_storage_wal
    StorageMath.SliceKey.SHM -> R.string.settings_storage_shm
}

/**
 * The donut ring on a plain [Canvas]: stroke arcs per slice with a small
 * angular gap standing in for the 2px surface spacer whenever more than one
 * slice is drawn. Angles come precomputed from [StorageMath.slices].
 */
@Composable
internal fun StorageDonut(slices: List<StorageMath.Slice>, modifier: Modifier = Modifier) {
    val colors = slices.map { sliceColor(it.key) }
    // 圆环顺时针画出来（2026-11-10）：数据到达时不再一帧跳满。
    val drawn = remember { Animatable(0f) }
    LaunchedEffect(slices) {
        drawn.snapTo(0f)
        drawn.animateTo(360f, Motion.Springs.gentle<Float>())
    }
    Canvas(modifier = modifier) {
        val thickness = 26.dp.toPx()
        val inset = thickness / 2
        val arcSize = Size(size.width - thickness, size.height - thickness)
        val gapDegrees = if (slices.size > 1) 2f else 0f
        val budget = drawn.value
        slices.forEachIndexed { index, slice ->
            val rawSweep = slice.endAngle - slice.startAngle
            // Only the part of the ring the animation has reached.
            val reachable = (slice.startAngle + rawSweep).coerceAtMost(budget) - slice.startAngle
            if (reachable <= 0f) return@forEachIndexed
            val rawDrawn = reachable.coerceAtMost(rawSweep)
            // Keep hairline slices visible: drop the gap before dropping the arc.
            val gapped = rawDrawn - gapDegrees > MIN_SWEEP_DEGREES
            val sweep = if (gapped) rawDrawn - gapDegrees else rawDrawn.coerceAtLeast(MIN_SWEEP_DEGREES)
            drawArc(
                color = colors[index],
                startAngle = if (gapped) slice.startAngle + gapDegrees / 2 else slice.startAngle,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = thickness),
            )
        }
    }
}

private const val MIN_SWEEP_DEGREES = 0.5f
