package app.hapi.companion.feature.files

import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/**
 * 共享文件库（2026-12-10）：文件卡自动下载、换线路重试、并发合并。
 *
 * 这三条正是曹大人报的坑：手动点才下、退页面就停、换线路断掉。
 */
class SharedFileStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val originalUrl =
        "https://node.example.ts.net/api/shared-files/token/Concat剪辑-0.2.58.apk"

    @Test
    fun `request downloads once and the second call reuses the local copy`(): Unit = runBlocking {
        val fetches = AtomicInteger()
        val store = SharedFileStore(
            root = tmp.newFolder(),
            origin = { "http://192.168.1.5:3006" },
            fetch = { _, out, _, onProgress ->
                fetches.incrementAndGet()
                out.write(ByteArray(1024) { 7 })
                onProgress(1024, 1024)
                true
            },
            retryDelayMs = 10,
        )
        try {
            val file = withTimeout(5_000) { store.request(originalUrl, "Concat剪辑-0.2.58.apk", 1024).await() }
            assertNotNull(file)
            assertTrue(file.isFile)
            assertEquals(1024, file.length())
            assertEquals(1, fetches.get())

            // 第二次（重新进聊天、后台补扫）只认磁盘，不再联网。
            val again = withTimeout(5_000) { store.request(originalUrl, "Concat剪辑-0.2.58.apk", 1024).await() }
            assertNotNull(again)
            assertEquals(1, fetches.get(), "已下载的条目不能再发一次请求")
        } finally {
            store.close()
        }
    }

    @Test
    fun `failed attempt retries through the newly active route`(): Unit = runBlocking {
        var origin = "http://192.168.1.5:3006"
        val seen = mutableListOf<String>()
        val store = SharedFileStore(
            root = tmp.newFolder(),
            origin = { origin },
            fetch = { url, out, _, _ ->
                seen += url
                if (seen.size == 1) {
                    // 第一条线路已经死了：切到另一条再重试。
                    origin = "http://192.168.1.6:3006"
                    false
                } else {
                    out.write("ok".toByteArray())
                    true
                }
            },
            retryDelayMs = 10,
        )
        try {
            val file = withTimeout(5_000) { store.request(originalUrl, "file.apk", 2).await() }
            assertNotNull(file, "换线路后必须接着下完")
            assertEquals("ok", file.readText())
            assertEquals(2, seen.size)
            assertTrue(seen[0].startsWith("http://192.168.1.5:3006/"), seen[0])
            assertTrue(seen[1].startsWith("http://192.168.1.6:3006/"), seen[1])
        } finally {
            store.close()
        }
    }

    @Test
    fun `concurrent requests share one download job`(): Unit = runBlocking {
        val fetches = AtomicInteger()
        val release = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val store = SharedFileStore(
            root = tmp.newFolder(),
            origin = { "http://192.168.1.5:3006" },
            fetch = { _, out, _, _ ->
                fetches.incrementAndGet()
                started.complete(Unit)
                release.await()
                out.write("x".toByteArray())
                true
            },
            retryDelayMs = 10,
        )
        try {
            val first = store.request(originalUrl, "file.bin", 1)
            withTimeout(5_000) { started.await() }
            val second = store.request(originalUrl, "file.bin", 1)
            assertSame(first, second, "同一个 URL 的并发请求必须合并")
            release.complete(Unit)
            assertNotNull(withTimeout(5_000) { first.await() })
            assertEquals(1, fetches.get())
        } finally {
            release.complete(Unit)
            store.close()
        }
    }
}
