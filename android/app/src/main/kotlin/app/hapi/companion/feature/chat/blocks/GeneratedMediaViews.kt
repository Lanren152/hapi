package app.hapi.companion.feature.chat.blocks

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import app.hapi.companion.R
import app.hapi.companion.ui.theme.radii
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.shape.CircleShape
import app.hapi.companion.feature.chat.ChatMedia
import app.hapi.companion.ui.components.ChoiceOption
import app.hapi.companion.ui.components.ChoiceRow
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.theme.hapi
import app.hapi.protocol.chat.GeneratedImageBlock
import java.io.File
import kotlinx.coroutines.Dispatchers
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
    var downloading by remember(block.imageId) { mutableStateOf(false) }
    var percent by remember(block.imageId) { mutableStateOf<Int?>(null) }
    LaunchedEffect(block.imageId, autoDownload) {
        if (autoDownload && local == null) {
            downloading = true
            try {
                // 下载跑在 store 自己的作用域里：这一行被回收也不会中断。
                local = store.request(
                    imageId = block.imageId,
                    fileName = block.fileName,
                    fetch = { id ->
                        val progressFetch = media.fetchBytesProgress
                        if (progressFetch != null) {
                            progressFetch(id) { done, total ->
                                // 只在整数百分比变化时写状态，别每 64KB 重组一次。
                                if (total > 0) {
                                    val next = (done * 100 / total).toInt().coerceIn(0, 100)
                                    if (next != percent) percent = next
                                }
                            }
                        } else {
                            media.fetchBytes?.invoke(id)
                        }
                    },
                ).await()
            } finally {
                downloading = false
                percent = null
            }
        }
    }
    return LocalMediaState(local, downloading, percent)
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

/**
 * 交给系统应用的那份文件。**本地副本直接给，不再复制**（2026-10-18 曹大人：
 * 「开了自动下载，点 APK 还要等一下缓存」——那就是每次都在往 cacheDir 里抄一份整档）。
 * 只有没下过的时候才落一次缓存，之后就走副本。
 */
internal suspend fun fileForSystem(
    context: Context,
    media: ChatMedia,
    block: GeneratedImageBlock,
): File? {
    val store = media.mediaStore
    if (store != null) {
        store.fileFor(block.imageId)?.let { return it }
        // 自动下载可能正在跑：**接上那一个**，别再开一份。两份一起下就是
        // 「每次点都要重新缓存半天」的另一半原因。
        store.request(
            imageId = block.imageId,
            fileName = block.fileName,
            fetch = { id -> media.fetchBytes?.invoke(id) },
        ).await()?.let { return it }
        return null
    }
    // 没有存储层（预览/测试）：退回一次性缓存。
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

/** 「保存到下载目录」：API 29+ 走 MediaStore（免权限），更老的退到应用目录。 */
private suspend fun saveToDownloads(context: Context, bytes: ByteArray, fileName: String, mime: String): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val name = fileName.ifBlank { "hapi-file" }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
                    put(android.provider.MediaStore.Downloads.MIME_TYPE, mime.ifBlank { "application/octet-stream" })
                    put(android.provider.MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching false
                resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return@runCatching false
                true
            } else {
                val dir = File(context.getExternalFilesDir(null), "downloads").apply { mkdirs() }
                File(dir, name).writeBytes(bytes)
                true
            }
        }.getOrDefault(false)
    }

// ------------------------------------------------------------------- video --

/** 视频卡片：一行，点开全屏播放器。 */
@Composable
internal fun VideoBlockView(
    block: GeneratedImageBlock,
    url: String,
    media: ChatMedia,
    modifier: Modifier = Modifier,
) {
    var playerOpen by remember { mutableStateOf(false) }
    val localFile = rememberLocalMedia(block, media).file
    MediaCardRow(
        fileName = block.fileName,
        style = fileTypeStyle(block.fileName, block.mimeType.orEmpty()),
        createdAt = block.createdAt,
        sizeProvider = media.fetchSize?.let { fetch -> { fetch(block.imageId) } },
        trailing = MediaTrailing.Play,
        onClick = { playerOpen = true },
        modifier = modifier,
    )
    if (playerOpen) {
        VideoPlayerDialog(
            // 本地有副本就播本地的：断网也看得了。
            uri = localFile?.let(Uri::fromFile) ?: Uri.parse(url),
            needsAuthHeaders = localFile == null,
            media = media,
            fileName = block.fileName,
            onDismiss = { playerOpen = false },
        )
    }
}

