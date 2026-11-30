package app.hapi.companion.feature.files

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.OutputStream
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 流式写入系统「下载」目录（2026-11-24）：聊天里的视频/音频、文件页下载共用。
 *
 * API 29+ 走 MediaStore（免存储权限），更老的系统退到应用外部目录。
 * [write] 拿到的是 MediaStore / 文件 OutputStream：调用方边下边写，几十 MB
 * 不进内存。写入返回 false、抛异常或协程被取消时删除半成品，不留坏文件。
 */
internal suspend fun saveToDownloads(
    context: Context,
    fileName: String,
    mime: String,
    write: suspend (OutputStream) -> Boolean,
): Boolean = withContext(Dispatchers.IO) {
    val name = DownloadedMediaStore.safeName(fileName.ifBlank { "hapi-file" })
    var inserted: Uri? = null
    var legacyTarget: File? = null
    var success = false
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime.ifBlank { "application/octet-stream" })
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext false
            inserted = uri
            success = resolver.openOutputStream(uri)?.use { out -> write(out) } ?: false
        } else {
            val dir = File(context.getExternalFilesDir(null), "downloads").apply { mkdirs() }
            val target = downloadFileFor(dir, name)
            legacyTarget = target
            success = target.outputStream().use { out -> write(out) }
        }
        success
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        android.util.Log.w("DownloadsSink", "save $name failed", error)
        false
    } finally {
        if (!success) {
            inserted?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
            legacyTarget?.let { target -> runCatching { target.delete() } }
        }
    }
}

/** API 28 及以下用；原子预留文件名，避免路径穿越和并发同名覆盖。 */
internal fun downloadFileFor(dir: File, rawName: String): File {
    val name = DownloadedMediaStore.safeName(rawName.ifBlank { "hapi-file" })
    dir.mkdirs()
    val base = name.substringBeforeLast('.', name)
    val extension = name.substringAfterLast('.', "")
        .takeIf { name.contains('.') && it.isNotEmpty() }
        ?.let { ".$it" }
        .orEmpty()
    var index = 0
    while (true) {
        val suffix = if (index == 0) "" else " ($index)"
        val candidate = File(dir, "$base$suffix$extension")
        if (candidate.createNewFile()) return candidate
        if (!candidate.exists()) throw java.io.IOException("Cannot create download file: $candidate")
        index += 1
    }
}
