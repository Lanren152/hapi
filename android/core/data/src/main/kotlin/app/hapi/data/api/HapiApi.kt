package app.hapi.data.api

import app.hapi.data.auth.HubUrls
import app.hapi.protocol.wire.AgentAvailabilityResponse
import app.hapi.protocol.wire.AgyModelsResponse
import app.hapi.protocol.wire.ApprovePermissionRequest
import app.hapi.protocol.wire.AuthRequest
import app.hapi.protocol.wire.AuthResponse
import app.hapi.protocol.wire.CancelMessageResponse
import app.hapi.protocol.wire.RetryIndeterminateMessageResponse
import app.hapi.protocol.wire.ClaudeModelsResponse
import app.hapi.protocol.wire.CodexModelsResponse
import app.hapi.protocol.wire.CursorModelsResponse
import app.hapi.protocol.wire.DeleteUploadRequest
import app.hapi.protocol.wire.DeleteUploadResponse
import app.hapi.protocol.wire.ForkConversationResponse
import app.hapi.protocol.wire.DenyPermissionRequest
import app.hapi.protocol.wire.FileReadResponse
import app.hapi.protocol.wire.FileSearchResponse
import app.hapi.protocol.wire.GitCommandResponse
import app.hapi.protocol.wire.HapiJson
import app.hapi.protocol.wire.HubHealthResponse
import app.hapi.protocol.wire.HubSettingsResponse
import app.hapi.protocol.wire.ProviderUsageResponse
import app.hapi.protocol.wire.ListDirectoryResponse
import app.hapi.protocol.wire.MachineListDirectoryRequest
import app.hapi.protocol.wire.MachineListDirectoryResponse
import app.hapi.protocol.wire.MachinePathsExistsRequest
import app.hapi.protocol.wire.MachinePathsExistsResponse
import app.hapi.protocol.wire.MachinesResponse
import app.hapi.protocol.wire.MessageContextResponse
import app.hapi.protocol.wire.MessagesResponse
import app.hapi.protocol.wire.QueuedStateRequest
import app.hapi.protocol.wire.QueuedStateResponse
import app.hapi.protocol.wire.RegisterDeviceRequest
import app.hapi.protocol.wire.RenameMachineRequest
import app.hapi.protocol.wire.RenameSessionRequest
import app.hapi.protocol.wire.ReopenSessionResponse
import app.hapi.protocol.wire.ResumeSessionRequest
import app.hapi.protocol.wire.ResumeSessionResponse
import app.hapi.protocol.wire.EventTrigger
import app.hapi.protocol.wire.EventTriggerResponse
import app.hapi.protocol.wire.FileTrigger
import app.hapi.protocol.wire.FileTriggerResponse
import app.hapi.protocol.wire.ScheduleUpsertRequest
import app.hapi.protocol.wire.ScheduleAliasRequest
import app.hapi.protocol.wire.ScheduleNotifyModeRequest
import app.hapi.protocol.wire.ScheduleCommandRequest
import app.hapi.protocol.wire.ScheduleRetimePayload
import app.hapi.protocol.wire.ScheduleTimePatchRequest
import app.hapi.protocol.wire.ScheduleIgnoredRequest
import app.hapi.protocol.wire.ScheduleCommandResponse
import app.hapi.protocol.wire.ScheduleCommandsResponse
import app.hapi.protocol.wire.ScheduleResponse
import app.hapi.protocol.wire.ScheduleRunsResponse
import app.hapi.protocol.wire.SchedulesResponse
import app.hapi.protocol.wire.ScratchlistEntriesResponse
import app.hapi.protocol.wire.ScratchlistEntryCreateRequest
import app.hapi.protocol.wire.ScratchlistEntryResponse
import app.hapi.protocol.wire.ScratchlistEntryUpdateRequest
import app.hapi.protocol.wire.ScratchlistLimitsResponse
import app.hapi.protocol.wire.ScratchlistUploadResponse
import app.hapi.protocol.wire.SendMessageRequest
import app.hapi.protocol.wire.SessionJobsResponse
import app.hapi.protocol.wire.SessionResponse
import app.hapi.protocol.wire.SessionsResponse
import app.hapi.protocol.wire.SetSessionPinRequest
import app.hapi.protocol.wire.SetSessionProtectedRequest
import app.hapi.protocol.wire.SkillsResponse
import app.hapi.protocol.wire.SlashCommandsResponse
import app.hapi.protocol.wire.SpawnResponse
import app.hapi.protocol.wire.SpawnSessionRequest
import app.hapi.protocol.wire.SqliteStorageUsageResponse
import app.hapi.protocol.wire.SteerQueuedMessageResponse
import app.hapi.protocol.wire.TranscriptionProvidersResponse
import app.hapi.protocol.wire.TranscriptionResponse
import app.hapi.protocol.wire.UnregisterDeviceRequest
import app.hapi.protocol.wire.UpdateSessionSummaryRequest
import app.hapi.protocol.wire.UploadFileRequest
import app.hapi.protocol.wire.UploadFileResponse
import app.hapi.protocol.wire.UsageSummaryResponse
import app.hapi.protocol.wire.VisibilityRequest
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Raw generated-image payload (`GET /api/sessions/:id/generated-images/:imageId`). */
class GeneratedImage(
    val bytes: ByteArray,
    /** `Content-Type` response header, e.g. `image/png`. */
    val mimeType: String?,
)

/** Raw scratchlist-attachment payload (`GET /api/sessions/:id/scratchlist/attachments/:attachmentId`). */
class ScratchlistAttachmentFile(
    val bytes: ByteArray,
    /** `Content-Type` response header (stored attachment metadata). */
    val mimeType: String?,
)

/**
 * Typed REST surface of one hub — plain OkHttp + kotlinx.serialization
 * ([HapiJson]), one suspend method per endpoint, all funneled through
 * [request]. Paths/queries/bodies per `docs/api/client-contract/rest.md`;
 * `web/src/api/client.ts` is the reference consumer.
 *
 * - [client] carries `AuthInterceptor` + `TokenAuthenticator` (silent 401
 *   re-auth); every `/api` method uses it.
 * - [imageClient] is [client] plus a disk `Cache` for the immutable
 *   generated-image bytes (the hub sends `ETag` + `immutable`, so OkHttp
 *   revalidates with `If-None-Match` and answers 304s from disk).
 * - [authClient] is the bare client: `POST /api/auth` (unauthenticated by
 *   definition, and must not recurse into the authenticator) and `GET /health`
 *   (outside `/api`, no auth).
 *
 * Non-2xx responses throw [ApiError]. RPC-wrapped endpoints (slash-commands,
 * skills, uploads, list-directory, spawn, …) can also fail with HTTP 200 +
 * `{success: false}` — callers must check the envelope
 * (`docs/api/client-contract/errors.md#rpc-wrapped-endpoints`).
 */
