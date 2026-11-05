package app.hapi.companion.feature.sessions

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import app.hapi.companion.ui.components.PlainSurface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.di.LocalAppGraph
import app.hapi.companion.feature.settings.ChatDisplaySettings
import app.hapi.companion.ui.components.A11yCacheRepair
import app.hapi.companion.ui.components.AgentFlavorIcon
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.protocol.wire.PendingRequest
import app.hapi.protocol.wire.SessionSummary
import app.hapi.protocol.wire.SessionSummaryMetadata
import app.hapi.protocol.wire.SummaryText
import app.hapi.protocol.wire.TodoProgress
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The session list (B-M2b) — standalone screen: navigation and app graph stay
 * outside; taps surface through [onOpenSession].
 *
 * Inventory (mirrors the web sidebar semantics):
 * - offline banner over snapshot data, machine filter chips (≥ 2 machines),
 *   pull-to-refresh, empty state;
 * - pinned section first (the sort already puts globalPinned/pinned rows on
 *   top; a header + divider make the boundary visible);
 * - per row: flavor brand icon + title, spinner while a turn is in flight,
 *   summary line, `project · worktree · machine` meta line (machine only
 *   when it disambiguates), relative `updatedAt`, pending-request badge,
 *   todo-progress chip, unread dot; disconnected rows are dimmed —
 *   connected is the resting state, so no presence dot (web parity);
 * - long-press → actions sheet: pin (none/project/global), rename (dialog),
 *   reopen (inactive rows; navigates into the possibly-superseding id),
 *   archive, delete (confirm; 409 while active) — optimistic store updates;
 *   failures land in a snackbar (B-M2b + B-M3ce).
 *
 * The host (`HomeScreen` via Navigation) constructs the ViewModel from the
 * active `HubGraph` and routes [onOpenSession] to the chat screen. This
 * screen starts/stops the ViewModel — and with it the global SSE
 * subscription — with its composition.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionListScreen(
    viewModel: SessionListViewModel,
    onOpenSession: (sessionId: String) -> Unit,
    modifier: Modifier = Modifier,
    /** Shows the "+" FAB (new-session form, B-M3d) when non-null. */
    onNewSession: (() -> Unit)? = null,
    /** 顶栏浮层的高度：列表用它做 contentPadding，行才会从顶栏背后穿过去。 */
    topInset: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(0f),
    /** 「调度中 · N 个子任务」点一下去子会话设置（2026-11-05 深链）。 */
    onOpenOrchestrationSettings: (() -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsState()
    val chatDisplay = LocalAppGraph.current.chatDisplayPrefs.settings
        .collectAsState(initial = ChatDisplaySettings())
    // 系统分享进来的内容：非空时列表顶上给一条横幅。
    // 注意：CompositionLocal.current 是 @Composable 的，不能直接在回调 lambda 里读。
    val appGraph = LocalAppGraph.current
    val pendingShare by appGraph.pendingShare.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var sheetRow by remember { mutableStateOf<SessionRowUi?>(null) }
    // 「我就要看归档」的临时视图（2026-10-11 曹大人）：收纳开关一开，归档会话就再也
    // 没有入口——这里给它们留一条随时能回来的路。**不动持久化的开关**，只是这一屏的
    // 视图状态，退出列表页就复位。
    var archivedOnly by rememberSaveable { mutableStateOf(false) }
    // 归档视图是列表里的一个状态，不是独立路由。不接返回键的话，
    // 系统会直接把 App 退掉（2026-11-05 曹大人报）。
    BackHandler(enabled = archivedOnly) { archivedOnly = false }
    var renameRow by remember { mutableStateOf<SessionRowUi?>(null) }
    var deleteRow by remember { mutableStateOf<SessionRowUi?>(null) }

    DisposableEffect(viewModel) {
        viewModel.start()
        onDispose { viewModel.stop() }
    }

    val context = LocalContext.current
    LaunchedEffect(viewModel, context) {
        viewModel.errors.collect { error ->
            val label = context.getString(
                when (error) {
                    is SessionListError.PinFailed -> R.string.sessions_error_pin
                    is SessionListError.ArchiveFailed -> R.string.sessions_error_archive
                    is SessionListError.RenameFailed -> R.string.sessions_error_rename
                    is SessionListError.DeleteFailed -> R.string.sessions_error_delete
                    is SessionListError.ReopenFailed -> R.string.sessions_error_reopen
                    is SessionListError.ForkFailed -> R.string.sessions_error_fork
                    is SessionListError.MachinesRefreshFailed -> R.string.sessions_error_machines
                },
            )
            // The 409-on-delete conflict gets explicit wording; other messages
            // are hub/server text appended verbatim.
            val message = when {
                error is SessionListError.DeleteFailed && error.stillActive ->
                    context.getString(R.string.sessions_error_delete_active)
                else -> error.message
            }
            snackbarHostState.showSnackbar(message?.let { "$label: $it" } ?: label)
        }
    }

    // Reopen may hand back a superseding id — open whatever the hub returned.
    LaunchedEffect(viewModel) {
        viewModel.reopened.collect { sessionId ->
            viewModel.onSessionOpened(sessionId)
            onOpenSession(sessionId)
        }
    }

    // 系统分享：独立的「选择会话」页（2026-10-25 照微信那套），选好谁就发给谁。
    val intake = pendingShare
    if (intake != null) {
        ShareTargetPicker(
            rows = state.rows.filter { !it.isArchived() },
            sharedText = intake.text,
            sharedFileCount = intake.uris.size,
            onSend = { sessionId, text ->
                appGraph.pendingShare.value = null
                appGraph.pendingShareTarget.value = intake.copy(text = text)
                onOpenSession(sessionId)
            },
            onNewSession = { text ->
                appGraph.pendingShare.value = null
                appGraph.pendingShareNewSession.value = intake.copy(text = text)
                onNewSession?.invoke()
            },
            onCancel = { appGraph.pendingShare.value = null },
        )
    }
    val archivedCountNow = archivedSessionCount(state.rows)
    val archivedShown = archivedCountNow > 0 && (archivedOnly || chatDisplay.value.hideArchived)
    val filterShown = state.machineFilters.any { it.id == state.activeMachineFilter }
    // 有横幅时横幅要让开顶栏，列表就不再额外留顶部内边距；没有横幅时列表自己留，
    // 这样它才能滚到顶栏背后（2026-11-04）。
    val hasBanner = state.isOffline || filterShown || archivedShown

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (hasBanner) Spacer(modifier = Modifier.height(topInset))
            if (state.isOffline) {
                OfflineBanner()
            }

            state.machineFilters.find { it.id == state.activeMachineFilter }?.let { filter ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.sessions_filter_summary, machineFilterLabel(filter)),
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { viewModel.setMachineFilter(null) }) { Text(stringResource(R.string.sessions_clear_filter)) }
                }
            }
            // 归档入口（2026-10-11 曹大人）：只在**真有归档会话**、且它们要么正被
            // 藏着（开关开）要么正被看着（archivedOnly）时出现。没事时不占地方。
            if (archivedShown) {
                ArchivedEntry(
                    count = archivedCountNow,
                    showing = archivedOnly,
                    onClick = { archivedOnly = !archivedOnly },
                )
            }
            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                // 「收纳已归档」：hub 照样返回 archived 会话，这里按开关收起来。
                // [archivedOnly] 压过开关——它就是「把藏起来的翻出来看」那个视图。
                val rows = visibleSessionRows(state.rows, archivedOnly, chatDisplay.value.hideArchived)
                // 首屏从「加载中」变出列表时淡入（2026-11-04）：原来是一帧
                // 硬切，列表「啪」地铺满整屏。淡入只动透明度，不动位置。
                Crossfade(
                    targetState = rows.isEmpty(),
                    animationSpec = tween(Motion.Quick),
                    label = "sessions-content",
                ) { empty ->
                    if (empty) {
                        EmptyState(hasLoaded = state.hasLoaded, isOffline = state.isOffline)
                    } else {
                        SessionRows(
                            rows = rows,
                            timeGroups = chatDisplay.value.sessionTimeGroups,
                            onOpen = { sessionId ->
                                viewModel.onSessionOpened(sessionId)
                                onOpenSession(sessionId)
                            },
                            onLongPress = { sheetRow = it },
                            contentTopPadding = if (hasBanner) androidx.compose.ui.unit.Dp(0f) else topInset,
                        )
                    }
                }
            }
        }
        onNewSession?.let { openNewSession ->
            // 白球 + 阴影（2026-10-09 曹大人定稿）：原来的亮绿圆角方块跟
            // 页面配色不协调。白色球体靠阴影浮起来，加号用常规前景色。
            // 白球 + 强阴影（2026-10-09 二次调整）：离屏幕边远一点（22dp），
            // 抬升拉到 12dp——6dp 在浅灰底上几乎看不出「浮着」。
            // 白球只属于浅色（2026-10-09 定稿）。深色下必须是深色球：
            // 原来写死白色底配 onSurface 图标，深色里就是白底浅灰加号，
            // 图标 1.1:1，基本看不见（2026-11-04 曹大人指出）。
            // 深色里还补一圈 0.5dp 描边——阴影在深底上不显形，靠亮度差和
            // 细线把球从页面上托起来。
            val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
            val ballShape = androidx.compose.foundation.shape.CircleShape
            FloatingActionButton(
                onClick = openNewSession,
                shape = ballShape,
                containerColor = if (darkCanvas) MaterialTheme.colorScheme.surfaceContainerHigh
                else androidx.compose.ui.graphics.Color.White,
                contentColor = MaterialTheme.colorScheme.onSurface,
                elevation = androidx.compose.material3.FloatingActionButtonDefaults.elevation(
                    defaultElevation = 12.dp,
                    pressedElevation = 6.dp,
                ),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 22.dp, bottom = 26.dp)
                    .then(
                        if (darkCanvas) Modifier.border(
                            0.5.dp, MaterialTheme.colorScheme.outlineVariant, ballShape,
                        ) else Modifier,
                    ),
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = stringResource(R.string.new_session_fab),
                )
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

    sheetRow?.let { row ->
        SessionActionsSheet(
            row = row,
            onDismiss = { sheetRow = null },
            onSetPinMode = { mode ->
                viewModel.setPinMode(row.id, mode)
                sheetRow = null
            },
            onArchive = {
                viewModel.archiveSession(row.id)
                sheetRow = null
            },
            onRename = {
                renameRow = row
                sheetRow = null
            },
            onReopen = {
                viewModel.reopenSession(row.id)
                sheetRow = null
            },
            onDelete = {
                deleteRow = row
                sheetRow = null
            },
            onFork = {
                viewModel.forkSession(row.id)
                sheetRow = null
            },
        )
    }
    renameRow?.let { row ->
        RenameSessionDialog(
            initialName = row.summary.metadata?.name ?: row.title,
            onConfirm = { name ->
                viewModel.renameSession(row.id, name)
                renameRow = null
            },
            onDismiss = { renameRow = null },
        )
    }
    deleteRow?.let { row ->
        DeleteSessionDialog(
            sessionTitle = row.title,
            onConfirm = {
                viewModel.deleteSession(row.id)
                deleteRow = null
            },
            onDismiss = { deleteRow = null },
        )
    }
}

