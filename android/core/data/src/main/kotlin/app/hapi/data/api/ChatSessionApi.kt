package app.hapi.data.api

import app.hapi.protocol.wire.AgyModelsResponse
import app.hapi.protocol.wire.ApprovePermissionRequest
import app.hapi.protocol.wire.CancelMessageResponse
import app.hapi.protocol.wire.ClaudeModelsResponse
import app.hapi.protocol.wire.RetryIndeterminateMessageResponse
import app.hapi.protocol.wire.CodexModelsResponse
import app.hapi.protocol.wire.CursorModelsResponse
import app.hapi.protocol.wire.DeleteUploadResponse
import app.hapi.protocol.wire.ForkConversationResponse
import app.hapi.protocol.wire.ProviderUsageResponse
import app.hapi.protocol.wire.ResumeSessionResponse
import app.hapi.protocol.wire.SendMessageRequest
import app.hapi.protocol.wire.SlashCommandsResponse
import app.hapi.protocol.wire.SteerQueuedMessageResponse
import app.hapi.protocol.wire.UploadFileResponse

/**
 * Message-attachment upload seam (B-M3f). Split from [ChatSessionApi] so the
 * composer attachment controller can be tested against a two-method fake.
 */
interface AttachmentUploadApi {
    /**
     * `POST /api/sessions/:id/upload` — JSON + base64 (NOT multipart),
     * ≤ 50 MB decoded → 413. The returned `path` becomes
     * `AttachmentMetadata.path` in the send-message body.
     */
    suspend fun uploadFile(
        sessionId: String,
        filename: String,
        contentBase64: String,
        mimeType: String,
    ): UploadFileResponse

    /**
     * 同一个上传接口的**流式**版本：把文件边读边编码写进请求体，
     * 不在内存里拼整份 base64（2026-11-02：分享大 APK 闪退，就是内存被放大
     * 三四倍撑爆的）。默认实现回退到 [uploadFile]，测试替身不用改。
     */
    suspend fun uploadFileStreaming(
        sessionId: String,
        filename: String,
        file: java.io.File,
        mimeType: String,
        /** 已上传字节 / 总字节；默认实现只有开头和结尾两条。 */
        onProgress: ((Long, Long) -> Unit)? = null,
    ): UploadFileResponse {
        val total = file.length()
        onProgress?.invoke(0L, total)
        val response = uploadFile(
            sessionId,
            filename,
            java.util.Base64.getEncoder().encodeToString(file.readBytes()),
            mimeType,
        )
        onProgress?.invoke(total, total)
        return response
    }

    /** `POST /api/sessions/:id/upload/delete` — best-effort orphan cleanup. */
    suspend fun deleteUpload(sessionId: String, path: String): DeleteUploadResponse
}

/**
 * The endpoint seam the chat interaction layer (B-M3ab) drives — send /
 * queued-message actions / abort-resume / permission decisions / per-flavor
 * session config. [HapiApi] is the production implementation; ViewModel tests
 * substitute a scripted fake and assert the exact request bodies.
 *
 * Extends [MessagesApi] so one fake covers the window store's transport too,
 * and [AttachmentUploadApi] for the composer attachment flow (B-M3f).
 */
interface ChatSessionApi : MessagesApi, AttachmentUploadApi {
    /** Shared root creation; only the initiating client navigates. */
    suspend fun clearConversation(sessionId: String): ResumeSessionResponse

    /**
     * `POST /api/sessions/:id/fork` — 把一段对话复制成**新会话**，原会话不动。
     * 返回新会话 id，发起方负责导航过去。[messageLocalId] 为空 = 从当前状态分叉；
     * 给了 = 从那条用户消息之前分叉（该消息及其后回合不进子会话）。只有
     * `metadata.conversationHistoryPoints` 里有的 localId 才是合法落点。
     */
    suspend fun forkConversation(
        sessionId: String,
        messageLocalId: String? = null,
    ): ForkConversationResponse

    /** Shared Codex client action, separate from permissions. Never auto-retry an unconfirmed result. */
    suspend fun implementCodexPlan(sessionId: String, planId: String)

    /** `POST /api/sessions/:id/messages` — `{ok:true}`; the row arrives via SSE. */
    suspend fun sendMessage(sessionId: String, message: SendMessageRequest)

