package app.hapi.protocol.wire

import kotlinx.serialization.Serializable

/**
 * Paging envelope of `GET /api/sessions/:id/messages` (`MessagesResponse.page`
 * in `shared/src/apiTypes.ts`; semantics in
 * `docs/api/client-contract/pagination.md`). Every cursor is a `(seq, at)`
 * pair — both halves always travel together.
 */
@Serializable
data class MessagesPage(
    /** `'latest' | 'before' | 'after'`. */
    val direction: String,
    val limit: Int,
    /** Server's current epoch; mismatch on `after` ⇒ [reset] latest page. */
    val epoch: Long,
    /** `true` ⇒ discard the local window, this page replaces it. */
    val reset: Boolean,
    val nextBeforeSeq: Long? = null,
    val nextBeforeAt: Long? = null,
    val nextAfterSeq: Long? = null,
    val nextAfterAt: Long? = null,
    val snapshotHeadSeq: Long? = null,
    val snapshotHeadAt: Long? = null,
    val hasMore: Boolean,
    /** Readable revision covered by this tail snapshot; absent on history pages. */
    val readThroughRevision: Long? = null,
)

/** `GET /api/sessions/:id/messages` — messages in ascending display order. */
@Serializable
data class MessagesResponse(
    val messages: List<DecryptedMessage>,
    val page: MessagesPage,
)

/**
 * Cursor block of `GET /api/sessions/:id/messages/:messageId/context`
 * (`MessageContextResponse['page']` in `shared/src/apiTypes.ts`): 上下文窗口
 * 不带 direction/limit/reset 三个键。
 */
@Serializable
data class MessageContextPage(
    val epoch: Long,
    val nextBeforeSeq: Long? = null,
    val nextBeforeAt: Long? = null,
    val snapshotHeadSeq: Long? = null,
    val snapshotHeadAt: Long? = null,
    val hasMore: Boolean,
)

/**
 * `GET /api/sessions/:id/messages/:messageId/context` — 以某条消息为中心的
 * 有界历史窗口。消息找不到时 hub 直接回裸 `null`（A4 的按 id 刷新用）。
 */
@Serializable
data class MessageContextResponse(
    val messages: List<DecryptedMessage>,
    val targetMessageId: String,
    val page: MessageContextPage,
)

/** `GET /api/sessions`. */
@Serializable
data class SessionsResponse(
    val sessions: List<SessionSummary>,
)

/** `GET /api/sessions/:id`. */
@Serializable
data class SessionResponse(
    val session: Session,
)

/** `GET /api/machines`. */
@Serializable
data class MachinesResponse(
    val machines: List<Machine>,
)

/** `POST /api/auth` success body (`AuthResponse`, `shared/src/apiTypes.ts`). */
@Serializable
data class AuthResponse(
    /** The 4-hour JWT — `Authorization: Bearer` on every `/api` request. */
    val token: String,
    val user: AuthUser,
)

@Serializable
data class AuthUser(
    val id: Long,
    val username: String? = null,
    val firstName: String? = null,
    val lastName: String? = null,
)

/**
 * `GET /health` (no auth; `hub/src/web/server.ts`). [capabilities] keys are
 * additive — unknown ones must be ignored, hence the raw-`Boolean?` shape.
 */
@Serializable
data class HubHealthResponse(
    val status: String,
    val protocolVersion: Int,
    val capabilities: HubCapabilities? = null,
)

@Serializable
data class HubCapabilities(
    val workGraph: Boolean? = null,
    val titleSuggestion: Boolean? = null,
)

/**
 * `POST /api/sessions/:id/resume` — `{type: 'success', sessionId}`. The
 * returned [sessionId] **may differ** from the id the call was made on (fresh
 * spawn superseding the old row); callers must migrate drafts + navigation.
 */
@Serializable
data class ResumeSessionResponse(
    val sessionId: String,
)

/**
 * `POST /api/sessions/:id/fork` (`ForkConversationResponseSchema`)。返回**新会话**的
 * id——发起方负责导航过去（与 [ResumeSessionResponse] 走同一条「会话被替换」通道）。
 */
