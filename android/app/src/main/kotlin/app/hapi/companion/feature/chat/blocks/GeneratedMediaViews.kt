package app.hapi.companion.feature.chat.blocks

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.VideoView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.R
import app.hapi.companion.feature.files.FilePreviewDialog
import app.hapi.companion.feature.files.canPreviewFile
import app.hapi.companion.feature.files.saveToDownloads
import app.hapi.companion.ui.theme.radii
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.shape.CircleShape
import app.hapi.companion.feature.chat.ChatMedia
import app.hapi.companion.feature.chat.rememberMessageTimestamp
import app.hapi.companion.ui.components.ChoiceRow
import app.hapi.companion.ui.components.HapiFullscreenOverlay
import app.hapi.companion.ui.components.HapiModalBottomSheet
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.findActivity
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiLiquidGlass
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.protocol.chat.GeneratedImageBlock
import java.io.File
import java.io.OutputStream
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Agent 发来的**非图片**媒体（2026-10-10）：视频、音频、其他文件。
 *
 * 链路：CLI 侧 `display_video` / `display_media` 把任意本地文件登记成
 * 「generated-image」块（带真实 mimeType），App 这里按 mimeType 分流：
 * - 视频：卡片 → 全屏内置播放器（系统 VideoView，**不装任何新 app**，
 *   流式播放、带鉴权头）；
 * - 音频：卡片内播放/暂停（MediaPlayer + 鉴权头）；
 * - 其他文件（PDF/表格/压缩包/文本…）：文件卡片 → 菜单：
 *   预览（文本类内置）/ 用其他应用打开 / 保存到下载目录 / 分享。
 */

// ------------------------------------------------------------------ helpers --

/** ChatHost 的 SnackbarHostState；预览/测试环境为 null，提示退回 Toast。 */
val LocalChatSnackbar = staticCompositionLocalOf<androidx.compose.material3.SnackbarHostState?> { null }

/**
 * 这条媒体的本地副本；开着「自动下载」时顺便补下一份（**只下一次**）。
 *
 * 为什么默认下：媒体挂在 hub 上，电脑一断联历史里的文件就打不开了。
 * 下到应用私有目录 `filesDir/downloaded-media/`，之后离线可看可分享。
 * 清理入口在设置里（手机空间不够时手动清）。
 */
internal data class LocalMediaState(
    val file: java.io.File?,
    val downloading: Boolean,
    /** 0..100；null = 服务端没给长度或还没开始。 */
    val percent: Int? = null,
)

@Composable
internal fun rememberLocalMedia(block: GeneratedImageBlock, media: ChatMedia): LocalMediaState {
    val store = media.mediaStore ?: return LocalMediaState(null, false)
    val autoDownload = app.hapi.companion.di.LocalChatDisplay.current.autoDownloadFiles
    var local by remember(block.imageId) { mutableStateOf(store.fileFor(block.imageId)) }
    // 所有卡片订阅同一个下载真源；手动保存/打开如果复用了 store，也会出现在这里。
    val sharedPercent by store.progressFor(block.imageId).collectAsState()
    val sharedDownloadIdle = sharedPercent == null
    LaunchedEffect(block.imageId, sharedDownloadIdle) {
        if (sharedDownloadIdle) {
            // 只在下载开始/结束边沿检查本地文件，避免每个百分比都扫磁盘。
            local = withContext(Dispatchers.IO) { store.fileFor(block.imageId) }
        }
    }
    LaunchedEffect(block.imageId, autoDownload) {
        if (!autoDownload) return@LaunchedEffect
        val existing = withContext(Dispatchers.IO) { store.fileFor(block.imageId) }
        if (existing != null) {
            local = existing
            return@LaunchedEffect
        }
        // 下载跑在 store 自己的作用域里：这一行被回收也不会中断。
        local = downloadMediaToStore(media, block)
    }
    return LocalMediaState(
        file = local,
        downloading = sharedPercent != null,
        percent = sharedPercent?.takeIf { it >= 0 },
    )
}

/**
 * 扩展名 = 最后一个点后面**连续的字母数字**。文件名常带「（说明）」这类后缀
 * （agent 传的 title 会进文件名），不能直接拿 substringAfterLast('.')。
 */
internal fun fileExtension(fileName: String): String =
    fileName.substringAfterLast('.', "").takeWhile { it.isLetterOrDigit() }.lowercase()

/** 能在应用内直接看文本的类型（其余交给系统应用）。 */
internal fun isPreviewableText(fileName: String, mime: String): Boolean {
    if (mime.startsWith("text/")) return true
    if (mime.contains("json") || mime.contains("xml") || mime.contains("yaml")) return true
    return fileExtension(fileName) in setOf(
        "md", "txt", "csv", "json", "log", "yml", "yaml", "xml", "html", "css",
        "kt", "java", "py", "js", "ts", "sh", "toml", "ini", "sql", "rs", "go",
        "c", "cpp", "h", "properties", "conf", "env",
    )
}

/** 文本类文件交给系统应用时用 text/plain（octet-stream 会找不到应用）。 */
internal fun openMimeFor(fileName: String, mime: String): String = when {
    mime.isNotBlank() && mime != "application/octet-stream" -> mime
    isPreviewableText(fileName, mime) -> "text/plain"
    else -> "application/octet-stream"
}

/** 下载到 cache/attachments/（FileProvider 已覆盖的目录）。 */
private suspend fun downloadToCache(
    context: Context,
    media: ChatMedia,
    imageId: String,
    fileName: String,
): File? {
    val fetch = media.fetchBytes ?: return null
    val bytes = fetch(imageId) ?: return null
    return withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
            val safeName = fileName.ifBlank { "hapi-file" }.replace(Regex("[/\\\\]"), "_")
            File(dir, safeName).also { it.writeBytes(bytes) }
        }.getOrNull()
    }
}

/** 打开/分享/保存都先接入持久媒体库；同一 imageId 与自动下载共用任务和进度。 */
internal suspend fun downloadMediaToStore(
    media: ChatMedia,
    block: GeneratedImageBlock,
    onProgress: ((Long, Long) -> Unit)? = null,
): File? {
    val store = media.mediaStore ?: return null
    store.fileFor(block.imageId)?.let { return it }
    return store.requestStreaming(
        imageId = block.imageId,
        fileName = block.fileName,
    ) { _, sink, progress ->
        onProgress?.invoke(0L, 0L)
        streamMedia(media, block, sink, progress)
    }.await()
}

/**
 * 交给系统应用的那份文件。**本地副本直接给，不再复制**（2026-10-18 曹大人：
 * 「开了自动下载，点 APK 还要等一下缓存」——那就是每次都在往 cacheDir 里抄一份整档）。
 * 只有没下过的时候才落一次缓存，之后就走副本。
 */
