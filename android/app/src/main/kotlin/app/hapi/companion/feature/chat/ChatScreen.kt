package app.hapi.companion.feature.chat

import app.hapi.companion.ui.components.HapiSnackbarHost
import app.hapi.companion.ui.theme.HapiGlassBackdrop
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick as semanticsOnClick
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import android.content.Context
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.core.content.ContextCompat
import app.hapi.companion.R
import dev.chrisbanes.haze.rememberHazeState
import app.hapi.companion.feature.chat.attachments.AttachmentPickerSheet
import app.hapi.companion.feature.chat.attachments.AttachmentPolicy
import app.hapi.companion.feature.chat.LocalChatInspection
import app.hapi.companion.feature.chat.attachments.AttachmentPreparer
import app.hapi.companion.feature.chat.attachments.CameraCapture
import app.hapi.companion.feature.chat.attachments.PrepareResult
import app.hapi.companion.feature.chat.composer.ChatComposer
import app.hapi.companion.feature.chat.composer.DictationController
import app.hapi.companion.feature.chat.composer.DictationErrorKind
import app.hapi.companion.feature.chat.composer.DictationEvent
import app.hapi.companion.feature.chat.composer.DictationState
import app.hapi.companion.feature.chat.composer.ExpandedComposerDialog
import app.hapi.companion.feature.chat.composer.QueuedMessagesBar
import app.hapi.companion.feature.files.FolderGlyph
import app.hapi.companion.feature.files.SharedFileFetch
import app.hapi.companion.feature.files.mimeTypeFor
import app.hapi.companion.feature.files.saveToDownloads
import app.hapi.companion.feature.files.writeBase64
import app.hapi.companion.feature.sessions.DeleteSessionDialog
import app.hapi.companion.feature.sessions.RenameSessionDialog
import app.hapi.companion.feature.sessions.sessionReferenceText
import app.hapi.companion.feature.shared.pageTitleFocus
import app.hapi.companion.feature.shared.rememberPageTitleFocus
import app.hapi.companion.feature.shared.InlineLoading
import app.hapi.companion.ui.components.HapiDropdownMenu
import app.hapi.companion.ui.components.rememberHapiMenuAnchor
import app.hapi.companion.ui.components.HapiMenuIcon
import app.hapi.companion.ui.components.A11yCacheRepair
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.markdown.LocalMarkdownRenderCache
import app.hapi.companion.ui.markdown.LocalMarkdownLinkHandler
import app.hapi.companion.ui.markdown.LocalRichBlockRenderer
import app.hapi.companion.ui.markdown.LocalOpenUiRenderer
import app.hapi.companion.feature.chat.blocks.OpenUiBlockView
import app.hapi.companion.feature.chat.blocks.RichBlockView
import app.hapi.companion.feature.chat.blocks.LocalChatHubUrl
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.Crossfade
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import app.hapi.companion.ui.theme.HapiGlassBackdrop
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.companion.ui.theme.spacing
import app.hapi.companion.ui.components.HapiOverlayScaffold
import app.hapi.companion.ui.components.HapiFloatingTopBar
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.companion.ui.components.HapiMenuItem
import app.hapi.protocol.catalog.PermissionMode
import app.hapi.protocol.chat.LatestUsage
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Pending camera capture across rotation/process death: uri + scratch path. */
private val CameraCaptureSaver = listSaver<CameraCapture?, String>(
    save = { capture ->
        if (capture == null) emptyList() else listOf(capture.uri.toString(), capture.file.absolutePath)
    },
    restore = { saved ->
        if (saved.size < 2) null else CameraCapture(Uri.parse(saved[0]), File(saved[1]))
    },
)

