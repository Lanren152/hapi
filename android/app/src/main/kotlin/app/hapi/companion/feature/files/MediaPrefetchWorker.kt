package app.hapi.companion.feature.files

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.hapi.companion.di.AppGraph
import app.hapi.protocol.chat.NormalizedAgentContent
import app.hapi.protocol.chat.NormalizedMessage
import app.hapi.protocol.chat.normalizeDecryptedMessage
import app.hapi.companion.feature.settings.ChatDisplaySettings
import app.hapi.companion.ui.markdown.RichBlock
import app.hapi.companion.ui.markdown.RichBlockDocumentPart
import app.hapi.companion.ui.markdown.splitRichBlockMarkdown
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlin.coroutines.cancellation.CancellationException

/** 只响应真实设置；冷启动占位值不能先取消已有预取任务。 */
internal suspend fun syncAutoDownloadWork(
    settings: Flow<ChatDisplaySettings>,
    schedule: () -> Unit,
    cancel: () -> Unit,
) {
    settings.collect { value ->
        if (value.autoDownloadFiles) schedule() else cancel()
    }
}

/**
 * 后台预取 Agent 生成的媒体。
 *
 * 两条入口：
 * - `LocalNotifyService` 看到 agent ready 时投递一次性任务；
 * - [AppGraph] 按「自动下载已发送的文件」开关维护 15 分钟周期补扫。
 *
 * 下载统一走 [DownloadedMediaStore.requestStreaming]：直接落 `.part`，完整后
 * rename；同一 imageId 的任务在 UI 与后台之间共享，大文件不整份读进内存。
 */
