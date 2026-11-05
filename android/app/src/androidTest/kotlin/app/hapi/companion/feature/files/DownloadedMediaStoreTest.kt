package app.hapi.companion.feature.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * 本地副本存储（2026-10-18）。
 *
 * 契约就两条：**只下一次**（第二次路过不许再打网络），以及清理要真的清干净。
 * 这两条直接决定「电脑断联之后文件还打不打得开」和「手机空间能不能回收」。
 */
class DownloadedMediaStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun downloadsOnceAndReusesTheCopy() = runBlocking {
        val store = DownloadedMediaStore(tmp.newFolder())
        var fetches = 0
        val fetch: suspend (String) -> ByteArray? = {
            fetches += 1
            "hello".toByteArray()
        }

        val first = store.ensureCached("img-1", "报告.png", fetch)
        assertNotNull("第一次应当落盘", first)
        assertEquals("第一次必须真的去取", 1, fetches)

        val second = store.ensureCached("img-1", "报告.png", fetch)
        assertEquals("已经下过就不许再打网络", 1, fetches)
        assertEquals(first, second)
        assertEquals("hello", second!!.readText())
    }

    @Test fun failedFetchLeavesNothingBehind() = runBlocking {
        val store = DownloadedMediaStore(tmp.newFolder())
        val result = store.ensureCached("img-2", "x.bin", fetch = { null })
        assertNull(result)
        assertNull("取不到就别留下空壳", store.fileFor("img-2"))
        assertEquals(0, store.stats().count)
    }

    @Test fun clearAllRemovesEverythingAndReportsTheCount() = runBlocking {
        val store = DownloadedMediaStore(tmp.newFolder())
        store.ensureCached("a", "a.png", fetch = { ByteArray(10) })
        store.ensureCached("b", "b.pdf", fetch = { ByteArray(20) })

        val stats = store.stats()
        assertEquals(2, stats.count)
        assertEquals(30L, stats.bytes)

        assertEquals(2, store.clearAll())
        assertEquals(0, store.stats().count)
        assertEquals(0L, store.stats().bytes)
        assertNull(store.fileFor("a"))
    }

    /** 文件名带「（说明）」这类后缀和斜杠，不能原样当路径。 */
    @Test fun sanitizesFileNamesIntoTheStore() = runBlocking {
        val store = DownloadedMediaStore(tmp.newFolder())
        val file = store.ensureCached("id/with/slash", "报表 3/4（终版）.pdf", fetch = { ByteArray(4) })
        assertNotNull(file)
        assertTrue("文件必须落在存储根目录里面", file!!.canonicalPath.startsWith(tmp.root.canonicalPath))
        assertTrue("不许出现路径分隔符", !file.name.contains("/") && !file.name.contains("\\"))
    }

    /**
     * 浏览页要能把下过的东西**列出来**（2026-10-18：曹大人说本地副本只能看占用、
     * 不能查阅）。列表直接扫目录，所以和磁盘天然一致。
     */
    @Test fun listReturnsEveryDownloadedFile() = runBlocking {
        val store = DownloadedMediaStore(tmp.newFolder())
        store.ensureCached("a", "报表.pdf", fetch = { ByteArray(10) })
        store.ensureCached("b", "chart.png", fetch = { ByteArray(20) })

        val listed = store.list()

        assertEquals(2, listed.size)
        assertEquals(setOf("报表.pdf", "chart.png"), listed.map { it.fileName }.toSet())
        assertEquals(30L, listed.sumOf { it.sizeBytes })
        assertTrue("列表里的文件必须真的在盘上", listed.all { it.file.isFile })
    }

    @Test fun deleteRemovesOneEntryAndLeavesTheRest() = runBlocking {
        val store = DownloadedMediaStore(tmp.newFolder())
        store.ensureCached("a", "a.png", fetch = { ByteArray(10) })
        store.ensureCached("b", "b.png", fetch = { ByteArray(10) })

        val target = store.list().first { it.fileName == "a.png" }
        assertTrue(store.delete(target))

        assertEquals(listOf("b.png"), store.list().map { it.fileName })
        assertNull("删过的再查就是没有", store.fileFor(target.imageId))
    }

    @Test fun listIsEmptyBeforeAnythingIsDownloaded() {
        assertEquals(0, DownloadedMediaStore(tmp.newFolder()).list().size)
    }

    /** 同一个 imageId 上的两次请求必须共用同一个下载任务。 */
    @Test fun concurrentRequestsShareOneDownload() = runBlocking {
        val store = DownloadedMediaStore(tmp.newFolder())
        val fetches = AtomicInteger()
        val fetch: suspend (String) -> ByteArray? = {
            fetches.incrementAndGet()
            delay(80)
            ByteArray(16)
        }

        val first = store.request("img-c", "c.apk", fetch)
        val second = store.request("img-c", "c.apk", fetch)

        assertSame("同一份文件只许有一个下载任务", first, second)
        assertNotNull(first.await())
        assertEquals(1, fetches.get())
    }

    /**
     * **等的人走了，下载也要跑完**（2026-10-22 曹大人报「点一次缓存半天」的根因）。
     *
     * 这条对应列表行被回收的场景：`LaunchedEffect` 取消只应停止「等待」，
     * 不该把正在下的 20MB 一起掐掉——掐掉就是下次从头再来。
     */
    @Test fun cancellingTheWaiterDoesNotCancelTheDownload() = runBlocking {
        val store = DownloadedMediaStore(tmp.newFolder())
        val fetches = AtomicInteger()

        val waiter = launch {
            store.ensureCached("img-d", "d.apk", fetch = {
                fetches.incrementAndGet()
                delay(200)
                ByteArray(32)
            })
        }
        delay(50)
        waiter.cancel()

        withTimeout(5_000) {
            while (store.fileFor("img-d") == null) delay(20)
        }
        assertNotNull("等待方被取消，下载本身仍要落盘", store.fileFor("img-d"))
        assertEquals(1, fetches.get())
    }
}
