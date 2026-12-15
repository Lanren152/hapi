package app.hapi.companion

import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import java.io.File
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.fillMaxSize
import app.hapi.protocol.wire.SendMessageRequest
import app.hapi.protocol.wire.SpawnSessionRequest
import app.hapi.protocol.wire.SessionReadStateRequest
import app.hapi.data.sse.SseSubscriptionKey
import app.hapi.data.sse.reconnectNotice
import app.hapi.companion.ui.components.LocalPageTransitionSettled
import app.hapi.companion.ui.components.LocalCurrentNavEntryId
import app.hapi.companion.ui.components.LocalHostNavEntryId
import app.hapi.companion.ui.components.LocalPageTransitionStartedAt
import app.hapi.companion.ui.components.LocalPageTransitionDurationMs
import app.hapi.companion.ui.components.LocalPageTransitionIsPop
import app.hapi.companion.ui.components.PlainSurface
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshotFlow
import app.hapi.companion.ui.navigation.hapiPopExit
import app.hapi.companion.ui.navigation.hapiPopEnter
import app.hapi.companion.ui.navigation.hapiExit
import app.hapi.companion.ui.navigation.hapiEnter
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.hapi.companion.di.AppGraph
import app.hapi.companion.di.HubGraph
import app.hapi.companion.di.LocalAppGraph
import app.hapi.companion.di.viewModelFactory
import app.hapi.companion.feature.chat.ChatMedia
import app.hapi.companion.feature.chat.ChatHost
import app.hapi.companion.feature.chat.ChatViewModel
import app.hapi.companion.feature.chat.composer.DictationController
import app.hapi.companion.feature.chat.composer.HapiDictationApi
import app.hapi.companion.feature.chat.composer.MediaRecorderDictation
import app.hapi.companion.feature.files.ApiFilesGateway
import app.hapi.companion.feature.files.FileViewerScreen
import app.hapi.companion.feature.files.FileViewerStrings
import app.hapi.companion.feature.files.FileViewerViewModel
import app.hapi.companion.feature.files.DirectorySortPrefs
import app.hapi.companion.feature.files.FilePaths
import app.hapi.companion.feature.files.FilesScreen
import app.hapi.companion.feature.files.FilesStrings
import app.hapi.companion.feature.files.FilesViewModel
import app.hapi.companion.feature.files.ViewerMode
import app.hapi.companion.feature.home.HomeScreen
import app.hapi.companion.feature.newsession.ApiNewSessionGateway
import app.hapi.companion.feature.newsession.NewSessionPrefs
import app.hapi.companion.feature.newsession.NewSessionScreen
import app.hapi.companion.feature.newsession.NewSessionStrings
import app.hapi.companion.feature.newsession.NewSessionViewModel
import app.hapi.companion.feature.pairing.ManualEntryScreen
import app.hapi.companion.feature.pairing.PairingScreen
import app.hapi.companion.feature.pairing.PairingUiState
import app.hapi.companion.feature.pairing.PairingViewModel
import app.hapi.companion.feature.pairing.QrScanScreen
import app.hapi.companion.feature.scratchlist.ContentResolverAttachmentImporter
import app.hapi.companion.feature.scratchlist.ScratchlistMedia
import app.hapi.companion.feature.scratchlist.ScratchlistScreen
import app.hapi.companion.feature.scratchlist.ScratchlistViewModel
import app.hapi.companion.feature.schedule.RoutineChatPrefs
import app.hapi.companion.feature.schedule.butlerSchedulePreamble
import app.hapi.companion.feature.schedule.RoutineContextCard
import app.hapi.companion.feature.schedule.RoutineMissing
import app.hapi.companion.feature.schedule.RoutineTargetPrompt
import app.hapi.companion.feature.schedule.ScheduleScreen
import app.hapi.companion.feature.schedule.ScheduleViewModel
import app.hapi.companion.feature.schedule.SessionPickerDialog
import app.hapi.companion.feature.schedule.followUpPreamble
import app.hapi.companion.feature.schedule.routinePreamble
import app.hapi.companion.feature.sessions.SessionListViewModel
import app.hapi.companion.feature.settings.SettingsScreen
import app.hapi.companion.feature.settings.SettingsViewModel
import app.hapi.companion.feature.settings.StorageScreen
import app.hapi.companion.feature.settings.StorageViewModel
import app.hapi.companion.feature.settings.ProviderQuota
import app.hapi.companion.feature.settings.UsageScreen
import app.hapi.companion.feature.settings.UsageViewModel
import app.hapi.data.auth.AuthTerminalReason
import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"

    /**
     * Read-only chat (B-M2d2); optional message target for cross-session search.
     * `routineId/routineMode`（2026-11-24）：从例程管家进入时带上当前例程上下文。
     */
    const val CHAT = "chat/{sessionId}?messageId={messageId}&routineId={routineId}&routineMode={routineMode}"

    fun chat(
        sessionId: String,
        messageId: String? = null,
        routineId: String? = null,
        routineMode: String? = null,
    ): String {
        val params = buildList {
            if (!messageId.isNullOrBlank()) add("messageId=" + android.net.Uri.encode(messageId))
            if (!routineId.isNullOrBlank()) add("routineId=" + android.net.Uri.encode(routineId))
            if (!routineMode.isNullOrBlank()) add("routineMode=" + android.net.Uri.encode(routineMode))
        }
        return "chat/$sessionId" + if (params.isEmpty()) "" else "?" + params.joinToString("&")
    }

    /** Session files browser (B-M4c): Changes / Browse / Search tabs. */
    const val FILES = "chat/{sessionId}/files"

    fun files(sessionId: String) = "chat/$sessionId/files"

    /**
     * File viewer (B-M4c). `path` is base64url (no padding) so slashes and
     * specials survive the route pattern — the web twin does the same
     * (`encodeBase64` in `files.tsx`). `staged` picks the diff side, `mode`
     * (`diff`/`file`) the initial mode, `line` a citation line hint.
     */
    const val FILE_VIEWER = "chat/{sessionId}/file?path={path}&staged={staged}&mode={mode}&line={line}"

    fun fileViewer(
        sessionId: String,
        path: String,
        staged: Boolean? = null,
        mode: String? = null,
        line: Int? = null,
    ): String = buildString {
        append("chat/").append(sessionId).append("/file?path=").append(encodeFilePath(path))
        staged?.let { append("&staged=").append(it) }
        mode?.let { append("&mode=").append(it) }
        line?.let { append("&line=").append(it) }
    }

    fun encodeFilePath(path: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(path.toByteArray(Charsets.UTF_8))

    fun decodeFilePath(encoded: String): String? = try {
        String(Base64.getUrlDecoder().decode(encoded), Charsets.UTF_8)
    } catch (_: IllegalArgumentException) {
        null
    }

    /** Per-session scratchlist workbench (B-M4d), pushed above its chat. */
    const val SCRATCHLIST = "chat/{sessionId}/scratchlist"

    fun scratchlist(sessionId: String) = "chat/$sessionId/scratchlist"

    /** New-session form (B-M3d); optional machine preselect. */
    const val NEW_SESSION = "newSession?machineId={machineId}"

    fun newSession(machineId: String? = null) =
        if (machineId == null) "newSession" else "newSession?machineId=$machineId"

    /** Nested pairing graph (landing ⇄ scan ⇄ manual share one ViewModel). */
    const val PAIRING = "pairing"
    const val PAIRING_LANDING = "pairing/landing"
    const val PAIRING_SCAN = "pairing/scan"
    const val PAIRING_MANUAL = "pairing/manual"

    /** Settings scaffold + owner-only dashboards (B-M4e). */
    /** 设置。可选 page 深链：目前支持 `orchestration`（子会话设置）。 */
    const val SETTINGS = "settings?page={page}"

    fun settings(page: String? = null): String =
        if (page.isNullOrBlank()) "settings" else "settings?page=$page"
    const val SETTINGS_USAGE = "settings/usage"
    const val SETTINGS_STORAGE = "settings/storage"

    /**
     * 每日日程 / 例程中心（2026-11-24）；openId 打开详情，edit=true 直接开表单，
     * diagnose=true 打开详情后直接弹失败诊断的会话选择器。
     */
    const val SCHEDULE = "schedule?openId={openId}&edit={edit}&diagnose={diagnose}"

    fun schedule(openId: String? = null, edit: Boolean = false, diagnose: Boolean = false): String {
        val params = buildList {
            if (!openId.isNullOrBlank()) add("openId=${android.net.Uri.encode(openId)}")
            if (edit) add("edit=true")
            if (diagnose) add("diagnose=true")
        }
        return if (params.isEmpty()) "schedule" else "schedule?" + params.joinToString("&")
    }

    /** 例程会话（2026-11-24 P3）：上下文卡 + 与目标会话的持续对话。 */
    const val ROUTINE_CHAT = "routine_chat/{scheduleId}"

    fun routineChat(scheduleId: String): String = "routine_chat/$scheduleId"
}

