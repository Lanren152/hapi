package app.hapi.companion.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import app.hapi.companion.ui.components.PillTabs
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.HapiOverlayScaffold
import app.hapi.companion.ui.components.hapiOverlayTopBarColors
import androidx.compose.material3.Text
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.feature.shared.InlineLoading
import app.hapi.companion.feature.shared.QuotaWindowProgress
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.protocol.wire.UsageSummaryBucket
import app.hapi.protocol.wire.UsageSummaryResponse
import app.hapi.companion.ui.theme.hapiTopBarColors
import app.hapi.companion.ui.theme.spacing
import kotlin.math.max

/**
 * Owner-only token-usage dashboard (web `web/src/routes/settings/usage.tsx`
 * twin): range segmented control, stat tiles, the Canvas daily bar chart, and
 * byAgent/byModel bar lists.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageScreen(
    viewModel: UsageViewModel,
    onBack: () -> Unit,
) {
    LaunchedEffect(viewModel) { viewModel.start() }
    val range by viewModel.range.collectAsState()
    val state by viewModel.state.collectAsState()
    val quotas by viewModel.quotas.collectAsState()

    HapiOverlayScaffold(
        topBar = {
            CenterAlignedTopAppBar(
            colors = hapiTopBarColors(),
                title = {
                    Text(
                        stringResource(R.string.settings_usage),
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::refresh) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.settings_usage_refresh),
                            tint = MaterialTheme.hapi.progress,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .verticalScroll(rememberScrollState())
                .padding(MaterialTheme.spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxl),
        ) {
            UsageQuotaSection(quotas)

            UsageRangeControl(selected = range, onSelect = viewModel::setRange)

            // 加载 → 内容 / 出错之间淡换（2026-11-04），别一帧硬切。
            // 按阶段做 key，不按整个 state：刷新时数据对象会换新，按对象
            // 做 key 会让内容无端闪一下。
            val phase = when (state) {
                is UsageUiState.Loading -> UsagePhase.Loading
                is UsageUiState.Error -> UsagePhase.Error
                is UsageUiState.Data -> UsagePhase.Data
            }
            InlineLoading(
                loading = phase == UsagePhase.Loading,
                label = stringResource(R.string.components_loading_reading),
                slowLabel = stringResource(R.string.components_loading_usage_slow),
            )
            Crossfade(
                targetState = phase,
                animationSpec = tween(Motion.Standard),
                label = "usage-state",
            ) { currentPhase ->
                when (currentPhase) {
                    UsagePhase.Loading -> Unit

                    UsagePhase.Error -> (state as? UsageUiState.Error)?.let { error ->
                        DashboardError(
                            isForbidden = error.isForbidden,
                            message = error.message,
                            onRetry = viewModel::retry,
                        )
                    }

                    UsagePhase.Data -> (state as? UsageUiState.Data)?.let { data ->
                        UsageSummaryContent(
                            summary = data.summary,
                            dailyBars = data.dailyBars,
                        )
                    }
                }
            }
        }
    }
}

private enum class UsagePhase { Loading, Error, Data }

@Composable
private fun UsageRangeControl(selected: UsageRange, onSelect: (UsageRange) -> Unit) {
    // 2026-11-06：分段按钮是第三种页签写法（另外两种是 TabRow 和胶囊），
    // 全 App 收敛成 PillTabs 一种。
    val options = UsageRange.entries
    PillTabs(
        labels = options.map { stringResource(rangeLabelRes(it)) },
        selectedIndex = options.indexOf(selected),
        onSelect = { onSelect(options[it]) },
    )
}

private fun rangeLabelRes(range: UsageRange): Int = when (range) {
    UsageRange.SEVEN_DAYS -> R.string.settings_usage_range_7d
    UsageRange.THIRTY_DAYS -> R.string.settings_usage_range_30d
    UsageRange.ALL -> R.string.settings_usage_range_all
}

/**
 * Remaining provider quota (2026-12-05), above the token dashboard: the window
 * you check before a long run, not something you scroll to. Reads nothing when
 * no provider answered — the section disappears instead of showing dashes.
 */
