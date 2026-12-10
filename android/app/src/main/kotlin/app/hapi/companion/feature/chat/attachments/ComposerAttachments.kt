package app.hapi.companion.feature.chat.attachments

import app.hapi.companion.feature.chat.DiagnosticTrace
import app.hapi.data.api.ApiError
import app.hapi.data.api.AttachmentUploadApi
import app.hapi.protocol.wire.AttachmentMetadata
import java.io.File
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A picked file after platform preparation (ContentResolver read + optional
 * image downscale): everything the upload flow needs, no Android types —
 * JVM tests feed these directly.
 */
class PreparedAttachment(
    val id: String,
    /** Display/upload filename (extension rewritten to `.jpg` when compressed). */
    val filename: String,
    val mimeType: String,
    /** The exact bytes that will upload (post-compression when applicable). */
    val bytes: ByteArray,
    /** Small JPEG thumbnail for the chip + wire `previewUrl`; null for non-images. */
    val previewBytes: ByteArray? = null,
    /** Large original copied to cache by [AttachmentPreparer]; streamed then deleted. */
    val sourceFile: File? = null,
) {
    val sizeBytes: Long get() = sourceFile?.length() ?: bytes.size.toLong()
}

/** Chip lifecycle: uploading → ready (or failed → retry/remove). */
enum class ComposerAttachmentStatus { Uploading, Ready, Failed }

/** One composer attachment chip. */
@Suppress("ArrayInDataClass")
data class ComposerAttachmentUi(
    val id: String,
    val filename: String,
    val mimeType: String,
    val sizeBytes: Long,
    /** JPEG thumbnail bytes for image picks; null renders a file glyph. */
    val previewBytes: ByteArray?,
    val status: ComposerAttachmentStatus,
    /** 流式上传进度 0..1；只有流式路径知道真实进度，小文件 base64 一次发完留 null。 */
    val progress: Float? = null,
)

/**
 * Composer attachment tray (B-M3f): upload-on-pick state machine feeding
 * `SendMessageRequest.attachments`.
 *
 * Mirrors the web `attachmentAdapter.ts` flow with mobile adjustments:
 *
 * - [add] uploads immediately (`POST upload`, JSON + base64 or streaming) and tracks the
 *   chip through [ComposerAttachmentStatus]; failures keep the payload bytes/file
 *   for [retry], successes drop them (only the small preview stays resident).
 * - [remove] deletes the uploaded file best-effort (`POST upload/delete`);
 *   removing a chip whose upload is still in flight lets the upload finish
 *   and then deletes the orphan (web `cancelledAttachmentIds` semantics).
 * - [consume] converts every Ready chip into [AttachmentMetadata] for the
 *   send body — `previewUrl` is a small JPEG data URL
 *   ([AttachmentPolicy.PREVIEW_MAX_DIMENSION]) so user bubbles render
 *   thumbnails on every client.
 * - **Drafts (v1 simplification)**: unlike the web (IndexedDB attachment
 *   drafts), attachments never persist. Leaving the chat for good discards
 *   un-sent chips via [discardAllDetached] after best-effort hub deletes;
 *   text drafts alone survive.
 * - **Inactive sessions (v1 simplification)**: the hub's upload route
 *   requires an active session, and unlike the web this tray does not
 *   resume-then-upload — a pick on an inactive session settles Failed;
 *   sending any text auto-resumes (B-M3ab), after which the chip's retry
 *   succeeds. Uploaded paths are absolute on the agent machine, so they
 *   stay readable across a resume (even one that supersedes the id).
 */