/**
 * Root navigation: `pairing` (start when no active hub) ⇄ `home` (session
 * list) → `chat/{sessionId}`. Reacts to the graph's cross-cutting flows —
 * terminal auth events and active-hub removal route back to pairing (with an
 * explanatory banner), pending `hapicompanion://bind` deep links route to the
 * pairing confirm card, and a hub switch pops any open chat (its session
 * belongs to the previous hub).
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HapiNavigation() {
    val graph = LocalAppGraph.current
    val ready by graph.ready.collectAsState()
    if (!ready) {
        // Sub-frame gap while the persisted hub roster loads.
        PlainSurface(
            color = androidx.compose.material3.MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxSize(),
        ) {}
        return
    }

    val navController = rememberNavController()
    val registryState by graph.hubRegistry.state.collectAsState()
    val activeHubGraph by graph.activeHubGraph.collectAsState()
    val activeHubGroupKey by graph.activeHubGroupKey.collectAsState()
    val startDestination = remember {
        if (graph.hubRegistry.activeHubUrl == null) Routes.PAIRING else Routes.HOME
    }

    // Silent re-auth gave up for good: back to pairing, with the reason.
    val terminalContext = LocalContext.current
    LaunchedEffect(navController, terminalContext) {
        graph.authTerminals.collect { terminal ->
            if (terminal.hubUrl == graph.hubRegistry.activeHubUrl) {
                graph.pairingNotice.value = terminalContext.getString(terminalNoticeRes(terminal.reason))
                navController.navigateClearingBackStack(Routes.PAIRING)
            }
        }
    }

    // A bind deep link arrived (cold start or onNewIntent): surface the
    // pairing screen; the landing destination consumes the link itself.
    val pendingBind by graph.pendingBindLink.collectAsState()
    LaunchedEffect(pendingBind) {
        if (pendingBind != null) {
            // 已经在配对页时不要再重建一次配对图（2026-11-11）：重建会换掉
            // PairingViewModel，预填卡片刚写进旧实例就随它一起没了，表现为
            // 「点了配对链接没反应」。
            val onPairing = navController.currentDestination
                ?.hierarchy?.any { it.route == Routes.PAIRING } == true
            if (!onPairing) {
                navController.navigateClearingBackStack(Routes.PAIRING)
            }
        }
    }

    // A push notification was tapped (B-M4a): open that session's chat over
    // home. Multi-hub caveat: the payload names no hub, so the chat opens
    // against the ACTIVE hub — for a session living on another paired hub the
    // screen shows its not-found state (the workers, by contrast, do resolve
    // across hubs; see PushActionRunner). Unpaired app: ignore.
    // 系统分享进来：先回到会话列表，那里会弹出「选择会话」页。
    val pendingShareIntake by graph.pendingShare.collectAsState()
    LaunchedEffect(pendingShareIntake) {
        if (pendingShareIntake == null) return@LaunchedEffect
        if (graph.hubRegistry.activeHubUrl == null) return@LaunchedEffect
        navController.navigate(Routes.HOME) {
            popUpTo(Routes.HOME) { inclusive = false }
            launchSingleTop = true
        }
    }

    val pendingOpenSession by graph.pendingOpenSessionId.collectAsState()
    LaunchedEffect(pendingOpenSession) {
        val sessionId = pendingOpenSession ?: return@LaunchedEffect
        graph.pendingOpenSessionId.value = null
        if (graph.hubRegistry.activeHubUrl != null) {
            navController.navigate(Routes.chat(sessionId)) {
                // Keep the stack shallow: back always lands on the list.
                popUpTo(Routes.HOME)
                launchSingleTop = true
            }
        }
    }

    val pendingOpenSchedule by graph.pendingOpenSchedule.collectAsState()
    LaunchedEffect(pendingOpenSchedule) {
        val tick = pendingOpenSchedule ?: return@LaunchedEffect
        graph.pendingOpenSchedule.value = null
        val openId = graph.pendingOpenScheduleId.value
        graph.pendingOpenScheduleId.value = null
        val diagnose = openId != null && graph.pendingDiagnoseScheduleId.value == openId
        graph.pendingDiagnoseScheduleId.value = null
        if (graph.hubRegistry.activeHubUrl != null) {
            navController.navigate(Routes.schedule(openId, diagnose = diagnose)) {
                // 从任何一页点日程通知都落到日程页；返回键回上一页。
                launchSingleTop = true
            }
        }
    }

    val pendingNewSession by graph.pendingNewSession.collectAsState()
    LaunchedEffect(pendingNewSession) {
        val token = pendingNewSession ?: return@LaunchedEffect
        graph.pendingNewSession.value = null
        if (graph.hubRegistry.activeHubUrl != null) {
            navController.navigate(Routes.newSession()) {
                // 从任何一页点「新对话」都落到同一个地方：返回键回到会话列表。
                popUpTo(Routes.HOME)
                launchSingleTop = true
            }
        }
    }

    HandleActiveHubNavigation(navController, registryState.activeHubUrl, activeHubGroupKey)

    PageTransitionProvider(navController) {
    NavHost(
        navController = navController,
        startDestination = startDestination,
        // 微信式横推（2026-10-09，见 ui/navigation/NavTransitions.kt）：
        // 之前是 Navigation 默认的 700ms 交叉淡化，慢且没有方向感。
        enterTransition = { hapiEnter() },
        exitTransition = { hapiExit() },
        popEnterTransition = { hapiPopEnter() },
        popExitTransition = { hapiPopExit() },
    ) {
        composable(Routes.HOME) { entry ->
            val activeHubUrl = registryState.activeHubUrl ?: return@composable
            val hubGraph = activeHubGraph ?: return@composable
            WithNavTransitionState(entry.id) {
            val scope = rememberCoroutineScope()
            val scheduleRows by hubGraph.scheduleStore.schedules.collectAsState()
            val butlerSessionId by hubGraph.scheduleButler.sessionId.collectAsState()
            val runSessionIds by hubGraph.scheduleStore.runSessionIds.collectAsState()
            val sessionTags = remember(scheduleRows, butlerSessionId, runSessionIds) {
                app.hapi.companion.feature.sessions.buildSessionTags(
                    scheduleRows,
                    butlerSessionId,
                    runSessionIds,
                )
            }
            val holder = viewModel<SessionListViewModelHolder>(
                key = "sessions",
                factory = viewModelFactory {
                    SessionListViewModelHolder(graph.sessionTreePrefs) { hubKey ->
                        graph.sessionListOrderPrefs(hubKey)
                    }
                },
            )
            // launchSingleTop：同一会话连点两下不会压第二层聊天页、也不重播转场。
            HomeScreen(
                viewModel = holder.forHub(hubGraph),
                activeHubUrl = activeHubUrl,
                pairedHubs = registryState.hubs,
                activeHubGroupKey = activeHubGroupKey,
                routeGroupOf = graph::routeGroupOf,
                // 手动选 Hub/线路 = 暂停自动选线，直到设置里重新打开。
                onSwitchHub = { hub ->
                    scope.launch {
                        if (hub != activeHubUrl) {
                            graph.hubRegistry.setActiveHub(hub)
                            graph.hubRouteStore.setAutoEnabled(false)
                        }
                    }
                },
                onPairAnotherHub = { navController.navigate(Routes.PAIRING) },
                onSignOut = { scope.launch { graph.signOut(activeHubUrl) } },
                // launchSingleTop：同一会话连点两下不会压第二层聊天页、也不重播转场。
                onOpenSession = { sessionId ->
                    scope.launch { hubGraph.messageWindows.open(sessionId) }
                    navController.navigate(Routes.chat(sessionId)) { launchSingleTop = true }
                },
                onOpenSessionAt = { sessionId, messageId ->
                    scope.launch { hubGraph.messageWindows.open(sessionId) }
                    navController.navigate(Routes.chat(sessionId, messageId)) { launchSingleTop = true }
                },
                onNewSession = { navController.navigate(Routes.newSession()) },
                onOpenSettings = { navController.navigate(Routes.settings()) },
                onOpenSchedule = { navController.navigate(Routes.schedule()) },
                onOpenOrchestrationSettings = { navController.navigate(Routes.settings("orchestration")) },
                sessionTags = sessionTags,
            )
            }
        }

        composable(
            route = Routes.SCHEDULE,
            arguments = listOf(
                navArgument("openId") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("edit") { type = NavType.BoolType; defaultValue = false },
                navArgument("diagnose") { type = NavType.BoolType; defaultValue = false },
            ),
        ) { entry ->
            val hubGraph = activeHubGraph ?: return@composable
            WithNavTransitionState(entry.id) {
            val directoryLookupError = LocalContext.current.getString(R.string.directory_browser_error)
            val holder = viewModel<ScheduleViewModelHolder>(
                key = "schedule:${hubGraph.hubUrl}",
                factory = viewModelFactory {
                    ScheduleViewModelHolder(hubGraph, directoryLookupError)
                },
            )
            ScheduleScreen(
                viewModel = holder.viewModel,
                offline = remember(hubGraph.sseEngine) {
                    hubGraph.sseEngine
                        .connectionState(SseSubscriptionKey.Global)
                        .map { it.outageStartedAtMs != null }
                        .distinctUntilChanged()
                },
                onBack = { navController.popBackStack() },
                onOpenSession = { sessionId -> navController.navigate(Routes.chat(sessionId)) },
                onOpenRoutineChat = { schedule -> navController.navigate(Routes.routineChat(schedule.id)) },
                onOpenButlerChat = { schedule ->
                    val butlerId = hubGraph.scheduleButler.sessionId.value
                    if (butlerId != null) {
                        navController.navigate(
                            Routes.chat(butlerId, routineId = schedule.id, routineMode = "modify"),
                        )
                    } else {
                        navController.navigate(Routes.routineChat(schedule.id))
                    }
                },
                onOpenButlerFollowUp = { schedule ->
                    val butlerId = hubGraph.scheduleButler.sessionId.value
                    if (butlerId != null) {
                        navController.navigate(
                            Routes.chat(butlerId, routineId = schedule.id, routineMode = "followup"),
                        )
                    }
                },
                initialOpenId = entry.arguments?.getString("openId"),
                initialEdit = entry.arguments?.getBoolean("edit") ?: false,
                initialDiagnose = entry.arguments?.getBoolean("diagnose") ?: false,
            )
            }
        }

        composable(
            route = Routes.ROUTINE_CHAT,
            arguments = listOf(navArgument("scheduleId") { type = NavType.StringType }),
        ) { entry ->
            val scheduleId = entry.arguments?.getString("scheduleId") ?: return@composable
            val hubGraph = activeHubGraph ?: return@composable
            WithNavTransitionState(entry.id) {
            val schedules by hubGraph.scheduleStore.schedules.collectAsState()
            LaunchedEffect(scheduleId) {
                if (schedules.none { it.id == scheduleId }) hubGraph.scheduleStore.refresh()
            }
            val schedule = schedules.firstOrNull { it.id == scheduleId }
            val appContext = LocalContext.current.applicationContext
            val scope = rememberCoroutineScope()
            val routinePrefs = remember(appContext) { RoutineChatPrefs(appContext) }
            val backToList = {
                if (!navController.popBackStack()) {
                    navController.navigate(Routes.HOME) { popUpTo(0) }
                }
            }
            if (schedule == null) {
                RoutineMissing(onBack = backToList)
                return@WithNavTransitionState
            }
            var localTarget by remember(scheduleId) { mutableStateOf<String?>(null) }
            val target = schedule.targetSessionId ?: localTarget ?: routinePrefs.get(schedule.id)
            if (target == null) {
                val allSessions by hubGraph.sessionStore.sessions.collectAsState()
                var pickerOpen by remember { mutableStateOf(false) }
                if (pickerOpen) {
                    SessionPickerDialog(
                        sessions = allSessions,
                        onDismiss = { pickerOpen = false },
                        onPick = { session ->
                            pickerOpen = false
                            routinePrefs.set(schedule.id, session.id)
                            localTarget = session.id
                        },
                    )
                }
                RoutineTargetPrompt(
                    schedule = schedule,
                    onChoose = { pickerOpen = true },
                    onBack = backToList,
                )
                return@WithNavTransitionState
            }
            DisposableEffect(target) {
                graph.openChatSessionId.value = target
                onDispose {
                    if (graph.openChatSessionId.value == target) {
                        graph.openChatSessionId.value = null
                    }
                }
            }
            val holder = viewModel<ChatViewModelHolder>(
                key = "routine-chat:${hubGraph.hubUrl}:$target",
                factory = viewModelFactory { ChatViewModelHolder(hubGraph, target, appContext) },
            )
            ChatHost(
                viewModel = holder.viewModel,
                onBusyChange = graph::setChatBusy,
                media = remember(hubGraph, target) {
                    ChatMedia(
                        imageLoader = hubGraph.imageLoader,
                        markdownImageLoader = hubGraph.markdownImageLoader,
                        generatedImageUrl = { imageId -> hubGraph.generatedImageUrl(target, imageId) },
                        fetchBytes = { imageId -> hubGraph.fetchGeneratedMedia(target, imageId) },
                        fetchBytesProgress = { imageId, onProgress ->
                            hubGraph.fetchGeneratedMedia(target, imageId, onProgress)
                        },
                        streamHeaders = { hubGraph.mediaStreamHeaders() },
                        fetchSize = { imageId -> hubGraph.fetchGeneratedMediaSize(target, imageId) },
                        mediaStore = hubGraph.downloadedMedia,
                        sharedFiles = hubGraph.sharedFiles,
                        streamBytes = { imageId, sink, onProgress ->
                            hubGraph.streamGeneratedMediaTo(target, imageId, sink, onProgress)
                        },
                    )
                },
                onBack = backToList,
                onNavigateToSession = { supersededId -> navController.navigate(Routes.chat(supersededId)) },
                onOpenSession = { id -> navController.navigate(Routes.chat(id)) },
                dictation = holder.dictation,
                onOpenFiles = { navController.navigate(Routes.files(target)) },
                onOpenFile = { path, line ->
                    navController.navigate(Routes.fileViewer(target, path, mode = "file", line = line))
                },
                onOpenScratchlist = { navController.navigate(Routes.scratchlist(target)) },
                routineHeader = {
                    RoutineContextCard(
                        schedule = schedule,
                        onOpenConfig = {
                            navController.navigate(Routes.schedule(schedule.id)) { launchSingleTop = true }
                        },
                        onEdit = {
                            navController.navigate(Routes.schedule(schedule.id, edit = true)) { launchSingleTop = true }
                        },
                        onRunNow = {
                            scope.launch {
                                runCatching { hubGraph.scheduleStore.runNow(schedule.id) }
                                    .onSuccess {
                                        Toast.makeText(
                                            appContext,
                                            appContext.getString(R.string.schedule_run_started),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                    .onFailure {
                                        Toast.makeText(
                                            appContext,
                                            appContext.getString(R.string.schedule_run_start_failed),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                            }
                        },
                    )
                },
                routinePreamble = routinePreamble(schedule),
            )
            }
        }

        composable(
            route = Routes.SETTINGS,
            arguments = listOf(
                navArgument("page") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { entry ->
            val hubGraph = activeHubGraph ?: return@composable
            WithNavTransitionState(entry.id) {
            val holder = viewModel<SettingsViewModelHolder>(
                key = "settings:${hubGraph.hubUrl}",
                factory = viewModelFactory { SettingsViewModelHolder(graph, hubGraph) },
            )
            val routeAuto by graph.hubRouteStore.state.collectAsState()
            val routeHealth by graph.routeHealth.collectAsState()
            SettingsScreen(
                viewModel = holder.viewModel,
                onOpenUsage = { navController.navigate(Routes.SETTINGS_USAGE) },
                onOpenStorage = { navController.navigate(Routes.SETTINGS_STORAGE) },
                onBack = { navController.popBackStack() },
                mediaStore = hubGraph.downloadedMedia,
                sharedFileStore = hubGraph.sharedFiles,
                onClearMedia = { hubGraph.clearMediaCaches() },
                initialPage = entry.arguments?.getString("page"),
                routeAutoEnabled = routeAuto.autoEnabled,
                onRouteAutoChange = graph::setAutoRouteEnabled,
                routeHealth = routeHealth,
                onRouteCheck = graph::requestRouteCheck,
            )
            }
        }

        composable(Routes.SETTINGS_USAGE) { entry ->
            val hubGraph = activeHubGraph ?: return@composable
            WithNavTransitionState(entry.id) {
            val holder = viewModel<UsageViewModelHolder>(
                key = "settingsUsage:${hubGraph.hubUrl}",
                factory = viewModelFactory { UsageViewModelHolder(hubGraph) },
            )
            UsageScreen(
                viewModel = holder.viewModel,
                onBack = { navController.popBackStack() },
            )
            }
        }

        composable(Routes.SETTINGS_STORAGE) { entry ->
            val hubGraph = activeHubGraph ?: return@composable
            WithNavTransitionState(entry.id) {
            val holder = viewModel<StorageViewModelHolder>(
                key = "settingsStorage:${hubGraph.hubUrl}",
                factory = viewModelFactory { StorageViewModelHolder(hubGraph) },
            )
            StorageScreen(
                viewModel = holder.viewModel,
                onBack = { navController.popBackStack() },
            )
            }
        }

        composable(
            route = Routes.CHAT,
            arguments = listOf(
                navArgument("sessionId") { type = NavType.StringType },
                navArgument("messageId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("routineId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("routineMode") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            val sessionId = entry.arguments?.getString("sessionId") ?: return@composable
            val initialJumpMessageId = entry.arguments?.getString("messageId")
            val routineId = entry.arguments?.getString("routineId")
            val routineMode = entry.arguments?.getString("routineMode")
            val hubGraph = activeHubGraph ?: return@composable
            val appContext = LocalContext.current.applicationContext
            val schedules by hubGraph.scheduleStore.schedules.collectAsState()
            val routineSchedule = routineId?.let { id -> schedules.firstOrNull { it.id == id } }
            val butlerSessionId by hubGraph.scheduleButler.sessionId.collectAsState()
            val runSessionIds by hubGraph.scheduleStore.runSessionIds.collectAsState()
            val sessionTag = remember(schedules, butlerSessionId, runSessionIds, sessionId) {
                app.hapi.companion.feature.sessions.buildSessionTags(
                    schedules,
                    butlerSessionId,
                    runSessionIds,
                )[sessionId]
            }
            LaunchedEffect(routineId) {
                if (routineId != null && routineSchedule == null) {
                    hubGraph.scheduleStore.refresh()
                }
            }
            val chatScope = rememberCoroutineScope()

            // Feed the FCM suppress-when-open rule: while this chat is on
            // screen, its session's pushes stay silent (SSE already shows
            // them). The guard on dispose handles enter-before-exit ordering
            // during supersede navigation (chat B composes before A leaves).
            DisposableEffect(sessionId) {
                graph.openChatSessionId.value = sessionId
                onDispose {
                    if (graph.openChatSessionId.value == sessionId) {
                        graph.openChatSessionId.value = null
                    }
                }
            }
            val holder = viewModel<ChatViewModelHolder>(
                key = "chat:${hubGraph.hubUrl}:$sessionId",
                factory = viewModelFactory { ChatViewModelHolder(hubGraph, sessionId, appContext) },
            )
            // 转场是否结束：聊天页据此决定哪一帧才开始合成正文。
            val chatTransition = this.transition
            val chatTransitionSettled by androidx.compose.runtime.produceState(
                initialValue = chatTransition.currentState == chatTransition.targetState,
                chatTransition,
            ) {
                value = chatTransition.currentState == chatTransition.targetState
                snapshotFlow { chatTransition.currentState == chatTransition.targetState }
                    .collect { value = it }
            }
            WithNavTransitionState(entry.id) {
            ChatHost(
                enterSettled = chatTransitionSettled,
                onOpenOrchestrationSettings = { navController.navigate(Routes.settings("orchestration")) },
                initialJumpMessageId = initialJumpMessageId,
                onBusyChange = graph::setChatBusy,
                viewModel = holder.viewModel,
                media = remember(hubGraph, sessionId) {
                    ChatMedia(
                        imageLoader = hubGraph.imageLoader,
                        markdownImageLoader = hubGraph.markdownImageLoader,
                        generatedImageUrl = { imageId -> hubGraph.generatedImageUrl(sessionId, imageId) },
                        fetchBytes = { imageId -> hubGraph.fetchGeneratedMedia(sessionId, imageId) },
                        fetchBytesProgress = { imageId, onProgress ->
                            hubGraph.fetchGeneratedMedia(sessionId, imageId, onProgress)
                        },
                        streamHeaders = { hubGraph.mediaStreamHeaders() },
                        fetchSize = { imageId -> hubGraph.fetchGeneratedMediaSize(sessionId, imageId) },
                        mediaStore = hubGraph.downloadedMedia,
                        sharedFiles = hubGraph.sharedFiles,
                        streamBytes = { imageId, sink, onProgress ->
                            hubGraph.streamGeneratedMediaTo(sessionId, imageId, sink, onProgress)
                        },
                    )
                },
                onBack = {
                    // 归档会话等场景下栈里可能没有上一页，popBackStack 返回 false，
                    // 系统就会把 App 退掉。这里兜底回会话列表（2026-11-02 曹大人提）。
                    if (!navController.popBackStack()) {
                        navController.navigate(Routes.HOME) { popUpTo(0) }
                    }
                },
                onOpenSession = { id -> navController.navigate(Routes.chat(id)) },
                onNavigateToSession = { supersededId ->
                    // Resume/reopen handed the conversation to a different id:
                    // replace this chat entry with the superseding session.
                    navController.navigate(Routes.chat(supersededId)) {
                        popUpTo(Routes.CHAT) { inclusive = true }
                    }
                },
                dictation = holder.dictation,
                onOpenFiles = { navController.navigate(Routes.files(sessionId)) },
                onOpenFile = { path, line ->
                    // Chat citations open full mode; the cited line renders as
                    // a hint chip (no per-line highlight — B-M4c trade-off).
                    navController.navigate(Routes.fileViewer(sessionId, path, mode = "file", line = line))
                },
                onOpenScratchlist = { navController.navigate(Routes.scratchlist(sessionId)) },
                routineHeader = if (routineSchedule != null && routineMode == "modify") {
                    {
                        RoutineContextCard(
                            schedule = routineSchedule,
                            onOpenConfig = {
                                navController.navigate(Routes.schedule(routineSchedule.id)) {
                                    launchSingleTop = true
                                }
                            },
                            onEdit = {
                                navController.navigate(Routes.schedule(routineSchedule.id, edit = true)) {
                                    launchSingleTop = true
                                }
                            },
                            onRunNow = {
                                chatScope.launch {
                                    runCatching { hubGraph.scheduleStore.runNow(routineSchedule.id) }
                                        .onSuccess {
                                            Toast.makeText(
                                                appContext,
                                                appContext.getString(R.string.schedule_run_started),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                        .onFailure {
                                            Toast.makeText(
                                                appContext,
                                                appContext.getString(R.string.schedule_run_start_failed),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                }
                            },
                        )
                    }
                } else {
                    null
                },
                routinePreamble = routineSchedule
                    ?.takeIf { routineMode == "modify" }
                    ?.let { butlerSchedulePreamble(it) },
                initialDraft = routineSchedule
                    ?.takeIf { routineMode == "followup" }
                    ?.let { followUpPreamble(it) },
                sessionTag = sessionTag,
            )
            }
        }

        composable(
            route = Routes.FILES,
            arguments = listOf(navArgument("sessionId") { type = NavType.StringType }),
        ) { entry ->
            val sessionId = entry.arguments?.getString("sessionId") ?: return@composable
            val hubGraph = activeHubGraph ?: return@composable
            WithNavTransitionState(entry.id) {
            val filesContext = LocalContext.current
            val holder = viewModel<FilesViewModelHolder>(
                key = "files:${hubGraph.hubUrl}:$sessionId",
                factory = viewModelFactory {
                    FilesViewModelHolder(
                        hubGraph,
                        sessionId,
                        filesStrings(filesContext),
                        graph.directorySortPrefs,
                    )
                },
            )
            // 绝对路径跟着会话 metadata 走；聊天页已经加载过详情时同步就有值。
            val sessionDetail by hubGraph.sessionStore
                .sessionDetail(sessionId)
                .collectAsState(initial = hubGraph.sessionStore.currentDetail(sessionId))
            LaunchedEffect(sessionId) {
                if (hubGraph.sessionStore.currentDetail(sessionId) == null) {
                    runCatching { hubGraph.sessionStore.loadSessionDetail(sessionId) }
                }
            }
            // 「添加到对话框」复用下面聊天页的 ViewModel，引用直接落进当前草稿。
            val chatEntry = remember(entry) {
                runCatching { navController.getBackStackEntry(Routes.CHAT) }.getOrNull()
            }
            val appContext = filesContext.applicationContext
            val chatHolder = chatEntry?.let { owner ->
                viewModel<ChatViewModelHolder>(
                    viewModelStoreOwner = owner,
                    key = "chat:${hubGraph.hubUrl}:$sessionId",
                    factory = viewModelFactory { ChatViewModelHolder(hubGraph, sessionId, appContext) },
                )
            }
            FilesScreen(
                viewModel = holder.viewModel,
                offline = remember(hubGraph.sseEngine) {
                    hubGraph.sseEngine
                        .connectionState(SseSubscriptionKey.Global)
                        .map { it.outageStartedAtMs != null }
                        .distinctUntilChanged()
                },
                onBack = { navController.popBackStack() },
                onOpenFile = { path, staged ->
                    navController.navigate(Routes.fileViewer(sessionId, path, staged = staged))
                },
                workspacePath = sessionDetail?.metadata?.path,
                onAddFileToComposer = chatHolder?.let { chat ->
                    { path ->
                        chat.viewModel.insertComposerText(FilePaths.formatFileReference(path))
                        navController.popBackStack()
                    }
                },
            )
            }
        }

        composable(
            route = Routes.FILE_VIEWER,
            arguments = listOf(
                navArgument("sessionId") { type = NavType.StringType },
                navArgument("path") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("staged") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("mode") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("line") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            val sessionId = entry.arguments?.getString("sessionId") ?: return@composable
            val hubGraph = activeHubGraph ?: return@composable
            val encodedPath = entry.arguments?.getString("path") ?: return@composable
            val path = Routes.decodeFilePath(encodedPath) ?: return@composable
            WithNavTransitionState(entry.id) {
            val staged = entry.arguments?.getString("staged")?.toBooleanStrictOrNull()
            val mode = when (entry.arguments?.getString("mode")) {
                "diff" -> ViewerMode.DIFF
                "file" -> ViewerMode.FILE
                else -> null
            }
            val line = entry.arguments?.getString("line")?.toIntOrNull()
            val viewerContext = LocalContext.current
            val holder = viewModel<FileViewerViewModelHolder>(
                key = "file:${hubGraph.hubUrl}:$sessionId:$encodedPath:$staged:$mode",
                factory = viewModelFactory {
                    FileViewerViewModelHolder(
                        hubGraph, sessionId, path, staged, mode, line,
                        fileViewerStrings(viewerContext),
                    )
                },
            )
            FileViewerScreen(
                viewModel = holder.viewModel,
                onBack = { navController.popBackStack() },
            )
            }
        }

        composable(
            route = Routes.SCRATCHLIST,
            arguments = listOf(navArgument("sessionId") { type = NavType.StringType }),
        ) { entry ->
            val sessionId = entry.arguments?.getString("sessionId") ?: return@composable
            val hubGraph = activeHubGraph ?: return@composable
            WithNavTransitionState(entry.id) {
            val appContext = LocalContext.current.applicationContext
            val holder = viewModel<ScratchlistViewModelHolder>(
                key = "scratchlist:${hubGraph.hubUrl}:$sessionId",
                factory = viewModelFactory { ScratchlistViewModelHolder(hubGraph, sessionId, appContext) },
            )
            // "Send to composer" reuses the chat ViewModel of the entry below
            // this route (same holder key + the chat entry as owner), so the
            // inserted text lands in the live composer state, not a stale
            // draft. Guarded: without a chat below, the affordance hides.
            val chatEntry = remember(entry) {
                runCatching { navController.getBackStackEntry(Routes.CHAT) }.getOrNull()
            }
            val chatHolder = chatEntry?.let { owner ->
                viewModel<ChatViewModelHolder>(
                    viewModelStoreOwner = owner,
                    key = "chat:${hubGraph.hubUrl}:$sessionId",
                    factory = viewModelFactory { ChatViewModelHolder(hubGraph, sessionId, appContext) },
                )
            }
            ScratchlistScreen(
                viewModel = holder.viewModel,
                media = remember(hubGraph, sessionId) {
                    ScratchlistMedia(hubGraph.imageLoader) { attachmentId ->
                        hubGraph.scratchlistAttachmentUrl(sessionId, attachmentId)
                    }
                },
                onBack = { navController.popBackStack() },
                onSendToComposer = chatHolder?.let { chat ->
                    { scratchEntry ->
                        chat.viewModel.insertComposerText(scratchEntry.text)
                        navController.popBackStack()
                    }
                },
            )
            }
        }

        composable(
            route = Routes.NEW_SESSION,
            arguments = listOf(
                navArgument("machineId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            val hubGraph = activeHubGraph ?: return@composable
            WithNavTransitionState(entry.id) {
            val machineId = entry.arguments?.getString("machineId")
            val formContext = LocalContext.current
            val holder = viewModel<NewSessionViewModelHolder>(
                key = "newSession:${hubGraph.hubUrl}",
                factory = viewModelFactory {
                    NewSessionViewModelHolder(
                        hubGraph, graph.newSessionPrefs, machineId,
                        newSessionStrings(formContext),
                    )
                },
            )
            NewSessionScreen(
                viewModel = holder.viewModel,
                onBack = { navController.popBackStack() },
                onCreated = { sessionId ->
                    // 分享内容走「新建对话」：建好之后交给聊天页，进去就发出去。
                    graph.pendingShareNewSession.value?.let { payload ->
                        graph.pendingShareNewSession.value = null
                        graph.pendingShareTarget.value = payload
                    }
                    // Navigate-replace: the form pops so back from the new
                    // chat lands on the session list, not a stale form.
                    navController.navigate(Routes.chat(sessionId)) {
                        popUpTo(Routes.HOME)
                        launchSingleTop = true
                    }
                },
            )
            }
        }

        navigation(startDestination = Routes.PAIRING_LANDING, route = Routes.PAIRING) {
            composable(Routes.PAIRING_LANDING) { entry ->
                WithNavTransitionState(entry.id) {
                val viewModel = pairingViewModel(navController, entry)
                val state by viewModel.state.collectAsState()
                val prefill by viewModel.prefill.collectAsState()
                val notice by graph.pairingNotice.collectAsState()

                // Consume the deep link into the shared pairing ViewModel.
                LaunchedEffect(pendingBind) {
                    pendingBind?.let { link ->
                        viewModel.prefillFromLink(link)
                        graph.pendingBindLink.value = null
                    }
                }
                NavigateHomeOnSuccess(navController, state)

                PairingScreen(
                    state = state,
                    prefill = prefill,
                    notice = notice,
                    onDismissNotice = { graph.pairingNotice.value = null },
                    onScanQr = { navController.navigate(Routes.PAIRING_SCAN) },
                    onManualEntry = { navController.navigate(Routes.PAIRING_MANUAL) },
                    onPairPrefill = viewModel::pairFromPrefill,
                    onSwitchToPrefilledHub = viewModel::switchToPrefilledHub,
                    onDismissPrefill = viewModel::dismissPrefill,
                    onDismissError = viewModel::dismissError,
                )
                }
            }

            composable(Routes.PAIRING_SCAN) { entry ->
                WithNavTransitionState(entry.id) {
                val viewModel = pairingViewModel(navController, entry)
                val state by viewModel.state.collectAsState()
                NavigateHomeOnSuccess(navController, state)

                QrScanScreen(
                    state = state,
                    onPairLink = { link -> viewModel.pair(link.hubUrl, link.accessToken) },
                    onManualEntry = { navController.navigate(Routes.PAIRING_MANUAL) },
                    onBack = { navController.popBackStack() },
                    onDismissError = viewModel::dismissError,
                )
                }
            }

            composable(Routes.PAIRING_MANUAL) { entry ->
                WithNavTransitionState(entry.id) {
                val viewModel = pairingViewModel(navController, entry)
                val state by viewModel.state.collectAsState()
                NavigateHomeOnSuccess(navController, state)

                ManualEntryScreen(
                    state = state,
                    onPair = viewModel::pair,
                    onBack = { navController.popBackStack() },
                    onDismissError = viewModel::dismissError,
                )
                }
            }
        }
    }
    }
}

// ------------------------------------------------------ ViewModel holders --

/**
 * 绑定单个顶层路由的真实 `NavHost` 转场动画状态（2026-12-14）。
 *
 * `PageTransitionProvider` 的墙钟倒计时可能因首帧主线程布局耗时而早于
 * `NavHost` 真实帧动画结束，导致转场末尾 1–3 帧提前撤掉底板并透出旧页。
 * 这里把 `AnimatedVisibilityScope.transition` 与外层状态取交集，确保动画
 * 彻底停稳前底板与玻璃挂起绝不提前解除。
 */
