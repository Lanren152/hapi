package app.hapi.companion.feature.chat

import app.hapi.companion.ui.components.HapiSnackbarHost
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import app.hapi.companion.ui.navigation.hapiEnter
import app.hapi.companion.ui.navigation.hapiExit
import app.hapi.companion.ui.navigation.hapiPopEnter
import app.hapi.companion.ui.navigation.hapiPopExit
import app.hapi.companion.R
import app.hapi.companion.ui.components.FullTextAction
import app.hapi.companion.feature.chat.blocks.*
import app.hapi.companion.feature.chat.composer.DictationController
import app.hapi.companion.ui.markdown.LocalMarkdownLinkHandler
import app.hapi.companion.ui.markdown.LocalMarkdownRenderCache
import app.hapi.companion.ui.theme.HapiTypography
import app.hapi.companion.ui.theme.ReadingColumn
import androidx.compose.animation.AnimatedVisibilityScope
import app.hapi.companion.ui.components.HapiFloatingTopBar
import app.hapi.companion.ui.components.HapiOverlayScaffold
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.companion.ui.components.LocalPageTransitionSettled
import app.hapi.companion.ui.components.hapiPageHazeSource
import app.hapi.protocol.chat.*
import kotlinx.coroutines.launch

/** Session lifetime surrounds native navigation. The holder stops the pipe on exit,
 * not when a recycled row, a covered destination, or an activity leaves composition. */