class HapiApi internal constructor(
    baseUrl: HttpUrl,
    private val client: OkHttpClient,
    private val imageClient: OkHttpClient = client,
    private val authClient: OkHttpClient = client,
) : ChatSessionApi {
    /** Public production entry point: cleartext hub origins are rejected. */
    constructor(
        hubUrl: String,
        client: OkHttpClient,
        imageClient: OkHttpClient = client,
        authClient: OkHttpClient = client,
    ) : this(
        baseUrl = requireHttpsBaseUrl(hubUrl),
        client = client,
        imageClient = imageClient,
        authClient = authClient,
    )

    private val baseUrl: HttpUrl = baseUrl.newBuilder()
        .encodedPath("/")
        .query(null)
        .fragment(null)
        .build()

    /** Normalized hub origin this instance talks to. */
    val hubUrl: String = baseUrl.toString().removeSuffix("/")

    // ---------------------------------------------------------------- core --

    /**
     * Shared transport: build → await → status check → decode. `Unit` reads
     * skip decoding (the many `{ok: true}` bodies carry no information beyond
     * 2xx). OkHttp follows the request's `Accept-Encoding: gzip` default, so
     * hub-gzipped JSON is decompressed transparently.
     */
    @Suppress("UNCHECKED_CAST")
    /**
     * 大文件上传专用客户端：几十 MB 的 base64 要连续写几十秒到几分钟，
     * 默认 60 s 读写超时会半路 SocketTimeout（2026-12-07 真机 30 MB 复现）。
     * 写不设上限，读留 10 分钟给 hub 落盘和 RPC 转发。
     */
    private val uploadClient: OkHttpClient by lazy {
        client.newBuilder()
            .writeTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS)
            .readTimeout(10, java.util.concurrent.TimeUnit.MINUTES)
            .callTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
    }

    private suspend inline fun <reified T> request(
        method: String,
        url: HttpUrl,
        body: RequestBody? = null,
        client: OkHttpClient = this.client,
    ): T {
        val request = Request.Builder().url(url).method(method, body).build()
        return client.newCall(request).await().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw ApiError.from(response.code, text)
            if (T::class == Unit::class) Unit as T else HapiJson.decodeFromString(text)
        }
    }

    /** URL builder; each segment is percent-encoded (`encodeURIComponent` twin). */
    private fun url(vararg segments: String): HttpUrl.Builder =
        baseUrl.newBuilder().apply { segments.forEach(::addPathSegment) }

    private inline fun <reified T> T.toJsonBody(): RequestBody =
        HapiJson.encodeToString(this).toRequestBody(JSON_MEDIA_TYPE)

    private fun jsonBody(element: JsonElement): RequestBody =
        element.toString().toRequestBody(JSON_MEDIA_TYPE)

    // ------------------------------------------------------ health & auth --

    /** `GET /health` — no auth, outside `/api`. */
    suspend fun health(): HubHealthResponse =
        request("GET", url("health").build(), client = authClient)

    /**
     * `POST /api/auth` — exchanges the pairing access token for a 4-hour JWT.
     * Initial pairing entry point; steady-state refresh belongs to
     * `TokenAuthenticator`. 401 here means the token was rejected (re-pair).
     */
    suspend fun authenticate(accessToken: String): AuthResponse =
        request("POST", url("api", "auth").build(), AuthRequest(accessToken).toJsonBody(), authClient)

    // ------------------------------------------------------------ sessions --

    /** `GET /api/sessions` — `order = "updatedAt"` for pure recency. */
    suspend fun getSessions(limit: Int? = null, order: String? = null): SessionsResponse {
        val target = url("api", "sessions").apply {
            limit?.let { addQueryParameter("limit", it.toString()) }
            order?.let { addQueryParameter("order", it) }
        }
        return request("GET", target.build())
    }

    /** `GET /api/sessions/:id`. */
    suspend fun getSession(sessionId: String): SessionResponse =
        request("GET", url("api", "sessions", sessionId).build())

    /**
     * `GET /api/sessions/:id/jobs` — every attached job, terminal rows
     * included. The session summary only ever carries the primary running
     * job, so a finished job is only visible here.
     */
    suspend fun getSessionJobs(sessionId: String): SessionJobsResponse =
        request("GET", url("api", "sessions", sessionId, "jobs").build())

    // ------------------------------------------------------------ schedules --

    /** `GET /api/schedules` — 服务端时钟 + 日程列表（Windows 镜像 + 手填）。 */
    suspend fun getSchedules(): SchedulesResponse =
        request("GET", url("api", "schedules").build())

    /**
     * `POST /api/schedules`（仅手填行）。
     *
     * 契约没约定响应体；按 2xx 成功处理，随后由调用方 refresh（SSE 的
     * `schedule-updated` 也会触发同一刷新）。
     */
    suspend fun createSchedule(body: ScheduleUpsertRequest): ScheduleResponse =
        request("POST", url("api", "schedules").build(), body.toJsonBody())

    /** `PATCH /api/schedules/:id`（仅手填行；整份可编辑字段提交）。 */
    suspend fun updateSchedule(scheduleId: String, body: ScheduleUpsertRequest): ScheduleResponse =
        request("PATCH", url("api", "schedules", scheduleId).build(), body.toJsonBody())

    /** `DELETE /api/schedules/:id`（仅手填行）。 */
    suspend fun deleteSchedule(scheduleId: String) {
        request<Unit>("DELETE", url("api", "schedules", scheduleId).build())
    }

    /** `PATCH /api/schedules/:id {notifyMode}` — 只改提醒方式（schema 40）。 */
    suspend fun updateScheduleNotifyMode(scheduleId: String, notifyMode: String): ScheduleResponse =
        request(
            "PATCH",
            url("api", "schedules", scheduleId).build(),
            ScheduleNotifyModeRequest(notifyMode = notifyMode).toJsonBody(),
        )

    /** `PATCH /api/schedules/:id {alias}` — 只改别名（Windows 行唯一的可写字段）。 */
    suspend fun updateScheduleAlias(scheduleId: String, alias: String): ScheduleResponse =
        request(
            "PATCH",
            url("api", "schedules", scheduleId).build(),
            ScheduleAliasRequest(alias = alias).toJsonBody(),
        )

    /** `POST /api/schedules/:id/run` — 立即运行一次（提醒或 Agent 例程）。 */
    suspend fun runSchedule(scheduleId: String) {
        // POST 必须带 body（OkHttp 拒绝 null body），hub 不读内容。
        request<Unit>("POST", url("api", "schedules", scheduleId, "run").build(), EMPTY_JSON)
    }

    /** `POST /api/schedules/:id/commands {"action":...}` — Windows 启用/停用/立即运行。 */
    suspend fun postScheduleCommand(
        scheduleId: String,
        action: String,
        payload: ScheduleRetimePayload? = null,
    ): ScheduleCommandResponse =
        request(
            "POST",
            url("api", "schedules", scheduleId, "commands").build(),
            ScheduleCommandRequest(action, payload).toJsonBody(),
        )

    /** `PATCH /api/schedules/:id {atTime, weekdays?, monthDay?}` — 手机端改时间。 */
    suspend fun updateScheduleTime(
        scheduleId: String,
        request: ScheduleTimePatchRequest,
    ): ScheduleResponse =
        request(
            "PATCH",
            url("api", "schedules", scheduleId).build(),
            request.toJsonBody(),
        )

    /** `GET /api/schedules/:id/file-trigger` — 读取文件变化触发配置。 */
    suspend fun getScheduleFileTrigger(scheduleId: String): FileTriggerResponse =
        request("GET", url("api", "schedules", scheduleId, "file-trigger").build())

    /** `PUT /api/schedules/:id/file-trigger` — upsert 文件变化触发配置。 */
    suspend fun putScheduleFileTrigger(
        scheduleId: String,
        body: FileTrigger,
    ): FileTriggerResponse =
        request(
            "PUT",
            url("api", "schedules", scheduleId, "file-trigger").build(),
            body.toJsonBody(),
        )

    /** `DELETE /api/schedules/:id/file-trigger` — 删除文件变化触发配置。 */
    suspend fun deleteScheduleFileTrigger(scheduleId: String) {
        request<Unit>("DELETE", url("api", "schedules", scheduleId, "file-trigger").build())
    }

    /** `GET /api/schedules/:id/event-trigger` — 读取事件日志触发配置。 */
    suspend fun getScheduleEventTrigger(scheduleId: String): EventTriggerResponse =
        request("GET", url("api", "schedules", scheduleId, "event-trigger").build())

    /** `PUT /api/schedules/:id/event-trigger` — upsert 事件日志触发配置。 */
    suspend fun putScheduleEventTrigger(
        scheduleId: String,
        body: EventTrigger,
    ): EventTriggerResponse =
        request(
            "PUT",
            url("api", "schedules", scheduleId, "event-trigger").build(),
            body.toJsonBody(),
        )

    /** `DELETE /api/schedules/:id/event-trigger` — 删除事件日志触发配置。 */
    suspend fun deleteScheduleEventTrigger(scheduleId: String) {
        request<Unit>("DELETE", url("api", "schedules", scheduleId, "event-trigger").build())
    }

    /** `GET /api/schedules/:id/commands?limit=` — 最近的命令记录。 */
    suspend fun getScheduleCommands(scheduleId: String, limit: Int = 20): ScheduleCommandsResponse {
        val target = url("api", "schedules", scheduleId, "commands")
            .addQueryParameter("limit", limit.toString())
        return request("GET", target.build())
    }

    /** `GET /api/schedules/:id/runs` — 最近运行历史（默认最近在前）。 */
    suspend fun getScheduleRuns(scheduleId: String): ScheduleRunsResponse =
        request("GET", url("api", "schedules", scheduleId, "runs").build())

    /**
     * `GET /api/sessions/:id/messages`. Cursors are `(seq, at)` pairs that
     * always travel together; `epoch` accompanies the `after` cursor and a
     * mismatch makes the hub answer the latest page with `reset: true`
     * (`docs/api/client-contract/pagination.md`). Parameters pass through
     * unvalidated, like the web reference — the hub 400s bad combinations.
     */
    suspend fun getMessages(
        sessionId: String,
        limit: Int? = null,
        beforeSeq: Long? = null,
        beforeAt: Long? = null,
        afterSeq: Long? = null,
        afterAt: Long? = null,
        untilSeq: Long? = null,
        untilAt: Long? = null,
        epoch: Long? = null,
    ): MessagesResponse {
        val target = url("api", "sessions", sessionId, "messages").apply {
            beforeAt?.let { addQueryParameter("beforeAt", it.toString()) }
            beforeSeq?.let { addQueryParameter("beforeSeq", it.toString()) }
            afterAt?.let { addQueryParameter("afterAt", it.toString()) }
            afterSeq?.let { addQueryParameter("afterSeq", it.toString()) }
            untilAt?.let { addQueryParameter("untilAt", it.toString()) }
            untilSeq?.let { addQueryParameter("untilSeq", it.toString()) }
            epoch?.let { addQueryParameter("epoch", it.toString()) }
            limit?.let { addQueryParameter("limit", it.toString()) }
        }
        return request("GET", target.build())
    }

    /** [MessagesApi] seam over [getMessages] — the window store's transport. */
    override suspend fun getMessages(sessionId: String, query: MessagesQuery): MessagesResponse = when (query) {
        is MessagesQuery.Latest -> getMessages(sessionId, limit = query.limit)
        is MessagesQuery.Before -> getMessages(
            sessionId,
            limit = query.limit,
            beforeSeq = query.beforeSeq,
            beforeAt = query.beforeAt,
        )
        is MessagesQuery.After -> getMessages(
            sessionId,
            limit = query.limit,
            afterSeq = query.afterSeq,
            afterAt = query.afterAt,
            untilSeq = query.untilSeq,
            untilAt = query.untilAt,
            epoch = query.epoch,
        )
    }

    /**
     * `POST /api/sessions/:id/messages` — responds `{ok: true}` only; the
     * message itself arrives via SSE (`message-received`), reconciled by
     * `localId`.
     */
    override suspend fun sendMessage(sessionId: String, message: SendMessageRequest) {
        request<Unit>("POST", url("api", "sessions", sessionId, "messages").build(), message.toJsonBody())
    }

    /**
     * `GET /api/sessions/:id/content-search?query=&limit=`（0.34+）：
     * 在所有历史消息里搜关键词，不受当前窗口限制。
     */
    suspend fun getSessionContentMatches(
        sessionId: String,
        query: String,
        limit: Int = 200,
    ): app.hapi.protocol.wire.SessionContentMatchesResponse {
        val target = url("api", "sessions", sessionId, "content-search")
            .addQueryParameter("query", query)
            .addQueryParameter("limit", limit.toString())
        return request("GET", target.build())
    }

    /**
     * `GET /api/sessions/content-search?query=&limit=`（0.34+）：
     * 跨会话搜消息内容，结果是「会话 + 命中消息 + 片段」。
     */
    suspend fun searchSessionContent(
        query: String,
        limit: Int = 50,
    ): app.hapi.protocol.wire.SessionContentSearchResponse {
        val target = url("api", "sessions", "content-search")
            .addQueryParameter("query", query)
            .addQueryParameter("limit", limit.toString())
        return request("GET", target.build())
    }

    /**
     * `PUT /api/sessions/:id/read-state`（0.34+）：把本机读到的版本写到服务端，
     * 网页和 iOS 共用同一份已读进度。`expectedVersion` 是 CAS，冲突由服务端纠正。
     */
    suspend fun putReadState(
        sessionId: String,
        request: app.hapi.protocol.wire.SessionReadStateRequest,
    ): app.hapi.protocol.wire.SessionReadStateResponse =
        request("PUT", url("api", "sessions", sessionId, "read-state").build(), request.toJsonBody())

    /** `DELETE /api/sessions/:id/messages/:messageId` — cancel a queued message. */
    override suspend fun cancelMessage(sessionId: String, messageId: String): CancelMessageResponse =
        request("DELETE", url("api", "sessions", sessionId, "messages", messageId).build())

    override suspend fun retryIndeterminateMessage(sessionId: String, messageId: String): RetryIndeterminateMessageResponse =
        request("POST", url("api", "sessions", sessionId, "messages", messageId, "retry").build(), EMPTY_JSON)

    /** `POST /api/sessions/:id/messages/:messageId/steer`. */
    override suspend fun steerMessage(sessionId: String, messageId: String): SteerQueuedMessageResponse =
        request("POST", url("api", "sessions", sessionId, "messages", messageId, "steer").build(), EMPTY_JSON)

    /** `POST /api/sessions/:id/messages/queued-state` — resync optimistic sends after reconnect. */
    override suspend fun getQueuedState(sessionId: String, localIds: List<String>): QueuedStateResponse =
        request(
            "POST",
            url("api", "sessions", sessionId, "messages", "queued-state").build(),
            QueuedStateRequest(localIds).toJsonBody(),
        )

    /**
     * `GET /api/sessions/:id/messages/:messageId/context` — 以该消息为中心的
     * 有界历史窗口；消息不 resolvable 时 hub 回裸 `null`（A4 的按 id 刷新用）。
     */
    override suspend fun getMessageContext(sessionId: String, messageId: String): MessageContextResponse? =
        request("GET", url("api", "sessions", sessionId, "messages", messageId, "context").build())

    /** `POST /api/sessions/:id/clear` — shared sessions; returns an independent root. */
    override suspend fun clearConversation(sessionId: String): ResumeSessionResponse =
        request("POST", url("api", "sessions", sessionId, "clear").build(), EMPTY_JSON)

    /**
     * `POST /api/sessions/:id/fork` — 从 [messageLocalId] 所指的用户消息**之前**
     * 分叉；为空则从当前状态分叉。409 = 会话不支持/已分叉过（原生历史不再连续）。
     */
    override suspend fun forkConversation(
        sessionId: String,
        messageLocalId: String?,
    ): ForkConversationResponse =
        request(
            "POST",
            url("api", "sessions", sessionId, "fork").build(),
            jsonBody(
                buildJsonObject {
                    messageLocalId?.takeIf { it.isNotBlank() }?.let { put("messageLocalId", it) }
                },
            ),
        )

    /** CLI validates the proposal, switches to Default, then queues implementation. */
    override suspend fun implementCodexPlan(sessionId: String, planId: String) {
        request<Unit>(
            "POST",
            url("api", "sessions", sessionId, "codex", "plan", "implement").build(),
            jsonBody(buildJsonObject { put("planId", planId) }),
        )
    }

    /** `POST /api/sessions/:id/abort` — active sessions only. */
    override suspend fun abortSession(sessionId: String) {
        request<Unit>("POST", url("api", "sessions", sessionId, "abort").build(), EMPTY_JSON)
    }

    /** `POST /api/sessions/:id/switch` — hand a terminal-controlled session to remote control. */
    suspend fun switchSession(sessionId: String) {
        request<Unit>("POST", url("api", "sessions", sessionId, "switch").build(), EMPTY_JSON)
    }

    /**
     * `POST /api/sessions/:id/resume`. The returned `sessionId` may differ
     * from [sessionId] (superseding spawn) — migrate drafts and navigation.
     */
    override suspend fun resumeSession(sessionId: String, permissionMode: String?): ResumeSessionResponse =
        request(
            "POST",
            url("api", "sessions", sessionId, "resume").build(),
            ResumeSessionRequest(permissionMode).toJsonBody(),
        )

    /** `POST /api/sessions/:id/reopen` — same superseding-id caveat as resume; 422 when metadata is incomplete. */
    suspend fun reopenSession(sessionId: String): ReopenSessionResponse =
        request("POST", url("api", "sessions", sessionId, "reopen").build(), EMPTY_JSON)

    /** `POST /api/sessions/:id/archive` — 409 for a plain inactive session. */
    suspend fun archiveSession(sessionId: String) {
        request<Unit>("POST", url("api", "sessions", sessionId, "archive").build(), EMPTY_JSON)
    }

    /** `DELETE /api/sessions/:id` — 409 while active (archive first). */
    suspend fun deleteSession(sessionId: String, deleteLocalRecords: Boolean = false) {
        val builder = url("api", "sessions", sessionId)
        if (deleteLocalRecords) builder.addQueryParameter("deleteLocalRecords", "1")
        request<Unit>("DELETE", builder.build())
    }

    /** `PATCH /api/sessions/:id` — rename (1–255 chars). */
    suspend fun renameSession(sessionId: String, name: String) {
        request<Unit>("PATCH", url("api", "sessions", sessionId).build(), RenameSessionRequest(name).toJsonBody())
    }

    /** `PATCH /api/schedules/:id {"ignored":...}` — 收纳 / 恢复（schema 42）。 */
    suspend fun updateScheduleIgnored(scheduleId: String, ignored: Boolean): ScheduleResponse =
        request(
            "PATCH",
            url("api", "schedules", scheduleId).build(),
            ScheduleIgnoredRequest(ignored = ignored).toJsonBody(),
        )

    /** `POST /api/schedules/:id/restore` — 撤销手填软删除（schema 42）。 */
    suspend fun restoreSchedule(scheduleId: String): ScheduleResponse =
        request("POST", url("api", "schedules", scheduleId, "restore").build(), EMPTY_JSON)

    /** `PATCH /api/sessions/:id/summary` (1–255 chars). */
    suspend fun updateSessionSummary(sessionId: String, text: String) {
        request<Unit>(
            "PATCH",
            url("api", "sessions", sessionId, "summary").build(),
            UpdateSessionSummaryRequest(text).toJsonBody(),
        )
    }

    /** `PUT /api/sessions/:id/pin` — mode `'none' | 'project' | 'global'`. */
    suspend fun setSessionPinMode(sessionId: String, mode: String) {
        request<Unit>("PUT", url("api", "sessions", sessionId, "pin").build(), SetSessionPinRequest(mode).toJsonBody())
    }

    /** `PUT /api/sessions/:id/protected` — manual delete/cleanup guard. */
    suspend fun setSessionProtected(sessionId: String, protectedState: Boolean) {
        request<Unit>(
            "PUT",
            url("api", "sessions", sessionId, "protected").build(),
            SetSessionProtectedRequest(protectedState).toJsonBody(),
        )
    }

    // --------------------------------------------------------- permissions --

    /**
     * `POST /api/sessions/:id/permissions/:requestId/approve`. 404 when the
     * request is no longer pending; 409 `session_inactive` on an inactive
     * session (offer Reopen).
     */
    override suspend fun approvePermission(
        sessionId: String,
        requestId: String,
        options: ApprovePermissionRequest,
    ) {
        request<Unit>(
            "POST",
            url("api", "sessions", sessionId, "permissions", requestId, "approve").build(),
            options.toJsonBody(),
        )
    }

    /** `POST /api/sessions/:id/permissions/:requestId/deny`. */
    override suspend fun denyPermission(sessionId: String, requestId: String, decision: String?) {
        request<Unit>(
            "POST",
            url("api", "sessions", sessionId, "permissions", requestId, "deny").build(),
            DenyPermissionRequest(decision).toJsonBody(),
        )
    }

    // ------------------------------------------- session config (per flavor) --
    // All respond `{ok: true}`; wrong flavor → 400, apply-failure → 409.
    // Clearing endpoints need an explicit JSON `null`, which HapiJson's
    // `explicitNulls = false` would drop from a DTO — hence raw JsonObjects.

    /** `POST /api/sessions/:id/permission-mode` — allowed set per flavor (`modes.ts`). */
    override suspend fun setPermissionMode(sessionId: String, mode: String) {
        request<Unit>(
            "POST",
            url("api", "sessions", sessionId, "permission-mode").build(),
            jsonBody(buildJsonObject { put("mode", mode) }),
        )
    }

    /** `POST /api/sessions/:id/model` — string id, or null to clear back to the agent default. */
    override suspend fun setModel(sessionId: String, model: String?) {
        setModelElement(sessionId, model?.let(::JsonPrimitive) ?: JsonNull)
    }

    /** `POST /api/sessions/:id/model` — `{model, effort}` (agy bundles effort). */
    override suspend fun setModelWithEffort(sessionId: String, model: String?, effort: String?) {
        request<Unit>(
            "POST",
            url("api", "sessions", sessionId, "model").build(),
            jsonBody(
                buildJsonObject {
                    put("model", model?.let(::JsonPrimitive) ?: JsonNull)
                    put("effort", effort?.let(::JsonPrimitive) ?: JsonNull)
                },
            ),
        )
    }

    /** `POST /api/sessions/:id/model` — `{provider, modelId}` variant (pi). */
    suspend fun setModel(sessionId: String, provider: String, modelId: String) {
        setModelElement(
            sessionId,
            buildJsonObject {
                put("provider", provider)
                put("modelId", modelId)
            },
        )
    }

    private suspend fun setModelElement(sessionId: String, model: JsonElement) {
        request<Unit>(
            "POST",
            url("api", "sessions", sessionId, "model").build(),
            jsonBody(buildJsonObject { put("model", model) }),
        )
    }

    /** `POST /api/sessions/:id/model-reasoning-effort` (codex, opencode) — null clears. */
    override suspend fun setModelReasoningEffort(sessionId: String, modelReasoningEffort: String?) {
        request<Unit>(
            "POST",
            url("api", "sessions", sessionId, "model-reasoning-effort").build(),
            jsonBody(
                buildJsonObject {
                    put("modelReasoningEffort", modelReasoningEffort?.let(::JsonPrimitive) ?: JsonNull)
                }
            ),
        )
    }

    /** `POST /api/sessions/:id/effort` (claude, grok, pi) — null clears. */
    override suspend fun setEffort(sessionId: String, effort: String?) {
        request<Unit>(
            "POST",
            url("api", "sessions", sessionId, "effort").build(),
            jsonBody(buildJsonObject { put("effort", effort?.let(::JsonPrimitive) ?: JsonNull) }),
        )
    }

    /** `POST /api/sessions/:id/service-tier` (codex) — `'fast' | 'standard'` (standard = explicit off). */
    suspend fun setServiceTier(sessionId: String, serviceTier: String) {
        request<Unit>(
            "POST",
            url("api", "sessions", sessionId, "service-tier").build(),
            jsonBody(buildJsonObject { put("serviceTier", serviceTier) }),
        )
    }

    /** `POST /api/sessions/:id/collaboration-mode` (codex) — `'default' | 'plan'`. */
    suspend fun setCollaborationMode(sessionId: String, mode: String) {
        request<Unit>(
            "POST",
            url("api", "sessions", sessionId, "collaboration-mode").build(),
            jsonBody(buildJsonObject { put("mode", mode) }),
        )
    }

    /** `POST /api/sessions/:id/copilot-agent-mode` (copilot). */
    suspend fun setCopilotAgentMode(sessionId: String, mode: String) {
        request<Unit>(
            "POST",
            url("api", "sessions", sessionId, "copilot-agent-mode").build(),
            jsonBody(buildJsonObject { put("mode", mode) }),
        )
    }

    /**
     * `GET /api/sessions/:id/codex-models` — active codex session's model
     * catalog (RPC-wrapped: check `success`; 400 on other flavors).
     */
    override suspend fun getSessionCodexModels(sessionId: String): CodexModelsResponse =
        request("GET", url("api", "sessions", sessionId, "codex-models").build())

    override suspend fun getSessionCursorModels(sessionId: String): CursorModelsResponse =
        request("GET", url("api", "sessions", sessionId, "cursor-models").build())

    override suspend fun resolveModelError(sessionId: String, eventId: String, bridge: Boolean) {
        val action = if (bridge) "bridge" else "acknowledge"
        request<Unit>(
            "POST",
            url("api", "sessions", sessionId, "model-error", action).build(),
            jsonBody(buildJsonObject { put("eventId", eventId) }),
        )
    }

    // ------------------------------------------------- commands & skills --

    /** `GET /api/sessions/:id/slash-commands` (RPC-wrapped: check `success`). */
    override suspend fun getSlashCommands(sessionId: String): SlashCommandsResponse =
        request("GET", url("api", "sessions", sessionId, "slash-commands").build())

    /** `GET /api/sessions/:id/skills` (RPC-wrapped: check `success`). */
    override suspend fun getSkills(sessionId: String): SkillsResponse =
        request("GET", url("api", "sessions", sessionId, "skills").build())

    // ------------------------------------------------------------ machines --

    /** `GET /api/machines` — online machines in the caller's namespace. */
    suspend fun getMachines(): MachinesResponse =
        request("GET", url("api", "machines").build())

    /** `PATCH /api/machines/:id` — empty [displayName] clears back to the hostname. */
    suspend fun renameMachine(machineId: String, displayName: String) {
        request<Unit>(
            "PATCH",
            url("api", "machines", machineId).build(),
            RenameMachineRequest(displayName).toJsonBody(),
        )
    }

    /**
     * `POST /api/machines/:id/spawn`. The response discriminates on `type`,
     * not HTTP status — a failed spawn is still HTTP 200 with `type: 'error'`.
     */
    suspend fun spawnSession(machineId: String, spawn: SpawnSessionRequest): SpawnResponse =
        request("POST", url("api", "machines", machineId, "spawn").build(), spawn.toJsonBody())

    /** Installed/static-configured Agents reported by the selected runner. */
    suspend fun getMachineAgentAvailability(machineId: String): AgentAvailabilityResponse =
        request("GET", url("api", "machines", machineId, "agent-availability").build())

    /** `POST /api/machines/:id/list-directory` (RPC-wrapped: check `success`). */
    suspend fun listMachineDirectory(
        machineId: String,
        path: String,
        includeHidden: Boolean = false,
    ): MachineListDirectoryResponse =
        request(
            "POST",
            url("api", "machines", machineId, "list-directory").build(),
            MachineListDirectoryRequest(path, includeHidden).toJsonBody(),
        )

    /** `POST /api/machines/:id/paths/exists` (≤ 1000 paths). */
    suspend fun checkMachinePathsExist(machineId: String, paths: List<String>): MachinePathsExistsResponse =
        request(
            "POST",
            url("api", "machines", machineId, "paths", "exists").build(),
            MachinePathsExistsRequest(paths).toJsonBody(),
        )

    /**
     * `GET /api/machines/:id/codex-models` — pre-spawn codex model catalog
     * (RPC-wrapped: check `success`). A runner without the machine RPC answers
     * 503 with code `rpc_target_missing` → [ApiError]; callers hide the picker
     * (web ref: `useCodexModels`). Added in B-M3d.
     */
    suspend fun getMachineCodexModels(machineId: String): CodexModelsResponse =
        request("GET", url("api", "machines", machineId, "codex-models").build())

    /**
     * `GET /api/machines/:id/claude-models` — the machine's actual Claude
     * `/model` catalog (RPC-wrapped: check `success`). Callers fall back to the
     * built-in presets when the runner cannot discover models.
     */
    override suspend fun getMachineClaudeModels(machineId: String): ClaudeModelsResponse =
        request("GET", url("api", "machines", machineId, "claude-models").build())

    /** `GET /api/machines/:id/agy-models` — Antigravity model catalog (RPC-wrapped). */
    override suspend fun getMachineAgyModels(machineId: String, refresh: Boolean): AgyModelsResponse {
        val builder = url("api", "machines", machineId, "agy-models")
        if (refresh) builder.addQueryParameter("refresh", "true")
        return request("GET", builder.build())
    }

    /** `GET /api/machines/:id/provider-usage` — remaining quota windows (RPC-wrapped). */
    override suspend fun getMachineProviderUsage(
        machineId: String,
        flavor: String,
        model: String?,
        force: Boolean,
        all: Boolean,
    ): ProviderUsageResponse {
        val builder = url("api", "machines", machineId, "provider-usage")
            .addQueryParameter("flavor", flavor)
        if (!model.isNullOrBlank()) builder.addQueryParameter("model", model)
        if (force) builder.addQueryParameter("force", "true")
        if (all) builder.addQueryParameter("all", "true")
        return request("GET", builder.build())
    }

    // --------------------------------------------------------- git & files --
    // RAW-stdout contract (`docs/api/client-contract/rest.md` "Git & files"):
    // the hub relays git output verbatim inside `GitCommandResponse.stdout`;
    // parsing happens client-side in `app.hapi.protocol.git`. All six are
    // RPC-wrapped — check `success` (HTTP 200 + `{success:false}` is normal).

    /** `GET /api/sessions/:id/git-status` — raw `git status --porcelain=v2 --branch` stdout. */
    suspend fun getGitStatus(sessionId: String): GitCommandResponse =
        request("GET", url("api", "sessions", sessionId, "git-status").build())

    /** `GET /api/sessions/:id/git-diff-numstat?staged=` — raw `git diff --numstat` stdout. */
    suspend fun getGitDiffNumstat(sessionId: String, staged: Boolean): GitCommandResponse {
        val target = url("api", "sessions", sessionId, "git-diff-numstat")
            .addQueryParameter("staged", staged.toString())
        return request("GET", target.build())
    }

    /** `GET /api/sessions/:id/git-diff-file?path=&staged=` — raw unified diff for one file. */
    suspend fun getGitDiffFile(sessionId: String, path: String, staged: Boolean? = null): GitCommandResponse {
        val target = url("api", "sessions", sessionId, "git-diff-file")
            .addQueryParameter("path", path)
            .apply { staged?.let { addQueryParameter("staged", it.toString()) } }
        return request("GET", target.build())
    }

    /** `GET /api/sessions/:id/file?path=` — `content` is base64; decode before display. */
    suspend fun readSessionFile(sessionId: String, path: String): FileReadResponse {
        val target = url("api", "sessions", sessionId, "file")
            .addQueryParameter("path", path)
        return request("GET", target.build())
    }

    /** `GET /api/sessions/:id/files?query=&limit=` — ripgrep-backed search (limit 1–500, default 200). */
    suspend fun searchSessionFiles(sessionId: String, query: String, limit: Int? = null): FileSearchResponse {
        val target = url("api", "sessions", sessionId, "files").apply {
            if (query.isNotEmpty()) addQueryParameter("query", query)
            limit?.let { addQueryParameter("limit", it.toString()) }
        }
        return request("GET", target.build())
    }

    /** `GET /api/sessions/:id/directory?path=` — omitted path lists the session root. */
    suspend fun listSessionDirectory(sessionId: String, path: String? = null): ListDirectoryResponse {
        val target = url("api", "sessions", sessionId, "directory").apply {
            if (!path.isNullOrEmpty()) addQueryParameter("path", path)
        }
        return request("GET", target.build())
    }

    // ---------------------------------------------------------- visibility --

    /**
     * `POST /api/visibility` — report foreground/background for the SSE
     * subscription so the hub can suppress redundant push. 404 when the
     * subscription is gone (reconnect will mint a new id).
     */
    suspend fun setVisibility(subscriptionId: String, visibility: String) {
        request<Unit>(
            "POST",
            url("api", "visibility").build(),
            VisibilityRequest(subscriptionId, visibility).toJsonBody(),
        )
    }

    // ------------------------------------------------------------- images --

    /**
     * `GET /api/sessions/:id/generated-images/:imageId` — raw bytes. Rides
     * [imageClient]'s disk cache: the image id is an immutable content
     * fingerprint doubling as the `ETag`, so revalidation is a 304 without the
     * CLI round-trip and repeat views are served from disk.
     */
    suspend fun getGeneratedImage(sessionId: String, imageId: String): GeneratedImage {
        val target = url("api", "sessions", sessionId, "generated-images", imageId).build()
        return imageClient.newCall(Request.Builder().url(target).build()).await().use { response ->
            if (!response.isSuccessful) {
                throw ApiError.from(response.code, response.body?.string().orEmpty())
            }
            GeneratedImage(
                bytes = response.body?.bytes() ?: ByteArray(0),
                mimeType = response.header("Content-Type"),
            )
        }
    }

    // ------------------------------------------------------------ uploads --

    /**
     * `POST /api/sessions/:id/upload` — JSON + base64 [contentBase64] (NOT
     * multipart), ≤ 50 MB decoded → 413. The returned `path` feeds the
     * `attachments` of send-message.
     */
    override suspend fun uploadFile(
        sessionId: String,
        filename: String,
        contentBase64: String,
        mimeType: String,
    ): UploadFileResponse =
        request(
            "POST",
            url("api", "sessions", sessionId, "upload").build(),
            UploadFileRequest(filename, contentBase64, mimeType).toJsonBody(),
        )

    /**
     * 流式版上传：`content` 字段边读文件边写 base64，内存里只留 12KB 的缓冲。
     * 几十 MB 的安装包靠这条才发得出去（旧路径要把整份 base64 拼成字符串）。
     */
    override suspend fun uploadFileStreaming(
        sessionId: String,
        filename: String,
        file: java.io.File,
        mimeType: String,
        onProgress: ((Long, Long) -> Unit)?,
    ): UploadFileResponse =
        request(
            "POST",
            url("api", "sessions", sessionId, "upload").build(),
            Base64JsonBody(filename, file, mimeType, onProgress),
            client = uploadClient,
        )

    /** `POST /api/sessions/:id/upload/delete`. */
    override suspend fun deleteUpload(sessionId: String, path: String): DeleteUploadResponse =
        request(
            "POST",
            url("api", "sessions", sessionId, "upload", "delete").build(),
            DeleteUploadRequest(path).toJsonBody(),
        )

    // ------------------------------------------------------- hub settings --
    // `GET /api/hub-settings` 任意已认证用户可读；`PUT` 只有 hub 主人能改。
    // 老版本 hub 没有这条路由（404），调用方据此认为“不支持”，把入口藏起来。

    suspend fun getHubSettings(): HubSettingsResponse =
        request("GET", url("api", "hub-settings").build())

    suspend fun updateOrchestrationPermissionMode(mode: String): HubSettingsResponse =
        request(
            "PUT",
            url("api", "hub-settings").build(),
            jsonBody(buildJsonObject { put("orchestrationPermissionMode", mode) }),
        )

    suspend fun updateOrchestrationDispatcherMode(enabled: Boolean): HubSettingsResponse =
        request(
            "PUT",
            url("api", "hub-settings").build(),
            jsonBody(buildJsonObject { put("orchestrationDispatcherMode", enabled) }),
        )

    suspend fun updateRichBlocks(enabled: Boolean): HubSettingsResponse =
        request(
            "PUT",
            url("api", "hub-settings").build(),
            jsonBody(buildJsonObject { put("richBlocks", enabled) }),
        )

    // ---------------------------------------------------- usage & storage --
    // Owner-only dashboards: both 403 unless the JWT namespace is `default`
    // (`docs/api/client-contract/rest.md#usage--storage-owner-only`).

    /**
     * `GET /api/usage/summary?range=7d|30d|all&timeZone=<IANA>` — token-usage
     * dashboard aggregates. The hub validates [timeZone] (400 when invalid)
     * and buckets `daily` by that zone's calendar days.
     */
    suspend fun getUsageSummary(range: String = "7d", timeZone: String = "UTC"): UsageSummaryResponse {
        val target = url("api", "usage", "summary")
            .addQueryParameter("range", range)
            .addQueryParameter("timeZone", timeZone)
        return request("GET", target.build())
    }

    /** `GET /api/storage/sqlite` — hub db/wal/shm file sizes. */
    suspend fun getSqliteStorageUsage(): SqliteStorageUsageResponse =
        request("GET", url("api", "storage", "sqlite").build())

    // --------------------------------------------------------- scratchlist --
    // Per-session operator notes (tiann/hapi#893, B-M4d). Mutations bump
    // `scratchlistUpdatedAt` in the session's SSE patch — a bare refetch
    // trigger for [getScratchlist]. Error codes:
    // `app.hapi.protocol.wire.ScratchlistErrorCodes`.

    /** `GET /api/sessions/:id/scratchlist` — all entries, `createdAt DESC`. */
    suspend fun getScratchlist(sessionId: String): ScratchlistEntriesResponse =
        request("GET", url("api", "sessions", sessionId, "scratchlist").build())

    /**
     * `POST /api/sessions/:id/scratchlist` — 201 with the canonical row; 200
     * when [ScratchlistEntryCreateRequest.entryId] already exists (idempotent
     * retry); 409 `scratchlist_at_cap` at 200 entries.
     */
    suspend fun createScratchlistEntry(
        sessionId: String,
        body: ScratchlistEntryCreateRequest,
    ): ScratchlistEntryResponse =
        request("POST", url("api", "sessions", sessionId, "scratchlist").build(), body.toJsonBody())

    /** `PUT /api/sessions/:id/scratchlist/:entryId` — 404 when the entry is gone. */
    suspend fun updateScratchlistEntry(
        sessionId: String,
        entryId: String,
        body: ScratchlistEntryUpdateRequest,
    ): ScratchlistEntryResponse =
        request("PUT", url("api", "sessions", sessionId, "scratchlist", entryId).build(), body.toJsonBody())

    /** `DELETE /api/sessions/:id/scratchlist/:entryId` — 404 when already gone. */
    suspend fun deleteScratchlistEntry(sessionId: String, entryId: String) {
        request<Unit>("DELETE", url("api", "sessions", sessionId, "scratchlist", entryId).build())
    }

    /** `GET /api/sessions/:id/scratchlist/limits` — attachment size/count/byte budgets. */
    suspend fun getScratchlistLimits(sessionId: String): ScratchlistLimitsResponse =
        request("GET", url("api", "sessions", sessionId, "scratchlist", "limits").build())

    /**
     * `POST /api/sessions/:id/scratchlist/upload` — JSON + base64 (NOT
     * multipart), same body shape as the CLI upload. Over
     * `limits.maxBytesPerFile` → 413 `scratchlist_attachment_too_large`.
     */
    suspend fun uploadScratchlistAttachment(
        sessionId: String,
        filename: String,
        contentBase64: String,
        mimeType: String,
    ): ScratchlistUploadResponse =
        request(
            "POST",
            url("api", "sessions", sessionId, "scratchlist", "upload").build(),
            UploadFileRequest(filename, contentBase64, mimeType).toJsonBody(),
        )

    /**
     * `GET /api/sessions/:id/scratchlist/attachments/:attachmentId` — raw
     * bytes. Rides [imageClient] (auth + disk cache) like generated images;
     * attachment content is immutable per id, so any cache hit is safe.
     */
    suspend fun getScratchlistAttachment(sessionId: String, attachmentId: String): ScratchlistAttachmentFile {
        val target = url("api", "sessions", sessionId, "scratchlist", "attachments", attachmentId).build()
        return imageClient.newCall(Request.Builder().url(target).build()).await().use { response ->
            if (!response.isSuccessful) {
                throw ApiError.from(response.code, response.body?.string().orEmpty())
            }
            ScratchlistAttachmentFile(
                bytes = response.body?.bytes() ?: ByteArray(0),
                mimeType = response.header("Content-Type"),
            )
        }
    }

    /**
     * `DELETE /api/sessions/:id/scratchlist/attachments/:attachmentId` — 409
     * `scratchlist_attachment_in_use` while an entry still references it.
     */
    suspend fun deleteScratchlistAttachment(sessionId: String, attachmentId: String) {
        request<Unit>(
            "DELETE",
            url("api", "sessions", sessionId, "scratchlist", "attachments", attachmentId).build(),
        )
    }

    // ------------------------------------------------------------- devices --

    /** `POST /api/devices/register` (upsert) — FCM contract (`native-companion-contract.md`). */
    suspend fun registerDevice(token: String, deviceId: String, pushKey: String, platform: String = "phone") {
        request<Unit>(
            "POST",
            url("api", "devices", "register").build(),
            RegisterDeviceRequest(token = token, platform = platform, deviceId = deviceId, pushKey = pushKey).toJsonBody(),
        )
    }

    /** `DELETE /api/devices/register` — call on unpair while the JWT is still valid. */
    suspend fun unregisterDevice(token: String) {
        request<Unit>(
            "DELETE",
            url("api", "devices", "register").build(),
            UnregisterDeviceRequest(token).toJsonBody(),
        )
    }

    // --------------------------------------------------------------- voice --

    /**
     * `GET /api/voice/transcription/providers` — providers whose keys are
     * configured on the hub. Dictation (B-M3ce) picks the first entry
     * supporting `standard`; an empty list means "no transcription provider
     * configured on hub".
     */
    suspend fun getTranscriptionProviders(): TranscriptionProvidersResponse =
        request("GET", url("api", "voice", "transcription", "providers").build())

    /**
     * `POST /api/voice/transcription` — the one `multipart/form-data`
     * endpoint: `file` (≤ 25 MB audio), `provider`, `mode`, optional
     * `language` (BCP-47-ish). Dictation lands in M3e; the transport helper
     * lives here with the rest of the surface.
     */
    suspend fun transcribeVoice(
        audio: ByteArray,
        filename: String,
        mimeType: String,
        provider: String,
        mode: String = "standard",
        language: String? = null,
    ): TranscriptionResponse {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", filename, audio.toRequestBody(mimeType.toMediaType()))
            .addFormDataPart("provider", provider)
            .addFormDataPart("mode", mode)
            .apply { language?.let { addFormDataPart("language", it) } }
            .build()
        return request("POST", url("api", "voice", "transcription").build(), body)
    }

    private companion object {
        fun requireHttpsBaseUrl(raw: String): HttpUrl = HubUrls.normalize(raw)
            ?.toHttpUrl()
            ?: throw IllegalArgumentException("Invalid HTTPS hub URL: $raw")

        val JSON_MEDIA_TYPE = "application/json".toMediaType()

        /** Reusable `{}` body for POSTs whose zod schema is an empty object. */
        val EMPTY_JSON: RequestBody = "{}".toRequestBody(JSON_MEDIA_TYPE)
    }
}