class ComposerAttachments(
    private val api: AttachmentUploadApi,
    private val sessionId: String,
    private val scope: CoroutineScope,
    /** Base64 of a whole file happens off the main thread. */
    private val encodeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    /** [discardAllDetached] launch target; null ⇒ GlobalScope (production). */
    private val detachedCleanupScope: CoroutineScope? = null,
    /** 流式上传的临时目录；null ⇒ 小文件走旧的整份 base64（测试/预览）。 */
    private val uploadTempDir: File? = null,
    /** 超过这个字节数就走流式上传（测试里调小，好用小文件验证）。 */
    private val streamThresholdBytes: Long = AttachmentPolicy.STREAM_SOURCE_THRESHOLD_BYTES,
    /** 上传失败诊断出口；默认走项目现有 DiagnosticTrace。 */
    private val diagnosticLog: (String, String) -> Unit = DiagnosticTrace::log,
    /** 传输登记（2026-12-10）：自动选线路在上传中不切速度。 */
    private val transfers: app.hapi.companion.di.TransferRegistry? = null,
) {
    private class Entry(
        val ui: ComposerAttachmentUi,
        /** Hub upload path once Ready. */
        val path: String? = null,
        /** Upload payload, retained only until the upload succeeds (retry source). */
        val bytes: ByteArray? = null,
        /** File-backed retry source for large picks. */
        val sourceFile: File? = null,
    )

    private val entries = MutableStateFlow<List<Entry>>(emptyList())
    private val uploadsInFlight = ConcurrentHashMap.newKeySet<String>()

    /** Chip states for the composer row. */
    val items: StateFlow<List<ComposerAttachmentUi>> = entries
        .map { list -> list.map { it.ui } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Convenience for send gating: chips exist and every one settled Ready. */
    fun allReady(): Boolean =
        entries.value.let { list -> list.isNotEmpty() && list.all { it.ui.status == ComposerAttachmentStatus.Ready } }

    /** True while any chip is Uploading or Failed — send must wait or resolve. */
    fun hasUnsettled(): Boolean =
        entries.value.any { it.ui.status != ComposerAttachmentStatus.Ready }

    /** Add a prepared pick to the tray and start its upload. */
    fun add(prepared: PreparedAttachment) {
        val ui = ComposerAttachmentUi(
            id = prepared.id,
            filename = prepared.filename,
            mimeType = prepared.mimeType,
            sizeBytes = prepared.sizeBytes,
            previewBytes = prepared.previewBytes,
            status = ComposerAttachmentStatus.Uploading,
        )
        entries.update { it + Entry(ui, bytes = prepared.bytes, sourceFile = prepared.sourceFile) }
        upload(prepared.id, prepared.filename, prepared.mimeType, prepared.bytes, prepared.sourceFile)
    }

    /** Failed chip tap: re-fire the upload with the retained bytes or source file. */
    fun retry(id: String) {
        var payload: Entry? = null
        entries.update { list ->
            val entry = list.firstOrNull {
                it.ui.id == id && it.ui.status == ComposerAttachmentStatus.Failed
                    && (it.bytes != null || it.sourceFile != null)
            } ?: return@update list
            payload = entry
            list.map {
                if (it.ui.id == id) Entry(it.ui.copy(status = ComposerAttachmentStatus.Uploading), bytes = it.bytes, sourceFile = it.sourceFile)
                else it
            }
        }
        val entry = payload ?: return
        upload(id, entry.ui.filename, entry.ui.mimeType, entry.bytes, entry.sourceFile)
    }

    /**
     * Drop a chip. An already-uploaded file is deleted best-effort; an
     * in-flight upload deletes its result on completion (see [upload]).
     */
    fun remove(id: String) {
        var removed: Entry? = null
        entries.update { list ->
            removed = list.firstOrNull { it.ui.id == id }
            list.filterNot { it.ui.id == id }
        }
        removed?.path?.let { path ->
            scope.launch { runCatching { api.deleteUpload(sessionId, path) } }
        }
        if (removed != null && !uploadsInFlight.contains(id)) {
            removed.sourceFile?.let { runCatching { it.delete() } }
        }
    }

    /**
     * Take every Ready chip as send metadata, clearing them from the tray
     * (unsettled chips stay put — the ViewModel guards against calling with
     * any pending, but a race can settle one to Failed in between).
     *
     * @return the metadata list, or null when nothing was ready.
     */
    fun consume(): List<AttachmentMetadata>? {
        var taken: List<Entry> = emptyList()
        entries.update { list ->
            taken = list.filter { it.ui.status == ComposerAttachmentStatus.Ready && it.path != null }
            list - taken.toSet()
        }
        if (taken.isEmpty()) return null
        return taken.map { entry ->
            AttachmentMetadata(
                id = entry.ui.id,
                filename = entry.ui.filename,
                mimeType = entry.ui.mimeType,
                size = entry.ui.sizeBytes,
                path = entry.path!!,
                previewUrl = entry.ui.previewBytes?.let { AttachmentPolicy.dataUrl("image/jpeg", it) },
            )
        }
    }

    /**
     * Leaving the chat for good (ViewModel holder `onCleared`): un-sent
     * uploads are orphans on the hub — delete them best-effort on a detached
     * scope, because the owning scope is being cancelled right after (same
     * pattern as the draft flush). Attachments are NOT part of drafts v1.
     */
    @OptIn(DelicateCoroutinesApi::class)
    fun discardAllDetached() {
        var dropped: List<Entry> = emptyList()
        entries.update { list ->
            dropped = list
            emptyList()
        }
        val paths = dropped.mapNotNull { it.path }
        val sourceFiles = dropped.mapNotNull { entry ->
            entry.sourceFile?.takeUnless { uploadsInFlight.contains(entry.ui.id) }
        }
        if (paths.isEmpty() && sourceFiles.isEmpty()) return
        (detachedCleanupScope ?: GlobalScope).launch(Dispatchers.IO) {
            paths.forEach { path -> runCatching { api.deleteUpload(sessionId, path) } }
            sourceFiles.forEach { file -> runCatching { file.delete() } }
        }
    }

    private fun logUploadRejected(
        error: String?,
        filename: String,
        mimeType: String,
        fileBytes: Long,
        streaming: Boolean,
    ) {
        runCatching {
            val body = error?.replace("\r", "\\r")?.replace("\n", "\\n")
                ?.take(MAX_UPLOAD_ERROR_BODY_CHARS) ?: "none"
            diagnosticLog(
                "attachment-upload",
                "success=false error=$body filenameLength=${filename.length} " +
                    "mimeTypeLength=${mimeType.length} fileBytes=$fileBytes streaming=$streaming",
            )
            DiagnosticTrace.flush()
        }
    }

    private fun upload(id: String, filename: String, mimeType: String, bytes: ByteArray?, sourceFile: File?) {
        if (bytes == null && sourceFile == null) return
        if (!scope.isActive) {
            sourceFile?.let { runCatching { it.delete() } }
            return
        }
        scope.launch {
            uploadsInFlight.add(id)
            val transfer = transfers?.begin()
            // 每跨过 1% 才刷一次状态，避免大文件每 12KB 触发一次重组。
            var lastPercent = -1
            val reportProgress: (Long, Long) -> Unit = { done, total ->
                if (total > 0L) {
                    val percent = (done * 100L / total).toInt().coerceIn(0, 100)
                    if (percent != lastPercent) {
                        lastPercent = percent
                        entries.update { list ->
                            list.map { entry ->
                                if (entry.ui.id != id) {
                                    entry
                                } else {
                                    Entry(
                                        entry.ui.copy(progress = percent / 100f),
                                        path = entry.path,
                                        bytes = entry.bytes,
                                        sourceFile = entry.sourceFile,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            try {
                var temp: File? = null
                val path = try {
                    when {
                        sourceFile != null -> {
                            // AttachmentPreparer already copied the large source
                            // to cache; stream it directly without a ByteArray.
                            val response = api.uploadFileStreaming(sessionId, filename, sourceFile, mimeType, reportProgress)
                            if (response.success) response.path else {
                                logUploadRejected(response.error, filename, mimeType, sourceFile.length(), true)
                                null
                            }
                        }
                        bytes != null && uploadTempDir != null && bytes.size > streamThresholdBytes -> {
                            // Legacy byte-backed large payload: spill to cache,
                            // then stream so base64 never becomes one huge String.
                            val dir = uploadTempDir.apply { mkdirs() }
                            val file = File(dir, "upload-${UUID.randomUUID()}")
                            temp = file
                            withContext(encodeDispatcher) { file.writeBytes(bytes) }
                            val response = api.uploadFileStreaming(sessionId, filename, file, mimeType, reportProgress)
                            if (response.success) response.path else {
                                logUploadRejected(response.error, filename, mimeType, file.length(), true)
                                null
                            }
                        }
                        bytes != null -> {
                            val base64 = withContext(encodeDispatcher) { Base64.getEncoder().encodeToString(bytes) }
                            val response = api.uploadFile(sessionId, filename, base64, mimeType)
                            if (response.success) response.path else {
                                logUploadRejected(response.error, filename, mimeType, bytes.size.toLong(), false)
                                null
                            }
                        }
                        else -> null
                    }
                } catch (cancellation: CancellationException) {
                    sourceFile?.let { runCatching { it.delete() } }
                    throw cancellation
                } catch (error: Throwable) {
                    // 内存不够也不许把 App 带崩：降级成「上传失败」，芯片还在、能重试。
                    val fileBytes = sourceFile?.length() ?: bytes?.size?.toLong() ?: temp?.length() ?: 0L
                    val streaming = sourceFile != null || temp != null
                    runCatching {
                        diagnosticLog(
                            "attachment-upload",
                            formatUploadFailureDiagnostic(error, filename, mimeType, fileBytes, streaming),
                        )
                        DiagnosticTrace.flush()
                    }
                    null
                } finally {
                    temp?.let { runCatching { it.delete() } }
                }

                if (path != null) sourceFile?.let { runCatching { it.delete() } }

                var applied = false
                entries.update { list ->
                    applied = list.any { it.ui.id == id }
                    if (!applied) list
                    else list.map { entry ->
                        when {
                            entry.ui.id != id -> entry
                            // Success: drop payload bytes/file — only preview stays.
                            path != null -> Entry(
                                entry.ui.copy(status = ComposerAttachmentStatus.Ready, progress = null),
                                path = path,
                            )
                            else -> Entry(
                                entry.ui.copy(status = ComposerAttachmentStatus.Failed, progress = null),
                                bytes = entry.bytes,
                                sourceFile = entry.sourceFile,
                            )
                        }
                    }
                }
                // Removed while uploading: delete the cache source and any
                // late-arriving hub orphan.
                if (!applied) {
                    sourceFile?.let { runCatching { it.delete() } }
                    if (path != null) runCatching { api.deleteUpload(sessionId, path) }
                }
            } finally {
                uploadsInFlight.remove(id)
                transfer?.end()
            }
        }
    }
}

private const val MAX_UPLOAD_ERROR_BODY_CHARS = 4096

internal fun formatUploadFailureDiagnostic(
    error: Throwable,
    filename: String,
    mimeType: String,
    fileBytes: Long,
    streaming: Boolean,
): String {
    val apiError = error as? ApiError
    val rawBody = apiError?.body
    val body = if (rawBody.isNullOrEmpty()) {
        "none"
    } else {
        val singleLine = rawBody.replace("\r", "\\r").replace("\n", "\\n")
        if (singleLine.length > MAX_UPLOAD_ERROR_BODY_CHARS) {
            singleLine.take(MAX_UPLOAD_ERROR_BODY_CHARS) + "…<truncated>"
        } else {
            singleLine
        }
    }
    return "status=${apiError?.status ?: "none"} " +
        "code=${apiError?.code ?: "none"} " +
        "body=$body " +
        "filenameLength=${filename.length} " +
        "mimeTypeLength=${mimeType.length} " +
        "fileBytes=$fileBytes " +
        "streaming=$streaming " +
        "errorType=${error::class.simpleName ?: error::class.java.name}"
}
