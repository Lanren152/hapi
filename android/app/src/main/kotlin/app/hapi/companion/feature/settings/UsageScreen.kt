package app.hapi.companion.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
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
import app.hapi.companion.ui.components.HAPI_PRESS_SCALE_LARGE
import app.hapi.companion.ui.components.HapiTabContent
import app.hapi.companion.ui.components.hapiPressScale
import app.hapi.companion.ui.components.HapiOverlayScaffold
import app.hapi.companion.ui.components.HapiFloatingTopBar
import app.hapi.companion.ui.components.hapiPageHazeSource
import app.hapi.companion.ui.components.hapiOverlayTopBarColors
import androidx.compose.material3.Text
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.feature.shared.InlineLoading
import app.hapi.companion.feature.shared.LOW_QUOTA_PERCENT
import app.hapi.companion.feature.shared.QuotaWindowProgress
import app.hapi.companion.feature.shared.rememberMinuteClock
import app.hapi.companion.feature.shared.resetCountdown
import app.hapi.companion.ui.theme.LocalAmbientMotion
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiCardLift
import app.hapi.companion.ui.theme.radii
import app.hapi.protocol.wire.ProviderUsageWindow
import app.hapi.protocol.wire.UsageSummaryBucket
import app.hapi.protocol.wire.UsageSummaryResponse
import app.hapi.companion.ui.theme.hapiTopBarColors
import app.hapi.companion.ui.theme.spacing
import kotlin.math.max
import kotlin.math.roundToInt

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
    val quotasLoading by viewModel.quotasLoading.collectAsState()

    HapiOverlayScaffold(
        floatingTopBar = true,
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
                        stringResource(R.string.settings_usage),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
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
        var tabIndex by rememberSaveable { mutableIntStateOf(0) }
        val tab = UsageTab.entries[tabIndex.coerceIn(0, UsageTab.entries.lastIndex)]
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
        ) {
            // 三块内容固定分栏（2026-12-13）：额度、统计、分布是三个问题，
            // 分开放之后每块最多一屏多，切一次就到，不用一路往下滚。
            PillTabs(
                labels = UsageTab.entries.map { stringResource(it.labelRes) },
                selectedIndex = tabIndex,
                onSelect = { tabIndex = it },
                modifier = Modifier.padding(
                    start = MaterialTheme.spacing.xxl,
                    end = MaterialTheme.spacing.xxl,
                    top = MaterialTheme.spacing.md,
                    bottom = MaterialTheme.spacing.sm,
                ),
            )
            HapiTabContent(
                targetState = tab,
                indexOf = { it.ordinal },
                label = "usage-tab",
            ) { current ->
                when (current) {
                    UsageTab.OVERVIEW, UsageTab.BREAKDOWN -> UsageDashboardTab(
                        tab = current,
                        range = range,
                        onRange = viewModel::setRange,
                        state = state,
                        onRetry = viewModel::retry,
                    )

                    UsageTab.QUOTA -> UsageQuotaSection(
                        quotas = quotas,
                        loading = quotasLoading,
                    )
                }
            }
        }
    }
}

/** 用量页的三块内容：概览、分布、额度（2026-12-13 曹大人定）。 */
private enum class UsageTab(val labelRes: Int) {
    OVERVIEW(R.string.settings_usage_tab_overview),
    BREAKDOWN(R.string.settings_usage_tab_breakdown),
    QUOTA(R.string.settings_usage_tab_quota),
}

/**
 * 概览 / 分布共用的滚动容器：时段控件只作用于这两块，额度页不出现。
 * 数据阶段（加载、出错、内容）沿用原来的三段淡换。
 */
