package app.hapi.companion.feature.files

import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class DownloadedMediaStoreStreamingTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun unknownLengthKeepsDownloadActiveUntilCompletion(): Unit = runBlocking {
        val store = DownloadedMediaStore(tmp.newFolder())
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        try {
            val progress = store.progressFor("img-unknown")
            val download = store.requestStreaming("img-unknown", "clip.mp4") { _, sink, onProgress ->
                sink.write("x".toByteArray())
                onProgress(1L, 0L)
                started.complete(Unit)
                release.await()
                true
            }

            withTimeout(5_000) { started.await() }
            assertEquals(-1, progress.value, "未知总长度也必须保持下载中")
            release.complete(Unit)
            assertNotNull(withTimeout(5_000) { download.await() })
            // 完成回调和 await 的恢复顺序不属于 API 契约，等共享状态回到空闲。
            withTimeout(5_000) { progress.first { it == null } }
        } finally {
            release.complete(Unit)
            store.close()
        }
    }

    @Test fun concurrentStreamingRequestsShareProgressAndOneFetch(): Unit = runBlocking {
        val store = DownloadedMediaStore(tmp.newFolder())
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val fetches = AtomicInteger()
        try {
            val first = store.requestStreaming("img-shared", "shared.pdf") { _, sink, onProgress ->
                fetches.incrementAndGet()
                sink.write("shared".toByteArray())
                onProgress(5L, 10L)
                started.complete(Unit)
                release.await()
                true
            }
            val second = store.requestStreaming("img-shared", "shared.pdf") { _, _, _ ->
                fetches.incrementAndGet()
                true
            }

            assertSame(first, second)
            withTimeout(5_000) { started.await() }
            assertEquals(50, store.progressFor("img-shared").value)
            assertEquals(1, fetches.get())
            release.complete(Unit)
            assertEquals("shared", withTimeout(5_000) { first.await() }?.readText())
        } finally {
            release.complete(Unit)
            store.close()
        }
    }

    @Test fun clearAllCancelsInFlightSoClearedMediaDoesNotReappear(): Unit = runBlocking {
        val store = DownloadedMediaStore(tmp.newFolder())
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        try {
            val download = store.requestStreaming("img-clear", "clear.bin") { _, sink, _ ->
                sink.write("partial".toByteArray())
                started.complete(Unit)
                try {
                    awaitCancellation()
                } catch (_: CancellationException) {
                    withContext(NonCancellable) { release.await() }
                }
                true
            }
            withTimeout(5_000) { started.await() }

            store.clearAll()
            assertTrue(download.isCancelled, "清缓存必须取消在途下载")
            release.complete(Unit)
            withTimeout(5_000) { download.join() }

            assertNull(store.fileFor("img-clear"), "清完后旧下载不能重新落盘")
            assertEquals(0, store.stats().count)
        } finally {
            release.complete(Unit)
            store.close()
        }
    }

    @Test fun cancelledGenerationCannotDeleteOrPublishOverReplacement(): Unit = runBlocking {
        val root = tmp.newFolder()
        val store = DownloadedMediaStore(root)
        val oldStarted = CompletableDeferred<Unit>()
        val releaseOld = CompletableDeferred<Unit>()
        val newStarted = CompletableDeferred<Unit>()
        val releaseNew = CompletableDeferred<Unit>()
        try {
            val old = store.requestStreaming("img-race", "race.bin") { _, sink, _ ->
                sink.write("old".toByteArray())
                oldStarted.complete(Unit)
                try {
                    awaitCancellation()
                } catch (_: CancellationException) {
                    withContext(NonCancellable) { releaseOld.await() }
                }
                true
            }
            withTimeout(5_000) { oldStarted.await() }

            store.cancelAll()
            val replacement = store.requestStreaming("img-race", "race.bin") { _, sink, _ ->
                sink.write("new".toByteArray())
                newStarted.complete(Unit)
                releaseNew.await()
                true
            }
            withTimeout(5_000) { newStarted.await() }

            releaseOld.complete(Unit)
            withTimeout(5_000) { old.join() }
            assertTrue(replacement.isActive, "旧代际收尾不能掐掉新下载")
            assertNull(store.fileFor("img-race"), "新下载未完成前不能发布半成品")

            releaseNew.complete(Unit)
            val file = withTimeout(5_000) { replacement.await() }
            assertNotNull(file)
            assertEquals("new", file.readText())
            assertTrue(root.walkTopDown().none { it.name.startsWith(".part") }, "取消/重试后不留半档")
        } finally {
            releaseOld.complete(Unit)
            releaseNew.complete(Unit)
            store.close()
        }
    }
}
