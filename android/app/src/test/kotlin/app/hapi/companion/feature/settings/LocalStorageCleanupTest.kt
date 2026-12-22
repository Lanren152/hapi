package app.hapi.companion.feature.settings

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/**
 * 本地存储页的统计与清理（2026-12-20）：
 *
 * 「已下载的文件」同时覆盖自动下载的媒体副本（downloaded-media）和共享文件卡
 * 副本（shared-files）；之前只扫前者，存储页显示 0 B，手机系统却占用十几 GB。
 */
class LocalStorageCleanupTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun write(root: File, relative: String, bytes: Int): File =
        File(root, relative).apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(bytes) { 1 })
        }

    @Test
    fun `shared file copies are counted and cleared with downloaded media`(): Unit = runBlocking {
        val cache = tmp.newFolder("cache")
        val files = tmp.newFolder("files")
        val media = write(files, "downloaded-media/hub-a/image1/cat.png", 120)
        val shared = write(files, "shared-files/hub-a/abc123/HAPI.apk", 23_000)
        write(files, "shared-files/hub-a/def456/.part-1", 4_000)
        write(files, "hubs/hub-a/chat-history/s1.chat-history.tsv", 300)
        write(files, "diagnostics/scroll.log", 50)
        write(cache, "attachments/photo.thumb", 70)
        write(cache, "uploads/upload-pending", 900)
        val cleanup = LocalStorageCleanup(cache, files)

        val usage = cleanup.usage()
        assertEquals(2, usage.downloadsCount)
        assertEquals(23_120L, usage.downloadsBytes)
        assertEquals(70L, usage.cacheBytes)
        assertEquals(1, usage.historyCount)
        assertEquals(300L, usage.historyBytes)
        assertEquals(50L, usage.diagnosticsBytes)
        assertEquals(70L + 23_120L + 300L + 50L, usage.totalBytes)

        val listed = cleanup.downloadedFiles()
        assertEquals(setOf("cat.png", "HAPI.apk"), listed.map { it.name }.toSet())

        val (deleted, freed) = cleanup.deleteDownloaded(listed)
        assertEquals(2, deleted)
        assertEquals(23_120L, freed)
        assertFalse(media.exists())
        assertFalse(shared.exists())
        assertEquals(0, cleanup.usage().downloadsCount)
        assertEquals(0L, cleanup.usage().downloadsBytes)
    }

    @Test
    fun `clear cache removes cache targets but keeps uploads`(): Unit = runBlocking {
        val cache = tmp.newFolder("cache")
        val files = tmp.newFolder("files")
        write(cache, "hub-images/hub-a/image", 200)
        val uploads = write(cache, "uploads/upload-in-flight", 500)
        val cleanup = LocalStorageCleanup(cache, files)

        assertEquals(200L, cleanup.usage().cacheBytes)
        assertEquals(200L, cleanup.clearCache())
        assertFalse(File(cache, "hub-images").exists())
        assertEquals(true, uploads.exists())
    }
}
