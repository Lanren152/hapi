package app.hapi.companion.feature.sessions

import app.hapi.companion.ui.components.HapiSnackbarHost
import app.hapi.companion.ui.components.HapiListGroupHeader
import app.hapi.companion.ui.components.HapiTone
import app.hapi.companion.ui.components.HapiStatusPill
import android.animation.ValueAnimator
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.withTimeoutOrNull

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import app.hapi.companion.feature.home.RunnerSkewBanner
import app.hapi.companion.feature.home.RunnerSkewDialog
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.LocalHapiPageHazeState
import app.hapi.companion.ui.components.hapiPageHazeSource
import app.hapi.companion.ui.components.softShadowTwoLayer
import app.hapi.companion.ui.components.HapiSearchField
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import app.hapi.companion.ui.components.HapiModalBottomSheet
import app.hapi.companion.ui.components.SheetAction
import app.hapi.companion.ui.components.SheetActionEmphasis
import app.hapi.companion.ui.components.SheetActionGroup
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import kotlin.math.floor
import kotlin.math.roundToInt
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hapi.companion.R
import app.hapi.companion.feature.chat.titleRes
import app.hapi.companion.ui.theme.LocalAmbientMotion
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.di.LocalAppGraph
import app.hapi.companion.feature.settings.ChatDisplaySettings
import app.hapi.companion.feature.shared.InlineLoading
import app.hapi.companion.feature.shared.rememberPageTitleFocus
import app.hapi.companion.ui.components.A11yCacheRepair
import app.hapi.companion.ui.components.AgentFlavorIcon
import app.hapi.protocol.catalog.Flavors
import app.hapi.companion.ui.components.PillTabs
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.spacing
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.companion.ui.theme.hapiLiquidGlass
import app.hapi.companion.ui.theme.hapiCardLift
import app.hapi.companion.ui.theme.hapiActionGlow
import app.hapi.companion.ui.theme.hapiFloatingChipBorder
import app.hapi.companion.ui.theme.hapiFloatingChipColor
import app.hapi.companion.ui.theme.hapiGlassMaterial
import app.hapi.companion.ui.theme.hapiGrainBrush
import app.hapi.companion.ui.theme.hapiLensRegion
import app.hapi.companion.ui.theme.hapiLensRects
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.companion.ui.theme.radii
import app.hapi.protocol.wire.AttachedJob
import app.hapi.protocol.wire.PendingRequest
import app.hapi.protocol.wire.SessionListSort
import app.hapi.protocol.wire.SessionSummary
import app.hapi.protocol.wire.SessionSummaryMetadata
import app.hapi.protocol.wire.SummaryText
import app.hapi.protocol.wire.TodoProgress
import app.hapi.protocol.wire.formatCompactElapsed
import app.hapi.protocol.wire.formatJobQuantity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 折叠状态是 Set，Bundle 原生没有这个类型；存成字符串列表，会话 id 不含逗号。
 * 用 listSaver 不是为了跨进程还原得漂亮，而是别让一次转屏把用户刚收起的树弹开。
 */
private val CollapsedSessionIdsSaver =
    androidx.compose.runtime.saveable.listSaver<Set<String>, String>(
        save = { it.toList() },
        restore = { it.toSet() },
    )

/**
 * 会话页头部有没有静态内容（2026-12-13）。
 *
 * 有静态头部（机器健康卡、筛选 chip、横幅、搜索条）时列表被挤在头部下面，
 * 不会再从顶栏背后穿过：顶栏遮罩只用短短一段过渡，内容也从羽化段之后开始，
 * 机器块和 chip 不会被洗淡。没有静态头部时列表直接滚到顶栏背后，维持原来
 * 的长羽化。HomeScreen 用它决定顶栏遮罩，SessionListScreen 用它决定间距，
 * 两处必须同一口径。
 */
