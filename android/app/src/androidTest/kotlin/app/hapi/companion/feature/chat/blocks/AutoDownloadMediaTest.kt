package app.hapi.companion.feature.chat.blocks

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.companion.feature.chat.ChatMedia
import app.hapi.companion.feature.chat.LocalChatMedia
import app.hapi.companion.feature.files.DownloadedMediaStore
import app.hapi.companion.feature.settings.ChatDisplaySettings
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.protocol.chat.GeneratedImageBlock
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 自动下载**默认开着的时候到底有没有生效**（2026-10-18 曹大人让我确认）。
 *
 * 光看代码不算数：这条从「渲染一个媒体块」出发，走到磁盘上真的多出一个文件为止。
 * 断网之后文件还能不能打开，全押在这一步上。
 */
class AutoDownloadMediaTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()

    private fun block() = GeneratedImageBlock(
        id = "img-1", localId = null, createdAt = 1_000L, invokedAt = null,
        imageId = "img-1", fileName = "chart.png", mimeType = "image/png",
        source = null, meta = null,
    )

    private fun mount(
        store: DownloadedMediaStore,
        autoDownload: Boolean,
        fetchCount: AtomicInteger = AtomicInteger(),
    ) {
        val media = ChatMedia(
            imageLoader = null,
            generatedImageUrl = { id -> "http://127.0.0.1:1/$id.png" },
            fetchBytes = { fetchCount.incrementAndGet(); ByteArray(8) },
            mediaStore = store,
        )
        compose.setContent {
            HapiTheme {
                CompositionLocalProvider(
                    LocalChatDisplay provides ChatDisplaySettings(autoDownloadFiles = autoDownload),
                    LocalChatMedia provides media,
                ) {
                    GeneratedImageBlockView(block())
                }
            }
        }
        compose.waitForIdle()
    }

    @Test fun defaultOnActuallyWritesTheFileToDisk() {
        val store = DownloadedMediaStore(tmp.newFolder())
        val fetchCount = AtomicInteger()
        mount(store, autoDownload = true, fetchCount = fetchCount)
        // 下载跑在 LaunchedEffect 的协程里，等它落盘。
        compose.waitUntil(timeoutMillis = 5_000) { store.fileFor("img-1") != null }

        val file = store.fileFor("img-1")
        assertNotNull("开着自动下载，媒体块一出现就该落盘", file)
        assertEquals("落盘的内容要和取到的一致", 8L, file!!.length())
        assertEquals("只下一次", 1, fetchCount.get())
    }

    @Test fun turningItOffWritesNothing() {
        val store = DownloadedMediaStore(tmp.newFolder())
        mount(store, autoDownload = false)
        compose.waitForIdle()
        assertNull("关掉之后一个字节都不该下", store.fileFor("img-1"))
        assertEquals(0, store.stats().count)
    }
}