@Composable
private fun UsageDashboardTab(
    tab: UsageTab,
    range: UsageRange,
    onRange: (UsageRange) -> Unit,
    state: UsageUiState,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .hapiPageHazeSource()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = MaterialTheme.spacing.xxl)
            .padding(bottom = MaterialTheme.spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxl),
    ) {
        UsageRangeControl(selected = range, onSelect = onRange)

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
                        onRetry = onRetry,
                    )
                }

                UsagePhase.Data -> (state as? UsageUiState.Data)?.let { data ->
                    UsageSummaryContent(
                        summary = data.summary,
                        dailyBars = data.dailyBars,
                        part = if (tab == UsageTab.OVERVIEW) UsagePart.OVERVIEW else UsagePart.BREAKDOWN,
                    )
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
 * 额度页（2026-12-13 曹大人定）：每家供应商一行摘要 + 三根迷你条，点开才是
 * 完整三窗口。
 *
 * 原来五家 × 三窗口 × 两行要滚两屏多，读屏每家 4 个焦点。收成一行后一屏
 * 能比完，读屏每家一个焦点、一次念完三个窗口；展开只给眼睛看细节，
 * 信息不藏在点击后。
 */
@Composable
internal fun UsageQuotaSection(
    quotas: List<ProviderQuota>,
    loading: Boolean = false,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .hapiPageHazeSource()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = MaterialTheme.spacing.xxl)
            .padding(bottom = MaterialTheme.spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
    ) {
        Text(
            text = stringResource(R.string.settings_usage_quota_caption),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.hapi.hint,
            modifier = Modifier.padding(start = MaterialTheme.spacing.xs),
        )
        when {
            quotas.isEmpty() && loading -> InlineLoading(
                label = stringResource(R.string.components_loading_reading),
            )

            quotas.isEmpty() -> Text(
                text = stringResource(R.string.settings_usage_quota_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(
                    horizontal = MaterialTheme.spacing.xs,
                    vertical = MaterialTheme.spacing.xl,
                ),
            )

            else -> quotas.forEach { quota -> CompactQuotaCard(quota) }
        }
    }
}

/** 一行供应商：标题行 + 三根迷你条；点开换成完整的三窗口详情。 */
@Composable
private fun CompactQuotaCard(quota: ProviderQuota) {
    var expanded by rememberSaveable(quota.flavor, quota.providerName) { mutableStateOf(false) }
    val title = quota.providerName ?: quotaFlavorLabel(quota.flavor)
    val flavor = quotaFlavorLabel(quota.flavor)
    val now = rememberMinuteClock()
    val expandLabel = stringResource(R.string.settings_usage_quota_expand)
    val collapseLabel = stringResource(R.string.settings_usage_quota_collapse)
    val expandedLabel = stringResource(R.string.settings_usage_quota_expanded)
    val collapsedLabel = stringResource(R.string.settings_usage_quota_collapsed)
    val activeLabel = stringResource(R.string.settings_usage_provider_active)
    val primaryLabel = stringResource(R.string.settings_usage_provider_primary)
    // 周期间从大到小（月 → 周 → 5 小时），多模型按模型分组；展开、读屏、迷你条同一份顺序。
    val groups = remember(quota.windows) { quotaWindowGroups(quota.windows) }
    val ordered = remember(groups) { groups.flatMap { it.windows } }
    // 读屏一句话念完：供应商、状态、各个窗口剩多少、什么时候重置。
    val spoken = buildString {
        append(title)
        if (title != flavor) append("，").append(flavor)
        if (quota.isActive) append("，").append(activeLabel)
        else if (quota.isCurrent) append("，").append(primaryLabel)
        ordered.forEach { window ->
            append("；").append(window.label).append(" ")
            val percent = window.remainingPercent
            append(
                if (percent != null) {
                    "剩余 ${percent.roundToInt()}%"
                } else {
                    window.remainingText ?: "—"
                },
            )
            resetCountdown(window.resetsAt, now)?.let { append("，").append(it) }
        }
    }
    val motionEnabled = LocalAmbientMotion.current &&
        android.animation.ValueAnimator.areAnimatorsEnabled()
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (motionEnabled) Motion.Springs.smooth<Float>() else snap(),
        label = "quota-chevron",
    )
    val shape = MaterialTheme.shapes.medium
    val interactionSource = remember { MutableInteractionSource() }
    // 二八配色：全屏只让“使用中”的额度卡透色，其余保持中性。
    val cardColor = if (quota.isActive) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
            .compositeOver(MaterialTheme.colorScheme.surfaceContainerLow)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    PlainSurface(
        shape = shape,
        color = cardColor,
        border = if (quota.isActive) {
            BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
        } else {
            null
        },
        modifier = Modifier
            .fillMaxWidth()
            .hapiCardLift(cardColor, MaterialTheme.radii.card)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
            ) { expanded = !expanded }
            .hapiPressScale(
                interactionSource,
                pressedScale = HAPI_PRESS_SCALE_LARGE,
                glowShape = shape,
            )
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                stateDescription = if (expanded) expandedLabel else collapsedLabel
                onClick(label = if (expanded) collapseLabel else expandLabel) {
                    expanded = !expanded
                    true
                }
            },
    ) {
        BoxWithConstraints {
            // 单模型、三根以内、够宽、字号没放到夸张时才左右分栏；其余保持上下排。
            val canSplit = groups.size == 1 &&
                groups.first().windows.size in 1..3 &&
                maxWidth >= 300.dp &&
                LocalDensity.current.fontScale < 1.3f
            Column(
                modifier = Modifier
                    .animateContentSize(app.hapi.companion.ui.theme.Motion.Springs.smooth())
                    .padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.lg),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
            ) {
                if (!expanded && canSplit) {
                    QuotaSplitRow(
                        title = title,
                        quota = quota,
                        flavor = flavor,
                        windows = groups.first().windows,
                        activeLabel = activeLabel,
                        primaryLabel = primaryLabel,
                        now = now,
                        chevron = chevron,
                    )
                } else {
                    // 第一行只放供应商名：名字是这行的身份，不能被状态标签挤成省略号。
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_down_stroke),
                            contentDescription = null,
                            tint = MaterialTheme.hapi.hint,
                            modifier = Modifier.size(18.dp).rotate(chevron),
                        )
                    }
                    QuotaStatusRow(
                        quota = quota,
                        flavor = flavor,
                        activeLabel = activeLabel,
                        primaryLabel = primaryLabel,
                    )
                    if (expanded) {
                        ordered.forEach { window -> QuotaWindowProgress(window = window) }
                    } else {
                        QuotaMiniRows(groups = groups)
                    }
                }
            }
        }
    }
}

