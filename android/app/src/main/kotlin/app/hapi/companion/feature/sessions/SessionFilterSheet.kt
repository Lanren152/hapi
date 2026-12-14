package app.hapi.companion.feature.sessions

import app.hapi.companion.ui.components.HapiSwitchRow
import app.hapi.companion.ui.components.HapiModalBottomSheet

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.components.A11yCacheRepair
import app.hapi.companion.ui.components.rememberHapiSheetState
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.spacing
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.companion.ui.components.HapiDropdownMenu
import app.hapi.companion.ui.components.HapiMenuItem
import app.hapi.companion.ui.components.rememberHapiMenuAnchor
import app.hapi.protocol.wire.MachineHealth
import app.hapi.protocol.wire.SessionListSort
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Compact CPU/RAM line shared by the filter sheet and the single-machine summary row. */
@Composable
internal fun machineHealthDescription(health: MachineHealth?): String? {
    if (health == null) return null
    val parts = buildList {
        health.cpuPercent?.let { add(stringResource(R.string.machine_health_cpu, it.roundToInt())) }
        health.memoryPercent?.let { add(stringResource(R.string.machine_health_memory, it.roundToInt())) }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@Composable
internal fun machineFilterLabel(filter: MachineFilterUi): String = when {
    filter.id == UNKNOWN_MACHINE_ID -> stringResource(R.string.sessions_filter_unknown_machine)
    filter.unnamed -> stringResource(R.string.sessions_machine_fallback, filter.label)
    else -> filter.label
}

/** 日期范围的显示文案（给筛选摘要行用）。 */
@Composable
internal fun dateRangeLabel(range: SessionDateRange): String {
    val today = LocalDate.now().toEpochDay()
    return when (range) {
        SessionDateRange(today, today) -> stringResource(R.string.sessions_filter_today)
        SessionDateRange(today - 6, today) -> stringResource(R.string.sessions_filter_7d)
        SessionDateRange(today - 29, today) -> stringResource(R.string.sessions_filter_30d)
        else -> stringResource(R.string.sessions_filter_date_value_custom)
    }
}

@Composable
internal fun statusLabel(status: SessionListStatus): String = stringResource(
    when (status) {
        SessionListStatus.All -> R.string.sessions_view_status_all
        SessionListStatus.Active -> R.string.sessions_view_status_active
        SessionListStatus.Archived -> R.string.sessions_view_status_archived
    },
)

@Composable
private fun sortLabel(sort: SessionListSort): String = stringResource(
    when (sort) {
        SessionListSort.LastMessage -> R.string.sessions_view_sort_last_message
        SessionListSort.Created -> R.string.sessions_view_sort_created
    },
)

/**
 * 会话列表的「排序与筛选」面板（2026-11-22，上游 35898c09 + a7fe2cda 收口）。
 *
 * 每个多选项收成一行「标签 …… 当前值 ▾」，点开锚定菜单打勾选择；开关项
 * 保持整行 toggleable。这样机器、时间、Show、排序全在一屏内，不用滚动。
 * 机器 / 日期 / Show / 仅未读都是临时条件；排序与活跃优先持久化。
 * Reset 只清过滤条件，不动排序。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SessionFilterSheet(
    state: SessionListUiState,
    onSelectSort: (SessionListSort) -> Unit,
    onSetActiveFirst: (Boolean) -> Unit,
    onSelectStatus: (SessionListStatus) -> Unit,
    onSetUnreadOnly: (Boolean) -> Unit,
    onSelectMachine: (String?) -> Unit,
    onSelectAgent: (String?) -> Unit,
    onSelectDateRange: (SessionDateRange?) -> Unit,
    onReset: () -> Unit,
    dismiss: () -> Unit,
) {
    var showCustomPicker by rememberSaveable { mutableStateOf(false) }
    val today = remember { LocalDate.now().toEpochDay() }
    val currentRange = state.dateRange
    val sheetState = rememberHapiSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    HapiModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = sheetState,
    ) {
        A11yCacheRepair()
        Row(
            Modifier.fillMaxWidth().padding(start = MaterialTheme.spacing.xxxl, end = MaterialTheme.spacing.xl),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.sessions_filters),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            HapiTextButton(onClick = onReset, enabled = state.hasActiveFilters, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.sessions_filters_reset))
            }
            HapiTextButton(
                onClick = { scope.launch { sheetState.hide(); dismiss() } },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.sessions_filters_done))
            }
        }
        LazyColumn(
            Modifier.fillMaxWidth().padding(top = MaterialTheme.spacing.xs, bottom = MaterialTheme.spacing.xxl).testTag("session-filters"),
        ) {
            item("filter-title") { SectionTitle(stringResource(R.string.sessions_filter_section)) }
            if (state.hasMachineFilters) {
                item("machines") {
                    val selected = state.machineFilters.firstOrNull { it.id == state.activeMachineFilter }
                    DimensionRow(
                        label = stringResource(R.string.sessions_filter_machines),
                        value = selected?.let { machineFilterLabel(it) } ?: stringResource(R.string.sessions_filter_all),
                        tag = "session-machine-filter",
                    ) { close ->
                        MenuChoice(stringResource(R.string.sessions_filter_all), selected == null) {
                            close(); onSelectMachine(null)
                        }
                        HorizontalDivider()
                        state.machineFilters.forEach { filter ->
                            MachineMenuChoice(
                                label = machineFilterLabel(filter),
                                description = machineHealthDescription(filter.health),
                                count = filter.sessionCount,
                                selected = filter.id == state.activeMachineFilter,
                            ) { close(); onSelectMachine(filter.id) }
                        }
                    }
                }
            }
            if (state.agentFilters.size >= 2) {
                item("agents") {
                    val selected = state.agentFilters.firstOrNull { it.id == state.activeAgentFilter }
                    DimensionRow(
                        label = stringResource(R.string.sessions_filter_agent),
                        value = selected?.label ?: stringResource(R.string.sessions_filter_all_agents),
                        tag = "session-agent-filter",
                    ) { close ->
                        MenuChoice(stringResource(R.string.sessions_filter_all_agents), selected == null) {
                            close(); onSelectAgent(null)
                        }
                        HorizontalDivider()
                        state.agentFilters.forEach { agent ->
                            MenuChoice("${agent.label} (${agent.count})", agent.id == state.activeAgentFilter) {
                                close(); onSelectAgent(agent.id)
                            }
                        }
                    }
                }
            }
            item("dates") {
                DimensionRow(
                    label = stringResource(R.string.sessions_filter_date),
                    value = currentRange?.let { dateRangeLabel(it) }
                        ?: stringResource(R.string.sessions_filter_date_all),
                    tag = "session-date-filter",
                ) { close ->
                    MenuChoice(stringResource(R.string.sessions_filter_date_all), currentRange == null) {
                        close(); onSelectDateRange(null)
                    }
                    MenuChoice(stringResource(R.string.sessions_filter_today), currentRange == SessionDateRange(today, today)) {
                        close(); onSelectDateRange(SessionDateRange(today, today))
                    }
                    MenuChoice(stringResource(R.string.sessions_filter_7d), currentRange == SessionDateRange(today - 6, today)) {
                        close(); onSelectDateRange(SessionDateRange(today - 6, today))
                    }
                    MenuChoice(stringResource(R.string.sessions_filter_30d), currentRange == SessionDateRange(today - 29, today)) {
                        close(); onSelectDateRange(SessionDateRange(today - 29, today))
                    }
                    val isCustom = currentRange != null &&
                        currentRange != SessionDateRange(today, today) &&
                        currentRange != SessionDateRange(today - 6, today) &&
                        currentRange != SessionDateRange(today - 29, today)
                    MenuChoice(stringResource(R.string.sessions_filter_custom), isCustom) {
                        close(); showCustomPicker = true
                    }
                }
            }
            item("status") {
                DimensionRow(
                    label = stringResource(R.string.sessions_view_status),
                    value = statusLabel(state.statusFilter),
                    tag = "session-status-filter",
                ) { close ->
                    SessionListStatus.entries.forEach { status ->
                        MenuChoice(statusLabel(status), status == state.statusFilter) {
                            close(); onSelectStatus(status)
                        }
                    }
                }
            }
            item("unread-only") {
                HapiSwitchRow(
                    label = stringResource(R.string.sessions_view_unread_only),
                    checked = state.unreadOnly,
                    onCheckedChange = onSetUnreadOnly,
                    tag = "session-unread-only",
                )
            }
            item("sort-title") { SectionTitle(stringResource(R.string.sessions_sort_section)) }
            item("sort") {
                DimensionRow(
                    label = stringResource(R.string.sessions_view_sort),
                    value = sortLabel(state.order.sort),
                    tag = "session-sort",
                ) { close ->
                    SessionListSort.entries.forEach { sort ->
                        MenuChoice(sortLabel(sort), sort == state.order.sort) {
                            close(); onSelectSort(sort)
                        }
                    }
                }
            }
            item("active-first") {
                HapiSwitchRow(
                    label = stringResource(R.string.sessions_view_active_first),
                    checked = state.order.activeFirst,
                    onCheckedChange = onSetActiveFirst,
                    tag = "session-active-first",
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    if (showCustomPicker) {
        val zone = ZoneId.systemDefault()
        val pickerState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = currentRange?.let { it.fromEpochDay * 86_400_000L },
            initialSelectedEndDateMillis = currentRange?.let { it.toEpochDay * 86_400_000L },
        )
        DatePickerDialog(
            onDismissRequest = { showCustomPicker = false },
            confirmButton = {
                HapiTextButton(onClick = {
                    val start = pickerState.selectedStartDateMillis
                    if (start != null) {
                        val end = pickerState.selectedEndDateMillis ?: start
                        val fromDay = Instant.ofEpochMilli(start).atZone(ZoneId.of("UTC")).toLocalDate().toEpochDay()
                        val toDay = Instant.ofEpochMilli(end).atZone(ZoneId.of("UTC")).toLocalDate().toEpochDay()
                        onSelectDateRange(SessionDateRange(minOf(fromDay, toDay), maxOf(fromDay, toDay)))
                    }
                    showCustomPicker = false
                }) { Text(stringResource(R.string.sessions_filter_custom).replace("…", "")) }
            },
            dismissButton = {
                HapiTextButton(onClick = { showCustomPicker = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        ) {
            DateRangePicker(state = pickerState)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = MaterialTheme.spacing.xxxl, end = MaterialTheme.spacing.xxxl, top = MaterialTheme.spacing.xl, bottom = MaterialTheme.spacing.xs),
    )
}

/** 一行「标签 …… 当前值 ▾」；48dp 触点（行高 56dp），点开锚定菜单。 */
@Composable
private fun DimensionRow(
    label: String,
    value: String,
    tag: String,
    menu: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { open = true }
                .heightIn(min = 56.dp)
                .padding(start = MaterialTheme.spacing.xxxl, end = MaterialTheme.spacing.xl)
                .testTag(tag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = MaterialTheme.spacing.xxl),
            )
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(max = 200.dp),
            )
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = MaterialTheme.spacing.xs).size(20.dp),
            )
        }
        // 锚在这一行的右下角（值所在的位置），菜单从值下面展开。
        val anchor = rememberHapiMenuAnchor()
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = MaterialTheme.spacing.xl)
                .then(anchor.modifier),
        ) {
            HapiDropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                anchor = anchor.bounds,
            ) { menu { open = false } }
        }
    }
}

@Composable
private fun MenuChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    HapiMenuItem(
        text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        onClick = onClick,
        leadingIcon = {
            Box(Modifier.size(20.dp)) {
                if (selected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
        modifier = Modifier
            .widthIn(min = 200.dp)
            .semantics { this.selected = selected },
    )
}

/** 机器项：名称 + 数量，健康快照作为第二行（旧 runner 没有就不显示）。 */
@Composable
private fun MachineMenuChoice(
    label: String,
    description: String?,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    HapiMenuItem(
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Text(
                        " · $count",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (description != null) {
                    Text(
                        description,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        onClick = onClick,
        leadingIcon = {
            Box(Modifier.size(20.dp)) {
                if (selected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
        modifier = Modifier
            .widthIn(min = 200.dp)
            .semantics { this.selected = selected },
    )
}