@Composable
private fun AnimatedVisibilityScope.WithNavTransitionState(
    entryId: String,
    content: @Composable () -> Unit,
) {
    val outerSettled = LocalPageTransitionSettled.current
    val ownSettled by remember(transition) {
        androidx.compose.runtime.derivedStateOf {
            transition.currentState == transition.targetState
        }
    }
    CompositionLocalProvider(
        LocalHostNavEntryId provides entryId,
        LocalPageTransitionSettled provides (outerSettled && ownSettled),
    ) {
        content()
    }
}

/**
 * 页面转场遮罩的全局开关：entry 变化后 340ms 内页面底保持不透明，
 * 盖住旧页；结束后交给 [LocalPageTransitionSettled] 淡出。
 * 340ms 覆盖 Page(300ms) 与 Pop(Short 200ms) 两种转场，并留一帧余量。
 */
@Composable
private fun PageTransitionProvider(
    navController: NavHostController,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val entry by navController.currentBackStackEntryAsState()
    val tracker = remember { PageTransitionTracker() }
    // 系统把动画调慢时，遮罩也要按同一倍率延长；否则慢放会重新透出旧页。
    val animatorScale = remember {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ).coerceIn(0f, 20f)
    }
    // 关键：开始时刻在**组合阶段**就定下来，不能等 LaunchedEffect。
    // 目标页可能在同一帧稍后才组合，等 effect 再写状态它会先看到 0。
    // 返回（isPop）时外层 settled 直接保持 true，把转场状态交给 WithNavTransitionState
    // 的真实帧动画驱动，避免侧滑返回释放后主页玻璃被额外挂起 240ms。
    val window = remember(entry?.id) { tracker.begin(entry?.id, animatorScale) }
    val activePush = window.startedAt != 0L && !window.isPop
    var settled by remember(entry?.id, window.startedAt) { mutableStateOf(!activePush) }
    LaunchedEffect(entry?.id, window.startedAt, window.isPop) {
        if (!activePush) {
            settled = true
            return@LaunchedEffect
        }
        settled = false
        val remaining = window.startedAt + window.durationMs - SystemClock.uptimeMillis()
        if (remaining > 0L) delay(remaining)
        settled = true
    }
    CompositionLocalProvider(
        LocalPageTransitionSettled provides settled,
        LocalCurrentNavEntryId provides entry?.id,
        LocalPageTransitionStartedAt provides window.startedAt,
        LocalPageTransitionDurationMs provides window.durationMs,
        LocalPageTransitionIsPop provides window.isPop,
    ) {
        content()
    }
}

