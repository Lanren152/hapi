package app.hapi.companion.feature.settings

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.List
import androidx.core.content.FileProvider
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.components.hapiPageHazeSource
import app.hapi.companion.R
import app.hapi.companion.feature.files.DownloadedMediaStore
import app.hapi.companion.feature.files.formatFileSize
import app.hapi.companion.ui.theme.hapi
import java.io.File

/** 本地副本的分类（按扩展名判，不看真实 mime——离线时拿不到）。 */
internal enum class DownloadedCategory(val labelRes: Int) {
    Image(R.string.media_type_image),
    Video(R.string.media_video),
    Audio(R.string.media_audio),
    Document(R.string.media_type_doc),
    Other(R.string.media_type_file),
}

internal fun categoryOf(fileName: String): DownloadedCategory {
    val ext = fileName.substringAfterLast('.', "").takeWhile { it.isLetterOrDigit() }.lowercase()
    return when {
        ext in setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "heic", "heif", "avif") ->
            DownloadedCategory.Image
        ext in setOf("mp4", "mov", "mkv", "webm", "avi", "m4v", "3gp") ->
            DownloadedCategory.Video
        ext in setOf("mp3", "m4a", "aac", "wav", "ogg", "opus", "flac", "amr") ->
            DownloadedCategory.Audio
        ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "json", "html", "xml", "zip", "rar", "7z") ->
            DownloadedCategory.Document
        else -> DownloadedCategory.Other
    }
}

/** 按分类分堆；空的分类不铺。堆内保持传入顺序（最近下过的在前）。 */
internal fun groupByCategory(
    items: List<DownloadedMediaStore.Media>,
): List<Pair<DownloadedCategory, List<DownloadedMediaStore.Media>>> =
    DownloadedCategory.entries.mapNotNull { category ->
        val group = items.filter { categoryOf(it.fileName) == category }
        if (group.isEmpty()) null else category to group
    }

/**
 * 已下载的文件（2026-10-18 曹大人提：本地副本不能只看占用，得能分类、能打开）。
 *
 * 分类按扩展名分（离线时没有 mime 可查）；点一行交给系统应用打开——
 * 图片进相册、PDF 进阅读器、视频进播放器，不用在 App 里重造每一个阅读器。
 * 已经存到 `filesDir/downloaded-media/`，所以断网也打得开。
 *
 * 2026-12-10：共享文件卡（hapi-block `file`）的本地副本也并进这一页，正在
 * 下载的排在最上面带进度——「自动下载的东西去哪了」在这里一次看全。
 */
@Composable
internal fun DownloadedFilesPage(
    store: DownloadedMediaStore?,
    modifier: Modifier = Modifier,
    sharedStore: app.hapi.companion.feature.files.SharedFileStore? = null,
    topInset: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val context = LocalContext.current

    fun listAll(): List<DownloadedMediaStore.Media> {
        val media = store?.list().orEmpty()
        val shared = sharedStore?.list().orEmpty().map { entry ->
            // imageId 只是行键，加前缀避免和媒体 id 撞车。
            DownloadedMediaStore.Media(imageId = "shared:" + entry.key, file = entry.file)
        }
        return (media + shared).sortedByDescending { it.file.lastModified() }
    }

    if (store == null && sharedStore == null) return

    // 每次进页面扫一遍盘：文件是别的页面下进来的，缓存一份容易和磁盘对不上。
    var items by androidx.compose.runtime.remember(store, sharedStore) {
        androidx.compose.runtime.mutableStateOf(listAll())
    }
    var pending by androidx.compose.runtime.remember(store, sharedStore) {
        androidx.compose.runtime.mutableStateOf(sharedStore?.pending().orEmpty())
    }
    // 有下载在跑时轮询（只读内存里的进度表）；跑完再扫一次盘把新文件收进来。
    androidx.compose.runtime.LaunchedEffect(sharedStore) {
        val library = sharedStore ?: return@LaunchedEffect
        var lastPending = pending.size
        while (true) {
            val now = library.pending()
            pending = now
            if (now.isEmpty() && lastPending > 0) items = listAll()
            lastPending = now.size
            kotlinx.coroutines.delay(700)
        }
    }

    if (items.isEmpty() && pending.isEmpty()) {
        app.hapi.companion.ui.components.EmptyView(
            icon = androidx.compose.material.icons.Icons.Filled.List,
            title = stringResource(R.string.settings_local_media_title),
            message = stringResource(R.string.settings_local_media_empty),
            modifier = modifier.padding(top = topInset),
        )
        return
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .hapiPageHazeSource(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(top = topInset, bottom = 16.dp),
    ) {
        if (pending.isNotEmpty()) {
            item(key = "pending-header") {
                Text(
                    text = stringResource(R.string.settings_local_files_downloading) + " · " + pending.size,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.hapi.hint,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp),
                )
            }
            items(pending, key = { "pending:" + it.key }) { entry ->
                PendingFileRow(entry)
            }
        }
        groupByCategory(items).forEach { (category, group) ->
            item(key = "cat:" + category.name) {
                Text(
                    text = stringResource(category.labelRes) + " · " + group.size,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.hapi.hint,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp),
                )
            }
            items(group, key = { it.imageId }) { media ->
                DownloadedFileRow(media) { openDownloadedFile(context, media.file) }
            }
        }
    }
}