internal suspend fun fileForSystem(
    context: Context,
    media: ChatMedia,
    block: GeneratedImageBlock,
    onProgress: ((Long, Long) -> Unit)? = null,
): File? {
    val store = media.mediaStore
    if (store != null) {
        store.fileFor(block.imageId)?.let { return it }
        return downloadMediaToStore(media, block, onProgress)
    }
    val stream = media.streamBytes
    if (stream != null) {
        return withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
            val safeName = block.fileName.ifBlank { "hapi-file" }.replace(Regex("[/\\\\]"), "_")
            val target = File(dir, safeName)
            val temp = File(dir, "$safeName.part")
            var ok = false
            try {
                ok = temp.outputStream().use { out ->
                    stream(block.imageId, out) { done, total -> onProgress?.invoke(done, total) }
                }
                if (ok) {
                    if (target.exists()) target.delete()
                    if (temp.renameTo(target)) target else null
                } else {
                    temp.delete()
                    null
                }
            } catch (cancellation: CancellationException) {
                temp.delete()
                throw cancellation
            } catch (_: Exception) {
                temp.delete()
                null
            }
        }
    }
    // 老路径（预览/测试）：整段字节落缓存。
    val bytes = media.fetchBytes?.invoke(block.imageId) ?: return null
    return withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
            File(dir, block.fileName.ifBlank { "hapi-file" }).also { it.writeBytes(bytes) }
        }.getOrNull()
    }
}

private fun openWithSystem(context: Context, file: File, mime: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.attachments", file)
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, if (mime.isBlank()) "*/*" else mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(intent) }
}

private fun shareFile(context: Context, file: File, mime: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.attachments", file)
    val intent = Intent(Intent.ACTION_SEND)
        .setType(if (mime.isBlank()) "*/*" else mime)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(Intent.createChooser(intent, null)) }
}

/** 流式写媒体：优先真流式接口，老环境退回整段字节。 */
private suspend fun streamMedia(
    media: ChatMedia,
    block: GeneratedImageBlock,
    sink: OutputStream,
    onProgress: (Long, Long) -> Unit,
): Boolean {
    media.streamBytes?.let { return it(block.imageId, sink, onProgress) }
    val bytes = media.fetchBytesProgress?.invoke(block.imageId, onProgress)
        ?: media.fetchBytes?.invoke(block.imageId)
        ?: return false
    if (bytes.isEmpty()) return false
    sink.write(bytes)
    onProgress(bytes.size.toLong(), bytes.size.toLong())
    return true
}

/** 保存到下载：先接入共享媒体库，再流式拷贝；没有本地副本才直写下载目录。 */
private suspend fun saveMediaToDownloads(
    context: Context,
    media: ChatMedia,
    block: GeneratedImageBlock,
    mime: String,
    localFile: File?,
    onProgress: (Long, Long) -> Unit,
): Boolean {
    val cached = localFile ?: if (media.mediaStore != null) {
        fileForSystem(context, media, block, onProgress) ?: return false
    } else {
        null
    }
    return saveToDownloads(
        context = context,
        fileName = block.fileName,
        mime = openMimeFor(block.fileName, mime),
    ) { out ->
        if (cached != null) {
            withContext(Dispatchers.IO) {
                val total = cached.length()
                var read = 0L
                cached.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        read += n
                        out.write(buffer, 0, n)
                        onProgress(read, total)
                    }
                }
            }
            true
        } else {
            streamMedia(media, block, out, onProgress)
        }
    }
}

private suspend fun shareMedia(
    context: Context,
    media: ChatMedia,
    block: GeneratedImageBlock,
    mime: String,
    localFile: File?,
    onProgress: (Long, Long) -> Unit,
): Boolean {
    val file = localFile ?: fileForSystem(context, media, block, onProgress) ?: return false
    shareFile(context, file, openMimeFor(block.fileName, mime))
    return true
}

private suspend fun openMedia(
    context: Context,
    media: ChatMedia,
    block: GeneratedImageBlock,
    mime: String,
    localFile: File?,
    onProgress: (Long, Long) -> Unit,
): Boolean {
    val file = localFile ?: fileForSystem(context, media, block, onProgress) ?: return false
    openWithSystem(context, file, openMimeFor(block.fileName, mime))
    return true
}

/**
 * 视频/音频卡片右侧「⋯」的动作：保存（流式 + 进度 + 失败重试）、分享、打开。
 * 成功/失败走 ChatHost 的 Snackbar；没有宿主（预览）退回 Toast。
 */
private class MediaActionController(
    private val context: Context,
    private val media: ChatMedia,
    private val block: GeneratedImageBlock,
    private val mime: String,
    private val localFile: File?,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val snackbar: androidx.compose.material3.SnackbarHostState?,
) {
    var menuOpen by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var percent by mutableStateOf<Int?>(null)
        private set

    /** 只有本地尚无副本时，手动保存/分享/打开才可能产生下载进度。 */
    val downloading: Boolean
        get() = busy && localFile == null

    fun openMenu() {
        menuOpen = true
    }

    fun dismissMenu() {
        menuOpen = false
    }

    fun save() {
        dismissMenu()
        runAction(
            success = context.getString(R.string.media_saved_to_downloads),
            failure = context.getString(R.string.media_download_failed),
            retry = ::save,
        ) { onProgress ->
            saveMediaToDownloads(context, media, block, mime, localFile, onProgress)
        }
    }

    fun share() {
        dismissMenu()
        runAction(
            success = null,
            failure = context.getString(R.string.media_share_failed),
            retry = ::share,
        ) { onProgress ->
            shareMedia(context, media, block, mime, localFile, onProgress)
        }
    }

    fun openWith() {
        dismissMenu()
        runAction(
            success = null,
            failure = context.getString(R.string.media_open_failed),
            retry = ::openWith,
        ) { onProgress ->
            openMedia(context, media, block, mime, localFile, onProgress)
        }
    }

    private fun runAction(
        success: String?,
        failure: String,
        retry: () -> Unit,
        action: suspend ((Long, Long) -> Unit) -> Boolean,
    ) {
        if (busy) return
        busy = true
        percent = null
        scope.launch {
            val onProgress: (Long, Long) -> Unit = { done, total ->
                if (total > 0) {
                    val next = (done * 100 / total).toInt().coerceIn(0, 100)
                    if (next != percent) percent = next
                }
            }
            val ok = try {
                action(onProgress)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                false
            }
            busy = false
            percent = null
            if (ok) {
                if (success != null) showSnackbar(success)
            } else {
                showFailure(failure, retry)
            }
        }
    }

    private fun showSnackbar(text: String) {
        val host = snackbar
        if (host == null) {
            android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch { host.showSnackbar(text) }
    }

    private fun showFailure(text: String, retry: () -> Unit) {
        val host = snackbar
        if (host == null) {
            android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            val result = host.showSnackbar(
                message = text,
                actionLabel = context.getString(R.string.media_retry),
                duration = androidx.compose.material3.SnackbarDuration.Long,
            )
            if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) retry()
        }
    }
}