@Composable
internal fun ChatHost(
    viewModel: ChatViewModel,
    media: ChatMedia,
    onBack: () -> Unit,
    onNavigateToSession: (String) -> Unit,
    /** 应用内打开另一个会话（Parent 头 / `/sessions/<uuid>` 链接）。 */
    onOpenSession: (String) -> Unit = {},
    dictation: DictationController?,
    onOpenFiles: () -> Unit,
    onOpenFile: (String, Int?) -> Unit,
    onOpenScratchlist: (() -> Unit)?,
    /** 导航转场是否已结束；false 时聊天页先画占位，避免和横推动画抢主线程。 */
    enterSettled: Boolean = true,
    /** 子会话通知卡里的「调度设置」入口（2026-11-05）。 */
    onOpenOrchestrationSettings: (() -> Unit)? = null,
    /** 跨会话搜索命中消息：进会话后滚到这条。 */
    initialJumpMessageId: String? = null,
    /** 例程会话：顶部固定上下文卡 + 首条消息前的例程上下文（2026-11-24）。 */
    routineHeader: (@Composable () -> Unit)? = null,
    routinePreamble: String? = null,
    /** 「交给管家处理」：打开会话时预填到输入框（可编辑后发送）。 */
    initialDraft: String? = null,
    /** 任务管家 / 任务目标会话标记，用于删除确认的二次提醒。 */
    sessionTag: app.hapi.companion.feature.sessions.SessionTag? = null,
    /**
     * 自动选线路（2026-12-10）：把「这个会话正在生成/发送」上报给 AppGraph。
     * 只打开聊天页不报忙，读历史时允许换线。
     */
    onBusyChange: (String, Boolean) -> Unit = { _, _ -> },
) {
    val navigation = rememberNavController()
    val entry by navigation.currentBackStackEntryAsState()
    val reading = rememberTranscriptReadingState(viewModel.sessionId)
    val foldProcess = app.hapi.companion.di.LocalChatDisplay.current.foldProcess
    val initialRowCount = remember(viewModel.sessionId) {
        val initial = viewModel.uiState.value
        if (initial.blocks.isEmpty()) {
            0
        } else {
            groupTranscriptItems(
                blocks = initial.blocks,
                markdownPieceCount = { text ->
                    app.hapi.companion.ui.markdown.markdownPieceCount(text, viewModel.markdownCache)
                },
                foldProcess = foldProcess,
                thinking = initial.header.thinking,
            ).size
        }
    }
    val transcriptList = rememberLazyListState(
        initialFirstVisibleItemIndex = if (initialRowCount > 0 && reading.followsTail) initialRowCount else 0,
        initialFirstVisibleItemScrollOffset = if (initialRowCount > 0 && reading.followsTail) Int.MAX_VALUE / 2 else 0,
    )
    val keyboard = LocalSoftwareKeyboardController.current
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(viewModel) {
        viewModel.chatBusy.collect { onBusyChange(viewModel.sessionId, it) }
    }
    DisposableEffect(viewModel) {
        onDispose { onBusyChange(viewModel.sessionId, false) }
    }
    LaunchedEffect(viewModel, routinePreamble) {
        viewModel.setRoutinePreamble(routinePreamble)
    }
    LaunchedEffect(viewModel, initialDraft) {
        if (!initialDraft.isNullOrBlank() && viewModel.composer.value.text.isBlank()) {
            viewModel.setComposerText(initialDraft)
        }
    }
    val reset by viewModel.inspection.reset.collectAsState()
    var handledReset by rememberSaveable(viewModel.sessionId) { mutableLongStateOf(0L) }
    val latestDictation by rememberUpdatedState(dictation)
    val latestKeyboard by rememberUpdatedState(keyboard)
    val latestBack by rememberUpdatedState(onBack)
    val latestNavigate by rememberUpdatedState(onNavigateToSession)
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    // Keep session events alive while any inspector is covering the conversation.
    // Parent 头兜底：打开带 Parent 的子会话后记下父子关系，列表才能建树。
    LaunchedEffect(viewModel, state.blocks) { viewModel.noteParentStamp() }

    LaunchedEffect(viewModel, context) {
        viewModel.events.collect { event ->
            when (event) {
                is ChatEvent.SessionSuperseded -> latestNavigate(event.sessionId)
                ChatEvent.SessionDeleted -> latestBack()
                is ChatEvent.Notice -> launch { snackbar.showSnackbar(chatNoticeText(context, event.notice)) }
            }
        }
    }

    fun pauseReading() {
        reading.followsTail = false
        viewModel.beginInspection()
        latestDictation?.cancel()
        latestKeyboard?.hide()
    }
    val actions = remember(viewModel, navigation, reading) {
        object : ChatInspectionActions {
            override fun openTool(id: String) {
                pauseReading()
                viewModel.inspection.retainTool(id)
                val process = viewModel.inspection.tool(id)?.value?.let(::opensToolProcess) == true
                navigation.navigate("${if (process) "process" else "tool"}/${Uri.encode(id)}")
            }
            override fun openGroup(id: String) {
                pauseReading()
                viewModel.inspection.retainGroup(id)
                navigation.navigate("group/${Uri.encode(id)}")
            }
            override fun openMessage(id: String) {
                pauseReading()
                viewModel.inspection.retainMessage(id)
                navigation.navigate("message/${Uri.encode(id)}")
            }
            override fun openTurn(id: String) {
                pauseReading()
                viewModel.inspection.retainTurn(id)
                navigation.navigate("turn/${Uri.encode(id)}")
            }
        }
    }
    DisposableEffect(viewModel) {
        viewModel.start()
        onDispose { viewModel.setTranscriptVisible(false) }
    }
    LaunchedEffect(entry?.destination?.route) {
        if (entry?.destination?.route == "thread") viewModel.inspection.clearSelections()
    }
    LaunchedEffect(reset) {
        // Consume each epoch reset once. Recreation must not dismiss a new
        // inspector merely because this session had an earlier reset.
        if (reset > handledReset) navigation.popBackStack("thread", false)
        handledReset = reset
    }
    val interactions = remember(state.flavor, state.permissionOverrides, viewModel, onOpenFile) {
        ChatInteractions(
            state.flavor,
            state.permissionOverrides,
            viewModel::resolvePermission,
            viewModel::retryFailedMessage,
            submitAction = viewModel::sendAction,
            openArtifact = { path -> pauseReading(); onOpenFile(path, null) },
        )
    }
    val openFile: (String, Int?) -> Unit = { path, line -> pauseReading(); onOpenFile(path, line) }
    CompositionLocalProvider(
        LocalChatInspection provides actions,
        LocalChatInteractions provides interactions,
        LocalChatMedia provides media,
        app.hapi.companion.feature.chat.blocks.LocalChatSnackbar provides snackbar,
        LocalMarkdownRenderCache provides viewModel.markdownCache,
        LocalMarkdownLinkHandler provides rememberChatLinkHandler(onOpenFile = openFile),
    ) {
        Box(Modifier.fillMaxSize()) {
            // 会话内部的详情/工具页走与顶层一致的真实帧状态同步（2026-12-15）：
            // 移除墙钟 delay(340L)，由各子路由的 AnimatedVisibilityScope.transition 直接驱动。
            NavHost(
                navigation,
                startDestination = "thread",
                enterTransition = { hapiEnter() },
                exitTransition = { hapiExit() },
                popEnterTransition = { hapiPopEnter() },
                popExitTransition = { hapiPopExit() },
            ) {
                composable("thread") {
                    WithChatSubrouteTransitionState {
                    ChatScreen(
                        viewModel, media, onBack, snackbarHostState = snackbar,
                        dictation = dictation, onOpenFiles = { pauseReading(); onOpenFiles() }, onOpenFile = openFile,
                        onOpenScratchlist = onOpenScratchlist?.let { open -> { pauseReading(); open() } },
                        onOpenAgentSummary = actions::openTurn,
                        transcriptList = transcriptList, readingState = reading,
                        enterSettled = enterSettled,
                        onOpenOrchestrationSettings = onOpenOrchestrationSettings,
                        onOpenSession = onOpenSession,
                        initialJumpMessageId = initialJumpMessageId,
                        routineHeader = routineHeader,
                        sessionTag = sessionTag,
                    )
                    }
                }
                for (kind in listOf("group", "tool", "process", "message", "turn")) {
                    composable("$kind/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { destination ->
                        WithChatSubrouteTransitionState {
                        val id = destination.arguments?.getString("id").orEmpty()
                        val revision by viewModel.inspection.revision.collectAsState()
                        val back = { navigation.popBackStack(); Unit }
                        val close = { navigation.popBackStack("thread", false); Unit }
                        when (kind) {
                            "group" -> {
                                val group = remember(id, revision) { viewModel.inspection.group(id) }
                                if (group == null) MissingInspection(back, close)
                                else ToolGroupBrowser(group, state.basePath, actions::openTool, back, close)
                            }
                            "message" -> {
                                val message = remember(id, revision) { viewModel.inspection.message(id) }
                                if (message == null) MissingInspection(back, close)
                                else MessageReader(message.value.text, message.stale, back, close)
                            }
                            "turn" -> {
                                val turn = remember(id, revision) { viewModel.inspection.turn(id) }
                                if (turn == null) MissingInspection(back, close)
                                else AgentReplyDetailsScreen(turn, actions::openTool, back)
                            }
                            else -> {
                                val tool = remember(id, revision) { viewModel.inspection.tool(id) }
                                if (tool == null) MissingInspection(back, close)
                                else ToolReader(tool, kind == "process", state.basePath, openFile, back, close)
                            }
                        }
                        }
                    }
                }
            }
            if (entry?.destination?.route != "thread") {
                HapiSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
            }
        }
    }
}

