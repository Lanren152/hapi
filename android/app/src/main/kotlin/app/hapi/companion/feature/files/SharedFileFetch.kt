package app.hapi.companion.feature.files

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Hub capability links (`/api/shared-files/...`) are plain public https URLs
 * with Range support — no hub JWT involved. Chat file cards download them
 * straight onto the phone (system Downloads / share sheet); nothing needs to
 * hop through a browser.
 */
internal object SharedFileFetch {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Stream a capability URL into the system Downloads folder.
     *
     * `knownTotal` is the size the card already carries. The hub streams the
     * body, so a full GET answers `Transfer-Encoding: chunked` with no
     * `Content-Length`; without this fallback the card can only show an
     * indeterminate bar for the whole download.
     */
    suspend fun saveToDownloads(
        context: Context,
        url: String,
        fileName: String,
        knownTotal: Long = 0L,
        onProgress: (Long, Long) -> Unit,
    ): Boolean = saveToDownloads(context, fileName, mimeTypeFor(fileName)) { out ->
        fetch(url, out, knownTotal, onProgress)
    }

    /** Local copy under `cacheDir/attachments` — the piece handed to share/open. */
    suspend fun cacheForShare(
        context: Context,
        url: String,
        fileName: String,
        knownTotal: Long = 0L,
        onProgress: (Long, Long) -> Unit,
    ): File? = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
        val safeName = fileName.ifBlank { "hapi-file" }.replace(Regex("[/\\\\]"), "_")
        val target = File(dir, safeName)
        val temp = File(dir, "$safeName.part")
        val ok = runCatching {
            temp.outputStream().use { out -> fetch(url, out, knownTotal, onProgress) }
        }.getOrDefault(false)
        if (ok) {
            if (target.exists()) target.delete()
            if (temp.renameTo(target)) target else null
        } else {
            temp.delete()
            null
        }
    }

    /**
     * 流式取一份能力链接到任意 sink（2026-12-10，文件卡自动下载）。
     * 返回 false 表示 HTTP 失败或写盘出错；协程取消照常抛 CancellationException。
     */
    internal suspend fun streamTo(
        url: String,
        out: OutputStream,
        knownTotal: Long = 0L,
        onProgress: (Long, Long) -> Unit,
    ): Boolean = fetch(url, out, knownTotal, onProgress)

    /** 把本地副本原样复制进系统「下载」，不再走网络。 */
    suspend fun saveLocalToDownloads(
        context: Context,
        file: File,
        fileName: String,
    ): Boolean = saveToDownloads(context, fileName, mimeTypeFor(fileName)) { out ->
        withContext(Dispatchers.IO) {
            file.inputStream().use { input -> input.copyTo(out) }
        }
        true
    }

    /** Bytes produced in memory (CSV, chart PNG, QR PNG) → cache file handed to share. */
    suspend fun cacheBytes(context: Context, fileName: String, bytes: ByteArray): File? =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
                val safeName = fileName.ifBlank { "hapi-file" }.replace(Regex("[/\\\\]"), "_")
                File(dir, safeName).also { it.writeBytes(bytes) }
            }.getOrNull()
        }

    suspend fun shareBytes(
        context: Context,
        fileName: String,
        mime: String,
        bytes: ByteArray,
    ): Boolean {
        val file = cacheBytes(context, fileName, bytes) ?: return false
        share(context, file, mime)
        return true
    }

    fun share(context: Context, file: File, mime: String = mimeTypeFor(file.name)) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.attachments", file)
        val intent = Intent(Intent.ACTION_SEND)
            .setType(if (mime.isBlank()) "*/*" else mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(Intent.createChooser(intent, null)) }
    }

    fun openWith(context: Context, file: File, mime: String = mimeTypeFor(file.name)) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.attachments", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, if (mime.isBlank()) "*/*" else mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(intent) }
    }

    private suspend fun fetch(
        url: String,
        out: OutputStream,
        knownTotal: Long = 0L,
        onProgress: (Long, Long) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) return@use false
            val body = response.body ?: return@use false
            // Chunked responses report -1; fall back to the size on the card.
            val total = body.contentLength().takeIf { it > 0 } ?: knownTotal
            body.byteStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                var read = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    read += n
                    out.write(buffer, 0, n)
                    onProgress(read, if (total > 0) total else 0)
                }
            }
            true
        }
    }
}