@Composable
internal fun FileActionsMenu(
    fileName: String,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onPreview: (() -> Unit)? = null,
) {
    HapiModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
            Text(
                text = fileName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (onPreview != null) {
                ChoiceRow(
                    label = stringResource(R.string.media_action_preview),
                    selected = false,
                    onClick = onPreview,
                )
            }
            ChoiceRow(
                label = stringResource(R.string.media_action_open),
                selected = false,
                onClick = onOpen,
            )
            ChoiceRow(
                label = stringResource(R.string.media_action_save),
                selected = false,
                onClick = onSave,
            )
            ChoiceRow(
                label = stringResource(R.string.media_action_share),
                selected = false,
                onClick = onShare,
            )
        }
    }
}

// ------------------------------------------------------------------- video --

/**
 * 全屏视频播放请求：由根层 [VideoPlayerOverlayHost] 持有，脱离聊天列表 `LazyColumn`。
 *
 * 根因修复（2026-12-20）：之前 `playerOpen` 与 `VideoPlayerDialog` 都挂在 `VideoBlockView`
 * 里，切横屏时视口高度骤减，视频卡片被 `LazyColumn` 回收就会立刻销毁播放器并退回聊天列表。
 */
internal data class VideoPlayerRequest(
    val uri: Uri,
    val needsAuthHeaders: Boolean,
    val media: ChatMedia,
    val block: GeneratedImageBlock,
    val mime: String,
    val localFile: File?,
    val fileName: String,
    val savedText: String,
    val failedText: String,
    val snackbar: androidx.compose.material3.SnackbarHostState?,
)

internal object VideoPlayerHost {
    var active by mutableStateOf<VideoPlayerRequest?>(null)
        private set

    fun open(request: VideoPlayerRequest) {
        active = request
    }

    fun close() {
        active = null
    }
}