/**
 * 折叠态宽屏：左半是身份、状态，以及最紧那根什么时候恢复；
 * 右半三排等宽，每排「周期名 + 条 + 百分比」。
 */
@Composable
private fun QuotaSplitRow(
    title: String,
    quota: ProviderQuota,
    flavor: String,
    windows: List<ProviderUsageWindow>,
    activeLabel: String,
    primaryLabel: String,
    now: Long,
    chevron: Float,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(
            modifier = Modifier.weight(1.1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            QuotaStatusRow(
                quota = quota,
                flavor = flavor,
                activeLabel = activeLabel,
                primaryLabel = primaryLabel,
            )
            val tightest = remember(windows) { quotaTightestWindow(windows) }
            val tightestText = tightest?.let { window ->
                val countdown = resetCountdown(window.resetsAt, now)
                val percent = window.remainingPercent
                when {
                    countdown != null -> "${window.label} $countdown"
                    percent != null -> "${window.label} 剩 ${percent.roundToInt()}%"
                    else -> window.label
                }
            }
            if (tightestText != null) {
                Text(
                    text = tightestText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if ((tightest?.remainingPercent ?: 100.0) < LOW_QUOTA_PERCENT) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.hapi.hint
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(MaterialTheme.spacing.md))
        // 右半三排等宽：每排「周期名 + 条 + 百分比」，条长同比例，横着排数字太碎。
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            windows.forEach { window -> QuotaSplitLine(window = window) }
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_down_stroke),
            contentDescription = null,
            tint = MaterialTheme.hapi.hint,
            modifier = Modifier
                .padding(start = MaterialTheme.spacing.xs)
                .size(18.dp)
                .rotate(chevron),
        )
    }
}