/** Conversation destination. ChatHost owns the shared session and reader navigation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatScreen(
    viewModel: ChatViewModel,
    media: ChatMedia,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    /** null ⇒ mic button hidden (tests / previews without a controller). */
    dictation: DictationController? = null,
    /** Top-bar folder icon → session files browser (B-M4c). */
    onOpenFiles: () -> Unit = {},
    /** Markdown file citations → file viewer (full mode; optional line hint). */
    onOpenFile: (path: String, line: Int?) -> Unit = { _, _ -> },
    /** null ⇒ no scratchlist top-bar entry (tests / previews). */
    onOpenScratchlist: (() -> Unit)? = null,
    transcriptList: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    readingState: TranscriptReadingState = rememberTranscriptReadingState(viewModel.sessionId),
    /** 导航转场是否已结束；false 时先画占位，等转场结束再合成转录区。 */
    enterSettled: Boolean = true,
    /** 子会话通知卡里的「调度设置」入口。 */
    onOpenOrchestrationSettings: (() -> Unit)? = null,
    /** 应用内打开另一个会话（Parent 头 / 内部链接）。 */
    onOpenSession: (String) -> Unit = {},
    /** 跨会话搜索直接跳到命中消息；null = 普通打开。 */
    initialJumpMessageId: String? = null,
    /** 例程会话：固定在消息列表上方的上下文卡（2026-11-24）。 */
    routineHeader: (@Composable () -> Unit)? = null,
    /** 任务管家 / 任务目标会话标记：删除确认加二次提醒。 */
    sessionTag: app.hapi.companion.feature.sessions.SessionTag? = null,
    /** V4：刚进入会话的前 2 秒顶栏胶囊强制显示会话标题，再平滑切回运行态。 */
    titleGraceActive: Boolean = false,
    /** V4：点击顶栏吉祥物/胶囊进入二级过程总览页。 */
    onOpenProcessOverview: () -> Unit = {},
    /** V4：点击单轮尾部「过程 · N 步」或搜索命中隐藏过程块进入三级单轮详情页。 */
    onOpenTurnProcess: (String) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsState()
    val reconnecting by viewModel.reconnecting.collectAsState()
    val titleFocus = rememberPageTitleFocus()
    val historyPaging by viewModel.historyPaging.collectAsState()
    val jumpToken by viewModel.jumpToken.collectAsState()
    val modelError by viewModel.modelError.collectAsState()
    val jumpingLatest by viewModel.jumpingLatest.collectAsState()
    val composerState by viewModel.composer.collectAsState()
    val codexPlanActions by viewModel.codexPlanActions.collectAsState()
    val queuedRows by viewModel.queuedRows.collectAsState()
    val queuedOpInFlight by viewModel.queuedOpInFlight.collectAsState()
    // Held rows get a short read-only queued-state poll while this screen is
    // composed: resolve automatically when the hub answers, leave the explicit
    // resend button as the fallback once the window passes.
    val heldQueuedKey = queuedRows
        .filter { it.indeterminate }
        .map { it.localId ?: it.id }
        .distinct()
        .sorted()
        .joinToString(",")
    LaunchedEffect(viewModel, heldQueuedKey) {
        if (heldQueuedKey.isEmpty()) return@LaunchedEffect
        for (waitMs in longArrayOf(1_500L, 2_000L, 3_000L, 5_000L, 8_000L, 10_000L)) {
            delay(waitMs)
            if (!viewModel.reconcileHeldQueuedRowsOnce()) return@LaunchedEffect
        }
    }
    val sessionNames by viewModel.sessionNames.collectAsState()
    val configState by viewModel.config.collectAsState()
    val toolbarHeight = maxOf(64.dp, with(LocalDensity.current) { 24.sp.toDp() + 16.sp.toDp() } + 16.dp)

    // 首帧让位（2026-11-05）：从首页点进来，聊天页的第一次合成正好撞上横推
    // 动画，两边抢主线程，滑动就掉帧。转场没结束时先画一个轻量占位。
    val navSettled = enterSettled
    // 正文在进场第一帧就挂（2026-12-14 二稿）：旧逻辑转场期间画骨架、settled 后
    // 再换正文，页停稳后还要空等一次首帧布局——录屏里 200ms 白屏后整屏硬弹。
    // 现在转录区跟着页面一起滑入；加载中由 ChatStateMode.Loading 的骨架承担，
    // 数据到达时再走一次短淡入。玻璃在转场期已挂起，首帧合成成本比之前低。
    // 聊天记录面板（顶栏入口）：我的消息 / 日期 / 文件。
    var historyOpen by remember { mutableStateOf(false) }
    val historyIndexing by viewModel.historyIndexing.collectAsState()
    val historyIndex by viewModel.historyIndex.collectAsState()
    // 「跳到某条消息」：等目标进了窗口再交给转录区滚过去。
    var jumpRequest by remember { mutableStateOf<Pair<String, Long>?>(null) }
    // 会话设置（权限 + 模型 + 强度）：输入栏入口与右上齿轮开的是同一个面板。
    var configSheetOpen by remember { mutableStateOf(false) }
    var runStatusOpen by remember { mutableStateOf(false) }
    var contextStatusOpen by remember { mutableStateOf(false) }
    var pendingApprovalsOpen by remember { mutableStateOf(false) }
    var expandEditorOpen by remember { mutableStateOf(false) }
    var scheduleOpen by rememberSaveable { mutableStateOf(false) }
    var renameDialogOpen by remember { mutableStateOf(false) }
    var deleteDialogOpen by remember { mutableStateOf(false) }

    DisposableEffect(viewModel) {
        viewModel.setTranscriptVisible(true)
        onDispose { viewModel.setTranscriptVisible(false) }
    }
    LaunchedEffect(state.runStatus) {
        if (state.runStatus == null) runStatusOpen = false
    }

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    // 系统分享进来的内容：落进这个会话的输入框（不自动发，让他确认）。
    val appGraphForShare = app.hapi.companion.di.LocalAppGraph.current
    LaunchedEffect(Unit) {
        val intake = appGraphForShare.pendingShareTarget.value ?: return@LaunchedEffect
        appGraphForShare.pendingShareTarget.value = null
        intake.text?.let { viewModel.setComposerInput(it, caret = it.length) }

        // 分享过来的文件**每一步失败都要说出来**：以前是静默吞掉，
        // 用户看到的就是「分享了一个 APK，什么都没发生」。
        var tooLargeName: String? = null
        var unreadable = false
        if (intake.uris.isNotEmpty()) {
            val preparer = app.hapi.companion.feature.chat.attachments.AttachmentPreparer(context)
            intake.uris.forEach { uri ->
                when (val result = preparer.prepare(uri)) {
                    is app.hapi.companion.feature.chat.attachments.PrepareResult.Ready ->
                        viewModel.attachments.add(result.attachment)
                    is app.hapi.companion.feature.chat.attachments.PrepareResult.TooLarge ->
                        tooLargeName = result.filename
                    is app.hapi.companion.feature.chat.attachments.PrepareResult.Unreadable ->
                        unreadable = true
                }
            }
            if (tooLargeName != null || unreadable) {
                snackbarHostState.showSnackbar(
                    if (tooLargeName != null) {
                        context.getString(
                            R.string.chat_share_file_too_large,
                            tooLargeName ?: "",
                            AttachmentPolicy.MAX_UPLOAD_MB,
                        )
                    } else {
                        context.getString(R.string.chat_share_file_failed)
                    },
                )
                return@LaunchedEffect
            }
            // 「发送」按下去就该发出去：等附件传完（最多 15 秒）。
            kotlinx.coroutines.withTimeoutOrNull(15_000) {
                viewModel.attachments.items.first { list ->
                    list.all {
                        it.status != app.hapi.companion.feature.chat.attachments.ComposerAttachmentStatus.Uploading
                    }
                }
            }
            if (viewModel.attachments.hasUnsettled()) {
                snackbarHostState.showSnackbar(context.getString(R.string.chat_share_upload_pending))
                return@LaunchedEffect
            }
        }
        if (intake.text.isNullOrBlank() && intake.uris.isEmpty()) {
            snackbarHostState.showSnackbar(context.getString(R.string.chat_share_nothing))
            return@LaunchedEffect
        }
        viewModel.sendMessage()
    }
    // ------------------------------------------------------------ dictation --
    val dictationState = dictation?.state?.collectAsState()?.value ?: DictationState.Idle
    val dictationAvailable = dictation?.isAvailable?.collectAsState()?.value ?: false
    LaunchedEffect(dictation) {
        dictation?.refreshAvailability()
    }
    LaunchedEffect(dictation, context) {
        dictation?.events?.collect { event ->
            when (event) {
                is DictationEvent.Transcribed -> viewModel.appendDictatedText(event.text)
                DictationEvent.NoProvider -> snackbarHostState.showSnackbar(
                    context.getString(R.string.chat_notice_no_transcription),
                )
                is DictationEvent.Error -> snackbarHostState.showSnackbar(
                    event.detail ?: context.getString(
                        when (event.kind) {
                            DictationErrorKind.StartFailed -> R.string.chat_dictation_start_failed
                            DictationErrorKind.HubUnreachable -> R.string.chat_dictation_hub_unreachable
                            DictationErrorKind.RecordingFailed -> R.string.chat_dictation_recording_failed
                            DictationErrorKind.NoAudio -> R.string.chat_dictation_no_audio
                            DictationErrorKind.TranscriptionFailed -> R.string.chat_dictation_failed
                        },
                    ),
                )
            }
        }
    }
    val scope = rememberCoroutineScope()
    val copyReference: () -> Unit = {
        clipboard.setText(
            AnnotatedString(sessionReferenceText(state.header.title, viewModel.sessionId)),
        )
        scope.launch {
            snackbarHostState.showSnackbar(context.getString(R.string.sessions_reference_copied))
        }
    }
    val markUnread: () -> Unit = {
        viewModel.markSessionUnread()
        scope.launch {
            snackbarHostState.showSnackbar(context.getString(R.string.sessions_marked_unread))
        }
    }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            dictation?.toggle()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.chat_notice_mic_permission))
            }
        }
    }
    val onDictationToggle: () -> Unit = toggle@{
        val controller = dictation ?: return@toggle
        // Stopping never needs the permission; starting checks + requests it.
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        when {
            dictationState !is DictationState.Idle -> controller.toggle()
            granted -> controller.toggle()
            else -> micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    val slashSuggestions by viewModel.slashSuggestions.collectAsState()
    val skillSuggestions by viewModel.skillSuggestions.collectAsState()
    val mentionSuggestions by viewModel.mentionSuggestions.collectAsState()

    // --------------------------------------------------------- attachments --
    val attachmentItems by viewModel.attachments.items.collectAsState()
    var attachmentSheetOpen by remember { mutableStateOf(false) }
    val preparer = remember { AttachmentPreparer(context) }

    /** Read + policy-apply one pick, then hand it to the upload tray. */
    suspend fun ingestUri(uri: Uri) {
        when (val result = preparer.prepare(uri)) {
            is PrepareResult.Ready -> viewModel.attachments.add(result.attachment)
            is PrepareResult.TooLarge -> snackbarHostState.showSnackbar(
                context.getString(
                    R.string.chat_notice_attachment_too_large,
                    result.filename,
                    AttachmentPolicy.MAX_UPLOAD_MB,
                ),
            )
            is PrepareResult.Unreadable -> snackbarHostState.showSnackbar(
                context.getString(R.string.chat_notice_attachment_unreadable, result.filename),
            )
        }
    }

    fun ingestUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch { uris.forEach { ingestUri(it) } }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris -> ingestUris(uris) }
    val documentPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> ingestUris(uris) }

    // The camera app may rotate/kill us while open — keep the scratch target.
    var pendingCapture by rememberSaveable(stateSaver = CameraCaptureSaver) {
        mutableStateOf<CameraCapture?>(null)
    }
    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success ->
        val capture = pendingCapture
        pendingCapture = null
        if (capture == null) return@rememberLauncherForActivityResult
        if (!success) {
            capture.discard()
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            ingestUri(capture.uri)
            capture.discard()
        }
    }

    fun launchCamera() {
        val capture = preparer.newCameraCapture()
        pendingCapture = capture
        takePictureLauncher.launch(capture.uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            launchCamera()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.chat_notice_camera_permission))
            }
        }
    }
    val onTakePhoto: () -> Unit = {
        // The manifest declares CAMERA (QR pairing), which makes the runtime
        // grant mandatory for ACTION_IMAGE_CAPTURE too.
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) launchCamera() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    val downloadArtifact: suspend (String, String) -> Boolean = remember(viewModel, context) {
        { path, fileName ->
            val response = viewModel.readArtifactFile(path)
            response != null &&
                saveToDownloads(context, fileName, mimeTypeFor(fileName)) { out ->
                    writeBase64(response.content.orEmpty(), out, response.size) { _, _ -> }
                    true
                }
        }
    }

    val shareArtifact: suspend (String, String) -> Boolean = remember(viewModel, context) {
        { path, fileName ->
            val response = viewModel.readArtifactFile(path)
            if (response == null) {
                false
            } else {
                val file = runCatching {
                    val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
                    val safeName = fileName.replace(Regex("[/\\\\]"), "_").ifBlank { "artifact" }
                    File(dir, safeName).also { target ->
                        target.outputStream().use { out ->
                            writeBase64(response.content.orEmpty(), out, response.size) { _, _ -> }
                        }
                    }
                }.getOrNull()
                if (file == null) {
                    false
                } else {
                    SharedFileFetch.share(context, file, mimeTypeFor(fileName))
                    true
                }
            }
        }
    }

    val interactions = remember(state.flavor, state.permissionOverrides, codexPlanActions, viewModel, onOpenFile, downloadArtifact, shareArtifact) {
        ChatInteractions(
            flavor = state.flavor,
            permissionOverrides = state.permissionOverrides,
            resolvePermission = viewModel::resolvePermission,
            retryFailedMessage = viewModel::retryFailedMessage,
            codexPlanActions = codexPlanActions,
            implementCodexPlan = viewModel::implementCodexPlan,
            continueCodexPlan = viewModel::continueCodexPlan,
            editInComposer = viewModel::setComposerText,
            submitAction = viewModel::sendAction,
            openArtifact = { path -> onOpenFile(path, null) },
            downloadArtifact = downloadArtifact,
            shareArtifact = shareArtifact,
        )
    }
    val chatDisplay = app.hapi.companion.di.LocalChatDisplay.current

    // 回合完成提示：thinking 从 true 翻回 false（且会话还在线）即一轮跑完。
    // 提示音优先——音效不打断读屏正在读的内容；关掉提示音且读屏开着时，
    // 退化为一句轻量播报（announceForAccessibility 不经过通知，零缓存副作用）。
    val chimeView = LocalView.current
    val finishedCue = stringResource(R.string.chat_reply_finished)
    var wasThinking by remember { mutableStateOf(false) }
    LaunchedEffect(state.header.thinking, state.header.active) {
        if (wasThinking && !state.header.thinking && state.header.active) {
            if (chatDisplay.completionChime) {
                app.hapi.companion.ui.components.CompletionChime.play()
            } else {
                chimeView.announceForAccessibility(finishedCue)
            }
        }
        wasThinking = state.header.thinking
    }
    // 队列/定时操作的结果不能只靠 snackbar：读屏不会自动念新弹出的提示条。
    // 这里只挑队列相关的通知再播一次，别的提示保持原来的 snackbar 行为。
    LaunchedEffect(viewModel, context, chimeView) {
        viewModel.events.collect { event ->
            val notice = (event as? ChatEvent.Notice)?.notice ?: return@collect
            if (notice.isQueuedActionNotice()) {
                chimeView.announceForAccessibility(chatNoticeText(context, notice))
            }
        }
    }
    // 输入栏左下角一个入口「模型与权限」（2026-10-09）：模型 / 思考强度 / 权限
    // 三样合并成一个面板，右上齿轮已删——两个入口看同一个东西是冗余。
    val modelSummary = if (configState.active) stringResource(R.string.chat_config_entry) else null

    // 额度徽标（2026-12-05）：进会话先读一次，之后每 5 分钟续一次；
    // 面板打开时还会再读（CLI 缓存 60s，客户端 30s 内跳过重复）。
    // 会话详情晚到时 machineId 才出现：active 一翻 true 就再试一次。
    LaunchedEffect(state.sessionId, configState.active) {
        viewModel.refreshProviderUsage()
    }
    LaunchedEffect(viewModel) {
        while (true) {
            kotlinx.coroutines.delay(5 * 60_000)
            viewModel.refreshProviderUsage()
        }
    }
    val quota = quotaBadge(configState.providerUsage)
    val contextSize = state.latestUsage?.contextSize
    val contextBudget = state.latestUsage?.let { usage ->
        usage.contextWindow
            ?: app.hapi.protocol.chat.ContextUsage.budgetTokens(usage.model, state.flavor)
    }
    val contextRemainingPercent = if (contextSize != null && contextSize > 0.0 && contextBudget != null) {
        val rem = app.hapi.protocol.chat.ContextUsage.remainingTokens(contextSize, contextBudget)
        app.hapi.protocol.chat.ContextUsage.usedPercent(rem, contextBudget)
    } else {
        null
    }
    val contextBadgeLabel = when {
        contextSize == null || contextSize <= 0.0 -> null
        contextRemainingPercent != null -> stringResource(R.string.chat_composer_context_percent, contextRemainingPercent)
        else -> stringResource(
            R.string.chat_composer_context_tokens,
            app.hapi.protocol.chat.ContextUsage.formatTokens(contextSize),
        )
    }
    val contextBadgeDescription = contextBadgeLabel
    val contextLowWarning = contextRemainingPercent != null && contextRemainingPercent <= 20

    // V4：独立浮动 ChatStatusLine 已移除，底部一簇高度从 154dp 降到 104dp。
    // V4.5：上滑阅读历史时平滑折叠为居中短输入胶囊 + 同行圆形 `↓` 按钮。
    var showJumpToLatest by remember { mutableStateOf(false) }
    var composerExpandedOverride by remember { mutableStateOf(false) }
    LaunchedEffect(showJumpToLatest) {
        if (!showJumpToLatest) composerExpandedOverride = false
    }
    // 用户点开短胶囊后，只要再次开始往上滑历史（且草稿为空、键盘收起），自动收回到短胶囊。
    LaunchedEffect(transcriptList, composerExpandedOverride) {
        if (!composerExpandedOverride) return@LaunchedEffect
        var prevIndex = transcriptList.firstVisibleItemIndex
        var prevOffset = transcriptList.firstVisibleItemScrollOffset
        androidx.compose.runtime.snapshotFlow {
            transcriptList.firstVisibleItemIndex to transcriptList.firstVisibleItemScrollOffset
        }.collect { (idx, off) ->
            val scrolledUp = idx < prevIndex || (idx == prevIndex && off + 24 < prevOffset)
            prevIndex = idx
            prevOffset = off
            if (scrolledUp && composerState.text.isBlank() && attachmentItems.isEmpty()) {
                composerExpandedOverride = false
            }
        }
    }
    val imeOpen = androidx.compose.foundation.layout.WindowInsets.ime
        .getBottom(LocalDensity.current) > 0
    val collapseComposer = showJumpToLatest &&
        !composerExpandedOverride &&
        composerState.text.isBlank() &&
        attachmentItems.isEmpty() &&
        !imeOpen &&
        dictationState is DictationState.Idle &&
        queuedRows.isEmpty() &&
        state.header.active &&
        !state.isInitialLoading &&
        !state.loadFailed

    val navBarBottom = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues()
        .calculateBottomPadding()
    val initialBottomClusterPx = with(LocalDensity.current) { (104.dp + navBarBottom).roundToPx() }
    var expandedBottomHeightPx by remember { mutableStateOf(initialBottomClusterPx) }
    val expandedBottomHeight = with(LocalDensity.current) { expandedBottomHeightPx.toDp() }
    val bottomScrimHeight = if (collapseComposer) 68.dp + navBarBottom + 28.dp else expandedBottomHeight + 28.dp
    val bottomCluster: @Composable () -> Unit = {
        app.hapi.companion.ui.theme.ReadingColumn {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                AnimatedVisibility(
                    visible = !state.header.active && !state.isInitialLoading && !state.loadFailed,
                    enter = Motion.bannerEnter,
                    exit = Motion.bannerExit,
                ) {
                    InactiveSessionBar(onReopen = viewModel::reopenSession)
                }
                QueuedMessagesBar(
                    rows = queuedRows,
                    onSteer = viewModel::steerQueuedMessage,
                    onRetry = viewModel::retryIndeterminateMessage,
                    onEdit = viewModel::editQueuedMessage,
                    onCancel = viewModel::cancelQueuedMessage,
                    onMerge = viewModel::mergeQueuedMessages,
                    mergePending = queuedOpInFlight,
                    onReschedule = viewModel::rescheduleQueuedMessage,
                    onRescheduleBlocked = viewModel::notifyScheduledRescheduleBlocked,
                )
                androidx.compose.animation.AnimatedContent(
                    targetState = collapseComposer,
                    contentAlignment = Alignment.BottomCenter,
                    transitionSpec = {
                        ((fadeIn(tween(Motion.Quick, easing = Motion.Effects)) +
                            scaleIn(initialScale = 0.94f, animationSpec = tween(Motion.Quick, easing = Motion.Effects))) togetherWith
                            (fadeOut(tween(Motion.Micro, easing = Motion.Effects)) +
                                scaleOut(targetScale = 0.94f, animationSpec = tween(Motion.Micro, easing = Motion.Effects))))
                            .using(SizeTransform(clip = false) { _, _ -> snap() })
                    },
                    label = "chat-composer-collapse",
                ) { collapsed ->
                    if (collapsed) {
                        app.hapi.companion.feature.chat.composer.CollapsedComposerRow(
                            hazeState = app.hapi.companion.ui.components.LocalHapiPageHazeState.current,
                            jumpingLatest = jumpingLatest,
                            onExpand = {
                                composerExpandedOverride = true
                                viewModel.requestComposerFocus()
                            },
                            onJumpToLatest = viewModel::jumpToLatest,
                        )
                    } else {
                        ChatComposer(
                            state = composerState,
                            hazeState = app.hapi.companion.ui.components.LocalHapiPageHazeState.current,
                            onTextChange = viewModel::setComposerInput,
                            onSend = {
                                if (chatDisplay.sendChime) {
                                    app.hapi.companion.ui.components.CompletionChime.playSend()
                                }
                                viewModel.sendMessage()
                            },
                            onSendSteer = {
                                if (chatDisplay.sendChime) {
                                    app.hapi.companion.ui.components.CompletionChime.playSend()
                                }
                                viewModel.sendMessage(steer = true)
                            },
                            onAbort = viewModel::abortSession,
                            attachments = attachmentItems,
                            onAddAttachment = { attachmentSheetOpen = true },
                            onAttachmentRetry = viewModel.attachments::retry,
                            onAttachmentRemove = viewModel.attachments::remove,
                            modelLabel = modelSummary,
                            quotaBadge = quota?.first,
                            quotaDescription = quota?.second,
                            contextBadge = contextBadgeLabel,
                            contextDescription = contextBadgeDescription,
                            contextLowWarning = contextLowWarning,
                            onOpenContextUsage = if (contextSize != null && contextSize > 0.0) {
                                { contextStatusOpen = true }
                            } else {
                                null
                            },
                            onOpenModelConfig = { configSheetOpen = true },
                            onExpandEditor = { expandEditorOpen = true },
                            slashSuggestions = slashSuggestions,
                            onSlashCommandSelected = viewModel::selectSlashCommand,
                            skillSuggestions = skillSuggestions,
                            onSkillSelected = viewModel::selectSkill,
                            mentionSuggestions = mentionSuggestions,
                            onSessionMentionSelected = viewModel::selectSessionMention,
                            dictation = if (dictationAvailable) dictationState else null,
                            onDictationToggle = onDictationToggle,
                            onDictationCancel = { dictation?.cancel() },
                            hardwareEnterSends = chatDisplay.hardwareEnterSends,
                        )
                    }
                }
            }
        }
    }

    val pageTransitionRunning = !app.hapi.companion.ui.components.LocalPageTransitionSettled.current

    val latestSessionNames by androidx.compose.runtime.rememberUpdatedState(sessionNames)
    val sessionNameResolver = remember { { id: String -> latestSessionNames[id] } }
    val richBlockRenderer = remember(interactions) {
        @Composable { block: app.hapi.companion.ui.markdown.RichBlock, _: String ->
            RichBlockView(
                block = block,
                onAction = interactions.submitAction,
                onOpenArtifact = interactions.openArtifact,
                onDownloadArtifact = interactions.downloadArtifact,
                onShareArtifact = interactions.shareArtifact,
            )
        }
    }
    val openUiRenderer = remember(interactions) {
        @Composable { source: String ->
            OpenUiBlockView(
                source = source,
                onAction = interactions.submitAction,
            )
        }
    }
    CompositionLocalProvider(
        LocalMarkdownRenderCache provides viewModel.markdownCache,
        LocalChatMedia provides media,
        LocalChatHubUrl provides viewModel.hubUrl,
        LocalMarkdownLinkHandler provides rememberChatLinkHandler(
            onOpenFile = onOpenFile,
            onOpenSession = onOpenSession,
        ),
        LocalChatInteractions provides interactions,
        LocalRichBlockRenderer provides richBlockRenderer,
        LocalOpenUiRenderer provides openUiRenderer,
        app.hapi.companion.di.LocalOrchestrationSettingsOpener provides onOpenOrchestrationSettings,
        app.hapi.companion.di.LocalSessionLinkOpener provides onOpenSession,
        app.hapi.companion.di.LocalSessionNameResolver provides sessionNameResolver,
    ) {
        // Repair follows every content revision, including streaming updates that
        // keep the block count and history page unchanged.
        A11yCacheRepair(
            listOf(state.blocks.size, state.historyVersion, state.messagesVersion, state.tailRevision),
        )
        // 顶栏浮层（2026-11-04）：消息铺满，滚动时从顶栏背后穿过去。
        HapiOverlayScaffold(
            modifier = modifier.fillMaxSize(),
            initialTopBarHeight = 82.dp,
            snackbarHost = {
                HapiSnackbarHost(
                    snackbarHostState,
                    modifier = Modifier.padding(bottom = expandedBottomHeight),
                )
            },
            topBar = {
                val scratchlistCount by viewModel.scratchlistCount.collectAsState()
                val parentNavigation = parentSessionNavigation(state.header)
                HapiFloatingTopBar(
                    title = "",
                    hideTitleCapsule = true,
                    navigation = {
                        IconButton(onClick = onBack) {
                            Icon(
                                painterResource(R.drawable.ic_arrow_back_stroke),
                                contentDescription = stringResource(R.string.chat_back),
                            )
                        }
                    },
                    centerContent = {
                        ChatMascotTopStage(
                            header = state.header,
                            flavor = state.flavor,
                            mascot = state.mascot,
                            reconnecting = reconnecting,
                            titleGraceActive = titleGraceActive,
                            titleFocus = titleFocus,
                            onClick = {
                                when {
                                    reconnecting -> viewModel.retry()
                                    state.mascot.mascotState is app.hapi.companion.ui.components.AgentMascotState.NeedsAttention ->
                                        pendingApprovalsOpen = true
                                    else -> onOpenProcessOverview()
                                }
                            },
                        )
                    },
                    actions = {
                        SessionOverflowMenu(
                            active = state.header.active,
                            onOpenHistory = { historyOpen = true },
                            onOpenFiles = onOpenFiles,
                            parentSessionName = parentNavigation?.name,
                            onOpenParentSession = parentNavigation?.let { action ->
                                { onOpenSession(action.sessionId) }
                            },
                            scratchlistCount = scratchlistCount,
                            onOpenScratchlist = if (viewModel.scratchlistEnabled) onOpenScratchlist else null,
                            onRename = { renameDialogOpen = true },
                            onCopyReference = copyReference,
                            onMarkUnread = markUnread,
                            onReopen = viewModel::reopenSession,
                            onDelete = { deleteDialogOpen = true },
                            onParkDraft = if (viewModel.scratchlistEnabled && composerState.text.isNotBlank()) {
                                viewModel::parkComposerDraft
                            } else {
                                null
                            },
                        )
                    },
                )
            },
            floatingTopBar = true,
        ) { inner ->
            // 聊天页保留背景光（2026-12-13 曹大人：聊天页停留最长，也要光），
            // 只让它做环境光：整页罩一层页面底色（V2.1：深 32% / 浅 28%），
            // 天光、星海与烛光能穿过气泡和输入条。正文直接铺在光上；这个浓度
            // 下表意足够，字仍压得住（对比度需在真机复核）。
            val pageScrim = MaterialTheme.colorScheme.background
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        pageScrim.copy(
                            alpha = if (MaterialTheme.hapi.isDark) 0.32f else 0.28f,
                        ),
                    ),
            ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (routineHeader != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = inner.calculateTopPadding()),
                    ) {
                        routineHeader()
                    }
                }
                modelError?.let { ModelErrorBanner(it, viewModel::resolveModelError) }
                Box(modifier = Modifier.weight(1f)) {
                    val contentTopInset = if (routineHeader == null) inner.calculateTopPadding() else 0.dp
                    val contentBottomInset = expandedBottomHeight + 16.dp
                    // 加载 → 内容 / 空 / 出错之间淡换（2026-11-04）。之前是
                    // 一帧硬切：首屏加载完「啪」地换成一片消息，看着像闪屏。
                    // 只动透明度：转录区是超高列表，做位移会掉帧。
                    val mode = when {
                        state.isInitialLoading -> ChatStateMode.Loading
                        state.loadFailed -> ChatStateMode.Failed
                        state.blocks.isEmpty() && !state.hasMore -> ChatStateMode.Empty
                        else -> ChatStateMode.Transcript
                    }
                    // 加载态切正文统一走轻量纯透明度过渡（150ms 淡入 / 90ms 淡出），
                    // 彻底取消转场期间的 EnterTransition.None 单帧硬切。
                    androidx.compose.animation.AnimatedContent(
                        targetState = mode,
                        transitionSpec = {
                            if (initialState == ChatStateMode.Loading ||
                                targetState == ChatStateMode.Loading
                            ) {
                                androidx.compose.animation.fadeIn(tween(Motion.Quick, easing = Motion.Effects)) togetherWith
                                    androidx.compose.animation.fadeOut(tween(Motion.Micro, easing = Motion.Effects))
                            } else {
                                androidx.compose.animation.fadeIn(tween(Motion.Standard, easing = Motion.Effects)) togetherWith
                                    androidx.compose.animation.fadeOut(tween(Motion.Standard, easing = Motion.Effects))
                            }
                        },
                        label = "chat-state",
                    ) { current ->
                        when (current) {
                            ChatStateMode.Loading -> ChatSkeleton(Modifier.fillMaxSize())
                            ChatStateMode.Failed -> LoadFailed(onRetry = viewModel::retry)
                            ChatStateMode.Empty -> EmptyChat(
                                topInset = contentTopInset,
                                bottomInset = contentBottomInset,
                            )
                            ChatStateMode.Transcript -> ChatTranscript(
                                state = state, paging = historyPaging, jumpToken = jumpToken,
                                jumpingLatest = jumpingLatest,
                                onViewport = viewModel::readingViewportChanged,
                                onLayout = viewModel::historyLaidOut,
                                onRetryHistory = viewModel::loadOlder,
                                onJumpToLatest = viewModel::jumpToLatest,
                                onQuote = viewModel::quoteIntoComposer,
                                onFork = viewModel::forkSession,
                                // 还在跑或有排队消息时 hub 会拒绝分叉；确认框先说明。
                                forkBlocked = state.header.thinking || queuedRows.isNotEmpty(),
                                onNeedOlder = viewModel::loadOlder,
                                jumpRequest = jumpRequest,
                                onOpenTurnProcess = onOpenTurnProcess,
                                onShowJumpChange = { showJumpToLatest = it },
                                listState = transcriptList, readingState = readingState,
                                topInset = contentTopInset,
                                // 滚到最底时最后一行要能完整露出来：锚定展开态底栏高度，
                                // 上滑折叠成短胶囊时不改 LazyColumn contentPadding，彻底消除跨阈值重测抖动。
                                bottomInset = contentBottomInset,
                            )
                        }
                    }
                    // 压在内容上方绘制：完成时 100% 补满再淡出，不会被转录区盖住。
                    InlineLoading(
                        loading = mode == ChatStateMode.Loading,
                        label = stringResource(R.string.chat_loading_messages),
                        slowLabel = stringResource(R.string.chat_loading_messages_slow),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = MaterialTheme.spacing.xxl),
                    )
                    if (!state.loadFailed) state.warning?.let { warning ->
                        Box(Modifier.align(Alignment.TopCenter).padding(MaterialTheme.spacing.md)) {
                            DegradedBanner(warning, viewModel::retry)
                        }
                    }
                }
            }
            // V4.5 底部羽化遮罩：镜像顶栏渐变，drawWithCache 缓存 Brush 零每帧分配。
            val isDarkChat = MaterialTheme.hapi.isDark
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(bottomScrimHeight)
                    .drawWithCache {
                        val brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                            0f to androidx.compose.ui.graphics.Color.Transparent,
                            0.28f to pageScrim.copy(alpha = if (isDarkChat) 0.42f else 0.48f),
                            0.68f to pageScrim.copy(alpha = if (isDarkChat) 0.82f else 0.86f),
                            1f to pageScrim.copy(alpha = if (isDarkChat) 0.94f else 0.96f),
                        )
                        onDrawBehind { drawRect(brush = brush) }
                    },
            )
            // 展开态下只要仍在历史上方，独立保留圆形 `↓` 回到底部按钮，点开短胶囊也不会消失。
            AnimatedVisibility(
                visible = showJumpToLatest && !collapseComposer,
                enter = fadeIn(tween(Motion.Quick, easing = Motion.Effects)) +
                    scaleIn(initialScale = 0.85f, animationSpec = tween(Motion.Quick, easing = Motion.Effects)),
                exit = fadeOut(tween(Motion.Micro, easing = Motion.Effects)) +
                    scaleOut(targetScale = 0.85f, animationSpec = tween(Motion.Micro, easing = Motion.Effects)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = MaterialTheme.spacing.xl, bottom = expandedBottomHeight + 10.dp),
            ) {
                val jumpGlass = MaterialTheme.hapi.glassSurface != null
                val jumpFill = app.hapi.companion.ui.theme.hapiCardColor(MaterialTheme.colorScheme.surfaceContainerLow)
                val jumpDesc = stringResource(R.string.chat_back_to_latest)
                val jumpInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                app.hapi.companion.ui.components.PlainSurface(
                    color = if (jumpGlass) androidx.compose.ui.graphics.Color.Transparent else jumpFill,
                    shape = CircleShape,
                    border = if (jumpGlass) null else androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(
                            enabled = !jumpingLatest,
                            interactionSource = jumpInteraction,
                            indication = null,
                            role = androidx.compose.ui.semantics.Role.Button,
                            onClick = viewModel::jumpToLatest,
                        )
                        .semantics { contentDescription = jumpDesc }
                        .testTag("chat-latest-expanded"),
                    backdrop = if (jumpGlass) {
                        {
                            HapiGlassBackdrop(
                                shape = CircleShape,
                                lensRadius = 22.dp,
                                lensEdge = 6.dp,
                                hazeState = app.hapi.companion.ui.components.LocalHapiPageHazeState.current,
                                blurRadius = 12.dp,
                                probeName = "展开态回底按钮",
                                refract = true,
                            )
                        }
                    } else {
                        null
                    },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (jumpingLatest) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(R.drawable.ic_chevron_down_stroke),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
            // 底部一簇浮在消息列表上方：仅在展开态更新展开基准高度，折叠过渡期间不回写重测整表。
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged {
                        if (!collapseComposer && it.height > 0) {
                            expandedBottomHeightPx = it.height
                        }
                    },
            ) {
                bottomCluster()
            }
            }
            }
    }

    if (attachmentSheetOpen) {
        AttachmentPickerSheet(
            onDismiss = { attachmentSheetOpen = false },
            onPickPhotos = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                )
            },
            onTakePhoto = onTakePhoto,
            onPickFiles = { documentPickerLauncher.launch(arrayOf("*/*")) },
            onSchedule = if (composerState.text.isNotBlank()) {
                { scheduleOpen = true }
            } else {
                null
            },
        )
    }
    if (configSheetOpen) {
        // Quota is read when the sheet opens; the view model skips repeats
        // within 30s and the CLI caches for 60s.
        LaunchedEffect(configSheetOpen) { viewModel.refreshProviderUsage() }
        SessionConfigSheet(
            config = configState,
            onDismiss = { configSheetOpen = false },
            onSetPermissionMode = viewModel::setPermissionMode,
            onSetModel = viewModel::setModel,
            onSetEffort = viewModel::setEffort,
            onLoadModelOptions = viewModel::loadModelOptions,
            onRefreshUsage = { viewModel.refreshProviderUsage(force = true) },
        )
    }
    if (scheduleOpen) {
        app.hapi.companion.feature.chat.composer.ScheduleSendSheet(
            onDismiss = { scheduleOpen = false },
            onPick = { at -> viewModel.sendScheduled(at) },
        )
    }
    if (runStatusOpen) {
        state.runStatus?.let { status ->
            ChatRunStatusSheet(
                status = status,
                onDismiss = { runStatusOpen = false },
            )
        }
    }
    if (contextStatusOpen && contextSize != null && contextSize > 0.0) {
        ContextUsageDialog(
            contextSize = contextSize,
            contextBudget = contextBudget,
            cacheRead = state.latestUsage?.cacheRead,
            onDismiss = { contextStatusOpen = false },
            quotaDescription = quota?.second,
            onOpenModelConfig = if (configState.active) ({ configSheetOpen = true }) else null,
            runStatusAvailable = state.runStatus != null,
            onOpenRunStatus = { runStatusOpen = true },
            pendingPermissions = state.pendingPermissions,
            onOpenPendingApproval = { pendingApprovalsOpen = true },
        )
    }
    // 请求都处理完就收起面板；留着空面板会让人以为还没批完。
    LaunchedEffect(state.pendingApprovals.isEmpty()) {
        if (state.pendingApprovals.isEmpty()) pendingApprovalsOpen = false
    }
    if (pendingApprovalsOpen) {
        PendingApprovalsSheet(
            requests = state.pendingApprovals,
            onAllow = { id -> viewModel.resolvePermission(id, PermissionAction.Allow) },
            onDeny = { id -> viewModel.resolvePermission(id, PermissionAction.Deny) },
            onDismiss = { pendingApprovalsOpen = false },
        )
    }
    if (expandEditorOpen) {
        // 放大编辑：内容与底部输入框共用同一份草稿，关掉即同步。
        ExpandedComposerDialog(
            text = composerState.text,
            onTextChange = viewModel::setComposerText,
            onDismiss = { expandEditorOpen = false },
        )
    }
    // 跳到某条消息：先确保它在窗口里（索引里的旧消息可能还没加载），
    // 再让转录区自己换算行号滚过去。手动跳转会离开跟随末尾的状态。
    // 深跳可能要翻十几页（2026-12-13）：超过 0.7 秒还没到位就播报一句
    // 「正在定位」，别让读屏用户以为点了没反应。
    val jumpToBlock: (String) -> Unit = { blockId ->
        readingState.followsTail = false
        scope.launch {
            var done = false
            val locating = context.getString(R.string.chat_jump_locating)
            val announceJob = launch {
                kotlinx.coroutines.delay(700)
                if (!done) chimeView.announceForAccessibility(locating)
            }
            val resolved = viewModel.ensureMessageLoaded(blockId)
            done = true
            announceJob.cancel()
            if (resolved != null) {
                jumpRequest = resolved to System.nanoTime()
            } else {
                snackbarHostState.showSnackbar(
                    context.getString(R.string.chat_history_jump_failed),
                )
            }
        }
    }
    var consumedInitialJump by rememberSaveable(initialJumpMessageId) { mutableStateOf(false) }
    LaunchedEffect(initialJumpMessageId, state.isInitialLoading) {
        val target = initialJumpMessageId ?: return@LaunchedEffect
        if (consumedInitialJump || state.isInitialLoading) return@LaunchedEffect
        consumedInitialJump = true
        jumpToBlock(target)
    }
    if (historyOpen) {
        // 面板打开期间把历史翻到底：不然只索引到预载的那几十条，
        // 装了几天之后打开就只剩今天的（2026-10-18 曹大人报的）。
        // 面板一关，这个协程被取消，翻页随之停下。
        LaunchedEffect(Unit) { viewModel.loadFullHistory() }
        ChatSearchSheet(
            blocks = state.blocks,
            onJump = { blockId ->
                historyOpen = false
                jumpToBlock(blockId)
            },
            onDismiss = { historyOpen = false },
            media = media,
            indexing = historyIndexing,
            historyIndex = historyIndex,
            remoteSearch = { query -> viewModel.searchContentRemote(query).orEmpty() },
        )
    }
    if (renameDialogOpen) {
        RenameSessionDialog(
            initialName = state.header.name ?: state.header.title,
            onConfirm = { name ->
                renameDialogOpen = false
                viewModel.renameSession(name)
            },
            onDismiss = { renameDialogOpen = false },
        )
    }
    if (deleteDialogOpen) {
        DeleteSessionDialog(
            sessionTitle = state.header.title,
            onConfirm = { deleteLocalRecords ->
                deleteDialogOpen = false
                viewModel.deleteSession(deleteLocalRecords)
            },
            onDismiss = { deleteDialogOpen = false },
            warning = sessionTag?.let { stringResource(R.string.sessions_task_warning) },
        )
    }
}