internal fun formatVideoClock(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

internal fun computeVideoSeekTargetMs(
    currentMs: Long,
    deltaMs: Long,
    durationMs: Long,
): Long {
    val upper = durationMs.coerceAtLeast(0L)
    return (currentMs + deltaMs).coerceIn(0L, upper)
}

private const val VIDEO_CONTROLS_AUTO_HIDE_MS = 3000L
private const val VIDEO_SEEK_STEP_MS = 10_000L
private const val VIDEO_DISMISS_DRAG_THRESHOLD_DP = 120f

private val VideoFullscreenEnterIcon: ImageVector by lazy {
    materialIcon(name = "Rounded.Fullscreen") {
        materialPath {
            moveTo(7f, 14f)
            horizontalLineTo(5f)
            verticalLineTo(19f)
            horizontalLineTo(10f)
            verticalLineTo(17f)
            horizontalLineTo(7f)
            close()
            moveTo(5f, 10f)
            horizontalLineTo(7f)
            verticalLineTo(7f)
            horizontalLineTo(10f)
            verticalLineTo(5f)
            horizontalLineTo(5f)
            close()
            moveTo(17f, 17f)
            horizontalLineTo(14f)
            verticalLineTo(19f)
            horizontalLineTo(19f)
            verticalLineTo(14f)
            horizontalLineTo(17f)
            close()
            moveTo(14f, 5f)
            verticalLineTo(7f)
            horizontalLineTo(17f)
            verticalLineTo(10f)
            horizontalLineTo(19f)
            verticalLineTo(5f)
            close()
        }
    }
}

private val VideoFullscreenExitIcon: ImageVector by lazy {
    materialIcon(name = "Rounded.FullscreenExit") {
        materialPath {
            moveTo(5f, 16f)
            horizontalLineTo(8f)
            verticalLineTo(19f)
            horizontalLineTo(10f)
            verticalLineTo(14f)
            horizontalLineTo(5f)
            close()
            moveTo(8f, 8f)
            horizontalLineTo(5f)
            verticalLineTo(10f)
            horizontalLineTo(10f)
            verticalLineTo(5f)
            horizontalLineTo(8f)
            close()
            moveTo(14f, 19f)
            horizontalLineTo(16f)
            verticalLineTo(16f)
            horizontalLineTo(19f)
            verticalLineTo(14f)
            horizontalLineTo(14f)
            close()
            moveTo(16f, 8f)
            verticalLineTo(5f)
            horizontalLineTo(14f)
            verticalLineTo(10f)
            horizontalLineTo(19f)
            verticalLineTo(8f)
            close()
        }
    }
}

/** 根层视频播放器宿主：挂在 `MainActivity` 顶层，避免旋转时列表回收导致播放器退出。 */
@Composable
fun VideoPlayerOverlayHost() {
    val request = VideoPlayerHost.active ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun showFeedback(msg: String) {
        val hostSnackbar = request.snackbar
        if (hostSnackbar != null) {
            scope.launch { hostSnackbar.showSnackbar(msg) }
        } else {
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    VideoPlayerDialog(
        uri = request.uri,
        needsAuthHeaders = request.needsAuthHeaders,
        media = request.media,
        fileName = request.fileName,
        onDismiss = { VideoPlayerHost.close() },
        onSave = {
            scope.launch {
                val ok = runCatching {
                    saveMediaToDownloads(
                        context,
                        request.media,
                        request.block,
                        request.mime,
                        request.localFile,
                    ) { _, _ -> }
                }.getOrDefault(false)
                showFeedback(if (ok) request.savedText else request.failedText)
            }
        },
        onShare = {
            scope.launch {
                val ok = runCatching {
                    shareMedia(
                        context,
                        request.media,
                        request.block,
                        request.mime,
                        request.localFile,
                    ) { _, _ -> }
                }.getOrDefault(false)
                if (!ok) {
                    showFeedback(request.failedText)
                }
            }
        },
    )
}

/** 视频卡片：一行，点开根层全屏播放器。 */
@Composable
internal fun VideoBlockView(
    block: GeneratedImageBlock,
    url: String,
    media: ChatMedia,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = LocalChatSnackbar.current
    val localState = rememberLocalMedia(block, media)
    val localFile = localState.file
    val mime = block.mimeType.orEmpty()
    val savedText = stringResource(R.string.media_saved_to_downloads)
    val failedText = stringResource(R.string.media_download_failed)
    val actions = remember(block.imageId, localFile) {
        MediaActionController(context, media, block, mime, localFile, scope, snackbar)
    }
    MediaCardRow(
        fileName = block.fileName,
        style = fileTypeStyle(block.fileName, mime),
        createdAt = block.createdAt,
        sizeProvider = media.fetchSize?.let { fetch -> { fetch(block.imageId) } },
        trailing = MediaTrailing.Play,
        trailingSpinner = localState.downloading || actions.busy,
        trailingPercent = actions.percent ?: localState.percent,
        showProgress = localState.downloading || actions.downloading,
        onMore = actions::openMenu,
        onSave = actions::save,
        onShare = actions::share,
        onClick = {
            VideoPlayerHost.open(
                VideoPlayerRequest(
                    // 本地有副本就播本地的：断网也看得了。
                    uri = localFile?.let(Uri::fromFile) ?: Uri.parse(url),
                    needsAuthHeaders = localFile == null,
                    media = media,
                    block = block,
                    mime = mime,
                    localFile = localFile,
                    fileName = block.fileName,
                    savedText = savedText,
                    failedText = failedText,
                    snackbar = snackbar,
                ),
            )
        },
        modifier = modifier,
    )
    if (actions.menuOpen) {
        FileActionsMenu(
            fileName = block.fileName,
            onDismiss = actions::dismissMenu,
            onSave = actions::save,
            onShare = actions::share,
            onOpen = actions::openWith,
        )
    }
}

/** 全屏沉浸视频播放器：纯黑底、玻璃悬浮控制胶囊、双击快进退、竖屏下拉关闭。 */
@Composable
private fun VideoPlayerDialog(
    uri: Uri,
    needsAuthHeaders: Boolean,
    media: ChatMedia,
    fileName: String,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val configuration = LocalConfiguration.current
    val systemIsLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    var requestedLandscape by remember { mutableStateOf(systemIsLandscape) }
    val isLandscape = systemIsLandscape || requestedLandscape
    val originalOrientation = remember(activity) { activity?.requestedOrientation }

    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var isPrepared by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var isScrubbing by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var savedPositionMs by remember { mutableLongStateOf(0L) }
    var wasPlaying by remember { mutableStateOf(true) }
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionNonce by remember { mutableIntStateOf(0) }
    var seekFeedback by remember { mutableStateOf<String?>(null) }
    var seekFeedbackNonce by remember { mutableIntStateOf(0) }
    val dragOffsetY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val dismissThresholdPx = with(LocalDensity.current) { VIDEO_DISMISS_DRAG_THRESHOLD_DP.dp.toPx() }
    val latestIsLandscape by rememberUpdatedState(isLandscape)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestDurationMs by rememberUpdatedState(durationMs)
    val latestOnDismiss by rememberUpdatedState(onDismiss)

    LaunchedEffect(systemIsLandscape) {
        requestedLandscape = systemIsLandscape
    }

    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation =
                originalOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    fun setLandscape(next: Boolean) {
        videoViewRef?.let { vv ->
            savedPositionMs = runCatching { vv.currentPosition.toLong() }.getOrDefault(savedPositionMs)
            wasPlaying = runCatching { vv.isPlaying }.getOrDefault(isPlaying)
        }
        requestedLandscape = next
        interactionNonce++
        activity?.requestedOrientation = if (next) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    fun togglePlayPause() {
        val vv = videoViewRef ?: return
        interactionNonce++
        if (isPlaying) {
            runCatching { vv.pause() }
            isPlaying = false
            wasPlaying = false
        } else {
            if (durationMs > 0L && positionMs >= durationMs - 200L) {
                runCatching { vv.seekTo(0) }
                positionMs = 0L
                savedPositionMs = 0L
            }
            runCatching { vv.start() }
            isPlaying = true
            wasPlaying = true
        }
    }

    fun seekBy(deltaMs: Long) {
        val vv = videoViewRef ?: return
        val current = runCatching { vv.currentPosition.toLong() }.getOrDefault(positionMs)
        val total = runCatching { vv.duration.toLong() }.getOrDefault(latestDurationMs)
        val target = computeVideoSeekTargetMs(current, deltaMs, total)
        runCatching { vv.seekTo(target.toInt()) }
        positionMs = target
        savedPositionMs = target
        seekFeedback = if (deltaMs < 0) "-10s" else "+10s"
        seekFeedbackNonce++
        interactionNonce++
    }

    // 播放中轮询当前位置；拖动时暂停更新避免回弹。
    LaunchedEffect(videoViewRef, isPrepared, isPlaying, isScrubbing) {
        val vv = videoViewRef ?: return@LaunchedEffect
        while (isPrepared && isPlaying && !isScrubbing) {
            val pos = runCatching { vv.currentPosition.toLong() }.getOrDefault(positionMs)
            val dur = runCatching { vv.duration.toLong() }.getOrDefault(durationMs)
            if (pos >= 0L) {
                positionMs = pos
                savedPositionMs = pos
            }
            if (dur > 0L) {
                durationMs = dur
            }
            delay(200L)
        }
    }

    // 播放时 3 秒无操作自动隐藏控制层。
    LaunchedEffect(controlsVisible, isPlaying, isScrubbing, interactionNonce) {
        if (controlsVisible && isPlaying && !isScrubbing) {
            delay(VIDEO_CONTROLS_AUTO_HIDE_MS)
            controlsVisible = false
        }
    }

    // 双击快进/快退反馈短暂显示后自动淡出。
    LaunchedEffect(seekFeedbackNonce) {
        if (seekFeedback != null) {
            delay(700L)
            seekFeedback = null
        }
    }

    // 鉴权头要先拿到再建播放器（VideoView 走不了 OkHttp 拦截器）；本地文件不需要。
    val headers by produceState<Map<String, String>?>(
        initialValue = if (needsAuthHeaders) null else emptyMap(),
        uri,
    ) {
        value = if (needsAuthHeaders) media.streamHeaders?.invoke() ?: emptyMap() else emptyMap()
    }

    HapiFullscreenOverlay(
        onDismissRequest = onDismiss,
        dimAmount = 1f,
    ) {
        // 确保弹窗窗口本身是纯黑不透明底，旋转与过渡时不透出聊天页。
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        val dialogView = LocalView.current
        DisposableEffect(dialogWindow, dialogView, isLandscape) {
            dialogWindow?.setBackgroundDrawable(ColorDrawable(android.graphics.Color.BLACK))
            val controller = dialogWindow?.let { WindowCompat.getInsetsController(it, dialogView) }
            controller?.isAppearanceLightStatusBars = false
            controller?.isAppearanceLightNavigationBars = false
            if (isLandscape) {
                controller?.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller?.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller?.show(WindowInsetsCompat.Type.systemBars())
            }
            onDispose {
                controller?.show(WindowInsetsCompat.Type.systemBars())
            }
        }

        val dragProgress = (dragOffsetY.value / dismissThresholdPx).coerceIn(0f, 1f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .graphicsLayer {
                    translationY = dragOffsetY.value
                    val s = 1f - dragProgress * 0.08f
                    scaleX = s
                    scaleY = s
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            controlsVisible = !controlsVisible
                            if (controlsVisible) interactionNonce++
                        },
                        onDoubleTap = { offset ->
                            if (offset.x < size.width / 2f) {
                                seekBy(-VIDEO_SEEK_STEP_MS)
                            } else {
                                seekBy(VIDEO_SEEK_STEP_MS)
                            }
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (!latestIsLandscape && dragOffsetY.value > dismissThresholdPx) {
                                latestOnDismiss()
                            } else {
                                scope.launch { dragOffsetY.animateTo(0f, Motion.Springs.snappy()) }
                            }
                        },
                        onDragCancel = {
                            scope.launch { dragOffsetY.animateTo(0f, Motion.Springs.snappy()) }
                        },
                        onVerticalDrag = { _, dragAmount ->
                            if (!latestIsLandscape) {
                                val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                                scope.launch { dragOffsetY.snapTo(next) }
                            }
                        },
                    )
                },
        ) {
            val readyHeaders = headers
            if (readyHeaders == null) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.White.copy(alpha = 0.9f),
                    strokeWidth = 2.5.dp,
                )
            } else {
                AndroidView(
                    factory = { ctx ->
                        val container = FrameLayout(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            setBackgroundColor(android.graphics.Color.BLACK)
                        }
                        val vv = VideoView(ctx).apply {
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                Gravity.CENTER,
                            )
                            setVideoURI(uri, readyHeaders)
                            setOnPreparedListener { mp ->
                                isPrepared = true
                                val dur = mp.duration.toLong().coerceAtLeast(0L)
                                durationMs = dur
                                if (savedPositionMs > 0L) {
                                    mp.seekTo(savedPositionMs.coerceIn(0L, dur.coerceAtLeast(1L)).toInt())
                                    positionMs = savedPositionMs
                                }
                                if (wasPlaying) {
                                    mp.start()
                                    isPlaying = true
                                } else {
                                    isPlaying = false
                                }
                            }
                            setOnCompletionListener {
                                isPlaying = false
                                wasPlaying = false
                                positionMs = latestDurationMs
                                savedPositionMs = latestDurationMs
                                controlsVisible = true
                            }
                            setOnErrorListener { _, _, _ ->
                                isPrepared = false
                                isPlaying = false
                                wasPlaying = false
                                controlsVisible = true
                                true
                            }
                        }
                        videoViewRef = vv
                        container.addView(vv)
                        container
                    },
                    onRelease = { container ->
                        val vv = (0 until container.childCount)
                            .mapNotNull { container.getChildAt(it) as? VideoView }
                            .firstOrNull()
                        if (vv != null) {
                            savedPositionMs = runCatching { vv.currentPosition.toLong() }.getOrDefault(savedPositionMs)
                            wasPlaying = runCatching { vv.isPlaying }.getOrDefault(latestIsPlaying)
                            runCatching { vv.stopPlayback() }
                        }
                        videoViewRef = null
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .align(Alignment.Center)
                        .testTag("media-video-player"),
                )
            }

            if (readyHeaders != null && !isPrepared) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.White.copy(alpha = 0.85f),
                    strokeWidth = 2.5.dp,
                )
            }

            // 中央仅在双击快进/快退时显示轻量玻璃提示，保持画面主体干净。
            AnimatedVisibility(
                visible = seekFeedback != null,
                enter = fadeIn(tween(durationMillis = Motion.Quick, easing = Motion.Effects)),
                exit = fadeOut(tween(durationMillis = Motion.Quick, easing = Motion.Effects)),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xB3121418))
                        .border(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.20f),
                                    Color.White.copy(alpha = 0.06f),
                                ),
                            ),
                            shape = CircleShape,
                        )
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = seekFeedback.orEmpty(),
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                    )
                }
            }

            // 顶栏：左侧关闭按钮 + 单行标题，右侧下载 / 分享（移除拥挤的「横屏」文字按钮）。
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(tween(durationMillis = Motion.Quick, easing = Motion.Effects)),
                exit = fadeOut(tween(durationMillis = Motion.Quick, easing = Motion.Effects)),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.72f),
                                    Color.Transparent,
                                ),
                            ),
                        )
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("media-video-close")) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close_stroke),
                            contentDescription = stringResource(R.string.media_close),
                            tint = Color.White.copy(alpha = 0.94f),
                        )
                    }
                    Text(
                        text = fileName,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White.copy(alpha = 0.94f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp),
                    )
                    IconButton(onClick = onSave, modifier = Modifier.testTag("media-video-save")) {
                        Icon(
                            imageVector = app.hapi.companion.ui.components.HapiDownloadIcon,
                            contentDescription = stringResource(R.string.media_action_save),
                            tint = Color.White.copy(alpha = 0.86f),
                        )
                    }
                    IconButton(onClick = onShare, modifier = Modifier.testTag("media-video-share")) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = stringResource(R.string.media_action_share),
                            tint = Color.White.copy(alpha = 0.86f),
                        )
                    }
                }
            }

            // 底部悬浮暗色毛玻璃控制胶囊：播放/暂停 + 时间 + 细进度条 + 右下角横竖屏切换图标。
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(tween(durationMillis = Motion.Quick, easing = Motion.Effects)),
                exit = fadeOut(tween(durationMillis = Motion.Quick, easing = Motion.Effects)),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.56f),
                                ),
                            ),
                        )
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(
                            horizontal = if (isLandscape) 24.dp else 14.dp,
                            vertical = if (isLandscape) 12.dp else 16.dp,
                        ),
                ) {
                    val capsuleShape = RoundedCornerShape(28.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(capsuleShape)
                            .background(Color(0xB3121418))
                            .border(
                                width = 1.dp,
                                brush = Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.18f),
                                        Color.White.copy(alpha = 0.06f),
                                    ),
                                ),
                                shape = capsuleShape,
                            )
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = ::togglePlayPause,
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("media-video-play-pause"),
                        ) {
                            Icon(
                                imageVector = if (isPlaying) {
                                    app.hapi.companion.ui.components.HapiPauseIcon
                                } else {
                                    Icons.Filled.PlayArrow
                                },
                                contentDescription = stringResource(
                                    if (isPlaying) R.string.media_pause else R.string.media_play,
                                ),
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Text(
                            text = formatVideoClock(positionMs),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            color = Color.White.copy(alpha = 0.88f),
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        val span = durationMs.coerceAtLeast(1L)
                        app.hapi.companion.ui.components.HapiSlider(
                            value = positionMs.coerceIn(0L, span).toFloat(),
                            onValueChange = {
                                isScrubbing = true
                                positionMs = it.toLong()
                                interactionNonce++
                            },
                            onValueChangeFinished = {
                                isScrubbing = false
                                val target = positionMs.coerceIn(0L, span)
                                savedPositionMs = target
                                videoViewRef?.let { vv -> runCatching { vv.seekTo(target.toInt()) } }
                                interactionNonce++
                            },
                            valueRange = 0f..span.toFloat(),
                            activeTrackColor = Color.White,
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .testTag("media-video-seek"),
                        )
                        Text(
                            text = formatVideoClock(durationMs),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            color = Color.White.copy(alpha = 0.62f),
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        IconButton(
                            onClick = { setLandscape(!isLandscape) },
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("media-video-rotate"),
                        ) {
                            Icon(
                                imageVector = if (isLandscape) {
                                    VideoFullscreenExitIcon
                                } else {
                                    VideoFullscreenEnterIcon
                                },
                                contentDescription = stringResource(
                                    if (isLandscape) R.string.media_action_portrait else R.string.media_action_landscape,
                                ),
                                tint = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------- audio --

/**
 * 同一时刻只放一条音频（2026-12-10 曹大人）。
 *
 * 每张音频卡有自己的 MediaPlayer；没有协调的话，点第二张卡两张一起响。
 * 开始播之前把上一张暂停，并让它把按钮状态改回「播放」。
 */
internal object AudioPlaybackFocus {
    private var activeOwner: Any? = null
    private var pauseActive: (() -> Unit)? = null

    fun take(owner: Any, pause: () -> Unit) {
        var previous: (() -> Unit)? = null
        synchronized(this) {
            previous = if (activeOwner !== owner) pauseActive else null
            activeOwner = owner
            pauseActive = pause
        }
        // 锁外调用：被暂停的那张卡会改自己的 Compose 状态。
        previous?.invoke()
    }

    @Synchronized
    fun release(owner: Any) {
        if (activeOwner === owner) {
            activeOwner = null
            pauseActive = null
        }
    }
}

/** 音频卡片：卡片内播放/暂停，走 MediaPlayer（带鉴权头）。 */
@Composable
internal fun AudioBlockView(
    block: GeneratedImageBlock,
    url: String,
    media: ChatMedia,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = LocalChatSnackbar.current
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var durationMs by remember { mutableStateOf(0L) }
    var positionMs by remember { mutableStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    val localState = rememberLocalMedia(block, media)
    val localFile = localState.file
    val mime = block.mimeType.orEmpty()
    val playbackOwner = remember { Any() }
    val actions = remember(block.imageId, localFile) {
        MediaActionController(context, media, block, mime, localFile, scope, snackbar)
    }

    DisposableEffect(Unit) {
        onDispose {
            AudioPlaybackFocus.release(playbackOwner)
            player?.release()
            player = null
        }
    }

    fun togglePlayback() {
        if (loading) return
        if (playing) {
            player?.pause()
            playing = false
            AudioPlaybackFocus.release(playbackOwner)
            return
        }
        val existing = player
        if (existing != null) {
            val started = runCatching { existing.start() }.isSuccess
            if (started) {
                AudioPlaybackFocus.take(playbackOwner) {
                    player?.pause()
                    playing = false
                }
                playing = true
            } else {
                // 播放器进了错误状态：放掉重来，别在坏实例上反复 start。
                runCatching { existing.release() }
                player = null
                playing = false
            }
            return
        }
        loading = true
        val headers = media.streamHeaders
        // headers 是 suspend：先拿好再起播。本地副本不需要鉴权头。
        scope.launch {
            val map = if (localFile == null) headers?.invoke() ?: emptyMap() else emptyMap()
            withContext(Dispatchers.IO) {
                runCatching {
                    val mp = MediaPlayer()
                    if (localFile != null) {
                        mp.setDataSource(localFile.absolutePath)
                    } else {
                        mp.setDataSource(context, Uri.parse(url), map)
                    }
                    mp.setOnPreparedListener {
                        loading = false
                        durationMs = it.duration.toLong().coerceAtLeast(0)
                        AudioPlaybackFocus.take(playbackOwner) {
                            player?.pause()
                            playing = false
                        }
                        it.start()
                        playing = true
                    }
                    mp.setOnCompletionListener {
                        playing = false
                        positionMs = durationMs
                        AudioPlaybackFocus.release(playbackOwner)
                    }
                    mp.setOnErrorListener { _, _, _ ->
                        loading = false
                        playing = false
                        AudioPlaybackFocus.release(playbackOwner)
                        true
                    }
                    mp.prepareAsync()
                    player = mp
                }.onFailure { loading = false }
            }
        }
    }

    // 播放中每 400ms 取一次进度；拖动时暂停轮询，松手 seek 后再跟上。
    LaunchedEffect(player, playing, scrubbing) {
        val mp = player ?: return@LaunchedEffect
        while (playing && !scrubbing) {
            positionMs = mp.currentPosition.toLong()
            if (durationMs <= 0) durationMs = mp.duration.toLong().coerceAtLeast(0)
            delay(400)
        }
    }

    val stateText = stringResource(
        when {
            loading -> R.string.media_audio_state_loading
            playing -> R.string.media_audio_state_playing
            else -> R.string.media_audio_state_paused
        },
    )

    MediaCardRow(
        fileName = block.fileName,
        style = fileTypeStyle(block.fileName, block.mimeType.orEmpty()),
        createdAt = block.createdAt,
        sizeProvider = media.fetchSize?.let { fetch -> { fetch(block.imageId) } },
        trailing = MediaTrailing.Play,
        trailingSpinner = loading || localState.downloading || actions.busy,
        trailingPercent = actions.percent ?: localState.percent,
        trailingPlaying = playing,
        stateText = stateText,
        showProgress = localState.downloading || actions.downloading,
        onMore = actions::openMenu,
        onSave = actions::save,
        onShare = actions::share,
        onClick = { togglePlayback() },
        footer = {
            if (player != null || loading) {
                AudioSeekBar(
                    playing = playing,
                    loading = loading,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    onToggle = { togglePlayback() },
                    onScrub = { positionMs = it; scrubbing = true },
                    onScrubFinished = {
                        scrubbing = false
                        val max = durationMs.coerceAtLeast(1L)
                        player?.seekTo(positionMs.coerceIn(0L, max).toInt())
                    },
                )
            }
        },
        modifier = modifier,
    )
    if (actions.menuOpen) {
        FileActionsMenu(
            fileName = block.fileName,
            onDismiss = actions::dismissMenu,
            onSave = actions::save,
            onShare = actions::share,
            onOpen = actions::openWith,
        )
    }
}

/** 卡片内的播放/暂停 + 可拖动进度条 + 时间（2026-12-07）。 */
@Composable
private fun AudioSeekBar(
    playing: Boolean,
    loading: Boolean,
    positionMs: Long,
    durationMs: Long,
    onToggle: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubFinished: () -> Unit,
) {
    val span = durationMs.coerceAtLeast(1L)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 12.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onToggle, enabled = !loading, modifier = Modifier.size(36.dp)) {
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Icon(
                    imageVector = if (playing) {
                        app.hapi.companion.ui.components.HapiPauseIcon
                    } else {
                        Icons.Filled.PlayArrow
                    },
                    contentDescription = stringResource(
                        if (playing) R.string.media_pause else R.string.media_play,
                    ),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        app.hapi.companion.ui.components.HapiSlider(
            value = positionMs.coerceIn(0L, span).toFloat(),
            onValueChange = { onScrub(it.toLong()) },
            onValueChangeFinished = onScrubFinished,
            valueRange = 0f..span.toFloat(),
            modifier = Modifier
                .weight(1f)
                .height(32.dp)
                .testTag("media-audio-seek"),
        )
        Text(
            text = "${formatClock(positionMs)} / ${formatClock(durationMs)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.hapi.hint,
            maxLines = 1,
        )
    }
}

private fun formatClock(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L)
    val minutes = total / 60
    val seconds = total % 60
    return "%d:%02d".format(minutes, seconds)
}

// -------------------------------------------------------------------- file --

/** 文件卡片（PDF/表格/压缩包/文本…）：能预览就预览，否则交给系统应用。 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun FileBlockView(
    block: GeneratedImageBlock,
    url: String,
    media: ChatMedia,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mime = block.mimeType.orEmpty()
    val canPreview = remember(block.fileName, mime) { canPreviewFile(block.fileName, mime) }
    var menuOpen by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var percent by remember { mutableStateOf<Int?>(null) }
    var previewFile by remember { mutableStateOf<File?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val savedText = stringResource(R.string.media_saved_to_downloads)
    val failedText = stringResource(R.string.media_download_failed)
    val localState = rememberLocalMedia(block, media)
    val localFile = localState.file

    fun updateProgress(done: Long, total: Long) {
        if (total > 0) {
            percent = (done * 100 / total).toInt().coerceIn(0, 100)
        }
    }

    fun withFile(action: suspend (File) -> Unit) {
        if (busy) return
        busy = true
        percent = null
        scope.launch {
            try {
                val file = fileForSystem(context, media, block, ::updateProgress)
                if (file == null) {
                    message = failedText
                } else {
                    action(file)
                }
            } finally {
                busy = false
                percent = null
            }
        }
    }

    // 点整行：能预览的类型进应用内预览，其余交给系统应用。
    // 预览 / 另存 / 分享在右边的「⋯」里，菜单一条不少。
    fun openDirectly() {
        withFile { file ->
            openWithSystem(context, file, openMimeFor(block.fileName, mime))
        }
    }

    fun previewOrOpen() {
        if (!canPreview) {
            openDirectly()
            return
        }
        withFile { file -> previewFile = file }
    }

    fun saveDirectly() {
        withFile { file ->
            message = if (
                saveMediaToDownloads(context, media, block, mime, file, ::updateProgress)
            ) {
                savedText
            } else {
                failedText
            }
        }
    }

    MediaCardRow(
        fileName = block.fileName,
        style = fileTypeStyle(block.fileName, mime),
        createdAt = block.createdAt,
        sizeProvider = media.fetchSize?.let { fetch -> { fetch(block.imageId) } },
        // 自动下载中也在转，并且显示百分比：几十 MB 的包要下几十秒，
        // 只有转圈的话用户分不清「在下」还是「卡死」（2026-11-02 曹大人问）。
        trailingSpinner = busy || localState.downloading,
        trailingPercent = percent ?: localState.percent,
        showProgress = localState.downloading || (busy && localFile == null),
        onClick = { previewOrOpen() },
        onMore = { menuOpen = true },
        onSave = { saveDirectly() },
        onShare = {
            withFile { file ->
                shareFile(context, file, openMimeFor(block.fileName, mime))
            }
        },
        modifier = modifier,
    )

    if (menuOpen) {
        FileActionsMenu(
            fileName = block.fileName,
            onDismiss = { menuOpen = false },
            onPreview = if (canPreview) {
                {
                    menuOpen = false
                    withFile { file -> previewFile = file }
                }
            } else {
                null
            },
            onOpen = {
                menuOpen = false
                openDirectly()
            },
            onSave = {
                menuOpen = false
                saveDirectly()
            },
            onShare = {
                menuOpen = false
                withFile { file ->
                    shareFile(context, file, openMimeFor(block.fileName, mime))
                }
            },
        )
    }

    previewFile?.let { file ->
        FilePreviewDialog(
            file = file,
            fileName = block.fileName,
            mime = mime,
            onDismiss = { previewFile = null },
        )
    }

    val snackbar = LocalChatSnackbar.current
    message?.let { text ->
        LaunchedEffect(text) {
            if (snackbar != null) {
                snackbar.showSnackbar(text)
            } else {
                android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
            }
            message = null
        }
    }
}

// ---------------------------------------------------------------- card row --

/** 卡片右侧动作：文件 = 箭头「›」；视频/音频 = 播放圆钮。 */
private enum class MediaTrailing { Chevron, Play }

/** 文件类型样式：色块颜色 + 角标 + 类型名。色块白字，取的色都够深（≥4.5:1）。 */
internal data class FileTypeStyle(val badge: String, val label: String, val color: Color)

@Composable
internal fun fileTypeStyle(fileName: String, mime: String): FileTypeStyle {
    val ext = fileExtension(fileName)
    val badge: String
    val labelRes: Int
    val color: Color
    when {
        mime.startsWith("video/") -> {
            badge = "▶"; labelRes = R.string.media_video; color = app.hapi.companion.ui.components.FileTypeColors.video
        }
        mime.startsWith("audio/") -> {
            badge = "♪"; labelRes = R.string.media_audio; color = app.hapi.companion.ui.components.FileTypeColors.audio
        }
        mime.startsWith("image/") ||
            ext in setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "heic", "heif", "avif") -> {
            badge = "IMG"; labelRes = R.string.media_type_image; color = app.hapi.companion.ui.components.FileTypeColors.image
        }
        ext == "pdf" -> {
            badge = "PDF"; labelRes = R.string.media_type_pdf; color = app.hapi.companion.ui.components.FileTypeColors.pdf
        }
        ext in setOf("xls", "xlsx", "csv", "numbers") -> {
            badge = if (ext == "csv") "CSV" else "XLS"
            labelRes = R.string.media_type_sheet
            color = app.hapi.companion.ui.components.FileTypeColors.sheet
        }
        ext in setOf("ppt", "pptx", "key") -> {
            badge = "PPT"; labelRes = R.string.media_type_slides; color = app.hapi.companion.ui.components.FileTypeColors.slides
        }
        ext in setOf("zip", "rar", "7z", "tar", "gz") -> {
            badge = "ZIP"; labelRes = R.string.media_type_archive; color = app.hapi.companion.ui.components.FileTypeColors.archive
        }
        ext in setOf("doc", "docx", "rtf", "pages") -> {
            badge = "DOC"; labelRes = R.string.media_type_doc; color = app.hapi.companion.ui.components.FileTypeColors.doc
        }
        isPreviewableText(fileName, mime) -> {
            badge = ext.uppercase().take(4).ifEmpty { "TXT" }
            labelRes = R.string.media_type_text
            color = app.hapi.companion.ui.components.FileTypeColors.text
        }
        else -> {
            badge = ext.uppercase().take(4).ifEmpty { "FILE" }
            labelRes = R.string.media_type_file
            color = app.hapi.companion.ui.components.FileTypeColors.other
        }
    }
    return FileTypeStyle(badge, stringResource(labelRes), color)
}

/**
 * 视频/音频/文件共用的卡片（2026-10-10 改版，曹大人定稿）：左侧**类型色块**
 * （微信式，白字角标），中间文件名 + 「类型 · 大小 · 时间」，右侧动作图标。
 * 原来的 emoji + 「tap to play」文字提示淘汰——识别靠色块、动作靠图标；
 * 大小异步用 Range 请求拿（拿不到就不显示），时间与消息时钟同一套格式。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaCardRow(
    fileName: String,
    style: FileTypeStyle,
    createdAt: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sizeProvider: (suspend () -> Long?)? = null,
    trailing: MediaTrailing = MediaTrailing.Chevron,
    trailingSpinner: Boolean = false,
    trailingPercent: Int? = null,
    /** 音频卡正在播放时右侧圆圈换成暂停图标（2026-12-10：卡片状态要和播放键一致）。 */
    trailingPlaying: Boolean = false,
    /** 读屏要念的播放状态（正在播放/已暂停/加载中）；null 不加这层语义。 */
    stateText: String? = null,
    /** 下载中在卡片底部画唯一一条进度条；spinner 仍可保留。 */
    showProgress: Boolean = false,
    /** 非空 = 右侧多一个「⋯」打开操作菜单（点整行是直接打开）。 */
    onMore: (() -> Unit)? = null,
    /** 常显的下载/分享小图标（2026-12-07）；非空时「⋯」收进长按，不再占位置。 */
    onSave: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    /** 行内的附加控件（音频进度条）。 */
    footer: (@Composable () -> Unit)? = null,
) {
    val sizeText by produceState<String?>(null, fileName) {
        value = sizeProvider?.invoke()?.let { app.hapi.companion.feature.files.formatFileSize(it) }
    }
    val timeText = rememberMessageTimestamp(createdAt)
    val meta = listOfNotNull(style.label, sizeText, timeText).joinToString(" · ")
    val cardShape = RoundedCornerShape(MaterialTheme.radii.small)
    val glassCard = MaterialTheme.hapi.glassSurface != null
    PlainSurface(
        color = if (glassCard) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
        shape = cardShape,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .then(
                if (glassCard) {
                    // V2.1 第二档交互玻璃：列表内不做离屏模糊，也不接折射；
                    // 只保留半透填充与沿口。
                    Modifier.hapiLiquidGlass(
                        shape = cardShape,
                        lensRadius = MaterialTheme.radii.small,
                        lensEdge = 6.dp,
                    )
                } else {
                    Modifier
                },
            ),
    ) {
        // PlainSurface 的内容是 Box：行、进度条、footer 要竖直排，必须自己套 Column，
        // 否则进度条和音频进度条会叠在文件名上（2026-12-07 真机发现）。
        Column {
        val rowClick = if (onMore != null) {
            Modifier.combinedClickable(onClick = onClick, onLongClick = onMore)
        } else {
            Modifier.clickable(onClick = onClick)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(rowClick)
                .then(
                    if (stateText != null) {
                        Modifier.semantics {
                            stateDescription = stateText
                            // 播放状态变化要让读屏主动播报（点卡片、被别的卡暂停都算）。
                            liveRegion = LiveRegionMode.Polite
                        }
                    } else {
                        Modifier
                    },
                )
                .heightIn(min = 64.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // V2.1：36dp 玻璃底托，12% 类型色 + 细线，等宽小字角标；去掉高饱和实心块。
            val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
            val badgeColor = if (dark) lerp(style.color, Color.White, 0.45f) else style.color
            val badgeShape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(badgeColor.copy(alpha = 0.12f), badgeShape)
                    .border(0.6.dp, badgeColor.copy(alpha = 0.30f), badgeShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = style.badge,
                    style = app.hapi.companion.ui.theme.HapiTypography.monoLabel(),
                    fontWeight = FontWeight.SemiBold,
                    color = badgeColor,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = fileName,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            when {
                trailingSpinner -> {
                    Spacer(Modifier.width(8.dp))
                    if (trailingPercent != null) {
                        Text(
                            text = "$trailingPercent%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.hapi.hint,
                        )
                    }
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                }
                trailing == MediaTrailing.Play -> {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (trailingPlaying) {
                                app.hapi.companion.ui.components.HapiPauseIcon
                            } else {
                                Icons.Filled.PlayArrow
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                else -> Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            if (onSave != null) {
                IconButton(
                    onClick = onSave,
                    enabled = !trailingSpinner,
                    modifier = Modifier.size(40.dp).testTag("media-save"),
                ) {
                    Icon(
                        imageVector = app.hapi.companion.ui.components.HapiDownloadIcon,
                        contentDescription = stringResource(R.string.media_action_save),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (onShare != null) {
                IconButton(
                    onClick = onShare,
                    enabled = !trailingSpinner,
                    modifier = Modifier.size(40.dp).testTag("media-share"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = stringResource(R.string.media_action_share),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (onMore != null && onSave == null) {
                IconButton(onClick = onMore, modifier = Modifier.testTag("media-more")) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_vert_stroke),
                        contentDescription = stringResource(R.string.media_more_actions),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (showProgress) {
            MediaDownloadProgress(percent = trailingPercent)
        }
        footer?.invoke()
        }
    }
}

/** 卡片下方唯一进度条：有百分比走确定进度，否则走不确定进度。 */
@Composable
internal fun MediaDownloadProgress(percent: Int?) {
    val modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp)
        .padding(bottom = 8.dp)
        .height(3.dp)
    val value = percent?.coerceIn(0, 100)
    if (value == null) {
        LinearProgressIndicator(
            modifier = modifier,
            color = MaterialTheme.hapi.progress,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
    } else {
        LinearProgressIndicator(
            progress = { value / 100f },
            modifier = modifier,
            color = MaterialTheme.hapi.progress,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
    }
}