internal fun sessionListHasStaticHeader(
    state: SessionListUiState,
    searchOpen: Boolean,
    hideArchived: Boolean,
): Boolean {
    val archivedOnly = state.statusFilter == SessionListStatus.Archived
    val archivedShown = state.archivedTotalCount > 0 && (archivedOnly || hideArchived)
    val filterShown = state.machineFilters.any { it.id == state.activeMachineFilter }
    val machineHealthShown = !state.hasMachineFilters && state.machineFilters.singleOrNull()?.health != null
    return state.isOffline || filterShown || archivedShown || searchOpen || machineHealthShown
}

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
    /** 跨会话搜索命中：打开会话并滚到 messageId。 */
    onOpenSessionAt: ((sessionId: String, messageId: String) -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** Shows the "+" FAB (new-session form, B-M3d) when non-null. */
    onNewSession: (() -> Unit)? = null,
    /** 顶栏浮层的高度：列表用它做 contentPadding，行才会从顶栏背后穿过去。 */
    topInset: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(0f),
    /** 「调度中 · N 个子任务」点一下去子会话设置（2026-11-05 深链）。 */
    onOpenOrchestrationSettings: (() -> Unit)? = null,
    /** 搜索条是否展开（由顶栏放大镜控制）。 */
    searchOpen: Boolean = false,
    /** 当前搜索词；由列表外持有，保证输入不经过异步状态回环。 */
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    /** 关闭或清空搜索：两个动作都收起搜索条。 */
    onCloseSearch: () -> Unit = {},
    /** 会话标记：管家 / 任务会话（2026-11-25）。 */
    sessionTags: Map<String, SessionTag> = emptyMap(),
    /** 多选模式（2026-12-08）：状态由首页持有，开关和动作都在顶栏。 */
    selectionMode: Boolean = false,
    selectedIds: Set<String> = emptySet(),
    onSelectionChange: (Set<String>) -> Unit = {},
    onExitSelection: () -> Unit = {},
    onArchiveSelection: (List<String>) -> Unit = {},
    onDeleteSelection: (List<String>) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsState()
    val searchScope by viewModel.searchScope.collectAsState()
    val contentSearch by viewModel.contentSearch.collectAsState()
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val chatDisplay = LocalAppGraph.current.chatDisplayPrefs.settings
        .collectAsState(initial = ChatDisplaySettings())
    // 系统分享进来的内容：非空时列表顶上给一条横幅。
    // 注意：CompositionLocal.current 是 @Composable 的，不能直接在回调 lambda 里读。
    val appGraph = LocalAppGraph.current
    val pendingShare by appGraph.pendingShare.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var sheetRow by remember { mutableStateOf<SessionRowUi?>(null) }
    // 多选：勾父会话要连整棵子树一起（2026-12-08）。子树从当前列表算，
    // 父会话删/归档时不会留下指向不存在父级的子会话。
    val selectionSubtrees = remember(state.rows) {
        val childrenByParent = state.rows.groupBy { it.summary.metadata?.parentSessionId }
        val map = HashMap<String, List<String>>()
        for (row in state.rows) {
            val out = mutableListOf<String>()
            val seen = mutableSetOf<String>()
            val stack = ArrayDeque(childrenByParent[row.id].orEmpty())
            while (stack.isNotEmpty()) {
                val child = stack.removeFirst()
                if (!seen.add(child.id)) continue
                out += child.id
                stack.addAll(childrenByParent[child.id].orEmpty())
            }
            map[row.id] = out
        }
        map
    }
    val selectionState = if (selectionMode) {
        SessionSelectionState(
            selectedIds = selectedIds,
            subtreeCount = { id -> selectionSubtrees[id].orEmpty().size },
            toggle = { row ->
                val ids = listOf(row.id) + selectionSubtrees[row.id].orEmpty()
                onSelectionChange(
                    if (row.id in selectedIds) selectedIds - ids.toSet() else selectedIds + ids,
                )
            },
        )
    } else {
        null
    }
    // 「我就要看归档」的临时视图（2026-10-11 曹大人）：收纳开关一开，归档会话就再也
    // 没有入口——这里给它们留一条随时能回来的路。**不动持久化的开关**，只是这一屏的
    // 视图状态，退出列表页就复位（2026-11-22 起和筛选面板的 Show=已归档 共用同一状态）。
    val archivedOnly = state.statusFilter == SessionListStatus.Archived
    fun setArchivedOnly(on: Boolean) {
        viewModel.setStatusFilter(if (on) SessionListStatus.Archived else SessionListStatus.All)
    }
    // 归档视图是列表里的一个状态，不是独立路由。不接返回键的话，
    // 系统会直接把 App 退掉（2026-11-05 曹大人报）。
    BackHandler(enabled = archivedOnly) { setArchivedOnly(false) }
    var renameRow by remember { mutableStateOf<SessionRowUi?>(null) }
    var deleteRow by remember { mutableStateOf<SessionRowUi?>(null) }
    /** 有子会话时，归档先弹范围选择（2026-11-15）。 */
    var archiveRow by remember { mutableStateOf<SessionRowUi?>(null) }
    /** 归档批量清理面板（2026-12-01）。 */
    var cleanupOpen by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(viewModel) {
        viewModel.start()
        onDispose { viewModel.stop() }
    }

    val context = LocalContext.current
    LaunchedEffect(viewModel, context) {
        viewModel.errors.collect { error ->
            val label = when (error) {
                is SessionListError.ArchiveCascadeFailed -> context.getString(
                    R.string.sessions_error_archive_cascade,
                    error.done,
                    error.total,
                    error.failedTitle,
                )
                is SessionListError.DeleteCascadeFailed -> context.getString(
                    R.string.sessions_error_delete_cascade,
                    error.done,
                    error.total,
                    error.failedTitle,
                )
                is SessionListError.DeleteBatchFinished -> context.getString(
                    R.string.sessions_cleanup_result,
                    error.deleted,
                    error.skipped,
                    error.failed,
                )
                else -> context.getString(
                    when (error) {
                        is SessionListError.PinFailed -> R.string.sessions_error_pin
                        is SessionListError.ProtectFailed -> R.string.sessions_error_protect
                        is SessionListError.ArchiveFailed -> if (error.stillActive) {
                            R.string.sessions_error_archive_active
                        } else {
                            R.string.sessions_error_archive
                        }
                        is SessionListError.RenameFailed -> R.string.sessions_error_rename
                        is SessionListError.DeleteFailed -> R.string.sessions_error_delete
                        is SessionListError.ReopenFailed -> R.string.sessions_error_reopen
                        is SessionListError.ForkFailed -> R.string.sessions_error_fork
                        is SessionListError.ForkBusy -> R.string.sessions_error_fork_busy
                        is SessionListError.MachinesRefreshFailed -> R.string.sessions_error_machines
                        else -> R.string.sessions_error_archive
                    },
                )
            }
            // The 409-on-delete conflict gets explicit wording; other messages
            // are hub/server text appended verbatim.
            val message = when {
                error is SessionListError.DeleteFailed && error.stillActive ->
                    context.getString(R.string.sessions_error_delete_active)
                // 运行中的归档失败已经换成了人话，不再拼服务端原文。
                error is SessionListError.ArchiveFailed && error.stillActive -> null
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
    // 归档入口的计数按全量算：搜索或日期筛选不该让「已归档 · N」变少。
    val archivedCountNow = state.archivedTotalCount
    val archivedShown = archivedCountNow > 0 && (archivedOnly || chatDisplay.value.hideArchived)
    val contentMode = searchScope == SessionSearchScope.Content
    val contentSearchActive = contentMode && searchQuery.trim().length >= 2
    val searchActive = searchQuery.isNotBlank() && !contentMode
    // 单机健康卡也是列表上方的静态内容（2026-12-13）：它自己不会滚动，
    // 必须和横幅一样让开顶栏，不然会整块压到遮罩底下。
    val machineHealthShown = !state.hasMachineFilters && state.machineFilters.singleOrNull()?.health != null
    // 搜索条展开时它自己就是列表上方的第一块内容，同样要把顶栏高度让出来。
    val hasHeader = sessionListHasStaticHeader(state, searchOpen, chatDisplay.value.hideArchived)
    // 「收纳已归档」：hub 照样返回 archived 会话，这里按开关收起来。
    // [archivedOnly] 压过开关——它就是「把藏起来的翻出来看」那个视图。
    // 搜索时归档会话也要能搜到（2026-11-05）：未归档在上、已归档在下，
    // 不再要求先点进「已归档」视图。归档视图本身优先，此时不拆段。
    val splitArchived = searchActive && !archivedOnly
    val baseRows = if (splitArchived) {
        state.rows
    } else {
        visibleSessionRows(state.rows, archivedOnly, chatDisplay.value.hideArchived)
    }
    val rows = if (splitArchived) baseRows.filterNot { it.isArchived() } else baseRows
    val archivedRows = if (splitArchived) baseRows.filter { it.isArchived() } else emptyList()

    // 折叠状态分两份：用户手动收起/展开，按 hub 持久化（2026-11-11）。
    // 之前用 rememberSaveable，冷启动就丢，正在跑的组每次进 App 又自动展开。
    val userCollapsed by viewModel.collapsedGroups.collectAsState()
    val userExpanded by viewModel.expandedGroups.collectAsState()
    // 归档视图里按父会话收纳的展开状态；默认全收起。
    var expandedArchiveGroups by rememberSaveable(viewModel, stateSaver = CollapsedSessionIdsSaver) {
        mutableStateOf(emptySet<String>())
    }
    // 父子关系只从这一屏看得见的行里推。父行被日期/机器筛选掉时，它的折叠
    // 不该继续藏孩子——否则孩子凭空消失，屏幕上却找不到能展开的父行。
    val baseIds = remember(baseRows) { baseRows.mapTo(HashSet()) { it.id } }
    val parentById = remember(baseRows) {
        baseRows.associate { it.id to it.summary.metadata?.parentSessionId }
    }
    val childCounts = remember(baseRows) {
        baseRows.groupingBy { it.summary.metadata?.parentSessionId }.eachCount()
    }
    val attentionParents = remember(baseRows, childCounts) {
        baseRows.filter { row ->
            (childCounts[row.id] ?: 0) > 0 &&
                // 只有「等你处理 / 未读」自动展开；运行中的组保持收起，
                // 父行那行「调度中 · N 个子任务」已经说明它在跑（2026-11-11 曹大人）。
                (row.waitingChildren > 0 || row.unreadChildren > 0)
        }.mapTo(HashSet()) { it.id }
    }
    fun isGroupExpanded(id: String): Boolean = when {
        id in userExpanded -> true
        id in userCollapsed -> false
        searchActive -> true
        else -> id in attentionParents
    }
    val effectiveCollapsed = remember(
        baseRows, childCounts, userCollapsed, userExpanded, attentionParents, searchActive,
    ) {
        baseRows.filter { row ->
            (childCounts[row.id] ?: 0) > 0 && !isGroupExpanded(row.id)
        }.mapTo(HashSet()) { it.id }
    }
    fun toggleGroup(id: String) {
        // 当前是展开的 → 收起；否则展开。
        viewModel.setGroupCollapsed(id, collapsed = id !in effectiveCollapsed)
    }

    // 找一个行“最外层、且当前可见”的已折叠祖先。折多层时只有最外层那行
    // 是可见的，计数必须挂到它身上，不能挂到已经被藏起来的中间层。
    fun foldOwner(row: SessionRowUi): String? {
        var parentId = row.summary.metadata?.parentSessionId
        var owner: String? = null
        val seen = HashSet<String>()
        seen.add(row.id)
        while (parentId != null && seen.add(parentId)) {
            if (parentId in effectiveCollapsed && parentId in baseIds) owner = parentId
            parentId = parentById[parentId]
        }
        return owner
    }

    val hiddenIds: Set<String> = if (effectiveCollapsed.isEmpty()) {
        emptySet()
    } else {
        baseRows.filter { foldOwner(it) != null }.mapTo(HashSet()) { it.id }
    }
    // 归档视图有自己的分组展开状态，不能再套首页树的折叠隐藏；否则默认折叠
    // 会把归档子会话提前吃掉，分组里只剩父行。
    val rowsVisible = if (archivedOnly) {
        rows
    } else if (hiddenIds.isEmpty()) {
        rows
    } else {
        rows.filterNot { it.id in hiddenIds }
    }
    val archivedVisible = if (hiddenIds.isEmpty()) {
        archivedRows
    } else {
        archivedRows.filterNot { it.id in hiddenIds }
    }
    // ---- 列表增删动效（M-21）------------------------------------------------
    // 筛选/排序不重画整块：key 不变的行由 animateItem 平移插值；新行从 55%
    // 高度长到 100%；移除行在旧位置收缩淡出（淡出由这里接管，避免和
    // LazyColumn 自带淡出叠成两层）。三条都走 Motion.Short，同一条时间线。
    val rowMotionEnabled = LocalAmbientMotion.current && ValueAnimator.areAnimatorsEnabled()
    var growRowIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var removedRowGhosts by remember { mutableStateOf<List<RemovedRowGhost>>(emptyList()) }
    val rowBoundsById = remember { mutableStateMapOf<String, Rect>() }
    var previousVisibleRows by remember { mutableStateOf<List<SessionRowUi>>(emptyList()) }
    var previousArchivedOnly by remember { mutableStateOf(archivedOnly) }
    val visibleRowsNow = remember(rowsVisible, archivedVisible) { rowsVisible + archivedVisible }
    LaunchedEffect(visibleRowsNow, rowMotionEnabled, archivedOnly, contentMode) {
        val previous = previousVisibleRows
        previousVisibleRows = visibleRowsNow
        val modeChanged = previousArchivedOnly != archivedOnly
        previousArchivedOnly = archivedOnly
        // 首屏、减弱动效、进出归档视图、内容搜索模式：不补增删动画。
        if (previous.isEmpty() || !rowMotionEnabled || modeChanged || contentMode) {
            growRowIds = emptySet()
            removedRowGhosts = emptyList()
            return@LaunchedEffect
        }
        val previousIds = previous.mapTo(HashSet()) { it.id }
        val currentIds = visibleRowsNow.mapTo(HashSet()) { it.id }
        val removed = previous.filter { it.id !in currentIds }
        if (removed.isNotEmpty()) {
            removedRowGhosts = removed.mapNotNull { row ->
                rowBoundsById[row.id]?.let { bounds -> RemovedRowGhost(row, bounds) }
            }
        }
        rowBoundsById.keys.retainAll(currentIds)
        val added = currentIds - previousIds
        if (added.isNotEmpty()) growRowIds = growRowIds + added
    }
    LaunchedEffect(removedRowGhosts) {
        if (removedRowGhosts.isNotEmpty()) {
            delay(Motion.Short + 40L)
            removedRowGhosts = emptyList()
        }
    }
    LaunchedEffect(growRowIds) {
        if (growRowIds.isNotEmpty()) {
            delay(Motion.Short + 80L)
            growRowIds = emptySet()
        }
    }

    // 搜索时折掉命中行，不能让人以为“没结果”：父行小字要报出被折掉的
    // 命中数。只数真正命中搜索的行；父行作为上下文被补进来以及更深层的
    // 祖先行都不算结果，否则数量会虚高。
    val foldedHits: Map<String, Int> = if (!searchActive || hiddenIds.isEmpty()) {
        emptyMap()
    } else {
        val counts = HashMap<String, Int>()
        baseRows.forEach { row ->
            if (row.id in hiddenIds && row.searchMatched) {
                foldOwner(row)?.let { owner -> counts[owner] = (counts[owner] ?: 0) + 1 }
            }
        }
        counts
    }

    // ---- 长按拖选菜单（S-12）----------------------------------------------
    // 长按不松手 → 菜单贴着行浮起；手指滑到哪项哪项高亮，松手执行；在菜单
    // 外的空白处松手 = 取消。TalkBack 仍走「会话操作」自定义操作 → 底部弹层
    // （那条路径不依赖拖拽，读屏可用）。
    var pressMenu by remember { mutableStateOf<PressMenuUi?>(null) }
    var pressHighlight by remember { mutableStateOf(-1) }
    val pressMenuAnchor = remember { mutableStateOf(Offset.Zero) }
    val pressMenuWidthPx = remember { mutableStateOf(0f) }
    val pressMenuItemsHeightPx = remember { mutableStateOf(0f) }
    val pressLabels = PressMenuLabels(
        unpin = stringResource(R.string.sessions_action_unpin),
        pinProject = stringResource(R.string.sessions_action_pin_project),
        pinGlobal = stringResource(R.string.sessions_action_pin_global),
        protect = stringResource(R.string.sessions_action_protect),
        unprotect = stringResource(R.string.sessions_action_unprotect),
        rename = stringResource(R.string.sessions_action_rename),
        copyReference = stringResource(R.string.sessions_action_copy_reference),
        markUnread = stringResource(R.string.sessions_action_mark_unread),
        fork = stringResource(R.string.sessions_action_fork),
        reopen = stringResource(R.string.sessions_action_reopen),
        archive = stringResource(R.string.sessions_action_archive),
        delete = stringResource(R.string.sessions_action_delete),
    )
    fun copyRowReference(row: SessionRowUi) {
        clipboard.setText(AnnotatedString(sessionReferenceText(row.title, row.id)))
        scope.launch {
            snackbarHostState.showSnackbar(context.getString(R.string.sessions_reference_copied))
        }
    }
    fun archiveRowNow(row: SessionRowUi) {
        if (viewModel.descendantSummary(row.id).total > 0) {
            archiveRow = row
        } else {
            viewModel.archiveSession(row.id)
        }
    }
    fun buildPressOptions(row: SessionRowUi): List<PressMenuOption> {
        val summary = row.summary
        return buildList {
            if (summary.pinned == true || summary.globalPinned == true) {
                add(PressMenuOption(pressLabels.unpin) { viewModel.setPinMode(row.id, PinMode.None) })
            }
            if (summary.pinned != true) {
                add(PressMenuOption(pressLabels.pinProject) { viewModel.setPinMode(row.id, PinMode.Project) })
            }
            if (summary.globalPinned != true) {
                add(PressMenuOption(pressLabels.pinGlobal) { viewModel.setPinMode(row.id, PinMode.Global) })
            }
            if (summary.metadata?.protectedAt != null) {
                add(PressMenuOption(pressLabels.unprotect) { viewModel.setProtected(row.id, false) })
            } else {
                add(PressMenuOption(pressLabels.protect) { viewModel.setProtected(row.id, true) })
            }
            add(PressMenuOption(pressLabels.rename) { renameRow = row })
            add(PressMenuOption(pressLabels.copyReference) { copyRowReference(row) })
            add(PressMenuOption(pressLabels.markUnread) { viewModel.markSessionUnread(row.id) })
            add(PressMenuOption(pressLabels.fork) { viewModel.forkSession(row.id) })
            if (!summary.active) {
                add(PressMenuOption(pressLabels.reopen) { viewModel.reopenSession(row.id) })
            }
            if (!row.isArchived()) {
                add(PressMenuOption(pressLabels.archive, destructive = true) { archiveRowNow(row) })
            }
            add(PressMenuOption(pressLabels.delete, destructive = true) { deleteRow = row })
        }
    }
    val startPressMenu: (SessionRowUi, Rect, Offset) -> Boolean = { row, bounds, touch ->
        val options = buildPressOptions(row)
        if (options.isEmpty()) {
            false
        } else {
            pressMenuAnchor.value = Offset.Zero
            pressMenuWidthPx.value = 0f
            pressMenuItemsHeightPx.value = 0f
            pressMenu = PressMenuUi(row.id, bounds, options, touch)
            pressHighlight = -1
            true
        }
    }
    val movePressMenu: (Offset) -> Unit = { position ->
        pressHighlight = pressMenuIndexAt(
            position = position,
            itemCount = pressMenu?.options?.size ?: 0,
            anchor = pressMenuAnchor.value,
            widthPx = pressMenuWidthPx.value,
            itemsHeightPx = pressMenuItemsHeightPx.value,
        )
    }
    fun closePressMenu() {
        pressMenu = null
        pressHighlight = -1
        pressMenuAnchor.value = Offset.Zero
        pressMenuItemsHeightPx.value = 0f
    }
    fun runPressOption(index: Int) {
        val menu = pressMenu ?: return
        if (index in menu.options.indices) {
            closePressMenu()
            menu.options[index].action()
        }
    }
    val endPressMenu: () -> Unit = {
        val index = pressHighlight
        if (index >= 0) {
            // 按住拖到某一项再松手 = 直接执行。
            runPressOption(index)
        } else {
            // 普通长按松手：菜单留下，等用户点。之前这里无条件关掉，
            // 结果「长按想编辑，一松手菜单就没了」（2026-11-28 曹大人报）。
            pressHighlight = -1
        }
    }
    // 菜单浮着时返回键只收起菜单，不退出列表，也不执行任何项。
    BackHandler(enabled = pressMenu != null) {
        closePressMenu()
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // 菜单是模态的：出现时把整页从读屏树里摘掉，TalkBack 只能摸到
                // 菜单项，不会穿过菜单去读后面的会话行（2026-11-28 曹大人报）。
                .then(
                    if (pressMenu != null) Modifier.clearAndSetSemantics {} else Modifier,
                ),
        ) {
            // 头部让开顶栏（2026-11-04）。
            if (hasHeader) {
                Spacer(modifier = Modifier.height(topInset))
            }
            // 搜索条进出用高度 + 淡入（2026-11-11）：原来 `if (searchOpen)` 一帧
            // 撑开/塌陷，列表会跳一下。
            AnimatedVisibility(
                visible = searchOpen,
                enter = expandVertically(Motion.enter(Motion.Short)) + fadeIn(Motion.enter(Motion.Quick)),
                exit = shrinkVertically(Motion.exit(Motion.Quick)) + fadeOut(Motion.exit(Motion.Micro)),
            ) {
                SessionSearchBar(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    onClose = onCloseSearch,
                    scope = searchScope,
                    onScopeChange = viewModel::setSearchScope,
                )
            }
            AnimatedVisibility(
                visible = state.isOffline,
                enter = Motion.bannerEnter,
                exit = Motion.bannerExit,
            ) {
                OfflineBanner()
            }
            AnimatedVisibility(
                visible = state.isReconnecting && !state.isOffline,
                enter = Motion.bannerEnter,
                exit = Motion.bannerExit,
            ) {
                ReconnectingBanner()
            }

            // 单机时筛选条不出现；CPU/内存改成两条细进度条（2026-11-11 曹大人）：
            // 数字加条形，扫一眼就知道哪项吃紧，不用读百分比。
            // 机器块固定在头部第一位（2026-12-13 曹大人）：归档提示这类筛选
            // chip 原来压在它上面，一进归档视图机器块就整体下移，两处高度对不上。
            // chip 挪到机器块下面，机器块在任何视图里位置都一样。
            if (machineHealthShown) {
                state.machineFilters.singleOrNull()?.let { machine ->
                    MachineHealthCard(machine)
                }
            }
            // 生效中的筛选收成一行 chip（2026-11-06）：原来机器、日期各占一行，
            // 每行再带一个「清除」，首屏被挤掉两行。chip 自带 ✕，一行就够。
            val activeMachine = state.machineFilters.find { it.id == state.activeMachineFilter }
            val activeAgent = state.agentFilters.find { it.id == state.activeAgentFilter }
            AnimatedVisibility(
                visible = activeMachine != null || activeAgent != null || state.dateRange != null ||
                    state.statusFilter != SessionListStatus.All || state.unreadOnly,
                enter = Motion.bannerEnter,
                exit = Motion.bannerExit,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    activeMachine?.let { filter ->
                        ActiveFilterChip(
                            label = stringResource(R.string.sessions_filter_summary, machineFilterLabel(filter)),
                            onClear = { viewModel.setMachineFilter(null) },
                        )
                    }
                    activeAgent?.let { agent ->
                        ActiveFilterChip(
                            label = stringResource(R.string.sessions_filter_summary, agent.label),
                            onClear = { viewModel.setAgentFilter(null) },
                        )
                    }
                    state.dateRange?.let { range ->
                        ActiveFilterChip(
                            label = stringResource(R.string.sessions_filter_date_value, dateRangeLabel(range)),
                            onClear = { viewModel.setDateRange(null) },
                        )
                    }
                    if (state.statusFilter != SessionListStatus.All) {
                        ActiveFilterChip(
                            label = stringResource(R.string.sessions_filter_summary, statusLabel(state.statusFilter)),
                            onClear = { viewModel.setStatusFilter(SessionListStatus.All) },
                        )
                    }
                    if (state.unreadOnly) {
                        ActiveFilterChip(
                            label = stringResource(
                                R.string.sessions_filter_summary,
                                stringResource(R.string.sessions_view_unread_only),
                            ),
                            onClear = { viewModel.setUnreadOnly(false) },
                        )
                    }
                }
            }
            // Runner 能力代差（2026-11-06）：电脑端太旧时新建会话会静默失败，
            // 与其让人以为 App 坏了，不如直接说「电脑那端该升级了」。
            if (state.skewedMachines.isNotEmpty()) {
                var skewDialogOpen by rememberSaveable { mutableStateOf(false) }
                RunnerSkewBanner(
                    machineNames = state.skewedMachines.map { it.label },
                    onShowDetails = { skewDialogOpen = true },
                )
                if (skewDialogOpen) {
                    RunnerSkewDialog(
                        machineNames = state.skewedMachines.map { it.label },
                        missingCapabilities = state.skewedMachines
                            .flatMap { it.missingCapabilities }
                            .distinct(),
                        onDismiss = { skewDialogOpen = false },
                    )
                }
            }
            // 归档入口已移到底部，和新会话按钮叠成一列（2026-11-11 曹大人）。
            // 搜索中给一行结果数：视觉上是状态提示，读屏靠 liveRegion 播报变化。
            // 数的是实际铺在屏上的行；被折叠的命中由父行小字单独说明。
            if (contentMode) {
                if (contentSearchActive) {
                    ContentSearchHeader(contentSearch)
                    ContentSearchResults(
                        state = contentSearch,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        query = searchQuery,
                        onOpen = { hit ->
                            viewModel.onSessionOpened(hit.sessionId)
                            val openAt = onOpenSessionAt
                            if (openAt != null) openAt(hit.sessionId, hit.messageId)
                            else onOpenSession(hit.sessionId)
                        },
                    )
                }
            } else {
            if (searchActive) SearchResultCount(count = rowsVisible.size + archivedVisible.size)
            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                // 空态 / 归档 / 会话列表三种面板的切换（2026-11-11 曹大人报
                // 「进出归档没有动效」）：淡入 + 8% 纵向位移，进归档向上、退出向下，
                // 方向感和「换了一层」一致，但不做横向推入（归档是模式，不是页面）。
                val pane = when {
                    rowsVisible.isEmpty() && archivedVisible.isEmpty() -> 0
                    archivedOnly -> 1
                    else -> 2
                }
                AnimatedContent(
                    targetState = pane,
                    transitionSpec = {
                        val up = targetState == 1
                        (
                            fadeIn(tween(Motion.Quick)) +
                                slideInVertically(tween(Motion.Quick)) { if (up) it / 32 else -it / 32 }
                            ).togetherWith(fadeOut(tween(Motion.Micro)))
                    },
                    label = "sessions-pane",
                ) { target ->
                    if (target == 0) {
                        EmptyState(
                            hasLoaded = state.hasLoaded,
                            isOffline = state.isOffline,
                            isReconnecting = state.isReconnecting,
                            searching = searchActive,
                            hasFilters = state.hasActiveFilters,
                            onRetry = viewModel::refresh,
                        )
                    } else if (target == 1) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            ArchivedCleanupBar(
                                count = state.archivedTotalCount,
                                onOpen = { cleanupOpen = true },
                            )
                            ArchivedGroupedRows(
                                rows = rowsVisible,
                                sessionTags = sessionTags,
                                showSessionPath = chatDisplay.value.showSessionPath,
                                pressedRowId = pressMenu?.rowId,
                                expandedGroups = expandedArchiveGroups,
                                onToggleGroup = { parentId ->
                                    expandedArchiveGroups = if (parentId in expandedArchiveGroups) {
                                        expandedArchiveGroups - parentId
                                    } else {
                                        expandedArchiveGroups + parentId
                                    }
                                },
                                onOpen = { sessionId ->
                                    viewModel.onSessionOpened(sessionId)
                                    onOpenSession(sessionId)
                                },
                                onLongPress = { sheetRow = it },
                                onPressMenuStart = startPressMenu,
                                onPressMenuMove = movePressMenu,
                                onPressMenuEnd = endPressMenu,
                                contentTopPadding = if (hasHeader) androidx.compose.ui.unit.Dp(0f) else topInset,
                                onOpenOrchestrationSettings = onOpenOrchestrationSettings,
                                modifier = Modifier.weight(1f),
                                selection = selectionState,
                            )
                        }
                    } else {
                        SessionRows(
                            rows = rowsVisible,
                            sessionTags = sessionTags,
                            showSessionPath = chatDisplay.value.showSessionPath,
                            pressedRowId = pressMenu?.rowId,
                            // 按创建时间排序时时间分组会自相矛盾（分组按 updatedAt），改成平铺。
                            timeGroups = chatDisplay.value.sessionTimeGroups &&
                                state.order.sort == SessionListSort.LastMessage,
                            onOpen = { sessionId ->
                                viewModel.onSessionOpened(sessionId)
                                onOpenSession(sessionId)
                            },
                            onLongPress = { sheetRow = it },
                            onPressMenuStart = startPressMenu,
                            onPressMenuMove = movePressMenu,
                            onPressMenuEnd = endPressMenu,
                            onRowBounds = { id, bounds -> rowBoundsById[id] = bounds },
                            growRowIds = growRowIds,
                            onGrowConsumed = { id -> growRowIds = growRowIds - id },
                            contentTopPadding = if (hasHeader) androidx.compose.ui.unit.Dp(0f) else topInset,
                            archivedRows = archivedVisible,
                            collapsedIds = effectiveCollapsed,
                            childCounts = childCounts,
                            foldedHits = foldedHits,
                            flat = archivedOnly,
                            onToggleChildren = { id -> toggleGroup(id) },
                            selection = selectionState,
                        )
                    }
                }
            }
            }
        }
        if (!selectionMode) {
            if (archivedOnly) {
                // V2.1（3.1）：归档视图只留一颗居中的「返回全部会话」玻璃胶囊，
                // 新建球与归档入口都不出现——这是「翻旧账」，不是主界面。
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 16.dp),
                ) {
                    ArchivedPill(
                        count = archivedCountNow,
                        showing = true,
                        onClick = { setArchivedOnly(false) },
                    )
                }
            } else {
                onNewSession?.let { openNewSession ->
                    // 新建按钮一直是页面右下角的浮球。2026-10-09 用过白球 + 阴影，
                    // 2026-12-13 起改成实心主色球：全屏只留一个实心主色元素，
                    // 「新建」就是首页的主色锚点；深色下用主色亮档 + 一圈签名色细边。
                    // 离屏幕边 22dp、抬升 12dp，压到导航栏之上。
                    val ballShape = androidx.compose.foundation.shape.CircleShape
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            // App 是 edge-to-edge（enableEdgeToEdge），这片内容会画到系统
                            // 导航栏下面；让整行先让出 navigationBars inset，FAB/胶囊的
                            // 可点区才不会被窗口底裁掉（2026-11-23 173 实测）。
                            .navigationBarsPadding()
                            .padding(end = 22.dp, bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xl),
                    ) {
                        // 归档胶囊放在新会话按钮左侧（2026-11-11 曹大人）：同一行，
                        // 不再往上叠，少占一行高度；灰面继续把它压在主按钮之下。
                        AnimatedVisibility(
                            visible = archivedShown,
                            enter = fadeIn(Motion.enter(Motion.Quick)) +
                                expandHorizontally(Motion.enter(Motion.Quick), expandFrom = Alignment.End),
                            exit = fadeOut(Motion.exit(Motion.Quick)) +
                                shrinkHorizontally(Motion.exit(Motion.Quick), shrinkTowards = Alignment.End),
                        ) {
                            ArchivedPill(
                                count = archivedCountNow,
                                showing = false,
                                onClick = { setArchivedOnly(true) },
                            )
                        }
                        FloatingActionButton(
                            onClick = openNewSession,
                            shape = ballShape,
                            // 实心主色球（2026-12-13）：全屏只留这一个实心主色元素，
                            // 「新建」成为页面上唯一的主色锚点。深色用主色的亮档。
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            elevation = androidx.compose.material3.FloatingActionButtonDefaults.elevation(
                                defaultElevation = 12.dp,
                                pressedElevation = 6.dp,
                            ),
                            modifier = Modifier
                                .hapiActionGlow(MaterialTheme.colorScheme.primary, ballShape)
                                .then(
                                    if (MaterialTheme.hapi.signature != null) {
                                        // 曜夜（明暗两版）给球加一圈金边；其他主题没有签名色。
                                        val signature = MaterialTheme.hapi.signature
                                        Modifier.border(
                                            0.5.dp,
                                            signature?.copy(alpha = 0.45f)
                                                ?: MaterialTheme.colorScheme.outlineVariant,
                                            ballShape,
                                        )
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = stringResource(R.string.new_session_fab),
                            )
                        }
                    }
                }
            }
        }
        if (selectionMode) {
            SelectionActionBar(
                count = selectedIds.size,
                onArchive = { onArchiveSelection(selectedIds.toList()) },
                onDelete = { onDeleteSelection(selectedIds.toList()) },
                onCancel = onExitSelection,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        HapiSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        RemovedRowsOverlay(ghosts = removedRowGhosts)
        SessionPressMenuOverlay(
            menu = pressMenu,
            highlight = pressHighlight,
            anchor = pressMenuAnchor,
            widthPx = pressMenuWidthPx,
            itemsHeightPx = pressMenuItemsHeightPx,
            onDismiss = { closePressMenu() },
            onAction = { index -> runPressOption(index) },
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
            onToggleProtected = { protectedState ->
                viewModel.setProtected(row.id, protectedState)
                sheetRow = null
            },
            onArchive = {
                sheetRow = null
                // 有子会话时先问范围；没有子会话保持原来的一步归档。
                if (viewModel.descendantSummary(row.id).total > 0) {
                    archiveRow = row
                } else {
                    viewModel.archiveSession(row.id)
                }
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
            onCopyReference = {
                clipboard.setText(AnnotatedString(sessionReferenceText(row.title, row.id)))
                scope.launch {
                    snackbarHostState.showSnackbar(context.getString(R.string.sessions_reference_copied))
                }
                sheetRow = null
            },
            onMarkUnread = {
                viewModel.markSessionUnread(row.id)
                scope.launch {
                    snackbarHostState.showSnackbar(context.getString(R.string.sessions_marked_unread))
                }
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
        val counts = viewModel.descendantSummary(row.id)
        val canCascade = counts.deletable > 0 && counts.deleteBlocked == 0
        SessionScopeDialog(
            title = stringResource(R.string.sessions_scope_delete_title, row.title),
            body = stringResource(R.string.sessions_scope_children, counts.total),
            note = counts.deleteBlocked.takeIf { it > 0 }?.let {
                stringResource(R.string.sessions_scope_delete_blocked, it)
            },
            singleLabel = stringResource(R.string.sessions_scope_single_delete),
            cascadeLabel = counts.deletable.takeIf { it > 0 }?.let {
                stringResource(R.string.sessions_scope_cascade_delete, it)
            },
            cascadeEnabled = canCascade,
            destructive = true,
            warning = sessionTags[row.id]?.let {
                stringResource(R.string.session_mark_delete_warning)
            },
            onSingle = { deleteLocalRecords ->
                viewModel.deleteSession(
                    row.id,
                    includeChildren = false,
                    deleteLocalRecords = deleteLocalRecords,
                )
                deleteRow = null
            },
            onCascade = { deleteLocalRecords ->
                viewModel.deleteSession(
                    row.id,
                    includeChildren = true,
                    deleteLocalRecords = deleteLocalRecords,
                )
                deleteRow = null
            },
            onDismiss = { deleteRow = null },
        )
    }

    archiveRow?.let { row ->
        val counts = viewModel.descendantSummary(row.id)
        SessionScopeDialog(
            title = stringResource(R.string.sessions_scope_archive_title, row.title),
            body = stringResource(R.string.sessions_scope_children, counts.total),
            note = counts.archiveBlocked.takeIf { it > 0 }?.let {
                stringResource(R.string.sessions_scope_archive_blocked, it)
            },
            singleLabel = stringResource(R.string.sessions_scope_single_archive),
            cascadeLabel = counts.archivable.takeIf { it > 0 }?.let {
                stringResource(R.string.sessions_scope_cascade_archive, it)
            },
            cascadeEnabled = counts.archivable > 0,
            destructive = false,
            warning = sessionTags[row.id]?.let {
                stringResource(R.string.session_mark_archive_warning)
            },
            onSingle = { _ ->
                viewModel.archiveSession(row.id, includeChildren = false)
                archiveRow = null
            },
            onCascade = { _ ->
                viewModel.archiveSession(row.id, includeChildren = true)
                archiveRow = null
            },
            onDismiss = { archiveRow = null },
        )
    }

    if (cleanupOpen) {
        ArchivedCleanupSheet(
            allRows = state.rows,
            taggedIds = sessionTags.keys,
            onDismiss = { cleanupOpen = false },
            onDelete = { ids ->
                cleanupOpen = false
                viewModel.deleteArchivedSessions(ids)
            },
        )
    }
}

// ------------------------------------------------------------------ list --

/**
 * 会话搜索条（2026-11-05）：顶栏放大镜展开后才出现，展开即聚焦。
 * 清除按钮同时也是收起按钮——搜索是临时视图，不占列表的常驻空间。
 */
@Composable
private fun SessionSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    scope: SessionSearchScope,
    onScopeChange: (SessionSearchScope) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val fieldLabel = stringResource(R.string.sessions_search_field)
    Column {
        HapiSearchField(
            value = query,
            onValueChange = onQueryChange,
            label = fieldLabel,
            placeholder = stringResource(
                if (scope == SessionSearchScope.Content) R.string.sessions_search_content_placeholder
                else R.string.sessions_search_hint,
            ),
            onClear = onClose,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.sm)
                .focusRequester(focusRequester),
        )
        PillTabs(
            labels = listOf(
                stringResource(R.string.sessions_search_scope_metadata),
                stringResource(R.string.sessions_search_scope_content),
            ),
            selectedIndex = if (scope == SessionSearchScope.Content) 1 else 0,
            onSelect = { index ->
                onScopeChange(if (index == 1) SessionSearchScope.Content else SessionSearchScope.Metadata)
            },
            modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.xxs),
        )
        if (scope == SessionSearchScope.Content && query.trim().length < 2) {
            Text(
                text = stringResource(R.string.sessions_search_content_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.sm),
            )
        }
    }
}

