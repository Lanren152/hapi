package app.hapi.companion.feature.home

import androidx.activity.compose.BackHandler
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.feature.sessions.SessionFilterSheet
import app.hapi.companion.ui.components.SheetAction
import app.hapi.companion.ui.components.SheetActionEmphasis
import app.hapi.companion.ui.components.SheetActionGroup
import app.hapi.companion.feature.sessions.SessionListScreen
import app.hapi.companion.feature.sessions.SessionListViewModel
import app.hapi.companion.ui.theme.hapiTopBarColors
import app.hapi.companion.ui.components.HapiDropdownMenu
import app.hapi.companion.ui.components.rememberHapiMenuAnchor
import app.hapi.companion.ui.components.HapiMenuIcon
import app.hapi.companion.ui.components.HapiModalBottomSheet
import app.hapi.companion.ui.components.HapiOverlayScaffold
import app.hapi.companion.ui.components.HapiFloatingTopBar
import app.hapi.companion.ui.components.hapiOverlayTopBarColors

/** Session list with one hub/settings menu, centered title and a filter action. */
@Composable
fun HomeScreen(
    viewModel: SessionListViewModel,
    activeHubUrl: String,
    pairedHubs: List<String>,
    onSwitchHub: (String) -> Unit,
    onPairAnotherHub: () -> Unit,
    onSignOut: () -> Unit,
    /** 自动选线路（2026-12-10）：同一 Hub 的其它线路在切换菜单里点明，免得当成两台机器。 */
    activeHubGroupKey: String? = null,
    routeGroupOf: (String) -> String? = { null },
    onOpenSession: (sessionId: String) -> Unit,
    /** 跨会话内容搜索命中消息：打开会话并滚到那条。 */
    onOpenSessionAt: ((sessionId: String, messageId: String) -> Unit)? = null,
    /** "+" FAB on the session list → new-session form (B-M3d). */
    onNewSession: (() -> Unit)? = null,
    /** Hub menu → settings scaffold (B-M4e). */
    onOpenSettings: (() -> Unit)? = null,
    /** 右上角 ⋯ 菜单 → 每日日程页（2026-11-24）。 */
    onOpenSchedule: (() -> Unit)? = null,
    /** 「调度中 · N 个子任务」→ 子会话设置（2026-11-05 深链）。 */
    onOpenOrchestrationSettings: (() -> Unit)? = null,
    /** 会话标记：管家 / 任务会话（2026-11-25）。 */
    sessionTags: Map<String, app.hapi.companion.feature.sessions.SessionTag> = emptyMap(),
) {
    val state by viewModel.uiState.collectAsState()
    var showFilters by rememberSaveable(activeHubUrl) { mutableStateOf(false) }
    var showSignOutConfirm by rememberSaveable(activeHubUrl) { mutableStateOf(false) }
    // 多选（2026-12-08）：入口在右上角 ⋯，状态提到这一层，顶栏和列表共用。
    var selectionMode by remember(activeHubUrl) { mutableStateOf(false) }
    var selectedIds by remember(activeHubUrl) { mutableStateOf(emptySet<String>()) }
    var pendingDeleteIds by remember { mutableStateOf<List<String>>(emptyList()) }
    // 搜索是列表页的临时视图状态：普通 remember，离开这一屏就复位；
    // 输入词另外同步给 ViewModel 做过滤。不用 rememberSaveable，避免返回时残留。
    // 换 hub 也要复位，否则旧搜索词会留在新 hub 的列表上。
    var searchOpen by remember(activeHubUrl) { mutableStateOf(false) }
    var searchQuery by remember(activeHubUrl) { mutableStateOf("") }
    val closeSearch = {
        searchOpen = false
        searchQuery = ""
        viewModel.setSearchQuery("")
        viewModel.setSearchScope(app.hapi.companion.feature.sessions.SessionSearchScope.Metadata)
    }
    // 搜索展开时，系统返回键先收搜索，别把 App 退掉（2026-11-05）。
    // 页面内状态不接返回键这类问题已经出现三次，首页所有临时视图都要有自己的出口。
    BackHandler(enabled = searchOpen) { closeSearch() }
    // 多选同属页面内状态，返回键先退多选（2026-12-08）。
    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedIds = emptySet()
    }

    // 顶栏浮层（2026-11-04）：列表铺满整屏，滚动时从顶栏背后穿过去。
    // 有静态头部（机器卡 / 筛选 chip / 横幅 / 搜索条）时列表不穿顶栏，
    // 遮罩用短羽化、内容从羽化后开始（2026-12-13 曹大人：机器块太淡）。
    val chatDisplay = app.hapi.companion.di.LocalAppGraph.current.chatDisplayPrefs.settings
        .collectAsState(initial = app.hapi.companion.feature.settings.ChatDisplaySettings())
    HapiOverlayScaffold(
        staticHeader = app.hapi.companion.feature.sessions.sessionListHasStaticHeader(
            state,
            searchOpen,
            chatDisplay.value.hideArchived,
        ),
        floatingTopBar = true,
        topBar = {
            HomeTopBar(
                activeHubUrl = activeHubUrl,
                pairedHubs = pairedHubs,
                activeHubGroupKey = activeHubGroupKey,
                routeGroupOf = routeGroupOf,
                // 角标看「任一过滤条件或非默认排序」（2026-11-22 上游口径）。
                hasActiveFilter = state.isCustomized,
                searchOpen = searchOpen,
                onToggleSearch = {
                    if (searchOpen) {
                        closeSearch()
                    } else {
                        searchOpen = true
                    }
                },
                onOpenFilters = { showFilters = true },
                onSwitchHub = onSwitchHub,
                onPairAnotherHub = onPairAnotherHub,
                onOpenSettings = onOpenSettings,
                onOpenSchedule = onOpenSchedule,
                onSignOut = { showSignOutConfirm = true },
                // 多选入口（2026-12-08）：只放「进入」，退出由底部动作条的取消按钮负责。
                onStartSelection = {
                    selectedIds = emptySet()
                    selectionMode = true
                },
            )
        },
    ) { padding ->
        SessionListScreen(
            viewModel = viewModel,
            sessionTags = sessionTags,
            onOpenSession = onOpenSession,
            onOpenSessionAt = onOpenSessionAt,
            modifier = Modifier.fillMaxSize(),
            onNewSession = onNewSession,
            topInset = padding.calculateTopPadding(),
            onOpenOrchestrationSettings = onOpenOrchestrationSettings,
            searchOpen = searchOpen,
            searchQuery = searchQuery,
            onSearchQueryChange = { query ->
                searchQuery = query
                viewModel.setSearchQuery(query)
            },
            onCloseSearch = closeSearch,
            selectionMode = selectionMode,
            selectedIds = selectedIds,
            onSelectionChange = { selectedIds = it },
            onExitSelection = {
                selectionMode = false
                selectedIds = emptySet()
            },
            // 归档走已有的单条接口，逐条下发；列表刷新由 SSE 推回来。
            onArchiveSelection = { ids ->
                ids.forEach(viewModel::archiveSession)
                selectionMode = false
                selectedIds = emptySet()
            },
            onDeleteSelection = { ids ->
                pendingDeleteIds = ids
            },
        )
    }

    if (showFilters) {
        SessionFilterSheet(
            state = state,
            onSelectSort = viewModel::setSort,
            onSetActiveFirst = viewModel::setActiveFirst,
            onSelectStatus = viewModel::setStatusFilter,
            onSetUnreadOnly = viewModel::setUnreadOnly,
            onSelectMachine = viewModel::setMachineFilter,
            onSelectAgent = viewModel::setAgentFilter,
            onSelectDateRange = viewModel::setDateRange,
            onReset = viewModel::clearFilters,
            dismiss = { showFilters = false },
        )
    }
    // 多选删除确认（2026-12-08）：与归档范围弹层同一套底部卡面，
    // 不再用系统 AlertDialog 的白底绿字。
    if (pendingDeleteIds.isNotEmpty()) {
        SelectionDeleteSheet(
            count = pendingDeleteIds.size,
            onConfirm = {
                val ids = pendingDeleteIds
                pendingDeleteIds = emptyList()
                selectionMode = false
                selectedIds = emptySet()
                viewModel.deleteSessions(ids)
            },
            onDismiss = { pendingDeleteIds = emptyList() },
        )
    }
    // 退出登录（2026-12-08）：确认弹层也统一到底部卡面，和会话确认同一套。
    if (showSignOutConfirm) {
        HapiModalBottomSheet(
            onDismissRequest = { showSignOutConfirm = false },
            opaque = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
            ) {
                Text(
                    text = stringResource(R.string.home_sign_out),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.home_sign_out_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(20.dp))
                SheetActionGroup(
                    actions = listOf(
                        SheetAction(
                            label = stringResource(R.string.home_cancel),
                            emphasis = SheetActionEmphasis.Secondary,
                            onClick = { showSignOutConfirm = false },
                        ),
                        SheetAction(
                            label = stringResource(R.string.home_sign_out),
                            emphasis = SheetActionEmphasis.Destructive,
                            onClick = {
                                showSignOutConfirm = false
                                onSignOut()
                            },
                        ),
                    ),
                )
            }
        }
    }
}