/** 状态和 agent 一行；没有状态也没有 agent 名时不占位。 */
@Composable
private fun QuotaStatusRow(
    quota: ProviderQuota,
    flavor: String,
    activeLabel: String,
    primaryLabel: String,
) {
    val showFlavor = quota.providerName != null && quota.providerName != flavor
    if (!quota.isActive && !quota.isCurrent && !showFlavor) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        val status = when {
            quota.isActive -> activeLabel to MaterialTheme.colorScheme.primary
            quota.isCurrent -> primaryLabel to MaterialTheme.colorScheme.onSurfaceVariant
            else -> null
        }
        status?.let { (label, color) ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
            )
        }
        if (status != null && showFlavor) {
            Text(
                text = " · ",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapi.hint,
            )
        }
        if (showFlavor) {
            Text(
                text = flavor,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 最紧的一根：剩余最少；持平取周期更长的（月 > 周 > 5 小时）。 */
internal fun quotaTightestWindow(windows: List<ProviderUsageWindow>): ProviderUsageWindow? =
    windows
        .filter { it.remainingPercent != null }
        .minWithOrNull(
            compareBy<ProviderUsageWindow> { it.remainingPercent ?: 101.0 }
                .thenByDescending { quotaPeriodRank(it.id) },
        )
        ?: windows.firstOrNull()

/** 一个模型（或单模型供应商）的一组窗口，按周期从大到小。 */
internal data class QuotaWindowGroup(
    val model: String?,
    val windows: List<ProviderUsageWindow>,
)

/** 周期序号：月 3 > 周 2 > 5 小时 / rolling 1 > 其他 0。越大排越前（2026-12-13 曹大人定）。 */
internal fun quotaPeriodRank(id: String): Int = when (id.substringAfterLast(':')) {
    "monthly" -> 3
    "weekly" -> 2
    "5h", "rolling" -> 1
    else -> 0
}

/** agy 的窗口 id 带模型前缀（`gemini:5h`）；普通供应商没有冒号。 */
private fun quotaModelPrefix(id: String): String? =
    id.takeIf { it.contains(':') }?.substringBeforeLast(':')?.takeIf { it.isNotBlank() }

/** 单元格只写「5 小时 / 本周」；模型名提到分组标题，不再每格重复。 */
internal fun quotaWindowTitle(window: ProviderUsageWindow): String =
    if (quotaModelPrefix(window.id) != null) {
        window.label.substringAfter(' ', window.label)
    } else {
        window.label
    }

/**
 * 窗口分组：先按周期从大到小排，再按模型拆组。
 * 单模型供应商一组（模型名为 null）；Antigravity 这类两个模型拆成两组，
 * 一组一行，列数取最多的那组，保证每格等宽。
 */
internal fun quotaWindowGroups(windows: List<ProviderUsageWindow>): List<QuotaWindowGroup> {
    val ordered = windows.sortedByDescending { quotaPeriodRank(it.id) }
    val prefixes = ordered.mapNotNull { quotaModelPrefix(it.id) }.distinct()
    if (prefixes.size <= 1) return listOf(QuotaWindowGroup(model = null, windows = ordered))
    return prefixes.map { prefix ->
        val groupWindows = ordered.filter { quotaModelPrefix(it.id) == prefix }
        val model = groupWindows.first().label.substringBefore(' ').takeIf { it.isNotBlank() }
        QuotaWindowGroup(model = model, windows = groupWindows)
    }
}

/**
 * 折叠态：每组一行（多模型时先给一行模型名），标签 + 百分比 + 4dp 迷你条。
 * 列数按最多的一组定，所有格子等宽；单组超过三个窗口折两列。
 * 迷你条只是给眼睛扫的，读屏由父卡片一次念完。
 */
@Composable
private fun QuotaMiniRows(groups: List<QuotaWindowGroup>) {
    if (groups.isEmpty()) return
    val columns = when {
        groups.size > 1 -> groups.maxOf { it.windows.size }.coerceIn(2, 3)
        else -> if (groups.first().windows.size > 3) 2 else 3
    }
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
        groups.forEach { group ->
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xs)) {
                if (group.model != null) {
                    Text(
                        text = group.model,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.hapi.hint,
                        maxLines = 1,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md)) {
                    group.windows.forEach { window ->
                        QuotaMiniCell(
                            window = window,
                            title = quotaWindowTitle(window),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - group.windows.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun QuotaMiniCell(
    window: ProviderUsageWindow,
    title: String,
    modifier: Modifier = Modifier,
) {
    val percent = window.remainingPercent
    val percentText = percent?.let { "${it.roundToInt()}%" } ?: window.remainingText ?: "—"
    val depleted = percent != null && percent < LOW_QUOTA_PERCENT
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapi.hint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = percentText,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = if (depleted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        QuotaMiniBar(percent = percent, depleted = depleted, modifier = Modifier.fillMaxWidth())
    }
}

/** 分栏卡右半的一排：周期名、条、百分比；三排条长同比例。 */
@Composable
private fun QuotaSplitLine(window: ProviderUsageWindow) {
    val percent = window.remainingPercent
    val percentText = percent?.let { "${it.roundToInt()}%" } ?: window.remainingText ?: "—"
    val depleted = percent != null && percent < LOW_QUOTA_PERCENT
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = quotaWindowTitle(window),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.hapi.hint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(42.dp),
        )
        Spacer(Modifier.width(6.dp))
        QuotaMiniBar(percent = percent, depleted = depleted, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(6.dp))
        Text(
            text = percentText,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = if (depleted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier.width(36.dp),
        )
    }
}

/** 4dp 迷你条：0% 铺浅红槽，低于阈值整条转红。 */
@Composable
private fun QuotaMiniBar(
    percent: Double?,
    depleted: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .then(
                if (percent != null && percent <= 0.0) {
                    Modifier.background(MaterialTheme.colorScheme.errorContainer)
                } else {
                    Modifier
                },
            ),
    ) {
        if (percent != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((percent.coerceIn(0.0, 100.0) / 100.0).toFloat())
                    .height(4.dp)
                    .background(
                        if (depleted) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.hapi.progress
                        },
                    ),
            )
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

/** 用量页内容分区：概览只给总量和趋势，分布只给 Agent / 模型两份排名。 */
internal enum class UsagePart { ALL, OVERVIEW, BREAKDOWN }

/** The loaded dashboard body — also the preview entry point. */
@Composable
internal fun UsageSummaryContent(
    summary: UsageSummaryResponse,
    dailyBars: List<UsageMath.DailyBar>,
    part: UsagePart = UsagePart.ALL,
) {
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxl)) {
        if (part != UsagePart.BREAKDOWN) {
            UsageStatTiles(summary = summary)
        }

        if (part != UsagePart.BREAKDOWN) {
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
        }

        if (part != UsagePart.OVERVIEW) {
            UsageSection(title = stringResource(R.string.settings_usage_by_agent)) {
                UsageBarList(rows = summary.byAgent)
            }
            UsageSection(title = stringResource(R.string.settings_usage_by_model)) {
                UsageBarList(rows = summary.byModel)
            }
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
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow
    // V2.1（3.4）：窄屏或 1.3 倍以上字号时，并排的数字自动退回上下排——
    // 大字号用户把「12.3M」挤成两行比缩小字号更糟。
    val narrow = LocalConfiguration.current.screenWidthDp < 360 ||
        LocalDensity.current.fontScale >= 1.3f
    PlainSurface(
        shape = MaterialTheme.shapes.medium,
        color = cardColor,
        modifier = Modifier.fillMaxWidth().hapiCardLift(cardColor, MaterialTheme.radii.card),
    ) {
        Column {
            val headerPadding = Modifier
                .fillMaxWidth()
                .padding(
                    start = MaterialTheme.spacing.xxl,
                    end = MaterialTheme.spacing.xxl,
                    top = MaterialTheme.spacing.xxl,
                    bottom = MaterialTheme.spacing.xl,
                )
            val totalBlock: @Composable (Modifier) -> Unit = { blockModifier ->
                Column(modifier = blockModifier.semantics(mergeDescendants = true) { }) {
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
            }
            val costBlock: @Composable (Modifier, Alignment.Horizontal) -> Unit = { blockModifier, align ->
                Column(
                    horizontalAlignment = align,
                    modifier = blockModifier.semantics(mergeDescendants = true) { },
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
            if (narrow) {
                Column(headerPadding) {
                    totalBlock(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(MaterialTheme.spacing.md))
                    costBlock(Modifier.fillMaxWidth(), Alignment.Start)
                }
            } else {
                Row(
                    modifier = headerPadding,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    totalBlock(Modifier.weight(1f))
                    costBlock(Modifier, Alignment.End)
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl),
                thickness = 0.5.dp,
                color = dividerColor,
            )
            grid.forEachIndexed { index, rowTiles ->
                if (narrow) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        rowTiles.forEach { (labelRes, value) ->
                            StatCell(
                                label = stringResource(labelRes),
                                value = value,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                } else {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        rowTiles.forEach { (labelRes, value) ->
                            StatCell(
                                label = stringResource(labelRes),
                                value = value,
                                modifier = Modifier.weight(1f),
                            )
                        }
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
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow
    PlainSurface(
        shape = MaterialTheme.shapes.medium,
        color = cardColor,
        modifier = Modifier.fillMaxWidth().hapiCardLift(cardColor, MaterialTheme.radii.card),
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