/** Suspends over [Call.enqueue]; cancelling the coroutine cancels the call. */
internal suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            // Close the response when the coroutine was cancelled in the
            // hand-off window, so the connection is not leaked.
            continuation.resume(response) { _, resp, _ -> resp.close() }
        }

        override fun onFailure(call: Call, e: IOException) {
            if (!continuation.isCancelled) continuation.resumeWithException(e)
        }
    })
    continuation.invokeOnCancellation { cancel() }
}

/**
 * `{"filename":…,"content":"<base64>","mimeType":…}` 的流式请求体。
 * 每 12KB 编一次 base64（3 的倍数，按块编码不会错位），最后一块自带补位。
 */
private class Base64JsonBody(
    private val filename: String,
    private val file: java.io.File,
    private val mimeType: String,
    private val onProgress: ((Long, Long) -> Unit)? = null,
) : okhttp3.RequestBody() {
    override fun contentType(): okhttp3.MediaType =
        "application/json; charset=utf-8".toMediaType()

    override fun contentLength(): Long = -1L

    override fun writeTo(sink: okio.BufferedSink) {
        sink.writeUtf8("{\"filename\":")
        sink.writeUtf8(JsonPrimitive(filename).toString())
        sink.writeUtf8(",\"content\":\"")
        val buffer = ByteArray(3 * 4096)
        val total = file.length()
        var consumed = 0L
        onProgress?.invoke(0L, total)
        file.inputStream().use { input ->
            while (true) {
                var filled = 0
                while (filled < buffer.size) {
                    val read = input.read(buffer, filled, buffer.size - filled)
                    if (read < 0) break
                    filled += read
                }
                if (filled == 0) break
                sink.writeUtf8(
                    java.util.Base64.getEncoder()
                        .encodeToString(if (filled == buffer.size) buffer else buffer.copyOf(filled)),
                )
                consumed += filled
                onProgress?.invoke(consumed, total)
                if (filled < buffer.size) break
            }
        }
        sink.writeUtf8("\",\"mimeType\":")
        sink.writeUtf8(JsonPrimitive(mimeType).toString())
        sink.writeUtf8("}")
    }
}