@Serializable
data class ForkConversationResponse(
    val sessionId: String,
)

/**
 * `POST /api/sessions/:id/reopen` (`ReopenSessionResponseSchema`). Same
 * superseding-[sessionId] caveat as [ResumeSessionResponse].
 */
@Serializable
data class ReopenSessionResponse(
    val ok: Boolean = true,
    val sessionId: String,
    val resumed: Boolean,
    /** `'acp' | 'stream-json'` (cursor only). */
    val cursorSessionProtocol: String? = null,
)

/**
 * `DELETE /api/sessions/:id/messages/:messageId`
 * (`CancelMessageResponseSchema` — discriminated on [status]):
 * `'cancelled'` carries [localId]; `'invoked'` (too late) carries [message].
 */
@Serializable
data class CancelMessageResponse(
    val status: String,
    val localId: String? = null,
    val message: DecryptedMessage? = null,
)

@Serializable
data class RetryIndeterminateMessageResponse(
    val status: String,
    val localId: String? = null,
    val message: DecryptedMessage? = null,
)

/**
 * `POST /api/sessions/:id/messages/:messageId/steer`
 * (`SteerQueuedMessageResponseSchema` — discriminated on [status]):
 * `'steered'` → [localId]; `'invoked'` → [message]; `'failed'` → [error] + [localId].
 */
@Serializable
data class SteerQueuedMessageResponse(
    val status: String,
    val localId: String? = null,
    val message: DecryptedMessage? = null,
    val error: String? = null,
)

/**
 * `POST /api/sessions/:id/messages/queued-state` — resyncs optimistic sends
 * after reconnect (`QueuedStateResponse`, `shared/src/apiTypes.ts`).
 */
@Serializable
data class QueuedStateResponse(
    val queuedLocalIds: List<String>,
    val invokedLocalMessages: List<InvokedLocalMessage>,
    val indeterminateLocalIds: List<String> = emptyList(),
    /** Subset of [indeterminateLocalIds] still awaiting delivery confirmation (e.g. steer in flight). */
    val dispatchingLocalIds: List<String> = emptyList(),
)

@Serializable
data class InvokedLocalMessage(
    val localId: String,
    val invokedAt: Long,
)

/**
 * `POST /api/machines/:id/spawn` — discriminated on [type], **not** HTTP
 * status: a failed spawn is still HTTP 200 with `type: 'error'` + [message].
 */
@Serializable
data class SpawnResponse(
    /** `'success' | 'error'`. */
    val type: String,
    val sessionId: String? = null,
    val message: String? = null,
    /** `agent_unavailable | runner_upgrade_required | outside_workspace_roots`. */
    val code: String? = null,
    val agent: String? = null,
)

/** `GET /api/sessions/:id/slash-commands` (RPC-wrapped: check [success]). */
@Serializable
data class SlashCommandsResponse(
    val success: Boolean,
    val commands: List<SlashCommand>? = null,
    val error: String? = null,
)

@Serializable
data class SlashCommand(
    val name: String,
    val description: String? = null,
    /** `'builtin' | 'user' | 'plugin' | 'project'`. */
    val source: String,
    val content: String? = null,
    val pluginName: String? = null,
)

/** `GET /api/sessions/:id/skills` (RPC-wrapped: check [success]). */
@Serializable
data class SkillsResponse(
    val success: Boolean,
    val skills: List<SkillSummary>? = null,
    val error: String? = null,
)

@Serializable
data class SkillSummary(
    val name: String,
    val description: String? = null,
)

/** `POST /api/machines/:id/list-directory` (RPC-wrapped: check [success]). */
@Serializable
data class MachineListDirectoryResponse(
    val success: Boolean,
    val entries: List<MachineDirectoryEntry>? = null,
    val error: String? = null,
)

/** `DirectoryEntry & {isGitRepo?}` (`shared/src/apiTypes.ts`). */
@Serializable
data class MachineDirectoryEntry(
    val name: String,
    /** `'file' | 'directory' | 'other'`. */
    val type: String,
    val size: Long? = null,
    /** Epoch ms (fs mtime — may arrive fractional; see [LenientEpochMs]). */
    @Serializable(with = LenientEpochMs::class)
    val modified: Long? = null,
    val isGitRepo: Boolean? = null,
)

