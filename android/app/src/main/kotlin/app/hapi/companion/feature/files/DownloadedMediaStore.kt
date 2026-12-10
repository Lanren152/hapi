package app.hapi.companion.feature.files

import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * 会话里 agent 发来的媒体（图片/视频/音频/文档）在手机上的**本地副本**。
 *
 * 为什么要有：媒体挂在 hub 上，靠 `/api/sessions/:id/generated-images/:id` 取。
 * 电脑一断联，历史里发过的文件就再也打不开了。所以默认在**首次看到**或
 * **后台预取**时就落到应用私有目录（`filesDir/downloaded-media/<hub>/`），
 * 之后离线可看可分享。
 *
 * 只下一次：目录按 imageId 分一个子目录，已经下过的直接返回，不再请求。
 *
 * **下载不在调用方的协程里跑**（2026-10-22，曹大人报「点一次缓存半天」）：
 * 原来下载挂在列表行的 `LaunchedEffect` 上，一滑走行被回收、协程就被取消，
 * 20MB 的安装包下到一半作废，下次从头再来。现在下载归 [scope] 管，
 * 行没了它照样跑完；同一个 imageId 上的并发请求共用同一个任务。
 */
class DownloadedMediaStore(
    private val root: File,
    /** 下载用的作用域。HubGraph 关闭时收掉；不随任何列表行生死。 */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    /** 传输登记（2026-12-10）：自动选线路在下载中不切速度。 */
    private val transfers: app.hapi.companion.di.TransferRegistry? = null,
) {
    /** 正在下的那些：同一个 imageId 只跑一个任务。 */
    private val inFlight = HashMap<String, Deferred<File?>>()
    private val inFlightLock = Any()

    /**
     * 下载进度的共享真源。UI 与后台预取都通过 [progressFor] 订阅同一个百分比；
     * 完成后回 null 但保留 StateFlow，已订阅的 UI 在下一次重试时仍会收到 0→100。
     */
    private val progressStates = HashMap<String, ProgressSlot>()

    private class ProgressSlot {
        val state = MutableStateFlow<Int?>(null)
        @Volatile
        var generation = 0L
    }

    /** 已下文件的占用情况（清理页显示）。 */
    data class Stats(val count: Int, val bytes: Long)

    /** 一份本地副本（浏览页显示）。 */
    data class Media(val imageId: String, val file: File) {
        val fileName: String get() = file.name
        val sizeBytes: Long get() = file.length()
    }

    /**
     * 列出全部本地副本，**最近下过的在前**。
     *
     * 每个 imageId 一个子目录，目录里那份文件就是内容——所以不用额外维护索引，
     * 扫描目录即可，也天然和磁盘一致（手工删掉文件不会留下幽灵条目）。
     */
    fun list(): List<Media> =
        root.listFiles().orEmpty()
            .filter { it.isDirectory }
            .mapNotNull { dir ->
                val file = dir.listFiles()
                    ?.firstOrNull { it.isFile && !it.name.startsWith(".") }
                    ?: return@mapNotNull null
                Media(imageId = dir.name, file = file)
            }
            .sortedByDescending { it.file.lastModified() }

    /** 删掉一份；父目录空了也收掉。 */
    fun delete(media: Media): Boolean {
        val removed = runCatching { media.file.delete() }.getOrDefault(false)
        media.file.parentFile?.let { parent ->
            if (parent.listFiles()?.isEmpty() == true) runCatching { parent.delete() }
        }
        return removed
    }

    /** 这个 id 是否已经下过（不碰网络）。`.part` 永远不算本地副本。 */
    fun fileFor(imageId: String): File? {
        val dir = dirFor(imageId) ?: return null
        return dir.listFiles()?.firstOrNull {
            it.isFile && !it.name.startsWith(".") && it.length() > 0
        }
    }

    /** 当前下载百分比；null = 空闲，-1 = 下载中但服务端未给总长度。 */
    fun progressFor(imageId: String): StateFlow<Int?> = synchronized(inFlightLock) {
        progressStates.getOrPut(imageId) { ProgressSlot() }.state
    }

    /**
     * 发起（或接上）一份下载。**不会因为调用方取消而中断**——列表行被回收、
     * 用户滑走，都只是不再等待，下载本身继续跑完。
     */
    fun request(
        imageId: String,
        fileName: String,
        fetch: suspend (String) -> ByteArray?,
        onProgress: ((Long, Long) -> Unit)? = null,
    ): Deferred<File?> = requestStreaming(imageId, fileName) { id, sink, progress ->
        onProgress?.invoke(0L, 0L)
        val bytes = fetch(id) ?: return@requestStreaming false
        if (bytes.isEmpty()) return@requestStreaming false
        sink.write(bytes)
        val size = bytes.size.toLong()
        progress(size, size)
        onProgress?.invoke(size, size)
        true
    }

    /**
     * 流式发起（或接上）一份下载。内容直接写 `.part-<generation>`，完整落盘后
     * 才 rename；大文件不会为了兼容旧 API 再整份进 ByteArray。
     *
     * [fetch] 的第三个参数是共享进度：总长度已知时发整数百分比，未知时发
     * -1（下载中但不确定进度）；返回 false 或抛错都会删掉自己的 `.part-<generation>`，
     * 下一次请求从头开始。下载仍归 [scope] 管，不随调用方取消。
     */
    fun requestStreaming(
        imageId: String,
        fileName: String,
        fetch: suspend (String, OutputStream, (Long, Long) -> Unit) -> Boolean,
    ): Deferred<File?> = synchronized(inFlightLock) {
        inFlight[imageId]?.takeIf { it.isActive }?.let { return it }
        val progressSlot = progressStates.getOrPut(imageId) { ProgressSlot() }
        val generation = ++progressSlot.generation
        val transferProgress = progressSlot.state
        transferProgress.value = 0
        val transfer = transfers?.begin()
        val job = scope.async {
            try {
                downloadStreamingNow(
                    imageId = imageId,
                    fileName = fileName,
                    fetch = fetch,
                    generation = generation,
                    isCurrentGeneration = { progressSlot.generation == generation },
                    progress = { percent ->
                        if (progressSlot.generation == generation) transferProgress.value = percent
                    },
                )
            } finally {
                transfer?.end()
            }
        }
        inFlight[imageId] = job
        // 完成时把自己摘掉。回调可能在锁内同步触发（任务已结束），
        // synchronized 可重入，不会死锁。
        job.invokeOnCompletion {
            synchronized(inFlightLock) {
                if (inFlight[imageId] === job) inFlight.remove(imageId)
                // 新请求可能已经复用同一 StateFlow；旧任务不能把新进度清成 null。
                if (progressSlot.generation == generation) {
                    transferProgress.value = null
                }
            }
        }
        job
    }

    /**
     * 确保本地有这一份并等它落盘。已下过就直接返回；否则并入同一个下载任务。
     * 失败（断网 / 超限）返回 null，下次路过会再试。
     */
    suspend fun ensureCached(
        imageId: String,
        fileName: String,
        fetch: suspend (String) -> ByteArray?,
        onProgress: ((Long, Long) -> Unit)? = null,
    ): File? = request(imageId, fileName, fetch, onProgress).await()

    private suspend fun downloadStreamingNow(
        imageId: String,
        fileName: String,
        fetch: suspend (String, OutputStream, (Long, Long) -> Unit) -> Boolean,
        generation: Long,
        isCurrentGeneration: () -> Boolean,
        progress: (Int?) -> Unit,
    ): File? = withContext(Dispatchers.IO) {
        fileFor(imageId)?.let { return@withContext it }
        val dir = dirFor(imageId) ?: return@withContext null
        val target = File(dir, safeName(fileName))
        val tmp = File(dir, ".part-$generation")
        try {
            dir.mkdirs()
            // 没有活跃任务才会到这里：清掉进程被杀/旧版本遗留的半截文件。
            // 当前任务使用独立 generation 名，旧协程的 finally 只会删自己的 tmp。
            dir.listFiles()?.forEach { stale ->
                if (stale.isFile && (stale.name == ".part" || stale.name.startsWith(".part-"))) {
                    runCatching { stale.delete() }
                }
            }
            FileOutputStream(tmp).use { sink ->
                val completed = fetch(imageId, sink) { downloaded, total ->
                    val percent = if (total > 0L) {
                        ((downloaded.coerceAtMost(total) * 100L) / total)
                            .toInt()
                            .coerceIn(0, 100)
                    } else {
                        -1
                    }
                    progress(percent)
                }
                if (!completed) return@withContext null
            }
            if (tmp.length() <= 0L) return@withContext null
            // cancelAll/close 后可能有新 generation 已启动；旧任务不得再发布文件。
            if (!isCurrentGeneration()) return@withContext null
            // 下载期间另一条路径可能已经落好同一份；保留已成功的文件。
            if (target.exists() && target.length() > 0L) {
                tmp.delete()
                return@withContext target
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) return@withContext null
            target.takeIf { it.isFile && it.length() > 0L }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        } finally {
            if (tmp.exists()) runCatching { tmp.delete() }
        }
    }

    /** 关闭自动下载时取消在途任务；临时文件由各任务自己的 finally 清理。 */
    fun cancelAll() {
        val jobs = synchronized(inFlightLock) {
            val running = inFlight.values.toList()
            inFlight.clear()
            progressStates.values.forEach {
                it.generation += 1L
                it.state.value = null
            }
            running
        }
        jobs.forEach { it.cancel() }
    }

    /** hub 被切走/关闭时收掉在跑的下载。 */
    fun close() {
        synchronized(inFlightLock) {
            inFlight.clear()
            progressStates.values.forEach {
                it.generation += 1L
                it.state.value = null
            }
            progressStates.clear()
        }
        scope.cancel()
    }

    fun stats(): Stats {
        var count = 0
        var bytes = 0L
        root.walkTopDown()
            .filter { it.isFile && !it.name.startsWith(".") }
            .forEach {
                count += 1
                bytes += it.length()
            }
        return Stats(count, bytes)
    }

    /** 清掉全部本地副本；返回删掉的文件数。 */
    fun clearAll(): Int {
        cancelAll()
        val files = root.walkTopDown().filter { it.isFile }.toList()
        files.forEach { runCatching { it.delete() } }
        // 空目录也收掉，免得留下一堆 imageId 空壳。
        root.walkTopDown().toList()
            .sortedByDescending { it.path.length }
            .forEach { if (it.isDirectory) runCatching { it.delete() } }
        return files.size
    }

    private fun dirFor(imageId: String): File? {
        val id = safeName(imageId).ifEmpty { return null }
        return File(root, id)
    }

    companion object {
        /**
         * 目录/文件名只留文件系统认得的字符。hub 侧的 imageId 一般是安全的，
         * 但文件名会带「（说明）」这类后缀，不能原样当路径。
         */
        internal fun safeName(raw: String): String =
            raw.trim()
                .replace(Regex("[/\\\\:*?\"<>|\\x00-\\x1f]"), "_")
                .take(80)
                .trim('.')
                .ifBlank { "file" }
    }
}