internal data class ParentSessionNavigation(
    val sessionId: String,
    val name: String,
)

internal fun parentSessionNavigation(header: ChatHeaderUi): ParentSessionNavigation? {
    val sessionId = header.parentSessionId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val name = header.parentName?.trim()?.takeIf { it.isNotEmpty() } ?: sessionId.take(8)
    return ParentSessionNavigation(sessionId = sessionId, name = name)
}

/**
 * Top-bar ⋮ menu: navigation entries first (Files always, Scratchlist with
 * entry count when enabled), then Rename always; Reopen only for inactive
 * sessions; Delete last.
 */
@Composable
private fun SessionOverflowMenu(
    active: Boolean,
    onOpenHistory: () -> Unit = {},
    onRename: () -> Unit,
    onReopen: () -> Unit,
    onDelete: () -> Unit,
    onOpenFiles: () -> Unit = {},
    /** 子窗口专属；根会话传 null，菜单不显示入口。 */
    parentSessionName: String? = null,
    onOpenParentSession: (() -> Unit)? = null,
    /** Entry-count suffix on the scratchlist row. */
    scratchlistCount: Int = 0,
    /** null ⇒ scratchlist row hidden (feature off / tests). */
    onOpenScratchlist: (() -> Unit)? = null,
    /** null ⇒ hidden (scratchlist off or empty composer). */
    onParkDraft: (() -> Unit)? = null,
    onCopyReference: (() -> Unit)? = null,
    onMarkUnread: (() -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    val menuAnchor = rememberHapiMenuAnchor()
    val actionsLabel = stringResource(R.string.chat_session_actions)
    IconButton(onClick = { open = true }, modifier = menuAnchor.modifier) {
        // 展开时 ⋮ 形变成叉（M-28）；读屏文案保持「会话操作」，因为该按钮只负责打开。
        HapiMenuIcon(
            expanded = open,
            collapsedIcon = ImageVector.vectorResource(R.drawable.ic_more_vert_stroke),
            collapsedDescription = actionsLabel,
            expandedDescription = actionsLabel,
        )
    }
    HapiDropdownMenu(
        expanded = open,
        onDismissRequest = { open = false },
        anchor = menuAnchor.bounds,
    ) {
        HapiMenuItem(
            text = { Text(stringResource(R.string.chat_history_find)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
            onClick = {
                open = false
                onOpenHistory()
            },
        )
        HorizontalDivider()
        if (onOpenParentSession != null && parentSessionName != null) {
            HapiMenuItem(
                text = { Text(stringResource(R.string.chat_action_open_parent_window, parentSessionName)) },
                onClick = {
                    open = false
                    onOpenParentSession()
                },
            )
            HorizontalDivider()
        }
        onCopyReference?.let { copy ->
            HapiMenuItem(
                text = { Text(stringResource(R.string.sessions_action_copy_reference)) },
                onClick = {
                    open = false
                    copy()
                },
            )
        }
        onMarkUnread?.let { mark ->
            HapiMenuItem(
                text = { Text(stringResource(R.string.sessions_action_mark_unread)) },
                onClick = {
                    open = false
                    mark()
                },
            )
        }
        HorizontalDivider()
        HapiMenuItem(
            text = { Text(stringResource(R.string.chat_open_files)) },
            leadingIcon = { Icon(FolderGlyph, contentDescription = null) },
            onClick = {
                open = false
                onOpenFiles()
            },
        )
        if (onOpenScratchlist != null) {
            HapiMenuItem(
                text = {
                    Text(
                        if (scratchlistCount > 0) {
                            stringResource(R.string.chat_open_scratchlist_count, scratchlistCount)
                        } else {
                            stringResource(R.string.chat_open_scratchlist)
                        },
                    )
                },
                onClick = {
                    open = false
                    onOpenScratchlist()
                },
            )
        }
        HorizontalDivider()
        HapiMenuItem(
            text = { Text(stringResource(R.string.sessions_action_rename)) },
            onClick = {
                open = false
                onRename()
            },
        )
        if (onParkDraft != null) {
            HapiMenuItem(
                text = { Text(stringResource(R.string.chat_park_draft)) },
                onClick = {
                    open = false
                    onParkDraft()
                },
            )
        }
        if (!active) {
            HapiMenuItem(
                text = { Text(stringResource(R.string.sessions_action_reopen)) },
                onClick = {
                    open = false
                    onReopen()
                },
            )
        }
        HapiMenuItem(
            text = { Text(stringResource(R.string.sessions_action_delete), color = MaterialTheme.colorScheme.error) },
            onClick = {
                open = false
                onDelete()
            },
        )
    }
}

/**
 * Inactive-session affordance above the composer: sending auto-resumes
 * (B-M3ab), Reopen is the explicit restart without a message.
 */
@Composable
private fun InactiveSessionBar(onReopen: () -> Unit) {
    // V2.1 液态玻璃胶囊（2026-12-15）：与下方 ChatStatusLine、ChatComposer 统一悬浮玻璃语言。
    val glass = MaterialTheme.hapi.glassSurface != null
    val capsuleShape = androidx.compose.foundation.shape.RoundedCornerShape(percent = 50)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = MaterialTheme.spacing.xxl,
                vertical = MaterialTheme.spacing.xs,
            ),
    ) {
        if (glass) {
            HapiGlassBackdrop(
                shape = capsuleShape,
                lensRadius = 24.dp,
                lensEdge = 6.dp,
                hazeState = app.hapi.companion.ui.components.LocalHapiPageHazeState.current,
                blurRadius = 12.dp,
                probeName = "归档恢复胶囊",
                refract = true,
            )
        } else {
            Box(
                Modifier
                    .matchParentSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, capsuleShape),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(start = MaterialTheme.spacing.xxl, end = MaterialTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.chat_inactive_bar),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            HapiTextButton(onClick = onReopen) {
                Text(stringResource(R.string.sessions_action_reopen))
            }
        }
    }
}

/**
 * V4 方案 A 顶栏居中舞台：
 * - 上层：32dp 像素吉祥物（无外框，右下角带在线/离线状态圆点）；
 * - 间距 4dp；
 * - 下层：单行细液态玻璃胶囊（默认会话标题；进会话前 2 秒强制显示会话标题，之后平滑
 *   过渡到当前运行态/工具名/待审批文案；重连时显示重连提示）。
 * - 整块合并为 >= 48dp 触控区，挂 `pageTitleFocus` + `heading()`，不挂 `liveRegion`。
 */
@Composable
private fun ChatMascotTopStage(
    header: ChatHeaderUi,
    flavor: String?,
    mascot: ChatMascotUiState,
    reconnecting: Boolean,
    titleGraceActive: Boolean,
    titleFocus: androidx.compose.ui.focus.FocusRequester,
    onClick: () -> Unit,
) {
    val reconnectingText = stringResource(R.string.chat_reconnecting_retry)
    val attentionText = stringResource(R.string.mascot_status_attention, mascot.pendingCount.coerceAtLeast(1))
    val thinkingText = stringResource(R.string.mascot_status_thinking)
    val workingText = stringResource(R.string.mascot_status_working)
    val capsuleText = resolveTopBarCapsuleLabel(
        title = header.title,
        mascotState = mascot,
        showTitleGraceWindow = titleGraceActive,
        reconnecting = reconnecting,
        reconnectingLabel = reconnectingText,
        thinkingLabel = thinkingText,
        workingFallbackLabel = workingText,
        attentionLabel = attentionText,
    )
    val isAttention = mascot.mascotState is app.hapi.companion.ui.components.AgentMascotState.NeedsAttention
    val isActiveWork = mascot.mascotState is app.hapi.companion.ui.components.AgentMascotState.Thinking ||
        mascot.mascotState is app.hapi.companion.ui.components.AgentMascotState.Working
    val liveStatusSpoken = when {
        reconnecting -> reconnectingText
        isAttention -> attentionText
        isActiveWork -> mascot.liveActivityLabel?.takeIf { it.isNotBlank() } ?: workingText
        header.active -> stringResource(R.string.chat_status_online)
        else -> stringResource(R.string.chat_status_offline)
    }
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .pageTitleFocus(titleFocus)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = androidx.compose.ui.semantics.Role.Button,
                onClick = onClick,
            )
            .clearAndSetSemantics {
                heading()
                role = androidx.compose.ui.semantics.Role.Button
                contentDescription = header.title
                stateDescription = liveStatusSpoken
                semanticsOnClick {
                    onClick()
                    true
                }
            },
    ) {
        val haloBg = MaterialTheme.colorScheme.background
        val haloIsDark = MaterialTheme.hapi.isDark
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.drawWithCache {
                val radius = size.minDimension * 0.95f
                val haloCenter = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
                val brush = androidx.compose.ui.graphics.Brush.radialGradient(
                    0f to haloBg.copy(alpha = if (haloIsDark) 0.74f else 0.80f),
                    0.55f to haloBg.copy(alpha = if (haloIsDark) 0.38f else 0.42f),
                    1f to androidx.compose.ui.graphics.Color.Transparent,
                    center = haloCenter,
                    radius = radius,
                )
                onDrawBehind {
                    drawCircle(brush = brush, radius = radius, center = haloCenter)
                }
            },
        ) {
            app.hapi.companion.ui.components.AgentMascot(
                flavor = flavor,
                state = mascot.mascotState,
                size = 32.dp,
                online = header.active,
            )
        }
        app.hapi.companion.ui.components.HapiTopBarThinCapsule {
            androidx.compose.animation.AnimatedContent(
                targetState = capsuleText,
                transitionSpec = {
                    fadeIn(tween(Motion.Quick, easing = Motion.Effects)) togetherWith
                        fadeOut(tween(Motion.Micro, easing = Motion.Effects))
                },
                label = "chat-topbar-capsule-text",
            ) { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = when {
                        reconnecting -> MaterialTheme.colorScheme.error
                        isAttention && !titleGraceActive -> MaterialTheme.hapiSemantic.attention
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun DegradedBanner(warning: String, onRetry: () -> Unit) {
    PlainSurface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = warning,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = MaterialTheme.spacing.xxl, top = MaterialTheme.spacing.sm, bottom = MaterialTheme.spacing.sm),
            )
            HapiTextButton(onClick = onRetry) { Text(stringResource(R.string.chat_retry)) }
        }
    }
}

