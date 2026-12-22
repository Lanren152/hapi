package app.hapi.companion.feature.files

import app.hapi.companion.ui.components.HapiSnackbarHost
import android.graphics.BitmapFactory
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.R
import app.hapi.companion.feature.shared.InlineLoading
import app.hapi.companion.feature.shared.pageTitleFocus
import app.hapi.companion.feature.shared.rememberPageTitleFocus
import app.hapi.companion.ui.components.DiffView
import app.hapi.companion.ui.markdown.CodeBlock
import app.hapi.companion.ui.markdown.Markdown
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiTopBarColors
import app.hapi.companion.ui.theme.spacing
import app.hapi.companion.ui.components.HapiOverlayScaffold
import app.hapi.companion.ui.components.hapiPageHazeSource
import app.hapi.companion.ui.components.HapiFloatingTopBar
import app.hapi.companion.ui.components.hapiOverlayTopBarColors
import app.hapi.companion.ui.components.HapiTextButton
import android.webkit.MimeTypeMap
import java.io.File
import java.io.OutputStream
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Material「下载」箭头（核心图标集没有 Download，画一个 24dp 的）。 */
private val DownloadIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Download",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(5f, 20f)
            horizontalLineTo(19f)
            verticalLineTo(18f)
            horizontalLineTo(5f)
            close()
            moveTo(19f, 9f)
            horizontalLineTo(15f)
            verticalLineTo(3f)
            horizontalLineTo(9f)
            verticalLineTo(9f)
            horizontalLineTo(5f)
            lineTo(12f, 16f)
            close()
        }
    }.build()
}

/**
 * 分块解码 base64 写进 [out]：hub 只能给 JSON+base64，这里避免再整段
 * decode 出第二个 ByteArray；每 64KB 报一次进度，协程取消在块间生效。
 */
internal suspend fun writeBase64(
    encoded: String,
    out: OutputStream,
    sizeHint: Long?,
    onProgress: (Long, Long) -> Unit,
) {
    val clean = if (encoded.any { it.isWhitespace() }) encoded.filterNot { it.isWhitespace() } else encoded
    val total = sizeHint?.takeIf { it > 0 } ?: ((clean.length / 4L) * 3L)
    if (clean.isEmpty()) {
        onProgress(0, total)
        return
    }
    val decoder = Base64.getDecoder()
    val chunk = 64 * 1024
    var offset = 0
    var written = 0L
    while (offset < clean.length) {
        currentCoroutineContext().ensureActive()
        var end = minOf(offset + chunk, clean.length)
        if (end < clean.length) end -= (end - offset) % 4
        if (end <= offset) end = clean.length
        val bytes = decoder.decode(clean.substring(offset, end))
        out.write(bytes)
        written += bytes.size
        onProgress(written, total)
        offset = end
    }
}

