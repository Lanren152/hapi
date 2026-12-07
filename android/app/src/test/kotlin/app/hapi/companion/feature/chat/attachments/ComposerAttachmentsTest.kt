package app.hapi.companion.feature.chat.attachments

import app.hapi.data.api.ApiError
import app.hapi.data.api.AttachmentUploadApi
import app.hapi.protocol.wire.DeleteUploadResponse
import app.hapi.protocol.wire.UploadFileResponse
import java.io.File
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

private const val SESSION = "sess-att"

/** Scriptable two-method fake for the upload seam. */
private class FakeUploadApi : AttachmentUploadApi {
    class UploadCall(val sessionId: String, val filename: String, val contentBase64: String, val mimeType: String)
    class StreamCall(val sessionId: String, val filename: String, val file: File, val mimeType: String)

    val uploads = MutableStateFlow<List<UploadCall>>(emptyList())
    val streams = MutableStateFlow<List<StreamCall>>(emptyList())
    val deletes = MutableStateFlow<List<String>>(emptyList())

    /** Results consumed per call; empty ⇒ success with a derived path. */
    val results = ArrayDeque<Result<UploadFileResponse>>()

    /** When set, uploads park here until completed (in-flight state tests). */
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun uploadFile(
        sessionId: String,
        filename: String,
        contentBase64: String,
        mimeType: String,
    ): UploadFileResponse {
        uploads.value = uploads.value + UploadCall(sessionId, filename, contentBase64, mimeType)
        gate?.await()
        val scripted = results.removeFirstOrNull()
            ?: Result.success(UploadFileResponse(success = true, path = "/uploads/$filename"))
        return scripted.getOrThrow()
    }

    override suspend fun uploadFileStreaming(
        sessionId: String,
        filename: String,
        file: File,
        mimeType: String,
        onProgress: ((Long, Long) -> Unit)?,
    ): UploadFileResponse {
        streams.value = streams.value + StreamCall(sessionId, filename, file, mimeType)
        onProgress?.invoke(50L, 100L)
        gate?.await()
        val scripted = results.removeFirstOrNull()
            ?: Result.success(UploadFileResponse(success = true, path = "/uploads/$filename"))
        return scripted.getOrThrow()
    }

    override suspend fun deleteUpload(sessionId: String, path: String): DeleteUploadResponse {
        deletes.value = deletes.value + path
        return DeleteUploadResponse(success = true)
    }
}

private fun prepared(
    id: String = "att-1",
    filename: String = "shot.jpg",
    mimeType: String = "image/jpeg",
    bytes: ByteArray = byteArrayOf(10, 20, 30),
    previewBytes: ByteArray? = byteArrayOf(1, 2),
    sourceFile: File? = null,
) = PreparedAttachment(id = id, filename = filename, mimeType = mimeType, bytes = bytes, previewBytes = previewBytes, sourceFile = sourceFile)

class ComposerAttachmentsTest {

    private fun harness(
        scope: kotlinx.coroutines.CoroutineScope,
        api: FakeUploadApi,
        diagnosticLog: (String, String) -> Unit = { _, _ -> },
    ) = ComposerAttachments(
        api = api,
        sessionId = SESSION,
        scope = scope,
        detachedCleanupScope = scope,
        diagnosticLog = diagnosticLog,
    )

    @Test
    fun `add uploads immediately with the exact base64 payload and settles Ready`() = runTest {
        val api = FakeUploadApi()
        val tray = harness(backgroundScope, api)

        tray.add(prepared(bytes = byteArrayOf(10, 20, 30)))

        val chip = tray.items.first { it.size == 1 && it[0].status == ComposerAttachmentStatus.Ready }[0]
        assertEquals("shot.jpg", chip.filename)
        assertEquals(3L, chip.sizeBytes)

        val call = api.uploads.value.single()
        assertEquals(SESSION, call.sessionId)
        assertEquals("shot.jpg", call.filename)
        assertEquals("image/jpeg", call.mimeType)
        assertEquals(Base64.getEncoder().encodeToString(byteArrayOf(10, 20, 30)), call.contentBase64)
        assertTrue(tray.allReady())
    }

    @Test
    fun `file-backed attachments stream and delete the cache source on success`() = runTest {
        val api = FakeUploadApi()
        val tray = harness(backgroundScope, api)
        val source = File.createTempFile("attachment-source-", ".bin")
        source.writeBytes(byteArrayOf(1, 2, 3, 4))
        try {
            tray.add(prepared(filename = "large.bin", mimeType = "application/octet-stream", bytes = ByteArray(0), sourceFile = source))
            val chip = tray.items.first { it.size == 1 && it[0].status == ComposerAttachmentStatus.Ready }[0]
            assertEquals(4L, chip.sizeBytes)
            assertEquals(source, api.streams.value.single().file)
            assertFalse(source.exists())
        } finally {
            source.delete()
        }
    }