// ----------------------------------------------------------------- states --

@Composable
private fun LoadFailed(onRetry: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        app.hapi.companion.ui.components.EmptyView(
            icon = Icons.Filled.Warning,
            title = stringResource(R.string.chat_load_failed_title),
            message = stringResource(R.string.chat_load_failed_hint),
            actionLabel = stringResource(R.string.chat_retry),
            onAction = onRetry,
        )
    }
}

@Composable
private fun EmptyChat(
    topInset: androidx.compose.ui.unit.Dp = 0.dp,
    bottomInset: androidx.compose.ui.unit.Dp = 0.dp,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = topInset, bottom = bottomInset),
        contentAlignment = Alignment.Center,
    ) {
        app.hapi.companion.ui.components.EmptyView(
            icon = Icons.Filled.Edit,
            title = stringResource(R.string.chat_empty_title),
            message = stringResource(R.string.chat_empty_hint),
        )
    }
}

// ------------------------------------------------------------- notices --

/**
 * Localize a [ChatNotice] (B-M5a). Server/exception detail text, when
 * present, is shown verbatim — matching the pre-i18n `message ?: fallback`
 * behavior — so hub-side wording is never mistranslated.
 */
internal fun chatNoticeText(context: Context, notice: ChatNotice): String = when (notice) {
    ChatNotice.DraftParked -> context.getString(R.string.chat_notice_draft_parked)
    ChatNotice.ScratchlistFull -> context.getString(R.string.chat_notice_scratchlist_full)
    ChatNotice.ScratchlistParkFailed -> context.getString(R.string.chat_notice_park_failed)
    ChatNotice.AttachmentsUploading -> context.getString(R.string.chat_notice_attachments_uploading)
    ChatNotice.ScheduledNoAttachments -> context.getString(R.string.chat_notice_scheduled_no_attachments)
    ChatNotice.ResumeFailed -> context.getString(R.string.chat_notice_resume_failed)
    ChatNotice.QueuedEditKeptDraft -> context.getString(R.string.chat_notice_edit_kept_draft)
    ChatNotice.QueuedAlreadyDelivered -> context.getString(R.string.chat_notice_already_delivered)
    ChatNotice.QueuedCancelled -> context.getString(R.string.chat_notice_queued_cancelled)
    ChatNotice.QueuedCancelHeldBusy -> context.getString(R.string.chat_notice_queued_cancel_busy)
    ChatNotice.ScheduledTimeInvalid -> context.getString(R.string.chat_schedule_in_past)
    ChatNotice.ScheduledRescheduleNoAttachments -> context.getString(R.string.chat_notice_reschedule_no_attachments)
    ChatNotice.ScheduledRescheduleKept -> context.getString(R.string.chat_notice_reschedule_kept)
    is ChatNotice.ScheduledRescheduled -> context.getString(
        R.string.chat_notice_scheduled_rescheduled,
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(notice.atMillis)),
    )
    ChatNotice.QueuedMergeBusy -> context.getString(R.string.chat_notice_merge_busy)
    ChatNotice.QueuedRetryPending -> context.getString(R.string.chat_notice_retry_pending)
    ChatNotice.QueuedMessageGone -> context.getString(R.string.chat_notice_message_gone)
    ChatNotice.PermissionAlreadyHandled -> context.getString(R.string.chat_notice_request_already_handled)
    ChatNotice.DeleteConflictActive -> context.getString(R.string.sessions_error_delete_active)
    is ChatNotice.ModelErrorFailed -> notice.detail ?: context.getString(R.string.chat_model_error_failed)
    is ChatNotice.AbortFailed -> notice.detail ?: context.getString(R.string.chat_notice_abort_failed)
    is ChatNotice.RenameFailed -> notice.detail ?: context.getString(R.string.chat_notice_rename_failed)
    is ChatNotice.DeleteFailed -> notice.detail ?: context.getString(R.string.chat_notice_delete_failed)
    is ChatNotice.ReopenFailed -> notice.detail ?: context.getString(R.string.sessions_reopen_failed_fallback)
    is ChatNotice.ForkFailed -> notice.detail ?: context.getString(R.string.chat_notice_fork_failed)
    is ChatNotice.CancelQueuedFailed -> notice.detail ?: context.getString(R.string.chat_notice_cancel_failed)
    is ChatNotice.SteerFailed -> notice.detail ?: context.getString(R.string.chat_notice_steer_failed)
    is ChatNotice.PermissionRequestFailed -> notice.detail ?: context.getString(R.string.chat_notice_request_failed)
    is ChatNotice.ModelsLoadFailed -> notice.detail ?: context.getString(R.string.chat_notice_models_failed)
    is ChatNotice.ConfigUpdateFailed -> notice.detail ?: context.getString(R.string.chat_notice_config_failed)
}