// ------------------------------------------------------------------ list --

/**
 * 会话行的增删/排序动画（2026-10-09）：新会话淡入滑入、归档滑出、置顶换位。
 * 只动 alpha/位移，200ms，走 [Motion] 一套 token。
 */
@Composable
private fun androidx.compose.foundation.lazy.LazyItemScope.sessionRowAnimation(): Modifier = Modifier.animateItem(
    fadeInSpec = app.hapi.companion.ui.theme.Motion.spec(app.hapi.companion.ui.theme.Motion.Short),
    placementSpec = app.hapi.companion.ui.theme.Motion.spec(app.hapi.companion.ui.theme.Motion.Short),
    fadeOutSpec = app.hapi.companion.ui.theme.Motion.spec(app.hapi.companion.ui.theme.Motion.Short),
)

@Composable
private fun SessionRows(
    rows: List<SessionRowUi>,
    timeGroups: Boolean,
    onOpen: (String) -> Unit,
    onLongPress: (SessionRowUi) -> Unit,
    contentTopPadding: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(0f),
    onOpenOrchestrationSettings: (() -> Unit)? = null,
) {
    // The sort contract puts globalPinned/pinned rows first; the boundary
    // index is where the pinned section ends.
    // 置顶段要把「置顶父会话名下的子会话」也算进去（2026-11-05）：子会话自己
    // 通常不置顶，但它是紧跟在父会话后面排的，切段时不能被甩到时间分组里。
    val pinnedIds = rows
        .filter { it.summary.globalPinned == true || it.summary.pinned == true }
        .mapTo(HashSet()) { it.id }
    val pinnedCount = rows.takeWhile { row ->
        row.summary.globalPinned == true ||
            row.summary.pinned == true ||
            row.summary.metadata?.parentSessionId in pinnedIds
    }.size
    val rest = rows.drop(pinnedCount)
    val groups = if (timeGroups && rest.isNotEmpty()) {
        remember(rest) { groupSessionsByTime(rest) }
    } else {
        emptyList()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        // 顶栏是浮层：列表从屏幕顶上开始，用 contentPadding 让出顶栏，
        // 这样滚动时行会从顶栏背后穿过去（2026-11-04）。
        contentPadding = androidx.compose.foundation.layout.PaddingValues(top = contentTopPadding),
    ) {
        if (pinnedCount > 0) {
            item(key = "header-pinned") { SectionHeader(stringResource(R.string.sessions_section_pinned)) }
        }
        items(rows.take(pinnedCount), key = { it.id }) { row ->
            SessionRow(row, onOpen = onOpen, onLongPress = onLongPress, modifier = sessionRowAnimation(), onOpenOrchestrationSettings = onOpenOrchestrationSettings)
        }
        if (pinnedCount in 1 until rows.size) {
            item(key = "divider-pinned") {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                if (groups.isEmpty()) SectionHeader(stringResource(R.string.sessions_section_sessions))
            }
        }
        if (groups.isNotEmpty()) {
            groups.forEach { group ->
                item(key = "header-${group.key}") {
                    SectionHeader(stringResource(group.labelRes))
                }
                items(group.rows, key = { it.id }) { row ->
                    SessionRow(row, onOpen = onOpen, onLongPress = onLongPress, modifier = sessionRowAnimation(), onOpenOrchestrationSettings = onOpenOrchestrationSettings)
                }
            }
        } else {
            items(rest, key = { it.id }) { row ->
                SessionRow(row, onOpen = onOpen, onLongPress = onLongPress, modifier = sessionRowAnimation(), onOpenOrchestrationSettings = onOpenOrchestrationSettings)
            }
        }
    }
}