/** 一次转场的时间窗。 */
private data class PageTransitionWindow(
    val startedAt: Long,
    val durationMs: Long,
    val isPop: Boolean = false,
)

/**
 * 记录返回/进入方向，给每次转场算一个时间窗。返回是 Short（200ms），
 * 进入是 Page（300ms）；之前统一按 340ms 等，返回时目标页如果组合得晚，
 * 会带着遮罩直接盖住旧页再淡出，看起来就是整页闪一下。
 */
private class PageTransitionTracker {
    private var lastId: String? = null
    private val seen = mutableSetOf<String>()
    private var startedAt = 0L
    private var durationMs = 0L
    private var currentIsPop = false

    fun begin(id: String?, scale: Float): PageTransitionWindow {
        if (id == null) return PageTransitionWindow(0L, 0L)
        if (lastId == id) return PageTransitionWindow(startedAt, durationMs, currentIsPop)
        val firstEntry = lastId == null
        val isPop = id in seen
        lastId = id
        seen.add(id)
        if (firstEntry) {
            startedAt = 0L
            durationMs = 0L
            currentIsPop = false
            return PageTransitionWindow(0L, 0L)
        }
        val baseMs = if (isPop) {
            app.hapi.companion.ui.theme.Motion.Standard.toLong()
        } else {
            app.hapi.companion.ui.theme.Motion.Page.toLong()
        }
        currentIsPop = isPop
        startedAt = SystemClock.uptimeMillis()
        durationMs = (baseMs * scale).toLong().coerceIn(0L, 6_800L)
        return PageTransitionWindow(startedAt, durationMs, isPop)
    }
}