@Composable
private fun AnimatedVisibilityScope.WithChatSubrouteTransitionState(
    content: @Composable () -> Unit,
) {
    val outerSettled = LocalPageTransitionSettled.current
    val ownSettled by remember(transition) {
        derivedStateOf { transition.currentState == transition.targetState }
    }
    CompositionLocalProvider(LocalPageTransitionSettled provides (outerSettled && ownSettled)) {
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InspectionScaffold(
    title: String, back: () -> Unit, close: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    HapiOverlayScaffold(
        floatingTopBar = true,
        topBar = {
            HapiFloatingTopBar(
                title = title,
                navigation = {
                    IconButton(onClick = back) {
                        Icon(painterResource(R.drawable.ic_arrow_back_stroke), stringResource(R.string.chat_back))
                    }
                },
                actions = {
                    actions()
                    IconButton(onClick = close, modifier = Modifier.testTag("inspection-close")) {
                        Icon(painterResource(R.drawable.ic_close_stroke), stringResource(R.string.chat_close_reader))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                content(padding)
            }
            bottomBar()
        }
    }
}

@Composable
private fun InspectionNotice(stale: Boolean, incomplete: Boolean = false) {
    if (stale || incomplete) Text(
        stringResource(if (stale) R.string.chat_snapshot_notice else R.string.chat_group_history_notice),
        style = HapiTypography.caption, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp).testTag("inspection-notice"),
    )
}

@Composable
private fun MissingInspection(back: () -> Unit, close: () -> Unit) {
    InspectionScaffold(stringResource(R.string.chat_tool_details), back, close) { padding ->
        Text(stringResource(R.string.chat_content_unavailable), modifier = Modifier.padding(padding).padding(16.dp))
    }
}

@Composable
internal fun ToolGroupBrowser(
    inspected: Inspected<ToolGroupBlock>, basePath: String?, select: (String) -> Unit,
    back: () -> Unit, close: () -> Unit,
) {
    val group = inspected.value
    // LazyColumn key 唯一性：重复 id 会直接闪退（见 distinctById 的说明）。
    val tools = remember(group.tools) { group.tools.distinctById { it.id } }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (tools.size - 1).coerceAtLeast(0))
    val scope = rememberCoroutineScope()
    val resources = LocalContext.current.resources
    LaunchedEffect(Unit) {
        if (tools.isNotEmpty()) list.scrollToItem(tools.lastIndex)
    }
    InspectionScaffold(stringResource(R.string.chat_group_tools_many, group.summary.totalTools), back, close,
        actions = {
            IconButton(onClick = { scope.launch { if (tools.isNotEmpty()) list.scrollToItem(tools.lastIndex) } },
                modifier = Modifier.testTag("inspection-latest-tool")) {
                Icon(painterResource(R.drawable.ic_chevron_down_stroke), stringResource(R.string.chat_latest_tool))
            }
        },
    ) { padding ->
        ReadingColumn(Modifier.fillMaxSize()) {
            LazyColumn(
                state = list,
                contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 16.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .hapiPageHazeSource()
                    .testTag("inspection-tools"),
            ) {
                if (inspected.stale || group.needsOlderHistory) {
                    item("notice") { InspectionNotice(inspected.stale, group.needsOlderHistory) }
                }
                items(tools, key = { it.id }, contentType = { "tool-summary" }) { block ->
                    val presentation = remember(block.tool.name, block.tool.input, block.tool.description, basePath, resources) {
                        toolSummaryPresentation(block.tool, basePath, resources)
                    }
                    Box(Modifier.testTag("inspection-tool-${block.id}")) {
                        ToolSummaryRow(presentation, block.tool.state, onClick = { select(block.id) })
                    }
                }
            }
        }
    }
}

@Composable
internal fun MessageReader(text: String, stale: Boolean, back: () -> Unit, close: () -> Unit) {
    var starts by rememberSaveable { mutableStateOf(listOf(0)) }
    val start = starts.last().coerceAtMost(text.length)
    val page = remember(text, start) { readTextPage(text, start) }
    val scroll = rememberScrollState()
    LaunchedEffect(start) { scroll.scrollTo(0) }
    InspectionScaffold(stringResource(R.string.chat_full_message), back, close,
        actions = { FullTextAction(text, compact = true) },
        bottomBar = {
            ReadingColumn(Modifier.navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    HapiTextButton(onClick = { starts = starts.dropLast(1) }, enabled = starts.size > 1,
                        modifier = Modifier.weight(1f).testTag("reader-previous")) { Text(stringResource(R.string.chat_previous_part)) }
                    HapiTextButton(onClick = {}, enabled = false, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.chat_part_number, starts.size)) }
                    HapiTextButton(onClick = { starts = starts + page.end }, enabled = page.end < text.length,
                        modifier = Modifier.weight(1f).testTag("reader-next")) { Text(stringResource(R.string.chat_next_part)) }
                }
            }
        },
    ) { padding ->
        ReadingColumn(
            Modifier
                .fillMaxSize()
                .hapiPageHazeSource()
                .verticalScroll(scroll),
        ) {
            Column(
                modifier = Modifier.padding(top = padding.calculateTopPadding() + 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                InspectionNotice(stale)
                // 每段一个焦点：整页塞进单个 [Text] 时读屏只能一次念完，
                // 没法逐段探索（与聊天正文同一规则）。
                splitParagraphs(page.text).forEach { paragraph ->
                    Text(paragraph, style = HapiTypography.body, modifier = Modifier.testTag("reader-text"))
                }
            }
        }
    }
}

