package app.hapi.companion.feature.schedule

import app.hapi.companion.ui.components.HapiSnackbarHost
import app.hapi.companion.ui.components.HAPI_PRESS_SCALE_LARGE
import app.hapi.companion.ui.components.hapiPressScale
import android.content.Context
import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.hapi.companion.R
import app.hapi.companion.di.LocalAppGraph
import app.hapi.companion.feature.directorybrowser.RemoteDirectoryBrowserSheet
import app.hapi.companion.feature.sessions.SessionListViewModel
import app.hapi.companion.feature.shared.ConnectionBanner
import app.hapi.companion.feature.shared.InlineLoading
import app.hapi.companion.feature.shared.rememberConnectionNotice
import app.hapi.companion.feature.shared.pageTitleFocus
import app.hapi.companion.feature.shared.rememberPageTitleFocus
import app.hapi.companion.ui.components.ChoiceRow
import app.hapi.companion.ui.components.EmptyView
import app.hapi.companion.ui.components.HapiCalendarDay
import app.hapi.companion.ui.components.HapiDropdownMenu
import app.hapi.companion.ui.components.HapiFloatingTopBar
import app.hapi.companion.ui.components.rememberHapiMenuAnchor
import app.hapi.companion.ui.components.HapiListGroupHeader
import app.hapi.companion.ui.components.HapiModalBottomSheet
import app.hapi.companion.ui.components.HapiMonthDayPicker
import app.hapi.companion.ui.components.HapiNewFab
import app.hapi.companion.ui.components.HapiOverlayScaffold
import app.hapi.companion.ui.components.hapiPageHazeSource
import app.hapi.companion.ui.components.HapiPrimaryButton
import app.hapi.companion.ui.components.HapiSearchField
import app.hapi.companion.ui.components.HapiSecondaryButton
import app.hapi.companion.ui.components.HapiSectionHeader
import app.hapi.companion.ui.components.HapiSegmentedControl
import app.hapi.companion.ui.components.HapiStatusPill
import app.hapi.companion.ui.components.HapiSwitchRow
import app.hapi.companion.ui.components.HapiSwitch
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.companion.ui.components.HapiTimePickerDialog
import app.hapi.companion.ui.components.HapiTone
import app.hapi.companion.ui.components.HapiWeekdayPicker
import app.hapi.companion.ui.components.PillTabs
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.formatPickerTime
import app.hapi.companion.ui.components.parsePickerTime
import app.hapi.companion.ui.components.rememberHapiSheetState
import app.hapi.companion.ui.components.weekdayToggled
import app.hapi.companion.ui.theme.LocalAmbientMotion
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.companion.ui.theme.hapiCardColor
import app.hapi.companion.ui.theme.hapiGlassMaterial
import app.hapi.companion.ui.theme.hapiLightGlassCard
import app.hapi.companion.ui.theme.hapiRimSweep
import app.hapi.companion.ui.theme.hapiTopBarColors
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.spacing
import app.hapi.companion.ui.components.HapiAlertDialog
import app.hapi.companion.ui.components.HapiDropdownMenu
import app.hapi.companion.ui.components.HapiMenuItem
import app.hapi.companion.ui.components.HapiTabContent
import app.hapi.companion.ui.components.rememberHapiMenuAnchor
import app.hapi.data.api.HapiApi
import app.hapi.protocol.wire.EventTrigger
import app.hapi.protocol.wire.FileTrigger
import app.hapi.protocol.wire.RoutineResult
import app.hapi.protocol.wire.RoutineResultChange
import app.hapi.protocol.wire.RoutineResultOutcome
import app.hapi.protocol.wire.RoutineResultStatus
import app.hapi.protocol.wire.RoutineResultTier
import app.hapi.protocol.wire.Schedule
import app.hapi.protocol.wire.ScheduleCommand
import app.hapi.protocol.wire.ScheduleRun
import app.hapi.protocol.wire.ScheduleTargetSession
import app.hapi.protocol.wire.ScheduleUpsertRequest
import app.hapi.protocol.wire.SessionSummary
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch

/** 表单里的类型选择只开放这三类墙钟节奏；interval 行来自 Windows 镜像。 */
private val EDITABLE_KINDS = listOf(
    Schedule.KIND_DAILY,
    Schedule.KIND_WEEKLY,
    Schedule.KIND_MONTHLY,
)

/** 顶层两页：日程（时间管理） / 例程（配置列表）。 */
private const val TAB_DAY = 0
private const val TAB_ROUTINES = 1

/** 链式模板默认上游的 Windows 任务名。 */
private const val CHAIN_UPSTREAM_TITLE = "CoverAIDaily"

/** 列表分组头文字柔光用背景基准色；不再用于铺满页面实色底。 */
@Composable
private fun schedulePageSurface(): Color = MaterialTheme.colorScheme.background

@Composable
private fun scheduleCardSurface(): Color = hapiCardColor(MaterialTheme.colorScheme.surfaceContainerLow)

/**
 * 例程页统一 Level 1 卡片容器：琉璃玻璃家族走 [hapiLightGlassCard] 随 24 小时天光受色，
 * 纸张家族退回 [scheduleCardSurface] + [hapiCardBorder]。
 */
@Composable
private fun ScheduleGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(MaterialTheme.radii.bubble),
    content: @Composable () -> Unit,
) {
    val isGlass = MaterialTheme.hapi.glassSurface != null
    PlainSurface(
        color = if (isGlass) Color.Transparent else scheduleCardSurface(),
        border = if (isGlass) null else hapiCardBorder(),
        shape = shape,
        modifier = if (isGlass) modifier.hapiLightGlassCard(shape) else modifier,
        content = content,
    )
}

/** 列表顶部筛选（2026-11-24）：纯本地，离开页面复位。 */
private enum class ScheduleFilter {
    All,
    NeedsAction,
    Failed,
    Disabled,
    Running,
}

private fun ScheduleGroups.filtered(
    filter: ScheduleFilter,
    query: String,
    enabledOf: (Schedule) -> Boolean,
    runningIds: Set<String>,
): ScheduleGroups {
    val needle = query.trim()
    fun keep(schedule: Schedule): Boolean {
        if (needle.isNotEmpty()) {
            val haystack = buildString {
                appendLine(schedule.displayTitle())
                appendLine(schedule.title)
                append(schedule.description.orEmpty())
            }
            if (!haystack.contains(needle, ignoreCase = true)) return false
        }
        return when (filter) {
            ScheduleFilter.All -> true
            ScheduleFilter.NeedsAction -> scheduleNeedsAction(schedule, enabledOf(schedule))
            ScheduleFilter.Failed -> windowsLastResultFailed(schedule.lastResult)
            ScheduleFilter.Disabled -> !enabledOf(schedule)
            ScheduleFilter.Running ->
                schedule.id in runningIds || isWindowsTaskRunning(schedule)
        }
    }
    return copy(
        today = today.filter(::keep),
        week = week.filter(::keep),
        chain = chain.filter(::keep),
        monthly = monthly.filter(::keep),
        interval = interval.filter(::keep),
        later = later.filter(::keep),
        other = other.filter(::keep),
    )
}

private val TIME_OF_DAY = DateTimeFormatter.ofPattern("HH:mm")
private val TIME_PATTERN = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