/**
 * Androidx-lifecycle shell around the plain [SessionListViewModel]: survives
 * config changes with the nav entry. Retain only the current graph: returning
 * to the same URL creates a new HubGraph and must not revive a closed store
 * or its old filter. The global SSE pipe still belongs to HubGraph.
 */
private class SessionListViewModelHolder(
    private val treePrefs: app.hapi.companion.feature.sessions.SessionTreePrefs?,
    /** 按 hub 现取排序偏好：同一个 holder 会跨 hub 切换复用，不能在建的时候定死。 */
    private val orderStoreForHub: (String) -> app.hapi.companion.feature.sessions.SessionListOrderStore,
) : ViewModel() {
    private var graph: HubGraph? = null
    private var scope: CoroutineScope? = null
    private var model: SessionListViewModel? = null

    fun forHub(hubGraph: HubGraph): SessionListViewModel {
        model?.takeIf { graph === hubGraph }?.let { return it }
        model?.stop()
        scope?.cancel()
        val nextScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        graph = hubGraph
        scope = nextScope
        return SessionListViewModel(
            sessionStore = hubGraph.sessionStore,
            machineStore = hubGraph.machineStore,
            lastSeenStore = hubGraph.lastSeenStore,
            parentStampStore = hubGraph.parentStampStore,
            treePrefs = treePrefs,
            scope = nextScope,
            hubKey = hubGraph.dataKey,
            connectionNotice = hubGraph.sseEngine
                .connectionState(SseSubscriptionKey.Global)
                .reconnectNotice { System.currentTimeMillis() },
            markRead = { id, revision, expected ->
                val response = hubGraph.session.api.putReadState(
                    id,
                    SessionReadStateRequest(type = "read", readRevision = revision, expectedVersion = expected),
                )
                hubGraph.lastSeenStore.mergeServerState(id, response.readState)
            },
            markUnread = { id, expected ->
                val response = hubGraph.session.api.putReadState(
                    id,
                    SessionReadStateRequest(type = "unread", expectedVersion = expected),
                )
                hubGraph.lastSeenStore.mergeServerState(id, response.readState)
            },
            searchContent = { query ->
                hubGraph.session.api.searchSessionContent(query)
            },
            orderStore = orderStoreForHub(hubGraph.dataKey),
            // 会话行的「任务窗口」标记要日程数据；列表进入/刷新时轻量拉一次。
            refreshSchedules = { hubGraph.scheduleStore.refresh() },
        ).also { model = it }
    }

    override fun onCleared() {
        model?.stop()
        scope?.cancel()
    }
}