@Composable
internal fun UsageQuotaSection(quotas: List<ProviderQuota>) {
    if (quotas.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md)) {
        Text(
            text = stringResource(R.string.settings_usage_providers),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(start = MaterialTheme.spacing.xs),
        )
        quotas.forEach { quota ->
            PlainSurface(
                shape = MaterialTheme.shapes.medium,
                // 二八配色：全屏只让“使用中”的额度卡透色，其余保持中性。
                // 主色先叠到卡片底色上再画：浅色下直接铺半透明主色会透出页底
                // 渐变，卡面比旁边白卡暗一档，看着像两种材质（2026-12-12 实机）。
                color = if (quota.isActive) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                        .compositeOver(MaterialTheme.colorScheme.surfaceContainerLow)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                border = if (quota.isActive) {
                    // 1dp 的整圈绿叶边在深色上像选中框；退回半像素，只留一层薄边。
                    BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(
                        horizontal = MaterialTheme.spacing.xxl,
                        vertical = MaterialTheme.spacing.xl,
                    ),
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = quota.providerName ?: quotaFlavorLabel(quota.flavor),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (quota.isActive) {
                            Text(
                                text = stringResource(R.string.settings_usage_provider_active),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = MaterialTheme.spacing.sm),
                            )
                        } else if (quota.isCurrent) {
                            Text(
                                text = stringResource(R.string.settings_usage_provider_primary),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = MaterialTheme.spacing.sm),
                            )
                        }
                        if (quota.providerName != null &&
                            quota.providerName != quotaFlavorLabel(quota.flavor)
                        ) {
                            Text(
                                text = quotaFlavorLabel(quota.flavor),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = MaterialTheme.spacing.md),
                            )
                        }
                    }
                    quota.windows.forEach { window ->
                        // 配额条 + 蓝色时间条 + 重置倒计时，与会话配置面板同一份组件。
                        QuotaWindowProgress(window = window)
                    }
                }
            }
        }
    }
}

/** Agent flavor as people say it, not the wire id. */
private fun quotaFlavorLabel(flavor: String): String = when (flavor) {
    "claude" -> "Claude"
    "codex" -> "Codex"
    "agy" -> "Antigravity"
    "gemini" -> "Gemini"
    else -> flavor
}

/** The loaded dashboard body — also the preview entry point. */
@Composable
internal fun UsageSummaryContent(
    summary: UsageSummaryResponse,
    dailyBars: List<UsageMath.DailyBar>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxl)) {
        UsageStatTiles(summary = summary)

        UsageSection(title = stringResource(R.string.settings_usage_daily_title)) {
            if (summary.daily.isEmpty()) {
                EmptyHint()
            } else {
                DailyBarChart(
                    bars = dailyBars,
                    modifier = Modifier.padding(
                        horizontal = MaterialTheme.spacing.xxl,
                        vertical = MaterialTheme.spacing.xl,
                    ),
                )
            }
        }

        UsageSection(title = stringResource(R.string.settings_usage_by_agent)) {
            UsageBarList(rows = summary.byAgent)
        }
        UsageSection(title = stringResource(R.string.settings_usage_by_model)) {
            UsageBarList(rows = summary.byModel)
        }

        Text(
            text = stringResource(R.string.settings_usage_sessions, summary.totals.sessions),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 用量数字（2026-12-12 重排）：九个等重小卡读起来像仪表盘，改了层级——
 * 一张卡里先给「总 Token」和「估算花费」，下面 6 个次级数字成网格，
 * 缓存命中率独占一行带一条细量条。数字用 Light 字重的大字号，深色下不刺眼。
 */
@Composable
internal fun UsageStatTiles(summary: UsageSummaryResponse) {
    val totals = summary.totals
    val grid: List<List<Pair<Int, String>>> = listOf(
        listOf(
            R.string.settings_usage_input to UsageMath.formatTokens(totals.inputTokens),
            R.string.settings_usage_output to UsageMath.formatTokens(totals.outputTokens),
        ),
        listOf(
            R.string.settings_usage_cache_read to UsageMath.formatTokens(totals.cacheReadTokens),
            R.string.settings_usage_cache_creation to UsageMath.formatTokens(totals.cacheCreationTokens),
        ),
        listOf(
            R.string.settings_usage_uncached to UsageMath.formatTokens(totals.uncachedTokens),
            R.string.settings_usage_requests to UsageMath.formatTokens(totals.requests),
        ),
    )
    val hitFraction = if (totals.inputTokens > 0) {
        (totals.cacheReadTokens.toDouble() / totals.inputTokens).coerceIn(0.0, 1.0).toFloat()
    } else {
        0f
    }
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (MaterialTheme.hapi.isDark) 0.55f else 0.5f)
    PlainSurface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = MaterialTheme.spacing.xxl,
                        end = MaterialTheme.spacing.xxl,
                        top = MaterialTheme.spacing.xxl,
                        bottom = MaterialTheme.spacing.xl,
                    ),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .semantics(mergeDescendants = true) { },
                ) {
                    Text(
                        text = stringResource(R.string.settings_usage_total),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = UsageMath.formatTokens(totals.totalTokens),
                        style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
                    )
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier.semantics(mergeDescendants = true) { },
                ) {
                    Text(
                        text = stringResource(R.string.settings_usage_cost),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = UsageMath.formatUsd(totals.costUsd),
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                        modifier = Modifier.padding(bottom = MaterialTheme.spacing.xs),
                    )
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl),
                thickness = 0.5.dp,
                color = dividerColor,
            )
            grid.forEachIndexed { index, rowTiles ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    rowTiles.forEach { (labelRes, value) ->
                        StatCell(
                            label = stringResource(labelRes),
                            value = value,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (index < grid.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl),
                        thickness = 0.5.dp,
                        color = dividerColor,
                    )
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl),
                thickness = 0.5.dp,
                color = dividerColor,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.xl)
                    .semantics(mergeDescendants = true) { },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.settings_usage_cache_hit_rate),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = UsageMath.cacheHitRate(totals),
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = MaterialTheme.spacing.md)
                        .height(4.dp)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f), RoundedCornerShape(2.dp)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(hitFraction)
                            .height(4.dp)
                            .background(MaterialTheme.hapi.progress, RoundedCornerShape(2.dp)),
                    )
                }
            }
        }
    }
}

