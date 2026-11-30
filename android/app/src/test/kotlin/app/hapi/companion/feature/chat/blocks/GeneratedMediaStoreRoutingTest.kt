package app.hapi.companion.feature.chat.blocks

import app.hapi.companion.feature.chat.ChatMedia
import app.hapi.companion.feature.files.DownloadedMediaStore
import app.hapi.protocol.chat.GeneratedImageBlock
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class GeneratedMediaStoreRoutingTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun block() = GeneratedImageBlock(
        id = "f-1",
        localId = null,
        createdAt = 1_000L,
        invokedAt = null,
        imageId = "f-1",
        fileName = "hapi-fix.apk",
        mimeType = "application/vnd.android.package-archive",
        source = null,
        meta = null,
    )

    private fun media(
        store: DownloadedMediaStore,
        fetches: AtomicInteger,
    ) = ChatMedia(
        imageLoader = null,
        generatedImageUrl = { null },
        streamBytes = { _, sink, _ ->
            fetches.incrementAndGet()
            sink.write("streamed".toByteArray())
            true
        },
        mediaStore = store,
    )

    @Test fun manualOpenUsesPersistentStoreInsteadOfCache() = runBlocking {
        val store = DownloadedMediaStore(tmp.newFolder("media"))
        val fetches = AtomicInteger()
        val chatMedia = media(store, fetches)

        val first = downloadMediaToStore(chatMedia, block())
        val second = downloadMediaToStore(chatMedia, block())

        assertNotNull(first)
        assertEquals(store.fileFor("f-1"), first)
        assertEquals(first, second)
        assertEquals(1, fetches.get(), "手动打开只能拉一次，并落到持久媒体库")
        assertEquals("streamed", first!!.readText())
        store.close()
    }

    @Test fun manualOpenJoinsTheAutoDownloadInFlight() = runBlocking {
        val store = DownloadedMediaStore(tmp.newFolder("media"))
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val backgroundFetches = AtomicInteger()
        val manualFetches = AtomicInteger()

        val background = store.requestStreaming("f-1", "hapi-fix.apk") { _, sink, _ ->
            backgroundFetches.incrementAndGet()
            sink.write("background".toByteArray())
            started.complete(Unit)
            release.await()
            true
        }
        withTimeout(5_000) { started.await() }

        val manual = async { downloadMediaToStore(media(store, manualFetches), block()) }
        kotlinx.coroutines.yield()
        release.complete(Unit)
        val manualFile = manual.await()
        val backgroundFile = background.await()

        assertNotNull(manualFile)
        assertEquals(backgroundFile, manualFile)
        assertEquals(1, backgroundFetches.get())
        assertEquals(0, manualFetches.get(), "手动打开必须接上后台那一份")
        store.close()
    }
}