/**
 * 例程中心（2026-11-24）：每日日程页升级。
 *
 * 每行回答四问：叫什么（名称+来源）、干什么（用途/ prompt 首行/脚本名）、
 * 什么状态（上次运行/下次/禁用/失败/运行中）、产出什么（今日新增/最新）。
 * Windows 行只读；手填提醒与 Agent 例程可编辑/暂停/删除，例程可立即运行。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
    viewModel: ScheduleViewModel,
    onBack: () -> Unit,
    onOpenSession: (String) -> Unit = {},
    /** 例程会话（P3）：详情「用对话修改」进入 RoutineChat（未设置管家时）。 */
    onOpenRoutineChat: (Schedule) -> Unit = {},
    /** 管家已设置：带着当前例程上下文打开管家会话。 */
    onOpenButlerChat: (Schedule) -> Unit = {},
    /** 「交给管家处理」：打开管家会话并预填产出后续消息。 */
    onOpenButlerFollowUp: (Schedule) -> Unit = {},
    initialOpenId: String? = null,
    /** 从例程会话点「表单编辑」：列表就绪后直接打开该例程的表单。 */
    initialEdit: Boolean = false,
    /** 失败通知的「诊断」动作：打开详情后直接弹会话选择器。 */
    initialDiagnose: Boolean = false,
    /** 全局 SSE 离线状态（S-25）；默认空流供预览/测试。 */
    offline: kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.emptyFlow(),
) {
    LaunchedEffect(viewModel) { viewModel.refresh() }
    val state by viewModel.uiState.collectAsState()
    val isOffline by offline.collectAsState(initial = false)
    val connectionNotice = rememberConnectionNotice(isOffline)
    val titleFocus = rememberPageTitleFocus()
    val action by viewModel.action.collectAsState()
    val runs by viewModel.runs.collectAsState()
    val fileTriggerState by viewModel.fileTrigger.collectAsState()
    val eventTriggerState by viewModel.eventTrigger.collectAsState()
    val runningSince by viewModel.runningSince.collectAsState()
    val optimisticEnabled by viewModel.optimisticEnabled.collectAsState()
    val refreshing by viewModel.refreshing.collectAsState()
    val sending by viewModel.sending.collectAsState()
    val notifyModeError by viewModel.notifyModeError.collectAsState()
    val sessions by viewModel.sessions.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarVisible = snackbarHostState.currentSnackbarData != null
    var pendingDeleteUndo by remember { mutableStateOf<List<ScheduleMessage.DeletedUndo>>(emptyList()) }
    var deleteUndoGeneration by remember { mutableIntStateOf(0) }
    val context = LocalContext.current

    var detailId by remember { mutableStateOf<String?>(null) }
    // S-34：详情浮层的起点矩形（窗口坐标），由被点击的行在布局时上报。
    var detailOrigin by remember { mutableStateOf<Rect?>(null) }
    var detailFocusReason by remember { mutableStateOf(false) }
    var formTarget by remember { mutableStateOf<ScheduleFormTarget?>(null) }
    var consumedInitial by remember { mutableStateOf(false) }
    var runConfirmTarget by remember { mutableStateOf<Schedule?>(null) }
    var actionTarget by remember { mutableStateOf<Schedule?>(null) }
    var aliasTarget by remember { mutableStateOf<Schedule?>(null) }
    var ignoreTarget by remember { mutableStateOf<Schedule?>(null) }
    var createChoiceOpen by remember { mutableStateOf(false) }
    var conversationSheetOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var archivedExpanded by remember { mutableStateOf(false) }
    var backgroundExpanded by remember { mutableStateOf(false) }
    /** 顶栏筛选面板（210）：后台服务开关收进这里，不再占列表顶部一行。 */
    var filterSheetOpen by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var batchConfirm by remember { mutableStateOf<ScheduleBatchAction?>(null) }
    var batchIgnoreOpen by remember { mutableStateOf(false) }
    var batchResult by remember { mutableStateOf<ScheduleMessage.BatchFinished?>(null) }
    var staleReviewOpen by remember { mutableStateOf(false) }
    var staleSelected by remember { mutableStateOf<Set<String>>(emptySet()) }
    /** 0 = 时间（时间管理），1 = 任务（配置列表）。 */
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    // 页签颜色/内容过渡与系统减弱动效、App 环境动效开关联动。
    val animationsEnabled = LocalAmbientMotion.current && ValueAnimator.areAnimatorsEnabled()
    var retimeTarget by remember { mutableStateOf<Schedule?>(null) }
    /** 「N 个任务需要处理」内联条：点开只看向需处理的行。 */
    var needsOnly by remember { mutableStateOf(false) }
    /** 已隐藏入口的跳转信号：点一次加一，列表切到已停用档后滚到已隐藏段（209）。 */
    var hiddenJumpSignal by remember { mutableIntStateOf(0) }
    val uiScope = rememberCoroutineScope()
    val scope by viewModel.listScope.collectAsState()
    val showBackgroundServices by viewModel.showBackgroundServices.collectAsState()
    val browserState by viewModel.outputBrowser.state.collectAsState()
    val butlerSessionId by viewModel.butlerSessionId.collectAsState()
    val butlerSession by viewModel.butlerSession.collectAsState()
    val butlerCreating by viewModel.butlerCreating.collectAsState()
    val commandPending by viewModel.commandPending.collectAsState()
    val commands by viewModel.commands.collectAsState()
    val batch by viewModel.batch.collectAsState()

    // 任务助手（207）：诊断 / 对话修改 / 产出跟进共用一个会话。
    // 未绑定时先弹一次「创建 / 选现有」，绑完继续原来的动作。
    var butlerSetupOpen by remember { mutableStateOf(false) }
    var butlerPickOpen by remember { mutableStateOf(false) }
    var butlerIntent by remember { mutableStateOf<ButlerIntent?>(null) }
    var pendingButlerSchedule by remember { mutableStateOf<Schedule?>(null) }
    var pendingDiagnoseText by remember { mutableStateOf<String?>(null) }

    val allSchedules = state.groups.all()
    // 后台服务默认不进主列表/时间页；开关打开才参与待处理与陈旧统计（206）。
    val mainSchedules = allSchedules.forMainList(showBackgroundServices)
    val selectedSchedules = allSchedules.filter { it.id in selectedIds }
    val staleItems = remember(mainSchedules, state.serverNow, commandPending) {
        staleSuggestions(mainSchedules, state.serverNow, commandPending.keys)
    }
    val needsCount = remember(mainSchedules, state.serverNow) {
        needsAttentionCount(mainSchedules, state.serverNow)
    }
    // 已隐藏不受后台服务开关影响，搜索词生效（209）。
    val hiddenCount = remember(allSchedules, query, showBackgroundServices) {
        scheduleListBuckets(allSchedules, query, showBackgroundServices).hidden.size
    }

    // 没有 SSE 时兜底：回到前台重新拉一次列表（命令结果/电脑侧状态可能变了）。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 换详情/关闭详情时清掉上一页的提醒方式错误。
    LaunchedEffect(detailId) {
        viewModel.clearNotifyModeError()
        if (detailId == null) {
            detailFocusReason = false
            // S-34 起点只属于「刚点开的那一次」，关掉就复位；深链进入从底部滑入。
            detailOrigin = null
        }
    }

    val openDetail: (Schedule, Boolean, Rect?) -> Unit = { schedule, focusReason, origin ->
        detailOrigin = origin
        detailId = schedule.id
        detailFocusReason = focusReason
        viewModel.loadRuns(schedule.id)
        if (schedule.isWindows) viewModel.loadCommands(schedule.id)
    }

    // 已绑定就直接做事；未绑定先记下意图，绑定成功后由下面的 effect 接着做。
    val startButlerAction: (ButlerIntent, Schedule?, String?) -> Unit = { intent, schedule, text ->
        val id = butlerSessionId
        if (id != null) {
            when (intent) {
                ButlerIntent.OPEN -> onOpenSession(id)
                ButlerIntent.CREATE -> conversationSheetOpen = true
                ButlerIntent.DIAGNOSE -> {
                    if (schedule != null && !text.isNullOrBlank()) viewModel.diagnose(id, text)
                }
                ButlerIntent.MODIFY -> schedule?.let(onOpenButlerChat)
                ButlerIntent.FOLLOWUP -> schedule?.let {
                    viewModel.sendToSession(id, followUpPreamble(it), ScheduleSendKind.FOLLOWUP)
                }
            }
        } else {
            pendingButlerSchedule = schedule
            pendingDiagnoseText = text
            butlerIntent = intent
            butlerSetupOpen = true
        }
    }

    LaunchedEffect(butlerSessionId, butlerIntent) {
        val id = butlerSessionId ?: return@LaunchedEffect
        val intent = butlerIntent ?: return@LaunchedEffect
        val schedule = pendingButlerSchedule
        val text = pendingDiagnoseText
        butlerIntent = null
        pendingButlerSchedule = null
        pendingDiagnoseText = null
        butlerSetupOpen = false
        when (intent) {
            ButlerIntent.OPEN -> onOpenSession(id)
            ButlerIntent.CREATE -> conversationSheetOpen = true
            ButlerIntent.DIAGNOSE -> {
                if (schedule != null && !text.isNullOrBlank()) viewModel.diagnose(id, text)
            }
            ButlerIntent.MODIFY -> schedule?.let(onOpenButlerChat)
            ButlerIntent.FOLLOWUP -> schedule?.let {
                viewModel.sendToSession(id, followUpPreamble(it), ScheduleSendKind.FOLLOWUP)
            }
        }
    }

    // 详情用 id 从最新列表里取，暂停/恢复、运行状态变化后弹层自动更新。
    val detailSchedule = detailId?.let { id -> state.groups.all().firstOrNull { it.id == id } }

    // 运行中耗时每 30 秒刷新一次（行上「已 X 分钟」）。
    var nowTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            nowTick = System.currentTimeMillis()
        }
    }

    // 通知点进来：列表就绪后自动打开目标例程详情，只消费一次。
    LaunchedEffect(initialOpenId, state.groups) {
        if (consumedInitial || initialOpenId.isNullOrBlank()) return@LaunchedEffect
        val target = state.groups.all().firstOrNull { it.id == initialOpenId }
        if (target != null) {
            consumedInitial = true
            if (initialEdit) {
                formTarget = ScheduleFormTarget(editing = target)
            } else {
                detailId = target.id
                viewModel.loadRuns(target.id)
                if (target.isWindows) viewModel.loadCommands(target.id)
                if (initialDiagnose) {
                    startButlerAction(
                        ButlerIntent.DIAGNOSE,
                        target,
                        diagnoseMessage(context, target, runs[target.id]),
                    )
                }
            }
        }
    }

    // 一次性事件：Snackbar 文案；发送成功后跳会话并提示。
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            when (message) {
                ScheduleMessage.Saved -> snackbarHostState.showSnackbar(
                    context.getString(R.string.schedule_saved),
                )
                ScheduleMessage.Deleted -> snackbarHostState.showSnackbar(
                    context.getString(R.string.schedule_deleted),
                )
                is ScheduleMessage.DeletedUndo -> {
                    // S-26：连续删除合并到同一条 5 秒撤销条，不串行堵住消息 collector。
                    pendingDeleteUndo = pendingDeleteUndo + message
                    deleteUndoGeneration++
                }
                is ScheduleMessage.BatchFinished -> {
                    selecting = false
                    selectedIds = emptySet()
                    when (message.action) {
                        ScheduleBatchAction.IGNORE -> {
                            val text = context.getString(
                                if (message.disabledOnPc) {
                                    R.string.schedule_batch_ignored_disabled
                                } else {
                                    R.string.schedule_batch_ignored
                                },
                                message.succeeded,
                            )
                            if (message.undoIds.isEmpty()) {
                                snackbarHostState.showSnackbar(text)
                            } else {
                                val result = withTimeoutOrNull(10_000L) {
                                    snackbarHostState.showSnackbar(
                                        message = text,
                                        actionLabel = context.getString(R.string.schedule_undo),
                                        duration = SnackbarDuration.Long,
                                    )
                                }
                                if (result == SnackbarResult.ActionPerformed) {
                                    viewModel.undoBatchIgnore(message.undoIds)
                                } else if (result == null) {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                }
                            }
                        }

                        ScheduleBatchAction.RESTORE -> {
                            val text = context.getString(
                                R.string.schedule_batch_restored,
                                message.succeeded,
                            )
                            if (message.undoIds.isEmpty()) {
                                snackbarHostState.showSnackbar(text)
                            } else {
                                val result = withTimeoutOrNull(10_000L) {
                                    snackbarHostState.showSnackbar(
                                        message = text,
                                        actionLabel = context.getString(R.string.schedule_undo),
                                        duration = SnackbarDuration.Long,
                                    )
                                }
                                if (result == SnackbarResult.ActionPerformed) {
                                    viewModel.undoBatchRestore(message.undoIds)
                                } else if (result == null) {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                }
                            }
                        }

                        ScheduleBatchAction.ENABLE,
                        ScheduleBatchAction.DISABLE,
                        -> {
                            if (message.failures.isEmpty()) {
                                snackbarHostState.showSnackbar(
                                    context.getString(
                                        if (message.action == ScheduleBatchAction.ENABLE) {
                                            R.string.schedule_batch_done_enabled
                                        } else {
                                            R.string.schedule_batch_done_disabled
                                        },
                                        message.succeeded,
                                    ),
                                )
                            } else {
                                val result = snackbarHostState.showSnackbar(
                                    message = context.getString(
                                        R.string.schedule_batch_summary,
                                        message.succeeded,
                                        message.failures.size,
                                    ),
                                    actionLabel = context.getString(R.string.schedule_batch_view_failures),
                                    duration = SnackbarDuration.Long,
                                )
                                if (result == SnackbarResult.ActionPerformed) {
                                    batchResult = message
                                }
                            }
                        }
                    }
                }
                is ScheduleMessage.SwipeArchived -> {
                    val result = withTimeoutOrNull(5_000L) {
                        snackbarHostState.showSnackbar(
                            message = context.getString(
                                R.string.schedule_swipe_archived,
                                message.title,
                            ),
                            actionLabel = context.getString(R.string.schedule_undo),
                            duration = SnackbarDuration.Long,
                        )
                    }
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.undoBatchIgnore(listOf(message.scheduleId))
                    } else if (result == null) {
                        snackbarHostState.currentSnackbarData?.dismiss()
                    }
                }
                is ScheduleMessage.SwipeRestored -> {
                    val result = withTimeoutOrNull(5_000L) {
                        snackbarHostState.showSnackbar(
                            message = context.getString(
                                R.string.schedule_swipe_restored,
                                message.title,
                            ),
                            actionLabel = context.getString(R.string.schedule_undo),
                            duration = SnackbarDuration.Long,
                        )
                    }
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.undoBatchRestore(listOf(message.scheduleId))
                    } else if (result == null) {
                        snackbarHostState.currentSnackbarData?.dismiss()
                    }
                }
                ScheduleMessage.Restored -> snackbarHostState.showSnackbar(
                    context.getString(R.string.schedule_restored),
                )
                is ScheduleMessage.CommandDone -> {
                    val textRes = when (message.action) {
                        ScheduleCommand.ACTION_ENABLE -> R.string.schedule_cmd_done_enable
                        ScheduleCommand.ACTION_DISABLE -> R.string.schedule_cmd_done_disable
                        ScheduleCommand.ACTION_RUN -> R.string.schedule_cmd_done_run
                        ScheduleCommand.ACTION_RETIME -> R.string.schedule_retime_done
                        else -> null
                    }
                    textRes?.let { snackbarHostState.showSnackbar(context.getString(it)) }
                }
                ScheduleMessage.Ignored -> snackbarHostState.showSnackbar(
                    context.getString(R.string.schedule_ignored_done),
                )
                ScheduleMessage.ToggleFailed -> snackbarHostState.showSnackbar(
                    context.getString(R.string.schedule_toggle_failed),
                )
                ScheduleMessage.RunStartFailed -> snackbarHostState.showSnackbar(
                    context.getString(R.string.schedule_run_start_failed),
                )
                ScheduleMessage.SendFailed -> snackbarHostState.showSnackbar(
                    context.getString(R.string.schedule_send_failed),
                )
                is ScheduleMessage.IgnoreFailed -> {
                    val text = when (message.kind) {
                        CommandErrorKind.NOT_UPGRADED -> context.getString(R.string.schedule_cmd_not_upgraded)
                        CommandErrorKind.UNSUPPORTED -> context.getString(R.string.schedule_ignore_unsupported)
                        CommandErrorKind.OTHER -> message.message
                            ?.takeIf { it.isNotBlank() }
                            ?: context.getString(R.string.schedule_ignore_failed)
                    }
                    snackbarHostState.showSnackbar(text)
                }
                is ScheduleMessage.SentToSession -> {
                    detailId = null
                    val toastRes = when (message.kind) {
                        ScheduleSendKind.DIAGNOSE -> R.string.schedule_diagnose_sent
                        ScheduleSendKind.MODIFY -> R.string.schedule_chat_sent_modify
                        ScheduleSendKind.FOLLOWUP -> R.string.schedule_followup_sent
                        ScheduleSendKind.CREATE -> R.string.schedule_chat_sent_create
                    }
                    launch { snackbarHostState.showSnackbar(context.getString(toastRes)) }
                    onOpenSession(message.sessionId)
                }
                is ScheduleMessage.CommandFailed -> {
                    val retimeUnsupported = message.action == ScheduleCommand.ACTION_RETIME &&
                        message.kind != CommandErrorKind.OTHER
                    val text = when {
                        retimeUnsupported -> context.getString(R.string.schedule_retime_not_supported)
                        message.kind == CommandErrorKind.NOT_UPGRADED ->
                            context.getString(R.string.schedule_cmd_not_upgraded)

                        message.kind == CommandErrorKind.UNSUPPORTED ->
                            context.getString(R.string.schedule_cmd_unsupported)

                        else -> message.message
                            ?.takeIf { it.isNotBlank() }
                            ?: context.getString(R.string.schedule_cmd_failed)
                    }
                    snackbarHostState.showSnackbar(text)
                }
                ScheduleMessage.ButlerCreated -> snackbarHostState.showSnackbar(
                    context.getString(R.string.schedule_butler_created),
                )
                is ScheduleMessage.ButlerCreateFailed -> {
                    val detail = message.message?.takeIf { it.isNotBlank() }
                    snackbarHostState.showSnackbar(
                        if (detail != null) {
                            context.getString(R.string.schedule_butler_create_failed) + " · " + detail
                        } else {
                            context.getString(R.string.schedule_butler_create_failed)
                        },
                    )
                }
                ScheduleMessage.ButlerInitFailed -> snackbarHostState.showSnackbar(
                    context.getString(R.string.schedule_butler_init_failed),
                )
                ScheduleMessage.ButlerSendFailed -> snackbarHostState.showSnackbar(
                    context.getString(R.string.schedule_butler_send_failed),
                )
            }
        }
    }

    // 一条撤销条服务所有待撤销删除；新删除到来时取消旧计时并合并（S-26）。
    LaunchedEffect(deleteUndoGeneration) {
        if (pendingDeleteUndo.isEmpty()) return@LaunchedEffect
        val snapshot = pendingDeleteUndo.distinctBy { it.scheduleId }
        snackbarHostState.currentSnackbarData?.dismiss()
        val message = if (snapshot.size == 1) {
            context.getString(R.string.schedule_deleted_undo, snapshot.first().title)
        } else {
            context.getString(R.string.runtime_schedule_deleted_many, snapshot.size)
        }
        val result = withTimeoutOrNull(5_000L) {
            snackbarHostState.showSnackbar(
                message = message,
                actionLabel = context.getString(R.string.schedule_undo),
                duration = SnackbarDuration.Long,
            )
        }
        if (result == SnackbarResult.ActionPerformed) {
            snapshot.forEach { viewModel.restoreDeleted(it.scheduleId) }
        }
        val restoredIds = snapshot.map { it.scheduleId }.toSet()
        pendingDeleteUndo = pendingDeleteUndo.filterNot { it.scheduleId in restoredIds }
    }

    // 保存成功后把表单关掉；错误留在表单里显示。
    LaunchedEffect(action) {
        if (action is ScheduleActionState.Completed) {
            formTarget = null
            detailId = null
            viewModel.consumeAction()
        }
    }

    HapiOverlayScaffold(
        floatingTopBar = true,
        topBar = {
            // V2.1：顶栏换成悬浮玻璃胶囊组（左侧圆钮 + 标题胶囊 + 动作胶囊）。
            HapiFloatingTopBar(
                title = "",
                titleContent = {
                    if (selecting) {
                        Text(
                            stringResource(R.string.schedule_batch_selected, selectedIds.size),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.semantics {
                                heading()
                                liveRegion = LiveRegionMode.Polite
                            },
                        )
                    } else {
                        Text(
                            stringResource(R.string.schedule_title),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier
                                .pageTitleFocus(titleFocus)
                                .semantics { heading() },
                        )
                    }
                },
                navigation = {
                    if (selecting) {
                        IconButton(
                            onClick = {
                                selecting = false
                                selectedIds = emptySet()
                            },
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.schedule_batch_exit),
                            )
                        }
                    } else {
                        IconButton(onClick = onBack) {
                            Icon(
                                painterResource(R.drawable.ic_arrow_back_stroke),
                                contentDescription = stringResource(R.string.settings_back),
                            )
                        }
                    }
                },
                actions = {
                    if (selecting) {
                        HapiTextButton(
                            text = stringResource(R.string.schedule_cancel),
                            onClick = {
                                selecting = false
                                selectedIds = emptySet()
                            },
                        )
                    } else {
                        // 顶栏只留「搜索 + 更多」（2026-11-29）：任务助手、筛选、选择
                        // 收进 ⋯。右侧最多两个动作，标题才能保持几何居中。
                        if (tabIndex == TAB_ROUTINES) {
                            IconButton(onClick = {
                                searchOpen = !searchOpen
                                if (!searchOpen) query = ""
                            }) {
                                Icon(
                                    Icons.Filled.Search,
                                    contentDescription = stringResource(
                                        if (searchOpen) R.string.schedule_search_close
                                        else R.string.schedule_search_open,
                                    ),
                                )
                            }
                        }
                        val menuAnchor = rememberHapiMenuAnchor()
                        Box(menuAnchor.modifier) {
                            IconButton(
                                onClick = { overflowOpen = true },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    Icons.Filled.MoreVert,
                                    contentDescription = stringResource(R.string.schedule_action_more),
                                )
                            }
                            HapiDropdownMenu(
                                expanded = overflowOpen,
                                onDismissRequest = { overflowOpen = false },
                                anchor = menuAnchor.bounds,
                            ) {
                                HapiMenuItem(
                                    text = { Text(stringResource(R.string.schedule_butler_entry)) },
                                    leadingIcon = {
                                        if (butlerCreating) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                            )
                                        } else {
                                            Icon(Icons.Filled.Person, contentDescription = null)
                                        }
                                    },
                                    onClick = {
                                        overflowOpen = false
                                        startButlerAction(ButlerIntent.OPEN, null, null)
                                    },
                                )
                                if (tabIndex == TAB_ROUTINES) {
                                    HapiMenuItem(
                                        text = { Text(stringResource(R.string.schedule_filter)) },
                                        leadingIcon = {
                                            Icon(
                                                painterResource(R.drawable.ic_filter_list),
                                                contentDescription = null,
                                            )
                                        },
                                        onClick = {
                                            overflowOpen = false
                                            filterSheetOpen = true
                                        },
                                    )
                                }
                                if (tabIndex == TAB_ROUTINES && allSchedules.isNotEmpty() && !batch.running) {
                                    HapiMenuItem(
                                        text = { Text(stringResource(R.string.schedule_select)) },
                                        leadingIcon = {
                                            Icon(Icons.Filled.Check, contentDescription = null)
                                        },
                                        onClick = {
                                            overflowOpen = false
                                            selecting = true
                                            selectedIds = emptySet()
                                            searchOpen = false
                                            query = ""
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            // 撤销条出现时 FAB 上移，避免压住 Snackbar 的动作按钮（205）。
            val lift by animateDpAsState(
                targetValue = if (snackbarVisible) 56.dp else 0.dp,
                animationSpec = Motion.Springs.smooth(),
                label = "schedule-fab-lift",
            )
            AnimatedVisibility(
                visible = !selecting && !batch.running,
                enter = fadeIn(Motion.effects(Motion.Quick)) +
                    slideInVertically(Motion.Springs.snappy()) { it / 2 },
                exit = fadeOut(Motion.effects(Motion.Micro)) +
                    slideOutVertically(Motion.effects(Motion.Quick)) { it / 2 },
            ) {
                // 与首页同材质的 FAB；需要文字时用同材质扩展胶囊（审计 §1）。
                Box(
                    Modifier
                        .navigationBarsPadding()
                        .padding(bottom = lift),
                ) {
                    HapiNewFab(
                        contentDescription = stringResource(R.string.schedule_new_routine),
                        onClick = {
                            tabIndex = TAB_ROUTINES
                            createChoiceOpen = true
                        },
                        label = stringResource(R.string.schedule_new),
                    )
                }
            }
        },
        snackbarHost = {
            HapiSnackbarHost(
                snackbarHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
    ) { padding ->
        val groups = state.groups
        val density = LocalDensity.current
        // 顶栏下方悬浮工具簇（页签 + 搜索/提示条）的动态高度；初始按单行页签高度估算防首帧跳位。
        val initialTopChromePx = with(density) { 60.dp.roundToPx() }
        var topChromeHeightPx by remember { mutableIntStateOf(initialTopChromePx) }
        val topChromeHeight = with(density) { topChromeHeightPx.toDp() }
        val contentTopPadding = padding.calculateTopPadding() + topChromeHeight
        val showNeedsBanner = tabIndex == TAB_ROUTINES && scope == ScheduleScope.ACTIVE && !selecting && needsCount > 0
        val showHiddenHint = tabIndex == TAB_ROUTINES && scope == ScheduleScope.ACTIVE && !selecting && hiddenCount > 0
        val showSearch = tabIndex == TAB_ROUTINES && searchOpen && !selecting
        val showStaleHint = tabIndex == TAB_ROUTINES &&
            !selecting &&
            scope == ScheduleScope.ACTIVE &&
            !needsOnly &&
            query.isBlank() &&
            staleItems.size >= STALE_MIN_SUGGESTIONS

        Box(modifier = Modifier.fillMaxSize()) {
            // 底层滚动内容占满全屏，穿透悬浮顶栏与液态玻璃 PillTabs；唯一 hapiPageHazeSource 挂在此处。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hapiPageHazeSource(),
            ) {
                // 页签内容过渡（2026-11-29）：统一使用 HapiTabContent 淡入淡出 + 8dp 横向位移；
                // 滚动状态按页签保存，来回切不回到顶部。
                val tabStateHolder = rememberSaveableStateHolder()
                HapiTabContent(
                    targetState = if (tabIndex == TAB_ROUTINES || selecting) TAB_ROUTINES else 0,
                    indexOf = { it },
                    modifier = Modifier.fillMaxSize(),
                    label = "schedule-tab",
                ) { targetTab ->
                    tabStateHolder.SaveableStateProvider(targetTab) {
                        if (targetTab == TAB_ROUTINES) {
                            PullToRefreshBox(
                                isRefreshing = refreshing,
                                onRefresh = { viewModel.refresh() },
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                InlineLoading(
                                    loading = state.loading && groups.isEmpty,
                                    label = stringResource(
                                        if (isOffline) R.string.components_loading_connecting
                                        else R.string.components_loading_reading,
                                    ),
                                    slowLabel = stringResource(R.string.schedule_loading_slow),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = contentTopPadding + MaterialTheme.spacing.xxl),
                                )
                                when {
                                    state.loading && groups.isEmpty -> Unit

                                    state.error && groups.isEmpty -> Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(top = contentTopPadding),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        EmptyView(
                                            icon = Icons.Filled.Warning,
                                            title = stringResource(R.string.schedule_load_error),
                                            actionLabel = stringResource(R.string.schedule_retry),
                                            onAction = viewModel::refresh,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }

                                    groups.isEmpty -> Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(top = contentTopPadding),
                                    ) {
                                        EmptyView(
                                            icon = Icons.Filled.DateRange,
                                            title = stringResource(R.string.schedule_empty_title),
                                            message = stringResource(R.string.schedule_empty_hint),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }

                                    else -> ScheduleList(
                                        groups = groups,
                                        scope = scope,
                                        needsOnly = needsOnly,
                                        query = query,
                                        serverNow = state.serverNow,
                                        nowTick = nowTick,
                                        runningSince = runningSince,
                                        optimisticEnabled = optimisticEnabled,
                                        commandPending = commandPending,
                                        showBackgroundServices = showBackgroundServices,
                                        actionsEnabled = !isOffline,
                                        backgroundExpanded = backgroundExpanded,
                                        onToggleBackground = { backgroundExpanded = !backgroundExpanded },
                                        scrollToHiddenSignal = hiddenJumpSignal,
                                        onOpen = { schedule, focusReason, origin ->
                                            openDetail(schedule, focusReason, origin)
                                        },
                                        onPrimary = { schedule, rowState ->
                                            if (isOffline) return@ScheduleList
                                            when (rowState) {
                                                ScheduleRowState.IGNORED -> viewModel.setIgnored(schedule, false)
                                                ScheduleRowState.FAILED -> openDetail(schedule, true, null)
                                                ScheduleRowState.DISABLED -> {
                                                    if (schedule.isWindows) {
                                                        viewModel.sendWindowsCommand(
                                                            schedule,
                                                            ScheduleCommand.ACTION_ENABLE,
                                                        )
                                                    } else {
                                                        viewModel.setEnabled(schedule, true)
                                                    }
                                                }
                                                ScheduleRowState.RUNNING,
                                                ScheduleRowState.NORMAL,
                                                -> openDetail(schedule, false, null)
                                            }
                                        },
                                        onMore = { actionTarget = it },
                                        onOpenOutput = { viewModel.openOutputBrowser(it) },
                                        onRun = { schedule ->
                                            if (isOffline) return@ScheduleList
                                            if (schedule.isWindows) {
                                                runConfirmTarget = schedule
                                            } else {
                                                viewModel.runNow(schedule)
                                            }
                                        },
                                        onToggleIgnored = { schedule ->
                                            if (schedule.ignored) {
                                                viewModel.setIgnored(schedule, false)
                                            } else {
                                                ignoreTarget = schedule
                                            }
                                        },
                                        selectionMode = selecting,
                                        selectedIds = selectedIds,
                                        onToggleSelected = { schedule ->
                                            selectedIds = if (schedule.id in selectedIds) {
                                                selectedIds - schedule.id
                                            } else {
                                                selectedIds + schedule.id
                                            }
                                        },
                                        onSwipeArchive = { schedule ->
                                            if (schedule.ignored) {
                                                viewModel.swipeRestore(schedule)
                                            } else {
                                                viewModel.swipeArchive(schedule)
                                            }
                                        },
                                        onClearQuery = { query = "" },
                                        onCreate = { createChoiceOpen = true },
                                        onShowActive = { viewModel.setListScope(ScheduleScope.ACTIVE) },
                                        onShowAll = { needsOnly = false },
                                        topContentPadding = contentTopPadding,
                                        bottomContentPadding = if (snackbarVisible) 224.dp else 160.dp,
                                    )
                                }
                            }
                        } else {
                            ScheduleDayPage(
                                schedules = allSchedules,
                                showBackgroundServices = showBackgroundServices,
                                serverNow = state.serverNow,
                                zone = ZoneId.systemDefault(),
                                onOpen = { schedule -> openDetail(schedule, false, null) },
                                onMore = { actionTarget = it },
                                onGoRoutines = { tabIndex = TAB_ROUTINES },
                                topContentPadding = contentTopPadding,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
            // 上层悬浮工具簇（hapiPageHazeSource 兄弟叠层，避免 PillTabs 液态玻璃自模糊）。
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(top = padding.calculateTopPadding())
                    .onSizeChanged { topChromeHeightPx = it.height },
            ) {
                ConnectionBanner(notice = connectionNotice)
                AnimatedVisibility(
                    visible = !selecting,
                    enter = Motion.bannerEnter,
                    exit = Motion.bannerExit,
                ) {
                    // 收口至全站统一 PillTabs：液态玻璃分段槽，视觉 36dp、触点守 48dp（A-03）。
                    PillTabs(
                        labels = listOf(
                            stringResource(R.string.schedule_tab_day),
                            stringResource(R.string.schedule_tab_routines),
                        ),
                        selectedIndex = tabIndex,
                        onSelect = { index ->
                            tabIndex = index
                            if (index != TAB_ROUTINES) {
                                searchOpen = false
                                query = ""
                            }
                        },
                        itemMinHeight = 36.dp,
                        itemTouchHeight = 48.dp,
                        itemVerticalPadding = 6.dp,
                        trackVerticalPadding = 4.dp,
                        modifier = Modifier.padding(
                            start = MaterialTheme.spacing.xxl,
                            end = MaterialTheme.spacing.xxl,
                            top = MaterialTheme.spacing.sm,
                            bottom = MaterialTheme.spacing.xs,
                        ),
                    )
                }
                AnimatedVisibility(
                    visible = showNeedsBanner,
                    enter = Motion.bannerEnter,
                    exit = Motion.bannerExit,
                ) {
                    NeedsBanner(
                        count = needsCount,
                        showing = needsOnly,
                        onClick = { needsOnly = !needsOnly },
                    )
                }
                // 隐藏任务找回来的入口：右滑隐藏后主列表看不到，点这里切到已停用档（209）。
                AnimatedVisibility(
                    visible = showHiddenHint,
                    enter = Motion.bannerEnter,
                    exit = Motion.bannerExit,
                ) {
                    HiddenHintRow(
                        count = hiddenCount,
                        onClick = {
                            needsOnly = false
                            viewModel.setListScope(ScheduleScope.PAUSED)
                            hiddenJumpSignal++
                        },
                    )
                }
                AnimatedVisibility(
                    visible = showSearch,
                    enter = Motion.bannerEnter,
                    exit = Motion.bannerExit,
                ) {
                    HapiSearchField(
                        value = query,
                        onValueChange = { query = it },
                        label = stringResource(R.string.components_search_tasks_label),
                        placeholder = stringResource(R.string.schedule_search_hint),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = MaterialTheme.spacing.xxl,
                                end = MaterialTheme.spacing.xxl,
                                bottom = MaterialTheme.spacing.xs,
                            ),
                    )
                }
                AnimatedVisibility(
                    visible = showStaleHint,
                    enter = Motion.bannerEnter,
                    exit = Motion.bannerExit,
                ) {
                    StaleHintRow(
                        count = staleItems.size,
                        onClick = {
                            staleSelected = staleItems.map { it.schedule.id }.toSet()
                            staleReviewOpen = true
                        },
                    )
                }
            }
            AnimatedVisibility(
                visible = selecting || batch.running,
                enter = fadeIn(Motion.effects(Motion.Quick)) +
                    slideInVertically(Motion.Springs.smooth()) { it },
                exit = fadeOut(Motion.effects(Motion.Micro)) +
                    slideOutVertically(Motion.effects(Motion.Quick)) { it },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                BatchActionBar(
                    batch = batch,
                    selected = selectedSchedules,
                    onAction = { batchAction ->
                        if (isOffline) return@BatchActionBar
                        when (batchAction) {
                            ScheduleBatchAction.ENABLE,
                            ScheduleBatchAction.DISABLE,
                            -> batchConfirm = batchAction

                            ScheduleBatchAction.IGNORE -> batchIgnoreOpen = true

                            ScheduleBatchAction.RESTORE -> {
                                val targets = batchTargets(batchAction, selectedSchedules)
                                selecting = false
                                selectedIds = emptySet()
                                viewModel.runBatch(batchAction, targets)
                            }
                        }
                    },
                )
            }
        }
    }

    detailSchedule?.let { schedule ->
        ScheduleDetailSheet(
            schedule = schedule,
            originBounds = detailOrigin,
            actionsEnabled = !isOffline,
            serverNow = state.serverNow,
            nowTick = nowTick,
            runningSince = runningSince[schedule.id],
            runsState = runs[schedule.id],
            sessions = sessions,
            schedules = state.groups.all(),
            action = action,
            notifyModeError = notifyModeError,
            commandPending = commandPending[schedule.id],
            commandsState = commands[schedule.id],
            fileTriggerState = fileTriggerState,
            onLoadFileTrigger = { viewModel.loadFileTrigger(schedule.id) },
            onSaveFileTrigger = { trigger -> viewModel.saveFileTrigger(schedule.id, trigger) },
            onDeleteFileTrigger = { viewModel.deleteFileTrigger(schedule.id) },
            eventTriggerState = eventTriggerState,
            onLoadEventTrigger = { viewModel.loadEventTrigger(schedule.id) },
            onSaveEventTrigger = { trigger -> viewModel.saveEventTrigger(schedule.id, trigger) },
            onDeleteEventTrigger = { viewModel.deleteEventTrigger(schedule.id) },
            onDismiss = {
                detailId = null
                detailFocusReason = false
            },
            onRunNow = {
                if (isOffline) return@ScheduleDetailSheet
                if (schedule.isWindows) {
                    runConfirmTarget = schedule
                } else {
                    viewModel.runNow(schedule)
                }
            },
            onToggleEnabled = { enabled ->
                if (isOffline) return@ScheduleDetailSheet
                if (schedule.isWindows) {
                    viewModel.sendWindowsCommand(
                        schedule,
                        if (enabled) ScheduleCommand.ACTION_ENABLE else ScheduleCommand.ACTION_DISABLE,
                    )
                } else {
                    viewModel.setEnabled(schedule, enabled)
                }
            },
            onEdit = {
                formTarget = ScheduleFormTarget(editing = schedule)
                detailId = null
            },
            onDelete = { viewModel.delete(schedule) },
            onIgnore = {
                if (isOffline) return@ScheduleDetailSheet
                ignoreTarget = schedule
            },
            onRestore = {
                if (isOffline) return@ScheduleDetailSheet
                viewModel.setIgnored(schedule, false)
            },
            onSaveAlias = { alias -> viewModel.setAlias(schedule, alias) },
            onOpenRoutineChat = {
                startButlerAction(ButlerIntent.MODIFY, schedule, null)
            },
            onOpenRunWindow = { sessionId ->
                detailId = null
                onOpenSession(sessionId)
            },
            onSetNotifyMode = { mode -> viewModel.setNotifyMode(schedule, mode) },
            onRetime = {
                if (isOffline) return@ScheduleDetailSheet
                retimeTarget = schedule
            },
            onFollowUp = {
                startButlerAction(ButlerIntent.FOLLOWUP, schedule, null)
            },
            onOpenOutput = { viewModel.openOutputBrowser(schedule) },
            onShowMessage = { msg -> uiScope.launch { snackbarHostState.showSnackbar(msg) } },
            onDiagnose = {
                startButlerAction(
                    ButlerIntent.DIAGNOSE,
                    schedule,
                    diagnoseMessage(context, schedule, runs[schedule.id]),
                )
            },
        )
    }

    // Windows 立即运行：二次确认（会在电脑上真的执行）。
    runConfirmTarget?.let { schedule ->
        HapiAlertDialog(
            onDismissRequest = { runConfirmTarget = null },
            title = { Text(stringResource(R.string.schedule_cmd_confirm_title)) },
            text = {
                Text(stringResource(R.string.schedule_cmd_confirm_body, schedule.displayTitle()))
            },
            confirmButton = {
                HapiPrimaryButton(
                    text = stringResource(R.string.schedule_cmd_run),
                    onClick = {
                        runConfirmTarget = null
                        viewModel.sendWindowsCommand(schedule, ScheduleCommand.ACTION_RUN)
                    },
                    enabled = !isOffline,
                )
            },
            dismissButton = {
                HapiTextButton(
                    text = stringResource(R.string.schedule_cancel),
                    onClick = { runConfirmTarget = null },
                )
            },
        )
    }

    // 行尾 ⋯：底部动作面板。
    actionTarget?.let { schedule ->
        ScheduleActionPanel(
            schedule = schedule,
            actionsEnabled = !isOffline,
            commandPending = commandPending[schedule.id],
            failed = scheduleRowState(schedule, runningSince[schedule.id]) == ScheduleRowState.FAILED,
            onDismiss = { actionTarget = null },
            onRun = {
                if (isOffline) return@ScheduleActionPanel
                actionTarget = null
                if (schedule.isWindows) {
                    runConfirmTarget = schedule
                } else {
                    viewModel.runNow(schedule)
                }
            },
            onToggleEnabled = {
                if (isOffline) return@ScheduleActionPanel
                actionTarget = null
                if (schedule.isWindows) {
                    viewModel.sendWindowsCommand(
                        schedule,
                        if (schedule.enabled) ScheduleCommand.ACTION_DISABLE
                        else ScheduleCommand.ACTION_ENABLE,
                    )
                } else {
                    viewModel.setEnabled(schedule, !schedule.enabled)
                }
            },
            onEdit = {
                actionTarget = null
                formTarget = ScheduleFormTarget(editing = schedule)
            },
            onAlias = {
                actionTarget = null
                aliasTarget = schedule
            },
            onRetime = {
                if (isOffline) return@ScheduleActionPanel
                actionTarget = null
                retimeTarget = schedule
            },
            onOutput = {
                actionTarget = null
                viewModel.openOutputBrowser(schedule)
            },
            onHistory = {
                actionTarget = null
                openDetail(schedule, false, null)
            },
            onDiagnose = {
                actionTarget = null
                startButlerAction(
                    ButlerIntent.DIAGNOSE,
                    schedule,
                    diagnoseMessage(context, schedule, runs[schedule.id]),
                )
            },
            onIgnore = {
                if (isOffline) return@ScheduleActionPanel
                actionTarget = null
                ignoreTarget = schedule
            },
            onDelete = {
                actionTarget = null
                viewModel.delete(schedule)
            },
        )
    }

    // 改别名（行内动作面板直达）。
    aliasTarget?.let { schedule ->
        var aliasText by remember(schedule.id) { mutableStateOf(schedule.alias.orEmpty()) }
        HapiAlertDialog(
            onDismissRequest = { aliasTarget = null },
            title = { Text(stringResource(R.string.schedule_alias_dialog_title)) },
            text = {
                OutlinedTextField(
                    value = aliasText,
                    onValueChange = { aliasText = it },
                    label = { Text(stringResource(R.string.schedule_alias_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                HapiPrimaryButton(
                    text = stringResource(R.string.schedule_form_save),
                    onClick = {
                        aliasTarget = null
                        viewModel.setAlias(schedule, aliasText)
                    },
                )
            },
            dismissButton = {
                HapiTextButton(
                    text = stringResource(R.string.schedule_cancel),
                    onClick = { aliasTarget = null },
                )
            },
        )
    }

    // 收纳底部弹层。
    ignoreTarget?.let { schedule ->
        ScheduleIgnoreSheet(
            schedule = schedule,
            onDismiss = { ignoreTarget = null },
            onConfirm = { disableOnPc ->
                ignoreTarget = null
                viewModel.setIgnored(schedule, true, disableOnPc)
            },
        )
    }

    // 批量启用 / 停用：确认 N 与影响后逐条下发。
    batchConfirm?.let { confirmAction ->
        val targets = batchTargets(confirmAction, selectedSchedules)
        val enabling = confirmAction == ScheduleBatchAction.ENABLE
        HapiAlertDialog(
            onDismissRequest = { batchConfirm = null },
            title = {
                Text(
                    stringResource(
                        if (enabling) R.string.schedule_batch_confirm_enable_title
                        else R.string.schedule_batch_confirm_disable_title,
                        targets.size,
                    ),
                )
            },
            text = {
                Text(
                    stringResource(
                        if (enabling) R.string.schedule_batch_confirm_enable_body
                        else R.string.schedule_batch_confirm_disable_body,
                        targets.size,
                    ),
                )
            },
            confirmButton = {
                HapiPrimaryButton(
                    text = stringResource(
                        if (enabling) R.string.schedule_cmd_enable
                        else R.string.schedule_cmd_disable,
                    ),
                    onClick = {
                        batchConfirm = null
                        selecting = false
                        selectedIds = emptySet()
                        viewModel.runBatch(confirmAction, targets)
                    },
                )
            },
            dismissButton = {
                HapiTextButton(
                    text = stringResource(R.string.schedule_cancel),
                    onClick = { batchConfirm = null },
                )
            },
        )
    }

    // 批量收纳：说明 + 同时停用（只影响启用中的 Windows 任务）。
    if (batchIgnoreOpen) {
        val targets = batchTargets(ScheduleBatchAction.IGNORE, selectedSchedules)
        BatchIgnoreSheet(
            count = targets.size,
            showDisableOption = targets.any { it.isWindows && it.enabled },
            onDismiss = { batchIgnoreOpen = false },
            onConfirm = { disableOnPc ->
                batchIgnoreOpen = false
                selecting = false
                selectedIds = emptySet()
                viewModel.runBatch(ScheduleBatchAction.IGNORE, targets, disableOnPc)
            },
        )
    }

    // 批量启停失败明细。
    batchResult?.let { result ->
        HapiAlertDialog(
            onDismissRequest = { batchResult = null },
            title = {
                Text(stringResource(R.string.schedule_batch_failures_title, result.failures.size))
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    result.failures.forEach { failure ->
                        Text(
                            failure.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            failure.message
                                ?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.schedule_batch_failure_unknown),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                }
            },
            confirmButton = {
                HapiTextButton(
                    text = stringResource(R.string.schedule_close),
                    onClick = { batchResult = null },
                )
            },
        )
    }

    // 改时间：手填走 PATCH，Windows 走 retime 命令（hub schema 43）。
    retimeTarget?.let { schedule ->
        ScheduleRetimeSheet(
            schedule = schedule,
            onDismiss = { retimeTarget = null },
            onConfirm = { atTime, weekdays, monthDay, nextAt, intervalMs, logonDelayMs ->
                retimeTarget = null
                if (schedule.isWindows) {
                    viewModel.retimeWindows(
                        schedule, atTime, weekdays, monthDay, nextAt, intervalMs, logonDelayMs,
                    )
                } else {
                    viewModel.retimeManual(
                        schedule, atTime, weekdays, monthDay, nextAt, intervalMs, logonDelayMs,
                    )
                }
            },
        )
    }

    // 长期未用审阅清单：用户确认后才收纳，不做后台自动隐藏。
    if (staleReviewOpen) {
        StaleReviewSheet(
            items = staleItems,
            selectedIds = staleSelected,
            onToggle = { id ->
                staleSelected = if (id in staleSelected) staleSelected - id else staleSelected + id
            },
            onDismiss = { staleReviewOpen = false },
            onArchive = { disableOnPc ->
                val targets = staleItems
                    .filter { it.schedule.id in staleSelected }
                    .map { it.schedule }
                staleReviewOpen = false
                if (targets.isNotEmpty()) {
                    viewModel.runBatch(ScheduleBatchAction.IGNORE, targets, disableOnPc)
                }
            },
        )
    }

    // 筛选面板（210）：只有一个后台服务开关。
    if (filterSheetOpen) {
        HapiModalBottomSheet(onDismissRequest = { filterSheetOpen = false }) {
            Column(Modifier.fillMaxWidth().padding(bottom = MaterialTheme.spacing.xxxl)) {
                Text(
                    stringResource(R.string.schedule_filter),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.md),
                )
                Text(
                    stringResource(R.string.schedule_filter_scope),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = MaterialTheme.spacing.xxxl, end = MaterialTheme.spacing.xxxl, top = MaterialTheme.spacing.md),
                )
                PillTabs(
                    labels = listOf(
                        stringResource(R.string.schedule_scope_active),
                        stringResource(R.string.schedule_scope_paused),
                    ),
                    selectedIndex = if (scope == ScheduleScope.ACTIVE) 0 else 1,
                    onSelect = { index ->
                        needsOnly = false
                        viewModel.setListScope(
                            if (index == 0) ScheduleScope.ACTIVE else ScheduleScope.PAUSED,
                        )
                    },
                    itemMinHeight = 36.dp,
                    itemTouchHeight = 48.dp,
                    itemVerticalPadding = 6.dp,
                    trackVerticalPadding = 4.dp,
                    modifier = Modifier.padding(start = MaterialTheme.spacing.xxxl, end = MaterialTheme.spacing.xxxl, top = MaterialTheme.spacing.md),
                )
                Spacer(Modifier.height(10.dp))
                HapiSwitchRow(
                    label = stringResource(R.string.schedule_show_background_services),
                    checked = showBackgroundServices,
                    onCheckedChange = viewModel::setShowBackgroundServices,
                    modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxxl),
                )
            }
        }
    }

    // FAB 二选一：表单新建 / 对话新建。
    if (createChoiceOpen) {
        HapiModalBottomSheet(onDismissRequest = { createChoiceOpen = false }) {
            Column(Modifier.fillMaxWidth().padding(bottom = MaterialTheme.spacing.xxxl)) {
                Text(
                    stringResource(R.string.schedule_create_choice_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.md),
                )
                ChoiceRow(
                    label = stringResource(R.string.schedule_create_choice_form),
                    selected = false,
                    onClick = {
                        createChoiceOpen = false
                        formTarget = ScheduleFormTarget(editing = null)
                    },
                )
                ChoiceRow(
                    label = stringResource(R.string.schedule_create_choice_chat),
                    selected = false,
                    onClick = {
                        createChoiceOpen = false
                        startButlerAction(ButlerIntent.CREATE, null, null)
                    },
                )
            }
        }
    }

    if (conversationSheetOpen) {
        HapiModalBottomSheet(onDismissRequest = { conversationSheetOpen = false }) {
            ConversationCreateCard(
                sending = sending,
                onSendToButler = { text ->
                    conversationSheetOpen = false
                    viewModel.sendCreateToButler(text)
                },
            )
        }
    }

    // 任务助手绑定（207）：诊断 / 对话修改 / 对话新建共用一次引导。
    if (butlerSetupOpen) {
        HapiAlertDialog(
            onDismissRequest = {
                butlerSetupOpen = false
                butlerIntent = null
                pendingButlerSchedule = null
                pendingDiagnoseText = null
            },
            title = { Text(stringResource(R.string.schedule_butler_setup_title)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.schedule_butler_setup_body),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (butlerCreating) {
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.schedule_butler_creating))
                        }
                    }
                }
            },
            confirmButton = {
                HapiPrimaryButton(
                    text = if (butlerCreating) {
                        stringResource(R.string.schedule_butler_creating)
                    } else {
                        stringResource(R.string.schedule_butler_setup_create)
                    },
                    onClick = { viewModel.createButler() },
                    enabled = !butlerCreating,
                    loading = butlerCreating,
                )
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xs)) {
                    HapiTextButton(
                        text = stringResource(R.string.schedule_butler_setup_choose),
                        onClick = { butlerPickOpen = true },
                    )
                    HapiTextButton(
                        text = stringResource(R.string.schedule_cancel),
                        onClick = {
                            butlerSetupOpen = false
                            butlerIntent = null
                            pendingButlerSchedule = null
                            pendingDiagnoseText = null
                        },
                    )
                }
            },
        )
    }

    if (butlerPickOpen) {
        SessionPickerDialog(
            sessions = sessions,
            onDismiss = {
                butlerPickOpen = false
                butlerSetupOpen = false
                butlerIntent = null
                pendingButlerSchedule = null
                pendingDiagnoseText = null
            },
            onPick = { session ->
                butlerPickOpen = false
                uiScope.launch { viewModel.bindButler(session.id) }
            },
        )
    }

    // 产出目录：复用新会话的远程目录浏览，定位到 outputPath。
    if (browserState.open) {
        RemoteDirectoryBrowserSheet(
            state = browserState,
            title = stringResource(R.string.schedule_output_browse_title),
            showConfirm = false,
            onDismiss = viewModel::closeOutputBrowser,
            onNavigate = viewModel.outputBrowser::navigate,
            onNavigateEntry = viewModel.outputBrowser::navigateEntry,
            onNavigateUp = viewModel.outputBrowser::navigateUp,
            onRefresh = viewModel.outputBrowser::refresh,
            onIncludeHiddenChange = viewModel.outputBrowser::setIncludeHidden,
            onSelect = { viewModel.closeOutputBrowser() },
        )
    }

    formTarget?.let { target ->
        ScheduleFormSheet(
            editing = target.editing,
            sessions = sessions,
            schedules = state.groups.all(),
            action = action,
            onDismiss = {
                formTarget = null
                if (action is ScheduleActionState.Error) viewModel.consumeAction()
            },
            onSave = { request -> viewModel.save(target.editing?.id, request) },
        )
    }
}

private data class ScheduleFormTarget(val editing: Schedule?)

