package app.hapi.protocol.wire

import kotlinx.serialization.Serializable

/**
 * Typed subset of the session `metadata` blob (`MetadataSchema`,
 * `shared/src/schemas.ts` — ~60 fields, most of them CLI/runner internals).
 * Only the fields a native client renders or branches on are modeled;
 * [HapiJson]'s `ignoreUnknownKeys` drops the rest on decode. This is safe
 * because clients never write metadata wholesale — mutations go through
 * dedicated REST endpoints (rename, summary, …).
 *
 * `path` and `host` are required, matching zod: the hub always writes them,
 * and the web client also fails the whole parse without them.
 */
@Serializable
data class SessionMetadata(
    val path: String,
    val host: String,
    val name: String? = null,
    val os: String? = null,
    val summary: MetadataSummary? = null,
    val machineId: String? = null,
    /** Agent flavor id (`claude`, `codex`, …) — resolve via `catalog.AgentFlavor`. */
    val flavor: String? = null,
    /** `'local' | 'remote' | 'pty'`. */
    val startingMode: String? = null,
    val lifecycleState: String? = null,
    /** 编排（2026-11-05）：直接父会话 id；根会话没有这个键。 */
    val parentSessionId: String? = null,
    /** 自动化任务自动创建的工作窗口；用户手动选择的会话不带这个标记。 */
    val routineWorkspace: Boolean = false,
    /** 创建这个例程工作窗口的日程 id。 */
    val routineScheduleId: String? = null,
    /** 手动保护（2026-12-01）：清理和删除都必须先取消保护。 */
    val protectedAt: Long? = null,
    val worktree: WorktreeMetadata? = null,
    val capabilities: SessionCapabilities? = null,
    /**
     * `MetadataSchema.conversationHistoryPoints` — 哪些用户消息是**可分叉/可回退的
     * 原生落点**（键 = messageLocalId，值恒为 true）。只有出现在这里的 localId 才
     * 能当 `POST /api/sessions/:id/fork` 的 `messageLocalId`；不在表里的消息只能
     * 从当前状态分叉。
     */
    val conversationHistoryPoints: Map<String, Boolean>? = null,
    /** 未确认的模型错误（Cursor）；hub 负责恢复提示与 bridge。 */
    val lastModelError: ModelError? = null,

    /** Loopback MCP URL when the session's CLI happy server is running. */
    val hapiMcpUrl: String? = null,
    val slashCommands: List<String>? = null,
    val tools: List<String>? = null,
    // Per-flavor agent session ids (`MetadataSchema`) — the resume handle for
    // each CLI. Needed by the `SessionSummary.agentSessionId` projection
    // (`getSummaryAgentSessionId`, `shared/src/sessionSummary.ts`).
    val claudeSessionId: String? = null,
    val codexSessionId: String? = null,
    val geminiSessionId: String? = null,
    val opencodeSessionId: String? = null,
    val grokSessionId: String? = null,
    val agySessionId: String? = null,
    val cursorSessionId: String? = null,
    val kimiSessionId: String? = null,
    val copilotSessionId: String? = null,
    val piSessionId: String? = null,
)

/** `metadata.summary` on the detail session (`{text, updatedAt}`). */
@Serializable
data class MetadataSummary(
    val text: String,
    val updatedAt: Long,
)

/** `WorktreeMetadataSchema`. */
@Serializable
data class WorktreeMetadata(
    val basePath: String,
    val branch: String,
    val name: String,
    val worktreePath: String? = null,
    val createdAt: Long? = null,
)

/** `SessionCapabilitiesSchema`. */
@Serializable
data class SessionCapabilities(
    val concurrentClients: Boolean? = null,
    val terminal: Boolean? = null,
    val conversationHistory: ConversationHistoryCapabilities? = null,
)

/** `ConversationHistoryCapabilitiesSchema`. */
@Serializable
data class ConversationHistoryCapabilities(
    val forkCurrent: Boolean? = null,
    val forkAtMessage: Boolean? = null,
    val rewindToMessage: Boolean? = null,
)
