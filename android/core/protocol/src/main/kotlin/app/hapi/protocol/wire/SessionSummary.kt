package app.hapi.protocol.wire

import kotlinx.serialization.Serializable

/**
 * Session-list row returned by `GET /api/sessions` (`SessionSummary`,
 * `shared/src/sessionSummary.ts`). Hub-computed projection of [Session]:
 * carries the version watermarks so list caches can gate structured SSE
 * patches without a detail query.
 */
@Serializable
data class SessionSummary(
    val id: String,
    val active: Boolean,
    val thinking: Boolean = false,
    val activeAt: Long = 0,
    val updatedAt: Long = 0,
    /** Session creation time (0.34+); "Sort by date created" key, null on old hubs. */
    val createdAt: Long? = null,
    /** 最后一条**用户**消息的时间（0.34 起 hub 才发）；老 hub 缺席时退回 updatedAt 排序。 */
    val lastUserMessageAt: Long? = null,
    /** 内容版本；服务端已读同步用它判断读没读到最新（0.34+）。 */
    val contentRevision: Long? = null,
    /** 服务端已读状态（0.34+）；缺席时退回本机 lastSeen。 */
    val readState: SessionReadState? = null,
    val pinned: Boolean? = null,
    val globalPinned: Boolean? = null,
    val metadata: SessionSummaryMetadata? = null,
    val metadataVersion: Long = 0,
    val agentStateVersion: Long = 0,
    val todosUpdatedAt: Long = 0,
    val todoProgress: TodoProgress? = null,
    /** Authoritative total — may exceed `pendingRequests.size` (capped at 5). */
    val pendingRequestsCount: Int = 0,
    /** `'permission'` / `'input'`, deduplicated. */
    val pendingRequestKinds: List<String> = emptyList(),
    /** Capped (≤ 5), oldest-first slice for per-row hover copy. */
    val pendingRequests: List<PendingRequest> = emptyList(),
    val backgroundTaskCount: Int = 0,
    /**
     * Hub-derived "open tool work exists in the transcript tail" (work-scoped
     * liveness, tiann/hapi#2470). True while the sweep sees a tool call that
     * started but never settled — the autonomous-round case where `thinking`
     * is false yet the agent is demonstrably working. Optional on the wire;
     * older hubs never send it.
     */
    val derivedToolWork: Boolean = false,
    val futureScheduledMessageCount: Int = 0,
    /** Epoch ms of the soonest uninvoked future scheduled message, or null. */
    val nextScheduledAt: Long? = null,
    /** Primary session-attached job (tiann/hapi#1404), or null. */
    val attachedJob: AttachedJob? = null,
    /** Watermark for versioned `attachedJob` patches; absent (older hub) gates as 0. */
    val attachedJobUpdatedAt: Long = 0,
    val model: String? = null,
    val modelReasoningEffort: String? = null,
    val effort: String? = null,
)

/** `SessionSummaryMetadata` — list-sized metadata projection. */
@Serializable
data class SessionSummaryMetadata(
    val name: String? = null,
    val path: String,
    val machineId: String? = null,
    /** Summary text only — no `updatedAt` in the list projection. */
    val summary: SummaryText? = null,
    val flavor: String? = null,
    val worktree: WorktreeMetadata? = null,
    val agentSessionId: String? = null,
    val lifecycleState: String? = null,
    val hapiMcpUrl: String? = null,
    /** 编排（2026-11-05）：直接父会话 id；根会话没有这个键。 */
    val parentSessionId: String? = null,
    /**
     * 自动化任务自动创建的工作窗口（206）：主会话列表不显示。
     * 用户手动选择的会话不带这个标记。
     */
    val routineWorkspace: Boolean = false,
    /** 创建这个例程工作窗口的日程 id；手动选择的会话没有这个键。 */
    val routineScheduleId: String? = null,
    /** 手动保护（2026-12-01）；旧 Hub 不返回时为 null。 */
    val protectedAt: Long? = null,
    /** 未确认的模型错误；列表行据此给一行提示。 */
    val lastModelError: ModelError? = null,
)

@Serializable
data class SummaryText(
    val text: String,
)

@Serializable
data class TodoProgress(
    val completed: Int,
    val total: Int,
)

/**
 * One pending request in the capped summary slice (`PendingRequest`,
 * `shared/src/sessionSummary.ts`).
 */
@Serializable
data class PendingRequest(
    val id: String,
    /** `'permission' | 'input'`. */
    val kind: String,
    val tool: String,
    /** Epoch ms when raised (hub falls back to `session.updatedAt`). */
    val since: Long,
)