/** Same shell for the per-session [ChatViewModel] (+ its dictation controller). */
private class ChatViewModelHolder(
    hubGraph: HubGraph,
    sessionId: String,
    appContext: Context,
) : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val viewModel = ChatViewModel(
        sessionId = sessionId,
        api = hubGraph.session.api,
        sessionStore = hubGraph.sessionStore,
        machineStore = hubGraph.machineStore,
        lastSeenStore = hubGraph.lastSeenStore,
        parentStampStore = hubGraph.parentStampStore,
        hubKey = hubGraph.dataKey,
        transfers = hubGraph.transfers,
        markRead = { id, revision, expected ->
            val response = hubGraph.session.api.putReadState(
                id,
                SessionReadStateRequest(type = "read", readRevision = revision, expectedVersion = expected),
            )
            hubGraph.lastSeenStore.mergeServerState(id, response.readState)
        },
        markUnread = { id, expected ->
            val response = hubGraph.session.api.putReadState(
                id,
                SessionReadStateRequest(type = "unread", expectedVersion = expected),
            )
            hubGraph.lastSeenStore.mergeServerState(id, response.readState)
        },
        remoteContentSearch = { query ->
            hubGraph.session.api.getSessionContentMatches(sessionId, query).matches
        },
        messageWindows = hubGraph.messageWindows,
        snapshotCache = hubGraph.chatSnapshotCache,
        sseEngine = hubGraph.sseEngine,
        syncTargets = hubGraph.syncTargets,
        scope = scope,
        drafts = hubGraph.chatDrafts,
        scratchlist = hubGraph.scratchlistStore,
        recentSkills = hubGraph.recentSkills,
        historyIndexStore = hubGraph.chatHistoryIndex,
        uploadTempDir = File(appContext.cacheDir, "uploads"),
        readSessionFile = { path -> hubGraph.session.api.readSessionFile(sessionId, path) },
    )

    /**
     * Holder-scoped so a recording survives rotation; [onCleared] discards
     * any take still open when the screen goes away for good.
     */
    val dictation = DictationController(
        api = HapiDictationApi(hubGraph.session.api),
        recorder = MediaRecorderDictation(appContext),
        scope = scope,
    )

    override fun onCleared() {
        dictation.cancel()
        // Leaving the chat for good (not rotation): un-sent uploaded
        // attachments are discarded after a best-effort hub delete (B-M3f;
        // attachments are not part of drafts v1).
        viewModel.discardAttachments()
        viewModel.stop()
        scope.cancel()
    }
}