/** 全屏播放器：系统 VideoView + MediaController，流式播放（带鉴权头）。 */
@Composable
private fun VideoPlayerDialog(
    uri: Uri,
    needsAuthHeaders: Boolean,
    media: ChatMedia,
    fileName: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    // 鉴权头要先拿到再建播放器（VideoView 走不了 OkHttp 拦截器）；本地文件不需要。
    val headers by produceState<Map<String, String>?>(
        initialValue = if (needsAuthHeaders) null else emptyMap(),
        uri,
    ) {
        value = if (needsAuthHeaders) media.streamHeaders?.invoke() ?: emptyMap() else emptyMap()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f)),
        ) {
            val readyHeaders = headers
            if (readyHeaders == null) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.White,
                )
            } else {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            setVideoURI(uri, readyHeaders)
                            val controller = MediaController(ctx)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                            setOnPreparedListener { it.start() }
                            start()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.Center)
                        .heightIn(max = 720.dp)
                        .testTag("media-video-player"),
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.media_close),
                    tint = Color.White,
                )
            }
            Text(
                text = fileName,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(16.dp),
            )
        }
    }
}

// ------------------------------------------------------------------- audio --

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
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    val localFile = rememberLocalMedia(block, media).file

    DisposableEffect(Unit) {
        onDispose {
            player?.release()
            player = null
        }
    }

    MediaCardRow(
        fileName = block.fileName,
        style = fileTypeStyle(block.fileName, block.mimeType.orEmpty()),
        createdAt = block.createdAt,
        sizeProvider = media.fetchSize?.let { fetch -> { fetch(block.imageId) } },
        trailing = MediaTrailing.Play,
        trailingSpinner = loading,
        onClick = {
            if (playing) {
                player?.pause()
                playing = false
                return@MediaCardRow
            }
            val existing = player
            if (existing != null) {
                existing.start()
                playing = true
                return@MediaCardRow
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
                            it.start()
                            playing = true
                        }
                        mp.setOnCompletionListener { playing = false }
                        mp.setOnErrorListener { _, _, _ -> loading = false; playing = false; true }
                        mp.prepareAsync()
                        player = mp
                    }.onFailure { loading = false }
                }
            }
        },
        modifier = modifier,
    )
}

// -------------------------------------------------------------------- file --

/** 文件卡片（PDF/表格/压缩包/文本…）：点开操作菜单。 */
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
    var menuOpen by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var previewText by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val savedText = stringResource(R.string.media_saved_to_downloads)
    val failedText = stringResource(R.string.media_download_failed)
    val localState = rememberLocalMedia(block, media)
    val localFile = localState.file

    fun withBytes(action: suspend (ByteArray) -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            // 本地副本优先：断网时预览/分享/另存照样能用。
            val local = localFile
            val bytes = if (local != null) {
                withContext(Dispatchers.IO) { runCatching { local.readBytes() }.getOrNull() }
            } else {
                media.fetchBytes?.invoke(block.imageId)
            }
            if (bytes == null) {
                message = failedText
            } else {
                action(bytes)
            }
            busy = false
        }
    }

    // 「一点就能用」：点整行 = 直接交给系统应用打开（本地副本优先），不再先弹菜单。
    // 预览 / 另存 / 分享挪到右边的「⋯」，菜单一条不少。
    fun openDirectly() {
        if (busy) return
        busy = true
        scope.launch {
            val file = fileForSystem(context, media, block)
            busy = false
            if (file == null) {
                message = failedText
            } else {
                openWithSystem(context, file, openMimeFor(block.fileName, mime))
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
        trailingPercent = localState.percent,
        onClick = { openDirectly() },
        onMore = { menuOpen = true },
        modifier = modifier,
    )

    if (menuOpen) {
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { menuOpen = false }) {
            Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
                Text(
                    text = block.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                if (isPreviewableText(block.fileName, mime)) {
                    ChoiceRow(
                        label = stringResource(R.string.media_action_preview),
                        selected = false,
                        onClick = {
                            menuOpen = false
                            withBytes { bytes -> previewText = bytes.toString(Charsets.UTF_8) }
                        },
                    )
                }
                ChoiceRow(
                    label = stringResource(R.string.media_action_open),
                    selected = false,
                    onClick = {
                        menuOpen = false
                        openDirectly()
                    },
                )
                ChoiceRow(
                    label = stringResource(R.string.media_action_save),
                    selected = false,
                    onClick = {
                        menuOpen = false
                        withBytes { bytes ->
                            message = if (saveToDownloads(context, bytes, block.fileName, mime)) {
                                savedText
                            } else {
                                failedText
                            }
                        }
                    },
                )
                ChoiceRow(
                    label = stringResource(R.string.media_action_share),
                    selected = false,
                    onClick = {
                        menuOpen = false
                        withBytes { bytes ->
                            val file = fileForSystem(context, media, block)
                                ?: withContext(Dispatchers.IO) { runCatching {
                                    val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
                                    File(dir, block.fileName.ifBlank { "hapi-file" }).also { it.writeBytes(bytes) }
                                }.getOrNull() }
                            if (file != null) {
                                shareFile(context, file, openMimeFor(block.fileName, mime))
                            } else {
                                message = failedText
                            }
                        }
                    },
                )
            }
        }
    }

    previewText?.let { text ->
        TextPreviewDialog(text = text, title = block.fileName, onDismiss = { previewText = null })
    }

    message?.let { text ->
        LaunchedEffect(text) {
            android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
            message = null
        }
    }
}