/** 网格单元：一个标签 + 一个数字，读屏合成一个焦点（「输入，17M」）。 */
@Composable
private fun StatCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.xl)
            .semantics(mergeDescendants = true) { },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
            modifier = Modifier.padding(top = MaterialTheme.spacing.xxs),
        )
    }
}

@Composable
private fun UsageSection(title: String, content: @Composable () -> Unit) {
    PlainSurface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(start = MaterialTheme.spacing.xxl, end = MaterialTheme.spacing.xxl, top = MaterialTheme.spacing.xl, bottom = MaterialTheme.spacing.xs),
            )
            content()
        }
    }
}

@Composable
private fun EmptyHint() {
    Text(
        text = stringResource(R.string.settings_usage_empty),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.xl),
    )
}

/**
 * Ranked share list (byAgent/byModel): name + tokens + a thin track bar
 * scaled to the top row, sub-line with requests and in/out split. Top 8 rows,
 * like the web.
 */
@Composable
internal fun UsageBarList(rows: List<UsageSummaryBucket>) {
    if (rows.isEmpty()) {
        EmptyHint()
        return
    }
    val maxTokens = max(rows.first().totalTokens, 1L)
    Column(modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.md)) {
        rows.take(MAX_BUCKET_ROWS).forEach { row ->
            Column(modifier = Modifier.padding(vertical = MaterialTheme.spacing.sm)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = row.key,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = UsageMath.formatTokens(row.totalTokens),
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = MaterialTheme.spacing.xl),
                    )
                }
                ShareTrack(fraction = row.totalTokens.toFloat() / maxTokens)
                Text(
                    text = stringResource(
                        R.string.settings_usage_bucket_details,
                        row.requests,
                        UsageMath.formatTokens(row.inputTokens),
                        UsageMath.formatTokens(row.outputTokens),
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = MaterialTheme.spacing.xs),
                )
            }
        }
    }
}

/** Thin rounded share bar (web 6px track twin); min 2% so tiny rows register. */
@Composable
private fun ShareTrack(fraction: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = MaterialTheme.spacing.sm)
            .height(6.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(3.dp)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                .height(6.dp)
                .background(MaterialTheme.hapi.progress, RoundedCornerShape(3.dp)),
        )
    }
}

private const val MAX_BUCKET_ROWS = 8