class MediaPrefetchWorker(
    context: Context,
    params: WorkerParameters,
    private val appGraph: AppGraph,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        prefetch()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        retryOrFail()
    }

    private suspend fun prefetch(): Result {
        appGraph.awaitReady()
        val settings = appGraph.chatDisplayPrefs.settings.first()
        if (!settings.autoDownloadFiles) return Result.success()
        // 仅 Wi-Fi（2026-12-10）：移动数据下不预取，等下一次联网或点卡片。
        if (!autoDownloadAllowed(applicationContext, settings.autoDownloadWifiOnly)) {
            return Result.success()
        }

        val graph = appGraph.activeHubGraph.value ?: return Result.success()
        val sessionId = inputData.getString(KEY_SESSION_ID)?.takeIf { it.isNotBlank() }
        val sessions = if (sessionId != null) {
            listOf(sessionId)
        } else {
            val cutoff = System.currentTimeMillis() - RECENT_WINDOW_MS
            graph.session.api.getSessions(limit = MAX_SESSIONS, order = "updatedAt")
                .sessions
                .asSequence()
                .filter { it.updatedAt >= cutoff }
                .sortedByDescending { it.updatedAt }
                .take(MAX_SESSIONS)
                .map { it.id }
                .toList()
        }
        if (sessions.isEmpty()) return Result.success()

        var failed = false
        var mediaAttempted = 0
        for (id in sessions) {
            if (mediaAttempted >= MAX_MEDIA_PER_RUN) break
            // 设置可能在任务运行期间被关掉；不再发起新的下载。
            if (!appGraph.chatDisplayPrefs.settings.first().autoDownloadFiles) return Result.success()
            val page = try {
                graph.session.api.getMessages(id, limit = LATEST_MESSAGES)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                failed = true
                continue
            }
            val media = page.messages
                .asSequence()
                .sortedByDescending { it.positionAt }
                .mapNotNull { normalizeDecryptedMessage(it) }
                .filterIsInstance<NormalizedMessage.Agent>()
                .filterNot { it.isSidechain }
                .flatMap { it.content.asSequence() }
                .filterIsInstance<NormalizedAgentContent.GeneratedImage>()
                .distinctBy { it.imageId }
                .toList()

            for (image in media) {
                if (mediaAttempted >= MAX_MEDIA_PER_RUN) break
                if (!appGraph.chatDisplayPrefs.settings.first().autoDownloadFiles) return Result.success()
                if (graph.downloadedMedia.fileFor(image.imageId) != null) continue
                // 失败下载也占本轮额度，避免一个坏文件让 Worker 持续占网。
                mediaAttempted += 1
                val downloaded = graph.downloadedMedia.requestStreaming(
                    imageId = image.imageId,
                    fileName = image.fileName,
                ) { requestedId, sink, progress ->
                    graph.streamGeneratedMediaTo(id, requestedId, sink, progress)
                }.await()
                if (downloaded == null) failed = true
            }

            // 文件卡（2026-12-10）：hapi-block `file` 的本地副本一起补扫，
            // 否则只有打开过的那条消息会自动下载，翻回去才补。
            val files = page.messages
                .asSequence()
                .sortedByDescending { it.positionAt }
                .mapNotNull { normalizeDecryptedMessage(it) }
                .filterIsInstance<NormalizedMessage.Agent>()
                .filterNot { it.isSidechain }
                .flatMap { it.content.asSequence() }
                .filterIsInstance<NormalizedAgentContent.Text>()
                .flatMap { splitRichBlockMarkdown(it.text).asSequence() }
                .filterIsInstance<RichBlockDocumentPart.Rich>()
                .map { it.block }
                .filterIsInstance<RichBlock.File>()
                .distinctBy { it.url }
                .toList()

            for (block in files) {
                if (mediaAttempted >= MAX_MEDIA_PER_RUN) break
                if (!appGraph.chatDisplayPrefs.settings.first().autoDownloadFiles) return Result.success()
                val url = block.url
                if (graph.sharedFiles.fileFor(url) != null) continue
                mediaAttempted += 1
                val downloaded = graph.sharedFiles.request(url, block.fileName, block.size ?: 0L).await()
                if (downloaded == null) failed = true
            }
        }
        return if (failed) retryOrFail() else Result.success()
    }

    private fun retryOrFail(): Result =
        if (runAttemptCount + 1 >= MAX_ATTEMPTS) Result.failure() else Result.retry()

    companion object {
        const val KEY_SESSION_ID = "sessionId"

        private const val MAX_SESSIONS = 10
        private const val LATEST_MESSAGES = 50
        private const val MAX_MEDIA_PER_RUN = 20
        private const val MAX_ATTEMPTS = 3
        private const val BACKOFF_SECONDS = 30L
        private const val RECENT_WINDOW_MS = 24L * 60L * 60L * 1_000L
        private const val PERIODIC_INTERVAL_MINUTES = 15L
        private const val PERIODIC_INITIAL_DELAY_MINUTES = 1L

        internal const val WORK_TAG = "media-prefetch"
        private const val PERIODIC_WORK = "media-prefetch-periodic"
        private const val SCAN_WORK = "media-prefetch-scan"
        private const val SESSION_WORK_PREFIX = "media-prefetch-session-"

        /** agent ready 边沿：已有会话任务保留，不取消正在跑的任务。 */
        fun enqueue(context: Context, sessionId: String?) {
            val builder = OneTimeWorkRequestBuilder<MediaPrefetchWorker>()
                .setConstraints(networkConstraints())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
                .addTag(WORK_TAG)
            val request = if (sessionId == null) {
                builder.build()
            } else {
                builder.setInputData(workDataOf(KEY_SESSION_ID to sessionId)).build()
            }
            val name = sessionId?.let { SESSION_WORK_PREFIX + it } ?: SCAN_WORK
            val policy = if (sessionId == null) {
                ExistingWorkPolicy.REPLACE
            } else {
                // ready 可能重复到达；保留正在执行/排队的会话任务，中途停止的
                // 回合与本次未覆盖的更新由 15 分钟周期补扫兜底。
                ExistingWorkPolicy.KEEP
            }
            WorkManager.getInstance(context).enqueueUniqueWork(name, policy, request)
        }

        /** AppGraph 启动时按现有自动下载开关维护；重复调用不会重置周期。 */
        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<MediaPrefetchWorker>(
                PERIODIC_INTERVAL_MINUTES,
                TimeUnit.MINUTES,
            )
                .setInitialDelay(PERIODIC_INITIAL_DELAY_MINUTES, TimeUnit.MINUTES)
                .setConstraints(networkConstraints())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
                .addTag(WORK_TAG)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        /** 关掉自动下载：取消周期、补扫和所有会话的一次性任务。 */
        fun cancelAll(context: Context) {
            val workManager = WorkManager.getInstance(context)
            workManager.cancelUniqueWork(PERIODIC_WORK)
            workManager.cancelUniqueWork(SCAN_WORK)
            workManager.cancelAllWorkByTag(WORK_TAG)
        }

        private fun networkConstraints(): Constraints =
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    }
}