/** 多选删除确认：一条数字 + 两个整行选项，和范围弹层同一套卡面。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionDeleteSheet(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    HapiModalBottomSheet(onDismissRequest = onDismiss, opaque = true) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            Text(
                text = stringResource(R.string.sessions_selection_delete_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.sessions_selection_delete_message, count),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            SheetActionGroup(
                actions = listOf(
                    SheetAction(
                        label = stringResource(R.string.sessions_cancel),
                        emphasis = SheetActionEmphasis.Secondary,
                        onClick = onDismiss,
                    ),
                    SheetAction(
                        label = stringResource(R.string.sessions_selection_delete),
                        emphasis = SheetActionEmphasis.Destructive,
                        onClick = onConfirm,
                    ),
                ),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeTopBar(
    activeHubUrl: String,
    pairedHubs: List<String>,
    hasActiveFilter: Boolean,
    activeHubGroupKey: String? = null,
    routeGroupOf: (String) -> String? = { null },
    onOpenFilters: () -> Unit,
    onSwitchHub: (String) -> Unit,
    onPairAnotherHub: () -> Unit,
    onOpenSettings: (() -> Unit)?,
    /** 右上角 ⋯ 菜单 → 每日日程页（2026-11-24）。 */
    onOpenSchedule: (() -> Unit)? = null,
    onSignOut: () -> Unit,
    /** ⋯ 菜单 → 进入多选（2026-12-08）。 */
    onStartSelection: (() -> Unit)? = null,
    /** 搜索条展开时放大镜换成关闭图标；两点都是 48dp 触点。 */
    searchOpen: Boolean = false,
    onToggleSearch: () -> Unit = {},
) {
    var menuOpen by rememberSaveable(activeHubUrl) { mutableStateOf(false) }
    var overflowOpen by rememberSaveable(activeHubUrl) { mutableStateOf(false) }
    HapiFloatingTopBar(
        title = "",
        navigation = {
            // Anchor the only hub menu to its own icon, not the whole toolbar.
            val menuAnchor = rememberHapiMenuAnchor()
            Box(menuAnchor.modifier) {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp).semantics { stateDescription = activeHubUrl }) {
                    Icon(painterResource(R.drawable.ic_hubs), stringResource(R.string.home_hub_menu))
                }
                HapiDropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    anchorAtEnd = false,
                    anchor = menuAnchor.bounds,
                ) {
                    Text(
                        stringResource(R.string.home_switch_hub),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    pairedHubs.forEach { hub ->
                        // 同一 Hub 的其它线路单独点明：两行都是同一台电脑，别让读屏只念两个地址。
                        val peerRoute = activeHubGroupKey != null &&
                            hub != activeHubUrl &&
                            routeGroupOf(hub) == activeHubGroupKey
                        DropdownMenuItem(
                            text = {
                                val label = Uri.parse(hub).authority ?: hub
                                Text(
                                    if (peerRoute) {
                                        stringResource(R.string.home_hub_route_peer, label)
                                    } else {
                                        label
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingIcon = { if (hub == activeHubUrl) Icon(Icons.Default.Check, contentDescription = null) },
                            modifier = Modifier.semantics { selected = hub == activeHubUrl },
                            onClick = {
                                menuOpen = false
                                if (hub != activeHubUrl) onSwitchHub(hub)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.home_pair_another)) },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                        onClick = { menuOpen = false; onPairAnotherHub() },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.home_sign_out), color = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; onSignOut() },
                    )
                }
            }
        },
        titleContent = {
            Text(
                stringResource(R.string.sessions_section_sessions),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
        },
        actions = {
            // 会话搜索（2026-11-05）：入口固定在右侧；展开后同一位置变成关闭，
            // 用户不用在屏幕里找第二个按钮。
            IconButton(onClick = onToggleSearch, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = ImageVector.vectorResource(if (searchOpen) R.drawable.ic_close_stroke else R.drawable.ic_search_stroke),
                    contentDescription = stringResource(
                        if (searchOpen) R.string.sessions_search_close else R.string.sessions_search_open,
                    ),
                )
            }
            // 右上角只保留「搜索 + ⋯」（2026-11-24 例程中心 IA）：筛选、日程、
            // 设置收进 ⋯ 菜单，筛选仍带角标/状态描述。不新增底部 Tab。
            val filterState = stringResource(
                if (hasActiveFilter) R.string.sessions_filters_active else R.string.sessions_filter_all,
            )
            val overflowAnchor = rememberHapiMenuAnchor()
            Box(overflowAnchor.modifier) {
                IconButton(
                    onClick = { overflowOpen = true },
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { stateDescription = filterState },
                ) {
                    BadgedBox(badge = { if (hasActiveFilter) Badge() }) {
                        HapiMenuIcon(
                            expanded = overflowOpen,
                            collapsedIcon = ImageVector.vectorResource(R.drawable.ic_more_vert_stroke),
                            collapsedDescription = stringResource(R.string.home_more),
                            expandedDescription = stringResource(R.string.sessions_search_close),
                        )
                    }
                }
                HapiDropdownMenu(
                    expanded = overflowOpen,
                    onDismissRequest = { overflowOpen = false },
                    anchor = overflowAnchor.bounds,
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.sessions_selection_enter)) },
                        leadingIcon = { Icon(Icons.Filled.CheckCircle, contentDescription = null) },
                        enabled = onStartSelection != null,
                        onClick = {
                            overflowOpen = false
                            onStartSelection?.invoke()
                        },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.home_filter)) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_filter_list), contentDescription = null) },
                        onClick = {
                            overflowOpen = false
                            onOpenFilters()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.home_schedule)) },
                        leadingIcon = { Icon(Icons.Filled.DateRange, contentDescription = null) },
                        enabled = onOpenSchedule != null,
                        onClick = {
                            overflowOpen = false
                            onOpenSchedule?.invoke()
                        },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.home_settings)) },
                        leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                        enabled = onOpenSettings != null,
                        onClick = {
                            overflowOpen = false
                            onOpenSettings?.invoke()
                        },
                    )
                }
            }
        },
    )
}
