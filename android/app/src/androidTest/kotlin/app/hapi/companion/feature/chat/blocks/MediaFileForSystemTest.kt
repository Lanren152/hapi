package app.hapi.companion.feature.chat.blocks

import androidx.test.platform.app.InstrumentationRegistry
import app.hapi.companion.feature.chat.ChatMedia
import app.hapi.companion.feature.files.DownloadedMediaStore
import app.hapi.protocol.chat.GeneratedImageBlock
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 点一下文件卡片时，交给系统应用的是**哪一份**（2026-10-18 曹大人：
 * 「开了自动下载，点 APK 还要等一下缓存，不是一点就能用」）。
 *
 * 病根：不管本地有没有副本，旧代码每次都把整档读出来再往 `cacheDir` 抄一份——
 * 21MB 的 APK 抄一遍就是那个「缓存一下」。有副本就该直接给副本。
 */
class MediaFileForSystemTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun block() = GeneratedImageBlock(
        id = "f-1", localId = null, createdAt = 1_000L, invokedAt = null,
        imageId = "f-1", fileName = "hapi-fix.apk",
        mimeType = "application/vnd.android.package-archive", source = null, meta = null,
    )

    private fun media(store: DownloadedMediaStore, fetches: AtomicInteger) = ChatMedia(
        imageLoader = null,
        generatedImageUrl = { null },
        fetchBytes = { fetches.incrementAndGet(); ByteArray(32) },
        mediaStore = store,
    )

    @Test fun handsOverTheDownloadedCopyWithoutFetchingAgain() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = DownloadedMediaStore(tmp.newFolder())
        store.ensureCached("f-1", "hapi-fix.apk", fetch = { ByteArray(32) })
        val fetches = AtomicInteger()

        val file = fileForSystem(context, media(store, fetches), block())

        assertEquals("有本地副本就该直接用副本", store.fileFor("f-1"), file)
        assertEquals("有副本时一次网络都不该打", 0, fetches.get())
    }

    /** 没下过的时候点开：当场下一份到本地，而且只下一次。 */
    @Test fun tappingBeforeTheAutoDownloadFinishedFetchesOnce() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = DownloadedMediaStore(tmp.newFolder())
        val fetches = AtomicInteger()

        val first = fileForSystem(context, media(store, fetches), block())
        val second = fileForSystem(context, media(store, fetches), block())

        assertEquals("第一次点开就落到本地副本里", store.fileFor("f-1"), first)
        assertEquals("第二次点开直接用副本", first, second)
        assertEquals("整档只取一次", 1, fetches.get())
    }
}