    @Test
    fun `streaming upload exposes progress on the chip`() = runTest {
        val api = FakeUploadApi()
        val gate = CompletableDeferred<Unit>()
        api.gate = gate
        val tray = harness(backgroundScope, api)
        val source = File.createTempFile("attachment-progress-", ".bin")
        source.writeBytes(ByteArray(100))
        try {
            tray.add(prepared(filename = "progress.bin", mimeType = "application/octet-stream", bytes = ByteArray(0), sourceFile = source))
            val chip = tray.items.first { it.size == 1 && it[0].progress != null }[0]
            assertEquals(0.5f, chip.progress)
            gate.complete(Unit)
            tray.items.first { it.size == 1 && it[0].status == ComposerAttachmentStatus.Ready }
        } finally {
            source.delete()
        }
    }

    @Test
    fun `failed file-backed upload keeps the source for retry then cleans it`() = runTest {
        val api = FakeUploadApi()
        api.results += Result.failure(RuntimeException("boom"))
        val tray = harness(backgroundScope, api)
        val source = File.createTempFile("attachment-retry-", ".bin")
        source.writeBytes(byteArrayOf(5, 6, 7))
        try {
            tray.add(prepared(filename = "retry.bin", mimeType = "application/octet-stream", bytes = ByteArray(0), sourceFile = source))
            tray.items.first { it.size == 1 && it[0].status == ComposerAttachmentStatus.Failed }
            assertTrue(source.exists())

            tray.retry("att-1")
            tray.items.first { it.size == 1 && it[0].status == ComposerAttachmentStatus.Ready }
            assertEquals(2, api.streams.value.size)
            assertFalse(source.exists())
        } finally {
            source.delete()
        }
    }

    @Test
    fun `removing a file-backed chip mid-upload deletes the cache source`() = runTest {
        val api = FakeUploadApi()
        val gate = CompletableDeferred<Unit>()
        api.gate = gate
        val tray = harness(backgroundScope, api)
        val source = File.createTempFile("attachment-remove-", ".bin")
        source.writeBytes(byteArrayOf(8, 9))
        try {
            tray.add(prepared(filename = "remove.bin", mimeType = "application/octet-stream", bytes = ByteArray(0), sourceFile = source))
            api.streams.first { it.isNotEmpty() }
            tray.remove("att-1")
            gate.complete(Unit)
            api.deletes.first { it.isNotEmpty() }
            assertFalse(source.exists())
        } finally {
            source.delete()
        }
    }

    @Test
    fun `consume maps Ready chips to metadata with a preview data URL and clears the tray`() = runTest {
        val api = FakeUploadApi()
        val tray = harness(backgroundScope, api)
        tray.add(prepared(previewBytes = byteArrayOf(9, 9)))
        tray.items.first { it.size == 1 && it[0].status == ComposerAttachmentStatus.Ready }

        val metadata = tray.consume()!!.single()

        assertEquals("att-1", metadata.id)
        assertEquals("shot.jpg", metadata.filename)
        assertEquals("image/jpeg", metadata.mimeType)
        assertEquals(3L, metadata.size)
        assertEquals("/uploads/shot.jpg", metadata.path)
        assertEquals(AttachmentPolicy.dataUrl("image/jpeg", byteArrayOf(9, 9)), metadata.previewUrl)
        assertTrue(tray.items.first { it.isEmpty() }.isEmpty())
        assertNull(tray.consume())
    }

    @Test
    fun `upload failure settles Failed and retry re-uploads to Ready`() = runTest {
        val api = FakeUploadApi()
        api.results += Result.failure(RuntimeException("boom"))
        val tray = harness(backgroundScope, api)

        tray.add(prepared())
        tray.items.first { it.size == 1 && it[0].status == ComposerAttachmentStatus.Failed }
        assertTrue(tray.hasUnsettled())

        tray.retry("att-1")
        tray.items.first { it.size == 1 && it[0].status == ComposerAttachmentStatus.Ready }
        assertEquals(2, api.uploads.value.size)
        assertEquals(api.uploads.value[0].contentBase64, api.uploads.value[1].contentBase64)
    }

    @Test
    fun `base64 upload failure records sanitized HTTP metadata`() = runTest {
        val api = FakeUploadApi()
        api.results += Result.failure(
            ApiError(
                status = 400,
                code = "Invalid body",
                body = "{\"error\":\"Invalid body\"}",
            ),
        )
        val logs = CopyOnWriteArrayList<String>()
        val tray = harness(backgroundScope, api) { tag, message -> logs += "$tag|$message" }
        val secret = "TOP-SECRET-CONTENT".toByteArray()

        tray.add(
            prepared(
                filename = "diagnostic-中.bin",
                mimeType = "application/octet-stream",
                bytes = secret,
            ),
        )
        tray.items.first { it.size == 1 && it[0].status == ComposerAttachmentStatus.Failed }

        val line = logs.single()
        assertTrue(line.startsWith("attachment-upload|"))
        assertTrue(line.contains("status=400"))
        assertTrue(line.contains("code=Invalid body"))
        assertTrue(line.contains("body={\"error\":\"Invalid body\"}"))
        assertTrue(line.contains("filenameLength=${"diagnostic-中.bin".length}"))
        assertTrue(line.contains("mimeTypeLength=24"))
        assertTrue(line.contains("fileBytes=${secret.size.toLong()}"))
        assertTrue(line.contains("streaming=false"))
        assertTrue(line.contains("errorType=ApiError"))
        assertFalse(line.contains("TOP-SECRET-CONTENT"))
        assertFalse(line.contains(Base64.getEncoder().encodeToString(secret)))
    }