/**
 * 队列/定时操作的结果要有声。snackbar 是视觉提示，读屏不会自动替它播报；
 * 这里挑出这条管路用到的通知，在 ChatScreen 里补一次 announceForAccessibility。
 */
private fun ChatNotice.isQueuedActionNotice(): Boolean = when (this) {
    ChatNotice.QueuedCancelled,
    ChatNotice.QueuedCancelHeldBusy,
    ChatNotice.QueuedAlreadyDelivered,
    ChatNotice.ScheduledTimeInvalid,
    ChatNotice.ScheduledRescheduleNoAttachments,
    ChatNotice.ScheduledRescheduleKept,
    ChatNotice.QueuedRetryPending,
    ChatNotice.QueuedMessageGone,
    is ChatNotice.ScheduledRescheduled,
    is ChatNotice.CancelQueuedFailed -> true
    else -> false
}



/** 聊天区的四种整体状态。只用来做淡换，不参与业务判断。 */
private enum class ChatStateMode { Loading, Failed, Empty, Transcript }

/**
 * 输入栏额度徽标：视觉只放得下「5h 88%」，读屏念全「额度：5 小时剩余 88%」。
 * 面板里那一排（SessionConfigSheet）仍是完整列表；这里只挑 5 小时窗口。
 * 拿不到数据、或 agy 没有会话模型（窗口带分组前缀）时返回 null——不猜。
 */
internal fun quotaBadge(usage: ProviderUsageState): Pair<String, String>? {
    val loaded = usage as? ProviderUsageState.Loaded ?: return null
    val windows = loaded.windows
    if (windows.isEmpty()) return null
    val headline = windows.firstOrNull { it.id == "5h" || it.id == "rolling" }
        ?: windows.first()
    // 带 `gemini:` / `claude/gpt:` 前缀说明模型不明，别拿错组的数据冒充。
    if (':' in headline.id) return null
    val percent = headline.remainingPercent
    if (percent == null) {
        val amount = headline.remainingText
        return if (!amount.isNullOrBlank()) amount to "额度：${headline.label} $amount" else null
    }
    val rounded = kotlin.math.round(percent).toInt()
    val short = when (headline.id) {
        "5h", "rolling" -> "5h"
        "weekly" -> "周"
        "monthly" -> "月"
        else -> headline.label
    }
    return "$short $rounded%" to "额度：${headline.label}剩余 $rounded%"
}