/** 需要任务助手接手的动作；未绑定时先记下，绑定后继续。 */
private enum class ButlerIntent {
    OPEN,
    CREATE,
    DIAGNOSE,
    MODIFY,
    FOLLOWUP,
}

private fun ScheduleGroups.all(): List<Schedule> =
    today + week + chain + monthly + interval + later + other

// -------------------------------------------------------------- day page --

@Composable
private fun ScheduleDayPage(
    schedules: List<Schedule>,
    showBackgroundServices: Boolean,
    serverNow: Long,
    zone: ZoneId,
    onOpen: (Schedule) -> Unit,
    onMore: (Schedule) -> Unit,
    onGoRoutines: () -> Unit,
    topContentPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    // 后台服务默认不进时间页（206）；开关打开后才参与时间轴、周点与「接下来」。
    val visibleSchedules = schedules.forMainList(showBackgroundServices)
    val today = remember(serverNow) {
        Instant.ofEpochMilli(serverNow).atZone(zone).toLocalDate()
    }
    var weekOffset by rememberSaveable { mutableIntStateOf(0) }
    var selectedEpochDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val selectedDate = LocalDate.ofEpochDay(selectedEpochDay)
    val weekAnchor = today.plusWeeks(weekOffset.toLong())
    val days = remember(weekAnchor) { weekDates(weekAnchor) }
    val statuses = remember(visibleSchedules, days, serverNow) {
        days.associateWith { dayStatus(visibleSchedules, it, serverNow, zone) }
    }
    val timeline = remember(visibleSchedules, selectedEpochDay, serverNow) {
        timelineForDate(visibleSchedules, selectedDate, serverNow, zone)
    }
    val nextUp = remember(visibleSchedules, serverNow) {
        nextUpSchedule(visibleSchedules, serverNow)
    }
    val nowMinute = Instant.ofEpochMilli(serverNow)
        .atZone(zone)
        .toLocalTime()
        .let { it.hour * 60 + it.minute }
    val nowLabel = stringResource(R.string.schedule_now_line, formatTime(serverNow, zone))
    val isToday = selectedDate == today
    // 时间页同样只在混有来源时挂标签；全 Windows 时不重复“Windows”。
    val showSource = showSourceBadges(timeline.map { it.schedule })

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = MaterialTheme.spacing.xxl)
            .padding(top = topContentPadding + MaterialTheme.spacing.xs, bottom = 96.dp),
    ) {
        nextUp?.let { upcoming ->
            NextUpCard(
                nextUp = upcoming,
                serverNow = serverNow,
                zone = zone,
                onClick = { onOpen(upcoming.schedule) },
            )
            Spacer(Modifier.height(12.dp))
        }
        WeekStrip(
            days = days,
            selected = selectedDate,
            today = today,
            statuses = statuses,
            onSelect = { selectedEpochDay = it.toEpochDay() },
            onShiftWeek = { delta ->
                weekOffset += delta
                selectedEpochDay = selectedDate.plusWeeks(delta.toLong()).toEpochDay()
            },
        )
        // DayTimeline 每行自带 8dp 顶距（退场时随行一起收），这里补 4dp 保持原来 12dp 首屏间距。
        Spacer(Modifier.height(4.dp))
        DayTimeline(
            items = timeline,
            isToday = isToday,
            nowMinute = nowMinute,
            nowLabel = nowLabel,
            showSource = showSource,
            onOpen = onOpen,
            onMore = onMore,
        )
        if (timeline.isEmpty()) {
            EmptyView(
                icon = Icons.Filled.DateRange,
                title = stringResource(R.string.schedule_day_empty),
                actionLabel = stringResource(R.string.schedule_day_empty_action),
                onAction = onGoRoutines,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun NextUpCard(
    nextUp: ScheduleNextUp,
    serverNow: Long,
    zone: ZoneId,
    onClick: () -> Unit,
) {
    val label = stringResource(R.string.schedule_next_up)
    val relative = nextUpRelativeText(nextUp, serverNow)
    val whenText = scheduleDateTimeLabel(nextUp.nextAt, serverNow, zone)
    val text = "$label · $whenText · ${nextUp.schedule.displayTitle()} · $relative"
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(MaterialTheme.radii.bubble)
    ScheduleGlassSurface(
        shape = shape,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                ) { onClick() }
                .hapiPressScale(interaction, pressedScale = HAPI_PRESS_SCALE_LARGE, glowShape = shape)
                .heightIn(min = 64.dp)
                .padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.xl)
                .clearAndSetSemantics {
                    contentDescription = text
                    role = Role.Button
                    onClick {
                        onClick()
                        true
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                color = if (nextUp.overdue) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun nextUpRelativeText(nextUp: ScheduleNextUp, serverNow: Long): String {
    if (nextUp.overdue) return stringResource(R.string.schedule_next_overdue)
    val minutes = ((nextUp.nextAt - serverNow) / 60_000L).coerceAtLeast(1L)
    return when {
        minutes < 60L -> stringResource(R.string.schedule_next_in_minutes, minutes.toInt())
        minutes < 24L * 60L -> stringResource(
            R.string.schedule_next_in_hours,
            (minutes / 60L).toInt(),
        )

        else -> stringResource(
            R.string.schedule_next_in_days,
            (minutes / (24L * 60L)).toInt(),
        )
    }
}

@Composable
private fun scheduleDateTimeLabel(epochMs: Long, serverNow: Long, zone: ZoneId): String {
    val date = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(serverNow).atZone(zone).toLocalDate()
    val time = formatTime(epochMs, zone)
    val day = when (date) {
        today -> stringResource(R.string.schedule_today)
        today.plusDays(1) -> stringResource(R.string.schedule_tomorrow)
        else -> "${date.monthValue}/${date.dayOfMonth}"
    }
    return "$day $time"
}

@Composable
private fun WeekStrip(
    days: List<LocalDate>,
    selected: LocalDate,
    today: LocalDate,
    statuses: Map<LocalDate, ScheduleDayStatus>,
    onSelect: (LocalDate) -> Unit,
    onShiftWeek: (Int) -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val animationsEnabled = LocalAmbientMotion.current && ValueAnimator.areAnimatorsEnabled()
    val maxDragPx = with(density) { 72.dp.toPx() }
    val shiftThresholdPx = with(density) { 48.dp.toPx() }
    val minFlingPx = with(density) { 420.dp.toPx() }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var rawDrag by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    // V2 §P2.4：横向拖过 48dp 阈值（松手就会换周）时给一次触感。
    val weekHaptics = LocalHapticFeedback.current
    var weekThresholdArmed by remember { mutableStateOf(false) }

    fun settle(velocity: Float) {
        val shift = when {
            rawDrag <= -shiftThresholdPx || velocity <= -minFlingPx -> 1
            rawDrag >= shiftThresholdPx || velocity >= minFlingPx -> -1
            else -> 0
        }
        // 减弱动效：不做吸附/惯性，直接落到结果。
        if (!animationsEnabled) {
            if (shift != 0) onShiftWeek(shift)
            dragOffset = 0f
            rawDrag = 0f
            return
        }
        settleJob = scope.launch {
            if (shift == 0) {
                // 未过阈值：带释放速度回到 0，读作惯性减速后吸附。
                animate(
                    initialValue = dragOffset,
                    targetValue = 0f,
                    initialVelocity = velocity,
                    animationSpec = Motion.Springs.settle<Float>(),
                ) { value, _ -> dragOffset = value }
            } else {
                // 过阈值：先顺着方向滑到预览上限，换周后从另一侧接上再吸附到 0。
                animate(
                    initialValue = dragOffset,
                    targetValue = -shift * maxDragPx,
                    initialVelocity = velocity,
                    animationSpec = Motion.Springs.smooth<Float>(),
                ) { value, _ -> dragOffset = value }
                onShiftWeek(shift)
                dragOffset = shift * maxDragPx
                animate(
                    initialValue = dragOffset,
                    targetValue = 0f,
                    animationSpec = Motion.Springs.smooth<Float>(),
                ) { value, _ -> dragOffset = value }
            }
            rawDrag = 0f
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { onShiftWeek(-1) },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.schedule_previous_week),
                )
            }
            Text(
                "${days.first().monthValue}/${days.first().dayOfMonth} – " +
                    "${days.last().monthValue}/${days.last().dayOfMonth}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = { onShiftWeek(1) },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.schedule_next_week),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { clip = true },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationX = dragOffset }
                    .draggable(
                        state = rememberDraggableState { delta ->
                            rawDrag += delta
                            dragOffset = rubberBandDragOffset(rawDrag, maxDragPx)
                            val armed = kotlin.math.abs(rawDrag) >= shiftThresholdPx
                            if (armed != weekThresholdArmed) {
                                weekThresholdArmed = armed
                                if (armed) {
                                    weekHaptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            }
                        },
                        orientation = Orientation.Horizontal,
                        onDragStarted = {
                            settleJob?.cancel()
                            rawDrag = dragOffset
                            weekThresholdArmed = false
                        },
                        onDragStopped = { velocity -> settle(velocity) },
                    ),
            ) {
                days.forEach { day ->
                    val status = statuses[day] ?: ScheduleDayStatus(0, 0, 0)
                    HapiCalendarDay(
                        dayOfMonth = day.dayOfMonth.toString(),
                        weekdayLabel = day.dayOfWeek.getDisplayName(
                            TextStyle.SHORT,
                            Locale.getDefault(),
                        ),
                        selected = day == selected,
                        today = day == today,
                        taskTone = when {
                            status.failures > 0 -> HapiTone.Failure
                            status.total > 0 -> HapiTone.Running
                            else -> null
                        },
                        contentDescription = weekDayDescription(day, status),
                        onClick = { onSelect(day) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** 拖动超过预览上限后加阻尼：最大视觉位移不超过上限的 1.25 倍。 */
private fun rubberBandDragOffset(raw: Float, maxPx: Float): Float {
    val magnitude = abs(raw)
    if (magnitude <= maxPx) return raw
    val sign = if (raw < 0f) -1f else 1f
    val resisted = maxPx + (magnitude - maxPx) * 0.22f
    return sign * resisted.coerceAtMost(maxPx * 1.25f)
}

@Composable
private fun weekDayDescription(day: LocalDate, status: ScheduleDayStatus): String {
    val weekday = day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
    val dateLabel = day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    return when {
        status.total == 0 -> stringResource(
            R.string.schedule_week_desc_empty,
            dateLabel,
            weekday,
        )

        status.failures > 0 -> stringResource(
            R.string.schedule_week_desc_failed,
            dateLabel,
            weekday,
            status.total,
            status.failures,
        )

        else -> stringResource(
            R.string.schedule_week_desc,
            dateLabel,
            weekday,
            status.total,
        )
    }
}

private data class TimelineRowSlot(
    val item: ScheduleTimelineItem,
    val exiting: Boolean = false,
)

@Composable
private fun DayTimeline(
    items: List<ScheduleTimelineItem>,
    isToday: Boolean,
    nowMinute: Int,
    nowLabel: String,
    showSource: Boolean,
    onOpen: (Schedule) -> Unit,
    onMore: (Schedule) -> Unit,
) {
    // 和任务列表分组卡片同一种退场：行先就地拆解，再移除并让相邻行连续补位。
    val slots = remember {
        mutableStateListOf<TimelineRowSlot>().apply {
            addAll(items.map { TimelineRowSlot(it) })
        }
    }
    val exitScope = rememberCoroutineScope()
    LaunchedEffect(items) {
        val incoming = items.associateBy { it.schedule.id }
        val next = mutableListOf<TimelineRowSlot>()
        slots.forEach { slot ->
            val fresh = incoming[slot.item.schedule.id]
            when {
                fresh != null -> next += TimelineRowSlot(fresh, false)
                slot.exiting -> next += slot
                else -> {
                    next += TimelineRowSlot(slot.item, exiting = true)
                    exitScope.launch {
                        delay(Motion.RowExit.toLong())
                        slots.removeAll {
                            it.exiting && it.item.schedule.id == slot.item.schedule.id
                        }
                    }
                }
            }
        }
        items.forEach { item ->
            if (next.none { it.item.schedule.id == item.schedule.id }) {
                next += TimelineRowSlot(item)
            }
        }
        slots.clear()
        slots.addAll(next)
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        var markerDrawn = false
        slots.forEachIndexed { index, slot ->
            if (isToday && !markerDrawn && slot.item.minuteOfDay > nowMinute) {
                // 间距放进每个可退场节点，行收拢时上下空隙一起收掉。
                Spacer(Modifier.height(8.dp))
                NowLine(nowLabel)
                markerDrawn = true
            }
            val exitDelay = index.coerceAtMost(3) * 20
            AnimatedVisibility(
                visible = !slot.exiting,
                enter = expandVertically(Motion.Springs.smooth<IntSize>()) +
                    fadeIn(Motion.effects(Motion.Quick)),
                exit = shrinkVertically(
                    tween(
                        durationMillis = Motion.Short,
                        delayMillis = exitDelay,
                        easing = Motion.Effects,
                    ),
                ) + fadeOut(
                    tween(
                        durationMillis = Motion.Quick,
                        delayMillis = exitDelay,
                        easing = Motion.Effects,
                    ),
                ),
            ) {
                Column {
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = if (slot.exiting) {
                            Modifier.clearAndSetSemantics { }
                        } else {
                            Modifier
                        },
                    ) {
                        TimelineRow(
                            item = slot.item,
                            showSource = showSource,
                            onOpen = onOpen,
                            onMore = onMore,
                        )
                    }
                }
            }
        }
        if (isToday && !markerDrawn) {
            Spacer(Modifier.height(8.dp))
            NowLine(nowLabel)
        }
    }
}

@Composable
private fun NowLine(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = MaterialTheme.spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(MaterialTheme.colorScheme.primary),
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = MaterialTheme.spacing.md),
        )
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}

@Composable
private fun TimelineRow(
    item: ScheduleTimelineItem,
    showSource: Boolean,
    onOpen: (Schedule) -> Unit,
    onMore: (Schedule) -> Unit,
) {
    val schedule = item.schedule
    val statusLabel = timelineStatusLabel(item.status)
    val sourceLabel = stringResource(
        if (schedule.isWindows) R.string.schedule_source_windows
        else R.string.schedule_source_manual,
    )
    val rowType = schedule.rowType()
    val typeLabel = stringResource(rowTypeLabelRes(rowType.kind))
    val reportLabel = stringResource(R.string.schedule_type_report)
    val time = formatMinuteOfDay(item.minuteOfDay)
    val description = buildString {
        append(time).append("，").append(schedule.displayTitle())
        append("，").append(typeLabel)
        if (rowType.kind != ScheduleRowKind.REPORT && rowType.hasReport) {
            append("，").append(reportLabel)
        }
        if (showSource) append("，").append(sourceLabel)
        append("，").append(statusLabel)
    }
    ScheduleGlassSurface(
        shape = RoundedCornerShape(MaterialTheme.radii.bubble),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                time,
                style = MaterialTheme.typography.titleSmall,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .width(68.dp)
                    .padding(start = MaterialTheme.spacing.xxl),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(role = Role.Button) { onOpen(schedule) }
                    .padding(vertical = MaterialTheme.spacing.md)
                    .clearAndSetSemantics {
                        contentDescription = description
                        role = Role.Button
                        onClick {
                            onOpen(schedule)
                            true
                        }
                    },
            ) {
                Text(
                    schedule.displayTitle(),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ScheduleMicroTag(typeLabel)
                    if (rowType.kind != ScheduleRowKind.REPORT && rowType.hasReport) {
                        Spacer(Modifier.width(4.dp))
                        ScheduleMicroTag(reportLabel)
                    }
                    Spacer(Modifier.width(6.dp))
                    TimelineStatusLabel(
                        status = item.status,
                        label = statusLabel,
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.hapi.hint,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            IconButton(
                onClick = { onMore(schedule) },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.schedule_action_more),
                )
            }
        }
    }
}

@Composable
private fun timelineTone(status: ScheduleTimelineStatus): HapiTone = when (status) {
    ScheduleTimelineStatus.SUCCESS -> HapiTone.Success
    ScheduleTimelineStatus.FAILED -> HapiTone.Failure
    ScheduleTimelineStatus.RUNNING -> HapiTone.Running
    ScheduleTimelineStatus.UPCOMING -> HapiTone.Neutral
    ScheduleTimelineStatus.OVERDUE -> HapiTone.Attention
    ScheduleTimelineStatus.DISABLED -> HapiTone.Neutral
}

/** 成功不铺绿底：6dp 圆点 + 弱化「成功」；其余状态继续用胶囊。 */
@Composable
private fun TimelineStatusLabel(status: ScheduleTimelineStatus, label: String) {
    if (status == ScheduleTimelineStatus.SUCCESS) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.hapiSemantic.success),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        HapiStatusPill(text = label, tone = timelineTone(status))
    }
}

@Composable
private fun timelineStatusLabel(status: ScheduleTimelineStatus): String = stringResource(
    when (status) {
        ScheduleTimelineStatus.SUCCESS -> R.string.schedule_status_success
        ScheduleTimelineStatus.FAILED -> R.string.schedule_status_failed
        ScheduleTimelineStatus.RUNNING -> R.string.schedule_run_status_running
        ScheduleTimelineStatus.UPCOMING -> R.string.schedule_status_upcoming
        ScheduleTimelineStatus.OVERDUE -> R.string.schedule_status_overdue
        ScheduleTimelineStatus.DISABLED -> R.string.schedule_status_disabled
    },
)

private fun formatMinuteOfDay(minuteOfDay: Int): String =
    "%02d:%02d".format(minuteOfDay / 60, minuteOfDay % 60)

// ------------------------------------------------------------------ list --


@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ScheduleList(
    groups: ScheduleGroups,
    scope: ScheduleScope,
    needsOnly: Boolean,
    query: String,
    serverNow: Long,
    nowTick: Long,
    runningSince: Map<String, Long>,
    optimisticEnabled: Map<String, Boolean>,
    commandPending: Map<String, ScheduleCommand>,
    showBackgroundServices: Boolean,
    actionsEnabled: Boolean = true,
    backgroundExpanded: Boolean,
    onToggleBackground: () -> Unit,
    scrollToHiddenSignal: Int,
    onOpen: (Schedule, Boolean, Rect?) -> Unit,
    onPrimary: (Schedule, ScheduleRowState) -> Unit,
    onMore: (Schedule) -> Unit,
    onOpenOutput: (Schedule) -> Unit,
    onRun: (Schedule) -> Unit,
    onToggleIgnored: (Schedule) -> Unit,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelected: (Schedule) -> Unit,
    onSwipeArchive: (Schedule) -> Unit,
    onClearQuery: () -> Unit,
    onCreate: () -> Unit = {},
    onShowActive: () -> Unit = {},
    onShowAll: () -> Unit = {},
    topContentPadding: Dp = 0.dp,
    bottomContentPadding: Dp = 160.dp,
) {
    val zone = ZoneId.systemDefault()
    val all = groups.all()
    // 分档规则见 ScheduleListLogic.scheduleListBuckets：已隐藏单独成档，开关只管未隐藏的服务（209）。
    val buckets = scheduleListBuckets(all, query, showBackgroundServices)
    val active = buckets.active
    val paused = buckets.paused
    val backgroundActive = buckets.backgroundActive
    val backgroundPaused = buckets.backgroundPaused
    val hidden = buckets.hidden
    val needs = (active + backgroundActive)
        .filter { scheduleNeedsAttention(it, serverNow) }
    // 来源标签只在当前可见列表确实混有 Windows / 手填时出现（205）。
    val showSource = showSourceBadges(
        active + paused + backgroundActive + backgroundPaused + hidden,
    )
    val activeIds = active.map { it.id }.toHashSet()

    fun visible(rows: List<Schedule>) = rows.filter { it.id in activeIds }
    val visibleGroups = ScheduleGroups(
        today = visible(groups.today),
        week = visible(groups.week),
        chain = visible(groups.chain),
        monthly = visible(groups.monthly),
        interval = visible(groups.interval),
        later = visible(groups.later),
        other = visible(groups.other),
    )

    val listState = rememberLazyListState()
    // 「已隐藏 N 个任务」入口跳转：切到已停用档后滚到已隐藏段（209）。
    // 分组卡片（210）后每段是「标题 + 卡片」两个 item。
    val hiddenHeaderIndex =
        (if (paused.isNotEmpty()) 2 else 0) +
            (if (backgroundPaused.isNotEmpty()) 2 else 0)
    var handledHiddenJump by remember { mutableIntStateOf(0) }
    LaunchedEffect(scrollToHiddenSignal, scope) {
        if (scope == ScheduleScope.PAUSED &&
            scrollToHiddenSignal > handledHiddenJump &&
            hidden.isNotEmpty()
        ) {
            listState.animateScrollToItem(hiddenHeaderIndex)
            handledHiddenJump = scrollToHiddenSignal
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = topContentPadding, bottom = bottomContentPadding),
    ) {
        if (
            query.isNotBlank() &&
            active.isEmpty() && paused.isEmpty() &&
            backgroundActive.isEmpty() && backgroundPaused.isEmpty() &&
            hidden.isEmpty()
        ) {
            item(key = "no-match") {
                Box(
                    modifier = Modifier
                        .fillParentMaxSize()
                        .padding(horizontal = MaterialTheme.spacing.xxxl),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyView(
                        icon = ImageVector.vectorResource(R.drawable.ic_search_stroke),
                        title = stringResource(R.string.schedule_no_match),
                        actionLabel = stringResource(R.string.schedule_clear_filters),
                        onAction = onClearQuery,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            return@LazyColumn
        }
        when {
            scope == ScheduleScope.PAUSED -> {
                if (paused.isEmpty() && backgroundPaused.isEmpty() && hidden.isEmpty()) {
                    item(key = "paused-empty") {
                        Box(
                            modifier = Modifier
                                .fillParentMaxSize()
                                .padding(horizontal = MaterialTheme.spacing.xxxl),
                            contentAlignment = Alignment.Center,
                        ) {
                            EmptyView(
                                icon = Icons.Filled.DateRange,
                                title = stringResource(R.string.schedule_paused_empty),
                                actionLabel = stringResource(R.string.schedule_scope_active),
                                onAction = onShowActive,
                            )
                        }
                    }
                } else {
                    // 首组标题离 scope 12，其余组之间 20（210 首屏节奏）。
                    val firstKey = when {
                        paused.isNotEmpty() -> "paused"
                        backgroundPaused.isNotEmpty() -> "background-paused"
                        else -> "hidden"
                    }
                    if (paused.isNotEmpty()) {
                        stickyHeader(key = "paused-header") {
                            ScheduleGroupHeader(
                                stringResource(R.string.schedule_paused_section, paused.size),
                                topPadding = if (firstKey == "paused") 12.dp else 32.dp,
                            )
                        }
                        item(key = "paused-card") {
                            ScheduleGroupCard(
                                rows = paused,
                                serverNow = serverNow, nowTick = nowTick,
                                runningSince = runningSince, optimisticEnabled = optimisticEnabled,
                                commandPending = commandPending, showSource = showSource, zone = zone,
                                actionsEnabled = actionsEnabled,
                                onOpen = onOpen, onPrimary = onPrimary, onMore = onMore,
                                onOpenOutput = onOpenOutput, onRun = onRun,
                                onToggleIgnored = onToggleIgnored,
                                selectionMode = selectionMode, selectedIds = selectedIds,
                                onToggleSelected = onToggleSelected, onSwipeArchive = onSwipeArchive,
                            )
                        }
                    }
                    if (backgroundPaused.isNotEmpty()) {
                        stickyHeader(key = "header:background-services-paused") {
                            ScheduleGroupHeader(
                                stringResource(R.string.schedule_group_background_services),
                                topPadding = if (firstKey == "background-paused") 12.dp else 32.dp,
                            )
                        }
                        item(key = "card:background-services-paused") {
                            ScheduleGroupCard(
                                rows = backgroundPaused,
                                serverNow = serverNow, nowTick = nowTick,
                                runningSince = runningSince, optimisticEnabled = optimisticEnabled,
                                commandPending = commandPending, showSource = showSource, zone = zone,
                                actionsEnabled = actionsEnabled,
                                onOpen = onOpen, onPrimary = onPrimary, onMore = onMore,
                                onOpenOutput = onOpenOutput, onRun = onRun,
                                onToggleIgnored = onToggleIgnored,
                                selectionMode = selectionMode, selectedIds = selectedIds,
                                onToggleSelected = onToggleSelected, onSwipeArchive = onSwipeArchive,
                            )
                        }
                    }
                    // 右滑隐藏的任务统一在这里找回：行主操作是「恢复」，右滑或点按都能恢复（209）。
                    if (hidden.isNotEmpty()) {
                        stickyHeader(key = "hidden-header") {
                            ScheduleGroupHeader(
                                stringResource(R.string.schedule_hidden_section, hidden.size),
                                topPadding = if (firstKey == "hidden") 12.dp else 32.dp,
                            )
                        }
                        item(key = "hidden-card") {
                            ScheduleGroupCard(
                                rows = hidden,
                                serverNow = serverNow, nowTick = nowTick,
                                runningSince = runningSince, optimisticEnabled = optimisticEnabled,
                                commandPending = commandPending, showSource = showSource, zone = zone,
                                actionsEnabled = actionsEnabled,
                                onOpen = onOpen, onPrimary = onPrimary, onMore = onMore,
                                onOpenOutput = onOpenOutput, onRun = onRun,
                                onToggleIgnored = onToggleIgnored,
                                selectionMode = selectionMode, selectedIds = selectedIds,
                                onToggleSelected = onToggleSelected, onSwipeArchive = onSwipeArchive,
                            )
                        }
                    }
                }
            }

            needsOnly -> {
                if (needs.isEmpty()) {
                    item(key = "needs-empty") {
                        Box(
                            modifier = Modifier
                                .fillParentMaxSize()
                                .padding(horizontal = MaterialTheme.spacing.xxxl),
                            contentAlignment = Alignment.Center,
                        ) {
                            EmptyView(
                                icon = Icons.Filled.Check,
                                title = stringResource(R.string.schedule_needs_empty),
                                actionLabel = stringResource(R.string.runtime_schedule_show_all),
                                onAction = onShowAll,
                            )
                        }
                    }
                } else {
                    item(key = "needs-card") {
                        ScheduleGroupCard(
                            rows = needs,
                            serverNow = serverNow, nowTick = nowTick,
                            runningSince = runningSince, optimisticEnabled = optimisticEnabled,
                            commandPending = commandPending, showSource = showSource, zone = zone,
                            actionsEnabled = actionsEnabled,
                            onOpen = onOpen, onPrimary = onPrimary, onMore = onMore,
                            onOpenOutput = onOpenOutput, onRun = onRun,
                            onToggleIgnored = onToggleIgnored,
                            selectionMode = selectionMode, selectedIds = selectedIds,
                            onToggleSelected = onToggleSelected, onSwipeArchive = onSwipeArchive,
                            topPadding = 12.dp,
                        )
                    }
                }
            }

            else -> {
                // 分组卡片（210）：每组一张 radii.card 容器，组内行共用分隔线。
                val sections = listOf(
                    Triple("today", R.string.schedule_group_today, visibleGroups.today),
                    Triple("week", R.string.schedule_group_week, visibleGroups.week),
                    Triple("chain", R.string.schedule_group_chain, visibleGroups.chain),
                    Triple("monthly", R.string.schedule_group_monthly, visibleGroups.monthly),
                    Triple("interval", R.string.schedule_group_interval, visibleGroups.interval),
                    Triple("later", R.string.schedule_group_later, visibleGroups.later),
                )
                val firstActiveKey = sections.firstOrNull { it.third.isNotEmpty() }?.first
                    ?: when {
                        visibleGroups.other.isNotEmpty() -> "other"
                        backgroundActive.isNotEmpty() -> "background"
                        else -> null
                    }
                sections.forEach { (key, titleRes, rows) ->
                    scheduleCardSection(
                        key = key,
                        titleRes = titleRes,
                        rows = rows,
                        headerTop = if (firstActiveKey == key) 12.dp else 32.dp,
                        serverNow = serverNow, nowTick = nowTick,
                        runningSince = runningSince, optimisticEnabled = optimisticEnabled,
                        commandPending = commandPending, showSource = showSource, zone = zone,
                        actionsEnabled = actionsEnabled,
                        onOpen = onOpen, onPrimary = onPrimary, onMore = onMore,
                        onOpenOutput = onOpenOutput, onRun = onRun,
                        onToggleIgnored = onToggleIgnored,
                        selectionMode = selectionMode, selectedIds = selectedIds,
                        onToggleSelected = onToggleSelected, onSwipeArchive = onSwipeArchive,
                    )
                }
                if (visibleGroups.other.isNotEmpty()) {
                    stickyHeader(key = "header:background") {
                        SectionHeaderRow(
                            title = stringResource(R.string.schedule_group_other),
                            count = visibleGroups.other.size,
                            expanded = backgroundExpanded,
                            onClick = onToggleBackground,
                            topPadding = if (firstActiveKey == "other") 12.dp else 32.dp,
                        )
                    }
                    if (backgroundExpanded) {
                        item(key = "card:background") {
                            ScheduleGroupCard(
                                rows = visibleGroups.other,
                                serverNow = serverNow, nowTick = nowTick,
                                runningSince = runningSince, optimisticEnabled = optimisticEnabled,
                                commandPending = commandPending, showSource = showSource, zone = zone,
                                actionsEnabled = actionsEnabled,
                                onOpen = onOpen, onPrimary = onPrimary, onMore = onMore,
                                onOpenOutput = onOpenOutput, onRun = onRun,
                                onToggleIgnored = onToggleIgnored,
                                selectionMode = selectionMode, selectedIds = selectedIds,
                                onToggleSelected = onToggleSelected, onSwipeArchive = onSwipeArchive,
                            )
                        }
                    }
                }
                if (active.isEmpty() && backgroundActive.isEmpty()) {
                    item(key = "active-empty") {
                        Box(
                            modifier = Modifier
                                .fillParentMaxSize()
                                .padding(horizontal = MaterialTheme.spacing.xxxl),
                            contentAlignment = Alignment.Center,
                        ) {
                            EmptyView(
                                icon = Icons.Filled.DateRange,
                                title = stringResource(R.string.schedule_active_empty),
                                actionLabel = stringResource(R.string.schedule_new),
                                onAction = onCreate,
                            )
                        }
                    }
                }
                if (query.isNotBlank() && (paused.isNotEmpty() || hidden.isNotEmpty())) {
                    item(key = "paused-matches") {
                        ScheduleListHint(
                            stringResource(
                                R.string.schedule_paused_matches,
                                paused.size + hidden.size,
                            ),
                        )
                    }
                }
                if (backgroundActive.isNotEmpty()) {
                    stickyHeader(key = "header:background-services") {
                        ScheduleGroupHeader(
                            stringResource(R.string.schedule_group_background_services),
                            topPadding = if (firstActiveKey == "background") 12.dp else 32.dp,
                        )
                    }
                    item(key = "card:background-services") {
                        ScheduleGroupCard(
                            rows = backgroundActive,
                            serverNow = serverNow, nowTick = nowTick,
                            runningSince = runningSince, optimisticEnabled = optimisticEnabled,
                            commandPending = commandPending, showSource = showSource, zone = zone,
                            actionsEnabled = actionsEnabled,
                            onOpen = onOpen, onPrimary = onPrimary, onMore = onMore,
                            onOpenOutput = onOpenOutput, onRun = onRun,
                            onToggleIgnored = onToggleIgnored,
                            selectionMode = selectionMode, selectedIds = selectedIds,
                            onToggleSelected = onToggleSelected, onSwipeArchive = onSwipeArchive,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NeedsBanner(count: Int, showing: Boolean, onClick: () -> Unit) {
    val label = stringResource(
        if (showing) R.string.schedule_needs_banner_showing else R.string.schedule_needs_banner,
        count,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.xxs)
            .clip(RoundedCornerShape(MaterialTheme.radii.block))
            .background(MaterialTheme.colorScheme.errorContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = MaterialTheme.spacing.xl)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick {
                    onClick()
                    true
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onErrorContainer),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun androidx.compose.foundation.lazy.LazyListScope.scheduleCardSection(
    key: String,
    titleRes: Int,
    rows: List<Schedule>,
    headerTop: Dp,
    serverNow: Long,
    nowTick: Long,
    runningSince: Map<String, Long>,
    optimisticEnabled: Map<String, Boolean>,
    commandPending: Map<String, ScheduleCommand>,
    showSource: Boolean,
    zone: ZoneId,
    actionsEnabled: Boolean = true,
    onOpen: (Schedule, Boolean, Rect?) -> Unit,
    onPrimary: (Schedule, ScheduleRowState) -> Unit,
    onMore: (Schedule) -> Unit,
    onOpenOutput: (Schedule) -> Unit,
    onRun: (Schedule) -> Unit,
    onToggleIgnored: (Schedule) -> Unit,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelected: (Schedule) -> Unit,
    onSwipeArchive: (Schedule) -> Unit,
) {
    if (rows.isEmpty()) return
    stickyHeader(key = "header:$key") {
        ScheduleGroupHeader(stringResource(titleRes), topPadding = headerTop)
    }
    item(key = "card:$key") {
        ScheduleGroupCard(
            rows = rows,
            serverNow = serverNow,
            nowTick = nowTick,
            runningSince = runningSince,
            optimisticEnabled = optimisticEnabled,
            commandPending = commandPending,
            showSource = showSource,
            zone = zone,
            actionsEnabled = actionsEnabled,
            onOpen = onOpen,
            onPrimary = onPrimary,
            onMore = onMore,
            onOpenOutput = onOpenOutput,
            onRun = onRun,
            onToggleIgnored = onToggleIgnored,
            selectionMode = selectionMode,
            selectedIds = selectedIds,
            onToggleSelected = onToggleSelected,
            onSwipeArchive = onSwipeArchive,
        )
    }
}

/** 组标题（210 / 2026-11-28）：与会话列表共用 13sp/600 与同一颜色。 */
@Composable
private fun ScheduleGroupHeader(text: String, topPadding: Dp = 20.dp) {
    HapiListGroupHeader(
        text = text,
        topPadding = topPadding,
        bottomPadding = MaterialTheme.spacing.md,
        pageColor = schedulePageSurface(),
    )
}

/** 一组行共用一张卡（210）：组内 0.5dp 分隔线，行上下 10dp。 */
private data class ScheduleRowSlot(val schedule: Schedule, val exiting: Boolean = false)

@Composable
private fun ScheduleGroupCard(
    rows: List<Schedule>,
    serverNow: Long,
    nowTick: Long,
    runningSince: Map<String, Long>,
    optimisticEnabled: Map<String, Boolean>,
    commandPending: Map<String, ScheduleCommand>,
    showSource: Boolean,
    zone: ZoneId,
    actionsEnabled: Boolean = true,
    onOpen: (Schedule, Boolean, Rect?) -> Unit,
    onPrimary: (Schedule, ScheduleRowState) -> Unit,
    onMore: (Schedule) -> Unit,
    onOpenOutput: (Schedule) -> Unit,
    onRun: (Schedule) -> Unit,
    onToggleIgnored: (Schedule) -> Unit,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelected: (Schedule) -> Unit,
    onSwipeArchive: (Schedule) -> Unit,
    topPadding: Dp = 0.dp,
) {
    val shape = RoundedCornerShape(MaterialTheme.radii.bubble)
    // 删除后的行先留在原位拆解，再让下面各行连续补位；不能直接从列表里抹掉。
    val slots = remember {
        mutableStateListOf<ScheduleRowSlot>().apply {
            addAll(rows.map { ScheduleRowSlot(it) })
        }
    }
    val exitScope = rememberCoroutineScope()
    LaunchedEffect(rows) {
        val incoming = rows.associateBy { it.id }
        val next = mutableListOf<ScheduleRowSlot>()
        slots.forEach { slot ->
            val fresh = incoming[slot.schedule.id]
            when {
                fresh != null -> next += ScheduleRowSlot(fresh, false)
                slot.exiting -> next += slot
                else -> {
                    next += ScheduleRowSlot(slot.schedule, exiting = true)
                    exitScope.launch {
                        delay(Motion.RowExit.toLong())
                        slots.removeAll {
                            it.exiting && it.schedule.id == slot.schedule.id
                        }
                    }
                }
            }
        }
        rows.forEach { schedule ->
            if (next.none { it.schedule.id == schedule.id }) {
                next += ScheduleRowSlot(schedule)
            }
        }
        slots.clear()
        slots.addAll(next)
    }
    ScheduleGlassSurface(
        shape = shape,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = MaterialTheme.spacing.xxl, end = MaterialTheme.spacing.xxl, top = topPadding)
            .clip(shape),
    ) {
        Column {
            slots.forEachIndexed { index, slot ->
                val schedule = slot.schedule
                // S-34：行在窗口里的位置，点击时交给详情浮层做起点形变。
                var rowBounds by remember(schedule.id) { mutableStateOf<Rect?>(null) }
                // 同一批删除时按行在内容里的顺序错开 20ms，避免整块一起消失。
                val exitDelay = index.coerceAtMost(3) * 20
                AnimatedVisibility(
                    visible = !slot.exiting,
                    enter = expandVertically(Motion.Springs.smooth<IntSize>()) +
                        fadeIn(Motion.effects(Motion.Quick)),
                    exit = shrinkVertically(
                        tween(
                            durationMillis = Motion.Short,
                            delayMillis = exitDelay,
                            easing = Motion.Effects,
                        ),
                    ) + fadeOut(
                        tween(
                            durationMillis = Motion.Quick,
                            delayMillis = exitDelay,
                            easing = Motion.Effects,
                        ),
                    ),
                ) {
                    Column {
                        if (index > 0) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(start = MaterialTheme.spacing.xxl),
                            )
                        }
                        Box(
                            modifier = if (slot.exiting) {
                                Modifier.clearAndSetSemantics { }
                            } else {
                                Modifier
                            },
                        ) {
                            ScheduleRow(
                                schedule = schedule,
                                serverNow = serverNow,
                                nowTick = nowTick,
                                runningSince = runningSince[schedule.id],
                                enabled = optimisticEnabled[schedule.id] ?: schedule.enabled,
                                pending = commandPending[schedule.id],
                                showSource = showSource,
                                zone = zone,
                                onClick = { focus -> onOpen(schedule, focus, rowBounds) },
                                onBoundsChanged = { rowBounds = it },
                                onPrimary = {
                                    onPrimary(
                                        schedule,
                                        scheduleRowState(schedule, runningSince[schedule.id]),
                                    )
                                },
                                onMore = { onMore(schedule) },
                                onOpenOutput = { onOpenOutput(schedule) },
                                onRun = { onRun(schedule) },
                                onToggleIgnored = { onToggleIgnored(schedule) },
                                selectionMode = selectionMode,
                                selected = schedule.id in selectedIds,
                                onToggleSelected = { onToggleSelected(schedule) },
                                onSwipeArchive = { onSwipeArchive(schedule) },
                                actionsEnabled = actionsEnabled,
                                embedded = true,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    count: Int?,
    expanded: Boolean,
    onClick: () -> Unit,
    topPadding: Dp = 20.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = Motion.Springs.smooth<Float>(),
        label = "schedule-section-chevron",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .hapiPressScale(interaction, pressedScale = HAPI_PRESS_SCALE_LARGE)
            .heightIn(min = 48.dp)
            .padding(start = MaterialTheme.spacing.xxl, end = MaterialTheme.spacing.xxl, top = topPadding, bottom = MaterialTheme.spacing.md)
            .semantics(mergeDescendants = true) {
                contentDescription = if (count != null) "$title $count" else title
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (count != null) "$title $count" else title,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        Icon(
            imageVector = Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.rotate(chevronRotation),
        )
    }
}

@Composable
private fun ScheduleListHint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.xl),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ScheduleRow(
    schedule: Schedule,
    serverNow: Long,
    nowTick: Long,
    runningSince: Long?,
    enabled: Boolean,
    pending: ScheduleCommand?,
    showSource: Boolean,
    zone: ZoneId,
    onClick: (focusReason: Boolean) -> Unit,
    /** S-34：行布局完成后上报自身窗口矩形，供详情浮层从该矩形形变。 */
    onBoundsChanged: (Rect) -> Unit = {},
    onPrimary: () -> Unit,
    onMore: () -> Unit,
    onOpenOutput: () -> Unit,
    onRun: () -> Unit,
    onToggleIgnored: () -> Unit,
    selectionMode: Boolean,
    selected: Boolean,
    onToggleSelected: () -> Unit,
    onSwipeArchive: () -> Unit,
    /** 离线时禁用启停/运行等远程动作（S-25），查看详情仍可用。 */
    actionsEnabled: Boolean = true,
    /** 分组卡片内（210）：不画独立卡片底和描边，圆角交给外层卡片裁剪。 */
    embedded: Boolean = false,
) {
    val effective = schedule.copy(enabled = enabled)
    val rowState = scheduleRowState(effective, runningSince)
    val failed = rowState == ScheduleRowState.FAILED
    val running = rowState == ScheduleRowState.RUNNING
    val ignored = rowState == ScheduleRowState.IGNORED
    val time = if (schedule.isAfterTrigger) {
        stringResource(R.string.schedule_chain_time)
    } else {
        schedule.nextAt?.let { formatTime(it, zone) } ?: schedule.atTime ?: "--:--"
    }
    val display = schedule.displayTitle()
    val purpose = purposeText(schedule)?.takeIf { it.isNotBlank() }
    val rowType = schedule.rowType()
    val typeLabel = stringResource(rowTypeLabelRes(rowType.kind))
    val reportLabel = stringResource(R.string.schedule_type_report)
    val pendingLabel = pending?.let { commandPendingLabel(it.action) }
    val runningMinutes = max(
        0L,
        (nowTick - (runningSince ?: schedule.lastRunAt ?: nowTick)) / 60_000L,
    ).toInt()
    val lastPart = if (rowState == ScheduleRowState.RUNNING) {
        stringResource(R.string.schedule_running_elapsed, runningMinutes)
    } else {
        schedule.lastRunLabel(serverNow, zone)
    }
    val nextPart = if (!enabled || ignored || schedule.nextAt == null) {
        stringResource(R.string.schedule_row_no_next)
    } else {
        stringResource(
            R.string.schedule_row_next,
            relativeDateTimeLabel(schedule.nextAt!!, serverNow, zone),
        )
    }
    val baseStatus = pendingLabel?.let { "$it · $nextPart" } ?: "$lastPart · $nextPart"
    val statusLine = baseStatus
    val primaryLabel = when (schedulePrimaryAction(rowState)) {
        SchedulePrimaryAction.SEE_REASON -> stringResource(R.string.schedule_row_reason)
        SchedulePrimaryAction.START -> stringResource(R.string.schedule_cmd_enable)
        SchedulePrimaryAction.VIEW -> stringResource(R.string.schedule_row_view)
        SchedulePrimaryAction.RESTORE -> stringResource(R.string.schedule_row_restore)
        SchedulePrimaryAction.NONE -> null
    }
    val sourceLabel = if (showSource) {
        stringResource(
            if (schedule.isWindows) R.string.schedule_source_windows
            else R.string.schedule_source_manual,
        )
    } else {
        null
    }
    val description = buildString {
        append(time).append("，").append(display)
        append("，").append(typeLabel)
        if (rowType.kind != ScheduleRowKind.REPORT && rowType.hasReport) {
            append("，").append(reportLabel)
        }
        sourceLabel?.let { append("，").append(it) }
        append("，").append(statusLine)
    }
    val openLabel = stringResource(R.string.schedule_row_open)
    val outputActionLabel = stringResource(R.string.schedule_action_output)
    val historyActionLabel = stringResource(R.string.schedule_action_history)
    val moreActionLabel = stringResource(R.string.schedule_action_more)
    val runActionLabel = stringResource(R.string.schedule_cmd_run)
    val archiveActionLabel = stringResource(
        if (ignored) R.string.schedule_row_restore else R.string.schedule_action_ignore,
    )
    val canRun = !ignored && (
        if (schedule.isWindows) enabled && schedule.runAllowed != false
        else schedule.isAgentRoutine
        )
    val hasOutputPath = !schedule.outputPath.isNullOrBlank()
    val selectionStateLabel = stringResource(
        if (selected) R.string.schedule_batch_state_selected
        else R.string.schedule_batch_state_unselected,
    )
    // 右滑只承载收纳 / 恢复（§2.3 方案 B），阈值与回弹用 Motion token。
    val swipeScope = rememberCoroutineScope()
    val swipeOffset = remember(schedule.id) { Animatable(0f) }
    val revealWidthPx = with(LocalDensity.current) { 96.dp.toPx() }
    val swipeThresholdPx = revealWidthPx * 0.55f
    val swipeLabel = stringResource(
        if (ignored) R.string.schedule_row_restore else R.string.schedule_action_ignore,
    )
    val selectRowLabel = stringResource(R.string.schedule_select_row, display)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { onBoundsChanged(it.boundsInWindow()) }
            .then(
                if (embedded) {
                    Modifier
                } else {
                    Modifier.clip(RoundedCornerShape(MaterialTheme.radii.bubble))
                },
            ),
    ) {
        // 右滑显现层只在拖动时存在：常驻会让半透明的已隐藏行透出绿色底（210 实测）。
        if (!selectionMode && swipeOffset.value > 0f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    swipeLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(start = MaterialTheme.spacing.xxxl),
                )
            }
        }
        val isGlass = MaterialTheme.hapi.glassSurface != null
        val rowShape = if (embedded) RectangleShape else RoundedCornerShape(MaterialTheme.radii.bubble)
        // 组内行静止时透明，透出外层 ScheduleGroupCard 的轻玻璃面；
        // 向右拖动时铺不透明底色，避免右滑显现层从半透明行里透出来。
        val dragging = swipeOffset.value > 0f
        val rowColor = when {
            embedded && !dragging -> Color.Transparent
            embedded && isGlass -> hapiGlassMaterial().fill.compositeOver(MaterialTheme.colorScheme.background)
            !embedded && isGlass -> Color.Transparent
            else -> scheduleCardSurface()
        }
        PlainSurface(
            color = rowColor,
            border = if (embedded || isGlass) null else hapiCardBorder(),
            shape = rowShape,
            modifier = Modifier
                .fillMaxWidth()
                .let { mod -> if (!embedded && isGlass) mod.hapiLightGlassCard(rowShape) else mod }
                .alpha(if (ignored) 0.72f else 1f)
                .offset { IntOffset(swipeOffset.value.roundToInt(), 0) }
                .pointerInput(schedule.id, selectionMode, ignored) {
                    if (selectionMode) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val commit = swipeOffset.value >= swipeThresholdPx
                            swipeScope.launch {
                                swipeOffset.animateTo(0f, Motion.spec(Motion.Short))
                            }
                            if (commit) onSwipeArchive()
                        },
                        onDragCancel = {
                            swipeScope.launch {
                                swipeOffset.animateTo(0f, Motion.spec(Motion.Short))
                            }
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        swipeScope.launch {
                            swipeOffset.snapTo(
                                (swipeOffset.value + dragAmount).coerceIn(0f, revealWidthPx),
                            )
                        }
                    }
                },
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            if (failed) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.error),
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (selectionMode) {
                            Modifier
                                .toggleable(
                                    value = selected,
                                    role = Role.Checkbox,
                                    onValueChange = { onToggleSelected() },
                                )
                                .clearAndSetSemantics {
                                    contentDescription = selectRowLabel
                                    stateDescription = selectionStateLabel
                                    role = Role.Checkbox
                                    toggleableState = if (selected) {
                                        ToggleableState.On
                                    } else {
                                        ToggleableState.Off
                                    }
                                    onClick {
                                        onToggleSelected()
                                        true
                                    }
                                }
                        } else {
                            Modifier
                                .clickable(role = Role.Button, onClickLabel = openLabel) {
                                    onClick(failed)
                                }
                                .clearAndSetSemantics {
                                    contentDescription = description
                                    role = Role.Button
                                    onClick(label = openLabel) {
                                        onClick(failed)
                                        true
                                    }
                                    customActions = buildList {
                                        if (canRun) {
                                            add(
                                                CustomAccessibilityAction(runActionLabel) {
                                                    onRun()
                                                    true
                                                },
                                            )
                                        }
                                        add(
                                            CustomAccessibilityAction(archiveActionLabel) {
                                                onToggleIgnored()
                                                true
                                            },
                                        )
                                        if (hasOutputPath) {
                                            add(
                                                CustomAccessibilityAction(outputActionLabel) {
                                                    onOpenOutput()
                                                    true
                                                },
                                            )
                                        }
                                        add(
                                            CustomAccessibilityAction(historyActionLabel) {
                                                onClick(false)
                                                true
                                            },
                                        )
                                        add(
                                            CustomAccessibilityAction(moreActionLabel) {
                                                onMore()
                                                true
                                            },
                                        )
                                    }
                                }
                        },
                    )
                    .heightIn(min = 68.dp)
                    .padding(start = MaterialTheme.spacing.xxl, end = MaterialTheme.spacing.xs, top = MaterialTheme.spacing.lg, bottom = MaterialTheme.spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectionMode) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        app.hapi.companion.ui.components.HapiCheckbox(
                            checked = selected,
                            onCheckedChange = null,
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                    }
                }
                Text(
                    text = time,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.width(48.dp),
                )
                Spacer(Modifier.width(4.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (selectionMode) {
                                Modifier
                            } else {
                                Modifier.clickable(role = Role.Button, onClickLabel = openLabel) {
                                    onClick(failed)
                                }
                            },
                        )
                        .then(
                            if (selectionMode) {
                                Modifier
                            } else {
                                Modifier.clearAndSetSemantics {
                                    contentDescription = description
                                    role = Role.Button
                                    onClick(label = openLabel) {
                                        onClick(failed)
                                        true
                                    }
                                    customActions = buildList {
                                        if (canRun) {
                                            add(
                                                CustomAccessibilityAction(runActionLabel) {
                                                    onRun()
                                                    true
                                                },
                                            )
                                        }
                                        add(
                                            CustomAccessibilityAction(archiveActionLabel) {
                                                onToggleIgnored()
                                                true
                                            },
                                        )
                                        if (hasOutputPath) {
                                            add(
                                                CustomAccessibilityAction(outputActionLabel) {
                                                    onOpenOutput()
                                                    true
                                                },
                                            )
                                        }
                                        add(
                                            CustomAccessibilityAction(historyActionLabel) {
                                                onClick(false)
                                                true
                                            },
                                        )
                                        add(
                                            CustomAccessibilityAction(moreActionLabel) {
                                                onMore()
                                                true
                                            },
                                        )
                                    }
                                }
                            },
                        )
                        .testTag("schedule-row"),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            display,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 22.sp,
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        when (rowState) {
                            ScheduleRowState.FAILED -> HapiStatusPill(
                                text = stringResource(R.string.schedule_status_failed),
                                tone = HapiTone.Failure,
                                modifier = Modifier.padding(start = MaterialTheme.spacing.md),
                            )
                            ScheduleRowState.DISABLED -> HapiStatusPill(
                                text = stringResource(R.string.schedule_status_disabled),
                                tone = HapiTone.Neutral,
                                modifier = Modifier.padding(start = MaterialTheme.spacing.md),
                            )
                            ScheduleRowState.RUNNING -> HapiStatusPill(
                                text = stringResource(R.string.schedule_run_status_running),
                                tone = HapiTone.Running,
                                modifier = Modifier.padding(start = MaterialTheme.spacing.md),
                            )
                            ScheduleRowState.IGNORED -> HapiStatusPill(
                                text = stringResource(R.string.schedule_row_chip_ignored),
                                tone = HapiTone.Neutral,
                                modifier = Modifier.padding(start = MaterialTheme.spacing.md),
                            )
                            ScheduleRowState.NORMAL -> Unit
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ScheduleMicroTag(typeLabel)
                        if (rowType.kind != ScheduleRowKind.REPORT && rowType.hasReport) {
                            Spacer(Modifier.width(4.dp))
                            ScheduleMicroTag(reportLabel)
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (purpose != null) "$purpose · $statusLine" else statusLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .then(
                                    if (pending != null) {
                                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                                    } else {
                                        Modifier
                                    },
                                ),
                        )
                    }
                }
                if (!selectionMode) {
                    // 固定三槽：状态动作占固定宽度（即使没有动作也留位），⋯ 永远最后。
                    Box(
                        modifier = Modifier.width(80.dp),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        if (primaryLabel != null) {
                            HapiTextButton(
                                text = primaryLabel,
                                onClick = onPrimary,
                                enabled = actionsEnabled && pending == null,
                            )
                        }
                    }
                    IconButton(
                        onClick = onMore,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.schedule_action_more),
                        )
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun ScheduleMicroTag(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.SemiBold,
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(4.dp),
            )
            .padding(horizontal = 5.dp, vertical = 2.dp),
    )
}

private fun rowTypeLabelRes(kind: ScheduleRowKind): Int = when (kind) {
    ScheduleRowKind.AGENT -> R.string.schedule_type_agent
    ScheduleRowKind.WINDOWS -> R.string.schedule_type_windows
    ScheduleRowKind.REMINDER -> R.string.schedule_type_reminder
    ScheduleRowKind.REPORT -> R.string.schedule_type_report
}

@Composable
private fun Schedule.lastRunLabel(serverNow: Long, zone: ZoneId): String {
    val at = lastRunAt
    if (at != null) {
        val time = relativeDateTimeLabel(at, serverNow, zone)
        return when {
            lastResult == 0L -> stringResource(R.string.schedule_row_last_success, time)
            isWindowsStopped(this) -> stringResource(R.string.schedule_row_last_stopped, time)
            windowsResultFailed(lastResult) -> stringResource(R.string.schedule_row_last_failed, time)
            else -> stringResource(R.string.schedule_row_last_run, time)
        }
    }
    return when {
        lastResult == null || lastResult == WIN_TASK_NEVER_RUN_RESULT ->
            stringResource(R.string.schedule_row_never_run)
        lastResult == 0L -> stringResource(R.string.schedule_status_success)
        isWindowsStopped(this) -> stringResource(R.string.schedule_status_stopped)
        windowsResultFailed(lastResult) -> stringResource(R.string.schedule_status_failed)
        else -> stringResource(R.string.schedule_status_not_run)
    }
}

// ------------------------------------------------------- action panel --

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleActionPanel(
    schedule: Schedule,
    actionsEnabled: Boolean = true,
    commandPending: ScheduleCommand?,
    failed: Boolean,
    onDismiss: () -> Unit,
    onRun: () -> Unit,
    onToggleEnabled: () -> Unit,
    onEdit: () -> Unit,
    onAlias: () -> Unit,
    onRetime: () -> Unit,
    onOutput: () -> Unit,
    onHistory: () -> Unit,
    onDiagnose: () -> Unit,
    onIgnore: () -> Unit,
    onDelete: () -> Unit,
) {
    val runVisible = when {
        schedule.isWindows -> schedule.enabled
        schedule.isAgentRoutine -> true
        else -> false
    }
    val showDanger = !schedule.ignored || schedule.isManual
    HapiModalBottomSheet(
        onDismissRequest = onDismiss,
        opaque = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = MaterialTheme.spacing.xxxl),
        ) {
            Text(
                schedule.displayTitle(),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.md),
            )
            if (runVisible && schedule.runAllowed != false && commandPending == null) {
                ScheduleActionRow(
                    label = stringResource(R.string.schedule_cmd_run),
                    onClick = onRun,
                    enabled = actionsEnabled,
                )
            }
            if (commandPending == null) {
                ScheduleActionRow(
                    label = stringResource(
                        if (schedule.enabled) R.string.schedule_cmd_disable
                        else R.string.schedule_cmd_enable,
                    ),
                    onClick = onToggleEnabled,
                    enabled = actionsEnabled,
                )
            }
            if (schedule.isManual) {
                ScheduleActionRow(
                    label = stringResource(R.string.schedule_edit),
                    onClick = onEdit,
                )
            }
            ScheduleActionRow(
                label = stringResource(R.string.schedule_alias_edit),
                onClick = onAlias,
            )
            if (scheduleSupportsRetime(schedule) && commandPending == null) {
                ScheduleActionRow(
                    label = stringResource(R.string.schedule_retime),
                    onClick = onRetime,
                    enabled = actionsEnabled,
                )
            }
            if (!schedule.outputPath.isNullOrBlank()) {
                ScheduleActionRow(
                    label = stringResource(R.string.schedule_action_output),
                    onClick = onOutput,
                )
            }
            ScheduleActionRow(
                label = stringResource(R.string.schedule_action_history),
                onClick = onHistory,
            )
            if (failed) {
                ScheduleActionRow(
                    label = stringResource(R.string.schedule_diagnose),
                    onClick = onDiagnose,
                )
            }
            if (showDanger) {
                HorizontalDivider(
                    modifier = Modifier.padding(
                        horizontal = MaterialTheme.spacing.xxl,
                        vertical = MaterialTheme.spacing.sm,
                    ),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                if (!schedule.ignored) {
                    ScheduleActionRow(
                        label = stringResource(R.string.schedule_action_ignore),
                        onClick = onIgnore,
                        enabled = actionsEnabled,
                    )
                }
                if (schedule.isManual) {
                    HoldToConfirmDeleteRow(
                        label = stringResource(R.string.schedule_hold_delete),
                        completedLabel = stringResource(R.string.schedule_deleted),
                        onConfirm = onDelete,
                        accessibilityLabel = stringResource(R.string.schedule_delete),
                    )
                }
            }
        }
    }
}

@Composable
private fun ScheduleActionRow(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = label,
                onClick = onClick,
            )
            .padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.weight(1f),
        )
        trailing?.let { content ->
            Spacer(Modifier.width(MaterialTheme.spacing.md))
            content()
        }
    }
}

/**
 * 按住累积进度删除：进度画在触发控件上，未满松手回退，满后短暂完成态再执行。
 * 触摸必须按住；读屏通过语义点击直达删除，不丢失可操作性。
 */
@Composable
private fun HoldToConfirmDeleteRow(
    label: String,
    completedLabel: String,
    onConfirm: () -> Unit,
    enabled: Boolean = true,
    /** 读屏仍读原「删除」，不把「按住」当成必做手势。 */
    accessibilityLabel: String = label,
) {
    val animationsEnabled = LocalAmbientMotion.current && ValueAnimator.areAnimatorsEnabled()
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var completed by remember { mutableStateOf(false) }
    var holdJob by remember { mutableStateOf<Job?>(null) }
    // V2 §P2.4：按满 900ms 的瞬间给一次触感，用户不用盯着进度条确认。
    val haptics = LocalHapticFeedback.current
    val errorColor = MaterialTheme.colorScheme.error
    val doneColor = MaterialTheme.colorScheme.primary
    DisposableEffect(Unit) {
        onDispose { holdJob?.cancel() }
    }
    LaunchedEffect(enabled) {
        if (!enabled) {
            holdJob?.cancel()
            progress.snapTo(0f)
            completed = false
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            // V2 §P2.2：长按删除到量（completed=true）时扫一道沿口光，
            // 替代原来只有底色变绿的那一下。
            .hapiRimSweep(shape = RectangleShape, trigger = completed)
            .drawBehind {
                if (progress.value > 0f) {
                    drawRect(
                        color = (if (completed) doneColor else errorColor).copy(alpha = 0.16f),
                        size = size.copy(width = size.width * progress.value),
                    )
                }
            }
            .semantics {
                role = Role.Button
                contentDescription = accessibilityLabel
                onClick(label = accessibilityLabel) {
                    if (enabled) onConfirm()
                    true
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    if (completed) return@awaitEachGesture
                    val job = scope.launch {
                        progress.snapTo(0f)
                        if (animationsEnabled) {
                            progress.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(
                                    durationMillis = Motion.HoldToDelete,
                                    easing = LinearEasing,
                                ),
                            )
                        } else {
                            // 关动画时仍要按住够久，不能让系统 0 时长把确认变成一次点击。
                            delay(Motion.HoldToDelete.toLong())
                            progress.snapTo(1f)
                        }
                        completed = true
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        delay(Motion.DeleteComplete.toLong())
                        onConfirm()
                        completed = false
                        progress.snapTo(0f)
                    }
                    holdJob = job
                    waitForUpOrCancellation()
                    if (!completed) {
                        job.cancel()
                        scope.launch {
                            if (animationsEnabled) {
                                progress.animateTo(0f, Motion.spec(Motion.Quick))
                            } else {
                                progress.snapTo(0f)
                            }
                        }
                    }
                }
            }
            .padding(horizontal = MaterialTheme.spacing.xxxl, vertical = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = if (completed) completedLabel else label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (completed) FontWeight.SemiBold else null,
            color = if (completed) doneColor else errorColor,
        )
    }
}

// --------------------------------------------------------- ignore sheet --

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleIgnoreSheet(
    schedule: Schedule,
    onDismiss: () -> Unit,
    onConfirm: (disableOnPc: Boolean) -> Unit,
) {
    var disableOnPc by remember(schedule.id) {
        mutableStateOf(schedule.isWindows && schedule.enabled)
    }
    HapiModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MaterialTheme.spacing.xxxl)
                .padding(bottom = MaterialTheme.spacing.section),
        ) {
            Text(
                stringResource(R.string.schedule_ignore_title, schedule.displayTitle()),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.schedule_ignore_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (schedule.isWindows && schedule.enabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { disableOnPc = !disableOnPc }
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    app.hapi.companion.ui.components.HapiCheckbox(checked = disableOnPc, onCheckedChange = { disableOnPc = it })
                    Text(
                        stringResource(R.string.schedule_ignore_disable_checkbox),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xl)) {
                HapiTextButton(
                    text = stringResource(R.string.schedule_cancel),
                    onClick = onDismiss,
                )
                Spacer(Modifier.weight(1f))
                HapiPrimaryButton(
                    text = stringResource(R.string.schedule_ignore_confirm),
                    onClick = { onConfirm(disableOnPc) },
                )
            }
        }
    }
}

@Composable
private fun BatchActionBar(
    batch: ScheduleBatchState,
    selected: List<Schedule>,
    onAction: (ScheduleBatchAction) -> Unit,
) {
    val barLabel = stringResource(R.string.schedule_batch_bar)
    app.hapi.companion.ui.components.PlainSurface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (batch.running) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = MaterialTheme.spacing.xxxl)
                    .semantics(mergeDescendants = true) {
                        liveRegion = LiveRegionMode.Polite
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(
                        R.string.schedule_batch_progress,
                        batch.done,
                        batch.total,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                batch.action?.let { action ->
                    Text(
                        batchActionLabel(action),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = MaterialTheme.spacing.md)
                    .focusGroup()
                    .semantics { contentDescription = barLabel },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ScheduleBatchAction.entries.forEach { action ->
                    HapiTextButton(
                        text = batchActionLabel(action),
                        onClick = { onAction(action) },
                        enabled = batchActionAvailable(action, selected),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun batchActionLabel(action: ScheduleBatchAction): String = stringResource(
    when (action) {
        ScheduleBatchAction.ENABLE -> R.string.schedule_cmd_enable
        ScheduleBatchAction.DISABLE -> R.string.schedule_cmd_disable
        ScheduleBatchAction.IGNORE -> R.string.schedule_action_ignore
        ScheduleBatchAction.RESTORE -> R.string.schedule_row_restore
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BatchIgnoreSheet(
    count: Int,
    showDisableOption: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (disableOnPc: Boolean) -> Unit,
) {
    var disableOnPc by remember(count) { mutableStateOf(showDisableOption) }
    HapiModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MaterialTheme.spacing.xxxl)
                .padding(bottom = MaterialTheme.spacing.section),
        ) {
            Text(
                stringResource(R.string.schedule_batch_ignore_title, count),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.schedule_batch_ignore_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (showDisableOption) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { disableOnPc = !disableOnPc }
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    app.hapi.companion.ui.components.HapiCheckbox(checked = disableOnPc, onCheckedChange = { disableOnPc = it })
                    Text(
                        stringResource(R.string.schedule_batch_ignore_disable),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xl)) {
                HapiTextButton(
                    text = stringResource(R.string.schedule_cancel),
                    onClick = onDismiss,
                )
                Spacer(Modifier.weight(1f))
                HapiPrimaryButton(
                    text = stringResource(R.string.schedule_ignore_confirm),
                    onClick = { onConfirm(disableOnPc) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StaleReviewSheet(
    items: List<StaleSuggestion>,
    selectedIds: Set<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
    onArchive: (disableOnPc: Boolean) -> Unit,
) {
    val selectedCount = items.count { it.schedule.id in selectedIds }
    HapiModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MaterialTheme.spacing.xxxl)
                .padding(bottom = MaterialTheme.spacing.section),
        ) {
            Text(
                stringResource(R.string.schedule_stale_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.schedule_stale_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                items.forEach { item ->
                    val checked = item.schedule.id in selectedIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = checked,
                                role = Role.Checkbox,
                                onValueChange = { onToggle(item.schedule.id) },
                            )
                            .heightIn(min = 56.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        app.hapi.companion.ui.components.HapiCheckbox(
                            checked = checked,
                            onCheckedChange = null,
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.schedule.displayTitle(),
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                staleReasonText(item),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HapiTextButton(
                    text = stringResource(R.string.schedule_cancel),
                    onClick = onDismiss,
                )
                Spacer(Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xl),
            ) {
                HapiSecondaryButton(
                    text = stringResource(R.string.schedule_stale_archive, selectedCount),
                    onClick = { onArchive(false) },
                    enabled = selectedCount > 0,
                    modifier = Modifier.weight(1f),
                )
                HapiPrimaryButton(
                    text = stringResource(R.string.schedule_stale_archive_disable, selectedCount),
                    onClick = { onArchive(true) },
                    enabled = selectedCount > 0,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun staleReasonText(item: StaleSuggestion): String = when (item.reason) {
    StaleReason.DISABLED -> stringResource(
        R.string.schedule_stale_reason_disabled,
        item.days,
    )
    StaleReason.UNRUN -> stringResource(
        R.string.schedule_stale_reason_unrun,
        item.days,
    )
}

@Composable
private fun StaleHintRow(count: Int, onClick: () -> Unit) {
    val label = stringResource(R.string.schedule_stale_hint, count)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.xxs)
            .clip(RoundedCornerShape(MaterialTheme.radii.block))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = MaterialTheme.spacing.xl)
            .semantics(mergeDescendants = true) { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

@Composable
private fun HiddenHintRow(count: Int, onClick: () -> Unit) {
    val label = stringResource(R.string.schedule_hidden_hint, count)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.xxs)
            .clip(RoundedCornerShape(MaterialTheme.radii.block))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = MaterialTheme.spacing.xl)
            .semantics(mergeDescendants = true) { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleRetimeSheet(
    schedule: Schedule,
    onDismiss: () -> Unit,
    onConfirm: (
        atTime: String?,
        weekdays: String?,
        monthDay: Int?,
        nextAt: Long?,
        intervalMs: Long?,
        logonDelayMs: Long?,
    ) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val now = System.currentTimeMillis()
    // 212：与新建表单共用 HapiTimePickerDialog / HapiWeekdayPicker / HapiMonthDayPicker。
    val seededTime = parsePickerTime(
        schedule.atTime ?: schedule.nextAt?.let { next ->
            val local = Instant.ofEpochMilli(next).atZone(zone).toLocalTime()
            formatPickerTime(local.hour, local.minute)
        },
    )
    var time by remember(schedule.id) {
        mutableStateOf(formatPickerTime(seededTime.hour, seededTime.minute))
    }
    var weekdays by remember(schedule.id) {
        mutableStateOf(schedule.weekdayList.toSet().ifEmpty { setOf(1) })
    }
    var monthDay by remember(schedule.id) {
        mutableStateOf(schedule.monthDay ?: 1)
    }
    var onceDate by remember(schedule.id) {
        mutableStateOf(
            schedule.nextAt
                ?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
                ?.takeIf { !it.isBefore(LocalDate.now(zone)) }
                ?: LocalDate.now(zone).plusDays(1),
        )
    }
    var intervalText by remember(schedule.id) {
        mutableStateOf(
            ((schedule.intervalMs?.takeIf { it > 0 } ?: 3_600_000L) / 60_000L)
                .coerceAtLeast(1L)
                .toString(),
        )
    }
    var logonDelayText by remember(schedule.id) {
        mutableStateOf(
            ((schedule.logonDelayMs ?: 0L) / 60_000L)
                .coerceIn(0L, 1440L)
                .toString(),
        )
    }
    var showErrors by remember { mutableStateOf(false) }
    var timePickerOpen by remember { mutableStateOf(false) }
    var datePickerOpen by remember { mutableStateOf(false) }
    val weekdaysMissing = schedule.kind == Schedule.KIND_WEEKLY && weekdays.isEmpty()
    val isOnce = schedule.kind == Schedule.KIND_ONCE
    val isInterval = schedule.kind == Schedule.KIND_INTERVAL
    val isLogon = schedule.kind == Schedule.KIND_LOGON
    val intervalMs = if (isInterval) intervalMinutesToMs(intervalText) else null
    val intervalMissing = isInterval && intervalMs == null
    val intervalInvalid = isInterval && showErrors && intervalMissing
    val logonDelayMs = if (isLogon) logonDelayMinutesToMs(logonDelayText) else null
    val logonMissing = isLogon && logonDelayMs == null
    val logonInvalid = isLogon && showErrors && logonMissing
    val pickerTime = parsePickerTime(time)
    val onceAt = if (isOnce) {
        LocalDateTime.of(onceDate, LocalTime.of(pickerTime.hour, pickerTime.minute))
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    } else {
        null
    }
    val onceMissing = isOnce && (onceAt == null || onceAt <= now)
    val oncePast = isOnce && showErrors && onceMissing

    if (timePickerOpen) {
        HapiTimePickerDialog(
            initialHour = pickerTime.hour,
            initialMinute = pickerTime.minute,
            title = stringResource(R.string.schedule_retime_time),
            onDismiss = { timePickerOpen = false },
            onConfirm = { hour, minute ->
                time = formatPickerTime(hour, minute)
                timePickerOpen = false
            },
            confirmLabel = stringResource(R.string.schedule_time_picker_confirm),
            cancelLabel = stringResource(R.string.schedule_cancel),
        )
    }

    if (datePickerOpen) {
        val todayEpochDay = LocalDate.now(zone).toEpochDay()
        // DatePicker 用 UTC 零点毫秒表示日期，换算时不能走本地时区。
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = onceDate.toEpochDay() * 86_400_000L,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    utcTimeMillis / 86_400_000L >= todayEpochDay
            },
        )
        DatePickerDialog(
            onDismissRequest = { datePickerOpen = false },
            confirmButton = {
                HapiTextButton(onClick = {
                    dateState.selectedDateMillis?.let { millis ->
                        onceDate = Instant.ofEpochMilli(millis)
                            .atZone(ZoneId.of("UTC"))
                            .toLocalDate()
                    }
                    datePickerOpen = false
                }) {
                    Text(stringResource(R.string.schedule_time_picker_confirm))
                }
            },
            dismissButton = {
                HapiTextButton(onClick = { datePickerOpen = false }) {
                    Text(stringResource(R.string.schedule_cancel))
                }
            },
        ) {
            DatePicker(state = dateState)
        }
    }

    HapiModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MaterialTheme.spacing.xxxl)
                .padding(bottom = MaterialTheme.spacing.section)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                stringResource(R.string.schedule_retime),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                schedule.displayTitle(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            if (isOnce) {
                ScheduleFormClickField(
                    label = stringResource(R.string.schedule_retime_date),
                    value = onceDate.format(
                        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM),
                    ),
                    onClick = { datePickerOpen = true },
                    isError = oncePast,
                )
                Spacer(Modifier.height(12.dp))
            }
            if (!isInterval && !isLogon) {
                ScheduleFormClickField(
                    label = stringResource(R.string.schedule_retime_time),
                    value = time,
                    onClick = { timePickerOpen = true },
                    isError = oncePast,
                    helper = stringResource(R.string.runtime_time_format_helper),
                )
                if (oncePast) {
                    Text(
                        stringResource(R.string.schedule_retime_once_past),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = MaterialTheme.spacing.xs, top = MaterialTheme.spacing.xs),
                    )
                }
            }
            if (isInterval) {
                OutlinedTextField(
                    value = intervalText,
                    onValueChange = { raw ->
                        intervalText = raw.filter { it.isDigit() }.take(9)
                    },
                    label = { Text(stringResource(R.string.schedule_retime_interval)) },
                    isError = intervalInvalid,
                    supportingText = {
                        Text(
                            stringResource(
                                if (intervalInvalid) R.string.schedule_retime_interval_error
                                else R.string.schedule_retime_interval_hint,
                            ),
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(MaterialTheme.radii.block),
                    colors = scheduleFormFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (isLogon) {
                OutlinedTextField(
                    value = logonDelayText,
                    onValueChange = { raw ->
                        logonDelayText = raw.filter { it.isDigit() }.take(4)
                    },
                    label = { Text(stringResource(R.string.schedule_retime_logon_delay)) },
                    isError = logonInvalid,
                    supportingText = {
                        Text(
                            stringResource(
                                if (logonInvalid) R.string.schedule_retime_logon_error
                                else R.string.schedule_retime_logon_hint,
                            ),
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(MaterialTheme.radii.block),
                    colors = scheduleFormFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (schedule.kind == Schedule.KIND_WEEKLY) {
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.schedule_form_weekdays),
                    style = MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.height(6.dp))
                HapiWeekdayPicker(
                    selected = weekdays,
                    onToggle = { day -> weekdays = weekdayToggled(weekdays, day) },
                )
                if (showErrors && weekdaysMissing) {
                    Text(
                        stringResource(R.string.schedule_form_weekdays_error),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            if (schedule.kind == Schedule.KIND_MONTHLY) {
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.schedule_form_month_day),
                    style = MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.height(6.dp))
                HapiMonthDayPicker(
                    selected = monthDay,
                    onSelect = { day -> monthDay = day },
                )
            }
            if (schedule.isWindows) {
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.schedule_retime_windows_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xl)) {
                HapiTextButton(
                    text = stringResource(R.string.schedule_cancel),
                    onClick = onDismiss,
                )
                Spacer(Modifier.weight(1f))
                HapiPrimaryButton(
                    text = stringResource(
                        if (schedule.isWindows) R.string.schedule_retime_send
                        else R.string.schedule_form_save,
                    ),
                    onClick = {
                        showErrors = true
                        if (weekdaysMissing || intervalMissing || onceMissing || logonMissing) {
                            return@HapiPrimaryButton
                        }
                        if (isOnce && (onceAt == null || onceAt <= System.currentTimeMillis())) {
                            return@HapiPrimaryButton
                        }
                        onConfirm(
                            if (isOnce || isInterval || isLogon) null else time,
                            if (schedule.kind == Schedule.KIND_WEEKLY) {
                                weekdays.sorted().joinToString(",")
                            } else {
                                null
                            },
                            if (schedule.kind == Schedule.KIND_MONTHLY) monthDay else null,
                            onceAt,
                            intervalMs,
                            logonDelayMs,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun ConversationCreateCard(
    sending: Boolean,
    onSendToButler: (String) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }

    ScheduleGlassSurface(
        shape = RoundedCornerShape(MaterialTheme.radii.bubble),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                stringResource(R.string.schedule_conversation_create),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.schedule_conversation_placeholder)) },
                minLines = 1,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.schedule_butler_create_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.weight(1f))
                HapiPrimaryButton(
                    text = stringResource(R.string.schedule_conversation_send),
                    onClick = {
                        if (text.isBlank()) return@HapiPrimaryButton
                        onSendToButler(text.trim())
                        text = ""
                    },
                    enabled = text.isNotBlank() && !sending,
                    loading = sending,
                )
            }
        }
    }
}

/**
 * Windows `LastTaskResult` 语义（2026-11-24 P1）：
 * 0 成功；267009(0x41301) 运行中；267011(0x41303) 未运行；
 * 267014(0x41306)/3221225786(0xC000013A) 已停止；其余失败并给短原因。
 */
private const val WIN_TASK_RUNNING = 267009L // 0x41301
private const val WIN_TASK_NEVER_RUN = 267011L // 0x41303
private const val WIN_TASK_STOPPED = 267014L // 0x41306
private const val WIN_TASK_TERMINATED = 3221225786L // 0xC000013A

private fun isWindowsTaskRunning(schedule: Schedule): Boolean =
    schedule.lastResult == WIN_TASK_RUNNING

private fun isWindowsStopped(schedule: Schedule): Boolean =
    schedule.lastResult == WIN_TASK_STOPPED || schedule.lastResult == WIN_TASK_TERMINATED

@Composable
private fun windowsFailureReason(result: Long, includeExitCode: Boolean = true): String =
    when (windowsFailureKind(result)) {
        WindowsFailureKind.FILE_IN_USE -> stringResource(R.string.schedule_fail_file_in_use)
        WindowsFailureKind.ACCESS_DENIED -> stringResource(R.string.runtime_schedule_fail_permission)
        WindowsFailureKind.TASK_REFUSED -> stringResource(R.string.runtime_schedule_fail_stopped)
        WindowsFailureKind.SCRIPT -> stringResource(R.string.schedule_fail_script)
        WindowsFailureKind.GENERIC -> if (includeExitCode) {
            stringResource(R.string.schedule_fail_exit_code, "0x%X".format(result))
        } else {
            stringResource(R.string.runtime_schedule_fail_generic)
        }
    }

@Composable
private fun windowsResultReason(result: Long): String = when (result) {
    0L -> stringResource(R.string.schedule_status_success)
    WIN_TASK_RUNNING -> stringResource(R.string.schedule_run_status_running)
    WIN_TASK_NEVER_RUN -> stringResource(R.string.schedule_row_never_run)
    WIN_TASK_STOPPED, WIN_TASK_TERMINATED -> stringResource(R.string.schedule_status_stopped)
    else -> windowsFailureReason(result, includeExitCode = false)
}

/** 运行中：有 lastRunAt 就从它起算「已 X 分钟」，否则只显示「运行中」。 */
@Composable
private fun windowsRunningText(schedule: Schedule, nowTick: Long, zone: ZoneId): String {
    val started = schedule.lastRunAt
        ?: return stringResource(R.string.schedule_run_status_running)
    val minutes = max(0L, (nowTick - started) / 60_000L).toInt()
    return stringResource(R.string.schedule_running_elapsed, minutes)
}

@Composable
private fun scheduleStatusText(
    schedule: Schedule,
    enabled: Boolean,
    serverNow: Long,
    nowTick: Long,
    runningSince: Long?,
    zone: ZoneId,
): String {
    val result = schedule.lastResult
    return when {
        runningSince != null -> stringResource(
            R.string.schedule_running_elapsed,
            max(0L, (nowTick - runningSince) / 60_000L).toInt(),
        )
        !enabled -> stringResource(
            if (schedule.isWindows) R.string.schedule_status_disabled_win
            else R.string.schedule_status_disabled,
        )
        isMissed(schedule, enabled, serverNow) -> stringResource(R.string.schedule_status_missed)
        result == null -> stringResource(R.string.schedule_status_not_run)
        result == 0L -> withLastRunTime(
            stringResource(R.string.schedule_status_success), schedule, zone,
        )
        result == WIN_TASK_RUNNING -> windowsRunningText(schedule, nowTick, zone)
        result == WIN_TASK_NEVER_RUN -> stringResource(R.string.schedule_status_not_run)
        result == WIN_TASK_STOPPED || result == WIN_TASK_TERMINATED -> withLastRunTime(
            stringResource(R.string.schedule_status_stopped), schedule, zone,
        )
        else -> withLastRunTime(
            stringResource(
                R.string.schedule_status_failed_reason,
                stringResource(R.string.schedule_status_failed),
                windowsFailureReason(result, includeExitCode = false),
            ),
            schedule,
            zone,
        )
    }
}

/** 「成功/失败」后面带上上次运行时刻（Windows 行也看得到时间）。 */
private fun withLastRunTime(status: String, schedule: Schedule, zone: ZoneId): String =
    schedule.lastRunAt?.let { "$status ${formatTime(it, zone)}" } ?: status

private fun isMissed(schedule: Schedule, enabled: Boolean, serverNow: Long): Boolean {
    val nextAt = schedule.nextAt ?: return false
    return enabled && serverNow - nextAt > Schedule.MISSED_GRACE_MS
}

/** 读屏里的「用途首句」：到第一个句末标点为止。 */
private fun firstSentence(text: String): String {
    val trimmed = text.trim()
    val index = trimmed.indexOfFirst { it in "。.!?！？\n" }
    return if (index > 0) trimmed.substring(0, index) else trimmed
}

/** 每行「用途」：只认 description / prompt 首行；脚本名只进详情技术信息。 */
private fun purposeText(schedule: Schedule): String? =
    schedule.description?.takeIf { it.isNotBlank() }
        ?: schedule.prompt
            ?.lineSequence()
            ?.firstOrNull { it.isNotBlank() }
            ?.trim()

/** 每行「产出什么」：今日新增 N · 最新 HH:mm，或暂无产出。 */
@Composable
private fun outputText(schedule: Schedule, zone: ZoneId): String {
    val count = schedule.lastOutputCount
    if (count == null || count <= 0) return stringResource(R.string.schedule_output_none)
    val latest = schedule.lastOutputAt?.let { formatTime(it, zone) } ?: "--:--"
    return stringResource(R.string.schedule_output_today, count, latest)
}

// --------------------------------------------------------------- states --

/**
 * 「例程管家」固定卡片（2026-11-24）：未设置显示创建入口；已设置点开聊天。
 * 在线 = 管家会话的 CLI 进程还活着。
 */
// --------------------------------------------------------------- detail --

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleDetailSheet(
    schedule: Schedule,
    /** S-34：从列表行打开时就地形变；深链/通知进入为 null，仍从底部滑入。 */
    originBounds: Rect?,
    actionsEnabled: Boolean = true,
    serverNow: Long,
    nowTick: Long,
    runningSince: Long?,
    runsState: ScheduleRunsState?,
    sessions: List<SessionSummary>,
    schedules: List<Schedule>,
    action: ScheduleActionState,
    notifyModeError: Boolean,
    commandPending: ScheduleCommand?,
    commandsState: ScheduleCommandsState?,
    fileTriggerState: FileTriggerUiState,
    onLoadFileTrigger: () -> Unit,
    onSaveFileTrigger: (FileTrigger) -> Unit,
    onDeleteFileTrigger: () -> Unit,
    eventTriggerState: EventTriggerUiState,
    onLoadEventTrigger: () -> Unit,
    onSaveEventTrigger: (EventTrigger) -> Unit,
    onDeleteEventTrigger: () -> Unit,
    onDismiss: () -> Unit,
    onRunNow: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onIgnore: () -> Unit,
    onRestore: () -> Unit,
    onOpenOutput: () -> Unit,
    onDiagnose: () -> Unit,
    onSaveAlias: (String) -> Unit,
    onOpenRoutineChat: () -> Unit,
    onOpenRunWindow: (String) -> Unit,
    onSetNotifyMode: (String) -> Unit,
    onRetime: () -> Unit,
    onFollowUp: () -> Unit,
    onShowMessage: (String) -> Unit = {},
) {
    val zone = ZoneId.systemDefault()
    val sheetState = rememberHapiSheetState(skipPartiallyExpanded = true)
    val runs = runsState?.runs.orEmpty()
    val targetTitle = schedule.targetSessionId?.let { id ->
        sessions.firstOrNull { it.id == id }?.let { session -> SessionListViewModel.sessionTitle(session) }
    }
    val autoWorkspace = routineWorkspaceForSchedule(schedule.id, sessions, schedule.targetSessionId)
    val autoWorkspaceTitle = autoWorkspace?.let { SessionListViewModel.sessionTitle(it) }
    val backgroundTasks = routineChildTasks(autoWorkspace, sessions)
    val upstreamTitle = schedule.afterScheduleId?.let { id ->
        schedules.firstOrNull { it.id == id }?.displayTitle()
    }
    val trigger = triggerText(schedule, zone, upstreamTitle)
    val failed = detailFailed(schedule, runsState)
    val reason = failureReasonText(schedule, runsState)
    val status = scheduleDetailStatus(schedule, runs, runningSince, serverNow)
    val windowSessionId = detailWindowSessionId(schedule, runs, sessions)
    val latestRun = runs.firstOrNull()
    val latestResult = routineResultForDisplay(runs)
    val failureText = latestRun?.error?.takeIf { it.isNotBlank() } ?: reason
    // 最新 run 失败/超时/运行中时禁止读取上一次成功留下的回复或结果。
    val replySessionId = if (scheduleResultCard(schedule) == ScheduleResultCard.AGENT &&
        !failed &&
        latestResult == null &&
        (latestRun == null || latestRun.status == ScheduleRun.STATUS_SUCCESS)
    ) {
        windowSessionId
    } else {
        null
    }
    // 运行结束时最新一条 run 会从 running 变成功/失败：带上这个键重新取回复，
    // 否则详情页在运行开始那一刻抓到的「还没有回复」会一直留着。
    val replyRefreshKey = latestRun?.let { "${it.id}:${it.status}:${it.finishedAt}" }
    val replyState = rememberAgentReply(replySessionId, replyRefreshKey, latestRun?.startedAt)
    val agentResultText = when {
        failed -> failureText
        latestResult != null -> latestResult.conclusion.takeIf { it.isNotBlank() }
        else -> (replyState as? AgentReplyState.Ready)?.text?.takeIf { it.isNotBlank() }
            ?: latestRun?.summary?.takeIf { it.isNotBlank() }
    }
    val scrollState = rememberScrollState()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var aliasDialogOpen by remember(schedule.id) { mutableStateOf(false) }
    var deleteHoldOpen by remember(schedule.id) { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var runsExpanded by rememberSaveable(schedule.id) { mutableStateOf(false) }
    val hasOutputPath = !schedule.outputPath.isNullOrBlank()

    HapiModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        originBounds = originBounds,
        opaque = true,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 固定头部：状态、下次时间、主操作首屏必须同时可见。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MaterialTheme.spacing.xxxl),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        schedule.displayTitle(),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() },
                    )
                    Spacer(Modifier.width(10.dp))
                    HapiStatusPill(
                        text = detailStatusLabel(status),
                        tone = detailStatusTone(status),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    detailNextLine(schedule, runs, serverNow, zone),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DetailPrimaryAction(
                        schedule = schedule,
                        runningSince = runningSince,
                        nowTick = nowTick,
                        pending = commandPending,
                        onRunNow = onRunNow,
                        onToggleEnabled = onToggleEnabled,
                        onRestore = onRestore,
                        actionsEnabled = actionsEnabled,
                        modifier = Modifier.weight(1f),
                    )
                    if (scheduleSupportsRetime(schedule)) {
                        HapiSecondaryButton(
                            text = stringResource(R.string.schedule_retime),
                            onClick = onRetime,
                            enabled = actionsEnabled,
                        )
                    }
                    val moreAnchor = rememberHapiMenuAnchor()
                    Box(moreAnchor.modifier) {
                        IconButton(
                            onClick = { menuOpen = true },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                Icons.Filled.MoreVert,
                                contentDescription = stringResource(R.string.schedule_action_more),
                            )
                        }
                        HapiDropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            anchor = moreAnchor.bounds,
                        ) {
                            HapiMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (schedule.enabled) R.string.schedule_run_pause
                                            else R.string.schedule_run_resume,
                                        ),
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    onToggleEnabled(!schedule.enabled)
                                },
                                enabled = actionsEnabled,
                            )
                            HapiMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (schedule.ignored) R.string.schedule_row_restore
                                            else R.string.schedule_action_ignore,
                                        ),
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    if (schedule.ignored) onRestore() else onIgnore()
                                },
                                enabled = actionsEnabled,
                            )
                            if (schedule.isManual) {
                                HapiMenuItem(
                                    text = { Text(stringResource(R.string.schedule_edit)) },
                                    onClick = {
                                        menuOpen = false
                                        onEdit()
                                    },
                                )
                                HapiMenuItem(
                                    text = { Text(stringResource(R.string.schedule_delete)) },
                                    onClick = {
                                        menuOpen = false
                                        deleteHoldOpen = true
                                    },
                                )
                            }
                        }
                    }
                }
                if (action is ScheduleActionState.Error && runningSince == null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.schedule_run_start_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.height(10.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(scrollState)
                    .padding(start = MaterialTheme.spacing.xxxl, end = MaterialTheme.spacing.xxxl, bottom = MaterialTheme.spacing.section),
            ) {
                DetailResultCard(
                    schedule = schedule,
                    runs = runs,
                    runsState = runsState,
                    serverNow = serverNow,
                    zone = zone,
                    failed = failed,
                    reason = failureText,
                    replyState = replyState,
                    windowSessionId = windowSessionId,
                    onOpenRunWindow = onOpenRunWindow,
                    onOpenOutput = onOpenOutput,
                    onFollowUp = onFollowUp,
                    onDiagnose = onDiagnose,
                    onRetry = onRunNow,
                    onCopyOutput = {
                        clipboard.setText(AnnotatedString(schedule.outputPath.orEmpty()))
                        onShowMessage(context.getString(R.string.schedule_result_copied))
                    },
                )

                Spacer(Modifier.height(18.dp))
                DetailRunsSection(
                    runsState = runsState,
                    zone = zone,
                    serverNow = serverNow,
                    expanded = runsExpanded,
                    onToggleExpanded = { runsExpanded = !runsExpanded },
                    suppressSummary = agentResultText,
                )

                Spacer(Modifier.height(10.dp))
                if (scheduleSupportsFileTrigger(schedule)) {
                    Spacer(Modifier.height(8.dp))
                    ScheduleFileTriggerCard(
                        schedule = schedule,
                        state = fileTriggerState,
                        onLoad = onLoadFileTrigger,
                        onSave = onSaveFileTrigger,
                        onDelete = onDeleteFileTrigger,
                    )
                }
                if (schedule.isAgentRoutine && autoWorkspace != null) {
                    Spacer(Modifier.height(10.dp))
                    ScheduleAutoWorkspaceCard(
                        workspaceTitle = autoWorkspaceTitle.orEmpty(),
                        children = backgroundTasks,
                        childCount = routineChildTaskCount(autoWorkspace, sessions),
                        onOpen = onOpenRunWindow,
                    )
                }
                ScheduleTechnicalInfo(
                    title = stringResource(R.string.schedule_settings_title),
                    itemCount = 0,
                ) {
                    DetailRow(stringResource(R.string.schedule_settings_trigger), trigger)
                    if (schedule.isAgentRoutine && autoWorkspace == null) {
                        DetailRow(
                            stringResource(R.string.schedule_settings_run_window),
                            targetTitle ?: stringResource(R.string.schedule_settings_run_window_auto),
                        )
                    }
                    if (hasOutputPath) {
                        DetailRow(
                            stringResource(R.string.schedule_settings_output_dir),
                            schedule.outputPath.orEmpty(),
                        )
                        HapiTextButton(
                            text = stringResource(R.string.schedule_open_dir),
                            onClick = onOpenOutput,
                        )
                    }
                    Text(
                        stringResource(R.string.schedule_notify_mode),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    NOTIFY_MODES.chunked(2).forEach { rowModes ->
                        Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md)) {
                            rowModes.forEach { option ->
                                app.hapi.companion.ui.components.HapiFilterChip(
                                    selected = schedule.notifyModeOrDefault() == option,
                                    onClick = { onSetNotifyMode(option) },
                                    label = { Text(notifyModeLabel(option)) },
                                )
                            }
                        }
                    }
                    if (notifyModeError) {
                        Text(
                            stringResource(R.string.schedule_notify_failed_friendly),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (!schedule.isAgentRoutine && schedule.remindBeforeMin > 0) {
                        DetailRow(
                            stringResource(R.string.schedule_settings_remind),
                            stringResource(R.string.schedule_remind_minutes, schedule.remindBeforeMin),
                        )
                    }
                    schedule.validUntil?.let {
                        DetailRow(
                            stringResource(R.string.schedule_settings_valid_until),
                            formatNextRun(serverNow, it, zone),
                        )
                    }
                    DetailRow(
                        stringResource(R.string.schedule_settings_alias),
                        schedule.alias?.takeIf { it.isNotBlank() } ?: "—",
                    )
                    HapiTextButton(
                        text = stringResource(R.string.schedule_alias_edit),
                        onClick = { aliasDialogOpen = true },
                    )
                    schedule.description?.takeIf { it.isNotBlank() }?.let {
                        DetailRow(
                            stringResource(R.string.schedule_settings_purpose),
                            it,
                            maxLines = 4,
                        )
                    }
                    HapiTextButton(
                        text = stringResource(R.string.schedule_edit_via_chat),
                        onClick = onOpenRoutineChat,
                    )
                }

                val latestCommand = commandsState?.commands?.firstOrNull()
                val technicalCount = listOfNotNull(
                    schedule.title.takeIf { schedule.showsTechnicalName() },
                    schedule.prompt?.takeIf { it.isNotBlank() },
                    schedule.action?.takeIf { it.isNotBlank() },
                    schedule.workspace?.takeIf { it.isNotBlank() },
                    schedule.lastResult,
                    latestCommand,
                ).size
                if (technicalCount > 0 || schedule.isWindows) {
                    ScheduleTechnicalInfo(
                        title = stringResource(R.string.schedule_detail_technical_section),
                        itemCount = technicalCount,
                    ) {
                        if (schedule.showsTechnicalName()) {
                            DetailRow(stringResource(R.string.schedule_technical_name), schedule.title)
                        }
                        schedule.prompt?.takeIf { it.isNotBlank() }?.let {
                            DetailRow(
                                stringResource(R.string.schedule_technical_prompt),
                                it,
                                maxLines = 6,
                            )
                        }
                        schedule.action?.takeIf { it.isNotBlank() }?.let {
                            DetailRow(
                                stringResource(R.string.schedule_technical_action),
                                it,
                                maxLines = 4,
                            )
                        }
                        schedule.workspace?.takeIf { it.isNotBlank() }?.let {
                            DetailRow(stringResource(R.string.schedule_technical_workspace), it)
                        }
                        schedule.lastResult?.let {
                            DetailRow(
                                stringResource(R.string.runtime_technical_exit),
                                stringResource(
                                    R.string.runtime_technical_exit_value,
                                    windowsResultReason(it),
                                    "0x%X".format(it),
                                ),
                            )
                        }
                        latestCommand?.let { command ->
                            val time = (command.finishedAt ?: command.createdAt)?.let {
                                relativeDateTimeLabel(it, serverNow, zone)
                            }.orEmpty()
                            DetailRow(
                                stringResource(R.string.schedule_cmd_recent),
                                listOf(
                                    commandActionLabel(command.action),
                                    commandStatusLabel(command.status),
                                    time,
                                ).filter { it.isNotBlank() }.joinToString(" · "),
                                maxLines = 2,
                            )
                        }
                        if (schedule.isWindows) {
                            Text(
                                stringResource(R.string.schedule_technical_on_pc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (deleteHoldOpen) {
        HapiAlertDialog(
            onDismissRequest = { deleteHoldOpen = false },
            title = { Text(stringResource(R.string.schedule_delete)) },
            text = {
                HoldToConfirmDeleteRow(
                    label = stringResource(R.string.schedule_hold_delete),
                    completedLabel = stringResource(R.string.schedule_deleted),
                    onConfirm = {
                        deleteHoldOpen = false
                        onDelete()
                    },
                    accessibilityLabel = stringResource(R.string.schedule_delete),
                )
            },
            confirmButton = {
                HapiTextButton(onClick = { deleteHoldOpen = false }) {
                    Text(stringResource(R.string.schedule_cancel))
                }
            },
        )
    }

    if (aliasDialogOpen) {
        var aliasText by remember(schedule.id) { mutableStateOf(schedule.alias.orEmpty()) }
        HapiModalBottomSheet(onDismissRequest = { aliasDialogOpen = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.xl),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xl),
            ) {
                Text(
                    stringResource(R.string.schedule_alias_dialog_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                OutlinedTextField(
                    value = aliasText,
                    onValueChange = { aliasText = it },
                    label = { Text(stringResource(R.string.schedule_alias_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                ) {
                    HapiTextButton(
                        text = stringResource(R.string.schedule_cancel),
                        onClick = { aliasDialogOpen = false },
                        modifier = Modifier.weight(1f),
                    )
                    HapiPrimaryButton(
                        text = stringResource(R.string.schedule_form_save),
                        onClick = {
                            aliasDialogOpen = false
                            onSaveAlias(aliasText)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/** 详情头部主操作：隐藏→恢复、停用→启用、运行中→只读，其余给「马上跑一次」。 */
@Composable
private fun DetailPrimaryAction(
    schedule: Schedule,
    runningSince: Long?,
    nowTick: Long,
    pending: ScheduleCommand?,
    onRunNow: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onRestore: () -> Unit,
    actionsEnabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    when (scheduleRowState(schedule, runningSince)) {
        ScheduleRowState.IGNORED -> HapiPrimaryButton(
            text = stringResource(R.string.schedule_row_restore),
            onClick = onRestore,
            enabled = actionsEnabled,
            modifier = modifier,
        )

        ScheduleRowState.DISABLED -> HapiPrimaryButton(
            text = stringResource(R.string.schedule_cmd_enable),
            onClick = { onToggleEnabled(true) },
            enabled = actionsEnabled,
            modifier = modifier,
        )

        ScheduleRowState.RUNNING -> HapiPrimaryButton(
            text = if (runningSince != null) {
                stringResource(
                    R.string.schedule_running_elapsed,
                    max(0L, (nowTick - runningSince) / 60_000L).toInt(),
                )
            } else {
                stringResource(R.string.schedule_run_status_running)
            },
            onClick = {},
            enabled = false,
            loading = true,
            modifier = modifier,
        )

        else -> if (schedule.isWindows && schedule.runAllowed == false) {
            // 电脑端没放行：不提供运行按钮，改时间与更多照常。
        } else {
            HapiPrimaryButton(
                text = stringResource(R.string.schedule_run_now),
                onClick = onRunNow,
                enabled = actionsEnabled && pending == null,
                loading = pending != null,
                modifier = modifier,
            )
        }
    }
}

/** 最近结果卡片：只保留一个主结果区，Agent/产出/提醒三选一。 */
@Composable
private fun DetailResultCard(
    schedule: Schedule,
    runs: List<ScheduleRun>,
    runsState: ScheduleRunsState?,
    serverNow: Long,
    zone: ZoneId,
    failed: Boolean,
    reason: String?,
    replyState: AgentReplyState,
    windowSessionId: String?,
    onOpenRunWindow: (String) -> Unit,
    onOpenOutput: () -> Unit,
    onFollowUp: () -> Unit,
    onDiagnose: () -> Unit,
    onRetry: () -> Unit,
    onCopyOutput: () -> Unit,
) {
    val card = scheduleResultCard(schedule)
    val latestResult = routineResultForDisplay(runs)
    val hasOutputPath = !schedule.outputPath.isNullOrBlank()
    val hasFollowUp = schedule.followUp?.hasAny == true
    val showAgentBinding = windowSessionId != null || card != ScheduleResultCard.REMINDER
    val uriHandler = LocalUriHandler.current
    val openUrl: (String?) -> Unit = { url ->
        if (!url.isNullOrBlank()) {
            runCatching { uriHandler.openUri(url) }
        }
    }
    PlainSurface(
        color = scheduleCardSurface(),
        border = hapiCardBorder(),
        shape = RoundedCornerShape(MaterialTheme.radii.bubble),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                stringResource(R.string.schedule_result_title),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(8.dp))
            if (failed) {
                FailureResultBody(
                    reason = reason,
                    onRetry = onRetry,
                    onDiagnose = onDiagnose,
                )
            } else {
                when (card) {
                    ScheduleResultCard.AGENT -> if (latestResult != null) {
                        RoutineResultBody(
                            result = latestResult,
                            serverNow = serverNow,
                            zone = zone,
                        )
                    } else {
                        AgentResultBody(
                            runs = runs,
                            runsState = runsState,
                            serverNow = serverNow,
                            zone = zone,
                            replyState = replyState,
                        )
                    }

                    ScheduleResultCard.OUTPUT -> OutputResultBody(
                        schedule = schedule,
                        serverNow = serverNow,
                        zone = zone,
                        onCopyOutput = onCopyOutput,
                    )

                    ScheduleResultCard.REMINDER -> Text(
                        stringResource(R.string.schedule_result_reminder),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (showAgentBinding && !failed) {
                Spacer(Modifier.height(12.dp))
                if (windowSessionId != null) {
                    HapiPrimaryButton(
                        text = stringResource(R.string.schedule_open_agent),
                        onClick = { onOpenRunWindow(windowSessionId) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        stringResource(R.string.schedule_no_agent_bound),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            val hasReportLink = latestResult?.links?.report?.isNotBlank() == true
            if (!failed && hasReportLink) {
                Spacer(Modifier.height(8.dp))
                HapiSecondaryButton(
                    text = stringResource(R.string.schedule_routine_view_report),
                    onClick = { openUrl(latestResult?.links?.report) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (!failed && !hasReportLink && hasOutputPath) {
                Spacer(Modifier.height(8.dp))
                HapiSecondaryButton(
                    text = stringResource(R.string.schedule_action_output),
                    onClick = onOpenOutput,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (!failed && latestResult?.links?.source?.isNotBlank() == true) {
                Spacer(Modifier.height(4.dp))
                HapiTextButton(
                    text = stringResource(R.string.schedule_routine_github),
                    onClick = { openUrl(latestResult.links.source) },
                )
            }
            if (!failed && latestResult == null && hasFollowUp) {
                Spacer(Modifier.height(4.dp))
                HapiTextButton(
                    text = stringResource(R.string.schedule_result_ask_assistant),
                    onClick = onFollowUp,
                )
            }
        }
    }
}

/**
 * 失败态只读取本次 run 的错误，不回显上一次成功的结果/回复。
 * 重试与诊断放在结果卡内，顶部主操作仍保留。
 */
@Composable
private fun FailureResultBody(
    reason: String?,
    onRetry: () -> Unit,
    onDiagnose: () -> Unit,
) {
    Text(
        reason?.takeIf { it.isNotBlank() } ?: stringResource(R.string.schedule_status_failed),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
    )
    Spacer(Modifier.height(10.dp))
    HapiPrimaryButton(
        text = stringResource(R.string.schedule_retry),
        onClick = onRetry,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(6.dp))
    HapiSecondaryButton(
        text = stringResource(R.string.schedule_result_diagnose),
        onClick = onDiagnose,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun RoutineResultBody(
    result: RoutineResult,
    serverNow: Long,
    zone: ZoneId,
) {
    var showAllReasons by remember(result) { mutableStateOf(false) }
    val generatedAt = routineGeneratedAtMillis(result.generatedAt)
        ?.let { relativeDateTimeLabel(it, serverNow, zone) }
        ?: result.generatedAt
    Row(verticalAlignment = Alignment.Top) {
        Text(
            text = result.title.takeIf { it.isNotBlank() } ?: stringResource(R.string.schedule_result_title),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        RoutineResultStatusPill(result.status)
    }
    Spacer(Modifier.height(2.dp))
    Text(
        generatedAt,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(6.dp))
    Text(
        result.conclusion,
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(10.dp))
    RoutineChangeLine(result.change)
    if (result.reasons.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.schedule_routine_reasons),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val visible = if (showAllReasons) result.reasons else result.reasons.take(2)
        visible.forEach { reason ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        reason.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        reason.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                ScheduleMicroTag(routineTierLabel(reason.tier))
            }
        }
        if (result.reasons.size > 2) {
            HapiTextButton(
                text = stringResource(
                    if (showAllReasons) R.string.schedule_routine_reasons_less
                    else R.string.schedule_routine_reasons_more,
                ),
                onClick = { showAllReasons = !showAllReasons },
            )
        }
    }
    if (result.next.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.schedule_routine_next),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        result.next.take(3).forEach { line ->
            Text(
                "· $line",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun RoutineChangeLine(change: RoutineResultChange) {
    val summary = change.summary.takeIf { it.isNotBlank() }
    if (!change.changed) {
        Text(
            listOfNotNull(stringResource(R.string.schedule_routine_unchanged), summary)
                .joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        return
    }
    val range = buildString {
        if (!change.from.isNullOrBlank()) append(change.from)
        if (!change.from.isNullOrBlank() && !change.to.isNullOrBlank()) append(" → ")
        if (!change.to.isNullOrBlank()) append(change.to)
        change.unit?.takeIf { it.isNotBlank() }?.let { append(" ").append(it) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.schedule_routine_changed),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (range.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                range,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
    summary?.let {
        Text(
            it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun RoutineResultStatusPill(status: RoutineResultStatus) {
    val text = when (status) {
        RoutineResultStatus.CHANGED -> stringResource(R.string.schedule_routine_changed)
        RoutineResultStatus.UNCHANGED -> stringResource(R.string.schedule_routine_unchanged)
        RoutineResultStatus.FAILED -> stringResource(R.string.schedule_status_failed)
    }
    val tone = when (status) {
        RoutineResultStatus.CHANGED -> HapiTone.Attention
        RoutineResultStatus.UNCHANGED -> HapiTone.Neutral
        RoutineResultStatus.FAILED -> HapiTone.Failure
    }
    HapiStatusPill(text = text, tone = tone)
}

@Composable
private fun routineTierLabel(tier: RoutineResultTier): String = stringResource(
    when (tier) {
        RoutineResultTier.OFFICIAL -> R.string.schedule_routine_tier_official
        RoutineResultTier.MODEL -> R.string.schedule_routine_tier_model
        RoutineResultTier.MEDIA -> R.string.schedule_routine_tier_media
        RoutineResultTier.UNKNOWN -> R.string.schedule_routine_tier_unknown
    },
)

@Composable
private fun AgentResultBody(
    runs: List<ScheduleRun>,
    runsState: ScheduleRunsState?,
    serverNow: Long,
    zone: ZoneId,
    replyState: AgentReplyState,
) {
    val latest = runs.firstOrNull()
    val reply = (replyState as? AgentReplyState.Ready)?.text?.takeIf { it.isNotBlank() }
    val summary = latest?.summary?.takeIf { it.isNotBlank() }
    val body = reply ?: summary
    latest?.let { run ->
        Text(
            relativeDateTimeLabel(run.startedAt, serverNow, zone) + " · " + runStatusLabel(run.status),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
    }
    when {
        body != null -> Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
        )

        replyState == AgentReplyState.Loading || runsState?.loading == true -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.schedule_result_reply_loading),
                style = MaterialTheme.typography.bodySmall,
            )
        }

        latest != null -> Text(
            stringResource(R.string.schedule_result_reply_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        else -> Text(
            stringResource(R.string.schedule_result_last_run_none),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun OutputResultBody(
    schedule: Schedule,
    serverNow: Long,
    zone: ZoneId,
    onCopyOutput: () -> Unit,
) {
    val count = schedule.lastOutputCount
    val latestAt = schedule.lastOutputAt
    val outputs = recentOutputDisplays(
        followUp = schedule.followUp,
        timeText = { at ->
            if (at > 0) relativeDateTimeLabel(at, serverNow, zone) else "—"
        },
    )
    if (count != null && count > 0) {
        Text(
            stringResource(
                R.string.schedule_output_today,
                count,
                latestAt?.let { formatTime(it, zone) } ?: "--:--",
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
    } else if (outputs.isEmpty()) {
        Text(
            stringResource(R.string.schedule_output_none),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    if (outputs.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.schedule_result_recent_files),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        outputs.forEach { output ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    output.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${output.timeText} · ${output.sizeText}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    schedule.followUp?.let { follow ->
        if (follow.hasReview) {
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(
                    R.string.schedule_followup_review,
                    follow.reviewBatches,
                    follow.reviewItems,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (follow.hasFill) {
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.schedule_followup_fill, follow.fillPending),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (!schedule.outputPath.isNullOrBlank()) {
        Spacer(Modifier.height(8.dp))
        HapiTextButton(
            text = stringResource(R.string.schedule_result_copy_dir),
            onClick = onCopyOutput,
        )
    }
}

/** 详情页「文件变化触发」卡片：只给 Agent 任务，读取/保存/删除都走 Hub 新契约。 */
@Composable
private fun ScheduleFileTriggerCard(
    schedule: Schedule,
    state: FileTriggerUiState,
    onLoad: () -> Unit,
    onSave: (FileTrigger) -> Unit,
    onDelete: () -> Unit,
) {
    val current = state.takeIf { it.scheduleId == schedule.id }
    LaunchedEffect(schedule.id) { onLoad() }
    val loaded = current?.trigger
    var path by remember(schedule.id, loaded) { mutableStateOf(loaded?.path.orEmpty()) }
    var pattern by remember(schedule.id, loaded) {
        mutableStateOf(loaded?.pattern ?: "*")
    }
    var events by remember(schedule.id, loaded) {
        mutableStateOf(
            loaded?.events?.toSet()?.takeIf { it.isNotEmpty() }
                ?: setOf(FileTrigger.EVENT_CREATED, FileTrigger.EVENT_MODIFIED),
        )
    }
    var debounceText by remember(schedule.id, loaded) {
        mutableStateOf(
            (((loaded?.debounceMs ?: 5_000) / 1_000).coerceIn(1, 60)).toString(),
        )
    }
    var enabled by remember(schedule.id, loaded) { mutableStateOf(loaded?.enabled ?: true) }
    var expanded by remember(schedule.id) { mutableStateOf(false) }
    var showErrors by remember(schedule.id) { mutableStateOf(false) }
    val errors = fileTriggerFormErrors(path, pattern, events, debounceText)
    val loading = current?.loading ?: true
    val saving = current?.saving == true
    val requestError = when (current?.error) {
        FileTriggerError.LOAD -> stringResource(R.string.schedule_file_trigger_load_failed)
        FileTriggerError.SAVE -> stringResource(R.string.schedule_file_trigger_save_failed)
        FileTriggerError.DELETE -> stringResource(R.string.schedule_file_trigger_delete_failed)
        null -> null
    }
    val expandLabel = stringResource(R.string.schedule_event_trigger_expand)
    val collapseLabel = stringResource(R.string.schedule_event_trigger_collapse)

    PlainSurface(
        color = scheduleCardSurface(),
        border = hapiCardBorder(),
        shape = RoundedCornerShape(MaterialTheme.radii.bubble),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(MaterialTheme.spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics {
                        stateDescription = if (expanded) collapseLabel else expandLabel
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.schedule_file_trigger_advanced_title),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (!expanded && loaded != null) {
                        Text(
                            loaded.path,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (!expanded) {
                        Text(
                            stringResource(R.string.schedule_file_trigger_title),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) {
                        Icons.Filled.KeyboardArrowUp
                    } else {
                        Icons.Filled.KeyboardArrowDown
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded) {
            Text(
                stringResource(R.string.schedule_file_trigger_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                stringResource(R.string.schedule_file_trigger_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (loading) {
                InlineLoading(
                    loading = true,
                    label = stringResource(R.string.schedule_file_trigger_loading),
                )
            } else {
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = { Text(stringResource(R.string.schedule_file_trigger_path)) },
                    isError = showErrors && errors.path,
                    supportingText = if (showErrors && errors.path) {
                        { Text(stringResource(R.string.schedule_file_trigger_path_required)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(MaterialTheme.radii.block),
                    colors = scheduleFormFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it },
                    label = { Text(stringResource(R.string.schedule_file_trigger_pattern)) },
                    isError = showErrors && errors.pattern,
                    supportingText = if (showErrors && errors.pattern) {
                        { Text(stringResource(R.string.schedule_file_trigger_pattern_required)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(MaterialTheme.radii.block),
                    colors = scheduleFormFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.schedule_file_trigger_events),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                ) {
                    FileTrigger.EVENT_VALUES.forEach { event ->
                        app.hapi.companion.ui.components.HapiFilterChip(
                            selected = event in events,
                            onClick = {
                                events = if (event in events) events - event else events + event
                            },
                            label = { Text(fileTriggerEventLabel(event)) },
                        )
                    }
                }
                if (showErrors && errors.events) {
                    Text(
                        stringResource(R.string.schedule_file_trigger_events_required),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedTextField(
                    value = debounceText,
                    onValueChange = { raw ->
                        debounceText = raw.filter { it.isDigit() }.take(2)
                    },
                    label = { Text(stringResource(R.string.schedule_file_trigger_debounce)) },
                    isError = showErrors && errors.debounce,
                    supportingText = {
                        Text(
                            stringResource(
                                if (showErrors && errors.debounce) {
                                    R.string.schedule_file_trigger_debounce_invalid
                                } else {
                                    R.string.schedule_file_trigger_debounce_hint
                                },
                            ),
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(MaterialTheme.radii.block),
                    colors = scheduleFormFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                val enabledLabel = stringResource(R.string.schedule_file_trigger_enabled)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = enabled,
                            role = Role.Switch,
                            onValueChange = { enabled = it },
                        )
                        .clearAndSetSemantics {
                            contentDescription = enabledLabel
                            role = Role.Switch
                            toggleableState = if (enabled) ToggleableState.On else ToggleableState.Off
                            onClick {
                                enabled = !enabled
                                true
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        enabledLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    HapiSwitch(
                        checked = enabled,
                        onCheckedChange = null,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
                requestError?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HapiPrimaryButton(
                        text = stringResource(R.string.schedule_file_trigger_save),
                        enabled = !saving,
                        onClick = {
                            showErrors = true
                            buildFileTrigger(path, pattern, events, debounceText, enabled)
                                ?.let(onSave)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    if (loaded != null) {
                        HapiTextButton(
                            text = stringResource(R.string.schedule_file_trigger_delete),
                            enabled = !saving,
                            onClick = onDelete,
                        )
                    }
                }
                if (current?.error == FileTriggerError.LOAD) {
                    HapiTextButton(
                        text = stringResource(R.string.schedule_file_trigger_retry),
                        onClick = onLoad,
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun fileTriggerEventLabel(event: String): String = when (event) {
    FileTrigger.EVENT_CREATED -> stringResource(R.string.schedule_file_trigger_event_created)
    FileTrigger.EVENT_MODIFIED -> stringResource(R.string.schedule_file_trigger_event_modified)
    FileTrigger.EVENT_DELETED -> stringResource(R.string.schedule_file_trigger_event_deleted)
    else -> event
}

/** 详情页「事件日志触发」卡片：Windows 事件日志匹配时触发 Agent 任务。 */
@Composable
private fun ScheduleEventTriggerCard(
    schedule: Schedule,
    state: EventTriggerUiState,
    onLoad: () -> Unit,
    onSave: (EventTrigger) -> Unit,
    onDelete: () -> Unit,
) {
    val current = state.takeIf { it.scheduleId == schedule.id }
    LaunchedEffect(schedule.id) { onLoad() }
    val loaded = current?.trigger
    var logName by remember(schedule.id, loaded) {
        mutableStateOf(loaded?.logName ?: "Application")
    }
    var provider by remember(schedule.id, loaded) {
        mutableStateOf(loaded?.provider.orEmpty())
    }
    var eventIdText by remember(schedule.id, loaded) {
        mutableStateOf(loaded?.eventId?.toString().orEmpty())
    }
    var level by remember(schedule.id, loaded) {
        mutableStateOf(loaded?.level?.takeIf { it in EventTrigger.LEVEL_VALUES })
    }
    var cooldownText by remember(schedule.id, loaded) {
        mutableStateOf(
            (((loaded?.cooldownMs ?: 60_000) / 1_000).coerceIn(1, 3_600)).toString(),
        )
    }
    var enabled by remember(schedule.id, loaded) { mutableStateOf(loaded?.enabled ?: true) }
    var expanded by remember(schedule.id) { mutableStateOf(false) }
    var showErrors by remember(schedule.id) { mutableStateOf(false) }
    val errors = eventTriggerFormErrors(logName, eventIdText, cooldownText)
    val loading = current?.loading ?: true
    val saving = current?.saving == true
    val requestError = when (current?.error) {
        EventTriggerError.LOAD -> stringResource(R.string.schedule_event_trigger_load_failed)
        EventTriggerError.SAVE -> stringResource(R.string.schedule_event_trigger_save_failed)
        EventTriggerError.DELETE -> stringResource(R.string.schedule_event_trigger_delete_failed)
        null -> null
    }
    val expandLabel = stringResource(R.string.schedule_event_trigger_expand)
    val collapseLabel = stringResource(R.string.schedule_event_trigger_collapse)

    PlainSurface(
        color = scheduleCardSurface(),
        border = hapiCardBorder(),
        shape = RoundedCornerShape(MaterialTheme.radii.bubble),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(MaterialTheme.spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics {
                        stateDescription = if (expanded) collapseLabel else expandLabel
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.schedule_event_trigger_advanced_title),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        stringResource(R.string.schedule_event_trigger_advanced_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!expanded) {
                        loaded?.let {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                eventTriggerSummary(it),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        requestError?.let {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                it,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                Icon(
                    imageVector = if (expanded) {
                        Icons.Filled.KeyboardArrowUp
                    } else {
                        Icons.Filled.KeyboardArrowDown
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded) {
                Text(
                    stringResource(R.string.schedule_event_trigger_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                if (loading) {
                    InlineLoading(
                        loading = true,
                        label = stringResource(R.string.schedule_event_trigger_loading),
                    )
                } else {
                OutlinedTextField(
                    value = logName,
                    onValueChange = { logName = it },
                    label = { Text(stringResource(R.string.schedule_event_trigger_log_name)) },
                    isError = showErrors && errors.logName,
                    supportingText = if (showErrors && errors.logName) {
                        { Text(stringResource(R.string.schedule_event_trigger_log_name_required)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(MaterialTheme.radii.block),
                    colors = scheduleFormFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = provider,
                    onValueChange = { provider = it },
                    label = { Text(stringResource(R.string.schedule_event_trigger_provider)) },
                    supportingText = {
                        Text(stringResource(R.string.schedule_event_trigger_provider_hint))
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(MaterialTheme.radii.block),
                    colors = scheduleFormFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = eventIdText,
                    onValueChange = { raw ->
                        eventIdText = raw.filter { it.isDigit() }.take(5)
                    },
                    label = { Text(stringResource(R.string.schedule_event_trigger_event_id)) },
                    isError = showErrors && errors.eventId,
                    supportingText = {
                        Text(
                            stringResource(
                                if (showErrors && errors.eventId) {
                                    R.string.schedule_event_trigger_event_id_invalid
                                } else {
                                    R.string.schedule_event_trigger_event_id_hint
                                },
                            ),
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(MaterialTheme.radii.block),
                    colors = scheduleFormFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.schedule_event_trigger_level),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                ) {
                    EventTrigger.LEVEL_VALUES.forEach { value ->
                        app.hapi.companion.ui.components.HapiFilterChip(
                            selected = level == value,
                            onClick = { level = if (level == value) null else value },
                            label = { Text(eventTriggerLevelLabel(value)) },
                        )
                    }
                }
                OutlinedTextField(
                    value = cooldownText,
                    onValueChange = { raw ->
                        cooldownText = raw.filter { it.isDigit() }.take(4)
                    },
                    label = { Text(stringResource(R.string.schedule_event_trigger_cooldown)) },
                    isError = showErrors && errors.cooldown,
                    supportingText = {
                        Text(
                            stringResource(
                                if (showErrors && errors.cooldown) {
                                    R.string.schedule_event_trigger_cooldown_invalid
                                } else {
                                    R.string.schedule_event_trigger_cooldown_hint
                                },
                            ),
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(MaterialTheme.radii.block),
                    colors = scheduleFormFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                val enabledLabel = stringResource(R.string.schedule_event_trigger_enabled)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = enabled,
                            role = Role.Switch,
                            onValueChange = { enabled = it },
                        )
                        .clearAndSetSemantics {
                            contentDescription = enabledLabel
                            role = Role.Switch
                            toggleableState = if (enabled) ToggleableState.On else ToggleableState.Off
                            onClick {
                                enabled = !enabled
                                true
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        enabledLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    HapiSwitch(
                        checked = enabled,
                        onCheckedChange = null,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
                requestError?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HapiPrimaryButton(
                        text = stringResource(R.string.schedule_event_trigger_save),
                        enabled = !saving,
                        onClick = {
                            showErrors = true
                            buildEventTrigger(
                                logName = logName,
                                provider = provider,
                                eventIdText = eventIdText,
                                level = level,
                                cooldownSecondsText = cooldownText,
                                enabled = enabled,
                            )?.let(onSave)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    if (loaded != null) {
                        HapiTextButton(
                            text = stringResource(R.string.schedule_event_trigger_delete),
                            enabled = !saving,
                            onClick = onDelete,
                        )
                    }
                }
                if (current?.error == EventTriggerError.LOAD) {
                    HapiTextButton(
                        text = stringResource(R.string.schedule_event_trigger_retry),
                        onClick = onLoad,
                    )
                }
                }
            }
        }
    }
}

@Composable
private fun eventTriggerSummary(trigger: EventTrigger): String {
    val parts = buildList {
        add(trigger.logName)
        trigger.eventId?.let {
            add(stringResource(R.string.schedule_event_trigger_summary_event, it))
        }
        trigger.level?.let { add(eventTriggerLevelLabel(it)) }
    }
    return parts.joinToString(" · ")
}

@Composable
private fun eventTriggerLevelLabel(level: String): String = when (level) {
    EventTrigger.LEVEL_CRITICAL -> stringResource(R.string.schedule_event_trigger_level_critical)
    EventTrigger.LEVEL_ERROR -> stringResource(R.string.schedule_event_trigger_level_error)
    EventTrigger.LEVEL_WARNING -> stringResource(R.string.schedule_event_trigger_level_warning)
    EventTrigger.LEVEL_INFORMATION -> stringResource(R.string.schedule_event_trigger_level_information)
    EventTrigger.LEVEL_VERBOSE -> stringResource(R.string.schedule_event_trigger_level_verbose)
    else -> level
}

/** 最近运行：默认只露最新一行，展开看完整历史（VM 最多缓存 10 条）。 */
@Composable
private fun DetailRunsSection(
    runsState: ScheduleRunsState?,
    zone: ZoneId,
    serverNow: Long,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    suppressSummary: String? = null,
) {
    val runs = runsState?.runs.orEmpty()
    Text(
        stringResource(R.string.schedule_runs_recent),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.semantics { heading() },
    )
    Spacer(Modifier.height(4.dp))
    when {
        runsState?.loading == true && runs.isEmpty() -> Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.schedule_history_loading))
        }

        runs.isEmpty() -> Text(
            stringResource(
                if (runsState?.error == true) R.string.schedule_history_error
                else R.string.schedule_history_empty,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        else -> {
            runs.take(if (expanded) 10 else 1).forEach { run ->
                RunHistoryRow(run, zone, serverNow, suppressSummary)
            }
            if (runs.size > 1) {
                HapiTextButton(
                    text = stringResource(
                        if (expanded) R.string.schedule_runs_show_less
                        else R.string.schedule_runs_show_all,
                    ),
                    onClick = onToggleExpanded,
                )
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, maxLines: Int = 3) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = MaterialTheme.spacing.xs),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ScheduleAutoWorkspaceCard(
    workspaceTitle: String,
    children: List<SessionSummary>,
    childCount: Int,
    onOpen: (String) -> Unit,
) {
    PlainSurface(
        color = scheduleCardSurface(),
        border = hapiCardBorder(),
        shape = RoundedCornerShape(MaterialTheme.radii.card),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(MaterialTheme.spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
        ) {
            Text(
                stringResource(R.string.schedule_settings_auto_workspace),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                workspaceTitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ScheduleTechnicalInfo(
                title = stringResource(R.string.schedule_background_tasks_title, childCount),
                itemCount = 0,
            ) {
                if (children.isEmpty()) {
                    Text(
                        stringResource(R.string.schedule_background_tasks_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.hapi.hint,
                    )
                } else {
                    children.forEach { child -> RoutineChildRow(child, onOpen) }
                }
            }
        }
    }
}

@Composable
private fun RoutineChildRow(
    session: SessionSummary,
    onOpen: (String) -> Unit,
) {
    val title = SessionListViewModel.sessionTitle(session)
    val statusLabel = stringResource(
        when {
            session.metadata?.lifecycleState == "archived" -> R.string.sessions_section_archived
            session.active || session.thinking || session.backgroundTaskCount > 0 ||
                session.metadata?.lifecycleState == "running" -> R.string.session_row_running
            session.pendingRequestsCount > 0 -> R.string.session_status_needs_action
            else -> R.string.session_row_offline
        },
    )
    val spoken = "$title · $statusLabel"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onOpen(session.id) }
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick {
                    onOpen(session.id)
                    true
                }
            }
            .padding(horizontal = MaterialTheme.spacing.xs, vertical = MaterialTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(MaterialTheme.spacing.md))
        Text(
            text = statusLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.hapi.hint,
        )
    }
}

@Composable
private fun detailStatusLabel(status: ScheduleDetailStatus): String = stringResource(
    when (status) {
        ScheduleDetailStatus.IGNORED -> R.string.schedule_row_chip_ignored
        ScheduleDetailStatus.DISABLED -> R.string.schedule_status_disabled
        ScheduleDetailStatus.RUNNING -> R.string.schedule_run_status_running
        ScheduleDetailStatus.FAILED -> R.string.schedule_status_failed
        ScheduleDetailStatus.NEEDS_ATTENTION -> R.string.schedule_needs_action
        ScheduleDetailStatus.SUCCESS -> R.string.schedule_status_success
        ScheduleDetailStatus.STOPPED -> R.string.schedule_status_stopped
        ScheduleDetailStatus.NEVER_RUN -> R.string.schedule_status_not_run
    },
)

private fun detailStatusTone(status: ScheduleDetailStatus): HapiTone = when (status) {
    ScheduleDetailStatus.RUNNING -> HapiTone.Running
    ScheduleDetailStatus.FAILED -> HapiTone.Failure
    ScheduleDetailStatus.NEEDS_ATTENTION -> HapiTone.Attention
    ScheduleDetailStatus.SUCCESS -> HapiTone.Success
    ScheduleDetailStatus.IGNORED,
    ScheduleDetailStatus.DISABLED,
    ScheduleDetailStatus.STOPPED,
    ScheduleDetailStatus.NEVER_RUN,
    -> HapiTone.Neutral
}

/** 「下次 明天 09:17 · 上次成功 今天 09:17」。 */
@Composable
private fun detailNextLine(
    schedule: Schedule,
    runs: List<ScheduleRun>,
    serverNow: Long,
    zone: ZoneId,
): String {
    val next = schedule.nextAt?.let { relativeDateTimeLabel(it, serverNow, zone) }
    val success = lastSuccessAt(schedule, runs)?.let {
        relativeDateTimeLabel(it, serverNow, zone)
    }
    return when {
        next != null && success != null -> stringResource(
            R.string.schedule_detail_next_last,
            next,
            success,
        )

        next != null -> stringResource(R.string.schedule_detail_next_only, next)
        success != null -> stringResource(R.string.schedule_detail_no_next_last, success)
        else -> stringResource(R.string.schedule_row_no_next) + " · " +
            stringResource(R.string.schedule_detail_never_succeeded)
    }
}

// ------------------------------------------------------- agent reply --

private sealed interface AgentReplyState {
    data object Idle : AgentReplyState
    data object Loading : AgentReplyState
    data object Empty : AgentReplyState
    data class Ready(val text: String) : AgentReplyState
}

/**
 * 详情打开时回查目标会话最新一页，取最后一条 Agent 文本。
 * 5 秒超时 / 请求失败都按「还没有回复」处理，不能把详情卡住。
 */
@Composable
private fun rememberAgentReply(
    sessionId: String?,
    refreshKey: String?,
    since: Long? = null,
): AgentReplyState {
    var state by remember(sessionId) {
        mutableStateOf<AgentReplyState>(AgentReplyState.Idle)
    }
    val hubGraph by LocalAppGraph.current.activeHubGraph.collectAsState()
    LaunchedEffect(sessionId, refreshKey, since, hubGraph?.hubUrl) {
        val graph = hubGraph
        if (sessionId.isNullOrBlank() || graph == null) {
            state = AgentReplyState.Empty
            return@LaunchedEffect
        }
        state = AgentReplyState.Loading
        val excerpt = withTimeoutOrNull(5_000L) {
            withContext(Dispatchers.IO) {
                runCatching { latestAgentExcerpt(graph.session.api, sessionId, since) }.getOrNull()
            }
        }
        state = excerpt?.let(AgentReplyState::Ready) ?: AgentReplyState.Empty
    }
    return state
}

private suspend fun latestAgentExcerpt(api: HapiApi, sessionId: String, since: Long?): String? =
    latestAgentText(api.getMessages(sessionId, limit = 20).messages, since)

@Composable
private fun RunHistoryRow(
    run: ScheduleRun,
    zone: ZoneId,
    serverNow: Long,
    suppressSummary: String? = null,
) {
    val time = relativeDateTimeLabel(run.startedAt, serverNow, zone)
    val status = runStatusLabel(run.status)
    val history = scheduleRunHistoryContent(run)
    val outcome = history.outcome?.let { routineOutcomeLabel(it) }
    val output = run.outputCount?.takeIf { it > 0 }?.let { "+$it" }.orEmpty()
    val meta = buildString {
        append(time).append(" · ").append(status)
        outcome?.let { append(" · ").append(it) }
        if (output.isNotEmpty()) append(" · ").append(output)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = MaterialTheme.spacing.xs),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val detail = history.conclusion ?: history.fallbackSummary
            detail
                ?.takeIf { it.isNotBlank() && !resultTextsOverlap(it, suppressSummary) }
                ?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
        }
    }
}

@Composable
private fun routineOutcomeLabel(outcome: RoutineResultOutcome): String = stringResource(
    when (outcome) {
        RoutineResultOutcome.HIT -> R.string.schedule_routine_outcome_hit
        RoutineResultOutcome.MISS -> R.string.schedule_routine_outcome_miss
        RoutineResultOutcome.OPEN -> R.string.schedule_routine_outcome_open
    },
)

@Composable
private fun runStatusLabel(status: String): String = when (status) {
    ScheduleRun.STATUS_SUCCESS -> stringResource(R.string.schedule_status_success)
    ScheduleRun.STATUS_FAILED -> stringResource(R.string.schedule_status_failed)
    ScheduleRun.STATUS_TIMEOUT -> stringResource(R.string.schedule_run_status_timeout)
    else -> stringResource(R.string.schedule_run_status_running)
}

@Composable
private fun CommandHistoryRow(command: ScheduleCommand, zone: ZoneId, serverNow: Long) {
    val time = (command.finishedAt ?: command.createdAt)?.let {
        relativeDateTimeLabel(it, serverNow, zone)
    }.orEmpty()
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(
            listOf(
                commandActionLabel(command.action),
                commandStatusLabel(command.status),
                time,
            ).filter { it.isNotBlank() }.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        command.result?.message?.takeIf { it.isNotBlank() }?.let { message ->
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun commandActionLabel(action: String): String = stringResource(
    when (action) {
        ScheduleCommand.ACTION_ENABLE -> R.string.schedule_cmd_enable
        ScheduleCommand.ACTION_DISABLE -> R.string.schedule_cmd_disable
        ScheduleCommand.ACTION_RUN -> R.string.schedule_cmd_run
        ScheduleCommand.ACTION_RETIME -> R.string.schedule_retime
        else -> R.string.schedule_cmd_action_unknown
    },
)

@Composable
private fun commandStatusLabel(status: String): String = stringResource(
    when (status) {
        ScheduleCommand.STATUS_PENDING -> R.string.schedule_cmd_status_pending
        ScheduleCommand.STATUS_DISPATCHED -> R.string.schedule_cmd_status_dispatched
        ScheduleCommand.STATUS_DONE -> R.string.schedule_cmd_status_done
        ScheduleCommand.STATUS_FAILED -> R.string.schedule_cmd_status_failed
        else -> R.string.schedule_cmd_status_unknown
    },
)

@Composable
private fun commandPendingLabel(action: String): String = stringResource(
    when (action) {
        ScheduleCommand.ACTION_ENABLE -> R.string.schedule_cmd_pending_enable
        ScheduleCommand.ACTION_DISABLE -> R.string.schedule_cmd_pending_disable
        ScheduleCommand.ACTION_RETIME -> R.string.schedule_retime_pending
        else -> R.string.schedule_cmd_pending_run
    },
)

/**
 * 详情「技术信息」折叠区（205）。
 *
 * 没用共享的 CollapsibleDetailSection：它的 clickable + semantics 会拆成
 * 「可点但无标签的父节点 + 有标签但不可点的子节点」两个读屏焦点。这里用
 * clearAndSetSemantics 合成一个按钮节点（标签 + 展开状态 + 点击动作）。
 */
@Composable
private fun ScheduleTechnicalInfo(
    title: String,
    itemCount: Int,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    val stateLabel = stringResource(
        if (expanded) R.string.detail_section_expanded else R.string.detail_section_collapsed,
    )
    val headerLabel = if (itemCount > 1) "$title · $itemCount" else title
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { expanded = !expanded }
                .clearAndSetSemantics {
                    contentDescription = headerLabel
                    stateDescription = stateLabel
                    role = Role.Button
                    onClick {
                        expanded = !expanded
                        true
                    }
                }
                .padding(horizontal = MaterialTheme.spacing.xs, vertical = MaterialTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = (if (expanded) "▾ " else "▸ ") + headerLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = Motion.bannerEnter,
            exit = Motion.bannerExit,
        ) {
            PlainSurface(
                shape = RoundedCornerShape(MaterialTheme.radii.small),
                color = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = MaterialTheme.spacing.xxs),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = MaterialTheme.spacing.lg, vertical = MaterialTheme.spacing.md),
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
                ) {
                    content()
                }
            }
        }
    }
}

// ----------------------------------------------------------------- form --

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleFormSheet(
    editing: Schedule?,
    sessions: List<SessionSummary>,
    schedules: List<Schedule>,
    action: ScheduleActionState,
    onDismiss: () -> Unit,
    onSave: (ScheduleUpsertRequest) -> Unit,
) {
    var advancedOpen by remember { mutableStateOf(false) }
    var discardConfirm by remember { mutableStateOf(false) }
    var allowClose by remember { mutableStateOf(false) }
    // 编辑时不改类型：避免旧 agent 字段（prompt/目标会话）无法显式清空。
    val initialType = editing?.runMode ?: Schedule.RUN_MODE_REMINDER
    var runMode by remember(editing) { mutableStateOf(initialType) }
    var title by remember(editing) { mutableStateOf(editing?.title.orEmpty()) }
    var description by remember(editing) { mutableStateOf(editing?.description.orEmpty()) }
    var prompt by remember(editing) { mutableStateOf(editing?.prompt.orEmpty()) }
    var targetSessionId by remember(editing) { mutableStateOf(editing?.targetSessionId) }
    var targetSessionTitle by remember(editing) {
        mutableStateOf(
            editing?.targetSessionId?.let { id ->
                sessions.firstOrNull { it.id == id }?.let { session -> SessionListViewModel.sessionTitle(session) }
            },
        )
    }
    // 运行位置（207）：默认自动建窗口；只有「指定会话」才要求选目标。
    var runTarget by remember(editing) { mutableStateOf(initialRunTarget(editing)) }
    var outputPath by remember(editing) { mutableStateOf(editing?.outputPath.orEmpty()) }
    var notifyMode by remember(editing) {
        mutableStateOf(editing?.notifyModeOrDefault() ?: Schedule.NOTIFY_ALWAYS)
    }
    var triggerType by remember(editing) {
        mutableStateOf(editing?.triggerType ?: Schedule.TRIGGER_TIME)
    }
    var upstreamId by remember(editing) { mutableStateOf(editing?.afterScheduleId) }
    var upstreamTitle by remember(editing) {
        mutableStateOf(
            editing?.afterScheduleId?.let { id ->
                schedules.firstOrNull { it.id == id }?.displayTitle()
            },
        )
    }
    var kind by remember(editing) { mutableStateOf(editing?.kind ?: Schedule.KIND_DAILY) }
    var time by remember(editing) { mutableStateOf(editing?.atTime ?: "09:00") }
    var weekdays by remember(editing) {
        mutableStateOf(editing?.weekdayList?.toSet()?.takeIf { it.isNotEmpty() } ?: setOf(1))
    }
    var monthDay by remember(editing) { mutableStateOf(editing?.monthDay?.toString() ?: "1") }
    var remindBefore by remember(editing) { mutableStateOf(editing?.remindBeforeMin ?: 0) }
    var enabled by remember(editing) { mutableStateOf(editing?.enabled ?: true) }
    var showErrors by remember { mutableStateOf(false) }
    // F-02：字段失焦后先防抖 300ms，再就地显示错误；保存时 showErrors 仍做全量校验。
    var titleTouched by remember(editing) { mutableStateOf(false) }
    var timeTouched by remember(editing) { mutableStateOf(false) }
    var weekdaysTouched by remember(editing) { mutableStateOf(false) }
    var monthDayTouched by remember(editing) { mutableStateOf(false) }
    var promptTouched by remember(editing) { mutableStateOf(false) }
    var targetTouched by remember(editing) { mutableStateOf(false) }
    var upstreamTouched by remember(editing) { mutableStateOf(false) }
    var pickerOpen by remember { mutableStateOf(false) }
    var upstreamPickerOpen by remember { mutableStateOf(false) }
    var timePickerOpen by remember { mutableStateOf(false) }

    // 链式触发不使用墙钟规则：kind 归一到 daily，避免隐藏字段挡住保存。
    val afterTrigger = runMode == Schedule.RUN_MODE_AGENT &&
        triggerType == Schedule.TRIGGER_AFTER
    val effectiveKind = if (afterTrigger) Schedule.KIND_DAILY else kind
    val errors = scheduleFormErrors(
        runMode = runMode,
        triggerType = triggerType,
        title = title,
        prompt = prompt,
        time = time,
        kind = kind,
        weekdays = weekdays,
        monthDay = monthDay,
        runTarget = runTarget,
        targetSessionId = targetSessionId,
        upstreamId = upstreamId,
    )
    val titleDebouncedError = rememberDebouncedFieldError(title, titleTouched, errors.titleMissing)
    val timeDebouncedError = rememberDebouncedFieldError(time, timeTouched, errors.timeInvalid)
    val weekdaysDebouncedError = rememberDebouncedFieldError(weekdays, weekdaysTouched, errors.weekdaysMissing)
    val monthDayDebouncedError = rememberDebouncedFieldError(monthDay, monthDayTouched, errors.monthDayInvalid)
    val promptDebouncedError = rememberDebouncedFieldError(prompt, promptTouched, errors.promptMissing)
    val targetDebouncedError = rememberDebouncedFieldError(targetSessionId, targetTouched, errors.targetMissing)
    val upstreamDebouncedError = rememberDebouncedFieldError(upstreamId, upstreamTouched, errors.upstreamMissing)
    val titleFieldError = (showErrors && errors.titleMissing) || titleDebouncedError
    val timeFieldError = (showErrors && errors.timeInvalid) || timeDebouncedError
    val weekdaysFieldError = (showErrors && errors.weekdaysMissing) || weekdaysDebouncedError
    val monthDayFieldError = (showErrors && errors.monthDayInvalid) || monthDayDebouncedError
    val promptFieldError = (showErrors && errors.promptMissing) || promptDebouncedError
    val targetFieldError = (showErrors && errors.targetMissing) || targetDebouncedError
    val upstreamFieldError = (showErrors && errors.upstreamMissing) || upstreamDebouncedError
    val upstreamById = remember(schedules) { schedules.associateBy { it.id } }
    val upstreamCandidates = remember(schedules, editing?.id) {
        schedules.filter { candidate ->
            candidate.id != editing?.id &&
                !reachesSchedule(candidate, editing?.id, upstreamById)
        }
    }

    fun snapshot(
        mode: String,
        titleValue: String,
        descriptionValue: String,
        promptValue: String,
        targetValue: String?,
        targetModeValue: String,
        outputValue: String,
        notifyValue: String,
        triggerValue: String,
        upstreamValue: String?,
        kindValue: String,
        timeValue: String,
        weekdaysValue: Set<Int>,
        monthDayValue: String,
        remindValue: Int,
        enabledValue: Boolean,
    ): String = listOf(
        mode, titleValue.trim(), descriptionValue.trim(), promptValue.trim(),
        targetValue.orEmpty(), targetModeValue, outputValue.trim(), notifyValue,
        triggerValue, upstreamValue.orEmpty(), kindValue, timeValue.trim(),
        weekdaysValue.sorted().joinToString(","), monthDayValue,
        remindValue.toString(), enabledValue.toString(),
    ).joinToString("|")

    val initialSnapshot = remember(editing) {
        snapshot(
            mode = editing?.runMode ?: Schedule.RUN_MODE_REMINDER,
            titleValue = editing?.title.orEmpty(),
            descriptionValue = editing?.description.orEmpty(),
            promptValue = editing?.prompt.orEmpty(),
            targetValue = editing?.targetSessionId,
            targetModeValue = initialRunTarget(editing).name,
            outputValue = editing?.outputPath.orEmpty(),
            notifyValue = editing?.notifyModeOrDefault() ?: Schedule.NOTIFY_ALWAYS,
            triggerValue = editing?.triggerType ?: Schedule.TRIGGER_TIME,
            upstreamValue = editing?.afterScheduleId,
            kindValue = editing?.kind ?: Schedule.KIND_DAILY,
            timeValue = editing?.atTime ?: "09:00",
            weekdaysValue = editing?.weekdayList?.toSet()?.takeIf { it.isNotEmpty() } ?: setOf(1),
            monthDayValue = editing?.monthDay?.toString() ?: "1",
            remindValue = editing?.remindBeforeMin ?: 0,
            enabledValue = editing?.enabled ?: true,
        )
    }
    val dirty = snapshot(
        runMode, title, description, prompt, targetSessionId, runTarget.name,
        outputPath, notifyMode, triggerType, upstreamId, kind, time, weekdays,
        monthDay, remindBefore, enabled,
    ) != initialSnapshot
    // 脏表单的关闭拦截由 onDismissRequest 负责（Host 被拒后回弹）；M3 的
    // confirmValueChange 拦的是锚点隐藏动画，Host 方案里没有锚点。
    val sheetState = rememberHapiSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(allowClose) {
        if (allowClose) {
            discardConfirm = false
            sheetState.hide()
            onDismiss()
        }
    }

    if (pickerOpen) {
        SessionPickerDialog(
            sessions = sessions,
            onDismiss = { pickerOpen = false },
            onPick = { session ->
                targetTouched = true
                targetSessionId = session.id
                targetSessionTitle = SessionListViewModel.sessionTitle(session)
                pickerOpen = false
            },
        )
    }

    if (upstreamPickerOpen) {
        HapiAlertDialog(
            onDismissRequest = { upstreamPickerOpen = false },
            title = { Text(stringResource(R.string.schedule_form_upstream)) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    upstreamCandidates.forEach { candidate ->
                        HapiTextButton(
                            text = candidate.displayTitle(),
                            onClick = {
                                upstreamTouched = true
                                upstreamId = candidate.id
                                upstreamTitle = candidate.displayTitle()
                                upstreamPickerOpen = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                HapiTextButton(
                    text = stringResource(R.string.schedule_cancel),
                    onClick = { upstreamPickerOpen = false },
                )
            },        )
    }

    // 时间选择器（211）：字段点开，确定后写回 HH:MM。
    if (timePickerOpen) {
        // 212：时间选择统一走 HapiTimePickerDialog（表盘 + 输入）。
        val pickerTime = parsePickerTime(time)
        HapiTimePickerDialog(
            initialHour = pickerTime.hour,
            initialMinute = pickerTime.minute,
            title = stringResource(R.string.schedule_form_time),
            onDismiss = { timePickerOpen = false },
            onConfirm = { hour, minute ->
                timeTouched = true
                time = formatPickerTime(hour, minute)
                timePickerOpen = false
            },
            confirmLabel = stringResource(R.string.schedule_time_picker_confirm),
            cancelLabel = stringResource(R.string.schedule_cancel),
        )
    }

    HapiModalBottomSheet(
        onDismissRequest = { if (dirty && !allowClose) discardConfirm = true else onDismiss() },
        sheetState = sheetState,
        opaque = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f),
        ) {
            // 顶栏（211）：取消固定在上方，标题居中；列表滚动不影响退出。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = MaterialTheme.spacing.md, end = MaterialTheme.spacing.md),
            ) {
                HapiTextButton(
                    text = stringResource(R.string.schedule_cancel),
                    onClick = { if (dirty) discardConfirm = true else onDismiss() },
                    modifier = Modifier.align(Alignment.CenterStart),
                )
                Text(
                    stringResource(
                        if (editing == null) {
                            R.string.schedule_form_new
                        } else {
                            R.string.schedule_form_edit
                        },
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .semantics { heading() },
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MaterialTheme.spacing.xxxl)
                    .padding(top = MaterialTheme.spacing.md, bottom = MaterialTheme.spacing.xl),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxl),
            ) {
                if (editing == null) {
                    Text(
                        stringResource(R.string.schedule_form_type),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                    ) {
                        ScheduleTypeCard(
                            title = stringResource(R.string.schedule_type_reminder),
                            hint = scheduleTypeHintText(Schedule.RUN_MODE_REMINDER),
                            selected = runMode == Schedule.RUN_MODE_REMINDER,
                            onClick = { runMode = Schedule.RUN_MODE_REMINDER },
                            modifier = Modifier.weight(1f),
                        )
                        ScheduleTypeCard(
                            title = stringResource(R.string.schedule_type_agent),
                            hint = scheduleTypeHintText(Schedule.RUN_MODE_AGENT),
                            selected = runMode == Schedule.RUN_MODE_AGENT,
                            onClick = { runMode = Schedule.RUN_MODE_AGENT },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.runtime_schedule_title_required)) },
                    isError = titleFieldError,
                    supportingText = {
                        if (titleFieldError) {
                            Text(stringResource(R.string.schedule_form_title_error))
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(MaterialTheme.radii.block),
                    colors = scheduleFormFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { if (!it.isFocused) titleTouched = true },
                )

                if (runMode == Schedule.RUN_MODE_AGENT) {
                    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md)) {
                        Text(
                            stringResource(R.string.schedule_form_templates),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        val templatePrompts = ScheduleTemplate.entries.associateWith {
                            stringResource(it.promptRes)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                        ) {
                            ScheduleTemplate.entries.forEach { template ->
                                app.hapi.companion.ui.components.HapiFilterChip(
                                    selected = false,
                                    onClick = {
                                        prompt = templatePrompts[template].orEmpty()
                                        kind = template.kind
                                        time = template.time
                                        if (template.kind == Schedule.KIND_WEEKLY && template.weekdays.isNotEmpty()) {
                                            weekdays = template.weekdays.toSet()
                                        }
                                        if (template == ScheduleTemplate.Chain) {
                                            triggerType = Schedule.TRIGGER_AFTER
                                            notifyMode = Schedule.NOTIFY_DIGEST
                                            val upstream = schedules.firstOrNull {
                                                it.title == CHAIN_UPSTREAM_TITLE
                                            } ?: schedules.firstOrNull {
                                                it.title.contains("CoverAI", ignoreCase = true)
                                            }
                                            upstreamId = upstream?.id
                                            upstreamTitle = upstream?.displayTitle()
                                        }
                                    },
                                    label = {
                                        Text(
                                            stringResource(template.labelRes),
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    },
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        label = { Text(stringResource(R.string.schedule_form_prompt_label)) },
                        placeholder = { Text(stringResource(R.string.schedule_form_prompt_placeholder)) },
                        isError = promptFieldError,
                        supportingText = {
                            if (promptFieldError) {
                                Text(stringResource(R.string.schedule_form_prompt_required))
                            } else if (triggerType == Schedule.TRIGGER_AFTER) {
                                Text(stringResource(R.string.schedule_form_prompt_upstream_hint))
                            }
                        },
                        minLines = 3,
                        maxLines = 6,
                        shape = RoundedCornerShape(MaterialTheme.radii.block),
                        colors = scheduleFormFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { if (!it.isFocused) promptTouched = true },
                    )
                    // 运行位置（207/211）：默认自动建运行窗口，只有「指定会话」才要求选目标。
                    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxs)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.schedule_form_run_location),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            HapiTextButton(
                                text = if (runTarget == ScheduleRunTarget.AUTO) {
                                    stringResource(R.string.schedule_form_run_session)
                                } else {
                                    stringResource(R.string.schedule_form_run_auto_short)
                                },
                                onClick = {
                                    if (runTarget == ScheduleRunTarget.AUTO) {
                                        runTarget = ScheduleRunTarget.SESSION
                                        targetTouched = true
                                        if (targetSessionId == null) pickerOpen = true
                                    } else {
                                        runTarget = ScheduleRunTarget.AUTO
                                    }
                                },
                            )
                        }
                        val sessionMissing = targetFieldError
                        Text(
                            text = when {
                                runTarget == ScheduleRunTarget.AUTO ->
                                    stringResource(R.string.schedule_form_run_auto_hint)

                                sessionMissing ->
                                    stringResource(R.string.schedule_form_target_required)

                                !targetSessionTitle.isNullOrBlank() -> targetSessionTitle!!

                                else -> stringResource(R.string.schedule_form_run_session_hint)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (sessionMissing) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.hapi.hint
                            },
                        )
                        if (runTarget == ScheduleRunTarget.SESSION) {
                            HapiTextButton(
                                text = stringResource(R.string.schedule_form_target_choose),
                                onClick = { pickerOpen = true },
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.schedule_form_trigger_type),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    HapiSegmentedControl(
                        options = listOf(
                            stringResource(R.string.schedule_trigger_time),
                            stringResource(R.string.schedule_trigger_after),
                        ),
                        selectedIndex = if (triggerType == Schedule.TRIGGER_AFTER) 1 else 0,
                        onSelect = { index ->
                            triggerType = if (index == 0) {
                                Schedule.TRIGGER_TIME
                            } else {
                                upstreamTouched = true
                                Schedule.TRIGGER_AFTER
                            }
                        },
                        itemMinHeight = 40.dp,
                        itemTouchHeight = 48.dp,
                        itemVerticalPadding = 2.dp,
                        labelStyle = MaterialTheme.typography.labelMedium,
                    )
                    if (triggerType == Schedule.TRIGGER_AFTER) {
                        OutlinedTextField(
                            value = upstreamTitle ?: "",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.schedule_form_upstream)) },
                            isError = upstreamFieldError,
                            supportingText = {
                                if (upstreamFieldError) {
                                    Text(stringResource(R.string.schedule_form_upstream_required))
                                }
                            },
                            trailingIcon = {
                                HapiTextButton(onClick = {
                                    upstreamTouched = true
                                    upstreamPickerOpen = true
                                }) {
                                    Text(stringResource(R.string.schedule_form_target_choose))
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(MaterialTheme.radii.block),
                            colors = scheduleFormFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                if (triggerType != Schedule.TRIGGER_AFTER) {
                    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md)) {
                        Text(
                            stringResource(R.string.schedule_form_time_rule),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        HapiSegmentedControl(
                            options = EDITABLE_KINDS.map { kindLabel(it) },
                            selectedIndex = EDITABLE_KINDS.indexOf(kind).coerceAtLeast(0),
                            onSelect = { index -> kind = EDITABLE_KINDS[index] },
                            itemMinHeight = 40.dp,
                            itemTouchHeight = 48.dp,
                            itemVerticalPadding = 2.dp,
                            labelStyle = MaterialTheme.typography.labelMedium,
                        )
                        ScheduleFormClickField(
                            label = stringResource(R.string.schedule_form_time),
                            value = time,
                            isError = timeFieldError,
                            onClick = { timePickerOpen = true },
                            helper = stringResource(R.string.runtime_time_format_helper),
                        )
                        if (timeFieldError) {
                            Text(
                                stringResource(R.string.schedule_form_time_error),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (kind == Schedule.KIND_WEEKLY) {
                            Text(
                                stringResource(R.string.schedule_form_weekdays),
                                style = MaterialTheme.typography.labelLarge,
                            )
                            HapiWeekdayPicker(
                                selected = weekdays,
                                onToggle = { day ->
                                    weekdaysTouched = true
                                    weekdays = weekdayToggled(weekdays, day)
                                },
                            )
                            if (weekdaysFieldError) {
                                Text(
                                    stringResource(R.string.schedule_form_weekdays_error),
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        if (kind == Schedule.KIND_MONTHLY) {
                            Text(
                                stringResource(R.string.schedule_form_month_day),
                                style = MaterialTheme.typography.labelLarge,
                            )
                            HapiMonthDayPicker(
                                selected = monthDay.toIntOrNull(),
                                onSelect = { day ->
                                    monthDayTouched = true
                                    monthDay = day.toString()
                                },
                            )
                            if (monthDayFieldError) {
                                Text(
                                    stringResource(R.string.schedule_form_month_day_error),
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }

                HapiTextButton(
                    text = if (advancedOpen) {
                        stringResource(R.string.schedule_form_hide_settings)
                    } else {
                        stringResource(R.string.schedule_form_more_settings)
                    },
                    onClick = { advancedOpen = !advancedOpen },
                )
                if (advancedOpen) {
                    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xl)) {
                        ScheduleSettingRow(label = stringResource(R.string.schedule_form_purpose)) {
                            OutlinedTextField(
                                value = description,
                                onValueChange = { description = it },
                                placeholder = { Text(stringResource(R.string.schedule_form_purpose_hint)) },
                                singleLine = true,
                                shape = RoundedCornerShape(MaterialTheme.radii.block),
                                colors = scheduleFormFieldColors(),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (runMode == Schedule.RUN_MODE_AGENT) {
                            ScheduleSettingRow(label = stringResource(R.string.schedule_form_output_dir)) {
                                OutlinedTextField(
                                    value = outputPath,
                                    onValueChange = { outputPath = it },
                                    placeholder = { Text(stringResource(R.string.schedule_form_purpose_hint)) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(MaterialTheme.radii.block),
                                    colors = scheduleFormFieldColors(),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        if (runMode == Schedule.RUN_MODE_REMINDER) {
                            val remindOptions = listOf(
                                "0" to stringResource(R.string.schedule_remind_none),
                                "5" to stringResource(R.string.schedule_remind_minutes, 5),
                                "15" to stringResource(R.string.schedule_remind_minutes, 15),
                                "30" to stringResource(R.string.schedule_remind_minutes, 30),
                            )
                            ScheduleSettingRow(label = stringResource(R.string.schedule_form_remind)) {
                                ScheduleValuePicker(
                                    value = remindOptions.firstOrNull {
                                        it.first == remindBefore.toString()
                                    }?.second ?: stringResource(R.string.schedule_remind_none),
                                    options = remindOptions,
                                    onSelect = { value ->
                                        remindBefore = value.toIntOrNull() ?: 0
                                    },
                                )
                            }
                        }
                        val notifyOptions = NOTIFY_MODES.map { mode ->
                            mode to notifyModeLabel(mode)
                        }
                        ScheduleSettingRow(label = stringResource(R.string.schedule_notify_mode)) {
                            ScheduleValuePicker(
                                value = notifyModeLabel(notifyMode),
                                options = notifyOptions,
                                onSelect = { value -> notifyMode = value },
                            )
                        }
                        ScheduleSettingRow(label = stringResource(R.string.schedule_form_enabled)) {
                            HapiSwitch(checked = enabled, onCheckedChange = { enabled = it })
                        }
                    }
                }

                if (action is ScheduleActionState.Error) {
                    Text(
                        stringResource(R.string.schedule_form_error),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            // 保存吸底（211）：始终 48 高、全宽，滚动内容不影响。
            HapiPrimaryButton(
                text = if (action == ScheduleActionState.Working) {
                    stringResource(R.string.schedule_form_saving)
                } else {
                    stringResource(R.string.schedule_form_save)
                },
                onClick = {
                    showErrors = true
                    if (errors.hasAny) return@HapiPrimaryButton
                    val agent = runMode == Schedule.RUN_MODE_AGENT
                    onSave(
                        ScheduleUpsertRequest(
                            title = title.trim(),
                            note = editing?.note,
                            kind = effectiveKind,
                            atTime = time.trim(),
                            weekdays = if (effectiveKind == Schedule.KIND_WEEKLY) {
                                weekdays.sorted().joinToString(",")
                            } else {
                                null
                            },
                            monthDay = if (effectiveKind == Schedule.KIND_MONTHLY) monthDay.toInt() else null,
                            timezone = ZoneId.systemDefault().id,
                            remindBeforeMin = if (agent) null else remindBefore,
                            enabled = enabled,
                            runMode = runMode,
                            description = description.trim().ifBlank { null },
                            prompt = if (agent) prompt.trim() else null,
                            targetSessionId = if (agent) {
                                if (runTarget == ScheduleRunTarget.AUTO) {
                                    ScheduleTargetSession.Clear
                                } else {
                                    targetSessionId
                                        ?.takeIf { it.isNotBlank() }
                                        ?.let(ScheduleTargetSession::Session)
                                }
                            } else {
                                null
                            },
                            outputPath = if (agent) outputPath.trim().ifBlank { null } else null,
                            notifyMode = notifyMode,
                            triggerType = if (agent) triggerType else Schedule.TRIGGER_TIME,
                            afterScheduleId = if (agent && triggerType == Schedule.TRIGGER_AFTER) {
                                upstreamId
                            } else {
                                editing?.afterScheduleId?.takeIf { triggerType == Schedule.TRIGGER_AFTER }
                            },
                        ),
                    )
                },
                enabled = action != ScheduleActionState.Working,
                loading = action == ScheduleActionState.Working,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = MaterialTheme.spacing.xxxl, end = MaterialTheme.spacing.xxxl, top = MaterialTheme.spacing.md, bottom = MaterialTheme.spacing.xxl)
                    .height(48.dp),
            )
        }
    }

    if (discardConfirm) {
        HapiAlertDialog(
            onDismissRequest = { discardConfirm = false },
            title = { Text(stringResource(R.string.schedule_form_discard_title)) },
            text = { Text(stringResource(R.string.schedule_form_discard_body)) },
            confirmButton = {
                HapiTextButton(
                    text = stringResource(R.string.schedule_form_discard_confirm),
                    onClick = { allowClose = true },
                )
            },
            dismissButton = {
                HapiTextButton(
                    text = stringResource(R.string.schedule_cancel),
                    onClick = { discardConfirm = false },
                )
            },
        )
    }
}

// ------------------------------------------------------------ form logic --

/** 类型卡说明（211）：提醒只发通知，Agent 会执行指令。 */
internal enum class ScheduleFormTypeHint {
    NOTIFY_ONLY,
    RUNS_AGENT,
}

internal fun scheduleFormTypeHint(runMode: String): ScheduleFormTypeHint =
    if (runMode == Schedule.RUN_MODE_AGENT) {
        ScheduleFormTypeHint.RUNS_AGENT
    } else {
        ScheduleFormTypeHint.NOTIFY_ONLY
    }

/** 表单校验结果（211）：纯逻辑，单测直接覆盖；UI 只负责展示。 */
internal data class ScheduleFormErrors(
    val titleMissing: Boolean = false,
    val promptMissing: Boolean = false,
    val targetMissing: Boolean = false,
    val upstreamMissing: Boolean = false,
    val timeInvalid: Boolean = false,
    val weekdaysMissing: Boolean = false,
    val monthDayInvalid: Boolean = false,
) {
    val hasAny: Boolean
        get() = titleMissing || promptMissing || targetMissing || upstreamMissing ||
            timeInvalid || weekdaysMissing || monthDayInvalid
}

/** 字段失焦后防抖 300ms 再显示错误；值变化时重新计时（F-02）。 */
@Composable
private fun rememberDebouncedFieldError(
    value: Any?,
    touched: Boolean,
    invalid: Boolean,
): Boolean {
    var ready by remember(value) { mutableStateOf(false) }
    LaunchedEffect(value, touched) {
        if (touched) {
            delay(300)
            ready = true
        }
    }
    return touched && ready && invalid
}

internal fun scheduleFormErrors(
    runMode: String,
    triggerType: String,
    title: String,
    prompt: String,
    time: String,
    kind: String,
    weekdays: Set<Int>,
    monthDay: String,
    runTarget: ScheduleRunTarget,
    targetSessionId: String?,
    upstreamId: String?,
): ScheduleFormErrors {
    val agent = runMode == Schedule.RUN_MODE_AGENT
    val afterTrigger = agent && triggerType == Schedule.TRIGGER_AFTER
    val effectiveKind = if (afterTrigger) Schedule.KIND_DAILY else kind
    return ScheduleFormErrors(
        titleMissing = title.isBlank(),
        promptMissing = agent && prompt.isBlank(),
        targetMissing = agent && targetSelectionMissing(runTarget, targetSessionId),
        upstreamMissing = afterTrigger && upstreamId == null,
        timeInvalid = !afterTrigger && !TIME_PATTERN.matches(time.trim()),
        weekdaysMissing = !afterTrigger &&
            effectiveKind == Schedule.KIND_WEEKLY && weekdays.isEmpty(),
        monthDayInvalid = !afterTrigger &&
            effectiveKind == Schedule.KIND_MONTHLY &&
            (monthDay.toIntOrNull()?.takeIf { it in 1..31 } == null),
    )
}

// ---------------------------------------------------------- form widgets --

/** 表单输入底色（211）：实心中性底，只有聚焦时才出现主色描边。 */
@Composable
private fun scheduleFormFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    errorContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = Color.Transparent,
    errorBorderColor = MaterialTheme.colorScheme.error,
)

/** 类型卡说明文案：由 [scheduleFormTypeHint] 的纯逻辑映射到资源。 */
@Composable
private fun scheduleTypeHintText(runMode: String): String = stringResource(
    when (scheduleFormTypeHint(runMode)) {
        ScheduleFormTypeHint.NOTIFY_ONLY -> R.string.schedule_type_reminder_hint
        ScheduleFormTypeHint.RUNS_AGENT -> R.string.schedule_type_agent_hint
    },
)

/** 类型选择卡（211）：选中 = 1.5dp 主色描边，不铺底。 */
@Composable
private fun ScheduleTypeCard(
    title: String,
    hint: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(MaterialTheme.radii.block)
    Column(
        modifier = modifier
            .heightIn(min = 104.dp)
            .clip(shape)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                shape = shape,
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(MaterialTheme.spacing.xl),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
        Spacer(Modifier.height(4.dp))
        Text(
            hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.hapi.hint,
        )
    }
}

/** 48 高可点字段（211）：时间等由选择器填值，不直接打字。 */
@Composable
private fun ScheduleFormClickField(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    helper: String? = null,
) {
    val shape = RoundedCornerShape(MaterialTheme.radii.block)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(
                    width = 1.dp,
                    color = if (isError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                    shape = shape,
                )
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = MaterialTheme.spacing.xl),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier.weight(1f),
            )
            Text(
                value,
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.hapi.hint,
                modifier = Modifier.size(16.dp),
            )
        }
        helper?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier.padding(start = MaterialTheme.spacing.xl, top = MaterialTheme.spacing.xs, bottom = MaterialTheme.spacing.xs),
            )
        }
    }
}

/** 更多设置行（211）：左标签、右控件。 */
@Composable
private fun ScheduleSettingRow(
    label: String,
    modifier: Modifier = Modifier,
    control: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        control()
    }
}

/** 右控件：当前值 + 下拉菜单（211），替代一排胶囊。 */
@Composable
private fun ScheduleValuePicker(
    value: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val pickerAnchor = rememberHapiMenuAnchor()
    val shape = RoundedCornerShape(MaterialTheme.radii.small)
    Box(pickerAnchor.modifier) {
        // 视觉 40dp，触点 48dp（A-03）；圆角走主题 token（V-17）。
        Row(
            modifier = Modifier
                .height(48.dp)
                .clickable(role = Role.Button) { open = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .height(40.dp)
                    .clip(shape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                    .padding(start = MaterialTheme.spacing.xl, end = MaterialTheme.spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(value, style = MaterialTheme.typography.bodyMedium)
                Icon(
                    Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.hapi.hint,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        HapiDropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            anchor = pickerAnchor.bounds,
        ) {
            options.forEach { (key, label) ->
                HapiMenuItem(
                    text = { Text(label) },
                    onClick = {
                        onSelect(key)
                        open = false
                    },
                )
            }
        }
    }
}

private enum class ScheduleTemplate(
    val labelRes: Int,
    val promptRes: Int,
    val kind: String,
    val time: String,
    val weekdays: List<Int> = emptyList(),
) {
    Daily(
        R.string.schedule_template_daily,
        R.string.schedule_template_daily_prompt,
        Schedule.KIND_DAILY,
        "09:00",
    ),
    Weekly(
        R.string.schedule_template_weekly,
        R.string.schedule_template_weekly_prompt,
        Schedule.KIND_WEEKLY,
        "18:00",
        weekdays = listOf(1),
    ),
    Tracking(
        R.string.schedule_template_tracking,
        R.string.schedule_template_tracking_prompt,
        Schedule.KIND_DAILY,
        "08:30",
    ),
    Market(
        R.string.schedule_template_market,
        R.string.schedule_template_market_prompt,
        Schedule.KIND_WEEKLY,
        "15:30",
        weekdays = listOf(1, 2, 3, 4, 5),
    ),
    Chain(
        R.string.schedule_template_chain,
        R.string.schedule_template_chain_prompt,
        Schedule.KIND_DAILY,
        "09:00",
    ),
}

@Composable
internal fun SessionPickerDialog(
    sessions: List<SessionSummary>,
    onDismiss: () -> Unit,
    onPick: (SessionSummary) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, sessions) {
        val needle = query.trim()
        sessions.filter { session ->
            needle.isEmpty() ||
                SessionListViewModel.sessionTitle(session).contains(needle, ignoreCase = true) ||
                session.metadata?.path?.contains(needle, ignoreCase = true) == true
        }
    }
    HapiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.schedule_form_target)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.schedule_form_target_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(filtered, key = { it.id }) { session ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(session) }
                                .heightIn(min = 48.dp)
                                .padding(vertical = MaterialTheme.spacing.sm),
                        ) {
                            Text(
                                SessionListViewModel.sessionTitle(session),
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            session.metadata?.path?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            HapiTextButton(
                text = stringResource(R.string.schedule_cancel),
                onClick = onDismiss,
            )
        },
    )
}

// -------------------------------------------------------------- helpers --

/** 详情是否处于失败/超时态：最新 run 优先，Windows 行退回 lastResult。 */
private fun detailFailed(schedule: Schedule, runsState: ScheduleRunsState?): Boolean {
    val latest = runsState?.runs?.firstOrNull()
    return if (latest != null) {
        latest.status == ScheduleRun.STATUS_FAILED || latest.status == ScheduleRun.STATUS_TIMEOUT
    } else {
        windowsLastResultFailed(schedule.lastResult)
    }
}

/** 失败原因短语：Agent run 用 summary，Windows 用退出码映射。 */
@Composable
private fun failureReasonText(schedule: Schedule, runsState: ScheduleRunsState?): String? {
    // Windows 行优先用退出码映射：它比 run.summary 更接近电脑侧原因。
    if (schedule.isWindows) {
        val result = schedule.lastResult
        if (windowsResultFailed(result)) return windowsFailureReason(result!!, includeExitCode = false)
    }
    val latest = runsState?.runs?.firstOrNull()
    if (latest != null) {
        return if (latest.status == ScheduleRun.STATUS_FAILED ||
            latest.status == ScheduleRun.STATUS_TIMEOUT
        ) {
            latest.error?.trim()?.takeIf { it.isNotEmpty() }
                ?: latest.summary?.trim()?.takeIf { it.isNotEmpty() }
                ?: runStatusLabel(latest.status)
        } else {
            null
        }
    }
    val result = schedule.lastResult
    return if (windowsLastResultFailed(result)) {
        windowsFailureReason(result!!, includeExitCode = false)
    } else {
        null
    }
}

/** 诊断消息：任务名、动作、失败原因、产出目录，要求 Agent 读日志给原因和修法。 */
private fun diagnoseMessage(
    context: Context,
    schedule: Schedule,
    runsState: ScheduleRunsState?,
): String {
    val action = schedule.prompt?.takeIf { it.isNotBlank() }
        ?: schedule.action
        ?: schedule.note
        ?: "—"
    val latest = runsState?.runs?.firstOrNull()
    val statusLabel = context.getString(
        if (latest?.status == ScheduleRun.STATUS_TIMEOUT) {
            R.string.schedule_run_status_timeout
        } else {
            R.string.schedule_status_failed
        },
    )
    val reason = diagnoseFailureReason(context, schedule, runsState)
    val status = if (reason != null) {
        context.getString(R.string.schedule_status_failed_reason, statusLabel, reason)
    } else {
        statusLabel
    }
    return context.getString(
        R.string.schedule_diagnose_message,
        schedule.displayTitle(),
        schedule.title,
        action,
        status,
        schedule.outputPath?.takeIf { it.isNotBlank() } ?: "—",
    )
}

/** 非 composable 的失败原因：诊断消息在点击时就要拼好，不能等重组。 */
private fun diagnoseFailureReason(
    context: Context,
    schedule: Schedule,
    runsState: ScheduleRunsState?,
): String? {
    if (schedule.isWindows) {
        val result = schedule.lastResult
        if (windowsResultFailed(result)) {
            return when (windowsFailureKind(result!!)) {
                WindowsFailureKind.FILE_IN_USE -> context.getString(R.string.schedule_fail_file_in_use)
                WindowsFailureKind.ACCESS_DENIED -> context.getString(R.string.runtime_schedule_fail_permission)
                WindowsFailureKind.TASK_REFUSED -> context.getString(R.string.runtime_schedule_fail_stopped)
                WindowsFailureKind.SCRIPT -> context.getString(R.string.schedule_fail_script)
                WindowsFailureKind.GENERIC -> context.getString(R.string.runtime_schedule_fail_generic)
            }
        }
    }
    val latest = runsState?.runs?.firstOrNull()
    if (latest != null) {
        val failed = latest.status == ScheduleRun.STATUS_FAILED ||
            latest.status == ScheduleRun.STATUS_TIMEOUT
        return if (failed) {
            latest.error?.trim()?.takeIf { it.isNotEmpty() }
                ?: latest.summary?.trim()?.takeIf { it.isNotEmpty() }
                ?: context.getString(R.string.schedule_status_failed)
        } else {
            null
        }
    }
    val result = schedule.lastResult
    return if (windowsLastResultFailed(result)) {
        context.getString(R.string.schedule_status_failed)
    } else {
        null
    }
}

/** schema 40：提醒方式四档 + 「需要处理」判定。 */
private val NOTIFY_MODES = listOf(
    Schedule.NOTIFY_SILENT,
    Schedule.NOTIFY_FAILURE,
    Schedule.NOTIFY_ALWAYS,
    Schedule.NOTIFY_DIGEST,
)

@Composable
private fun notifyModeLabel(mode: String): String = stringResource(
    when (mode) {
        Schedule.NOTIFY_SILENT -> R.string.schedule_notify_silent
        Schedule.NOTIFY_FAILURE -> R.string.schedule_notify_failure
        Schedule.NOTIFY_DIGEST -> R.string.schedule_notify_digest
        else -> R.string.schedule_notify_always
    },
)

/** Windows 失败语义：0 成功、运行中/未运行/已停止之外的非零都算失败。 */
private fun windowsLastResultFailed(result: Long?): Boolean =
    result != null && result != 0L && result != WIN_TASK_RUNNING &&
        result != WIN_TASK_NEVER_RUN && result != WIN_TASK_STOPPED &&
        result != WIN_TASK_TERMINATED

/**
 * 行上的「需要处理」：静默模式不标；失败/超时且仍然启用。
 * 手填行优先看最新 run（Agent 例程的 lastResult 不更新），没有 run 再退回
 * Windows 字段。
 */
private fun scheduleNeedsAction(schedule: Schedule, enabled: Boolean): Boolean =
    schedule.notifyModeOrDefault() != Schedule.NOTIFY_SILENT &&
        enabled && windowsLastResultFailed(schedule.lastResult)

private fun detailNeedsAction(schedule: Schedule, runsState: ScheduleRunsState?): Boolean {
    if (schedule.notifyModeOrDefault() == Schedule.NOTIFY_SILENT || !schedule.enabled) return false
    val latest = runsState?.runs?.firstOrNull()
    return if (latest != null) {
        latest.status == ScheduleRun.STATUS_FAILED || latest.status == ScheduleRun.STATUS_TIMEOUT
    } else {
        windowsLastResultFailed(schedule.lastResult)
    }
}

/** 链式触发的环检测：candidate 的 afterScheduleId 链是否回到 targetId。 */
private fun reachesSchedule(
    candidate: Schedule,
    targetId: String?,
    byId: Map<String, Schedule>,
): Boolean {
    if (targetId == null) return false
    var cursor = candidate.afterScheduleId
    var hops = 0
    while (cursor != null && hops < 16) {
        if (cursor == targetId) return true
        cursor = byId[cursor]?.afterScheduleId
        hops++
    }
    return false
}

@Composable
private fun kindLabel(kind: String): String = stringResource(
    when (kind) {
        Schedule.KIND_WEEKLY -> R.string.schedule_kind_weekly
        Schedule.KIND_MONTHLY -> R.string.schedule_kind_monthly
        else -> R.string.schedule_kind_daily
    },
)

private fun weekdayShort(isoDay: Int): String =
    DayOfWeek.of(isoDay).getDisplayName(TextStyle.NARROW, Locale.getDefault())

private fun formatTime(epochMs: Long, zone: ZoneId): String =
    Instant.ofEpochMilli(epochMs).atZone(zone).format(TIME_OF_DAY)

@Composable
private fun formatNextRun(serverNow: Long, nextAt: Long, zone: ZoneId): String =
    relativeDateTimeLabel(nextAt, serverNow, zone)

/**
 * 行内日期语法（205）：今天 / 明天 / 昨天 / 周四（±6 天）/ 12月6日（更远）。
 * 一律带 HH:mm，不出现 2026/11/26 这种带年份的短日期。
 */
@Composable
private fun relativeDateTimeLabel(epochMs: Long, serverNow: Long, zone: ZoneId): String {
    val today = Instant.ofEpochMilli(serverNow).atZone(zone).toLocalDate()
    val at = Instant.ofEpochMilli(epochMs).atZone(zone)
    val date = at.toLocalDate()
    val time = at.format(TIME_OF_DAY)
    val locale = Locale.getDefault()
    val days = ChronoUnit.DAYS.between(today, date)
    val day = when {
        days == 0L -> stringResource(R.string.schedule_today)
        days == 1L -> stringResource(R.string.schedule_tomorrow)
        days == -1L -> stringResource(R.string.schedule_yesterday)
        abs(days) < 7L -> date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
        locale.language == "zh" -> date.format(DateTimeFormatter.ofPattern("M月d日", locale))
        locale.language == "ru" -> date.format(DateTimeFormatter.ofPattern("d MMM", locale))
        else -> date.format(DateTimeFormatter.ofPattern("MMM d", locale))
    }
    return "$day $time"
}

@Composable
private fun triggerText(
    schedule: Schedule,
    zone: ZoneId,
    upstreamTitle: String? = null,
): String = when {
    schedule.isAfterTrigger -> upstreamTitle?.let {
        stringResource(R.string.schedule_trigger_upstream, it)
    } ?: stringResource(R.string.schedule_trigger_after)
    else -> when (schedule.kind) {
        Schedule.KIND_WEEKLY -> stringResource(
            R.string.schedule_trigger_weekdays,
            schedule.weekdayList
                .sorted()
                .joinToString(", ") { weekdayShort(it) },
            schedule.atTime ?: schedule.nextAt?.let { formatTime(it, zone) } ?: "--:--",
        )
        Schedule.KIND_MONTHLY -> stringResource(
            R.string.schedule_trigger_monthly,
            schedule.monthDay ?: 1,
            schedule.atTime ?: schedule.nextAt?.let { formatTime(it, zone) } ?: "--:--",
        )
        Schedule.KIND_INTERVAL -> {
            val ms = schedule.intervalMs ?: 0L
            val minutes = ms / 60_000L
            if (minutes >= 60 && minutes % 60 == 0L) {
                stringResource(R.string.schedule_trigger_interval, stringResource(R.string.schedule_interval_hours, minutes / 60))
            } else {
                stringResource(R.string.schedule_trigger_interval, stringResource(R.string.schedule_interval_minutes, minutes))
            }
        }
        Schedule.KIND_LOGON -> stringResource(R.string.schedule_trigger_logon)
        Schedule.KIND_ONCE -> stringResource(R.string.schedule_trigger_once)
        else -> stringResource(
            R.string.schedule_trigger_daily,
            schedule.atTime ?: schedule.nextAt?.let { formatTime(it, zone) } ?: "--:--",
        )
    }
}

@Composable
private fun lastRunText(
    schedule: Schedule,
    zone: ZoneId,
    runsState: ScheduleRunsState?,
    serverNow: Long,
): String {
    // 优先用最新一条 run 记录：Agent 例程的 lastResult/lastRunAt 可能不更新，
    // 而运行历史里已经有 success/failed/timeout。
    val latest = runsState?.runs?.firstOrNull()
    if (latest != null) {
        val time = relativeDateTimeLabel(latest.startedAt, serverNow, zone)
        val status = runStatusLabel(latest.status)
        val duration = latest.durationMs
            ?: latest.finishedAt?.let { it - latest.startedAt }
        val durationText = duration?.takeIf { it > 0 }?.let { ms ->
            stringResource(R.string.schedule_detail_duration, formatDuration(ms))
        }
        return listOfNotNull("$time · $status", durationText).joinToString(" · ")
    }
    // 没有 run 记录：退回 Windows 字段（lastRunAt + lastResult 语义映射）。
    val at = schedule.lastRunAt ?: return stringResource(R.string.schedule_status_not_run)
    val time = relativeDateTimeLabel(at, serverNow, zone)
    val result = schedule.lastResult
    val status = when {
        result == null -> stringResource(R.string.schedule_status_not_run)
        result == 0L -> stringResource(R.string.schedule_status_success)
        result == WIN_TASK_RUNNING -> stringResource(R.string.schedule_run_status_running)
        result == WIN_TASK_NEVER_RUN -> stringResource(R.string.schedule_status_not_run)
        result == WIN_TASK_STOPPED || result == WIN_TASK_TERMINATED ->
            stringResource(R.string.schedule_status_stopped)
        else -> stringResource(
            R.string.schedule_status_failed_reason,
            stringResource(R.string.schedule_status_failed),
            windowsFailureReason(result, includeExitCode = false),
        )
    }
    return "$time · $status"
}

private fun formatDuration(ms: Long): String = when {
    ms < 60_000 -> "${ms / 1000}s"
    ms < 3_600_000 -> "${ms / 60_000}m"
    else -> "${ms / 3_600_000}h"
}