// -------------------------------------------------------------- grouping --

/** Today / yesterday / last 7 days / older. */
private data class TimeGroup(val key: String, val labelRes: Int, val rows: List<SessionRowUi>)

/**
 * Buckets the (already-sorted) non-pinned rows by their `updatedAt` local
 * date. Group order is fixed; within a group the list's own sort prevails.
 */
private fun groupSessionsByTime(rows: List<SessionRowUi>): List<TimeGroup> {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    fun bucket(updatedAt: Long): Int {
        val date = Instant.ofEpochMilli(updatedAt).atZone(zone).toLocalDate()
        return when {
            date.isEqual(today) -> 0
            date.isEqual(today.minusDays(1)) -> 1
            date.isAfter(today.minusDays(7)) -> 2
            else -> 3
        }
    }
    val labels = intArrayOf(
        R.string.sessions_group_today,
        R.string.sessions_group_yesterday,
        R.string.sessions_group_week,
        R.string.sessions_group_earlier,
    )
    val keys = arrayOf("today", "yesterday", "week", "earlier")
    val grouped = rows.groupBy { bucket(it.summary.updatedAt) }
    return (0..3).mapNotNull { index ->
        grouped[index]?.takeIf { it.isNotEmpty() }?.let { TimeGroup(keys[index], labels[index], it) }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        // 标题语义：读屏可用「标题间跳转」直接翻到今天/昨天/更早分组。
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .semantics { heading() },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SessionRow(
    row: SessionRowUi,
    onOpen: (String) -> Unit,
    onLongPress: (SessionRowUi) -> Unit,
    modifier: Modifier = Modifier,
    /** 只有「调度中」的父会话行会用到：点这行小字去子会话设置。 */
    onOpenOrchestrationSettings: (() -> Unit)? = null,
) {
    val summary = row.summary
    // 「未读」（字重）与「离线」（整行半透明）原本是纯视觉表达，读屏完全
    // 感知不到；这里补成语义状态。长按菜单（置顶/改名/归档/删除）在
    // TalkBack 下长按手势被系统占用、根本够不着，所以暴露成自定义操作，
    // 读屏菜单里就能直接触发。
    val status = row.status()
    val rowState = buildList {
        add(
            stringResource(
                when (status) {
                    SessionStatus.NeedsAction -> R.string.session_status_needs_action
                    SessionStatus.Working -> R.string.session_row_running
                    SessionStatus.Unread -> R.string.session_row_unread
                    SessionStatus.Idle -> R.string.session_row_read
                },
            ),
        )
        // 「离线」是另一条轴，和内容状态可以同时成立。
        if (!summary.active) add(stringResource(R.string.session_row_offline))
        // 编排关系也要念出来，否则读屏用户完全不知道谁是谁派出来的。
        row.parentName?.let { add(stringResource(R.string.session_row_spawned_by, it)) }
        if (row.runningChildren > 0) {
            add(stringResource(R.string.session_row_children_running, row.runningChildren))
        }
    }.joinToString("，")
    val actionsLabel = stringResource(R.string.chat_session_actions)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { onOpen(row.id) },
                onLongClick = { onLongPress(row) },
            )
            .semantics(mergeDescendants = true) {
                if (rowState.isNotEmpty()) stateDescription = rowState
                customActions = listOf(
                    CustomAccessibilityAction(actionsLabel) { onLongPress(row); true },
                )
            }
            // 8dp keeps the old content-to-gap rhythm: rows shrank from three
            // text lines to two, and the unchanged 10dp read as oversized
            // gaps between the now-shorter items (device feedback).
            // 子会话往右缩进一层（2026-11-05），最多三层。层级只影响左边距，
            // 不改排序——会话还是按时间/置顶排，关系靠缩进和那行小字表达。
            .padding(
                start = (20 + 16 * row.depth.coerceIn(0, 3)).dp,
                end = 20.dp,
                top = 10.dp,
                bottom = 10.dp,
            )
            // Dimming expresses "disconnected" (web parity): connected is the
            // resting state here, so only the exception gets marked — no
            // per-row presence dot.
            .alpha(if (summary.active) 1f else 0.5f),
    ) {
        // 极简两行（微信风格，2026-10-08 定稿）：左「头像」= agent 火花图标，
        // 中「标题 / 路径」，右「时间 / 状态（未读·需要授权）」。原来的灰色
        // 消息预览行按用户要求去掉。
        Row(verticalAlignment = Alignment.CenterVertically) {
            AgentFlavorIcon(row.flavor, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = row.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (row.unread) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                val orchestration = buildList {
                    row.parentName?.let { add(stringResource(R.string.session_row_spawned_by, it)) }
                    if (row.runningChildren > 0) {
                        add(stringResource(R.string.session_row_children_running, row.runningChildren))
                    }
                }.joinToString(" · ")
                if (orchestration.isNotEmpty()) {
                    val canOpenSettings = row.runningChildren > 0 && onOpenOrchestrationSettings != null
                    Text(
                        text = orchestration,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (row.runningChildren > 0) {
                            MaterialTheme.hapiSemantic.running
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (canOpenSettings) {
                            Modifier.clickable { onOpenOrchestrationSettings?.invoke() }
                        } else {
                            Modifier
                        },
                    )
                }
                MetaLine(row)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = localizedRelativeAge(summary.updatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // 状态只占右边这一列，和时间上下排。运行中不再和时间挤一行：
                // 挤在一起时「转圈 + 未读胶囊」会同时出现，分不清在跑还是跑完了。
                SessionStatusLabel(row)
            }
        }
    }
}

/**
 * 右侧状态列：**一次只表达一件事**（见 [SessionStatus]）。
 *
 * - 需要处理：警示橙胶囊，写清等你做什么；
 * - 正在回复：蓝色小转圈 + 「运行中」；
 * - 未读：主色胶囊「未读」。用主色不用错误红——红是留给失败的，
 *   一屏七八个红胶囊会读成「全出错了」；
 * - 已读：什么都不画，空着就是正常。
 *
 * todo 进度是另一条信息，接在状态下面，不影响这四档。
 */
@Composable
private fun SessionStatusLabel(row: SessionRowUi) {
    val summary = row.summary
    when (row.status()) {
        SessionStatus.NeedsAction -> StatusPill(
            text = pendingLabel(row),
            background = MaterialTheme.hapiSemantic.attention,
            foreground = MaterialTheme.hapiSemantic.onAttention,
        )
        SessionStatus.Working -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(12.dp)
                    .testTag("session-running"),
                strokeWidth = 2.dp,
                color = MaterialTheme.hapiSemantic.running,
            )
            Text(
                text = stringResource(R.string.session_row_running),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapiSemantic.running,
            )
        }
        // 未读用一个圆点，不用文字胶囊：一屏七八个胶囊会把列表压满。
        // 读屏照旧从行的 stateDescription 里听到「未读」，圆点本身不建语义节点。
        SessionStatus.Unread -> Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(9.dp)
                .background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape),
        )
        SessionStatus.Idle -> Unit
    }
    summary.todoProgress?.let { progress ->
        Text(
            text = "☑ ${progress.completed}/${progress.total}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/**
 * 「等你处理」那句怎么说。多条时只说数量——「3 项待处理」比「3 · 等你批准 bash」
 * 短，也确实更接近用户要做的事（有三件事等着，不是三件事同一个工具）。
 */
@Composable
private fun pendingLabel(row: SessionRowUi): String {
    val summary = row.summary
    val pending = summary.pendingRequestsCount
    if (pending > 1) return stringResource(R.string.sessions_badge_pending_count, pending)
    val needsInput = summary.pendingRequestKinds.contains("input") &&
        !summary.pendingRequestKinds.contains("permission")
    return when {
        needsInput -> stringResource(R.string.sessions_badge_needs_input)
        summary.pendingRequests.isNotEmpty() ->
            stringResource(R.string.sessions_badge_approve, summary.pendingRequests.first().tool)
        else -> stringResource(R.string.sessions_badge_pending)
    }
}

/** 状态色块（微信未读那种一眼可见的小徽章）。最宽 156：工具名再长也不许把标题挤没。 */
@Composable
private fun StatusPill(text: String, background: Color, foreground: Color) {
    PlainSurface(
        color = background,
        contentColor = foreground,
        shape = RoundedCornerShape(999.dp),
        modifier = Modifier.widthIn(max = 156.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

// `project · worktree · machine`, composed in the ViewModel (machine only
// when it disambiguates) — the row just renders it.
@Composable
private fun MetaLine(row: SessionRowUi) {
    val parts = listOfNotNull(row.meta, row.machine?.let { machineFilterLabel(it) }).toMutableList()
    // 「离线」写在副标题末尾：光靠整行淡化不够——低对比度下看不出来，
    // 读屏也只能靠语义；写出来两个通道都有。
    if (!row.summary.active) parts += stringResource(R.string.session_row_offline)
    val meta = parts.joinToString(" · ").takeIf { it.isNotEmpty() } ?: return
    Text(
        text = meta,
        // bodySmall, not labelSmall: as the row's only secondary line the
        // meta carries the project scan key — label tracking (0.5sp at 11sp)
        // reads stringy on path-like text (web parity: title 14 / meta 12).
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun OfflineBanner() {
    PlainSurface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(R.string.sessions_offline_banner),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun EmptyState(hasLoaded: Boolean, isOffline: Boolean) {
    val loading = !hasLoaded && !isOffline
    // verticalScroll 让下拉刷新在没有内容时也能用。
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        app.hapi.companion.ui.components.EmptyView(
            icon = when {
                loading -> androidx.compose.material.icons.Icons.Filled.Refresh
                isOffline -> androidx.compose.material.icons.Icons.Filled.Warning
                else -> androidx.compose.material.icons.Icons.Filled.List
            },
            title = stringResource(
                when {
                    loading -> R.string.sessions_empty_loading_title
                    isOffline -> R.string.sessions_empty_offline_title
                    else -> R.string.sessions_empty_title
                },
            ),
            message = stringResource(
                when {
                    loading -> R.string.sessions_empty_loading_hint
                    isOffline -> R.string.sessions_empty_offline_hint
                    else -> R.string.sessions_empty_hint
                },
            ),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionActionsSheet(
    row: SessionRowUi,
    onDismiss: () -> Unit,
    onSetPinMode: (PinMode) -> Unit,
    onArchive: () -> Unit,
    onRename: () -> Unit,
    onReopen: () -> Unit,
    onDelete: () -> Unit,
    onFork: () -> Unit,
) {
    val summary = row.summary
    ModalBottomSheet(onDismissRequest = onDismiss) {
        // 弹窗一打开内容就齐，稳定后补一次读屏缓存重建。见 A11yCacheRepair。
        A11yCacheRepair()
        Text(
            text = row.title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        HorizontalDivider()
        if (summary.pinned == true || summary.globalPinned == true) {
            SheetAction(stringResource(R.string.sessions_action_unpin)) { onSetPinMode(PinMode.None) }
        }
        if (summary.pinned != true) {
            SheetAction(stringResource(R.string.sessions_action_pin_project)) { onSetPinMode(PinMode.Project) }
        }
        if (summary.globalPinned != true) {
            SheetAction(stringResource(R.string.sessions_action_pin_global)) { onSetPinMode(PinMode.Global) }
        }
        SheetAction(stringResource(R.string.sessions_action_rename), onClick = onRename)
        // 分叉：复制整个会话，原会话不动。
        //
        // 这里**不按能力位藏**——会话列表拿到的 `SessionSummaryMetadata` 里根本没有
        // `capabilities`（那是会话详情才有的字段，hub 的 summary 不带），按 flavor 猜又
        // 会冤枉 codex/pi 这类运行时探测的 flavor。所以一律显示，真不支持时 hub 回 409，
        // 走 [SessionListError.ForkFailed] 的明确提示。
        SheetAction(stringResource(R.string.sessions_action_fork), onClick = onFork)
        if (!summary.active) {
            SheetAction(stringResource(R.string.sessions_action_reopen), onClick = onReopen)
        }
        SheetAction(stringResource(R.string.sessions_action_archive), destructive = true, onClick = onArchive)
        SheetAction(stringResource(R.string.sessions_action_delete), destructive = true, onClick = onDelete)
        Spacer(modifier = Modifier.size(16.dp))
    }
}

/**
 * 归档会话入口（2026-10-11 曹大人定）。
 *
 * 排版刻意**比列表标题低一档**：`labelSmall` + 次要色（onSurfaceVariant），而标题
 * 用的是 titleMedium。它是入口不是标题，跟标题一样大就把层级搞平了。
 *
 * [showing] = 现在正看着归档列表，这时它变成「返回全部会话」。
 */
@Composable
internal fun ArchivedEntry(count: Int, showing: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("sessions-archived-entry"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = if (showing) {
                stringResource(R.string.sessions_archived_back)
            } else {
                stringResource(R.string.sessions_archived_entry, count)
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SheetAction(text: String, destructive: Boolean = false, onClick: () -> Unit) {    ListItem(
        headlineContent = {
            Text(
                text = text,
                color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified,
            )
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

// -------------------------------------------------------------- preview --

private fun previewRow(
    id: String,
    title: String,
    active: Boolean = false,
    thinking: Boolean = false,
    unread: Boolean = false,
    pinned: Boolean = false,
    pending: Int = 0,
    todo: TodoProgress? = null,
): SessionRowUi = SessionRowUi(
    summary = SessionSummary(
        id = id,
        active = active,
        thinking = thinking,
        activeAt = 0,
        updatedAt = System.currentTimeMillis() - 300_000,
        pinned = pinned,
        metadata = SessionSummaryMetadata(
            path = "/data/github/hapi",
            flavor = "claude",
            summary = SummaryText("Porting the session list to Compose"),
        ),
        todoProgress = todo,
        pendingRequestsCount = pending,
        pendingRequestKinds = if (pending > 0) listOf("permission") else emptyList(),
        pendingRequests = if (pending > 0) {
            listOf(PendingRequest(id = "r1", kind = "permission", tool = "Bash", since = 0))
        } else {
            emptyList()
        },
    ),
    title = title,
    subtitle = "Porting the session list to Compose",
    meta = "github/hapi · devbox",
    flavor = "claude",
    unread = unread,
)

@Preview(showBackground = true)
@Composable
private fun SessionRowsPreview() {
    HapiTheme {
        Surface {
            SessionRows(
                rows = listOf(
                    previewRow("s1", "Pinned build fix", pinned = true),
                    previewRow("s2", "Session list UI", active = true, thinking = true, unread = true, todo = TodoProgress(3, 5)),
                    previewRow("s3", "Fixture sweep", active = true, pending = 2),
                    previewRow("s4", "Old research"),
                ),
                timeGroups = false,
                onOpen = {},
                onLongPress = {},
            )
        }
    }
}