    @Test
    fun `streaming upload failure records file size and streaming mode`() = runTest {
        val api = FakeUploadApi()
        api.results += Result.failure(IllegalStateException("stream failed"))
        val logs = CopyOnWriteArrayList<String>()
        val tray = harness(backgroundScope, api) { tag, message -> logs += "$tag|$message" }
        val source = File.createTempFile("attachment-diagnostic-", ".bin")
        source.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        try {
            tray.add(
                prepared(
                    filename = "large.bin",
                    mimeType = "application/octet-stream",
                    bytes = ByteArray(0),
                    sourceFile = source,
                ),
            )
            tray.items.first { it.size == 1 && it[0].status == ComposerAttachmentStatus.Failed }

            val line = logs.single()
            assertTrue(line.contains("status=none"))
            assertTrue(line.contains("code=none"))
            assertTrue(line.contains("body=none"))
            assertTrue(line.contains("fileBytes=5"))
            assertTrue(line.contains("streaming=true"))
            assertTrue(line.contains("errorType=IllegalStateException"))
        } finally {
            source.delete()
        }
    }

    @Test
    fun `success=false responses settle Failed too`() = runTest {
        val api = FakeUploadApi()
        api.results += Result.success(UploadFileResponse(success = false, error = "disk full"))
        val tray = harness(backgroundScope, api)

        tray.add(prepared())
        tray.items.first { it.size == 1 && it[0].status == ComposerAttachmentStatus.Failed }
    }

    @Test
    fun `removing a Ready chip deletes the hub upload best-effort`() = runTest {
        val api = FakeUploadApi()
        val tray = harness(backgroundScope, api)
        tray.add(prepared())
        tray.items.first { it.size == 1 && it[0].status == ComposerAttachmentStatus.Ready }

        tray.remove("att-1")

        tray.items.first { it.isEmpty() }
        assertEquals(listOf("/uploads/shot.jpg"), api.deletes.first { it.isNotEmpty() })
    }

    @Test
    fun `removing a chip mid-upload deletes the orphan once the upload lands`() = runTest {
        val api = FakeUploadApi()
        val gate = CompletableDeferred<Unit>()
        api.gate = gate
        val tray = harness(backgroundScope, api)

        tray.add(prepared())
        api.uploads.first { it.isNotEmpty() } // upload started, parked on the gate
        tray.remove("att-1")
        tray.items.first { it.isEmpty() }
        gate.complete(Unit)

        // The late-arriving path is deleted, and the chip never reappears.
        assertEquals(listOf("/uploads/shot.jpg"), api.deletes.first { it.isNotEmpty() })
        assertTrue(tray.items.value.isEmpty())
    }

    @Test
    fun `consume takes only Ready chips and leaves unsettled ones in the tray`() = runTest {
        val api = FakeUploadApi()
        api.results += Result.failure(RuntimeException("boom"))
        val tray = harness(backgroundScope, api)
        tray.add(prepared(id = "bad", filename = "bad.bin", mimeType = "application/octet-stream", previewBytes = null))
        tray.items.first { list -> list.any { it.status == ComposerAttachmentStatus.Failed } }
        tray.add(prepared(id = "good", filename = "good.jpg"))
        tray.items.first { list -> list.any { it.id == "good" && it.status == ComposerAttachmentStatus.Ready } }

        val metadata = tray.consume()!!

        assertEquals(listOf("good"), metadata.map { it.id })
        assertEquals(listOf("bad"), tray.items.first { it.size == 1 }.map { it.id })
    }

    @Test
    fun `discardAllDetached deletes every uploaded path and empties the tray`() = runTest {
        val api = FakeUploadApi()
        val tray = harness(backgroundScope, api)
        tray.add(prepared(id = "a", filename = "a.jpg"))
        tray.add(prepared(id = "b", filename = "b.jpg"))
        tray.items.first { list -> list.size == 2 && list.all { it.status == ComposerAttachmentStatus.Ready } }

        tray.discardAllDetached()

        assertEquals(
            setOf("/uploads/a.jpg", "/uploads/b.jpg"),
            api.deletes.first { it.size == 2 }.toSet(),
        )
        // `items` is derived from the entries flow — await the propagation.
        assertTrue(tray.items.first { it.isEmpty() }.isEmpty())
    }
}