/**
 * 内容搜索状态行：条数 / 正在搜 / 失败 / 结果可能不完整。liveRegion 让读屏
 * 在结果变化时报一次，不打断正在读的内容。
 */
@Composable
private fun ContentSearchHeader(state: ContentSearchState) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.xxs)) {
        val labelStyle = MaterialTheme.typography.labelSmall
        val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
        val live = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        if (!state.failed && !(state.isSearching && state.hits.isEmpty())) {
            // 命中数按位滚动（M-16）；正在搜/失败没有数字，走普通文本。
            RollingCountText(
                text = stringResource(R.string.sessions_search_content_results, state.hits.size),
                count = state.hits.size,
                style = labelStyle,
                color = labelColor,
                modifier = live,
            )
        } else {
            Text(
                text = if (state.failed) {
                    stringResource(R.string.sessions_search_content_failed)
                } else {
                    stringResource(R.string.sessions_search_content_busy)
                },
                style = labelStyle,
                color = labelColor,
                modifier = live,
            )
        }
        if (state.incomplete && !state.isSearching && !state.failed) {
            Text(
                text = stringResource(R.string.sessions_search_content_incomplete),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier.padding(top = MaterialTheme.spacing.xxs),
            )
        }
    }
}

@Composable
private fun ContentSearchResults(
    state: ContentSearchState,
    query: String,
    onOpen: (ContentSearchHitUi) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.failed) {
        app.hapi.companion.ui.components.EmptyView(
            icon = Icons.Filled.Warning,
            title = stringResource(R.string.sessions_search_content_failed_title),
            message = stringResource(R.string.sessions_search_content_failed_hint),
            modifier = modifier,
        )
        return
    }
    if (state.isSearching && state.hits.isEmpty()) {
        Column(
            modifier = modifier.fillMaxWidth().fillMaxHeight(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.sessions_search_content_busy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    if (state.hits.isEmpty()) {
        app.hapi.companion.ui.components.EmptyView(
            icon = ImageVector.vectorResource(R.drawable.ic_search_stroke),
            title = stringResource(R.string.sessions_search_content_empty_title),
            message = stringResource(R.string.sessions_search_content_empty_hint, query.trim()),
            modifier = modifier,
        )
        return
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(state.query) {
        if (state.hits.isNotEmpty()) listState.scrollToItem(0)
    }
    LazyColumn(modifier = modifier, state = listState) {
        items(state.hits, key = { "${it.sessionId}:${it.messageId}:${it.createdAt}" }) { hit ->
            ContentSearchHitRow(hit = hit, onClick = { onOpen(hit) })
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxxl),
            )
        }
        item("content-search-tail") { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun ContentSearchHitRow(
    hit: ContentSearchHitUi,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.xl),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = hit.sessionTitle,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (hit.createdAt > 0) {
                Spacer(modifier = Modifier.size(10.dp))
                Text(
                    text = localizedRelativeAge(hit.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                )
            }
        }
        Text(
            text = listOfNotNull(
                hit.sessionMeta,
                stringResource(
                    if (hit.role == "user") R.string.chat_search_role_user
                    else R.string.chat_search_role_agent,
                ),
            ).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.hapi.hint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = hit.snippet,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ------------------------------------------------------- odometer count (M-16) --

/**
 * 数字里程表：每个数位是一条 0-9 竖条，值变化时只滚发生变化的位。
 *
 * - 每一位独立 [Animatable] 沿竖条滚动，`spring` 带一点点过冲；
 * - 低位滚到 9→0 时，高位自己的数字也变了，晚 22–66ms 起步，读起来像机械进位；
 * - 变化幅度大于 3 格时改用 200ms tween 快速滚过，避免大数字长时间旋转；
 * - 系统减弱动效时直接落位。
 *
 * 只负责视觉：默认清空语义，调用方用 [RollingCountText] 的占位符 alt 文本朗读完整句子。
 */
@Composable
private fun OdometerNumber(
    value: Int,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    // 逐位滚动用普通 Text + AnimatedContent，不自己量字宽；之前自绘数字条
    // 在部分字体/密度组合下量成 0 宽，数字整段消失。
    val motionEnabled = LocalAmbientMotion.current && ValueAnimator.areAnimatorsEnabled()
    val digits = value.coerceAtLeast(0).toString()
    Row(
        modifier = modifier.clearAndSetSemantics {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        digits.forEachIndexed { index, ch ->
            key(index) {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = {
                        if (!motionEnabled) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            (
                                slideInVertically(tween(Motion.Quick)) { it } +
                                    fadeIn(tween(Motion.Quick))
                                ) togetherWith (
                                slideOutVertically(tween(Motion.Quick)) { -it } +
                                    fadeOut(tween(Motion.Quick))
                                )
                        }
                    },
                    label = "odometer-digit-$index",
                ) { current ->
                    Text(
                        text = current.toString(),
                        style = style.copy(fontFeatureSettings = "tnum"),
                        color = color,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun OdometerDigit(
    digit: Int,
    forward: Boolean,
    place: Int,
    initialDigit: Int,
    style: TextStyle,
    color: Color,
    width: Dp,
    height: Dp,
    motionEnabled: Boolean,
) {
    val position = remember { Animatable(initialDigit.toFloat()) }
    // 方向按「这次数字变化」定格；父级随后把 previous 更新成新值时不要反转动画。
    val animateForward = remember(digit) { forward }
    LaunchedEffect(digit, motionEnabled) {
        if (!motionEnabled) {
            position.snapTo(digit.toFloat())
            return@LaunchedEffect
        }
        val current = position.value
        val currentDigit = floor(current).toInt()
        val steps = if (animateForward) {
            ((digit - currentDigit) % 10 + 10) % 10
        } else {
            ((currentDigit - digit) % 10 + 10) % 10
        }
        if (steps == 0) return@LaunchedEffect
        if (place > 0) delay(place.coerceAtMost(3) * 22L)
        // 终点必须是整数格：动画可能停在小数位置，直接加减会让数字停在半格上。
        val target = (if (animateForward) currentDigit + steps else currentDigit - steps).toFloat()
        if (steps <= 3) {
            position.animateTo(
                targetValue = target,
                animationSpec = Motion.Springs.Odometer,
            )
        } else {
            position.animateTo(targetValue = target, animationSpec = tween(durationMillis = Motion.Short))
        }
    }
    val cellHeightPx = with(LocalDensity.current) { height.toPx() }
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .clipToBounds(),
    ) {
        Column(
            modifier = Modifier.offset {
                // 只在布局阶段读动画值：滚数字不触发重组，只重跑 offset 布局。
                val cycle = ((position.value % 10f) + 10f) % 10f
                IntOffset(0, -(cycle * cellHeightPx).roundToInt())
            },
        ) {
            // 0..10：第 11 格是下一轮的 0，保证 9→0 的滚动无缝。
            for (cell in 0..10) {
                Box(
                    modifier = Modifier.width(width).height(height),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = (cell % 10).toString(),
                        style = style.copy(fontFeatureSettings = "tnum"),
                        color = color,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * 把句子里的数字换成里程表，其余文字保持原样排版（可换行、可按基线对齐）。
 *
 * 数字用 `appendInlineContent` 占位，占位符的 alt 文本是原始数字，
 * 所以读屏仍把整句当一行读，不会把每个数位拆成独立焦点。
 */
@Composable
private fun RollingCountText(
    text: String,
    count: Int,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    val token = count.toString()
    val at = text.indexOf(token)
    if (at < 0) {
        // 格式里找不到数字（不该发生）：退回普通文本，别把整句弄丢。
        Text(text = text, style = style, color = color, modifier = modifier, maxLines = maxLines)
        return
    }
    // 不再用 appendInlineContent：占位符在部分字体/密度组合下会量成 0 宽，
    // 数字整段消失。拆成「前缀 + 里程表 + 后缀」的 Row，布局稳定，读屏仍
    // 通过内层 clearAndSetSemantics 把整句读一次。
    val before = text.substring(0, at)
    val after = text.substring(at + token.length)
    Box(modifier) {
        Row(
            modifier = Modifier
                .clearAndSetSemantics { contentDescription = text },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (before.isNotEmpty()) {
                Text(
                    text = before,
                    style = style,
                    color = color,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            OdometerNumber(value = count, style = style, color = color)
            if (after.isNotEmpty()) {
                Text(
                    text = after,
                    style = style,
                    color = color,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * 搜索结果数（2026-11-05）：liveRegion 让读屏在结果变化时报「找到 N 个会话」。
 * 用 Polite，不打断用户正在读的内容。数字按位滚动（M-16）。
 */
@Composable
private fun SearchResultCount(count: Int) {
    RollingCountText(
        text = stringResource(R.string.sessions_search_results, count),
        count = count,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.xxs)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/**
 * 会话行的增删/排序动画（2026-10-09，M-21 扩）：新会话淡入 + 从 55% 高度生长、
 * 归档/筛选移除时由 [RemovedRowsOverlay] 在旧位置收缩淡出、置顶/排序换位插值。
 * 只动 alpha/位移/缩放，200ms，走 [Motion] 一套 token。
 *
 * 移除交给幽灵层接管，所以这里关掉 LazyColumn 自带的 fadeOut，避免同一行
 * 同时被淡出两次。
 */
@Composable
private fun androidx.compose.foundation.lazy.LazyItemScope.sessionRowAnimation(
    fadeOut: Boolean = true,
    onBounds: ((Rect) -> Unit)? = null,
): Modifier = Modifier
    .animateItem(
        fadeInSpec = Motion.spec(Motion.Short),
        placementSpec = Motion.spec(Motion.Short),
        fadeOutSpec = if (fadeOut) Motion.spec(Motion.Short) else null,
    )
    .then(
        if (onBounds != null) {
            Modifier.onGloballyPositioned { onBounds(it.boundsInRoot()) }
        } else {
            Modifier
        },
    )

private sealed interface ArchiveEntry {
    val key: String
    val time: Long

    data class Group(
        val parentId: String,
        val title: String,
        val flavor: String?,
        val childCount: Int,
        val expanded: Boolean,
        override val time: Long,
    ) : ArchiveEntry {
        override val key: String get() = "archive-group-$parentId"
    }

    data class Session(val row: SessionRowUi) : ArchiveEntry {
        override val key: String get() = "archive-${row.id}"
        override val time: Long get() = row.summary.updatedAt
    }
}

/**
 * 归档视图：同一个父会话下的已归档子会话收成一条，点开才铺开。
 *
 * 归档是「翻旧账」的地方，不是每天盯的列表：先按父会话分组，减少行数；
 * 组头只负责收纳，子行仍是扁平行，不缩进、不画导轨。父会话自己也归档时，
 * 它会作为组内第一行出现，组头标题写「X 的子会话」，避免和父行同名。
 */
/** 归档视图顶部的批量清理入口（2026-12-01）。 */
@Composable
private fun ArchivedCleanupBar(
    count: Int,
    onOpen: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = MaterialTheme.spacing.xxxl, end = MaterialTheme.spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.sessions_cleanup_summary, count),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onOpen) {
            Text(stringResource(R.string.sessions_cleanup_open))
        }
    }
}

/**
 * 归档批量清理（2026-12-01）。
 *
 * 只列“可安全删除”的行：已归档、未运行、无子会话、无 attached job、非例程
 * 工作窗口。默认 14 天未活动；父会话要等子会话先清掉才会重新进入候选。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArchivedCleanupSheet(
    allRows: List<SessionRowUi>,
    taggedIds: Set<String>,
    onDismiss: () -> Unit,
    onDelete: (List<String>) -> Unit,
) {
    var inactiveDays by remember { mutableStateOf(14) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var confirm by remember { mutableStateOf(false) }
    val now = remember { System.currentTimeMillis() }
    val dayMs = 24L * 60 * 60 * 1000
    val archived = remember(allRows) { allRows.filter { it.isArchived() } }
    // row.childCount 只数“未归档”的子会话（首页树口径），不能拿来判断归档父行。
    // 清理必须用全量会话重新算，否则会把还有归档子会话的父行当成叶子。
    val childrenByParent = remember(allRows) {
        allRows.groupBy { it.summary.metadata?.parentSessionId }
    }
    // 单条可删的条件：归档、未运行、无 job、未受保护、非例程工作窗口。
    val deletableIds = remember(archived, taggedIds) {
        archived.filter { row ->
            row.id !in taggedIds &&
                !row.summary.active &&
                row.summary.attachedJob == null &&
                row.summary.metadata?.protectedAt == null &&
                row.summary.metadata?.routineWorkspace != true &&
                row.summary.metadata?.routineScheduleId == null
        }.mapTo(mutableSetOf()) { it.id }
    }
    // 每个会话的全部后代（2026-12-08）：父会话必须连整棵子树一起删，否则会留下
    // 指向不存在父级的孤儿；只要有一个后代不可删，这个父会话就不进候选。
    val subtreeById = remember(allRows, childrenByParent) {
        val map = HashMap<String, List<String>>()
        for (row in allRows) {
            val out = mutableListOf<String>()
            val seen = mutableSetOf<String>()
            val stack = ArrayDeque(childrenByParent[row.id].orEmpty())
            while (stack.isNotEmpty()) {
                val child = stack.removeFirst()
                if (!seen.add(child.id)) continue
                out += child.id
                stack.addAll(childrenByParent[child.id].orEmpty())
            }
            map[row.id] = out
        }
        map
    }
    val candidates = remember(archived, deletableIds, subtreeById, inactiveDays) {
        archived
            .filter { row ->
                row.id in deletableIds &&
                    subtreeById[row.id].orEmpty().all { it in deletableIds } &&
                    // 父会话可删时只在父行上列一次，子会话跟着父走。
                    row.summary.metadata?.parentSessionId?.let { it in deletableIds } != true &&
                    (inactiveDays == 0 || now - row.summary.updatedAt >= inactiveDays * dayMs)
            }
            .sortedBy { it.summary.updatedAt }
    }
    fun idsOf(row: SessionRowUi): List<String> = listOf(row.id) + subtreeById[row.id].orEmpty()
    LaunchedEffect(candidates) {
        selected = selected.intersect(candidates.flatMapTo(mutableSetOf()) { idsOf(it) })
    }
    val allSelected = candidates.isNotEmpty() && candidates.all { row -> idsOf(row).all { it in selected } }

    HapiModalBottomSheet(
        onDismissRequest = onDismiss,
        opaque = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.sessions_cleanup_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = stringResource(R.string.sessions_cleanup_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(7, 14, 30, 0).forEach { days ->
                    FilterChip(
                        selected = inactiveDays == days,
                        onClick = { inactiveDays = days },
                        label = {
                            Text(
                                if (days == 0) {
                                    stringResource(R.string.sessions_cleanup_all)
                                } else {
                                    stringResource(R.string.sessions_cleanup_days, days)
                                },
                            )
                        },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = allSelected,
                    onCheckedChange = { checked ->
                        selected = if (checked) {
                            candidates.flatMapTo(mutableSetOf()) { idsOf(it) }
                        } else {
                            emptySet()
                        }
                    },
                )
                Text(
                    text = stringResource(R.string.sessions_cleanup_select_all),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.sessions_cleanup_selected, selected.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (candidates.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.sessions_cleanup_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(candidates, key = { it.id }) { row ->
                        val children = subtreeById[row.id].orEmpty()
                        val checked = (listOf(row.id) + children).all { it in selected }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val ids = listOf(row.id) + children
                                    selected = if (checked) selected - ids.toSet() else selected + ids
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 4.dp),
                            ) {
                                Text(
                                    text = row.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val age = ((now - row.summary.updatedAt) / dayMs).toInt().coerceAtLeast(0)
                                Text(
                                    text = listOfNotNull(
                                        stringResource(R.string.sessions_cleanup_age, age),
                                        if (children.isNotEmpty()) {
                                            stringResource(R.string.sessions_cleanup_with_children, children.size)
                                        } else {
                                            null
                                        },
                                        row.meta,
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            // 单个动作独占一排（DESIGN §4.8），和确认卡面同一套按钮语言。
            SheetActionGroup(
                actions = listOf(
                    SheetAction(
                        label = stringResource(R.string.sessions_cleanup_delete, selected.size),
                        emphasis = SheetActionEmphasis.Destructive,
                        enabled = selected.isNotEmpty(),
                        onClick = { confirm = true },
                    ),
                ),
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
            )
        }
    }

    if (confirm) {
        HapiModalBottomSheet(
            onDismissRequest = { confirm = false },
            opaque = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
            ) {
                Text(
                    text = stringResource(R.string.sessions_cleanup_confirm_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.sessions_cleanup_confirm_message, selected.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(20.dp))
                SheetActionGroup(
                    actions = listOf(
                        SheetAction(
                            label = stringResource(R.string.sessions_cleanup_cancel),
                            emphasis = SheetActionEmphasis.Secondary,
                            onClick = { confirm = false },
                        ),
                        SheetAction(
                            label = stringResource(R.string.sessions_cleanup_confirm_delete),
                            emphasis = SheetActionEmphasis.Destructive,
                            onClick = {
                                confirm = false
                                onDelete(selected.toList())
                            },
                        ),
                    ),
                )
            }
        }
    }
}

@Composable
private fun ArchivedGroupedRows(
    rows: List<SessionRowUi>,
    expandedGroups: Set<String>,
    onToggleGroup: (String) -> Unit,
    onOpen: (String) -> Unit,
    onLongPress: (SessionRowUi) -> Unit,
    contentTopPadding: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(0f),
    onOpenOrchestrationSettings: (() -> Unit)? = null,
    sessionTags: Map<String, SessionTag> = emptyMap(),
    showSessionPath: Boolean = true,
    /** 长按菜单正按住的会话行；只用于提起态，不影响布局。 */
    pressedRowId: String? = null,
    /** 长按拖选（S-12）：按住不放时由行上报起点、触点、拖动位移和松手。 */
    onPressMenuStart: ((SessionRowUi, Rect, Offset) -> Boolean)? = null,
    onPressMenuMove: ((Offset) -> Unit)? = null,
    onPressMenuEnd: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    selection: SessionSelectionState? = null,
) {
    val blocks = remember(rows, expandedGroups) {
        val byParent = rows
            .filter { it.summary.metadata?.parentSessionId != null }
            .groupBy { it.summary.metadata!!.parentSessionId!! }
            .filter { it.value.size >= 2 }
        val rowsById = rows.associateBy { it.id }
        val groupedParents = byParent.keys
        val groupedMemberIds = byParent.values.flatten().mapTo(HashSet()) { it.id }
        // 父会话也在归档里：并进同一组，展开时排第一行。
        byParent.keys.forEach { parentId ->
            rowsById[parentId]?.let { groupedMemberIds.add(it.id) }
        }
        val groups = byParent.map { (parentId, children) ->
            val parentRow = rowsById[parentId]
            val title = parentRow?.title
                ?: children.firstOrNull()?.parentName
                ?: parentId.take(8)
            val members = buildList {
                parentRow?.let { add(it) }
                addAll(children.sortedByDescending { it.summary.updatedAt })
            }
            val maxTime = members.maxOfOrNull { it.summary.updatedAt } ?: 0L
            val expanded = parentId in expandedGroups
            val entries = buildList {
                add(
                    ArchiveEntry.Group(
                        parentId = parentId,
                        title = title,
                        flavor = parentRow?.flavor ?: children.firstOrNull()?.flavor,
                        childCount = children.size,
                        expanded = expanded,
                        time = maxTime,
                    ),
                )
                if (expanded) {
                    members.forEach { member ->
                        add(ArchiveEntry.Session(member.copy(parentName = null)))
                    }
                }
            }
            maxTime to entries
        }
        val singles = rows
            .filter { it.id !in groupedMemberIds }
            .map { ArchiveEntry.Session(it) }
            .map { it.time to listOf(it) }
        (groups + singles)
            .sortedByDescending { it.first }
            .flatMap { it.second }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        // 底部留出 FAB + 归档胶囊的高度，最后一行不被盖住（2026-11-11）。
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            top = contentTopPadding,
            bottom = 104.dp,
        ),
    ) {
        items(blocks, key = { it.key }) { entry ->
            when (entry) {
                is ArchiveEntry.Group -> ArchiveGroupHeader(
                    entry = entry,
                    onToggle = { onToggleGroup(entry.parentId) },
                    modifier = Modifier.animateItem(
                        fadeInSpec = Motion.enter(Motion.Quick),
                        placementSpec = Motion.spec(Motion.Short),
                        fadeOutSpec = Motion.exit(Motion.Quick),
                    ),
                )
                is ArchiveEntry.Session -> SessionRow(
                    row = entry.row,
                    onOpen = onOpen,
                    onLongPress = onLongPress,
                    modifier = sessionRowAnimation(),
                    onOpenOrchestrationSettings = onOpenOrchestrationSettings,
                    tag = sessionTags[entry.row.id],
                    showSessionPath = showSessionPath,
                    pressed = pressedRowId == entry.row.id,
                    hasChildren = false,
                    flat = true,
                    selection = selection,
                    onPressMenuStart = onPressMenuStart,
                    onPressMenuMove = onPressMenuMove,
                    onPressMenuEnd = onPressMenuEnd,
                )
            }
        }
    }
}

@Composable
private fun ArchiveGroupHeader(
    entry: ArchiveEntry.Group,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val expandedLabel = stringResource(R.string.detail_section_expanded)
    val collapsedLabel = stringResource(R.string.detail_section_collapsed)
    val toggleLabel = stringResource(
        if (entry.expanded) R.string.sessions_children_collapse else R.string.sessions_children_expand,
    )
    // 和会话行同一套口径：一句话读完，子节点不再各念一遍（2026-11-10）。
    val spoken = listOf(
        stringResource(R.string.sessions_archived_group_title, entry.title),
        stringResource(R.string.sessions_archived_group_count, entry.childCount),
        if (entry.expanded) expandedLabel else collapsedLabel,
    ).joinToString(sentenceSeparator(LocalConfiguration.current.locales[0].language))
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .heightIn(min = 48.dp)
            .clearAndSetSemantics {
                contentDescription = spoken
                onClick {
                    onToggle()
                    true
                }
                customActions = listOf(
                    androidx.compose.ui.semantics.CustomAccessibilityAction(toggleLabel) {
                        onToggle()
                        true
                    },
                )
            }
            .padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // V2.1（3.1）：聚合行用文件夹图标跟普通会话行分开——归档视图里
        // 两种行文字都压到同一档，只剩图标能一眼说明「这行代表一组」。
        Icon(
            painter = painterResource(R.drawable.ic_folder),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.sessions_archived_group_title, entry.title),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.sessions_archived_group_count, entry.childCount),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            painter = painterResource(
                if (entry.expanded) R.drawable.ic_chevron_up_stroke else R.drawable.ic_chevron_down_stroke,
            ),
            contentDescription = toggleLabel,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * 会话分组卡的真折射（2026-12-13 曹大人：卡片只有半透底色，读起来还是亚克力）。
 *
 * 一行一个 LazyColumn 节点，但视觉上每组是一张连着的圆角卡：只把首行顶边
 * 到末行底边拼成一个矩形登记给根部 AGSL 透镜通道，沿口内侧 8dp 弯折背后
 * 的光和渐变。逐行登记会在行与行之间描出一排假玻璃边，所以必须合并。
 * 行的矩形每帧在变，这里只改 uniform，不重建通道；离屏的组直接跳过。
 */
@Composable
private fun SessionCardLenses(
    groups: List<List<String>>,
    bounds: Map<String, Rect>,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val radius = MaterialTheme.radii.card
    val fill = hapiGlassMaterial().fill
    // 组的上沿或下沿滚出屏时，首/末行不再上报坐标：把那一边推到屏外，
    // 否则会在屏内画出一条原本不存在的圆角边。
    val overflowPx = with(density) { 120.dp.toPx() }
    val viewportBottom = view.height.toFloat()
    val screenRects = groups.mapNotNull { ids ->
        var top: Float? = null
        var bottom: Float? = null
        var left: Float? = null
        var right: Float? = null
        var onScreen = false
        ids.forEachIndexed { index, id ->
            val rect = bounds[id] ?: return@forEachIndexed
            if (left == null) {
                left = rect.left
                right = rect.right
            }
            if (index == 0) top = rect.top
            if (index == ids.lastIndex) bottom = rect.bottom
            if (rect.bottom > 0f && rect.top < viewportBottom) onScreen = true
        }
        if (!onScreen || left == null) {
            null
        } else {
            Rect(
                left = left!!,
                top = top ?: -overflowPx,
                right = right!!,
                bottom = bottom ?: (viewportBottom + overflowPx),
            )
        }
    }
    hapiLensRects(
        keyPrefix = "session-card",
        rects = screenRects,
        radius = radius,
        // V2.1（3.1）：会话分组卡是第三档轻透薄玻璃，折射带收窄到 5dp。
        edge = 5.dp,
        tint = fill,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionRows(
    rows: List<SessionRowUi>,
    timeGroups: Boolean,
    onOpen: (String) -> Unit,
    onLongPress: (SessionRowUi) -> Unit,
    contentTopPadding: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(0f),
    onOpenOrchestrationSettings: (() -> Unit)? = null,
    /** 搜索结果里的归档会话，排在全部未归档结果之后（2026-11-05）。 */
    archivedRows: List<SessionRowUi> = emptyList(),
    /** 已收起的父会话 id。 */
    collapsedIds: Set<String> = emptySet(),
    /** 每个父会话的直接子会话数；折叠前算好，箭头方向不跟着折叠变。 */
    childCounts: Map<String?, Int> = emptyMap(),
    /** 搜索时父行下面被折掉的命中数。 */
    foldedHits: Map<String, Int> = emptyMap(),
    /** 归档视图：所有行扁平显示，不缩进、不画导轨、不显示折叠箭头。 */
    flat: Boolean = false,
    onToggleChildren: (String) -> Unit = {},
    sessionTags: Map<String, SessionTag> = emptyMap(),
    showSessionPath: Boolean = true,
    /** 长按菜单正按住的会话行；只用于提起态，不影响布局。 */
    pressedRowId: String? = null,
    /** 长按拖选（S-12）。 */
    onPressMenuStart: ((SessionRowUi, Rect, Offset) -> Boolean)? = null,
    onPressMenuMove: ((Offset) -> Unit)? = null,
    onPressMenuEnd: (() -> Unit)? = null,
    /** 增删动效（M-21）：行在根坐标里的位置，移除时用来放收缩幽灵。 */
    onRowBounds: ((String, Rect) -> Unit)? = null,
    /** 刚刚被筛出来的新行：首次出现时从 55% 高度长到 100%。 */
    growRowIds: Set<String> = emptySet(),
    onGrowConsumed: (String) -> Unit = {},
    selection: SessionSelectionState? = null,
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
    val pinnedRows = rows.take(pinnedCount)
    val glassRows = MaterialTheme.hapi.glassSurface != null
    // 分组卡的折射矩形（2026-12-13）：行自己上报窗口坐标，按组拼成
    // 一整块，只有组的外沿才起透镜；逐行登记会在行与行之间描出一排假的
    // 玻璃边。只在玻璃家族用，纸张家族没有折射。
    val rowWindowBounds = remember { mutableStateMapOf<String, Rect>() }
    if (glassRows) {
        SessionCardLenses(
            groups = buildList {
                if (pinnedRows.isNotEmpty()) add(pinnedRows.map { it.id })
                if (groups.isNotEmpty()) groups.forEach { group -> add(group.rows.map { it.id }) }
                else if (rest.isNotEmpty()) add(rest.map { it.id })
                if (archivedRows.isNotEmpty()) add(archivedRows.map { it.id })
            },
            bounds = rowWindowBounds,
        )
    }

    LazyColumn(
        // 顶栏模糊的采样源：滚动中的行从标题下穿过时是化开的。
        modifier = Modifier.fillMaxSize().hapiPageHazeSource(),
        // 顶栏是浮层：列表从屏幕顶上开始，用 contentPadding 让出顶栏，
        // 这样滚动时行会从顶栏背后穿过去（2026-11-04）。
        // 底部留出 FAB + 归档胶囊的高度，最后一行不被盖住（2026-11-11）。
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            top = contentTopPadding,
            bottom = 104.dp,
        ),
    ) {
        if (pinnedCount > 0) {
            stickyHeader(key = "header-pinned") { SectionHeader(stringResource(R.string.sessions_section_pinned)) }
        }
        itemsIndexed(pinnedRows, key = { _, row -> row.id }) { index, row ->
            SessionRow(
                row, onOpen = onOpen, onLongPress = onLongPress,
                carded = glassRows,
                cardedTop = index == 0,
                cardedBottom = index == pinnedRows.lastIndex,
                modifier = sessionRowAnimation(fadeOut = false) { bounds -> onRowBounds?.invoke(row.id, bounds) },
                onCardBounds = { rect ->
                    // 相等的矩形不写回：滚动中每帧都会回调，但只有真移动才需要
                    // 触发登记表重组（2026-12-13）。
                    if (rowWindowBounds[row.id] != rect) rowWindowBounds[row.id] = rect
                },
                onOpenOrchestrationSettings = onOpenOrchestrationSettings,
                tag = sessionTags[row.id],
                showSessionPath = showSessionPath,
                pressed = pressedRowId == row.id,
                hasChildren = (childCounts[row.id] ?: 0) > 0,
                collapsed = row.id in collapsedIds,
                foldedResultCount = foldedHits[row.id] ?: 0,
                flat = flat,
                onToggleChildren = { onToggleChildren(row.id) },
                onPressMenuStart = onPressMenuStart,
                onPressMenuMove = onPressMenuMove,
                onPressMenuEnd = onPressMenuEnd,
                growOnAppear = row.id in growRowIds,
                onGrowConsumed = { onGrowConsumed(row.id) }, selection = selection,
            )
        }
        if (pinnedCount in 1 until rows.size) {
            stickyHeader(key = "divider-pinned") {
                HorizontalDivider(modifier = Modifier.padding(vertical = MaterialTheme.spacing.xs))
                if (groups.isEmpty()) SectionHeader(stringResource(R.string.sessions_section_sessions))
            }
        }
        if (groups.isNotEmpty()) {
            groups.forEach { group ->
                stickyHeader(key = "header-${group.key}") {
                    SectionHeader(stringResource(group.labelRes))
                }
                itemsIndexed(group.rows, key = { _, row -> row.id }) { index, row ->
                    SessionRow(
                        row, onOpen = onOpen, onLongPress = onLongPress,
                        carded = glassRows,
                        cardedTop = index == 0,
                        cardedBottom = index == group.rows.lastIndex,
                        modifier = sessionRowAnimation(fadeOut = false) { bounds -> onRowBounds?.invoke(row.id, bounds) },
                onCardBounds = { rect ->
                    // 相等的矩形不写回：滚动中每帧都会回调，但只有真移动才需要
                    // 触发登记表重组（2026-12-13）。
                    if (rowWindowBounds[row.id] != rect) rowWindowBounds[row.id] = rect
                },
                        onOpenOrchestrationSettings = onOpenOrchestrationSettings,
                tag = sessionTags[row.id],
                showSessionPath = showSessionPath,
                        hasChildren = (childCounts[row.id] ?: 0) > 0,
                        collapsed = row.id in collapsedIds,
                        foldedResultCount = foldedHits[row.id] ?: 0,
                        flat = flat,
                        onToggleChildren = { onToggleChildren(row.id) },
                        onPressMenuStart = onPressMenuStart,
                        onPressMenuMove = onPressMenuMove,
                        onPressMenuEnd = onPressMenuEnd,
                        growOnAppear = row.id in growRowIds,
                        onGrowConsumed = { onGrowConsumed(row.id) }, selection = selection,
                    )
                }
            }
        } else {
            itemsIndexed(rest, key = { _, row -> row.id }) { index, row ->
                SessionRow(
                    row, onOpen = onOpen, onLongPress = onLongPress,
                    carded = glassRows,
                    cardedTop = index == 0,
                    cardedBottom = index == rest.lastIndex,
                    modifier = sessionRowAnimation(fadeOut = false) { bounds -> onRowBounds?.invoke(row.id, bounds) },
                onCardBounds = { rect ->
                    // 相等的矩形不写回：滚动中每帧都会回调，但只有真移动才需要
                    // 触发登记表重组（2026-12-13）。
                    if (rowWindowBounds[row.id] != rect) rowWindowBounds[row.id] = rect
                },
                    onOpenOrchestrationSettings = onOpenOrchestrationSettings,
                tag = sessionTags[row.id],
                showSessionPath = showSessionPath,
                    hasChildren = (childCounts[row.id] ?: 0) > 0,
                    collapsed = row.id in collapsedIds,
                    foldedResultCount = foldedHits[row.id] ?: 0,
                    flat = true,
                    onToggleChildren = { onToggleChildren(row.id) },
                    onPressMenuStart = onPressMenuStart,
                    onPressMenuMove = onPressMenuMove,
                    onPressMenuEnd = onPressMenuEnd,
                    growOnAppear = row.id in growRowIds,
                    onGrowConsumed = { onGrowConsumed(row.id) }, selection = selection,
                )
            }
        }
        if (archivedRows.isNotEmpty()) {
            stickyHeader(key = "header-archived-results") {
                SectionHeader(stringResource(R.string.sessions_section_archived))
            }
            itemsIndexed(archivedRows, key = { _, row -> "archived-${row.id}" }) { index, row ->
                SessionRow(
                    row, onOpen = onOpen, onLongPress = onLongPress,
                    carded = glassRows,
                    cardedTop = index == 0,
                    cardedBottom = index == archivedRows.lastIndex,
                    modifier = sessionRowAnimation(fadeOut = false) { bounds -> onRowBounds?.invoke(row.id, bounds) },
                onCardBounds = { rect ->
                    // 相等的矩形不写回：滚动中每帧都会回调，但只有真移动才需要
                    // 触发登记表重组（2026-12-13）。
                    if (rowWindowBounds[row.id] != rect) rowWindowBounds[row.id] = rect
                },
                    onOpenOrchestrationSettings = onOpenOrchestrationSettings,
                tag = sessionTags[row.id],
                showSessionPath = showSessionPath,
                    hasChildren = (childCounts[row.id] ?: 0) > 0,
                    collapsed = row.id in collapsedIds,
                    foldedResultCount = foldedHits[row.id] ?: 0,
                    flat = true,
                    onToggleChildren = { onToggleChildren(row.id) },
                    onPressMenuStart = onPressMenuStart,
                    onPressMenuMove = onPressMenuMove,
                    onPressMenuEnd = onPressMenuEnd,
                    growOnAppear = row.id in growRowIds,
                    onGrowConsumed = { onGrowConsumed(row.id) }, selection = selection,
                )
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
    // 吸顶头：上边距保持 6dp，钉在顶栏下方时不额外空一块；字号/字重/颜色
    // 与日程页共用，具体见 HapiListGroupHeader。
    HapiListGroupHeader(
        text = text,
        horizontalPadding = MaterialTheme.spacing.xxxl,
        topPadding = 6.dp,
        bottomPadding = 6.dp,
    )
}

/**
 * 读屏句子的分隔符（2026-11-23）：中文用全角逗号，其余语言用 ASCII 逗号 + 空格。
 * 之前硬编码「，」会让英文/俄语界面的 content-desc 里混入中文标点。
 */
internal fun sentenceSeparator(language: String): String =
    if (language == "zh") "，" else ", "

/** 多选状态：由列表页算好，行只负责读和回传（2026-12-08）。null = 不在多选模式。 */
internal data class SessionSelectionState(
    val selectedIds: Set<String>,
    /** 勾上这一行会一起处理的子会话数。 */
    val subtreeCount: (String) -> Int,
    val toggle: (SessionRowUi) -> Unit,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SessionRow(
    row: SessionRowUi,
    onOpen: (String) -> Unit,
    onLongPress: (SessionRowUi) -> Unit,
    modifier: Modifier = Modifier,
    /** 只有「调度中」的父会话行会用到：点这行小字去子会话设置。 */
    onOpenOrchestrationSettings: (() -> Unit)? = null,
    /** 当前行名下有没有子会话（只看这一屏里看得到的）。 */
    hasChildren: Boolean = false,
    /** 这一行自己的子会话是否已收起。 */
    collapsed: Boolean = false,
    /** 搜索时被这一行收起的命中数；0 = 不提示。 */
    foldedResultCount: Int = 0,
    /** 归档视图：扁平行，不缩进、不显示折叠箭头。 */
    flat: Boolean = false,
    /** 玻璃家族：这一行属于一张分组玻璃卡（首尾行负责圆角与外部间距）。 */
    carded: Boolean = false,
    cardedTop: Boolean = false,
    cardedBottom: Boolean = false,
    onToggleChildren: (() -> Unit)? = null,
    /** 任务管家 / 任务目标会话标记（2026-11-25）。 */
    tag: SessionTag? = null,
    /** 副标题与读屏是否包含项目/工作目录；生产由设置控制，预览/测试默认保留（217）。 */
    showSessionPath: Boolean = true,
    /** 长按菜单正按在这一行：1.015 缩放 + 4% 轻底，只画不改布局。 */
    pressed: Boolean = false,
    /** 长按拖选（S-12）：返回 true 表示菜单已接收这次手势；touch 是触点根坐标。 */
    onPressMenuStart: ((SessionRowUi, Rect, Offset) -> Boolean)? = null,
    onPressMenuMove: ((Offset) -> Unit)? = null,
    onPressMenuEnd: (() -> Unit)? = null,
    /** 增删动效（M-21）：首次出现时从 55% 高度长到 100%。 */
    growOnAppear: Boolean = false,
    onGrowConsumed: () -> Unit = {},
    /** 分组玻璃卡的实际矩形（窗口坐标，已扣掉行距）：分组卡的折射用。 */
    onCardBounds: ((Rect) -> Unit)? = null,
    /** 多选模式（2026-12-08）：非空时显示复选框，点整行切换选择，长按菜单让位。 */
    selection: SessionSelectionState? = null,
) {
    val selectionMode = selection != null
    val selected = selection?.selectedIds?.contains(row.id) == true
    val summary = row.summary
    val status = row.status()
    val job = row.visibleJob
    // 分钟级 tick 提到行级：可见那一行和读屏那句话共用同一个“现在”，
    // 免得朗读到十几分钟前的耗时。只有运行中的 job 需要 tick；完成态用
    // updatedAt 定格，不再每分钟重组。
    val jobNow by produceState(System.currentTimeMillis(), job) {
        if (job?.isRunning != true) return@produceState
        while (true) {
            value = System.currentTimeMillis()
            delay(60_000)
        }
    }
    // 长任务的进度也并进整行那句话（读屏不新增第二个焦点）。
    val jobSpoken = job?.let {
        val context = LocalContext.current
        attachedJobText(
            job = it,
            nowMs = jobNow,
            left = { value -> context.getString(R.string.sessions_job_left, value) },
            noHeartbeat = { value -> context.getString(R.string.sessions_job_no_heartbeat, value) },
        )
    }
    val actionsLabel = stringResource(R.string.chat_session_actions)
    val quickMenuLabel = stringResource(R.string.sessions_action_quick_menu)
    // 编排关系只算一次，视觉行和读屏共用（2026-11-10 去重）。
    // 之前 stateDescription 和这行小字各念一遍，再叠上右列状态、时间、路径，
    // 一个父会话要念七八个片段，曹大人实测「非常不高效」。
    val orchestrationParts = buildList {
        row.parentName?.let { add(stringResource(R.string.session_row_spawned_by, it)) }
        if (row.parentArchived) add(stringResource(R.string.session_row_parent_archived))
        if (row.childCount > 0) add(stringResource(R.string.session_row_children_count, row.childCount))
        if (row.runningChildren > 0) {
            add(stringResource(R.string.session_row_children_running, row.runningChildren))
        }
        if (row.waitingChildren > 0) {
            add(stringResource(R.string.session_row_children_waiting, row.waitingChildren))
        }
        if (row.unreadChildren > 0) {
            add(stringResource(R.string.session_row_children_unread, row.unreadChildren))
        }
        if (foldedResultCount > 0) {
            add(stringResource(R.string.sessions_children_folded_results, foldedResultCount))
        }
    }
    val orchestration = orchestrationParts.joinToString(" · ")
    // 读屏只读这一句：标题 → 状态 → 离线 → 子会话/编排 → 折叠 → 路径 → 时间。
    // 「已读」不再念：默认状态不占朗读时间。
    val spokenStatus = when (status) {
        SessionStatus.NeedsAction -> stringResource(R.string.session_status_needs_action)
        SessionStatus.Working, SessionStatus.WaitingBackground ->
            stringResource(R.string.session_row_running)
        SessionStatus.Unread -> stringResource(R.string.session_row_unread)
        // 已停止/已归档：行尾已经有「离线」，电源标只是视觉补充，不重复念。
        SessionStatus.Stopped, SessionStatus.Idle -> null
    }
    val tagLabel = when (tag) {
        SessionTag.BUTLER -> stringResource(R.string.session_mark_butler)
        SessionTag.TASK -> stringResource(R.string.session_mark_task)
        null -> null
    }
    val spoken = buildList {
        add(row.title)
        tagLabel?.let { add(it) }
        if (summary.metadata?.protectedAt != null) add(stringResource(R.string.session_mark_protected))
        spokenStatus?.let { add(it) }
        jobSpoken?.let { add(it) }
        addAll(orchestrationParts)
        if (hasChildren && !flat) {
            add(
                stringResource(
                    if (collapsed) R.string.detail_section_collapsed else R.string.detail_section_expanded,
                ),
            )
        }
        addAll(
            sessionMetaParts(
                row = row,
                showSessionPath = showSessionPath,
                offlineLabel = stringResource(R.string.session_row_offline),
                machineLabel = row.machine?.let { machineFilterLabel(it) },
            ),
        )
        add(spokenRelativeAge(summary.updatedAt))
    }.joinToString(sentenceSeparator(LocalConfiguration.current.locales[0].language))
    // 箭头方向和读屏的自定义操作共用同一组词：展开/收起是动作，不是状态。
    val toggleLabel = stringResource(
        if (collapsed) R.string.sessions_children_expand else R.string.sessions_children_collapse,
    )
    val toggleStateLabel = stringResource(
        if (collapsed) R.string.detail_section_collapsed else R.string.detail_section_expanded,
    )
    val canToggle = hasChildren && !flat && onToggleChildren != null
    val canOpenSettings = (row.runningChildren > 0 || row.waitingChildren > 0) &&
        onOpenOrchestrationSettings != null
    val orchestrationLabel = stringResource(R.string.settings_section_orchestration)
    val rowStart = if (flat) 20.dp else (20 + 16 * row.depth.coerceIn(0, 3)).dp
    // 长按拖选（S-12）需要的行内状态：触点要换算到根坐标才能命中浮起菜单。
    val pressInteraction = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    var rowBounds by remember { mutableStateOf(Rect.Zero) }
    val currentPressStart = rememberUpdatedState(onPressMenuStart)
    val currentPressMove = rememberUpdatedState(onPressMenuMove)
    val currentPressEnd = rememberUpdatedState(onPressMenuEnd)
    // M-21：筛选刚补进来的行从 55% 高度长到 100%；只动缩放，不改变布局高度。
    val growProgress = remember { Animatable(if (growOnAppear) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (growOnAppear) {
            onGrowConsumed()
            growProgress.animateTo(1f, tween(Motion.Short, easing = Motion.Enter))
        }
    }
    // 长按菜单正压着这一行：轻微提起 + 4% 轻底，只动绘制层，不改布局。
    val lift by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(Motion.Micro, easing = Motion.Easing),
        label = "session-row-lift",
    )
    val liftTint = MaterialTheme.colorScheme.onSurface
    // 玻璃家族的分组卡：首尾行各带一半圆角，中间行直角；同组行之间不留缝，
    // 只留组与组之间的 4/6dp。纸张家族不进这条分支，布局原样。
    val rowCarded = carded && MaterialTheme.hapi.glassSurface != null
    val rowDark = MaterialTheme.hapi.isDark
    // 卡片换成液态玻璃（2026-12-13 曹大人）：填充走 glassSurface，背景的光
    // 从卡里透出来；沿口、顶沿薄雾、底沿内阴影、颗粒全按玻璃材质画。
    val rowGlass = hapiGlassMaterial()
    val cardShape = RoundedCornerShape(
        topStart = if (cardedTop) MaterialTheme.radii.card else 0.dp,
        topEnd = if (cardedTop) MaterialTheme.radii.card else 0.dp,
        bottomStart = if (cardedBottom) MaterialTheme.radii.card else 0.dp,
        bottomEnd = if (cardedBottom) MaterialTheme.radii.card else 0.dp,
    )
    // 文字区和箭头拆成两个语义节点（2026-11-10 曹大人实测「折叠不动了」）：
    // 整行 clearAndSetSemantics 会把箭头一起清掉，读屏摸不到它。现在文字区
    // 一句话读完，箭头留在外面独立成按钮，停上去双击就是折叠/展开。
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (rowCarded) {
                    Modifier
                        .padding(horizontal = 12.dp)
                        .padding(
                            top = if (cardedTop) 4.dp else 0.dp,
                            bottom = if (cardedBottom) 6.dp else 0.dp,
                        )
                        // 卡片矩形（2026-12-13）：必须量在两层 padding 之后，
                        // 拿到的才是卡片本身——量在行的外层会把 12dp 行距和
                        // 上下 4/6dp 组距也算进去，透镜环就画在卡的外面。
                        .then(
                            if (onCardBounds != null) {
                                Modifier.onGloballyPositioned {
                                    onCardBounds(it.boundsInWindow())
                                }
                            } else {
                                Modifier
                            },
                        )
                        // 整组只由末行投影：浅色下卡片浮在底光上；向上的模糊会
                        // 盖到上一行，所以裁掉上沿之外的部分。深色不投影，组内
                        // 的顶沿受光由首行自己画。
                        .then(
                            if (cardedBottom) {
                                Modifier.hapiCardLift(
                                    fill = rowGlass.fill.compositeOver(MaterialTheme.colorScheme.background),
                                    radius = MaterialTheme.radii.card,
                                    grouped = true,
                                    topLight = false,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .clip(cardShape)
                        .background(rowGlass.fill)
                        // 行之间的分隔线和外沿仍用中性细线：玻璃沿口只画在
                        // 组的首末行上，每一行都描白沿口会变成一排亮横线。
                        .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, cardShape)
                        .drawWithContent {
                            // 首行：顶沿薄雾，只占顶部一条窄带，中间不压。
                            if (cardedTop && rowGlass.sheenAlpha > 0f) {
                                val sheenHeight = 18.dp.toPx()
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = rowGlass.sheenAlpha * 0.6f),
                                            Color.Transparent,
                                        ),
                                        startY = 0f,
                                        endY = sheenHeight,
                                    ),
                                    size = Size(size.width, sheenHeight),
                                )
                            }
                            // 首行还画 1px 白线（深色才画）：玻璃顶沿要有那道边。
                            if (cardedTop && rowDark) {
                                val hairline = 1.dp.toPx()
                                drawLine(
                                    color = Color.White.copy(alpha = 0.26f),
                                    start = Offset(0f, hairline / 2f),
                                    end = Offset(size.width, hairline / 2f),
                                    strokeWidth = hairline,
                                )
                            }
                            // 末行：底沿内阴影，玻璃才有厚度，不是一张贴纸。
                            if (cardedBottom && rowGlass.innerShadeAlpha > 0f) {
                                val shade = 2.dp.toPx()
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color.Black.copy(alpha = rowGlass.innerShadeAlpha),
                                        ),
                                        startY = size.height - shade,
                                        endY = size.height,
                                    ),
                                    topLeft = Offset(0f, size.height - shade),
                                    size = Size(size.width, shade),
                                )
                            }
                            drawRect(brush = hapiGrainBrush(), alpha = rowGlass.grainAlpha)
                            drawContent()
                        }
                } else {
                    Modifier
                },
            )
            // M-21：新行从 55% 高度长到 100%，锚在顶部，下面的行由 placement 接住。
            // 长按提起态只叠在同一 graphicsLayer 上，不参与测量。
            .graphicsLayer {
                val grow = growProgress.value
                val liftValue = lift
                if (grow < 1f) {
                    scaleY = 0.55f + 0.45f * grow
                    transformOrigin = TransformOrigin(0f, 0f)
                } else if (liftValue > 0f) {
                    val scale = 1f + 0.015f * liftValue
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                }
            }
            // 4% onSurface 轻底：drawBehind 不影响行的测量尺寸和间距。
            .drawBehind {
                if (lift > 0f) {
                    val inset = 4.dp.toPx()
                    drawRoundRect(
                        color = liftTint.copy(alpha = 0.04f * lift),
                        topLeft = Offset(inset, 0f),
                        size = Size((size.width - inset * 2).coerceAtLeast(0f), size.height),
                        cornerRadius = CornerRadius(12.dp.toPx()),
                    )
                }
            }
            // 压暗表达「断开」（对齐 web）：在线是常态，只标例外，不加在线点。
            // 归档行统一 75% 文字对比（V2.1 3.1）：父行、叶行、聚合行同一档，
            // 不再一深一淡像两种东西。
            .alpha(
                when {
                    row.isArchived() -> 0.75f
                    summary.active -> 1f
                    else -> 0.5f
                },
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = MaterialTheme.spacing.xxxl),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = null,
                    modifier = Modifier.padding(start = MaterialTheme.spacing.md),
                )
            }
            // 极简两行（微信风格，2026-10-08 定稿）：左「头像」= agent 火花图标，
            // 中「标题 / 路径」，右「时间 / 状态（未读·需要授权）」。原来的灰色
            // 消息预览行按用户要求去掉。
            Row(
                modifier = Modifier
                    .weight(1f)
                    .onGloballyPositioned { rowBounds = it.boundsInRoot() }
                    // 轻点仍走标准 clickable（保留 ripple、滚动取消与 48dp 触点）；
                    // 长按由下面的 pointerInput 计时，到点后接管整条手势，松手不再触发点击。
                    .clickable(
                        interactionSource = pressInteraction,
                        indication = LocalIndication.current,
                        onClick = {
                            if (selection != null) selection.toggle(row) else onOpen(row.id)
                        },
                    )
                    .semantics {
                        onLongClick(label = quickMenuLabel) {
                            val startMenu = currentPressStart.value ?: return@onLongClick false
                            startMenu(row, rowBounds, rowBounds.center)
                        }
                    }
                    .pointerInput(row.id, selectionMode) {
                        // 多选模式下长按菜单失效：此时整行只负责勾选。
                        if (selectionMode) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val pointerId = down.id
                            val start = down.position
                            var pressPosition = start
                            var canceled = false
                            var lifted = false
                            // 长按前不消费任何事件：这段时间的滚动和点击归外层。
                            withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.firstOrNull { it.id == pointerId }
                                    if (change == null) {
                                        canceled = true
                                        return@withTimeoutOrNull
                                    }
                                    if (!change.pressed) {
                                        lifted = true
                                        return@withTimeoutOrNull
                                    }
                                    pressPosition = change.position
                                    if (change.isConsumed ||
                                        (change.position - start).getDistance() >
                                        viewConfiguration.touchSlop
                                    ) {
                                        canceled = true
                                        return@withTimeoutOrNull
                                    }
                                }
                            }
                            if (canceled || lifted) return@awaitEachGesture
                            val startMenu = currentPressStart.value ?: return@awaitEachGesture
                            // 菜单以长按那一点为原点：触点从行内坐标换算到根坐标。
                            if (!startMenu(row, rowBounds, rowBounds.topLeft + pressPosition)) {
                                return@awaitEachGesture
                            }
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            // 接管后消费位移，列表不再跟着滚；松手时执行/取消。
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    currentPressEnd.value?.invoke()
                                    break
                                }
                                change.consume()
                                currentPressMove.value?.invoke(rowBounds.topLeft + change.position)
                            }
                        }
                    }
                    // 文字区只读一句话（2026-11-10）：标题、状态、编排小字、路径、
                    // 时间、右列状态原来各念一遍，一个父会话要七八段。长按菜单在
                    // TalkBack 下够不着，仍以自定义操作暴露。
                    .clearAndSetSemantics {
                        contentDescription = spoken
                        onClick {
                            onOpen(row.id)
                            true
                        }
                        customActions = buildList {
                            add(CustomAccessibilityAction(actionsLabel) { onLongPress(row); true })
                            if (canToggle) {
                                add(
                                    CustomAccessibilityAction(toggleLabel) {
                                        onToggleChildren?.invoke()
                                        true
                                    },
                                )
                            }
                            if (canOpenSettings) {
                                add(
                                    CustomAccessibilityAction(orchestrationLabel) {
                                        onOpenOrchestrationSettings?.invoke()
                                        true
                                    },
                                )
                            }
                        }
                    }
                    .testTag("session-row")
                    // 8dp keeps the old content-to-gap rhythm: rows shrank from three
                    // text lines to two, and the unchanged 10dp read as oversized
                    // gaps between the now-shorter items (device feedback).
                    // 子会话往右缩进一层（2026-11-05），最多三层。层级只影响左边距，
                    // 不改排序——会话还是按时间/置顶排，关系靠缩进和那行小字表达。
                    .padding(
                        start = rowStart,
                        top = MaterialTheme.spacing.lg,
                        bottom = MaterialTheme.spacing.lg,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AgentFlavorIcon(row.flavor, modifier = Modifier.size(if (!flat && row.depth > 0) 18.dp else 22.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = row.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if ((hasChildren && !flat) || row.unread) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        tagLabel?.let {
                            Spacer(Modifier.width(6.dp))
                            SessionTagPill(label = it)
                        }
                        if (summary.metadata?.protectedAt != null) {
                            Spacer(Modifier.width(6.dp))
                            // V2.1：保护态收成微型单色徽标，读屏文本仍由整行合并描述承担。
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .size(12.dp)
                                    .clearAndSetSemantics { },
                            )
                        }
                    }
                    if (orchestration.isNotEmpty()) {
                        val hasAttention = row.waitingChildren > 0 || row.unreadChildren > 0
                        Text(
                            text = orchestration,
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                row.waitingChildren > 0 -> MaterialTheme.hapiSemantic.attention
                                row.runningChildren > 0 -> MaterialTheme.hapiSemantic.running
                                hasAttention -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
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
                    // 未确认的模型错误：列表先给一行提示，处理入口在聊天页横幅。
                    summary.metadata?.lastModelError
                        ?.takeIf { it.acknowledgedAt == null && !it.recovered }
                        ?.let { error ->
                            Text(
                                text = stringResource(error.titleRes, error.kind),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    MetaLine(row, showSessionPath)
                    job?.let { AttachedJobLine(it, jobNow) }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    horizontalAlignment = Alignment.End,
                    // 不锁最小宽度：锁 64dp 会让长标题提前截断（2026-12-12 实测
                    // 「《理性消费三词》口播剪辑制作」被吃掉两个字）。信息优先。
                    modifier = Modifier.clearAndSetSemantics { },
                ) {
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
            if (canToggle) {
                // 放行尾而不是标题左边：标题左移会让父行标题缩进比子行还深，
                // 树形关系读起来会反。48dp 触点，视觉箭头只有 20dp。
                // 独立语义节点：读屏停在箭头上直接双击收起/展开。
                IconButton(
                    onClick = { onToggleChildren?.invoke() },
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { stateDescription = toggleStateLabel },
                ) {
                    // 折叠/展开用同一个箭头转 180°（M-01 组件档），不再换图标闪一下。
                    val chevronMotion = LocalAmbientMotion.current &&
                        android.animation.ValueAnimator.areAnimatorsEnabled()
                    val chevron by animateFloatAsState(
                        targetValue = if (collapsed) 0f else 180f,
                        animationSpec = if (chevronMotion) {
                            Motion.spatialIn(Motion.Short)
                        } else {
                            snap()
                        },
                        label = "children-chevron",
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_down_stroke),
                        contentDescription = toggleLabel,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp).rotate(chevron),
                    )
                }
            }
        }
        // 组内行分隔线：只画在卡片内部，起点跟着文字缩进，末行不画。
        if (rowCarded && !cardedBottom) {
            HorizontalDivider(
                modifier = Modifier.padding(
                    start = rowStart,
                    end = MaterialTheme.spacing.xxxl,
                ),
                thickness = 0.5.dp,
                // 浅色纸面上 0.7 会读成表格线；压到 0.4 只留一道呼吸缝。
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (rowDark) 0.7f else 0.4f),
            )
        }
    }
}

/**
 * 子窗口 / 管家标记：小胶囊 + 左侧带柔光圆点。读屏由外层 [spoken] 统一读
 * tagLabel，这里整块清掉语义，避免同一个标签念两遍。
 */
@Composable
private fun SessionTagPill(label: String) {
    val shape = RoundedCornerShape(percent = 50)
    val dark = MaterialTheme.hapi.isDark
    val primary = MaterialTheme.colorScheme.primary
    // 信息标签不该读成按钮：填充/描边/文字全走中性，只有圆点保留一点玉色。
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val pillFill = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f)
    val pillBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.9f)
    val dotColor = primary.copy(alpha = 0.85f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(shape)
            .background(pillFill)
            .border(0.5.dp, pillBorder, shape)
            .padding(start = 5.dp, end = 7.dp, top = MaterialTheme.spacing.xxs, bottom = MaterialTheme.spacing.xxs)
            .clearAndSetSemantics { },
    ) {
        Box(
            modifier = Modifier
                .size(11.dp)
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                dotColor.copy(alpha = 0.28f),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = size.minDimension / 2f,
                        ),
                        radius = size.minDimension / 2f,
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(dotColor.copy(alpha = 0.90f)),
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            color = textColor,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            maxLines = 1,
        )
    }
}

/**
 * 右侧状态列：**一次只表达一件事**（见 [SessionStatus]）。
 *
 * - 需要处理：警示橙胶囊，写清等你做什么；
 * - 正在回复：蓝色小转圈 + 「运行中」；
 * - 未读：主色胶囊「未读」。用主色不用错误红——红是留给失败的，
 *   一屏七八个红胶囊会读成「全出错了」；
 * - 已停止 / 已归档：电源小标（2026-11-22），整行淡化 + 「离线」仍是主通道；
 * - 已读：什么都不画，空着就是正常。
 *
 * todo 进度是另一条信息，接在状态下面，不影响这四档。
 */
@Composable
private fun SessionStatusLabel(row: SessionRowUi) {
    val summary = row.summary
    when (row.status()) {
        SessionStatus.NeedsAction -> HapiStatusPill(
            text = pendingLabel(row),
            tone = HapiTone.Attention,
        )
        SessionStatus.WaitingBackground -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xs),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(12.dp).testTag("session-background"),
                strokeWidth = 2.dp,
                color = MaterialTheme.hapiSemantic.running,
            )
            Text(
                text = stringResource(R.string.session_row_waiting_background, summary.backgroundTaskCount),
                style = MaterialTheme.typography.labelSmall,
                // 小字用中性色：主色绿作 11sp 文字只有约 4.5:1，状态含义交给转圈（2026-11-06）。
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        SessionStatus.Working -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xs),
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // V2.1：未读从行内圆点剥到右侧时间戳下方，用主色写字（3.1）。
        // 有未读子会话的父行写「N 未读」，单行写「未读」；读屏仍由整行那句
        // stateDescription 负责，这里不另建语义节点。
        SessionStatus.Unread -> Text(
            text = if (row.unreadChildren > 0) {
                stringResource(R.string.session_row_children_unread, row.unreadChildren)
            } else {
                stringResource(R.string.session_row_unread)
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
        )
        // 停止/已归档的电源标（2026-11-22，上游 35898c09）：放进同一列，
        // 一次仍只表达一件事。整行已经淡化并写了「离线」，这里不建语义节点。
        SessionStatus.Stopped -> Icon(
            painterResource(R.drawable.ic_presence_stopped),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = MaterialTheme.spacing.sm)
                .size(12.dp)
                .testTag("session-stopped"),
        )
        SessionStatus.Idle -> Unit
    }
    summary.todoProgress?.let { progress ->
        Text(
            text = "☑ ${progress.completed}/${progress.total}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = MaterialTheme.spacing.xxs),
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

// `project · worktree · machine`, composed in the ViewModel (machine only
// when it disambiguates). showSessionPath=false keeps machine/offline only.
internal fun sessionMetaParts(
    row: SessionRowUi,
    showSessionPath: Boolean,
    offlineLabel: String,
    machineLabel: String?,
): List<String> = buildList {
    if (showSessionPath) {
        row.meta?.takeIf { it.isNotBlank() }?.let { add(it) }
    }
    row.flavor?.takeIf { it.isNotBlank() }?.let { add(Flavors.label(it)) }
    machineLabel?.let { add(it) }
    if (!row.summary.active) add(offlineLabel)
}

@Composable
private fun MetaLine(row: SessionRowUi, showSessionPath: Boolean) {
    val meta = sessionMetaParts(
        row = row,
        showSessionPath = showSessionPath,
        offlineLabel = stringResource(R.string.session_row_offline),
        machineLabel = row.machine?.let { machineFilterLabel(it) },
    ).joinToString(" · ").takeIf { it.isNotEmpty() } ?: return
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

/**
 * 会话级长任务（tiann/hapi#1404，上游 35898c09）：label，其次剩余量或百分比，
 * 最后是已耗时（不是 ETA），右侧一条 3dp 细进度条；没有总量时走不定进度。
 * 超过 15 分钟没有心跳转警示橙并写「无心跳」，不把冻结的进度假装成实时。
 *
 * 颜色走本地语义色（运行绿 / 等你处理橙），不再写死上游的十六进制。
 * 这一行在整行 clearAndSetSemantics 的文字区内，读屏只通过整行那句话播报。
 */
/** 进程内已播过完成流光的 jobKey：按 key 只播一次。 */
private val completionShimmersPlayed = mutableSetOf<String>()

/** CountUp 与完成流光参数（2026-11-23，ReactBits 提案 1–7）。 */
private const val COUNT_POP_SCALE = 1.08f
private const val SHIMMER_ALPHA_BASE = 0.85f
private const val SHIMMER_ALPHA_PEAK = 0.93f

@Composable
private fun AttachedJobLine(job: AttachedJob, now: Long) {
    // 耗时与心跳年龄的 tick 由调用行统一驱动，可见文字与读屏共用同一个 now。
    val context = LocalContext.current
    val style = MaterialTheme.typography.bodySmall
    val numberStyle = style.copy(fontFeatureSettings = "tnum")
    val completed = job.status == "completed"
    val animationsEnabled = LocalAmbientMotion.current && ValueAnimator.areAnimatorsEnabled()
    // 完成态：本行短暂保留，用 onSurface 的一次性流光收尾；运行态沿用绿/琥珀。
    val baseColor = when {
        completed -> MaterialTheme.colorScheme.onSurface.copy(alpha = SHIMMER_ALPHA_BASE)
        job.isStale(now) -> MaterialTheme.hapiSemantic.attention
        else -> MaterialTheme.hapiSemantic.running
    }
    // 完成流光：只在 running -> completed 时播；行不在组合里（被滚走/当时不可见）
    // 就不会触发；同一个 jobKey 进程内只播一次；系统关动画直接停在完成色。
    val shine = remember(job.key) { Animatable(0f) }
    var previousStatus by remember(job.key) { mutableStateOf(job.status) }
    LaunchedEffect(job.status) {
        val wasRunning = previousStatus == "running"
        previousStatus = job.status
        if (wasRunning && completed && completionShimmersPlayed.add(job.key) && animationsEnabled) {
            shine.animateTo(1f, tween(Motion.ShimmerRise))
            shine.animateTo(0f, tween(Motion.ShimmerFall))
        }
    }
    // 完成量 CountUp：只影响视觉；读屏用的 attachedJobText 始终拿终值。
    val animatedDone by animateFloatAsState(
        targetValue = job.done?.toFloat() ?: 0f,
        animationSpec = if (animationsEnabled) tween(Motion.CountUp) else snap(),
        label = "job-done",
    )
    val doneForDisplay = job.done?.let {
        if (animationsEnabled) animatedDone.roundToInt().toDouble() else it
    }
    // 抵达回弹：只在完成量到达 100% 或任务完成时，数字一次性放大到 1.08 再回 1。
    // 不按每次进度增量播放，避免长任务一路抖；按 job.key 记住上一次显示值。
    val countPop = remember(job.key) { Animatable(1f) }
    var previousDone by remember(job.key) { mutableStateOf(job.done ?: 0.0) }
    LaunchedEffect(job.done, job.percent, animationsEnabled) {
        val currentDone = job.done ?: 0.0
        val increased = currentDone > previousDone
        previousDone = currentDone
        if (!animationsEnabled) {
            countPop.snapTo(1f)
        } else if (increased && (job.percent == 100 || job.status == "completed")) {
            countPop.snapTo(1f)
            countPop.animateTo(COUNT_POP_SCALE, tween(Motion.CountPopRise))
            countPop.animateTo(1f, tween(Motion.CountPopFall))
        }
    }
    val parts = attachedJobParts(
        job = job,
        nowMs = now,
        left = { value -> context.getString(R.string.sessions_job_left, value) },
        noHeartbeat = { value -> context.getString(R.string.sessions_job_no_heartbeat, value) },
        doneForDisplay = doneForDisplay,
    )
    BoxWithConstraints(
        modifier = Modifier.padding(top = MaterialTheme.spacing.xxs).testTag("session-attached-job"),
    ) {
        // 数字（右段）永不省略：左段 label 让出空间、单行省略；耗时只有在
        // 「右段 + 进度条 + 最小 label 宽度」都装得下时才整段出现，否则整段
        // 隐藏——不允许半个数字或省略号出现在数量里。
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val progressWidth = parts.progress?.let {
            measurer.measure(it, numberStyle, maxLines = 1, softWrap = false).size.width
        } ?: 0
        val timeSuffix = if (parts.progress != null) " · ${parts.time}" else parts.time
        val timeWidth = measurer.measure(timeSuffix, numberStyle, maxLines = 1, softWrap = false).size.width
        val barWidth = with(density) { 56.dp.roundToPx() }
        val gap = with(density) { 8.dp.roundToPx() }
        val labelMinWidth = with(density) { 56.dp.roundToPx() }
        val showTime = showAttachedJobElapsed(
            availableWidthPx = constraints.maxWidth,
            progressWidthPx = progressWidth,
            elapsedWidthPx = timeWidth,
            fixedWidthPx = barWidth + gap * 2,
            labelMinWidthPx = labelMinWidth,
        )
        val rightText = listOfNotNull(parts.progress, parts.time.takeIf { showTime }).joinToString(" · ")
        // 完成态只改 onSurface 的明度（±8%），不引入金/绿彩色。
        val labelColor = if (completed) {
            MaterialTheme.colorScheme.onSurface.copy(
                alpha = SHIMMER_ALPHA_BASE + (SHIMMER_ALPHA_PEAK - SHIMMER_ALPHA_BASE) * shine.value,
            )
        } else {
            baseColor
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = parts.label,
                style = style,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (rightText.isNotEmpty()) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = rightText,
                    style = numberStyle,
                    color = baseColor,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.scale(countPop.value),
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            val fraction = job.fraction
            val barModifier = Modifier.width(56.dp).height(3.dp)
            if (fraction != null) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = barModifier,
                    color = baseColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    drawStopIndicator = {},
                )
            } else if (job.isRunning) {
                // 完成态没有可靠比例就不画不定进度条：那条会一直动，读作还在跑。
                LinearProgressIndicator(
                    modifier = barModifier,
                    color = baseColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }
        }
    }
}

/**
 * 把进度文案拆成三段：label（可省略）、数量段（永不省略）、耗时。
 * 数量段与耗时之间用 ` · ` 连接，拼起来和原来一句话的文本完全一致。
 */
internal data class AttachedJobParts(
    val label: String,
    val progress: String?,
    val time: String,
)

internal fun attachedJobParts(
    job: AttachedJob,
    nowMs: Long,
    left: (String) -> String,
    noHeartbeat: (String) -> String,
    /** 视觉用的完成量（CountUp 帧值）；缺省用 job 的终值（读屏一直用终值）。 */
    doneForDisplay: Double? = job.done,
): AttachedJobParts {
    val unit = job.unit?.let { " $it" } ?: ""
    val remaining = job.remaining
    val percent = job.percent
    val progress = when {
        remaining != null -> left(formatJobQuantity(remaining) + unit)
        percent != null -> buildString {
            append(percent).append('%').append(" · ")
            append(formatJobQuantity(doneForDisplay ?: job.done ?: 0.0))
            append('/')
            append(formatJobQuantity(job.total ?: 0.0))
            append(unit)
        }
        else -> null
    }
    val time = when {
        // 完成态把耗时定格在最后一次更新时间，不再随分钟 tick 增长。
        job.status == "completed" -> formatCompactElapsed(maxOf(0, job.updatedAt - job.startedAt))
        job.isStale(nowMs) -> noHeartbeat(formatCompactElapsed(maxOf(0, nowMs - job.heartbeatAt)))
        else -> formatCompactElapsed(maxOf(0, nowMs - job.startedAt))
    }
    return AttachedJobParts(label = job.label, progress = progress, time = time)
}

/**
 * 耗时是否放得下：右段数量 + 耗时 + 进度条/间距之后，label 至少还剩
 * [labelMinWidthPx]。放不下就整段隐藏，不出现半个数字。
 */
internal fun showAttachedJobElapsed(
    availableWidthPx: Int,
    progressWidthPx: Int,
    elapsedWidthPx: Int,
    fixedWidthPx: Int,
    labelMinWidthPx: Int,
): Boolean = availableWidthPx - progressWidthPx - elapsedWidthPx - fixedWidthPx >= labelMinWidthPx

/** `label · remaining or percent · elapsed`（web `formatAttachedJobProgress` 的紧凑版）。 */
internal fun attachedJobText(
    job: AttachedJob,
    nowMs: Long,
    left: (String) -> String,
    noHeartbeat: (String) -> String,
): String {
    val parts = attachedJobParts(job, nowMs, left, noHeartbeat)
    return listOfNotNull(parts.label, parts.progress, parts.time).joinToString(" · ")
}

@Composable
private fun ReconnectingBanner() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(12.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.sessions_reconnecting),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun OfflineBanner() {
    // 文字直接用 error 红（2026-11-05）：浅色下 onErrorContainer 是暗棕，
    // 压在淡红底上读不出「这是异常」，和深色那整条深红对不上。
    PlainSurface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.error,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(R.string.sessions_offline_banner),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.sm),
        )
    }
}

/** 生效中的筛选：胶囊 + ✕。整体 44dp 触点，读屏念「…筛选，双击清除」。 */
@Composable
private fun ActiveFilterChip(label: String, onClear: () -> Unit) {
    val clearLabel = stringResource(R.string.sessions_clear_filter)
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClear)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                customActions = listOf(
                    androidx.compose.ui.semantics.CustomAccessibilityAction(clearLabel) {
                        onClear(); true
                    },
                )
            }
            .padding(start = 14.dp, end = MaterialTheme.spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Icon(
            painter = painterResource(R.drawable.ic_close_stroke),
            contentDescription = clearLabel,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun EmptyState(
    hasLoaded: Boolean,
    isOffline: Boolean,
    isReconnecting: Boolean,
    searching: Boolean,
    hasFilters: Boolean = false,
    onRetry: () -> Unit = {},
) {
    val loading = !hasLoaded && !isOffline
    // 有数据、搜索词非空却一条不剩：这是搜索空结果，不是「还没有会话」。
    val searchEmpty = searching && hasLoaded
    // 有过滤条件把列表清空：提示改条件或重置，别说成「还没有会话」。
    val filterEmpty = hasFilters && hasLoaded && !searchEmpty && !isOffline
    // verticalScroll 让下拉刷新在没有内容时也能用。
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = if (loading) Arrangement.Top else Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        InlineLoading(
            loading = loading,
            label = stringResource(
                if (isReconnecting) R.string.components_loading_connecting
                else R.string.components_loading_reading,
            ),
            slowLabel = stringResource(R.string.sessions_loading_slow),
            modifier = Modifier.fillMaxWidth(),
        )
        if (!loading) {
            app.hapi.companion.ui.components.EmptyView(
                icon = when {
                    searchEmpty -> androidx.compose.material.icons.Icons.Filled.Search
                    filterEmpty -> androidx.compose.material.icons.Icons.Filled.List
                    isOffline -> androidx.compose.material.icons.Icons.Filled.Warning
                    else -> androidx.compose.material.icons.Icons.Filled.List
                },
                title = stringResource(
                    when {
                        searchEmpty -> R.string.sessions_search_empty_title
                        filterEmpty -> R.string.sessions_filter_empty_title
                        isOffline -> R.string.sessions_empty_offline_title
                        else -> R.string.sessions_empty_title
                    },
                ),
                message = stringResource(
                    when {
                        searchEmpty -> R.string.sessions_search_empty_hint
                        filterEmpty -> R.string.sessions_filter_empty_hint
                        isOffline -> R.string.sessions_empty_offline_hint
                        else -> R.string.sessions_empty_hint
                    },
                ),
                actionLabel = if (isOffline) stringResource(R.string.runtime_retry) else null,
                onAction = if (isOffline) onRetry else null,
            )
        }
    }
}

// ------------------------------------------------------ removal ghosts (M-21) --

private data class RemovedRowGhost(val row: SessionRowUi, val bounds: Rect)

/**
 * 被筛选/归档移出列表的行：在旧位置原地收缩淡出。
 *
 * LazyColumn 的 `animateItem` 只支持淡出、不支持尺寸插值，而元素一离开数据源
 * 就无法再改它的高度；这里用一层 200ms 的视觉幽灵补上「移除项收缩」。
 * 幽灵不注册语义、不接管触摸，读屏和测试仍只看真实列表。
 */
@Composable
private fun RemovedRowsOverlay(ghosts: List<RemovedRowGhost>) {
    if (ghosts.isEmpty()) return
    val progress = remember { Animatable(0f) }
    LaunchedEffect(ghosts) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(Motion.Short, easing = Motion.Exit))
    }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() },
    ) {
        ghosts.forEach { ghost ->
            val left = with(density) { (ghost.bounds.left - origin.x).toDp() }
            val top = with(density) { (ghost.bounds.top - origin.y).toDp() }
            val width = with(density) { ghost.bounds.width.toDp() }
            val height = with(density) { ghost.bounds.height.toDp() }
            Box(
                modifier = Modifier
                    .offset { IntOffset(left.roundToPx(), top.roundToPx()) }
                    .width(width)
                    .height(height)
                    .graphicsLayer {
                        alpha = 1f - progress.value
                        scaleY = 1f - 0.45f * progress.value
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                    // 盖住下面正在合拢的行，避免两层文字叠在一起。
                    .background(MaterialTheme.colorScheme.background)
                    .clipToBounds()
                    .clearAndSetSemantics {},
            ) {
                RemovedRowGhostContent(ghost.row)
            }
        }
    }
}

@Composable
private fun RemovedRowGhostContent(row: SessionRowUi) {
    val start = if (row.depth > 0) (20 + 16 * row.depth.coerceIn(0, 3)).dp else 20.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = start, end = MaterialTheme.spacing.xxxl, top = MaterialTheme.spacing.lg, bottom = MaterialTheme.spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AgentFlavorIcon(
            row.flavor,
            modifier = Modifier.size(if (row.depth > 0) 18.dp else 22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = row.title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = localizedRelativeAge(row.summary.updatedAt),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

// ------------------------------------------------------ press-and-drag (S-12) --

private data class PressMenuOption(
    val label: String,
    val destructive: Boolean = false,
    val action: () -> Unit,
)

private data class PressMenuUi(
    val rowId: String,
    val bounds: Rect,
    val options: List<PressMenuOption>,
    /** 长按触点的根坐标：菜单以它为展开/收回原点。 */
    val touch: Offset,
)

private data class PressMenuLabels(
    val unpin: String,
    val pinProject: String,
    val pinGlobal: String,
    val protect: String,
    val unprotect: String,
    val rename: String,
    val copyReference: String,
    val markUnread: String,
    val fork: String,
    val reopen: String,
    val archive: String,
    val delete: String,
)

/**
 * 触点落在浮起菜单的哪一项：-1 = 空白（松手即取消）。
 * anchor 是条目区左上角（已扣掉上下 padding），itemsHeightPx 是条目区总高。
 */
internal fun pressMenuIndexAt(
    position: Offset,
    itemCount: Int,
    anchor: Offset,
    widthPx: Float,
    itemsHeightPx: Float,
): Int {
    if (itemCount <= 0 || widthPx <= 0f || itemsHeightPx <= 0f) return -1
    if (position.x < anchor.x || position.x > anchor.x + widthPx) return -1
    val localY = position.y - anchor.y
    if (localY < 0f || localY > itemsHeightPx) return -1
    return (localY / (itemsHeightPx / itemCount)).toInt().coerceIn(0, itemCount - 1)
}

/**
 * S-12 的浮起菜单：以长按触点为原点，从触点一侧长出、沿同一原点收回；
 * 条目固定 48dp，手指滑到哪项哪项高亮；松手后菜单保留，可继续点。
 *
 * 轻模态：菜单出现时底层压暗 14%，点空白关闭；菜单本体不透明、可点。
 * 它不注册任何语义——读屏用户走会话行上的「会话操作」自定义操作 → 底部弹层。
 */
@Composable
private fun SessionPressMenuOverlay(
    menu: PressMenuUi?,
    highlight: Int,
    anchor: androidx.compose.runtime.MutableState<Offset>,
    widthPx: androidx.compose.runtime.MutableState<Float>,
    itemsHeightPx: androidx.compose.runtime.MutableState<Float>,
    onDismiss: () -> Unit,
    onAction: (Int) -> Unit,
) {
    // 松手后 menu 立刻置空，但退场动画还要画完最后一帧。
    var rendered by remember { mutableStateOf<PressMenuUi?>(null) }
    LaunchedEffect(menu) { if (menu != null) rendered = menu }
    val shown = menu ?: rendered
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    val motionEnabled = ValueAnimator.areAnimatorsEnabled()
    val density = LocalDensity.current
    // 菜单放进独立 Dialog 窗口：TalkBack 的焦点被窗口锁在菜单里，
    // 顶栏、FAB、列表都不会再从读屏树里被摸到。
    var dialogVisible by remember { mutableStateOf(false) }
    LaunchedEffect(menu != null) {
        if (menu != null) {
            dialogVisible = true
        } else if (dialogVisible) {
            delay(180)
            dialogVisible = false
        }
    }
    if (!dialogVisible) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
            dismissOnBackPress = true,
        ),
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(dialogWindow) { dialogWindow?.setDimAmount(0f) }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { overlayOrigin = it.positionInRoot() },
        ) {
        // 轻模态压暗：和菜单同进同出，点空白关闭。深色主题需要更重一点才看得出层级。
        val scrimAlpha = if (MaterialTheme.hapi.isDark) 0.24f else 0.16f
        AnimatedVisibility(
            visible = menu != null,
            enter = if (motionEnabled) {
                fadeIn(tween(Motion.Quick, easing = Motion.Effects))
            } else {
                EnterTransition.None
            },
            exit = if (motionEnabled) {
                fadeOut(tween(Motion.Micro, easing = Motion.Effects))
            } else {
                ExitTransition.None
            },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = scrimAlpha))
                    // 只接指针，不进语义树：读屏不应把整张压暗层当成一个按钮。
                    .pointerInput(Unit) {
                        detectTapGestures { onDismiss() }
                    },
            )
        }
        if (shown != null) {
            // boundsInRoot / 触点都是像素；这里统一用像素算，最后再交给 offset。
            val menuWidthDp = 240.dp
            val padVDp = 6.dp
            val menuWidthPx = with(density) { menuWidthDp.toPx() }
            val padVPx = with(density) { padVDp.toPx() }
            val marginPx = with(density) { 12.dp.toPx() }
            val gapPx = with(density) { 6.dp.toPx() }
            val sideInsetPx = with(density) { 12.dp.toPx() }
            val itemHeightPx = with(density) { 48.dp.toPx() }
            val maxWidthPx = with(density) { maxWidth.toPx() }
            val maxHeightPx = with(density) { maxHeight.toPx() }
            val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
            // 文字可能换行：高度以实测为准，首帧还没量到时才退回按 48dp 估算。
            val estimatedItemsHeightPx = itemHeightPx * shown.options.size
            val measuredItemsHeightPx = itemsHeightPx.value
            val itemsHeightNow = if (measuredItemsHeightPx > 0f) {
                measuredItemsHeightPx
            } else {
                estimatedItemsHeightPx
            }
            val menuHeightPx = itemsHeightNow + padVPx * 2
            // 水平以触点为基准，向右让 12dp，再夹在屏幕内。
            val maxX = (maxWidthPx - menuWidthPx - marginPx).coerceAtLeast(marginPx)
            val x = (shown.touch.x + sideInsetPx).coerceIn(marginPx, maxX)
            // 垂直优先落在手指下方；下方放不下翻到上方；顶部让开状态栏。
            val below = shown.touch.y + gapPx
            val above = shown.touch.y - menuHeightPx - gapPx
            val maxY = (maxHeightPx - menuHeightPx - marginPx).coerceAtLeast(statusBarTopPx)
            val y = when {
                below + menuHeightPx <= maxHeightPx - marginPx ->
                    below.coerceAtLeast(statusBarTopPx)
                above >= statusBarTopPx -> above
                else -> ((maxHeightPx - menuHeightPx) / 2f)
                    .coerceAtLeast(statusBarTopPx)
                    .coerceAtMost(maxY)
            }
            // 展开/收回原点 = 长按触点；相对菜单卡片归一化，允许落在卡片外，
            // 这样菜单看起来就是从那根手指下面长出来的。
            val origin = TransformOrigin(
                (shown.touch.x - x) / menuWidthPx,
                (shown.touch.y - y) / menuHeightPx,
            )
            SideEffect {
                anchor.value = overlayOrigin + Offset(x, y + padVPx)
                widthPx.value = menuWidthPx
            }
            val actionsTitle = stringResource(R.string.chat_session_actions)
            val firstItemFocus = rememberPageTitleFocus(menu?.rowId)
            AnimatedVisibility(
                visible = menu != null,
                enter = if (motionEnabled) {
                    fadeIn(tween(Motion.Quick, easing = Motion.Effects)) +
                        scaleIn(
                            animationSpec = tween(Motion.Quick, easing = Motion.SpatialEnter),
                            initialScale = 0.90f,
                            transformOrigin = origin,
                        )
                } else {
                    EnterTransition.None
                },
                exit = if (motionEnabled) {
                    fadeOut(tween(Motion.Micro, easing = Motion.Effects)) +
                        scaleOut(
                            animationSpec = tween(Motion.Micro, easing = Motion.SpatialExit),
                            targetScale = 0.90f,
                            transformOrigin = origin,
                        )
                } else {
                    ExitTransition.None
                },
            ) {
                Column(
                    modifier = Modifier
                        .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                        .width(menuWidthDp)
                        .shadow(14.dp, RoundedCornerShape(14.dp))
                        .background(
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                            RoundedCornerShape(14.dp),
                        )
                        .border(hapiCardBorder(), RoundedCornerShape(14.dp))
                        .padding(vertical = padVDp)
                        .semantics {
                            isTraversalGroup = true
                            paneTitle = actionsTitle
                        }
                        .testTag("session-press-menu"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { itemsHeightPx.value = it.size.height.toFloat() },
                    ) {
                        shown.options.forEachIndexed { index, option ->
                            PressMenuRow(
                                option = option,
                                highlighted = index == highlight,
                                onClick = { onAction(index) },
                                modifier = if (index == 0) {
                                    Modifier.focusRequester(firstItemFocus)
                                } else {
                                    Modifier
                                },
                            )
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun PressMenuRow(
    option: PressMenuOption,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 语义块里的 onClick 是 SemanticsPropertyReceiver 扩展，捕获一份避免同名解析歧义。
    val activate = onClick
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = MaterialTheme.spacing.xs)
            .background(
                if (highlighted) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                RoundedCornerShape(8.dp),
            )
            .clickable(onClick = onClick)
            // 标签必须和 clickable 落在同一个语义节点上：只加 semantics{} 时，
            // 标签会成为不可点的子节点，读屏焦点落在空标签的外层按钮上。
            // 与会话行同一套写法（clearAndSetSemantics + 显式 onClick）。
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = option.label
                onClick {
                    activate()
                    true
                }
            }
            .padding(horizontal = MaterialTheme.spacing.xl, vertical = MaterialTheme.spacing.lg),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = option.label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (option.destructive) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionActionsSheet(
    row: SessionRowUi,
    onDismiss: () -> Unit,
    onSetPinMode: (PinMode) -> Unit,
    onToggleProtected: (Boolean) -> Unit,
    onArchive: () -> Unit,
    onRename: () -> Unit,
    onReopen: () -> Unit,
    onDelete: () -> Unit,
    onFork: () -> Unit,
    onCopyReference: () -> Unit,
    onMarkUnread: () -> Unit,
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
            modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.md),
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
        if (summary.metadata?.protectedAt != null) {
            SheetAction(stringResource(R.string.sessions_action_unprotect)) { onToggleProtected(false) }
        } else {
            SheetAction(stringResource(R.string.sessions_action_protect)) { onToggleProtected(true) }
        }
        SheetAction(stringResource(R.string.sessions_action_rename), onClick = onRename)
        SheetAction(stringResource(R.string.sessions_action_copy_reference), onClick = onCopyReference)
        SheetAction(stringResource(R.string.sessions_action_mark_unread), onClick = onMarkUnread)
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
        // 已归档的行不再给「归档」：菜单里出现一个点了没意义的动作，
        // 还容易让人以为会话被删了（2026-12-06 曹大人报）。
        if (!row.isArchived()) {
            SheetAction(stringResource(R.string.sessions_action_archive), destructive = true, onClick = onArchive)
        }
        SheetAction(stringResource(R.string.sessions_action_delete), destructive = true, onClick = onDelete)
        Spacer(modifier = Modifier.size(16.dp))
    }
}

/**
 * 多选动作条（2026-12-08）：底部一条卡面，左边取消、中间已选数、右边归档与删除。
 * 和归档胶囊、新会话球同一层，选中时把那一组让出来。
 */
@Composable
private fun SelectionActionBar(
    count: Int,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(MaterialTheme.radii.card)
    Row(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_close_stroke),
                contentDescription = stringResource(R.string.sessions_selection_cancel),
            )
        }
        Text(
            text = stringResource(R.string.sessions_selection_count, count),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onArchive, enabled = count > 0) {
            Text(stringResource(R.string.sessions_selection_archive))
        }
        TextButton(onClick = onDelete, enabled = count > 0) {
            Text(
                text = stringResource(R.string.sessions_selection_delete),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/**
 * 底部归档胶囊（2026-11-11 曹大人）：灰色、圆角、48dp 高，停在新会话按钮上方。
 * 它是次要入口，不能和主按钮抢——灰面、细描边、labelMedium，查看归档时只换文字色。
 *
 * [showing] = 现在正看着归档列表，这时文案变成「返回全部会话」。
 */
@Composable
internal fun ArchivedPill(count: Int, showing: Boolean, onClick: () -> Unit) {
    val contentColor = if (showing) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    // 读屏必须和新会话按钮分得开（2026-11-11 曹大人要求）：
    // 自己带一句动作描述 + Button 角色，不和右边的「新建会话」共用「按钮」两个字。
    val spoken = if (showing) {
        stringResource(R.string.sessions_archived_a11y_back)
    } else {
        stringResource(R.string.sessions_archived_a11y_open, count)
    }
    val chipColor = hapiFloatingChipColor()
    // V2.1（2.4）：归档胶囊升为第二档交互玻璃（48dp、999dp、7dp 折射、20dp 模糊）。
    // 纸张家族没有玻璃，退回原来的浮层色 + 细描边。
    val glass = MaterialTheme.hapi.glassSurface
    val haze = LocalHapiPageHazeState.current
    val lensKey = remember { Any() }
    val fill = glass?.compositeOver(MaterialTheme.colorScheme.background)
    val light = MaterialTheme.colorScheme.background.luminance() >= 0.5f
    val surface = if (glass != null) {
        Modifier
            .then(
                if (light && fill != null) {
                    Modifier.drawWithCache { softShadowTwoLayer(fill = fill, cornerRadius = 24.dp) }
                } else {
                    Modifier
                },
            )
            .hapiLiquidGlass(
                shape = CircleShape,
                lensKey = lensKey,
                lensRadius = 24.dp,
                lensEdge = 7.dp,
                hazeState = haze,
                blurRadius = 20.dp,
            )
    } else {
        Modifier
            .background(chipColor, CircleShape)
            .border(hapiFloatingChipBorder(), CircleShape)
    }
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            // 「已归档 · 28 个」↔「返回全部会话」文案变长时宽度平滑过渡。
            .animateContentSize(Motion.spec(Motion.Quick))
            .then(surface)
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick {
                    onClick()
                    true
                }
            }
            .testTag("sessions-archived-entry"),
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Row(
                // 内层也保底 48dp：173 实测这颗胶囊只有 37dp，外层 heightIn 被
                // animateContentSize 的自然高度盖住了（2026-11-23）。
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_archive),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                if (showing) {
                    Text(
                        text = stringResource(R.string.sessions_archived_back),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                } else {
                    // 归档数量按位滚动（M-16）；角标类小圆点不受影响。
                    RollingCountText(
                        text = stringResource(R.string.sessions_archived_entry, count),
                        count = count,
                        style = MaterialTheme.typography.labelMedium,
                        color = LocalContentColor.current,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * 单机健康卡（2026-11-11 曹大人）：机器名一行，CPU / 内存各一条细进度条。
 *
 * 进度条只表达比例；颜色只在高负载时出现（≥75 警示、≥90 错误），平时中性色——
 * 两条常绿进度条会把「在线」和「吃紧」混在一起。整块合并成一个读屏节点。
 */
@Composable
private fun MachineHealthCard(machine: MachineFilterUi) {
    val health = machine.health ?: return
    val cpu = health.cpuPercent
    val memory = health.memoryPercent
    val worst = maxOf(cpu ?: 0.0, memory ?: 0.0)
    val dotColor = when {
        worst >= 90 -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.hapi.progress
    }
    val spoken = buildList {
        add(machineFilterLabel(machine))
        cpu?.let { add(stringResource(R.string.machine_health_cpu, it.roundToInt())) }
        memory?.let { add(stringResource(R.string.machine_health_memory, it.roundToInt())) }
    }.joinToString(sentenceSeparator(LocalConfiguration.current.locales[0].language))
    // V2.1：机器状态收进 16dp 圆角的第二档轻玻璃条，不再裸铺在页底上。
    val stripShape = RoundedCornerShape(16.dp)
    val stripLens = remember { Any() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.xs)
            .then(
                if (MaterialTheme.hapi.glassSurface != null) {
                    Modifier.hapiLiquidGlass(
                        shape = stripShape,
                        lensKey = stripLens,
                        lensRadius = 16.dp,
                        lensEdge = 7.dp,
                        blurRadius = 20.dp,
                    )
                } else {
                    Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, stripShape)
                },
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MaterialTheme.spacing.xl, vertical = MaterialTheme.spacing.md)
                .clearAndSetSemantics { contentDescription = spoken },
        ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
        ) {
            Box(Modifier.size(6.dp).background(dotColor, CircleShape))
            Text(
                text = machineFilterLabel(machine),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxl)) {
            HealthBar(
                label = stringResource(R.string.machine_health_cpu_label),
                value = cpu,
                modifier = Modifier.weight(1f),
            )
            HealthBar(
                label = stringResource(R.string.machine_health_memory_label),
                value = memory,
                modifier = Modifier.weight(1f),
            )
        }
        }
    }
}

@Composable
private fun HealthBar(label: String, value: Double?, modifier: Modifier = Modifier) {
    if (value == null) return
    val percent = value.coerceIn(0.0, 100.0)
    val targetPercent = percent.roundToInt()
    val animationsEnabled = LocalAmbientMotion.current && ValueAnimator.areAnimatorsEnabled()
    // 机器健康每秒刷新：进度条宽度单独插值，数字交给里程表按位滚（M-16）。
    val animatedPercent by animateFloatAsState(
        targetValue = targetPercent.toFloat(),
        animationSpec = if (animationsEnabled) tween(Motion.CountUp) else snap(),
        label = "health-percent",
    )
    val fillPercent = if (animationsEnabled) animatedPercent else targetPercent.toFloat()
    val fill = when {
        percent >= 90 -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.hapi.progress
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(4.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth((fillPercent / 100f).coerceIn(0f, 1f))
                    .background(fill),
            )
        }
        RollingCountText(
            text = stringResource(R.string.machine_health_percent, targetPercent),
            count = targetPercent,
            // 等宽数字（tnum）：百分比滚动时宽度不抖。
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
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