/** 文本类文件的内置预览。 */
@Composable
private fun TextPreviewDialog(text: String, title: String, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        PlainSurface(
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxSize().testTag("media-text-preview"),
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.media_close))
                    }
                }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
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
            badge = "▶"; labelRes = R.string.media_video; color = Color(0xFF6D4AC4)
        }
        mime.startsWith("audio/") -> {
            badge = "♪"; labelRes = R.string.media_audio; color = Color(0xFF167A8B)
        }
        ext == "pdf" -> {
            badge = "PDF"; labelRes = R.string.media_type_pdf; color = Color(0xFFC4362F)
        }
        ext in setOf("xls", "xlsx", "csv", "numbers") -> {
            badge = if (ext == "csv") "CSV" else "XLS"
            labelRes = R.string.media_type_sheet
            color = Color(0xFF1F8A4C)
        }
        ext in setOf("ppt", "pptx", "key") -> {
            badge = "PPT"; labelRes = R.string.media_type_slides; color = Color(0xFFC05621)
        }
        ext in setOf("zip", "rar", "7z", "tar", "gz") -> {
            badge = "ZIP"; labelRes = R.string.media_type_archive; color = Color(0xFF8A6D3B)
        }
        ext in setOf("doc", "docx", "rtf", "pages") -> {
            badge = "DOC"; labelRes = R.string.media_type_doc; color = Color(0xFF2A6FB0)
        }
        isPreviewableText(fileName, mime) -> {
            badge = ext.uppercase().take(4).ifEmpty { "TXT" }
            labelRes = R.string.media_type_text
            color = Color(0xFF2A6FB0)
        }
        else -> {
            badge = ext.uppercase().take(4).ifEmpty { "FILE" }
            labelRes = R.string.media_type_file
            color = Color(0xFF6B7280)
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
    /** 非空 = 右侧多一个「⋯」打开操作菜单（点整行是直接打开）。 */
    onMore: (() -> Unit)? = null,
) {
    val sizeText by produceState<String?>(null, fileName) {
        value = sizeProvider?.invoke()?.let { app.hapi.companion.feature.files.formatFileSize(it) }
    }
    val timeText = remember(createdAt) {
        app.hapi.companion.feature.chat.formatClock(System.currentTimeMillis(), createdAt)
    }
    val meta = listOfNotNull(style.label, sizeText, timeText).joinToString(" · ")
    PlainSurface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(MaterialTheme.radii.small),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .heightIn(min = 64.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(style.color, RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = style.badge,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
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
                            imageVector = Icons.Filled.PlayArrow,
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
            if (onMore != null) {
                IconButton(onClick = onMore, modifier = Modifier.testTag("media-more")) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.media_more_actions),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