internal fun mimeTypeFor(fileName: String): String {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return if (ext.isEmpty()) {
        "application/octet-stream"
    } else {
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
}

/**
 * Single-file viewer (`chat/{sessionId}/file`), the Android take on web
 * `file.tsx`: diff mode (parsed unified diff in [DiffView], staged/unstaged
 * toggle) ⇄ full mode ([CodeBlock] with its 400-line highlight cap and copy
 * button; markdown gets a Source/Preview toggle over the shared [Markdown]
 * renderer; images decode to a bitmap). Top bar shows the file name with the
 * middle-ellipsized path and a copy-path action.
 *
 * Chat citations may carry a line number; per-line highlighting inside the
 * single-`Text` [CodeBlock] isn't cheap, so the viewer shows a "Line N" hint
 * chip instead of scrolling/highlighting (noted B-M4c trade-off).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileViewerScreen(
    viewModel: FileViewerViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DisposableEffect(viewModel) {
        viewModel.start()
        onDispose { }
    }

    val state by viewModel.state.collectAsState()
    val titleFocus = rememberPageTitleFocus()
    val colors = MaterialTheme.hapi
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var downloading by remember { mutableStateOf(false) }
    var percent by remember { mutableStateOf<Int?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    val savedText = stringResource(R.string.files_download_saved)
    val failedText = stringResource(R.string.files_download_failed)
    val retryText = stringResource(R.string.media_retry)
    val downloadLabel = stringResource(R.string.files_download)
    val cancelDownloadLabel = stringResource(R.string.files_download_cancel)

    fun startDownload() {
        if (downloading) return
        downloading = true
        percent = null
        val fileName = state.fileName
        downloadJob = scope.launch(Dispatchers.IO) {
            var ok = false
            try {
                val response = viewModel.readFileForDownload()
                if (response != null) {
                    ok = saveToDownloads(context, fileName, mimeTypeFor(fileName)) { out ->
                        writeBase64(response.content.orEmpty(), out, response.size) { done, total ->
                            if (total > 0) {
                                val next = (done * 100 / total).toInt().coerceIn(0, 100)
                                if (next != percent) percent = next
                            }
                        }
                        true
                    }
                }
            } finally {
                downloading = false
                percent = null
            }
            if (ok) {
                snackbarHostState.showSnackbar(savedText)
            } else {
                val result = snackbarHostState.showSnackbar(
                    message = failedText,
                    actionLabel = retryText,
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) startDownload()
            }
        }
    }

    /** 分享当前文件：读一次完整内容落缓存，再交给系统分享面板（2026-12-07）。 */
    fun startShare() {
        if (downloading) return
        val fileName = state.fileName
        scope.launch(Dispatchers.IO) {
            val response = viewModel.readFileForDownload()
            val file = if (response == null) {
                null
            } else {
                runCatching {
                    val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
                    val safe = fileName.replace(Regex("[/\\\\]"), "_").ifBlank { "file" }
                    File(dir, safe).also { target ->
                        target.outputStream().use { out ->
                            writeBase64(response.content.orEmpty(), out, response.size) { _, _ -> }
                        }
                    }
                }.getOrNull()
            }
            if (file == null) {
                snackbarHostState.showSnackbar(failedText)
            } else {
                SharedFileFetch.share(context, file, mimeTypeFor(fileName))
            }
        }
    }

    HapiOverlayScaffold(
        snackbarHost = { HapiSnackbarHost(snackbarHostState) },
        modifier = modifier.fillMaxSize(),
        floatingTopBar = true,
        topBar = {
            // V2.1：顶栏换成悬浮玻璃胶囊组；文件名胶囊保留标题焦点与元信息副行。
            HapiFloatingTopBar(
                title = "",
                titleContent = {
                    Column {
                        Text(
                            text = state.fileName,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .pageTitleFocus(titleFocus)
                                .semantics { heading() },
                        )
                        Text(
                            text = formatFileMetadata(state.sizeBytes, state.modifiedAt) ?: state.path,
                            fontSize = 11.sp,
                            color = colors.hint,
                            maxLines = 1,
                            overflow = TextOverflow.MiddleEllipsis,
                        )
                    }
                },
                navigation = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back_stroke), contentDescription = stringResource(R.string.files_back))
                    }
                },
                actions = {
                    if (downloading && percent != null) {
                        Text(
                            text = "$percent%",
                            fontSize = 11.sp,
                            color = colors.hint,
                        )
                    }
                    IconButton(
                        onClick = {
                            if (downloading) {
                                downloadJob?.cancel()
                                downloading = false
                                percent = null
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        context.getString(R.string.files_download_cancelled),
                                    )
                                }
                            } else {
                                startDownload()
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .semantics {
                                contentDescription = if (downloading) {
                                    cancelDownloadLabel
                                } else {
                                    downloadLabel
                                }
                            },
                    ) {
                        if (downloading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = DownloadIcon,
                                contentDescription = null,
                            )
                        }
                    }
                    IconButton(onClick = ::startShare) {
                        Icon(
                            Icons.Filled.Share,
                            contentDescription = stringResource(R.string.files_share),
                        )
                    }
                    IconButton(onClick = viewModel::refresh) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.files_refresh),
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
                .hapiPageHazeSource()
                .padding(top = padding.calculateTopPadding()),
        ) {
            PathRow(path = state.path)
            ModeToggleRow(state, viewModel)

            val htmlContent = (state.content as? FileContentUiState.Text)
                ?.takeIf { it.isHtml }
            val pdfContent = state.content as? FileContentUiState.Pdf
            if (state.mode == ViewerMode.FILE && pdfContent != null) {
                PdfPreview(
                    bytes = pdfContent.bytes,
                    fileName = state.fileName,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (state.mode == ViewerMode.FILE && htmlContent != null && state.htmlPreview) {
                HtmlArtifactView(
                    html = htmlContent.text,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = MaterialTheme.spacing.xl, vertical = MaterialTheme.spacing.md),
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                ) {
                    // Diff/文件切换淡换（2026-11-11）：两种内容整块替换，硬切会闪。
                    Crossfade(
                        targetState = state.mode,
                        animationSpec = tween(Motion.Quick),
                        label = "viewer-mode",
                    ) { mode ->
                        when (mode) {
                            ViewerMode.DIFF -> DiffContent(state, viewModel::refresh)
                            ViewerMode.FILE -> FileContent(state, viewModel::refresh)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PathRow(path: String) {
    val colors = MaterialTheme.hapi
    // Sync clipboard API is the deliberate choice, matching CodeBlock's copy.
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = MaterialTheme.spacing.xxl, end = MaterialTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
    ) {
        Text(
            text = path,
            fontSize = 12.sp,
            color = colors.hint,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(if (copied) R.string.files_viewer_copied else R.string.files_viewer_copy_path),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (copied) MaterialTheme.colorScheme.primary else colors.hint,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable {
                    clipboard.setText(AnnotatedString(path))
                    copied = true
                }
                .padding(horizontal = MaterialTheme.spacing.md, vertical = MaterialTheme.spacing.sm),
        )
    }
}

@Composable
private fun ModeToggleRow(state: FileViewerUiState, viewModel: FileViewerViewModel) {
    val hasDiff = state.diff is DiffUiState.Ready
    val textContent = state.content as? FileContentUiState.Text
    val isMarkdownFile = textContent?.isMarkdown == true
    val isHtmlFile = textContent?.isHtml == true
    if (!hasDiff && !isMarkdownFile && !isHtmlFile && state.focusLine == null) return

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.xl, vertical = MaterialTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
    ) {
        if (hasDiff) {
            ModeChip(stringResource(R.string.files_viewer_diff), state.mode == ViewerMode.DIFF) { viewModel.setMode(ViewerMode.DIFF) }
            ModeChip(stringResource(R.string.files_viewer_file), state.mode == ViewerMode.FILE) { viewModel.setMode(ViewerMode.FILE) }
        }
        if (hasDiff && state.mode == ViewerMode.DIFF) {
            Text("·", color = MaterialTheme.hapi.hint)
            ModeChip(stringResource(R.string.files_viewer_unstaged), !state.staged) { viewModel.setStaged(false) }
            ModeChip(stringResource(R.string.files_viewer_staged), state.staged) { viewModel.setStaged(true) }
        }
        if (isMarkdownFile && state.mode == ViewerMode.FILE) {
            if (hasDiff) Text("·", color = MaterialTheme.hapi.hint)
            ModeChip(stringResource(R.string.files_viewer_source), !state.markdownPreview) { viewModel.setMarkdownPreview(false) }
            ModeChip(stringResource(R.string.files_viewer_preview), state.markdownPreview) { viewModel.setMarkdownPreview(true) }
        }
        if (isHtmlFile && state.mode == ViewerMode.FILE) {
            if (hasDiff) Text("·", color = MaterialTheme.hapi.hint)
            ModeChip(stringResource(R.string.files_viewer_source), !state.htmlPreview) { viewModel.setHtmlPreview(false) }
            ModeChip(stringResource(R.string.files_viewer_preview), state.htmlPreview) { viewModel.setHtmlPreview(true) }
        }
        state.focusLine?.let { line ->
            Text(
                text = stringResource(R.string.files_viewer_line, line),
                fontSize = 11.sp,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier.padding(start = MaterialTheme.spacing.xs),
            )
        }
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.hapi
    Text(
        text = label,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = if (selected) MaterialTheme.colorScheme.onPrimary else colors.hint,
        modifier = Modifier
            .background(
                color = if (selected) MaterialTheme.colorScheme.primary else colors.codeHeaderBackground,
                shape = RoundedCornerShape(50),
            )
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = MaterialTheme.spacing.lg, vertical = MaterialTheme.spacing.xs),
    )
}

// ---------------------------------------------------------------- content --

@Composable
private fun DiffContent(
    state: FileViewerUiState,
    onRetry: () -> Unit,
) {
    InlineLoading(
        loading = state.diff is DiffUiState.Loading,
        label = stringResource(R.string.components_loading_reading),
        slowLabel = stringResource(R.string.components_loading_file_slow),
    )
    when (val diff = state.diff) {
        DiffUiState.Loading -> Unit
        DiffUiState.Empty -> HintBlock(stringResource(R.string.files_viewer_no_changes))
        is DiffUiState.Failed -> HintBlock(
            text = fileErrorText(diff.message),
            detail = diff.message,
            onRetry = retryFor(diff.message, onRetry),
        )
        is DiffUiState.Ready -> diff.files.forEach { file ->
            DiffView(file = file, compact = false, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun FileContent(
    state: FileViewerUiState,
    onRetry: () -> Unit,
) {
    InlineLoading(
        loading = state.content is FileContentUiState.Loading,
        label = stringResource(R.string.components_loading_reading),
        slowLabel = stringResource(R.string.components_loading_file_slow),
    )
    when (val content = state.content) {
        FileContentUiState.Loading -> Unit
        is FileContentUiState.Failed -> HintBlock(
            text = fileErrorText(content.message),
            detail = content.message,
            onRetry = retryFor(content.message, onRetry),
        )
        FileContentUiState.Empty -> HintBlock(stringResource(R.string.files_viewer_empty))
        FileContentUiState.Binary -> HintBlock(stringResource(R.string.files_viewer_binary))
        is FileContentUiState.Pdf -> PdfPreview(
            bytes = content.bytes,
            fileName = state.fileName,
            modifier = Modifier.fillMaxWidth(),
        )
        is FileContentUiState.Image -> ImageContent(content, state.fileName)
        is FileContentUiState.Text ->
            if (content.isMarkdown && state.markdownPreview) {
                Markdown(text = content.text, modifier = Modifier.fillMaxWidth())
            } else {
                CodeBlock(
                    code = content.text,
                    language = content.language,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
    }
}

@Composable
private fun ImageContent(content: FileContentUiState.Image, fileName: String) {
    val bitmap = remember(content) {
        BitmapFactory.decodeByteArray(content.bytes, 0, content.bytes.size)?.asImageBitmap()
    }
    if (bitmap == null) {
        // SVG and other formats BitmapFactory can't decode.
        HintBlock(stringResource(R.string.files_viewer_image_unsupported))
    } else {
        Image(
            bitmap = bitmap,
            contentDescription = fileName,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private val missingFilePattern = Regex(
    "ENOENT|no such file|not found|does not exist",
    RegexOption.IGNORE_CASE,
)

/** 文件读不出来时先分清「没有这个文件」「越出工作目录」和「连不上电脑」，别让用户白查连接。 */
internal enum class FileReadErrorKind { Missing, OutsideWorkspace, Generic }

private val outsideWorkspacePattern = Regex(
    "outside the working directory",
    RegexOption.IGNORE_CASE,
)

internal fun fileReadErrorKind(message: String?): FileReadErrorKind = when {
    message == null -> FileReadErrorKind.Generic
    outsideWorkspacePattern.containsMatchIn(message) -> FileReadErrorKind.OutsideWorkspace
    missingFilePattern.containsMatchIn(message) -> FileReadErrorKind.Missing
    else -> FileReadErrorKind.Generic
}

@Composable
private fun fileErrorText(message: String?): String =
    stringResource(
        when (fileReadErrorKind(message)) {
            FileReadErrorKind.Missing -> R.string.files_viewer_missing
            FileReadErrorKind.OutsideWorkspace -> R.string.files_viewer_outside_workspace
            FileReadErrorKind.Generic -> R.string.runtime_file_error
        },
    )

/** 越界重试永远不会成功，把按钮藏掉。 */
private fun retryFor(message: String?, onRetry: () -> Unit): (() -> Unit)? =
    if (fileReadErrorKind(message) == FileReadErrorKind.OutsideWorkspace) null else onRetry

@Composable
private fun HintBlock(
    text: String,
    detail: String? = null,
    onRetry: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.md, vertical = MaterialTheme.spacing.xxl),
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            color = MaterialTheme.hapi.hint,
        )
        detail?.takeIf { it.isNotBlank() && it != text }?.let {
            Text(
                text = it,
                fontSize = 12.sp,
                color = MaterialTheme.hapi.hint.copy(alpha = 0.7f),
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (onRetry != null) {
            HapiTextButton(onClick = onRetry) {
                Text(stringResource(R.string.runtime_retry))
            }
        }
    }
}