/** Shell for the files browser (B-M4c); keyed per hub+session. */
private class FilesViewModelHolder(
    hubGraph: HubGraph,
    sessionId: String,
    strings: FilesStrings,
    sortPrefs: DirectorySortPrefs,
) : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val viewModel = FilesViewModel(
        sessionId = sessionId,
        gateway = ApiFilesGateway(hubGraph.session.api),
        scope = scope,
        strings = strings,
        sortSource = sortPrefs.sort,
        onSortChanged = { sort -> sortPrefs.setSort(sort) },
    )

    override fun onCleared() {
        scope.cancel()
    }
}

/** Shell for the single-file viewer (B-M4c). */
private class FileViewerViewModelHolder(
    hubGraph: HubGraph,
    sessionId: String,
    path: String,
    staged: Boolean?,
    mode: ViewerMode?,
    line: Int?,
    strings: FileViewerStrings,
) : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val viewModel = FileViewerViewModel(
        sessionId = sessionId,
        path = path,
        initialStaged = staged,
        initialMode = mode,
        focusLine = line,
        gateway = ApiFilesGateway(hubGraph.session.api),
        scope = scope,
        strings = strings,
    )

    override fun onCleared() {
        scope.cancel()
    }
}

/**
 * Shells for the settings graph (B-M4e). Settings/usage/storage are hub-scoped
 * (keys include the hub origin): a hub switch swaps in fresh state.
 */
private class SettingsViewModelHolder(graph: AppGraph, hubGraph: HubGraph) : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val viewModel = SettingsViewModel(
        themePrefs = graph.themePrefs,
        chatDisplayPrefs = graph.chatDisplayPrefs,
        languagePrefs = graph.languagePrefs,
        notificationPrefs = graph.notificationPrefs,
        hubUrl = hubGraph.hubUrl,
        currentJwt = {
            // Store reads may block (EncryptedSharedPreferences) and the
            // fallback exchange is network I/O.
            withContext(Dispatchers.IO) {
                hubGraph.session.authenticator.currentJwt() ?: hubGraph.session.ensureFreshToken()
            }
        },
        fetchHealth = { hubGraph.session.api.health() },
        scope = scope,
        fetchHubSettings = {
            runCatching { hubGraph.session.api.getHubSettings() }.getOrNull()
        },
        putOrchestrationMode = { mode ->
            runCatching { hubGraph.session.api.updateOrchestrationPermissionMode(mode) }.getOrNull()
        },
        putDispatcherMode = { enabled ->
            runCatching { hubGraph.session.api.updateOrchestrationDispatcherMode(enabled) }.getOrNull()
        },
        putRichBlocks = { enabled ->
            runCatching { hubGraph.session.api.updateRichBlocks(enabled) }.getOrNull()
        },
        sessions = hubGraph.sessionStore.sessions,
        newSessionPrefs = graph.newSessionPrefs,
    )

    override fun onCleared() {
        scope.cancel()
    }
}

private class UsageViewModelHolder(hubGraph: HubGraph) : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val viewModel = UsageViewModel(
        gateway = hubGraph.session.api::getUsageSummary,
        scope = scope,
        providerQuotaGateway = { force ->
            // Quota is per machine and per agent flavor. One machine is the
            // normal case; a second one only adds rows when it answers.
            val api = hubGraph.session.api
            val machines = runCatching { api.getMachines() }.getOrNull()
                ?.machines
                ?.filter { it.active }
                .orEmpty()
            val rows = LinkedHashMap<String, ProviderQuota>()
            for (machine in machines) {
                for (flavor in listOf("claude", "codex", "agy")) {
                    val response = runCatching {
                        api.getMachineProviderUsage(
                            machine.id,
                            flavor,
                            model = null,
                            force = force,
                            all = true,
                        )
                    }.getOrNull() ?: continue
                    val entries = response.entries
                    if (response.success && !entries.isNullOrEmpty()) {
                        // One row per plan; claude and codex entries of the same
                        // account collapse by accountKey so a plan is listed once.
                        for (entry in entries) {
                            val key = entry.accountKey
                                ?: entry.providerId
                                ?: "${entry.flavor}|${entry.providerName}"
                            rows.putIfAbsent(
                                key,
                                ProviderQuota(
                                    flavor = entry.flavor.ifBlank { flavor },
                                    providerName = entry.providerName,
                                    windows = entry.windows,
                                    isActive = entry.isActive == true,
                                    isCurrent = entry.isCurrent == true,
                                ),
                            )
                        }
                        continue
                    }
                    // Older runner: no entries, keep the single-row contract.
                    val windows = response.windows.orEmpty()
                    if (!response.success || windows.isEmpty()) continue
                    rows.putIfAbsent(
                        "$flavor|${response.providerName}",
                        ProviderQuota(flavor, response.providerName, windows),
                    )
                }
            }
            rows.values.sortedWith(
                compareByDescending<ProviderQuota> { it.isActive }
                    .thenByDescending { it.isCurrent }
            )
        },
    )

    override fun onCleared() {
        scope.cancel()
    }
}

private class StorageViewModelHolder(hubGraph: HubGraph) : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val viewModel = StorageViewModel(
        gateway = hubGraph.session.api::getSqliteStorageUsage,
        scope = scope,
    )

    override fun onCleared() {
        scope.cancel()
    }
}