@Composable
private fun PendingFileRow(entry: app.hapi.companion.feature.files.SharedFileStore.Pending) {
    val category = categoryOf(entry.fileName)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(badgeColor(entry.fileName, category), RoundedCornerShape(MaterialTheme.radii.small)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = entry.fileName.substringAfterLast('.', "").take(4).uppercase().ifEmpty { "FILE" },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
            )
        }
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.fileName,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = when {
                    entry.percent == null -> stringResource(R.string.settings_local_files_downloading)
                    entry.percent < 0 -> stringResource(R.string.settings_local_files_downloading)
                    else -> entry.percent.toString() + "%"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapi.hint,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun DownloadedFileRow(media: DownloadedMediaStore.Media, onClick: () -> Unit) {
    val category = categoryOf(media.fileName)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(badgeColor(media.fileName, category), RoundedCornerShape(MaterialTheme.radii.small)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = media.fileName.substringAfterLast('.', "").take(4).uppercase()
                    .ifEmpty { "FILE" },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
            )
        }
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = media.fileName,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatFileSize(media.sizeBytes).orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapi.hint,
                maxLines = 1,
            )
        }
    }
}

/** 交给系统应用打开（FileProvider 已覆盖 `downloaded-media/`）。 */
private fun openDownloadedFile(context: Context, file: File) {
    val uri = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.attachments", file)
    }.getOrNull() ?: return
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, mimeForName(file.name))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(intent) }
}

private fun mimeForName(fileName: String): String = when (categoryOf(fileName)) {
    DownloadedCategory.Image -> "image/*"
    DownloadedCategory.Video -> "video/*"
    DownloadedCategory.Audio -> "audio/*"
    DownloadedCategory.Document -> "*/*"
    DownloadedCategory.Other -> "*/*"
}

// 先按扩展名细分（2026-11-06）：表格、PPT、压缩包不再一律染成 PDF 红；
// .docx 在聊天和下载页是同一个蓝。色板唯一来源 FileTypeColors。
private fun badgeColor(fileName: String, category: DownloadedCategory): Color {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    app.hapi.companion.ui.components.FileTypeColors.byExtension(ext)?.let { return it }
    return when (category) {
        DownloadedCategory.Image -> app.hapi.companion.ui.components.FileTypeColors.image
        DownloadedCategory.Video -> app.hapi.companion.ui.components.FileTypeColors.video
        DownloadedCategory.Audio -> app.hapi.companion.ui.components.FileTypeColors.audio
        DownloadedCategory.Document -> app.hapi.companion.ui.components.FileTypeColors.doc
        DownloadedCategory.Other -> app.hapi.companion.ui.components.FileTypeColors.other
    }
}
