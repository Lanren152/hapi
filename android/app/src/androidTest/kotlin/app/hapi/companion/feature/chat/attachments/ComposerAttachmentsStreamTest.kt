package app.hapi.companion.feature.chat.attachments

import app.hapi.data.api.AttachmentUploadApi
import app.hapi.protocol.wire.DeleteUploadResponse
import app.hapi.protocol.wire.UploadFileResponse
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 大附件走**流式上传**（2026-11-02）。
 *
 * 病根：旧路径把整份内容编码成 base64 **字符串**再塞进 JSON，内存里放大三四倍；
 * 分享一个几十 MB 的 APK 直接 OOM 闪退。现在超过阈值就落临时文件、边读边编码。
 */
class ComposerAttachmentsStreamTest {
    @get:Rule val tmp = TemporaryFolder()

    private class FakeApi : AttachmentUploadApi {
        data class Stream(val filename: String, val bytes: ByteArray, val mime: String)
        val streams = MutableStateFlow<List<Stream>>(emptyList())
        val legacy = MutableStateFlow<List<String>>(emptyList())

        override suspend fun uploadFile(
            sessionId: String,
            filename: String,
            contentBase64: String,
            mimeType: String,
        ): UploadFileResponse {
            legacy.value = legacy.value + contentBase64
            return UploadFileResponse(success = true, path = "/uploads/$filename")
        }

        override suspend fun uploadFileStreaming(
            sessionId: String,
            filename: String,
            file: File,
            mimeType: String,
            onProgress: ((Long, Long) -> Unit)?,
        ): UploadFileResponse {
            streams.value = streams.value + Stream(filename, file.readBytes(), mimeType)
            return UploadFileResponse(success = true, path = "/uploads/$filename")
        }

        override suspend fun deleteUpload(sessionId: String, path: String): DeleteUploadResponse =
            DeleteUploadResponse(success = true)
    }

    @Test fun largeFilesGoThroughTheStreamingPathAndTheTempFileIsRemoved() = runBlocking {
        val api = FakeApi()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val tempDir = tmp.newFolder("uploads")
        val tray = ComposerAttachments(
            api = api,
            sessionId = "s1",
            scope = scope,
            uploadTempDir = tempDir,
            streamThresholdBytes = 8,
        )
        val payload = ByteArray(64) { it.toByte() }

        try {
            tray.add(
                PreparedAttachment(
                    id = "att-big",
                    filename = "app.apk",
                    mimeType = "application/vnd.android.package-archive",
                    bytes = payload,
                    previewBytes = null,
                ),
            )
            withTimeout(10_000) {
                tray.items.first { list -> list.any { it.status == ComposerAttachmentStatus.Ready } }
            }

            val stream = api.streams.value.single()
            assertEquals("app.apk", stream.filename)
            assertTrue("流式上传必须拿到完整字节", payload.contentEquals(stream.bytes))
            assertTrue("走流式就不该再拼整份 base64", api.legacy.value.isEmpty())
            assertTrue("临时文件要清掉", tempDir.listFiles().isNullOrEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test fun smallFilesKeepTheLegacyPath() = runBlocking {
        val api = FakeApi()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val tray = ComposerAttachments(
            api = api,
            sessionId = "s1",
            scope = scope,
            uploadTempDir = tmp.newFolder("uploads2"),
            streamThresholdBytes = 1024,
        )
        try {
            tray.add(
                PreparedAttachment(
                    id = "att-small",
                    filename = "note.txt",
                    mimeType = "text/plain",
                    bytes = byteArrayOf(1, 2, 3),
                    previewBytes = null,
                ),
            )
            withTimeout(10_000) {
                tray.items.first { list -> list.any { it.status == ComposerAttachmentStatus.Ready } }
            }
            assertEquals(1, api.legacy.value.size)
            assertTrue(api.streams.value.isEmpty())
        } finally {
            scope.cancel()
        }
    }
}