    /** `DELETE /api/sessions/:id/messages/:messageId` — `cancelled` or `invoked` (too late). */
    suspend fun cancelMessage(sessionId: String, messageId: String): CancelMessageResponse

    /** `POST /api/sessions/:id/messages/:messageId/retry` — explicit unknown-delivery retry. */
    suspend fun retryIndeterminateMessage(sessionId: String, messageId: String): RetryIndeterminateMessageResponse

    /** `POST /api/sessions/:id/messages/:messageId/steer` — `steered`/`invoked`/`failed`. */
    suspend fun steerMessage(sessionId: String, messageId: String): SteerQueuedMessageResponse

    /** `POST /api/sessions/:id/abort` — active sessions only, confirm-free. */
    suspend fun abortSession(sessionId: String)

    /** `POST /api/sessions/:id/resume` — the returned id may differ (superseding spawn). */
    suspend fun resumeSession(sessionId: String, permissionMode: String? = null): ResumeSessionResponse

    /** `POST .../permissions/:rid/approve`; 404 not-pending, 409 `session_inactive`. */
    suspend fun approvePermission(
        sessionId: String,
        requestId: String,
        options: ApprovePermissionRequest = ApprovePermissionRequest(),
    )

    /** `POST .../permissions/:rid/deny` — [decision] is only ever `'abort'` or absent. */
    suspend fun denyPermission(sessionId: String, requestId: String, decision: String? = null)

    /** `POST /api/sessions/:id/permission-mode` — allowed set per flavor. */
    suspend fun setPermissionMode(sessionId: String, mode: String)

    /** `POST /api/sessions/:id/model` — string id, null clears to the agent default. */
    suspend fun setModel(sessionId: String, model: String?)

    /**
     * `POST /api/sessions/:id/model` with the bundled effort field (agy):
     * Antigravity has no standalone effort route, the thinking level rides
     * along with the model id.
     */
    suspend fun setModelWithEffort(sessionId: String, model: String?, effort: String?)

    /** `POST /api/sessions/:id/effort` (claude, grok, pi) — null clears. */
    suspend fun setEffort(sessionId: String, effort: String?)

    /** `POST /api/sessions/:id/model-reasoning-effort` (codex, opencode) — null clears. */
    suspend fun setModelReasoningEffort(sessionId: String, modelReasoningEffort: String?)

    /** `GET /api/sessions/:id/codex-models` (RPC-wrapped: check `success`). */
    suspend fun getSessionCodexModels(sessionId: String): CodexModelsResponse

    /** `GET /api/sessions/:id/cursor-models` (RPC-wrapped: check `success`). */
    suspend fun getSessionCursorModels(sessionId: String): CursorModelsResponse

    /** `POST /model-error/bridge|acknowledge`；hub/CLI 拒绝时抛错。 */
    suspend fun resolveModelError(sessionId: String, eventId: String, bridge: Boolean)

    /** `GET /api/machines/:id/claude-models` (RPC-wrapped: check `success`). */
    suspend fun getMachineClaudeModels(machineId: String): ClaudeModelsResponse

    /** `GET /api/machines/:id/agy-models` (RPC-wrapped: check `success`). */
    suspend fun getMachineAgyModels(machineId: String, refresh: Boolean = false): AgyModelsResponse

    /**
     * `GET /api/machines/:id/provider-usage` (RPC-wrapped: check `success`) —
     * remaining 5h / weekly / monthly quota of the provider behind [flavor].
     * A failed read carries `reason`; the client hides the row instead of
     * showing a placeholder.
     */
    suspend fun getMachineProviderUsage(
        machineId: String,
        flavor: String,
        model: String?,
        /** Manual refresh: the CLI re-reads the live config instead of its 60s cache. */
        force: Boolean,
        /** Usage dashboard: list every plan in the provider family, not just the active one. */
        all: Boolean = false,
    ): ProviderUsageResponse

    /**
     * `GET /api/sessions/:id/slash-commands` (RPC-wrapped: check `success`) —
     * the composer's `/` autocomplete source (B-M3ce), merged with the
     * session's `metadata.slashCommands` names.
     */
    suspend fun getSlashCommands(sessionId: String): SlashCommandsResponse

    /**
     * `GET /api/sessions/:id/skills` (RPC-wrapped: check `success`) — the
     * composer's `$` autocomplete catalogue. Fetched once per picker opening.
     */
    suspend fun getSkills(sessionId: String): app.hapi.protocol.wire.SkillsResponse
}