/** 每日日程页（2026-11-24）：每 hub 一份 store，VM 持有页面级 scope。 */
private class ScheduleViewModelHolder(
    hubGraph: HubGraph,
    directoryLookupFailed: String,
) : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val viewModel = ScheduleViewModel(
        store = hubGraph.scheduleStore,
        sessions = hubGraph.sessionStore.sessions,
        runEvents = hubGraph.scheduleEvents,
        sendMessage = { sessionId, text ->
            hubGraph.session.api.sendMessage(sessionId, SendMessageRequest(text = text))
        },
        resumeSession = { sessionId ->
            hubGraph.session.api.resumeSession(sessionId, permissionMode = null).sessionId
        },
        machines = hubGraph.machineStore.machines,
        listDirectory = { machineId, path, includeHidden ->
            hubGraph.session.api.listMachineDirectory(machineId, path, includeHidden)
        },
        directoryLookupFailed = directoryLookupFailed,
        butler = hubGraph.scheduleButler,
        listPrefs = hubGraph.scheduleListPrefs,
        spawnSession = { machineId, directory ->
            hubGraph.session.api.spawnSession(
                machineId,
                SpawnSessionRequest(directory = directory, agent = "claude"),
            )
        },
        renameSession = { sessionId, name -> hubGraph.session.api.renameSession(sessionId, name) },
        scope = scope,
    )

    override fun onCleared() {
        scope.cancel()
    }
}

/** Shell for the per-session scratchlist workbench (B-M4d). */
private class ScratchlistViewModelHolder(
    hubGraph: HubGraph,
    sessionId: String,
    appContext: Context,
) : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val viewModel = ScratchlistViewModel(
        sessionId = sessionId,
        store = hubGraph.scratchlistStore,
        scope = scope,
        importer = ContentResolverAttachmentImporter(appContext),
    )

    override fun onCleared() {
        viewModel.stop()
        scope.cancel()
    }
}

/** Shell for the create form (B-M3d); draft persistence survives via prefs. */
private class NewSessionViewModelHolder(
    hubGraph: HubGraph,
    prefs: NewSessionPrefs,
    initialMachineId: String?,
    strings: NewSessionStrings,
) : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val viewModel = NewSessionViewModel(
        gateway = ApiNewSessionGateway(hubGraph.session.api),
        machineStore = hubGraph.machineStore,
        prefs = prefs,
        scope = scope,
        initialMachineId = initialMachineId,
        strings = strings,
    )

    override fun onCleared() {
        scope.cancel()
    }
}

/**
 * The one [PairingViewModel], scoped to the pairing nav-graph entry so the
 * landing/scan/manual destinations share pairing state and it is cleared as
 * soon as the graph pops.
 */
@Composable
private fun pairingViewModel(
    navController: NavHostController,
    entry: NavBackStackEntry,
): PairingViewModel {
    val graph = LocalAppGraph.current
    val parentEntry = remember(entry) { navController.getBackStackEntry(Routes.PAIRING) }
    return viewModel(
        viewModelStoreOwner = parentEntry,
        factory = viewModelFactory {
            PairingViewModel(
                clientFactory = graph.pairingClientFactory,
                credentialStore = graph.credentialStore,
                registry = graph.hubRegistry,
            )
        },
    )
}

/** Pairing finished: clear any stale notice and land on home, stack reset. */
@Composable
private fun NavigateHomeOnSuccess(navController: NavHostController, state: PairingUiState) {
    val graph = LocalAppGraph.current
    LaunchedEffect(state) {
        if (state is PairingUiState.Success) {
            graph.pairingNotice.value = null
            navController.navigateClearingBackStack(Routes.HOME)
        }
    }
}

private val hubScopedSessionRoutes =
    setOf(Routes.CHAT, Routes.FILES, Routes.FILE_VIEWER, Routes.SCRATCHLIST)

/**
 * 切 Hub 时清掉旧 Hub 的会话页；同一个 Hub 的进程重建不动已恢复的返回栈。
 * `rememberSaveable` 把「上次处理的 Hub」一起存进 saved state，重建后
 * 首次组合不会再误判成切换（移植上游 #2572，2026-12-06）。
 *
 * 2026-12-10：判断单位从 origin 改成**线路组**——自动选线路在同一台 hub 的
 * LAN/Tailscale/VPS 之间切换时，组键不变，聊天页不该被弹回列表。
 */
@Composable
internal fun HandleActiveHubNavigation(
    navController: NavHostController,
    activeHubUrl: String?,
    activeGroupKey: String?,
) {
    val scopeKey = activeGroupKey ?: activeHubUrl
    var lastHandledGroupKey by rememberSaveable { mutableStateOf(scopeKey) }
    LaunchedEffect(activeHubUrl, scopeKey) {
        val groupChanged = lastHandledGroupKey != scopeKey
        lastHandledGroupKey = scopeKey
        if (activeHubUrl == null) {
            val onPairing = navController.currentDestination
                ?.hierarchy?.any { it.route == Routes.PAIRING } == true
            if (!onPairing) {
                navController.navigateClearingBackStack(Routes.PAIRING)
            }
        } else if (groupChanged) {
            if (navController.currentDestination?.route in hubScopedSessionRoutes) {
                navController.popBackStack(Routes.HOME, inclusive = false)
            }
        }
    }
}

private fun NavHostController.navigateClearingBackStack(route: String) {
    navigate(route) {
        popUpTo(0) { inclusive = true }
        launchSingleTop = true
    }
}

/** Why the app fell back to pairing (resolved with a Context at the emit site). */
private fun terminalNoticeRes(reason: AuthTerminalReason): Int = when (reason) {
    AuthTerminalReason.ACCESS_TOKEN_REJECTED -> R.string.pairing_notice_token_revoked
    AuthTerminalReason.RETRY_EXHAUSTED -> R.string.pairing_notice_retry_exhausted
    AuthTerminalReason.MISSING_CREDENTIALS -> R.string.pairing_notice_missing_credentials
}

/** Resource-resolved [FilesStrings] (B-M5a Strings seam). */
private fun filesStrings(context: Context) = FilesStrings(
    gitStatusUnavailable = context.getString(R.string.files_error_git_status),
    unstagedDiffUnavailable = context.getString(R.string.files_error_unstaged_diff),
    stagedDiffUnavailable = context.getString(R.string.files_error_staged_diff),
    unknownError = context.getString(R.string.files_error_unknown),
    listDirectoryFailed = context.getString(R.string.files_error_list),
    searchFailed = context.getString(R.string.files_error_search),
)

/** Resource-resolved [FileViewerStrings] (B-M5a Strings seam). */
private fun fileViewerStrings(context: Context) = FileViewerStrings(
    loadDiffFailed = context.getString(R.string.files_error_load_diff),
    readFileFailed = context.getString(R.string.files_error_read_file),
)

/** Resource-resolved [NewSessionStrings] (B-M5a Strings seam). */
private fun newSessionStrings(context: Context) = NewSessionStrings(
    worktreeMissing = context.getString(R.string.new_session_error_worktree_missing),
    directoryMissing = context.getString(R.string.new_session_error_directory_missing),
    directoryMissingConfirm = context.getString(R.string.new_session_error_directory_missing_confirm),
    createFailed = context.getString(R.string.new_session_error_create),
    codexModelsFailed = context.getString(R.string.new_session_error_codex_models),
    modelsFailedDetail = context.getString(R.string.new_session_error_models_detail),
    worktreeNameInvalid = context.getString(R.string.new_session_error_worktree_name),
    directoryOutsideWorkspaceRoots = context.getString(R.string.new_session_error_directory_outside_workspace_roots),
    directoryLookupFailed = context.getString(R.string.directory_browser_error),
    agentAvailabilityFailed = context.getString(R.string.new_session_error_agent_availability),
    runnerUpgradeRequired = context.getString(R.string.new_session_error_runner_upgrade_required),
    noAvailableAgents = context.getString(R.string.new_session_error_no_available_agents),
    selectedAgentUnavailable = context.getString(R.string.new_session_error_selected_agent_unavailable),
)