/** `POST /api/machines/:id/paths/exists`. */
@Serializable
data class MachinePathsExistsResponse(
    val exists: Map<String, Boolean>,
    val outsideWorkspaceRoots: List<String>? = null,
)

/** `GET /api/machines/:id/agent-availability`. */
@Serializable
data class AgentAvailabilityResponse(
    val agents: List<AgentAvailabilityEntry>,
)

@Serializable
data class AgentAvailabilityEntry(
    val agent: String,
    val available: Boolean,
    /** `not_found | invalid_configuration`. */
    val reason: String? = null,
)

/**
 * `GET /api/machines/:id/codex-models` (also the session-level twin) —
 * RPC-wrapped: check [success]. A runner that does not expose the machine RPC
 * answers 503 `{success:false, code:'rpc_target_missing'}` (surfaces as
 * [app.hapi.data.api] ApiError, not this body). Added for B-M3d (new-session
 * codex model picker); `CodexModelsResponse` in `shared/src/apiTypes.ts`.
 */
@Serializable
data class CodexModelsResponse(
    val success: Boolean,
    val models: List<CodexModelSummary>? = null,
    val error: String? = null,
)

/** `CodexModelSummary` (`shared/src/apiTypes.ts`). */
@Serializable
data class CodexModelSummary(
    val id: String,
    val displayName: String,
    val isDefault: Boolean,
    val defaultReasoningEffort: String? = null,
    val defaultServiceTier: String? = null,
    val supportedReasoningEfforts: List<String>? = null,
    /** Service tier ids advertised for this model in the current auth/plan context (e.g. `fast`). */
    val serviceTiers: List<String>? = null,
)

/** One row of the `claude` CLI's own model picker (`ClaudeModelSummary`). */
@Serializable
data class ClaudeModelSummary(
    val value: String,
    val displayName: String? = null,
    /** `[]` = no effort control; null/absent = unknown. */
    val effortLevels: List<String>? = null,
)

@Serializable
data class ClaudeModelsResponse(
    val success: Boolean,
    val availableModels: List<ClaudeModelSummary>? = null,
    val error: String? = null,
)

/** One row of `agy models` (`AgyModelSummary` in `shared/src/apiTypes.ts`). */
@Serializable
data class AgyModelSummary(
    val modelId: String,
    val name: String? = null,
)

/** `GET /api/machines/:id/agy-models` (RPC-wrapped: check [success]). */
@Serializable
data class AgyModelsResponse(
    val success: Boolean,
    val availableModels: List<AgyModelSummary>? = null,
    val error: String? = null,
)

/** One quota window of the provider an agent is wired to. */
@Serializable
data class ProviderUsageWindow(
    /** `rolling` / `weekly` / `monthly` / `5h`. */
    val id: String,
    val label: String,
    /** Remaining share of the window, 0-100. */
    val remainingPercent: Double? = null,
    /** Formatted money balance (e.g. `$12.34`) for balance-style providers. */
    val remainingText: String? = null,
    val resetsAt: String? = null,
)

/** One provider plan in the active provider's family (dashboard view). */
@Serializable
data class ProviderUsageEntry(
    val providerId: String? = null,
    val providerName: String,
    val flavor: String,
    val windows: List<ProviderUsageWindow> = emptyList(),
    val isCurrent: Boolean? = null,
    val isActive: Boolean? = null,
    val accountKey: String? = null,
)

/** `GET /api/machines/:id/provider-usage` (RPC-wrapped: check [success]). */
@Serializable
data class ProviderUsageResponse(
    val success: Boolean,
    val flavor: String? = null,
    val providerName: String? = null,
    val windows: List<ProviderUsageWindow>? = null,
    val entries: List<ProviderUsageEntry>? = null,
    val fetchedAt: String? = null,
    /** `unsupported-provider` / `not-configured` / `auth-failed` / `unavailable`. */
    val reason: String? = null,
    val error: String? = null,
)