@Composable
private fun ToolReader(
    inspected: Inspected<ToolCallBlock>, process: Boolean, basePath: String?,
    openFile: (String, Int?) -> Unit, back: () -> Unit, close: () -> Unit,
) {
    val block = inspected.value
    val tool = block.tool
    val path = getInputStringAny(tool.input, listOf("file_path", "path", "notebook_path"))
    val name = toolPresentationName(tool.name)
    val interactions = LocalChatInteractions.current
    // 进程视图的子项来自侧链消息，重复投递会产生重复 id —— LazyColumn key 必须唯一。
    val children = remember(block.children) { block.children.distinctById { it.id } }
    InspectionScaffold(stringResource(if (process) R.string.chat_agent_process else R.string.chat_tool_details), back, close) { padding ->
        ReadingColumn(Modifier.fillMaxSize()) {
            LazyColumn(
                contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 16.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .hapiPageHazeSource()
                    .testTag("inspection-detail"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item("notice") { InspectionNotice(inspected.stale) }
                item("body") {
                    Column {
                        // A9（2026-11-22）：友好标题 + 原始工具名 + 状态文字 + 可选中路径。
                        val resources = LocalContext.current.resources
                        val presentation = remember(tool.name, tool.input, tool.description, basePath, resources) {
                            toolSummaryPresentation(tool, basePath, resources)
                        }
                        Text(presentation.title, style = MaterialTheme.typography.titleMedium)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                tool.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            // ToolStatusIndicator 自带状态文字（运行中/等待中/错误/已完成），
                            // 这里不再另写一份。
                            ToolStatusIndicator(tool.state)
                        }
                        if (path != null) {
                            SelectionContainer {
                                Text(
                                    path,
                                    style = HapiTypography.monoLabel(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                        if (path != null && name in setOf("Edit", "MultiEdit", "Write", "NotebookEdit")) {
                            HapiTextButton(onClick = { openFile(path, null) }) { Text(stringResource(R.string.chat_view_current_file)) }
                        }
                        ToolCallBody(tool, basePath)
                        val permission = tool.permission
                        // 普通工具（Bash / Edit / Write…）看完完整输入也必须能当场审批：
                        // 以前这里只给 process 工具画面板，用户得退回去翻消息流再点允许。
                        if (!inspected.stale && permission?.status == "pending" && interactions != null) {
                            PendingPermissionFooter(tool, permission.id, interactions.flavor,
                                interactions.permissionOverrides[permission.id], interactions.resolvePermission)
                        }
                    }
                }
                if (process) items(children, key = { it.id }, contentType = { it.kind }) { child ->
                    CompositionLocalProvider(LocalChatInteractions provides interactions.takeUnless { inspected.stale }) {
                        ChatBlockCard(child, basePath, flat = true)
                    }
                }
            }
        }
    }
}
