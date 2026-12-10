package app.hapi.companion.feature.files

import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * 共享文件（hapi-block `file` 卡）的本地副本库（2026-12-10）。
 *
 * 与 [DownloadedMediaStore] 同一套规则：下载跑在自己的作用域里，不随聊天页
 * 进出取消；同一个 URL 只跑一个任务；进度是共享 StateFlow。目录按线路组
 * （HubGraph.dataKey）分开，由 AppGraph 托管——换线路重建连接时复用同一份
 * 任务，只有换 Hub 或退出登录才收。
 */
class SharedFileStore(
    private val root: File,
    /**
     * 当前生效的 Hub origin（2026-12-10）。能力链接按它改写：同一份文件在
     * 局域网 / Tailscale / VPS 上路径一致，换线路后重试自动走新线路。
     */
    private val origin: () -> String? = { null },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val transfers: app.hapi.companion.di.TransferRegistry? = null,
    /** 实际取字节（测试可注入）。默认走 [SharedFileFetch.streamTo]。 */
    private val fetch: suspend (
        url: String,
        out: java.io.OutputStream,
        knownTotal: Long,
        onProgress: (Long, Long) -> Unit,
    ) -> Boolean = { url, out, knownTotal, onProgress ->
        SharedFileFetch.streamTo(url, out, knownTotal, onProgress)
    },
    /** 失败重试间隔（测试可缩短）。 */
    private val retryDelayMs: Long = RETRY_DELAY_MS,
) {

    data class Entry(val key: String, val file: File) {
        val fileName: String get() = file.name
        val sizeBytes: Long get() = file.length()
    }

    /** 正在下的那一份（文件页显示进度用）。 */
    data class Pending(val key: String, val fileName: String, val percent: Int?)

    private val inFlight = HashMap<String, Deferred<File?>>()
    private val lock = Any()
    private val progressStates = HashMap<String, MutableStateFlow<Int?>>()
    private val generations = HashMap<String, AtomicLong>()
    private val names = HashMap<String, String>()

    /** 已落盘的那一份；没有返回 null。 */
    fun fileFor(url: String): File? {
        val dir = dirFor(url) ?: return null
        return dir.listFiles()
            ?.firstOrNull { it.isFile && !it.name.startsWith(".") && it.length() > 0L }
    }

    /** 0..100；null = 空闲，-1 = 下载中但不知道总长。 */
    fun progressFor(url: String): StateFlow<Int?> = synchronized(lock) {
        progressStates.getOrPut(keyOf(url)) { MutableStateFlow(null) }
    }

    /**
     * 发起（或接上）一份下载。调用方取消只表示不再等待，下载继续跑完。
     *
     * [url] 是消息里的**原始能力链接**；每次尝试都按当前线路改写。失败后
     * 隔一会儿用新线路重试（最多 [MAX_ATTEMPTS] 次）——自动选线路切走时，
     * 在飞的传输跟着换到新线路，不留给用户一个「下载失败」。
     */
    fun request(url: String, fileName: String, knownTotal: Long = 0L): Deferred<File?> {
        val key = keyOf(url)
        synchronized(lock) {
            inFlight[key]?.takeIf { it.isActive }?.let { return it }
            val slot = progressStates.getOrPut(key) { MutableStateFlow(null) }
            names[key] = fileName
            val generation = generations.getOrPut(key) { AtomicLong() }.incrementAndGet()
            slot.value = 0
            val transfer = transfers?.begin()
            val job = scope.async {
                try {
                    var attempt = 0
                    while (true) {
                        attempt += 1
                        val effective = sharedFileDownloadUrl(url, origin())
                        val file = downloadNow(effective, key, fileName, knownTotal, slot, generation)
                        if (file != null) return@async file
                        if (attempt >= MAX_ATTEMPTS) return@async null
                        if (generations[key]?.get() != generation) return@async null
                        delay(retryDelayMs)
                        if (generations[key]?.get() != generation) return@async null
                        slot.value = 0
                    }
                    @Suppress("UNREACHABLE_CODE")
                    null
                } finally {
                    transfer?.end()
                }
            }
            inFlight[key] = job
            job.invokeOnCompletion {
                synchronized(lock) {
                    if (inFlight[key] === job) inFlight.remove(key)
                    if (generations[key]?.get() == generation) slot.value = null
                }
            }
            return job
        }
    }

    /** 正在下载的条目（进度页用）：key → 进度。 */
    fun activeProgress(): Map<String, Int?> = synchronized(lock) {
        inFlight.filter { it.value.isActive }
            .mapValues { (key, _) -> progressStates[key]?.value }
    }

    /** 正在下载的条目，带文件名。 */
    fun pending(): List<Pending> = synchronized(lock) {
        inFlight.filter { it.value.isActive }.keys.mapNotNull { key ->
            names[key]?.let { name -> Pending(key, name, progressStates[key]?.value) }
        }
    }

    /** 列出全部本地副本，最近下过的在前。 */
    fun list(): List<Entry> =
        root.listFiles().orEmpty()
            .filter { it.isDirectory }
            .mapNotNull { dir ->
                val file = dir.listFiles()
                    ?.firstOrNull { it.isFile && !it.name.startsWith(".") && it.length() > 0L }
                    ?: return@mapNotNull null
                Entry(key = dir.name, file = file)
            }
            .sortedByDescending { it.file.lastModified() }

    fun delete(entry: Entry): Boolean {
        val ok = runCatching { entry.file.delete() }.getOrDefault(false)
        runCatching { entry.file.parentFile?.delete() }
        return ok
    }

    fun clearAll(): Int {
        var deleted = 0
        root.listFiles().orEmpty().filter { it.isDirectory }.forEach { dir ->
            dir.listFiles().orEmpty().filter { it.isFile }.forEach { file ->
                if (runCatching { file.delete() }.getOrDefault(false)) deleted += 1
            }
            runCatching { dir.delete() }
        }
        return deleted
    }

    fun close() {
        synchronized(lock) {
            inFlight.values.forEach { it.cancel() }
            inFlight.clear()
            progressStates.values.forEach { it.value = null }
            progressStates.clear()
        }
        scope.cancel()
    }

    private suspend fun downloadNow(
        effectiveUrl: String,
        key: String,
        fileName: String,
        knownTotal: Long,
        slot: MutableStateFlow<Int?>,
        generation: Long,
    ): File? = withContext(Dispatchers.IO) {
        val dir = File(root, key)
        dir.listFiles()
            ?.firstOrNull { it.isFile && !it.name.startsWith(".") && it.length() > 0L }
            ?.let { return@withContext it }
        val target = File(dir, DownloadedMediaStore.safeName(fileName.ifBlank { "file" }))
        val tmp = File(dir, ".part-$generation")
        try {
            dir.mkdirs()
            dir.listFiles()?.forEach { stale ->
                if (stale.isFile && stale.name.startsWith(".part")) runCatching { stale.delete() }
            }
            val ok = FileOutputStream(tmp).use { sink ->
                fetch(effectiveUrl, sink, knownTotal) { done, total ->
                    val percent = if (total > 0L) {
                        ((done.coerceAtMost(total) * 100L) / total).toInt().coerceIn(0, 100)
                    } else {
                        -1
                    }
                    if (generations[key]?.get() == generation) slot.value = percent
                }
            }
            if (!ok || tmp.length() <= 0L) return@withContext null
            if (generations[key]?.get() != generation) return@withContext null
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

    private fun dirFor(url: String): File? {
        val key = keyOf(url)
        return File(root, key)
    }

    private fun keyOf(url: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(url.trim().toByteArray())
            .joinToString("") { "%02x".format(it) }

    private companion object {
        /** 首次 + 两次重试：覆盖自动选线路 5 秒快速重试与一轮降级的时间窗。 */
        const val MAX_ATTEMPTS = 3
        const val RETRY_DELAY_MS = 6_000L
    }
}