/** `POST /api/sessions/:id/upload` (RPC-wrapped: check [success]). */
@Serializable
data class UploadFileResponse(
    val success: Boolean,
    /** Pass through as `AttachmentMetadata.path` when sending the message. */
    val path: String? = null,
    val error: String? = null,
)

/** `POST /api/sessions/:id/upload/delete` (RPC-wrapped: check [success]). */
@Serializable
data class DeleteUploadResponse(
    val success: Boolean,
    val error: String? = null,
)

/** `POST /api/voice/transcription` (the one multipart endpoint). */
@Serializable
data class TranscriptionResponse(
    val text: String,
    val language: String? = null,
)

/**
 * `GET /api/voice/transcription/providers` — only providers whose keys are
 * configured on the hub (`listConfiguredTranscriptionProviders`,
 * `shared/src/voice.ts`). Empty ⇒ dictation is unavailable. Added in B-M3ce.
 */
@Serializable
data class TranscriptionProvidersResponse(
    val providers: List<TranscriptionProviderInfo>,
)

/** `TranscriptionProviderInfo` (`shared/src/voice.ts`). */
@Serializable
data class TranscriptionProviderInfo(
    /** `openai | elevenlabs | deepgram | groq | openai-compatible | browser-local`. */
    val id: String,
    val label: String,
    /** Subset of `standard` / `realtime`; native dictation uses `standard`. */
    val modes: List<String>,
)

/**
 * `GET/PUT /api/hub-settings`（2026-11-05）。
 *
 * hub 级开关，任意已认证用户可读，只有 hub 主人能改。字段都是加法，
 * 老版本 hub 没有这条接口时客户端按“不支持”处理。
 */
@Serializable
data class HubSettingsResponse(
    val sessionSummaryContract: Boolean = false,
    val sessionSummaryInChat: Boolean = false,
    /**
     * 编排权限策略：
     * - `allow`（默认）：子会话沿用该 agent 的放行模式（Claude = bypassPermissions）。
     * - `inherit`：子会话跟随父会话当前权限模式，父会话弹授权子会话也弹。
     */
    val orchestrationPermissionMode: String = "allow",
    /**
     * 调度模式（2026-11-05）：打开后，**新启动的根会话**会拿到一段「调度模式」提示词。
     * 已打开的会话不受影响；子会话永远不进入调度模式。
     */
    val orchestrationDispatcherMode: Boolean = false,
    /**
     * 富表达输出：新会话是否注入 hapi-block 规则并开放 render_block。
     * 默认 true；老 hub 没有该字段时也按 true。
     */
    val richBlocks: Boolean = true,
)

/** 会话内容搜索的命中（0.34+）：消息 id + 角色 + 序号 + 片段。 */
@Serializable
data class SessionContentMatch(
    val messageId: String,
    /** `"user"` 或 `"assistant"`。 */
    val role: String,
    val seq: Long = 0,
    val createdAt: Long = 0,
    val snippet: String,
    val truncated: Boolean = false,
)

@Serializable
data class SessionContentMatchesResponse(
    val matches: List<SessionContentMatch> = emptyList(),
    val total: Int = 0,
    val hasPotentiallyIncompleteResults: Boolean = false,
)

/** One cross-session content-search hit (0.34+): the session plus its matched message. */
@Serializable
data class SessionContentSearchResult(
    val session: SessionSummary,
    val match: SessionContentMatch,
)

@Serializable
data class SessionContentSearchResponse(
    val results: List<SessionContentSearchResult> = emptyList(),
    val hasPotentiallyIncompleteResults: Boolean = false,
)

/**
 * `GET /api/sessions/:id/cursor-models` (`CursorModelsResponse` in
 * `shared/src/apiTypes.ts`). RPC-wrapped: check [success].
 */
@Serializable
data class CursorModelsResponse(
    val success: Boolean,
    val availableModels: List<CursorModelSummary>? = null,
    /** CLI `agent --list-models` skus; variant rows under the ACP bases. */
    val cliModelSkus: List<CursorModelSummary>? = null,
    val error: String? = null,
)

@Serializable
data class CursorModelSummary(val modelId: String, val name: String? = null)
