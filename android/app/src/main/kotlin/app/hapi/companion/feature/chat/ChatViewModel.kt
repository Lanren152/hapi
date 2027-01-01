package app.hapi.companion.feature.chat

import androidx.annotation.MainThread
import app.hapi.companion.feature.chat.attachments.ComposerAttachments
import app.hapi.companion.feature.chat.blocks.planProposalMarkdown
import app.hapi.companion.feature.chat.composer.ChatDrafts
import app.hapi.companion.feature.chat.composer.SessionMentionUi
import app.hapi.companion.feature.chat.composer.SessionMentions
import app.hapi.companion.feature.chat.composer.RecentSkills
import app.hapi.companion.feature.chat.composer.SkillSuggestion
import app.hapi.companion.feature.chat.composer.SkillSuggestions
import app.hapi.companion.feature.chat.composer.SlashCommands
import app.hapi.companion.feature.chat.composer.insertTranscript
import app.hapi.companion.feature.chat.composer.skillNameKey
import app.hapi.companion.feature.chat.share.ShareTurnSessionInfo
import app.hapi.companion.ui.markdown.MarkdownRenderCache
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.ChatBlock
import app.hapi.companion.feature.sessions.SessionListViewModel
import app.hapi.companion.feature.sessions.formatReopenError
import app.hapi.data.api.ApiError
import app.hapi.data.api.ChatSessionApi
import app.hapi.data.sse.SseEngine
import app.hapi.data.sse.SseSubscriptionKey
import app.hapi.data.sse.SyncEventRouter
import app.hapi.data.sse.SyncTargets
import app.hapi.data.store.LastSeenStore
import app.hapi.data.store.MachineListStore
import app.hapi.data.store.MessageWindowStore
import app.hapi.data.store.MessageWindowStores
import app.hapi.data.store.ChatHistoryPagingState
import app.hapi.data.store.ScratchlistCreateResult
import app.hapi.data.store.SessionDetailStore
import app.hapi.data.store.SessionScratchlist
import app.hapi.protocol.catalog.CatalogOption
import app.hapi.protocol.catalog.CursorModelCatalog
import app.hapi.protocol.catalog.CursorModelGroup
import app.hapi.protocol.catalog.ClaudeModels
import app.hapi.protocol.catalog.Flavors
import app.hapi.protocol.catalog.ModelCatalog
import app.hapi.protocol.catalog.PermissionMode
import app.hapi.protocol.catalog.PermissionModes
import app.hapi.protocol.chat.LatestUsage
import app.hapi.protocol.chat.NormalizedMessage
import app.hapi.protocol.chat.ToolGroupBlock
import app.hapi.protocol.chat.UserTextBlock
import app.hapi.protocol.chat.ToolCallBlock
import app.hapi.protocol.chat.ToolGroupingOptions
import app.hapi.protocol.chat.VisibleChatBlock
import app.hapi.protocol.chat.buildVisibleChatBlocks
import app.hapi.protocol.chat.getInputStringAny
import app.hapi.protocol.chat.normalizeDecryptedMessage
import app.hapi.protocol.chat.reduceChatBlocks
import app.hapi.protocol.window.MessageStatus
import app.hapi.protocol.window.MessageWindowState
import app.hapi.protocol.window.MessageViewMode
import app.hapi.protocol.window.OlderLoadOutcome
import app.hapi.protocol.window.WindowMessage
import app.hapi.protocol.window.asWindowMessage
import app.hapi.protocol.wire.AgentState
import app.hapi.protocol.wire.ApprovePermissionRequest
import app.hapi.protocol.wire.AttachmentMetadata
import app.hapi.protocol.wire.AgyModelSummary
import app.hapi.protocol.wire.ClaudeModelSummary
import app.hapi.protocol.wire.CodexModelSummary
import app.hapi.protocol.wire.HapiJson
import app.hapi.protocol.wire.ModelError
import app.hapi.protocol.wire.Machine
import app.hapi.protocol.wire.SendMessageRequest
import app.hapi.protocol.wire.Session
import app.hapi.protocol.wire.SessionSummary
import app.hapi.protocol.wire.SlashCommand
import app.hapi.protocol.wire.arrayOrNull
import app.hapi.protocol.wire.objOrNull
import app.hapi.protocol.wire.stringOrNull
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Chat top-bar model: title cascade + status + meta line. */
data class ChatHeaderUi(
    val title: String,
    /** "Flavor · machine · worktree/path" meta line; null when nothing known. */
    val subtitle: String?,
    /** Raw `metadata.flavor` — drives the brand icon next to the meta line. */
    val flavor: String? = null,
    /** Raw custom `metadata.name` (rename-dialog prefill; the title cascade may show more). */
    val name: String? = null,
    /** 直接母窗口 id；根会话为 null。只从 metadata.parentSessionId 推导。 */
    val parentSessionId: String? = null,
    /** 母窗口显示名；父不在列表里时退回 id 前 8 位。 */
    val parentName: String? = null,
    val active: Boolean,
    val thinking: Boolean,
    /** 后台命令数（0 = 没有）。聊天页状态条用它显示「N 个后台任务运行中」。 */
    val backgroundTaskCount: Int = 0,
)

/** Optimistic-permission UI state layered over the reduced blocks (M3b). */
enum class PermissionRowOverride {
    /** Decision POSTed; waiting for the agentState patch to settle it. */
    Resolving,

    /** The hub said the request is no longer pending (404/409) — benign. */
    AlreadyHandled,
}

/** What [ChatScreen] renders. */
/** 一条待授权请求的精简投影：审批面板展示 + 直接允许/拒绝。 */
data class PendingApprovalUi(
    val id: String,
    val tool: String,
    /** 参数摘要（命令/路径/描述），没有就为空。 */
    val preview: String?,
    val createdAt: Long?,
)

data class ChatUiState(
    val sessionId: String,
    val header: ChatHeaderUi,
    /** Raw agent flavor id (`claude`, `codex`, …); drives permission button sets. */
    val flavor: String?,
    /** Workspace root, for path display in tool cards. */
    val basePath: String?,
    val blocks: List<VisibleChatBlock>,
    /** Per-request optimistic permission state, keyed by request id. */
    val permissionOverrides: Map<String, PermissionRowOverride>,
    val hasMore: Boolean,
    val isLoadingOlder: Boolean,
    val isSyncingTail: Boolean,
    /** First sync still running and nothing (snapshot included) to show yet. */
    val isInitialLoading: Boolean,
    /** Initial load produced nothing and the last attempt failed → error state. */
    val loadFailed: Boolean,
    /** Tail sync warning — the connection/staleness banner. */
    val warning: String?,
    /** Bumps on tail-side content changes. */
    val tailRevision: Long,
    val historyVersion: Long = 0,
    val messagesVersion: Long = 0,
    val requiresLatestReset: Boolean = false,
    val processSteps: Map<String, Int> = emptyMap(),
    /**
     * Latest parent-context token usage from the reducer (web StatusBar
     * parity). Null until the first assistant message reports usage.
     */
    val latestUsage: LatestUsage? = null,
    /**
     * 运行状态面板的数据：目标 / 待办 / 子代理 / 后台终端。null = 四项都空，
     * 状态条不显示入口。
     */
    val runStatus: ChatRunStatusUi? = null,
    /**
     * Pending tool-permission / user-input requests the agent is blocked on —
     * drives the status line's "permission required" phase, exactly like the
     * web `StatusBar`.
     */
    val pendingPermissions: Int = 0,
    /**
     * 待授权请求的明细（2026-12-09）：状态条点开的审批面板直接读这里。
     * 聊天里的审批卡可能因为窗口裁剪或特殊工具（agy/MCP）没有渲染出来，
     * 面板以 `agentState.requests` 为准，永远能批。
     */
    val pendingApprovals: List<PendingApprovalUi> = emptyList(),
    /**
     * 会话分叉能力（`metadata.capabilities.conversationHistory`）——原样来自 hub，
     * **只有 supported 才会是 true，绝不做乐观假设**。决定菜单里出不出「分叉」。
     */
    val forkCurrent: Boolean = false,
    val forkAtMessage: Boolean = false,
    /**
     * 可分叉/可回退的用户消息 localId（`metadata.conversationHistoryPoints`）。
     * 不在这个集合里的消息不是原生落点，不能拿去当 `messageLocalId`。
     */
    val historyPoints: Set<String> = emptySet(),
    /** 分享回合卡片头部引用的会话信息；null 时卡片只带标题与正文。 */
    val shareTurnInfo: ShareTurnSessionInfo? = null,
    /** V4：按回合倒序聚合的过程摘要（基于未裁剪 visibleBlocks 在后台管线计算）。 */
    val turnProcesses: List<TurnProcessSummary> = emptyList(),
    /** V4：顶栏吉祥物 5 态与实时动作摘要（基于未裁剪 visibleBlocks 在后台管线计算）。 */
    val mascot: ChatMascotUiState = ChatMascotUiState(),
    /** V4.5：在后台流水线预构建好的转录行（含非阻塞片数），主线程零 CommonMark 解析。 */
    val transcriptRows: List<TranscriptItem>? = null,
    /** V4.5：在后台流水线预聚合的本会话图片列表，避免流式吐字时主线程全量扫描 blocks。 */
    val imageGallery: List<app.hapi.companion.feature.chat.blocks.ChatImageEntry>? = null,
)

/** Composer bar state (M3a). */
data class ComposerUiState(
    val text: String,
    /** A send (or its inactive-session resume) is in flight — spinner on the send button. */
    val isSending: Boolean,
    /** A turn is active: long-press send offers Steer; an empty draft shows Stop. */
    val canSteer: Boolean,
    /** Local focus intent; does not replace or send the draft. */
    val focusRequest: Long = 0,
    /**
     * 输入框当前光标位置。听写插入点要用——纯 String 的外部替换会让 Compose
     * 把光标按旧索引保留（乱跳），所以位置必须显式随状态走（2026-10-08）。
     */
    val caret: Int = 0,
)

/** One row of the queued-messages bar (uninvoked sends). */
data class QueuedRowUi(
    val id: String,
    val localId: String?,
    val text: String,
    val attachmentNames: List<String>,
    val scheduledAt: Long?,
    /**
     * Server echo has landed (`id != localId`) and no queued operation is in
     * flight — Cancel/Edit act only then (web `computeCanCancel`).
     */
    val canAct: Boolean,
    /** Steer offered: turn active, not future-scheduled, actionable. */
    val canSteer: Boolean,
    /** Native delivery outcome is unknown; show explicit retry instead of normal Steer. */
    val indeterminate: Boolean = false,
    /** Hub is still confirming delivery (steer waiting for the next tool boundary); show progress, no retry. */
    val delivering: Boolean = false,
    /**
     * 可参与「合并」（2026-10-11，web `getMergeEligibleMessages`）：立即排队、
     * 不是 indeterminate、纯文本非空。定时 / 带附件 / 扣住的留在队列里不动。
     */
    val canMerge: Boolean = false,
)

/**
 * 可合并资格（网页 `getMergeEligibleMessages` 的同口径判定）。
 *
 * 定时发送的不能合（合并会把它变成立即发送）、结果未确认的不能合（状态还没定）、
 * 带附件的不能合（合并只拼文本，附件会丢）。四条全满足才算。
 */
internal fun isMergeEligible(
    scheduledAt: Long?,
    indeterminate: Boolean,
    text: String,
    attachmentNames: List<String>,
): Boolean = scheduledAt == null &&
    !indeterminate &&
    text.isNotEmpty() &&
    attachmentNames.isEmpty()

/** 队列头「合并」按钮的门槛：**至少两条**可合并才出现（网页同款）。 */
internal fun mergeEligibleCount(rows: List<QueuedRowUi>): Int = rows.count { it.canMerge }

/** Session config sheet model (M3b switching). */
data class SessionConfigUi(
    val flavor: String?,
    val active: Boolean,
    /** Terminal-controlled sessions reject config posts with 409. */
    val controlledByUser: Boolean,
    /** Raw wire mode; may be outside [permissionModes] (render verbatim). */
    val permissionMode: String?,
    /** Catalog modes for this flavor; empty → hide the section (pi). */
    val permissionModes: List<PermissionMode>,
    val model: String?,
    /** null → hide the model section (flavor without a known catalog). */
    val modelOptions: List<CatalogOption>?,
    /** True while the codex/cursor model catalog loads (sheet shows a spinner row). */
    val modelOptionsLoading: Boolean,
    /** Cursor base → variant rows; rendered instead of [modelOptions]. */
    val cursorModelGroups: List<CursorModelGroup>? = null,
    /** Claude `effort` or codex `modelReasoningEffort`, whichever applies. */
    val effort: String?,
    /** null → hide the effort section. */
    val effortOptions: List<CatalogOption>?,
    /** Claude live catalog is being probed; built-in presets stay usable meanwhile. */
    val modelCatalogLoading: Boolean = false,
    /** Claude live catalog probe failed; built-in presets stay usable. */
    val modelCatalogFailed: Boolean = false,
    /** Remaining quota of the provider behind this flavor; Idle/Unavailable → no row. */
    val providerUsage: ProviderUsageState = ProviderUsageState.Idle,
)

/** Remaining 5h / weekly / monthly quota of the provider an agent is wired to. */
sealed interface ProviderUsageState {
    data object Idle : ProviderUsageState
    data object Loading : ProviderUsageState
    data class Loaded(
        val providerName: String?,
        val windows: List<app.hapi.protocol.wire.ProviderUsageWindow>,
        val fetchedAtMillis: Long,
    ) : ProviderUsageState

    /**
     * Read failed. [reason] is the CLI's `not-configured` / `auth-failed` /
     * `unavailable` / `unsupported-provider`; the sheet offers a retry only for
     * a provider that is configured but could not be read.
     */
    data class Unavailable(
        val reason: String?,
        val providerName: String? = null,
    ) : ProviderUsageState
}

/** One-shot side effects for the screen. */
sealed interface ChatEvent {
    /** Resume/reopen returned a different session id — renavigate to it. */
    data class SessionSuperseded(val sessionId: String) : ChatEvent

    /** The session was deleted — leave the chat screen. */
    data object SessionDeleted : ChatEvent

    /** Transient failure/notice for a snackbar (resolved to a string at the UI layer). */
    data class Notice(val notice: ChatNotice) : ChatEvent
}

/**
 * Semantic snackbar notices (B-M5a): the ViewModel stays string-free so the
 * UI layer localizes; `detail` carries server/exception text and, when
 * present, is shown verbatim (matching the previous `message ?: fallback`
 * behavior).
 */
sealed interface ChatNotice {
    data object DraftParked : ChatNotice
    data object ScratchlistFull : ChatNotice
    data object ScratchlistParkFailed : ChatNotice
    data object AttachmentsUploading : ChatNotice
    data object ScheduledNoAttachments : ChatNotice
    data object ResumeFailed : ChatNotice
    data object QueuedEditKeptDraft : ChatNotice
    data object QueuedAlreadyDelivered : ChatNotice

    /** 用户主动取消一条排队消息成功；读屏要确认结果，不能只靠提示条。 */
    data object QueuedCancelled : ChatNotice

    /** 取消时该条结果仍不明（busy）：行已按 indeterminate 还原。 */
    data object QueuedCancelHeldBusy : ChatNotice

    /** 带附件的定时消息不能改期（wire：定时发送不能带附件）。 */
    data object ScheduledRescheduleNoAttachments : ChatNotice

    /** 定时面板开太久，选中的时间已经过去。 */
    data object ScheduledTimeInvalid : ChatNotice

    /** 改期失败：旧行已取消，重发留下一条可重试的未发送消息。 */
    data object ScheduledRescheduleKept : ChatNotice

    /** 改期成功；带上新时间供界面本地化。 */
    data class ScheduledRescheduled(val atMillis: Long) : ChatNotice

    /** 合并时某条被扣住（发送结果未确认）：没并入，行已还原。 */
    data object QueuedMergeBusy : ChatNotice

    /** 重发请求返回 retry-unavailable：CLI 仍在确认，提示稍候。 */
    data object QueuedRetryPending : ChatNotice

    /** 重发时发现消息已被移除。 */
    data object QueuedMessageGone : ChatNotice
    data object PermissionAlreadyHandled : ChatNotice

    /** `DELETE` answered 409 — the session is still active (archive first). */
    data object DeleteConflictActive : ChatNotice

    data class AbortFailed(val detail: String?) : ChatNotice

    /** 模型错误的桥接/确认失败。 */
    data class ModelErrorFailed(val detail: String?) : ChatNotice
    data class RenameFailed(val detail: String?) : ChatNotice
    data class DeleteFailed(val detail: String?) : ChatNotice
    data class ReopenFailed(val detail: String?) : ChatNotice

    /** 分叉失败（409 = 原生历史已不连续 / 该 flavor 不支持历史落点）。 */
    data class ForkFailed(val detail: String?) : ChatNotice
    data class CancelQueuedFailed(val detail: String?) : ChatNotice
    data class SteerFailed(val detail: String?) : ChatNotice
    data class PermissionRequestFailed(val detail: String?) : ChatNotice
    data class ModelsLoadFailed(val detail: String?) : ChatNotice
    data class ConfigUpdateFailed(val detail: String?) : ChatNotice
}

/** A permission decision the UI can request (bodies mirror `PermissionFooter.tsx`). */
sealed interface PermissionAction {
    /** Plain allow — `{}` (claude family) or `{"decision":"approved"}` (codex family). */
    data object Allow : PermissionAction

    /** Claude: `{"allowTools":[…]}`; everyone else: `{"decision":"approved_for_session"}`. */
    data object AllowForSession : PermissionAction

    /** Claude edit tools: `{"mode":"acceptEdits"}`. */
    data object AllowAllEdits : PermissionAction

    /** Plain deny — `{}`. */
    data object Deny : PermissionAction

    /** Codex family: deny with `{"decision":"abort"}`. */
    data object Abort : PermissionAction

    /** AskUserQuestion: flat `{"<key>": ["label", …]}`. */
    data class FlatAnswers(val answers: Map<String, List<String>>) : PermissionAction

    /** request_user_input: nested `{"<fieldId>": {"answers": […]}}`. */
    data class NestedAnswers(val answers: Map<String, List<String>>) : PermissionAction
}

/**
 * Per-session chat state machine. The M2 read-only slice (SSE pipe + window +
 * pipeline, see below) plus the B-M3ab interaction layer:
 *
 * - **Composer** ([composer]/[setComposerText]/[sendMessage]): optimistic send
 *   (`appendOptimistic` → POST → status settle), queue-by-default with an
 *   explicit steer intent, failed rows retried via [retryFailedMessage];
 *   `session_inactive` (409) auto-resumes once and retries, following a
 *   superseding session id with a window seed + draft move +
 *   [ChatEvent.SessionSuperseded]. Drafts persist per session via [ChatDrafts].
 * - **Queued bar** ([queuedRows]): uninvoked sends with Cancel (DELETE,
 *   invoked-race ingested), Edit (cancel + prefill) and Steer (POST steer).
 * - **Permissions** ([resolvePermission]): flavor-exact approve/deny bodies,
 *   optimistic [PermissionRowOverride]s settled by the agentState patch.
 * - **Config** ([config]/[setPermissionMode]/[setModel]/[setEffort]): catalog
 *   pickers with optimistic detail updates, rolled back to server truth on
 *   error; codex model catalog fetched per session ([loadModelOptions]).
 *
 * B-M3f adds:
 * - **Attachments** ([attachments], a [ComposerAttachments] tray): picks are
 *   prepared by the screen (ContentResolver read + image downscale) and
 *   uploaded immediately; [sendMessage] refuses while any chip is unsettled,
 *   then rides the Ready set as `SendMessageRequest.attachments` — the
 *   optimistic row carries them so the user bubble shows thumbnails at once,
 *   and [retryFailedMessage] re-extracts them from the row's wire content.
 *   Attachments are NOT part of drafts (v1 simplification vs the web's
 *   IndexedDB attachment drafts): leaving the chat for good
 *   ([discardAttachments], holder `onCleared`) drops un-sent chips after a
 *   best-effort hub delete.
 *
 * B-M3ce adds:
 * - **Slash commands** ([slashSuggestions]/[selectSlashCommand]): `/token`
 *   composer input opens the dropdown; sources = `metadata.slashCommands`
 *   names + the lazily-fetched `GET /slash-commands` list (RPC wins dedupe).
 * - **Dictation hand-off** ([appendDictatedText]): the screen-owned
 *   `DictationController` emits transcripts; they append via `appendTranscript`.
 * - **Session ops** ([renameSession]/[deleteSession]/[reopenSession]):
 *   store-optimistic rename, delete (409-aware) with [ChatEvent.SessionDeleted],
 *   reopen reusing the supersede path (window seed + draft move +
 *   [ChatEvent.SessionSuperseded]) and [formatReopenError] for 422s.
 *
 * M2 core (unchanged): owns the session-scope SSE subscription while
 * [start]ed (dual-subscription model: `HubGraph` owns the global pipe) and
 * routes engine events into the shared [SyncTargets]; opens the
 * [MessageWindowStore], activates it, tail-syncs and reconciles queued state;
 * runs the normalize → reduce → toolGroups pipeline over the window + the
 * detail's `agentState` on [pipelineDispatcher], throttled to one run per
 * [pipelineIntervalMs]; stamps the [LastSeenStore] watermark.
 *
 * Plain constructor — JVM tests drive it with fake stores and a scripted
 * transport; Navigation hosts it behind a lifecycle-aware holder.
 */
class ChatViewModel(
    val sessionId: String,
    private val api: ChatSessionApi,
    private val sessionStore: SessionDetailStore,
    private val machineStore: MachineListStore,
    private val lastSeenStore: LastSeenStore,
    /** 把已读上报服务端（0.34+）；null = 测试或老 hub，只记本机。 */
    private val markRead: (suspend (String, Long, Long) -> Unit)? = null,
    /** 手动标未读（0.34+）；null = 测试或老 hub，只记本机。 */
    private val markUnread: (suspend (String, Long) -> Unit)? = null,
    /** 全库内容搜索（0.34+）；null = 测试或老 hub。 */
    private val remoteContentSearch: (suspend (String) -> List<app.hapi.protocol.wire.SessionContentMatch>)? = null,
    /** Parent 头缓存（2026-11-06）；null = 测试/预览。 */
    private val parentStampStore: app.hapi.data.store.ParentStampStore? = null,
    /** 缓存作用域（hub origin）。 */
    private val hubKey: String = "",
    private val messageWindows: MessageWindowStores,
    private val snapshotCache: ChatUiSnapshotCache? = null,
    private val sseEngine: SseEngine,
    syncTargets: SyncTargets,
    private val scope: CoroutineScope,
    private val drafts: ChatDrafts? = null,
    /** null ⇒ scratchlist UI hidden (badge, park) — tests/previews without a store. */
    private val scratchlist: SessionScratchlist? = null,
    /** 最近用过的技能（`$` 补全排序）；null = 测试/预览，不记忆。 */
    private val recentSkills: RecentSkills? = null,
    /** 聊天记录索引的落盘；null = 测试/预览，只在内存里。 */
    private val historyIndexStore: ChatHistoryIndexStore? = null,
    /** 大附件流式上传的临时目录；null = 测试/预览，走整份 base64。 */
    private val uploadTempDir: java.io.File? = null,
    /** 读会话工作区文件（artifact 卡片的下载按钮）；null = 测试/预览。 */
    private val readSessionFile: (suspend (String) -> app.hapi.protocol.wire.FileReadResponse?)? = null,
    /** 传输登记（2026-12-10）：上传中不切线路，速度切换让路。 */
    private val transfers: app.hapi.companion.di.TransferRegistry? = null,
    private val pipelineDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val pipelineIntervalMs: Long = PIPELINE_INTERVAL_MS,
    private val draftSaveDebounceMs: Long = DRAFT_SAVE_DEBOUNCE_MS,
    private val now: () -> Long = System::currentTimeMillis,
    /** Web `makeClientSideId('local')` twin; injectable for deterministic tests. */
    private val localIdGenerator: () -> String = { "local-${UUID.randomUUID()}" },
    /** Serialized UI event loop; JVM tests inject their UI dispatcher. */
    uiDispatcher: CoroutineDispatcher = Dispatchers.Main,
) {
    /** Hub origin this session talks to; file cards use it to stay on LAN/Tailscale. */
    val hubUrl: String get() = hubKey

    // The holder's scope is a Default worker scope, NOT the coordinator's
    // executor. Share its lifetime, but serialize all history/lifecycle state
    // with Compose callbacks. Use queued Main (not Main.immediate), so a
    // synchronous completion cannot clear a job before its handle is assigned.
    private val uiScope = CoroutineScope(scope.coroutineContext + uiDispatcher)
    private val workerContext = scope.coroutineContext.minusKey(Job)
    private val router = SyncEventRouter(syncTargets)
    private val subscriptionKey = SseSubscriptionKey.Session(sessionId)

    private val initialSnapshot = snapshotCache?.get(sessionId)?.takeUnless { it.state.requiresLatestReset }

    private val windowStore = MutableStateFlow<MessageWindowStore?>(null)
    private val detailLoadFailed = MutableStateFlow(false)

    private var sseJob: Job? = null
    private var initJob: Job? = null
    private var seenJob: Job? = null
    private var olderJob: Job? = null
    private var jumpJob: Job? = null
    private val mutableHistoryPaging = MutableStateFlow(ChatHistoryPagingState())
    val historyPaging: StateFlow<ChatHistoryPagingState> = mutableHistoryPaging.asStateFlow()
    private val mutableJumpToken = MutableStateFlow(0L)
    val jumpToken: StateFlow<Long> = mutableJumpToken.asStateFlow()
    private val mutableJumpingLatest = MutableStateFlow(false)
    val jumpingLatest: StateFlow<Boolean> = mutableJumpingLatest.asStateFlow()
    private var historyObserver: Job? = null
    private var historyRetryJob: Job? = null
    private var historyCancellation: Job? = null
    private var windowModeJob: Job? = null
    private var historyGate: AtomicBoolean? = null
    private var historyDemand = false

    /** 转录区短到两个方向都滑不动（内容不满一屏）。 */
    private var viewportShort = false

    /** 「聊天记录」面板正在把历史翻到底（面板上显示进度，翻完为止）。 */
    private var indexingHistory = false

    private val mutableHistoryIndexing = MutableStateFlow(false)

    /** 面板读取全量历史时的进度状态。 */
    val historyIndexing: StateFlow<Boolean> = mutableHistoryIndexing.asStateFlow()

    private val mutableHistoryIndex = MutableStateFlow<ChatHistoryIndex?>(null)

    /** 聊天记录的本地索引：先渲染它，再后台补新的。 */
    val historyIndex: StateFlow<ChatHistoryIndex?> = mutableHistoryIndex.asStateFlow()
    private var readerFollowsTail = true
    private var transcriptVisible = true
    internal val inspection = ChatInspectionState()
    private val transcriptProjection = TranscriptProjection()
    val reconnecting: StateFlow<Boolean> = sseEngine.reconnecting(subscriptionKey)
        .stateIn(scope, SharingStarted.Eagerly, false)

    @MainThread
    internal fun setTranscriptVisible(visible: Boolean) {
        transcriptVisible = visible
        if (!visible) {
            historyDemand = false
            viewportShort = false
            cancelHistory()
        }
    }

    @MainThread
    internal fun beginInspection() {
        jumpJob?.cancel()
        jumpJob = null
        mutableJumpingLatest.value = false
        readingViewportChanged(followsTail = false, needsOlder = false, short = false)
        setTranscriptVisible(false)
    }
    private var historyPumpScheduled = false
    private var lastHistoryLayout: Pair<Long, Boolean>? = null
    private var lastHistoryEpoch: Long? = null
    private var started = false
    private var everStarted = false
    private var draftJob: Job? = null

    // ------------------------------------------------------------ M3 state --

    private val composerText = MutableStateFlow("")

    /**
     * 例程会话（2026-11-24）：首条用户消息前附带的例程上下文。
     * 由 RoutineChat 路由注入，发送一次后自动清空。
     */
    private var routinePreamble: String? = null

    fun setRoutinePreamble(text: String?) {
        routinePreamble = text?.takeIf { it.isNotBlank() }
    }
    /** 输入框光标位置（用户每次输入/移动都会回报；程序化替换文本时归末尾）。 */
    private val composerCaret = MutableStateFlow(0)
    private val sendInFlight = MutableStateFlow(false)

    /**
     * Composer attachment tray (B-M3f). The screen feeds prepared picks in
     * and renders `attachments.items`; [sendMessage] consumes the Ready set.
     */
    val attachments = ComposerAttachments(
        api = api,
        sessionId = sessionId,
        scope = scope,
        uploadTempDir = uploadTempDir,
        transfers = transfers,
    )
    private val queuedOpPending = MutableStateFlow(false)
    private val permissionOverrides = MutableStateFlow<Map<String, PermissionRowOverride>>(emptyMap())
    private val configOpPending = MutableStateFlow(false)

    /**
     * 配置写入后的本地保护窗（2026-11-22）。
     *
     * hub 在配置写入成功后会把**整条 session** 推回来
     * （`sessionCache.applySessionConfig` 末尾的 `session-updated`，`data`
     * 带 `id`，客户端按 full session 整条替换详情）。这类 payload 没有配置
     * 版本，`updatedAt` 也不随配置变化（写库用 `touchUpdatedAt: false`），
     * 而两条 SSE 管道的游标各自保留、重连会重放旧事件——一个更早的
     * `session-updated`（比如改模型时带回的旧 effort）在乐观写入之后到达，
     * 就会把 effort/model 改回旧值。面板上的表现就是「点完高，关掉再打开
     * 又回到最高」，服务端其实已经是新值。
     *
     * 写入后的 [CONFIG_WRITE_GUARD_MS] 内，如果详情里的配置字段被改回别的
     * 值，就恢复刚写入的值；期间不做任何网络请求。权限档不在此列（本地 TUI
     * 的 shift+tab 也会推权限事件，不该被拦）。
     */
    private data class ConfigWriteGuard(
        val model: String?,
        val effort: String?,
        val modelReasoningEffort: String?,
        val expiresAtMillis: Long,
    )

    private val configWriteGuard = MutableStateFlow<ConfigWriteGuard?>(null)

    init {
        scope.launch {
            sessionStore.sessionDetail(sessionId).collect { detail ->
                val guard = configWriteGuard.value ?: return@collect
                if (detail == null) return@collect
                if (now() >= guard.expiresAtMillis) {
                    configWriteGuard.value = null
                    return@collect
                }
                val matches = detail.model == guard.model &&
                    detail.effort == guard.effort &&
                    detail.modelReasoningEffort == guard.modelReasoningEffort
                if (matches) return@collect
                // 旧事件重放把刚写入的配置覆盖了：恢复本地值，等服务端回显。
                sessionStore.updateDetailLocal(sessionId) {
                    it.copy(
                        model = guard.model,
                        effort = guard.effort,
                        modelReasoningEffort = guard.modelReasoningEffort,
                    )
                }
            }
        }
    }

    private val composerFocusRequest = MutableStateFlow(0L)
    private data class CodexPlanOperations(
        val pendingPlanId: String? = null,
        val implementedPlanIds: Set<String> = emptySet(),
        val continuedPlanIds: Set<String> = emptySet(),
        val errors: Map<String, CodexPlanFailure> = emptyMap(),
    )
    private val codexPlanOperations = MutableStateFlow(CodexPlanOperations())

    private sealed interface CodexModels {
        data object Idle : CodexModels
        data object Loading : CodexModels
        data class Loaded(val models: List<CodexModelSummary>) : CodexModels
        data class CursorLoaded(val groups: List<CursorModelGroup>) : CodexModels
        data object Failed : CodexModels
    }

    private val codexModels = MutableStateFlow<CodexModels>(CodexModels.Idle)

    /** The machine's live Claude `/model` catalog, fetched when the picker opens. */
    private sealed interface ClaudeModelsState {
        data object Idle : ClaudeModelsState
        data object Loading : ClaudeModelsState
        data class Loaded(val models: List<ClaudeModelSummary>) : ClaudeModelsState
        data object Failed : ClaudeModelsState
    }

    private val claudeModels = MutableStateFlow<ClaudeModelsState>(ClaudeModelsState.Idle)

    /** The machine's Antigravity model catalog (via `agy models`). */
    private sealed interface AgyModelsState {
        data object Idle : AgyModelsState
        data object Loading : AgyModelsState
        data class Loaded(val models: List<AgyModelSummary>) : AgyModelsState
        data object Failed : AgyModelsState
    }

    private val agyModels = MutableStateFlow<AgyModelsState>(AgyModelsState.Idle)
    private var agyModelsLoadedAtMs: Long = 0L
    private var agyModelsRefreshing: Boolean = false

    private sealed interface SlashFetch {
        data object Idle : SlashFetch
        data object Loading : SlashFetch
        data class Loaded(val commands: List<SlashCommand>) : SlashFetch
        data object Failed : SlashFetch
    }

    private val slashFetch = MutableStateFlow<SlashFetch>(SlashFetch.Idle)
    private val sessionOpPending = MutableStateFlow(false)

    private val _events = MutableSharedFlow<ChatEvent>(extraBufferCapacity = 16)

    /** One-shot effects: renavigation on supersede, snackbar notices. */
    val events: SharedFlow<ChatEvent> = _events.asSharedFlow()

    // Pipeline memo state — touched only inside the single uiState map stage.
    private val normalizeCache = HashMap<String, NormalizeCacheEntry>()
    private var previousGroups: List<ToolGroupBlock> = emptyList()
    internal val markdownCache = initialSnapshot?.markdownCache ?: MarkdownRenderCache()
    private var previousMarkdownSources = emptySet<String>()
    private val previousBlockPieceCounts = HashMap<String, Int>()

    private class NormalizeCacheEntry(val source: WindowMessage, val normalized: NormalizedMessage?)

    private data class PipelineInputs(
        val window: MessageWindowState,
        val detail: Session?,
        val summary: SessionSummary?,
        val sessions: List<SessionSummary>,
        val machines: List<Machine>,
        val detailLoadFailed: Boolean,
        val permissionOverrides: Map<String, PermissionRowOverride>,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<ChatUiState> = windowStore
        .filterNotNull()
        .flatMapLatest { store ->
            combine(
                store.state,
                sessionStore.sessionDetail(sessionId),
                summaryFlow(),
                sessionStore.sessions,
                machineStore.machines,
                detailLoadFailed,
                permissionOverrides,
            ) { values: Array<Any?> -> pipelineInputs(values) }
        }
        // The web samples pipeline runs through React batching; here: emit the
        // first value immediately, then at most one (latest) run per interval.
        .conflate()
        .transform { inputs ->
            emit(inputs)
            delay(pipelineIntervalMs)
        }
        .map(::buildUiState)
        .onEach { next ->
            if (!next.requiresLatestReset) {
                snapshotCache?.put(sessionId, next, markdownCache)
            }
        }
        .flowOn(pipelineDispatcher)
        .stateIn(scope, SharingStarted.Eagerly, initialSnapshot?.state ?: initialState())

    /** Composer bar state (text is VM-owned so drafts and edit-prefill flow through it). */
    val composer: StateFlow<ComposerUiState> = combine(
        composerText,
        composerCaret,
        sendInFlight,
        sessionStateFlow(),
        composerFocusRequest,
    ) { text, caret, sending, session, focusRequest ->
        ComposerUiState(
            text = text,
            isSending = sending,
            canSteer = session.thinking && session.active,
            focusRequest = focusRequest,
            caret = caret.coerceIn(0, text.length),
        )
    }.stateIn(scope, SharingStarted.Eagerly, ComposerUiState(text = "", isSending = false, canSteer = false))

    /** V4.5：从折叠输入胶囊展开完整输入条时，主动拉起输入焦点与软键盘。 */
    fun requestComposerFocus() {
        composerFocusRequest.update { it + 1 }
    }

    /**
     * 自动选线路的「此刻不能切」信号（2026-12-10）：生成中或发送中。
     *
     * 只打开聊天页不算忙——读历史时允许换线，代价是重建后回到最新；用户
     * 长期泡在聊天里，按「打开就冻结」会让自动选线名存实亡。
     */
    val chatBusy: StateFlow<Boolean> = combine(sessionStateFlow(), composer) { live, composer ->
        (live.active && live.thinking) || composer.isSending
    }.stateIn(scope, SharingStarted.Eagerly, false)

    /** Uninvoked sends for the queued bar, ordered like the web (immediate first, then scheduled). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val queuedRows: StateFlow<List<QueuedRowUi>> = windowStore
        .filterNotNull()
        .flatMapLatest { store ->
            combine(store.state, queuedOpPending, sessionStateFlow()) { window, opPending, session ->
                buildQueuedRows(window, opPending, sessionActive = session.active, thinking = session.thinking)
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** 队列操作飞行中——「合并」按钮据此禁用（web `queuedOperationPending`）。 */
    val queuedOpInFlight: StateFlow<Boolean> = queuedOpPending.asStateFlow()

    /** Plan availability updates independently of the transcript pipeline. */    val codexPlanActions: StateFlow<CodexPlanActions> = combine(
        sessionStore.sessionDetail(sessionId), codexPlanOperations, sendInFlight, configOpPending,
    ) { detail, operations, sending, configuring ->
        buildCodexPlanActions(detail, operations, sending || configuring)
    }.stateIn(scope, SharingStarted.Eagerly, CodexPlanActions())

    /** Session config sheet model. */
    private val modelCatalogs = combine(codexModels, claudeModels, agyModels) { codex, claude, agy ->
        Triple(codex, claude, agy)
    }

    /** Provider quota, refreshed each time the config sheet opens. */
    private val providerUsage = MutableStateFlow<ProviderUsageState>(ProviderUsageState.Idle)

    /** One pending retry after a failed quota read. */
    private var usageRetryJob: Job? = null

    val config: StateFlow<SessionConfigUi> = combine(
        sessionStore.sessionDetail(sessionId),
        summaryFlow(),
        modelCatalogs,
        configOpPending,
        providerUsage,
    ) { detail, summary, catalogs, _, usage ->
        buildConfigUi(detail, summary, catalogs.first, catalogs.second, catalogs.third, usage)
    }.stateIn(
        scope,
        SharingStarted.Eagerly,
        buildConfigUi(
            null,
            null,
            CodexModels.Idle,
            ClaudeModelsState.Idle,
            AgyModelsState.Idle,
        ),
    )

    /**
     * Slash-command dropdown rows (B-M3ce): non-empty only while the composer
     * text is a lone `/token`. Sources: the session's `metadata.slashCommands`
     * names merged with the `GET /slash-commands` RPC list (fetched lazily on
     * the first `/`), RPC entries winning dedupe.
     */
    val slashSuggestions: StateFlow<List<SlashCommand>> = combine(
        composerText,
        slashFetch,
        sessionStore.sessionDetail(sessionId),
    ) { text, fetch, detail ->
        val query = SlashCommands.queryOf(text) ?: return@combine emptyList()
        val fetched = (fetch as? SlashFetch.Loaded)?.commands
        SlashCommands.filter(SlashCommands.merge(detail?.metadata?.slashCommands, fetched), query)
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** `$` 技能目录：打开补全时拉一次，失败下次再拉。 */
    private val skillCatalogue = MutableStateFlow<List<app.hapi.protocol.wire.SkillSummary>?>(null)
    private var skillLoadInFlight = false

    /**
     * `$` 技能候选（2026-12-06，上游 #2594 手接）：光标前是 `$token` 时
     * 按名字前缀/包含过滤，最近用过的排前面；选中插入 `$名字 `。
     */
    val skillSuggestions: StateFlow<List<SkillSuggestion>> = combine(
        composerText,
        composerCaret,
        skillCatalogue,
        recentSkills?.names ?: flowOf(emptyList()),
    ) { text, caret, catalogue, recent ->
        val token = SkillSuggestions.token(text, caret, caret) ?: return@combine emptyList()
        val skills = catalogue ?: return@combine emptyList()
        if (skills.isEmpty()) return@combine emptyList()
        val known = skills.map { skillNameKey(it.name) }.toSet()
        val maxNameLength = known.maxOf { it.length }
        SkillSuggestions.filter(skills, token.query, recent).map { skill ->
            SkillSuggestion(
                skill = skill,
                token = token,
                opening = 0L,
                replacementEnd = SkillSuggestions.replacementEnd(token, skill, known, maxNameLength),
            )
        }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /**
     * `@` 会话提及候选（2026-11-10）：光标前是 `@token` 时列出会话，
     * 选中后插入 `[标题](/sessions/<id>)`。当前会话不出现。
     */
    val mentionSuggestions: StateFlow<List<SessionMentionUi>> = combine(
        composerText,
        composerCaret,
        sessionStore.sessions,
    ) { text, caret, sessions ->
        val query = SessionMentions.queryOf(text, caret) ?: return@combine emptyList()
        SessionMentions.suggestions(
            sessions = sessions,
            query = query.query,
            excludeId = sessionId,
        )
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /**
     * UUID → current session title for cross-session cards. The message carries
     * a send-time name snapshot; this map lets a renamed sender update without
     * rewriting stored messages.
     */
    val sessionNames: StateFlow<Map<String, String>> = sessionStore.sessions
        .map { sessions ->
            sessions.associate { summary ->
                val metadata = summary.metadata
                val title = metadata?.name?.takeIf { it.isNotEmpty() }
                    ?: metadata?.summary?.text?.takeIf { it.isNotEmpty() }
                    ?: summary.id.take(8)
                summary.id to title
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /**
     * Entry count for the top-bar scratchlist badge (B-M4d); stays 0 without
     * a wired store. The store refetches on [start] (open) and on the
     * `scratchlistUpdatedAt` SSE trigger.
     */
    val scratchlistCount: StateFlow<Int> =
        (scratchlist?.state(sessionId)?.map { it.entries.size } ?: flowOf(0))
            .stateIn(scope, SharingStarted.Eagerly, 0)

    /** Whether a scratchlist store is wired — gates the badge and park affordances. */
    val scratchlistEnabled: Boolean = scratchlist != null

    // ------------------------------------------------------------ lifecycle --

    /** Idempotent; the conversation host starts this, the holder calls [stop] on exit. */
    @MainThread
    fun start() {
        if (started) return
        val preservingHistory = everStarted && (!readerFollowsTail || windowStore.value?.state?.value?.requiresLatestReset == true)
        started = true
        everStarted = true

        // 索引先读出来：面板第一次组合就能用上，不用等磁盘读完再闪一下。
        if (mutableHistoryIndex.value == null) {
            uiScope.launch {
                historyIndexStore?.load(sessionId)?.let { mutableHistoryIndex.value = it }
            }
        }

        initJob = uiScope.launch {
            val store = withContext(workerContext) {
                messageWindows.open(sessionId).also {
                    if (preservingHistory) it.setViewMode(MessageViewMode.History) else it.activate()
                }
            }
            windowStore.value = store
            historyObserver?.cancel()
            historyObserver = uiScope.launch {
                store.state.collect { window ->
                    mutableHistoryPaging.value = mutableHistoryPaging.value.refreshAvailability(window.hasMore)
                    val epoch = window.epoch
                    if (epoch != null) {
                        if (lastHistoryEpoch != null && lastHistoryEpoch != epoch) {
                            cancelHistory()
                            mutableJumpToken.value += 1
                        }
                        lastHistoryEpoch = epoch
                    }
                    scheduleHistoryPump()
                }
            }

            // Subscribe only after the window exists: every routed message
            // event / gap resync then finds a peekable window, and the
            // collector registers before `subscribe` because the engine's
            // SharedFlow has zero replay.
            sseJob = scope.launch {
                sseEngine.events(subscriptionKey)
                    .onSubscription { sseEngine.subscribe(subscriptionKey) }
                    .collect { router.route(subscriptionKey, it) }
            }

            launch(workerContext) {
                if (preservingHistory) return@launch
                runCatching { store.syncTail() }
                // Now that sends exist, verify optimistic queued rows against
                // the hub on every chat open (web queued-state reconciliation).
                runCatching { store.reconcileQueuedState() }
            }
            launch(workerContext) { restoreDraft() }
            withContext(workerContext) { loadDetail() }
        }

        // Badge count + SSE-triggered refetches while this chat is on screen.
        scratchlist?.open(sessionId)

        seenJob = scope.launch {
            // Watermark = updatedAt currently on screen, from whichever cache
            // is fresher (summary via global events, detail via this pipe).
            merge(
                sessionStore.sessions
                    .map { list -> list.firstOrNull { it.id == sessionId }?.updatedAt },
                sessionStore.sessionDetail(sessionId).map { it?.updatedAt },
            )
                .filterNotNull()
                .distinctUntilChanged()
                .collect { updatedAt ->
                    lastSeenStore.markSeen(sessionId, updatedAt)
                    // 内容版本推进时把已读同步到服务端（2026-11-06）：网页和 iOS
                    // 共用这一份进度，否则「手机读了、网页还红着」。
                    val summary = sessionStore.sessions.value.firstOrNull { it.id == sessionId }
                    val revision = summary?.contentRevision
                    if (markRead != null && revision != null && revision > lastReportedRevision) {
                        reportReadRevision(revision, summary.readState?.version ?: 0L)
                    }
                }
        }
    }

    /** Tears the session pipe down (engine keeps the resume cursor). */
    @MainThread
    /**
     * 从当前可见块里找首条带 Parent 头的用户消息，把「子 → 父」记在本机
     * （2026-11-06）。列表接口不带消息正文，这是服务端 parentSessionId
     * 缺席时唯一的兜底；只读推断，不写回服务端。
     */
    fun noteParentStamp() {
        val store = parentStampStore ?: return
        val stamp = uiState.value.blocks.asSequence()
            .filterIsInstance<app.hapi.protocol.chat.UserTextBlock>()
            .mapNotNull { parseParentStamp(it.text) }
            .firstOrNull() ?: return
        store.remember(hubKey, sessionId, stamp.sessionId)
    }

    fun stop() {
        started = false
        historyObserver?.cancel()
        historyObserver = null
        sseJob?.cancel()
        sseJob = null
        initJob?.cancel()
        seenJob?.cancel()
        cancelHistory()
        jumpJob?.cancel()
        jumpJob = null
        mutableJumpingLatest.value = false
        flushPendingDraft()
        sseEngine.unsubscribe(subscriptionKey)
        sessionStore.releaseDetail(sessionId)
        scratchlist?.release(sessionId)
    }

    /**
     * A debounced draft save cancelled by screen exit would lose the last
     * keystrokes; flush it on a detached scope — [scope] is torn down right
     * after [stop] returns (the web analogue is the beforeunload persist).
     */
    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
    private fun flushPendingDraft() {
        val pending = draftJob?.isActive == true
        draftJob?.cancel()
        if (!pending) return
        val store = drafts ?: return
        val text = composerText.value
        kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
            runCatching { store.save(sessionId, text) }
        }
    }

    /** Initial-load error state → try again (detail + tail). */
    fun retry() {
        sseEngine.requestReconnect(subscriptionKey)
        scope.launch {
            loadDetail()
            windowStore.value?.let { store -> runCatching { store.syncTail(ensureAfterCurrent = true) } }
        }
    }

    /** Explicit retry/continue. Ordinary paging is driven by viewport coverage. */
    @MainThread
    fun loadOlder() {
        mutableHistoryPaging.value = mutableHistoryPaging.value.resume()
        historyDemand = true
        scheduleHistoryPump()
    }

    /**
     * 打开「聊天记录」面板时把历史翻到底（有上限）。
     *
     * 为什么需要：打开会话只预载最近几十条，`uiState.blocks` 就是这几十条。
     * 面板的「我的消息 / 日期 / 文件」如果只看这一段，装了几天之后打开就
     * **只剩今天的**——曹大人 2026-10-18 报的正是这个。
     *
     * 上限卡在 `historyRetentionLimit` 以下：滑动窗口一旦超限会从**最新那端**
     * 挤掉内容，正好是读者正在看的那批，所以宁可少翻几页也不能越界。
     * 面板关掉时调用方取消这个协程，翻页就停。
     */
    suspend fun loadFullHistory() {
        if (mutableHistoryIndexing.value) return
        mutableHistoryIndexing.value = true
        indexingHistory = true
        try {
            val store = windowStore.value ?: return
            val loaded = historyIndexStore?.load(sessionId)

            // 先用手上有的（上次落的盘 + 窗口里的新消息）把面板填上。
            var index = mergeIntoIndex(loaded ?: emptyIndex(), complete = loaded?.complete ?: false)
            mutableHistoryIndex.value = index
            if (index.complete) {
                historyIndexStore?.save(sessionId, index)
                return
            }

            // 继续往下翻。**绕开窗口直接分页读**（`peekOlder`），
            // 窗口在底部只留 400 条、历史模式上限 2000 条，装不下几个月的记录；
            // 而且边翻边挤，永远翻不完。只看不并就没有这些限制。
            var beforeAt = index.nextBeforeAt
            var beforeSeq = index.nextBeforeSeq
            if (beforeAt <= 0) {
                store.state.value.oldestPosition?.let {
                    beforeAt = it.at
                    beforeSeq = it.seq
                }
            }
            var epoch = index.epoch
            var complete = false
            val deadline = System.currentTimeMillis() + HISTORY_INDEX_BUDGET_MS

            while (System.currentTimeMillis() < deadline) {
                if (beforeAt <= 0) {
                    complete = true
                    break
                }
                val page = withContext(workerContext) {
                    store.peekOlder(beforeAt, beforeSeq, HISTORY_INDEX_PAGE)
                }
                // 游标 epoch 变了说明对不上号了：停下，下次从窗口最老那条重来。
                if (epoch >= 0 && page.epoch != null && page.epoch != epoch) break
                epoch = page.epoch ?: epoch
                val nextAt = page.nextBeforeAt
                val nextSeq = page.nextBeforeSeq
                if (page.messages.isNotEmpty()) {
                    index = index.copy(
                        records = mergeHistoryRecords(index.records, recordsFromMessages(page.messages)),
                        savedAt = System.currentTimeMillis(),
                        nextBeforeAt = nextAt ?: 0,
                        nextBeforeSeq = nextSeq ?: 0,
                        epoch = epoch,
                    )
                    mutableHistoryIndex.value = index
                    // 每翻一页就落一次盘：中途关掉也不白翻。
                    historyIndexStore?.save(sessionId, index)
                }
                val stalled = nextAt == null || nextSeq == null ||
                    (nextAt == beforeAt && nextSeq == beforeSeq)
                if (!page.hasMore || stalled) {
                    complete = true
                    break
                }
                beforeAt = nextAt
                beforeSeq = nextSeq
            }

            if (complete) {
                index = index.copy(complete = true, savedAt = System.currentTimeMillis())
                mutableHistoryIndex.value = index
                historyIndexStore?.save(sessionId, index)
            }
        } finally {
            indexingHistory = false
            mutableHistoryIndexing.value = false
        }
    }

    /** 一页原始消息 → 索引记录（走和主界面同一条归一化管线）。 */
    private fun recordsFromMessages(messages: List<WindowMessage>): List<ChatHistoryRecord> {
        if (messages.isEmpty()) return emptyList()
        val normalized = messages.mapNotNull { normalizeDecryptedMessage(it.wire) }
        if (normalized.isEmpty()) return emptyList()
        val reduced = reduceChatBlocks(normalized, agentState = null)
        val blocks = buildVisibleChatBlocks(
            reduced.blocks,
            ToolGroupingOptions(hasMoreMessages = true),
        )
        return buildHistoryRecords(blocks)
    }

    private fun emptyIndex() = ChatHistoryIndex(emptyList(), complete = false, savedAt = 0)

    /** 把窗口里现有的块并进索引（去重、按时间倒序）。 */
    private fun mergeIntoIndex(cached: ChatHistoryIndex, complete: Boolean): ChatHistoryIndex =
        ChatHistoryIndex(
            records = mergeHistoryRecords(cached.records, buildHistoryRecords(uiState.value.blocks)),
            complete = complete,
            savedAt = System.currentTimeMillis(),
        )

    /**
     * 跳到某条记录前，确保它在窗口里。不在就往上翻（临时放宽保留量，
     * 否则翻出来的会被立刻挤掉）。返回是否找到了。
     */
    /**
     * 跳到某条消息前，确保它在窗口里。返回真正该跳到的块 id（目标不可见时
     * 退到时间上最近的正文块），找不到返回 null。
     *
     * 2026-12-13 深跳：先取目标消息周围的有界窗口（`GET /messages/:id/context`），
     * 一次请求就落在任何深的位置——八千条的会话从底部一页页翻要四十页、十几秒，
     * 老命中根本翻不到，表现就是「点了不跳」。上下文接口不可用时才退回逐页翻。
     */
    suspend fun ensureMessageLoaded(blockId: String): String? {
        if (uiState.value.blocks.any { it.stableId == blockId }) return blockId
        val store = windowStore.value ?: return null

        // 块 id 可能是「消息 id:片号」（一条消息拆成多块时加的后缀），上下文接口
        // 只认消息 id 本身；去掉数字后缀再查。
        val messageId = blockId.substringBeforeLast(':', blockId)
            .takeIf { blockId.substringAfterLast(':', "").toIntOrNull() != null }
            ?: blockId
        val context = withContext(workerContext) {
            runCatching { api.getMessageContext(sessionId, messageId) }.getOrNull()
        }
        if (context != null) {
            val target = context.messages.firstOrNull { it.id == messageId }
            if (target != null) {
                val version = withContext(workerContext) {
                    store.setViewMode(MessageViewMode.History)
                    store.adoptContextWindow(context)
                    store.state.value.messagesVersion
                }
                // UI 块由窗口异步投影（100ms 管线）：等它换成新窗口再算行号。
                kotlinx.coroutines.withTimeoutOrNull(2_000) {
                    uiState.first { it.messagesVersion >= version }
                }
                if (uiState.value.blocks.any { it.stableId == blockId }) return blockId
                // 目标消息进了窗口但没有同名块（工具输出、重放事件）：退到最近的正文块。
                val targetAt = target.positionAt
                val chatBlocks = uiState.value.blocks
                    .filterIsInstance<app.hapi.protocol.chat.ChatBlock>()
                val near = chatBlocks
                    .filter { it.createdAt in 1..targetAt }
                    .maxByOrNull { it.createdAt }
                    ?: chatBlocks.filter { it.createdAt >= targetAt }.minByOrNull { it.createdAt }
                return near?.stableId
            }
        }

        // 回退：上下文接口不可用（老 hub / 网络）时仍按页往回翻。
        if (!store.state.value.hasMore) return null
        withContext(workerContext) { store.setViewMode(MessageViewMode.History) }
        val deadline = System.currentTimeMillis() + JUMP_LOAD_BUDGET_MS
        repeat(MAX_JUMP_PAGES) {
            if (uiState.value.blocks.any { it.stableId == blockId }) return blockId
            if (!store.state.value.hasMore) return null
            if (System.currentTimeMillis() > deadline) return null
            val outcome = withContext(workerContext) { store.fetchOlder() }
            if (outcome !is OlderLoadOutcome.Applied) return null
        }
        return if (uiState.value.blocks.any { it.stableId == blockId }) blockId else null
    }

    @MainThread
    fun readingViewportChanged(followsTail: Boolean, needsOlder: Boolean, short: Boolean) {
        if (!transcriptVisible) return
        val changed = readerFollowsTail != followsTail
        readerFollowsTail = followsTail
        historyDemand = needsOlder
        // 「内容短到根本滑不动」是**持续状态**，不是一次性需求：补一页还不够就继续补。
        // 一次性需求每翻一页会被清掉（2026-10-12 防抽干历史），那套不能承载这种场景
        // —— 2026-10-23 设备日志里就卡在这：翻一页 → 需求清零 → 再没人重新提。
        // 内容一旦能滑动，下一次报告会把 short 置回 false，pump 自然停。
        viewportShort = short
        val store = windowStore.value
        if (changed && !mutableJumpingLatest.value && store != null) {
            if (followsTail && store.state.value.requiresLatestReset) { jumpToLatest(); return }
            val previous = windowModeJob
            windowModeJob = uiScope.launch {
                previous?.join()
                withContext(workerContext) {
                    store.setViewMode(if (followsTail) MessageViewMode.Tail else MessageViewMode.History)
                }
            }
        }
        if (!needsOlder && (olderJob != null || mutableHistoryPaging.value.phase == ChatHistoryPagingState.Phase.Retrying)) {
            cancelHistory()
        }
        scheduleHistoryPump()
    }

    @MainThread
    fun historyLaidOut(version: Long, madeProgress: Boolean) {
        val old = lastHistoryLayout
        lastHistoryLayout = version to (madeProgress || (old?.first == version && old.second))
        acknowledgeHistoryLayout()
    }

    private fun acknowledgeHistoryLayout() {
        val layout = lastHistoryLayout ?: return
        val old = mutableHistoryPaging.value
        val next = old.laidOut(layout.first, layout.second)
        mutableHistoryPaging.value = next
        if (next != old) scheduleHistoryPump()
    }

    private fun scheduleHistoryPump() {
        if (historyPumpScheduled) return
        historyPumpScheduled = true
        uiScope.launch {
            yield()
            historyPumpScheduled = false
            pumpHistory()
        }
    }

    private var lastPumpBlock: String? = null

    private fun pumpHistory() {
        val store = windowStore.value ?: return
        val window = store.state.value
        // 内容不满一屏时不能停在「继续加载」上等人点：这是自动补齐，不是读者在翻页。
        if (viewportShort && mutableHistoryPaging.value.phase == ChatHistoryPagingState.Phase.Paused) {
            mutableHistoryPaging.value = mutableHistoryPaging.value.resume()
        }
        val blocked = when {
            !started -> "not-started"
            !transcriptVisible -> "invisible"
            mutableJumpingLatest.value -> "jumping"
            !historyDemand && !viewportShort -> "no-demand"
            !window.hasMore -> "exhausted"
            window.isSyncingTail -> "syncing"
            window.isLoadingMore -> "loading"
            olderJob != null -> "busy"
            indexingHistory -> "indexing"
            mutableHistoryPaging.value.phase != ChatHistoryPagingState.Phase.Idle ->
                "phase=" + mutableHistoryPaging.value.phase
            else -> null
        }
        if (blocked != lastPumpBlock) {
            lastPumpBlock = blocked
            DiagnosticTrace.log("pump", "blocked=$blocked demand=$historyDemand more=${window.hasMore} " +
                "msgs=${window.messages.size} n=${uiState.value.blocks.size}")
        }
        if (blocked != null) return
        // 补页期间把窗口切到历史模式（上限 2000）：底部模式只留 400，
        // 每预置一页就从**最新那端**裁掉一截，屏幕上的内容反而变少
        // （2026-10-23 日志：块数 104 → 1、reset=true）。
        if (viewportShort && window.viewMode != MessageViewMode.History) {
            val previousModeJob = windowModeJob
            windowModeJob = uiScope.launch {
                previousModeJob?.join()
                withContext(workerContext) { store.setViewMode(MessageViewMode.History) }
            }
        }
        val request = mutableHistoryPaging.value.begin()
        mutableHistoryPaging.value = request
        val gate = AtomicBoolean(true)
        historyGate = gate
        val cancellation = historyCancellation
        val modeChange = windowModeJob
        olderJob = uiScope.launch {
            cancellation?.join()
            modeChange?.join()
            if (!gate.get()) return@launch
            val outcome = withContext(workerContext) { store.fetchOlder(onBeforeApply = { gate.get() }) }
            if (mutableHistoryPaging.value.generation != request.generation) return@launch
            olderJob = null
            historyGate = null
            mutableHistoryPaging.value = mutableHistoryPaging.value.received(outcome, request.generation)
            // **需求是一次性的**：一页落地就清掉，等读者下次真的再滑（或位置真变了）
            // 才由 `readingViewportChanged` 重新置位。不清的话，「读者停在顶部」这个
            // 永久为真的条件会让 pump 一页接一页连发到把历史抽干——每页还会换掉整个
            // 窗口，屏幕上就是快速闪动（2026-10-12 曹大人实测 + 日志坐实）。
            // 被 tail sync 作废的那一页**没有落地**：读者的需求还没被满足，保留它让
            // 下面的 pump 真正重试（否则这里调度的 pump 会被 no-demand 挡住）。
            val invalidated = outcome == OlderLoadOutcome.Stopped(OlderLoadOutcome.StopReason.Invalidated) ||
                outcome == OlderLoadOutcome.Stopped(OlderLoadOutcome.StopReason.EpochReset)
            if (!invalidated) historyDemand = false
            acknowledgeHistoryLayout()
            // Tail sync may have completed while olderJob blocked observer
            // pumps. An invalidated page has no layout callback to wake us.
            if (invalidated) {
                scheduleHistoryPump()
            }
            mutableHistoryPaging.value.retryDelayMillis?.let { milliseconds ->
                historyRetryJob = uiScope.launch {
                    delay(milliseconds)
                    mutableHistoryPaging.value = mutableHistoryPaging.value.retryElapsed(request.generation)
                    scheduleHistoryPump()
                }
            }
        }
    }

    private fun cancelHistory() {
        historyGate?.set(false)
        historyGate = null
        olderJob?.cancel()
        olderJob = null
        historyRetryJob?.cancel()
        historyRetryJob = null
        mutableHistoryPaging.value = mutableHistoryPaging.value.cancel()
        lastHistoryLayout = null
        windowStore.value?.let { store ->
            val previous = historyCancellation
            historyCancellation = uiScope.launch {
                previous?.join()
                withContext(workerContext) { store.cancelOlderLoad() }
            }
        }
    }

    @MainThread
    fun jumpToLatest() {
        if (!started || mutableJumpingLatest.value) return
        val store = windowStore.value ?: return
        cancelHistory()
        historyDemand = false
        mutableJumpingLatest.value = true
        val cancellation = historyCancellation
        val modeChange = windowModeJob
        jumpJob = uiScope.launch {
            cancellation?.join()
            modeChange?.join()
            if (store.state.value.requiresLatestReset) {
                withContext(workerContext) { store.syncTail(ensureAfterCurrent = true, allowingHistoryReset = true) }
            }
            if (!started) return@launch
            if (store.state.value.requiresLatestReset) {
                mutableJumpingLatest.value = false
                jumpJob = null
                return@launch
            }
            withContext(workerContext) { store.setViewMode(MessageViewMode.Tail) }
            mutableJumpingLatest.value = false
            jumpJob = null
            readerFollowsTail = true
            mutableJumpToken.value += 1
        }
    }

    private suspend fun loadDetail() {
        try {
            sessionStore.loadSessionDetail(sessionId)
            detailLoadFailed.value = false
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            detailLoadFailed.value = true
        }
    }

    // ------------------------------------------------------------- composer --

    /** 程序化替换输入框文本（斜杠命令、编辑队列消息、清空…）：光标归末尾。 */
    /** artifact 下载：读工作区文件内容；失败返回 null。 */
    suspend fun readArtifactFile(path: String): app.hapi.protocol.wire.FileReadResponse? =
        try {
            readSessionFile?.invoke(path)?.takeIf { it.success }
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            null
        }

    fun setComposerText(text: String) {
        composerCaret.value = text.length
        publishComposerText(text)
    }

    /** 用户在输入框里打字/移动光标：文本与光标一起回报（听写插入点要用）。 */
    fun setComposerInput(text: String, caret: Int) {
        composerCaret.value = caret.coerceIn(0, text.length)
        publishComposerText(text)
    }

    private fun publishComposerText(text: String) {
        // Fetch the RPC command list on the transition INTO slash mode (the
        // web refetches when the menu opens) — not on every keystroke, so a
        // wedged CLI cannot be hammered while the user types a command.
        val enteredSlashMode = SlashCommands.queryOf(text) != null &&
            SlashCommands.queryOf(composerText.value) == null
        // `$` 进入补全时拉一次技能目录；纯打字不重复请求。
        val caret = composerCaret.value
        val enteredSkillMode = SkillSuggestions.token(text, caret, caret) != null &&
            SkillSuggestions.token(composerText.value, caret, caret) == null
        composerText.value = text
        if (enteredSlashMode) loadSlashCommands()
        if (enteredSkillMode) loadSkills()
        draftJob?.cancel()
        val store = drafts ?: return
        draftJob = scope.launch {
            delay(draftSaveDebounceMs)
            runCatching { store.save(sessionId, text) }
        }
    }

    /**
     * 听写结果落地：**插在光标处**（像键盘打字一样），插入后光标停在插入文字之后。
     * 2026-10-08 之前是无条件追加到末尾——用户把光标放中间时，说的话会跑到最后。
     */
    fun appendDictatedText(transcript: String) {
        val (text, caret) = insertTranscript(composerText.value, composerCaret.value, transcript) ?: return
        composerCaret.value = caret
        publishComposerText(text)
    }

    /**
     * 「引用这一段」（2026-10-10）：把正文以 markdown 引用块插到**光标处**，
     * 光标落在引用块之后（中间留一个空行），用户接着往下写就行。与前一段内容
     * 之间按需补空行，避免粘连成同一段。
     */
    fun quoteIntoComposer(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val body = trimmed.lines().joinToString("\n") { "> " + it.trimEnd() }.trimEnd()
        val current = composerText.value
        val at = composerCaret.value.coerceIn(0, current.length)
        val before = current.take(at)
        val after = current.drop(at)
        val lead = when {
            before.isEmpty() || before.endsWith("\n\n") -> ""
            before.endsWith("\n") -> "\n"
            else -> "\n\n"
        }
        val block = lead + body + "\n\n"
        composerCaret.value = at + block.length
        publishComposerText(before + block + after)
    }

    /**
     * Scratchlist "Send to composer" (B-M4d): insert [text] into the composer
     * — an empty composer takes it verbatim, an existing draft keeps its
     * words and the entry lands on a new line (the entry itself stays on the
     * scratchlist, like the web's promote-to-composer).
     */
    fun insertComposerText(text: String) {
        if (text.isBlank()) return
        val current = composerText.value
        setComposerText(if (current.isBlank()) text else "${current.trimEnd()}\n$text")
    }

    /**
     * Scratchlist "Park from composer" (B-M4d): the current draft becomes a
     * scratchlist entry and the composer clears (store-optimistic; the
     * composer clears only after the hub accepts, so a failed park cannot
     * lose the draft).
     */
    fun parkComposerDraft() {
        val store = scratchlist ?: return
        val text = composerText.value
        if (text.isBlank()) return
        scope.launch {
            when (val result = store.createEntry(sessionId, text)) {
                is ScratchlistCreateResult.Created -> {
                    // Clear only when the draft is still what we parked (the
                    // operator may have kept typing while the POST ran).
                    if (composerText.value == text) setComposerText("")
                    _events.tryEmit(ChatEvent.Notice(ChatNotice.DraftParked))
                }
                ScratchlistCreateResult.AtCap ->
                    _events.tryEmit(ChatEvent.Notice(ChatNotice.ScratchlistFull))
                is ScratchlistCreateResult.Failed ->
                    _events.tryEmit(ChatEvent.Notice(ChatNotice.ScratchlistParkFailed))
            }
        }
    }

    /** Dropdown tap: replace the slash token with `/name ` ready for arguments. */
    fun selectSlashCommand(command: SlashCommand) {
        setComposerText("/${command.name} ")
    }

    /** `$` 候选点选：按 token 范围整体替换，保留后文与标点。 */
    fun selectSkill(suggestion: SkillSuggestion) {
        val edit = SkillSuggestions.insert(composerText.value, suggestion)
        composerCaret.value = edit.caret.coerceIn(0, edit.text.length)
        publishComposerText(edit.text)
        recentSkills?.let { store -> scope.launch { runCatching { store.record(suggestion.skill.name) } } }
    }

    /** `@` 候选点选：把光标前的 `@token` 换成会话 markdown 链接，保留后文。 */
    fun selectSessionMention(mention: SessionMentionUi) {
        val (text, caret) = SessionMentions.insertMention(
            text = composerText.value,
            caret = composerCaret.value,
            title = mention.title,
            sessionId = mention.id,
        ) ?: return
        composerCaret.value = caret
        publishComposerText(text)
    }

    /**
     * `GET /slash-commands` once per screen (near-static list; a failed fetch
     * retries on the next `/`). RPC failure is silent — the metadata names
     * still populate the menu, like the web's builtin fallback.
     */
    private fun loadSlashCommands() {
        if (slashFetch.value is SlashFetch.Loading || slashFetch.value is SlashFetch.Loaded) return
        slashFetch.value = SlashFetch.Loading
        scope.launch {
            slashFetch.value = try {
                val response = api.getSlashCommands(sessionId)
                val commands = response.commands
                if (response.success && commands != null) SlashFetch.Loaded(commands) else SlashFetch.Failed
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                SlashFetch.Failed
            }
        }
    }

    /** `GET /skills` once per opening；失败下次重新拉，不影响打字。 */
    private fun loadSkills() {
        if (skillLoadInFlight || skillCatalogue.value != null) return
        skillLoadInFlight = true
        scope.launch {
            skillCatalogue.value = try {
                val response = api.getSkills(sessionId)
                if (response.success) response.skills.orEmpty().distinctBy { it.name } else emptyList()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                emptyList()
            } finally {
                skillLoadInFlight = false
            }
        }
    }

    /**
     * Submit the composer. Delivery defaults to durable queue; [steer] is the
     * explicit long-press intent that delivers into the active turn
     * (`deliveryMode: "steer"` — `messageDelivery.ts` semantics; attachments
     * may ride a steer, only `scheduledAt` excludes them).
     *
     * Ready attachments are consumed into `SendMessageRequest.attachments`;
     * an unsettled chip (uploading/failed) blocks the send with a notice.
     * Text may be empty when attachments exist (wire: text OR attachments).
     */
    fun sendMessage(steer: Boolean = false) {
        if (sendInFlight.value) return
        if (attachments.hasUnsettled()) {
            _events.tryEmit(ChatEvent.Notice(ChatNotice.AttachmentsUploading))
            return
        }
        val rawText = composerText.value.trim()
        val preamble = routinePreamble
        val text = if (preamble.isNullOrBlank()) rawText else preamble + "\n\n" + rawText
        routinePreamble = null
        val attachmentMetadata = attachments.consume()
        if (text.isEmpty() && attachmentMetadata == null) return
        composerText.value = ""
        draftJob?.cancel()
        sendInFlight.value = true
        scope.launch {
            try {
                drafts?.let { runCatching { it.clear(sessionId) } }
                if (attachmentMetadata == null && (text == "/clear" || text == "/new") &&
                    sessionStore.sessionDetail(sessionId).first()?.metadata?.capabilities?.concurrentClients == true) {
                    sendInFlight.value = true
                    try {
                        val result = api.clearConversation(sessionId)
                        _events.tryEmit(ChatEvent.SessionSuperseded(result.sessionId))
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Exception) {
                        composerText.value = text
                        _events.tryEmit(ChatEvent.Notice(ChatNotice.ReopenFailed(error.message)))
                    } finally { sendInFlight.value = false }
                    return@launch
                }
                performSend(
                    text = text,
                    localId = localIdGenerator(),
                    createdAt = now(),
                    deliveryMode = if (steer) "steer" else "queue",
                    attachments = attachmentMetadata,
                    isRetry = false,
                )
            } finally { sendInFlight.value = false }
        }
    }

    /**
     * hapi-block action：把按钮携带的 message 直接交给现有发送链路。
     * 不碰草稿、附件和输入框，避免点卡片按钮时吞掉用户正在写的内容。
     */
    fun sendAction(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || sendInFlight.value) return
        sendInFlight.value = true
        scope.launch {
            try {
                performSend(
                    text = trimmed,
                    localId = localIdGenerator(),
                    createdAt = now(),
                    deliveryMode = "queue",
                    attachments = null,
                    isRetry = false,
                )
            } finally {
                sendInFlight.value = false
            }
        }
    }

    /**
     * 定时发送（2026-11-05）：把当前草稿安排在 [atMillis] 发出。
     * wire 约束：定时消息不能带附件、不能 steer；空文本直接忽略。
     */
    fun sendScheduled(atMillis: Long) {
        if (sendInFlight.value) return
        if (atMillis <= now()) return
        if (attachments.hasUnsettled()) {
            _events.tryEmit(ChatEvent.Notice(ChatNotice.AttachmentsUploading))
            return
        }
        val text = composerText.value.trim()
        if (text.isEmpty()) return
        if (attachments.items.value.isNotEmpty()) {
            _events.tryEmit(ChatEvent.Notice(ChatNotice.ScheduledNoAttachments))
            return
        }
        composerText.value = ""
        draftJob?.cancel()
        sendInFlight.value = true
        scope.launch {
            try {
                drafts?.let { runCatching { it.clear(sessionId) } }
                performSend(
                    text = text,
                    localId = localIdGenerator(),
                    createdAt = now(),
                    deliveryMode = "queue",
                    attachments = null,
                    scheduledAt = atMillis,
                    isRetry = false,
                )
            } finally {
                sendInFlight.value = false
            }
        }
    }

    /**
     * The screen is going away for good (holder `onCleared`, not a config
     * change): un-sent uploads are discarded after a best-effort hub delete.
     * Attachments deliberately do not persist in drafts v1.
     */
    fun discardAttachments() {
        attachments.discardAllDetached()
    }

    /** Tap-to-retry on a failed optimistic row: re-fires the send with the same localId. */
    /** 全库搜索：交给 hub 在完整历史里查（不受当前窗口限制）。 */
    suspend fun searchContentRemote(query: String): List<app.hapi.protocol.wire.SessionContentMatch>? =
        remoteContentSearch?.invoke(query)

    fun retryFailedMessage(localId: String) {
        if (sendInFlight.value) return
        scope.launch {
            val store = awaitWindowStore()
            val row = store.state.value.messages
                .firstOrNull { it.localId == localId && it.status == MessageStatus.Failed }
                ?: return@launch
            val payload = sendPayloadOf(row) ?: return@launch
            performSend(
                text = payload.text,
                localId = localId,
                createdAt = row.createdAt,
                // A retry cannot prove the original turn is still live —
                // steer degrades to queue (web `getRetryDeliveryMode`).
                deliveryMode = "queue",
                attachments = payload.attachments,
                scheduledAt = row.wire.scheduledAt,
                isRetry = true,
            )
        }
    }

    private class SendPayload(val text: String, val attachments: List<AttachmentMetadata>?)

    /** Extract text + attachments from an optimistic user row's wire content. */
    private fun sendPayloadOf(row: WindowMessage): SendPayload? {
        val inner = row.wire.content.objOrNull?.get("content").objOrNull ?: return null
        val text = inner["text"].stringOrNull ?: return null
        val attachments = inner["attachments"].arrayOrNull?.let { array ->
            runCatching {
                HapiJson.decodeFromJsonElement(ListSerializer(AttachmentMetadata.serializer()), array)
            }.getOrNull()
        }?.takeIf { it.isNotEmpty() }
        return SendPayload(text, attachments)
    }

    private suspend fun performSend(
        text: String,
        localId: String,
        createdAt: Long,
        deliveryMode: String,
        attachments: List<AttachmentMetadata>? = null,
        scheduledAt: Long? = null,
        isRetry: Boolean,
    ): Boolean {
        // Wire constraint (SendMessageRequestSchema): scheduled sends exclude
        // attachments (and steer). No Android surface can produce the combo
        // today — this trips loudly if a scheduled-send UI ever forgets it.
        check(scheduledAt == null || attachments.isNullOrEmpty()) {
            "scheduled sends cannot carry attachments"
        }
        sendInFlight.value = true
        return try {
            val store = awaitWindowStore()
            if (isRetry) {
                store.updateStatus(localId, MessageStatus.Sending)
            } else {
                store.appendOptimistic(
                    localId = localId,
                    text = text,
                    attachments = attachments,
                    scheduledAt = scheduledAt,
                    deliveryMode = deliveryMode,
                    createdAt = createdAt,
                )
            }
            val request = SendMessageRequest(
                text = text,
                localId = localId,
                attachments = attachments,
                scheduledAt = scheduledAt,
                deliveryMode = deliveryMode,
            )
            try {
                api.sendMessage(sessionId, request)
                store.updateStatus(localId, successStatus())
                if (deliveryMode == "steer") {
                    steerSubmittedMessage(localId)
                }
                true
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                if (error.isSessionInactive()) {
                    resumeAndRetry(store, request, localId)
                } else {
                    store.updateStatus(localId, MessageStatus.Failed)
                    false
                }
            }
        } finally {
            sendInFlight.value = false
        }
    }

    /** Queued while a turn is active, sent otherwise (web `onMutate` successStatus). */
    private fun successStatus(): MessageStatus =
        if (currentSessionState().thinking) MessageStatus.Queued else MessageStatus.Sent

    /**
     * `session_inactive` recovery (web `resolveSessionId` semantics,
     * `router.tsx`): one `POST /resume`, then retry the send against the id
     * the hub returns. A different id supersedes this session — seed the new
     * window from this one, migrate the draft, retarget the optimistic row,
     * and tell the screen to renavigate.
     */
    private suspend fun resumeAndRetry(
        store: MessageWindowStore,
        request: SendMessageRequest,
        localId: String,
    ): Boolean {
        val targetSessionId = try {
            api.resumeSession(sessionId, currentDetail()?.permissionMode).sessionId
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            store.updateStatus(localId, MessageStatus.Failed)
            _events.tryEmit(ChatEvent.Notice(ChatNotice.ResumeFailed))
            return false
        }

        val optimisticRow = store.state.value.messages.firstOrNull { it.localId == localId }
        var targetStore = store
        if (targetSessionId != sessionId) {
            messageWindows.seed(sessionId, targetSessionId)
            targetStore = messageWindows.open(targetSessionId)
            if (optimisticRow != null) {
                // Seeding copies rows across, but make the hand-off explicit:
                // the pending row must live in the target window only.
                targetStore.appendOptimistic(optimisticRow)
                store.removeMessage(localId)
            }
            drafts?.let { runCatching { it.move(sessionId, targetSessionId) } }
        }

        // Resume succeeded: reflect activity locally, refresh the list row.
        sessionStore.updateDetailLocal(sessionId) { it.copy(active = true) }
        sessionStore.scheduleRefresh()

        val sent = try {
            api.sendMessage(targetSessionId, request)
            targetStore.updateStatus(localId, successStatus())
            true
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            targetStore.updateStatus(localId, MessageStatus.Failed)
            false
        }
        if (targetSessionId != sessionId) {
            _events.tryEmit(ChatEvent.SessionSuperseded(targetSessionId))
        }
        return sent
    }

    private val modelErrorBusy = MutableStateFlow(false)

    // 已接受的 bridge 在 hub 回报结果或本机中止前保持「桥接中」。
    private val bridgedEventId = MutableStateFlow<String?>(null)

    /** 未确认的 `metadata.lastModelError`，给 [ModelErrorBanner] 用。 */
    internal val modelError: StateFlow<ModelErrorUi?> = combine(
        sessionStore.sessionDetail(sessionId),
        modelErrorBusy,
        bridgedEventId,
    ) { detail, busy, bridged ->
        val error = detail?.metadata?.lastModelError?.takeIf { it.acknowledgedAt == null }
            ?: return@combine null
        val bridging = bridged == error.eventId && detail.active && !error.recovered &&
            error.retriedAndFailed != true && error.supersededByUserTurn != true
        ModelErrorUi(
            error = error,
            // 只有 Cursor 的活跃会话能通过 CLI 桥接重试。
            canBridge = error.canBridge && !bridging && detail.active && !detail.thinking &&
                detail.metadata?.flavor == "cursor",
            bridging = bridging,
            busy = busy,
        )
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /** 桥接（重发上一条）或确认掉当前模型错误。 */
    fun resolveModelError(eventId: String, bridge: Boolean) {
        if (!modelErrorBusy.compareAndSet(false, true)) return
        scope.launch {
            try {
                api.resolveModelError(sessionId, eventId, bridge)
                if (bridge) bridgedEventId.value = eventId
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _events.tryEmit(ChatEvent.Notice(ChatNotice.ModelErrorFailed(error.message)))
            } finally {
                modelErrorBusy.value = false
            }
        }
    }

    /** `POST /abort` — confirm-free stop of the active turn. */
    fun abortSession() {
        scope.launch {
            try {
                api.abortSession(sessionId)
                bridgedEventId.value = null
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _events.tryEmit(ChatEvent.Notice(ChatNotice.AbortFailed(error.message)))
            }
        }
    }

    // ---------------------------------------------------------- session ops --

    /** 手动标未读：本机立即生效，服务端用 CAS 版本写回（0.34+）。 */
    fun markSessionUnread() {
        lastSeenStore.markUnread(sessionId)
        val expected = sessionStore.sessions.value
            .firstOrNull { it.id == sessionId }
            ?.readState
            ?.version
            ?: 0L
        val report = markUnread ?: return
        scope.launch {
            runCatching { report(sessionId, expected) }
        }
    }

    /** `PATCH /sessions/:id` rename — optimistic name in the store, rolled forward on failure. */
    fun renameSession(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        scope.launch {
            try {
                sessionStore.renameSession(sessionId, trimmed)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _events.tryEmit(ChatEvent.Notice(ChatNotice.RenameFailed(error.message)))
            }
        }
    }

    /** `DELETE /sessions/:id` — [ChatEvent.SessionDeleted] on success; 409 while active. */
    fun deleteSession(deleteLocalRecords: Boolean = false) {
        if (!sessionOpPending.compareAndSet(expect = false, update = true)) return
        scope.launch {
            try {
                sessionStore.deleteSession(sessionId, deleteLocalRecords)
                _events.tryEmit(ChatEvent.SessionDeleted)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                val notice = if (error is ApiError && error.status == 409) {
                    ChatNotice.DeleteConflictActive
                } else {
                    ChatNotice.DeleteFailed(error.message)
                }
                _events.tryEmit(ChatEvent.Notice(notice))
            } finally {
                sessionOpPending.value = false
            }
        }
    }

    /**
     * `POST /reopen` for an inactive session. A superseding id gets the same
     * treatment as the send-resume path: window seed + draft move +
     * [ChatEvent.SessionSuperseded]. 422 (metadata incomplete) surfaces via
     * [formatReopenError].
     */
    fun reopenSession() {
        if (!sessionOpPending.compareAndSet(expect = false, update = true)) return
        scope.launch {
            try {
                val response = sessionStore.reopenSession(sessionId)
                if (response.sessionId != sessionId) {
                    messageWindows.seed(sessionId, response.sessionId)
                    drafts?.let { runCatching { it.move(sessionId, response.sessionId) } }
                    _events.tryEmit(ChatEvent.SessionSuperseded(response.sessionId))
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _events.tryEmit(ChatEvent.Notice(ChatNotice.ReopenFailed(formatReopenError(error))))
            } finally {
                sessionOpPending.value = false
            }
        }
    }

    /**
     * `POST /fork`：把这段对话复制成**新会话**，原会话原封不动。成功后导航到子会话。
     *
     * [messageLocalId] 为空 = 从当前状态分叉（`forkCurrent`）；给了 = 从那条用户消息
     * **之前**分叉（`forkAtMessage`）。调用方负责先确认该 localId 在
     * [ChatUiState.historyPoints] 里——那不是 UI 的礼貌，是接口的硬要求。
     *
     * 子会话是**另一段对话**（只有前缀），所以不 seed 消息窗口、也不搬草稿：
     * 打开新会话时照常从 hub 拉自己的历史。409（原生历史已不连续）报错不重试。
     */
    fun forkSession(messageLocalId: String? = null) {
        if (!sessionOpPending.compareAndSet(expect = false, update = true)) return
        scope.launch {
            try {
                val result = api.forkConversation(sessionId, messageLocalId)
                _events.tryEmit(ChatEvent.SessionSuperseded(result.sessionId))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _events.tryEmit(ChatEvent.Notice(ChatNotice.ForkFailed(error.message)))
            } finally {
                sessionOpPending.value = false
            }
        }
    }

    // ----------------------------------------------------------- queued bar --
    /**
     * Cancel one queued message: optimistic removal, `DELETE`; an `invoked`
     * answer means the agent already consumed it — ingest the authoritative
     * row as sent (web `useCancelQueuedMessage`). Errors restore the row.
     */
    fun cancelQueuedMessage(messageId: String) {
        scope.launch {
            // 结果要发出去：界面靠这条通知做提示和读屏播报。
            when (cancelQueuedInternal(messageId)) {
                "cancelled" -> _events.tryEmit(ChatEvent.Notice(ChatNotice.QueuedCancelled))
                "invoked" -> _events.tryEmit(ChatEvent.Notice(ChatNotice.QueuedAlreadyDelivered))
                "busy" -> _events.tryEmit(ChatEvent.Notice(ChatNotice.QueuedCancelHeldBusy))
                else -> Unit
            }
        }
    }

    /** @return the cancel verdict: `"cancelled"`, `"invoked"`, or null on guard/error. */
    private suspend fun cancelQueuedInternal(messageId: String): String? {
        val store = awaitWindowStore()
        val row = store.state.value.messages.firstOrNull { it.id == messageId } ?: return null
        if (!canActOnQueuedRow(row)) return null
        if (!queuedOpPending.compareAndSet(expect = false, update = true)) return null
        val localId = row.localId ?: row.id
        store.removeMessage(localId)
        return try {
            val response = api.cancelMessage(sessionId, messageId)
            val invokedMessage = response.message
            if (response.status == "invoked" && invokedMessage != null) {
                store.appendOptimistic(invokedMessage.asWindowMessage(MessageStatus.Sent))
            } else if (response.status == "busy") {
                store.appendOptimistic(row.copy(status = MessageStatus.Indeterminate))
                runCatching { store.reconcileQueuedState() }
            }
            response.status
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            store.appendOptimistic(row)
            _events.tryEmit(ChatEvent.Notice(ChatNotice.CancelQueuedFailed(error.message)))
            null
        } finally {
            queuedOpPending.value = false
        }
    }

    fun retryIndeterminateMessage(messageId: String) {
        if (!queuedOpPending.compareAndSet(expect = false, update = true)) return
        scope.launch {
            try {
                val response = api.retryIndeterminateMessage(sessionId, messageId)
                val message = response.message
                if (response.status == "invoked" && message != null) {
                    val localId = message.localId
                    val invokedAt = message.invokedAtOrNull
                    if (localId != null && invokedAt != null) {
                        awaitWindowStore().markConsumed(listOf(localId), invokedAt)
                    }
                }
                if (response.status == "retried" || response.status == "already-queued") {
                    response.localId?.let { awaitWindowStore().markRequeued(listOf(it)) }
                } else if (response.status == "not-found") {
                    awaitWindowStore().removeMessage(messageId)
                    _events.tryEmit(ChatEvent.Notice(ChatNotice.QueuedMessageGone))
                } else if (response.status == "retry-unavailable") {
                    _events.tryEmit(ChatEvent.Notice(ChatNotice.QueuedRetryPending))
                }
            } catch (error: Exception) {
                _events.tryEmit(ChatEvent.Notice(ChatNotice.CancelQueuedFailed(error.message)))
            } finally {
                queuedOpPending.value = false
            }
        }
    }

    /**
     * Read-only queued-state check for held rows (true indeterminate or a
     * stale pending dispatch). Never writes to the hub; returns true while
     * some queued row still needs resolution.
     */
    suspend fun reconcileHeldQueuedRowsOnce(): Boolean {
        val store = awaitWindowStore()
        try {
            // Poll only the hub verdict; tail sync already runs on SSE/reconnect.
            store.reconcileQueuedState(syncFirst = false)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // Offline or transient hub error: keep the row held for the next attempt.
        }
        return store.state.value.messages.any {
            it.isQueuedForInvocation &&
                (it.status == MessageStatus.Indeterminate || it.status == MessageStatus.Dispatching)
        }
    }

    /** Edit = cancel + prefill composer (kept when the operator typed meanwhile). */
    fun editQueuedMessage(messageId: String) {
        scope.launch {
            val store = awaitWindowStore()
            val row = store.state.value.messages.firstOrNull { it.id == messageId } ?: return@launch
            val preview = queuedPreview(row)
            val editText = preview.text.ifEmpty { preview.attachmentNames.joinToString(", ") }
            val composerAtEdit = composerText.value
            when (cancelQueuedInternal(messageId)) {
                "cancelled" -> {
                    if (composerText.value == composerAtEdit) {
                        setComposerText(editText)
                    } else {
                        _events.tryEmit(ChatEvent.Notice(ChatNotice.QueuedEditKeptDraft))
                    }
                }
                "invoked" -> _events.tryEmit(ChatEvent.Notice(ChatNotice.QueuedAlreadyDelivered))
                else -> Unit
            }
        }
    }

    /** 带附件的定时消息没有「改期」这条路（wire 约束），界面点进来时给提示。 */
    fun notifyScheduledRescheduleBlocked() {
        _events.tryEmit(ChatEvent.Notice(ChatNotice.ScheduledRescheduleNoAttachments))
    }

    /**
     * 改期 = 先取消旧行，再用原文本按 [atMillis] 重发。
     *
     * 两条失败路径都不丢正文：取消失败时 [cancelQueuedInternal] 已经把旧行还原；
     * 重发失败时 [performSend] 留下一条带新时间的未发送消息，可以点重试再发。
     * 定时消息不能带附件、不能 steer，所以重发固定走纯文本 + queue。
     */
    fun rescheduleQueuedMessage(messageId: String, atMillis: Long) {
        if (atMillis <= now()) {
            _events.tryEmit(ChatEvent.Notice(ChatNotice.ScheduledTimeInvalid))
            return
        }
        scope.launch {
            val store = awaitWindowStore()
            val row = store.state.value.messages.firstOrNull { it.id == messageId } ?: return@launch
            if (row.wire.scheduledAt == null || !canActOnQueuedRow(row)) return@launch
            val preview = queuedPreview(row)
            if (preview.attachmentNames.isNotEmpty()) {
                _events.tryEmit(ChatEvent.Notice(ChatNotice.ScheduledRescheduleNoAttachments))
                return@launch
            }
            val text = preview.text
            if (text.isEmpty()) return@launch
            when (cancelQueuedInternal(messageId)) {
                "cancelled" -> {
                    val sent = performSend(
                        text = text,
                        localId = localIdGenerator(),
                        createdAt = now(),
                        deliveryMode = "queue",
                        attachments = null,
                        scheduledAt = atMillis,
                        isRetry = false,
                    )
                    _events.tryEmit(
                        ChatEvent.Notice(
                            if (sent) ChatNotice.ScheduledRescheduled(atMillis)
                            else ChatNotice.ScheduledRescheduleKept,
                        ),
                    )
                }
                "invoked" -> _events.tryEmit(ChatEvent.Notice(ChatNotice.QueuedAlreadyDelivered))
                "busy" -> _events.tryEmit(ChatEvent.Notice(ChatNotice.QueuedCancelHeldBusy))
                else -> Unit
            }
        }
    }

    /**
     * 合并排队消息（2026-10-11，对齐 web `handleMerge`）：把**真正取消成功**的可合并项
     * 按原顺序用空行拼成一条，回填输入框——复用单条编辑那条管道和它的草稿保护。
     *
     * 安卓的取消是串行的（`queuedOpPending` 那把锁一次只放一个），所以逐条来；语义与
     * 网页的并行版一致：被 invoked / busy 扣住的、取消失败的都不进合并，各走既有提示；
     * **草稿基线在最后一次取消之后**才比对（中途用户可能一直在打字）。
     */
    fun mergeQueuedMessages() {
        scope.launch {
            val store = awaitWindowStore()
            val eligible = store.state.value.messages
                .filter { it.isQueuedForInvocation }
                .sortedWith(queuedOrder)
                .map { it to queuedPreview(it) }
                .filter { (row, preview) ->
                    isMergeEligible(
                        scheduledAt = row.wire.scheduledAt,
                        indeterminate = row.status == MessageStatus.Indeterminate ||
                            row.status == MessageStatus.Dispatching,
                        text = preview.text,
                        attachmentNames = preview.attachmentNames,
                    )
                }
            if (eligible.size < 2) return@launch
            val composerAtMerge = composerText.value
            val merged = mutableListOf<String>()
            var invoked = false
            var heldBusy = false
            for ((row, preview) in eligible) {
                when (cancelQueuedInternal(row.id)) {
                    "cancelled" -> merged += preview.text
                    "invoked" -> invoked = true
                    "busy" -> heldBusy = true
                    else -> Unit
                }
            }
            if (invoked) _events.tryEmit(ChatEvent.Notice(ChatNotice.QueuedAlreadyDelivered))
            if (heldBusy) _events.tryEmit(ChatEvent.Notice(ChatNotice.QueuedMergeBusy))
            if (merged.isEmpty()) return@launch
            if (composerText.value != composerAtMerge) {
                _events.tryEmit(ChatEvent.Notice(ChatNotice.QueuedEditKeptDraft))
                return@launch
            }
            setComposerText(merged.joinToString("\n\n"))
            composerFocusRequest.update { it + 1 }
        }
    }

    /**
     * After a composer "send & steer" submit, ask the CLI to fold the row into
     * the active turn through the same RPC as the queued-bar Steer action.
     * The hub stores non-Pi rows as durable queue rows first, so retry briefly
     * while the CLI enqueues the just-emitted new-message update. Failure
     * leaves the row queued and surfaces the steer error.
     */
    private suspend fun steerSubmittedMessage(localId: String) {
        var lastError: String? = null
        repeat(5) { attempt ->
            val response = try {
                api.steerMessage(sessionId, localId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                lastError = error.message
                _events.tryEmit(ChatEvent.Notice(ChatNotice.SteerFailed(lastError)))
                return
            }
            when (response.status) {
                "steered" -> return
                "invoked" -> {
                    val message = response.message
                    val invokedLocalId = message?.localId
                    val invokedAt = message?.invokedAtOrNull
                    if (invokedLocalId != null && invokedAt != null) {
                        awaitWindowStore().markConsumed(listOf(invokedLocalId), invokedAt)
                    }
                    return
                }
                else -> {
                    lastError = response.error
                    val retryable = response.error?.contains("Message not in queue", ignoreCase = true) == true
                    if (!retryable || attempt == 4) {
                        _events.tryEmit(ChatEvent.Notice(ChatNotice.SteerFailed(lastError)))
                        return
                    }
                    delay(60L * (attempt + 1))
                }
            }
        }
    }

    /**
     * Steer one queued message into the active turn. Non-optimistic: the
     * `messages-consumed` event settles the row (web `useSteerQueuedMessage`);
     * an `invoked` answer reconciles a missed consume.
     */
    fun steerQueuedMessage(messageId: String) {
        scope.launch {
            val store = awaitWindowStore()
            val row = store.state.value.messages.firstOrNull { it.id == messageId } ?: return@launch
            if (!canActOnQueuedRow(row) || row.wire.scheduledAt != null) return@launch
            if (!queuedOpPending.compareAndSet(expect = false, update = true)) return@launch
            try {
                val response = api.steerMessage(sessionId, messageId)
                when (response.status) {
                    "failed" -> _events.tryEmit(
                        ChatEvent.Notice(ChatNotice.SteerFailed(response.error)),
                    )
                    "invoked" -> {
                        val message = response.message
                        val invokedLocalId = message?.localId
                        val invokedAt = message?.invokedAtOrNull
                        if (invokedLocalId != null && invokedAt != null) {
                            store.markConsumed(listOf(invokedLocalId), invokedAt)
                        }
                    }
                    else -> Unit // "steered": messages-consumed removes the row.
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _events.tryEmit(ChatEvent.Notice(ChatNotice.SteerFailed(error.message)))
            } finally {
                queuedOpPending.value = false
            }
        }
    }

    private fun canActOnQueuedRow(row: WindowMessage): Boolean {
        val hasServerEcho = row.localId == null || row.id != row.localId
        return hasServerEcho && !queuedOpPending.value
    }

    private class QueuedPreview(val text: String, val attachmentNames: List<String>)

    private fun queuedPreview(row: WindowMessage): QueuedPreview {
        val normalized = normalizeDecryptedMessage(row.wire) as? NormalizedMessage.User
            ?: return QueuedPreview("", emptyList())
        return QueuedPreview(
            text = normalized.text.trim(),
            attachmentNames = normalized.attachments?.map { it.filename } ?: emptyList(),
        )
    }

    /**
     * 队列顺序（web `sortQueuedMessages`）：立即排队的在前、按提交先后；定时发送的
     * 在后、按触发时间。渲染和**合并拼接顺序**共用这一份——顺序错了拼出来的话就是乱的。
     */
    private val queuedOrder: Comparator<WindowMessage> =
        compareBy<WindowMessage> { it.wire.scheduledAt != null }
            .thenBy { it.wire.scheduledAt ?: it.createdAt }

    private fun buildQueuedRows(
        window: MessageWindowState,
        opPending: Boolean,
        sessionActive: Boolean,
        thinking: Boolean,
    ): List<QueuedRowUi> {
        val queued = window.messages.filter { it.isQueuedForInvocation }
        // Web `sortQueuedMessages`: immediate first (submission order), then
        // scheduled by fire time.
        val sorted = queued.sortedWith(queuedOrder)
        return sorted.map { row ->
            val preview = queuedPreview(row)
            val hasServerEcho = row.localId == null || row.id != row.localId
            val dispatching = row.status == MessageStatus.Dispatching
            // Web `deliveryPending = msg.deliveryPending && deliveryActive`.
            val delivering = dispatching && sessionActive && thinking
            val needsResolution = row.status == MessageStatus.Indeterminate || (dispatching && !delivering)
            val canAct = hasServerEcho && !opPending && !delivering
            QueuedRowUi(
                id = row.id,
                localId = row.localId,
                text = preview.text,
                attachmentNames = preview.attachmentNames,
                scheduledAt = row.wire.scheduledAt,
                canAct = canAct,
                canSteer = canAct && thinking && row.wire.scheduledAt == null && !needsResolution,
                indeterminate = needsResolution,
                delivering = delivering,
                canMerge = isMergeEligible(
                    scheduledAt = row.wire.scheduledAt,
                    indeterminate = needsResolution || delivering,
                    text = preview.text,
                    attachmentNames = preview.attachmentNames,
                ),
            )
        }
    }

    // ---------------------------------------------------------- permissions --

    /**
     * Apply one permission decision. Wire bodies match the web
     * `PermissionFooter`/`AskUserQuestionFooter`/`RequestUserInputFooter`
     * exactly; 404/409 from the hub mean the request already settled
     * elsewhere — surfaced as a benign [PermissionRowOverride.AlreadyHandled].
     */
    fun resolvePermission(requestId: String, action: PermissionAction) {
        if (permissionOverrides.value.containsKey(requestId)) return
        permissionOverrides.update { it + (requestId to PermissionRowOverride.Resolving) }
        scope.launch {
            try {
                when (action) {
                    PermissionAction.Deny -> api.denyPermission(sessionId, requestId)
                    PermissionAction.Abort -> {
                        api.denyPermission(sessionId, requestId, decision = "abort")
                        bridgedEventId.value = null
                    }
                    else -> api.approvePermission(sessionId, requestId, approveBody(requestId, action))
                }
                // Success: stay `Resolving`; the agentState patch clears the
                // pending request and the pipeline prunes the override.
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                if (error is ApiError && (error.status == 404 || error.status == 409)) {
                    permissionOverrides.update { it + (requestId to PermissionRowOverride.AlreadyHandled) }
                    _events.tryEmit(ChatEvent.Notice(ChatNotice.PermissionAlreadyHandled))
                } else {
                    permissionOverrides.update { it - requestId }
                    _events.tryEmit(ChatEvent.Notice(ChatNotice.PermissionRequestFailed(error.message)))
                }
            }
        }
    }

    private fun approveBody(requestId: String, action: PermissionAction): ApprovePermissionRequest {
        val flavor = currentFlavor()
        val request = currentDetail()?.agentState?.requests?.get(requestId)
        val toolName = request?.tool
        val codexUx = isCodexPermissionUx(flavor, toolName)
        return when (action) {
            PermissionAction.Allow ->
                if (codexUx) ApprovePermissionRequest(decision = "approved")
                else ApprovePermissionRequest()

            PermissionAction.AllowForSession ->
                if (flavor == "claude") {
                    val command = if (toolName == "Bash") {
                        getInputStringAny(request?.arguments, listOf("command", "cmd"))
                    } else {
                        null
                    }
                    val toolIdentifier = if (toolName == "Bash" && command != null) {
                        "Bash($command)"
                    } else {
                        toolName ?: ""
                    }
                    ApprovePermissionRequest(allowTools = listOf(toolIdentifier))
                } else {
                    ApprovePermissionRequest(decision = "approved_for_session")
                }

            PermissionAction.AllowAllEdits -> ApprovePermissionRequest(mode = "acceptEdits")

            is PermissionAction.FlatAnswers -> ApprovePermissionRequest(
                answers = buildJsonObject {
                    action.answers.forEach { (key, values) ->
                        put(key, JsonArray(values.map(::JsonPrimitive)))
                    }
                },
            )

            is PermissionAction.NestedAnswers -> ApprovePermissionRequest(
                answers = buildJsonObject {
                    action.answers.forEach { (key, values) ->
                        put(
                            key,
                            buildJsonObject {
                                put("answers", buildJsonArray { values.forEach { add(JsonPrimitive(it)) } })
                            },
                        )
                    }
                },
            )

            PermissionAction.Deny, PermissionAction.Abort ->
                error("deny actions do not build approve bodies")
        }
    }

    // ---------------------------------------------------- Codex plan actions --

    private fun buildCodexPlanActions(
        detail: Session?, operations: CodexPlanOperations, busy: Boolean,
    ): CodexPlanActions = CodexPlanActions(
        proposalId = detail?.agentState?.codexPlanProposalId?.takeIf {
            detail.active && detail.metadata?.flavor == "codex"
                && detail.metadata?.capabilities?.concurrentClients == true
                && it !in operations.implementedPlanIds
                && it !in operations.continuedPlanIds
        },
        pendingPlanId = operations.pendingPlanId,
        disabled = busy || detail?.thinking == true,
        errors = operations.errors,
    )

    // Re-read live inputs for callbacks; a combined StateFlow can lag a UI tap.
    private fun currentCodexPlanActions() = buildCodexPlanActions(
        sessionStore.currentDetail(sessionId), codexPlanOperations.value,
        sendInFlight.value || configOpPending.value,
    )

    fun implementCodexPlan(planId: String) {
        val previous = codexPlanOperations.value
        if (!currentCodexPlanActions().forPlan(planId).canAct) return
        if (!codexPlanOperations.compareAndSet(previous, previous.copy(
                pendingPlanId = planId, errors = previous.errors - planId,
            ))) return
        scope.launch {
            try {
                try {
                    api.implementCodexPlan(sessionId, planId)
                    // Acceptance wins over a failed or temporarily stale refresh.
                    codexPlanOperations.update { it.copy(implementedPlanIds = it.implementedPlanIds + planId) }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    val serverMessage = (error as? ApiError)?.body?.let {
                        runCatching { HapiJson.parseToJsonElement(it).objOrNull?.get("error").stringOrNull }.getOrNull()
                    }
                    codexPlanOperations.update {
                        it.copy(errors = it.errors + (planId to CodexPlanFailure(serverMessage ?: error.message)))
                    }
                }
                // Another client may have consumed/withdrawn the proposal, even
                // after a failure. Refresh without resubmitting an uncertain POST.
                try {
                    sessionStore.loadSessionDetail(sessionId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    // Keep the last state; SSE/reconnection will refresh later.
                }
            } finally {
                codexPlanOperations.update { it.copy(pendingPlanId = null) }
            }
        }
    }

    fun continueCodexPlan(planId: String) {
        if (!currentCodexPlanActions().forPlan(planId).canAct) return
        codexPlanOperations.update {
            it.copy(continuedPlanIds = it.continuedPlanIds + planId, errors = it.errors - planId)
        }
        composerFocusRequest.update { it + 1 }
    }

    // ---------------------------------------------------------------- config --

    /** `POST /permission-mode` with an optimistic detail flip; server truth on error. */
    fun setPermissionMode(mode: PermissionMode) {
        runConfigChange(
            optimistic = { it.copy(permissionMode = mode.wireId) },
            call = { api.setPermissionMode(sessionId, mode.wireId) },
        )
    }

    /** `POST /model` — null clears back to the agent default. */
    fun setModel(model: String?) {
        if (configFlavor() == "agy") {
            // Antigravity bundles model + thinking level into one model id;
            // the /effort route rejects agy, so send both via /model.
            val previousEffort = sessionStore.currentDetail(sessionId)?.effort
                ?: sessionStore.sessions.value.firstOrNull { it.id == sessionId }?.effort
            val split = model?.let { agySplitModelId(it) }
            val base = split?.first
            val catalog = (agyModels.value as? AgyModelsState.Loaded)?.models.orEmpty()
            val allowedLevels = catalog
                .map { agySplitModelId(it.modelId) }
                .filter { it.first == base }
                .mapNotNull { it.second }
                .distinct()
            val requestedEffort = split?.second ?: previousEffort
            val nextEffort = when {
                model == null -> null
                allowedLevels.isEmpty() -> requestedEffort
                requestedEffort != null && requestedEffort in allowedLevels -> requestedEffort
                "medium" in allowedLevels -> "medium"
                else -> allowedLevels.first()
            }
            runConfigChange(
                optimistic = { it.copy(model = base, effort = nextEffort) },
                call = { api.setModelWithEffort(sessionId, base, nextEffort) },
            )
            return
        }
        val isClaude = configFlavor() == "claude"
        val claudeCatalog = (claudeModels.value as? ClaudeModelsState.Loaded)?.models.orEmpty()
        // Detail is loaded asynchronously; a spawned child may still be on
        // the list projection when the user picks a model, so fall back to it.
        val previousEffort = sessionStore.currentDetail(sessionId)?.effort
            ?: sessionStore.sessions.value.firstOrNull { it.id == sessionId }?.effort
        val nextEffort = if (isClaude && claudeCatalog.isNotEmpty()) {
            ClaudeModels.resolveEffort(previousEffort, model, claudeCatalog)
        } else {
            previousEffort
        }
        runConfigChange(
            optimistic = {
                if (isClaude) {
                    it.copy(model = model, effort = nextEffort)
                } else {
                    it.copy(model = model)
                }
            },
            call = {
                api.setModel(sessionId, model)
                if (isClaude && nextEffort != previousEffort) {
                    api.setEffort(sessionId, nextEffort)
                }
            },
        )
    }

    /**
     * Effort switch, flavor-routed: claude → `POST /effort`; codex/opencode →
     * `POST /model-reasoning-effort`. Null clears.
     */
    fun setEffort(effort: String?) {
        if (configFlavor() == "agy") {
            // The thinking level is half of the agy model id; resend the pair.
            val currentModel = sessionStore.currentDetail(sessionId)?.model
                ?: sessionStore.sessions.value.firstOrNull { it.id == sessionId }?.model
            val base = currentModel?.let { agySplitModelId(it).first }
            runConfigChange(
                optimistic = { it.copy(effort = effort) },
                call = { api.setModelWithEffort(sessionId, base, effort) },
            )
            return
        }
        val usesReasoningEffort = configFlavor().let { it == "codex" || it == "opencode" }
        runConfigChange(
            optimistic = {
                if (usesReasoningEffort) it.copy(modelReasoningEffort = effort) else it.copy(effort = effort)
            },
            call = {
                if (usesReasoningEffort) {
                    api.setModelReasoningEffort(sessionId, effort)
                } else {
                    api.setEffort(sessionId, effort)
                }
            },
        )
    }

    /** Fetch the live model catalog for the picker (Claude per machine, Codex per session). */
    fun loadModelOptions() {
        when (configFlavor()) {
            "codex" -> loadCodexModelOptions()
            "cursor" -> loadCursorModelOptions()
            "claude" -> loadClaudeModelOptions()
            "agy" -> loadAgyModelOptions()
        }
    }

    /**
     * Cursor 的目录按 base 分组：只点开某一档变体时才发请求，避免把半截
     * base id 当成模型写给 runner（web 选择器同款规则）。
     */
    private fun loadCursorModelOptions() {
        if (codexModels.value is CodexModels.Loading || codexModels.value is CodexModels.CursorLoaded) return
        codexModels.value = CodexModels.Loading
        scope.launch {
            codexModels.value = try {
                val response = api.getSessionCursorModels(sessionId)
                val available = response.availableModels
                if (response.success && available != null) {
                    CodexModels.CursorLoaded(
                        CursorModelCatalog.groups(available, response.cliModelSkus.orEmpty()),
                    )
                } else {
                    _events.tryEmit(ChatEvent.Notice(ChatNotice.ModelsLoadFailed(response.error)))
                    CodexModels.Failed
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _events.tryEmit(ChatEvent.Notice(ChatNotice.ModelsLoadFailed(error.message)))
                CodexModels.Failed
            }
        }
    }

    private fun loadCodexModelOptions() {
        if (codexModels.value is CodexModels.Loading || codexModels.value is CodexModels.Loaded) return
        codexModels.value = CodexModels.Loading
        scope.launch {
            codexModels.value = try {
                val response = api.getSessionCodexModels(sessionId)
                val models = response.models
                if (response.success && models != null) {
                    CodexModels.Loaded(models)
                } else {
                    _events.tryEmit(ChatEvent.Notice(ChatNotice.ModelsLoadFailed(response.error)))
                    CodexModels.Failed
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _events.tryEmit(ChatEvent.Notice(ChatNotice.ModelsLoadFailed(error.message)))
                CodexModels.Failed
            }
        }
    }

    /**
     * Antigravity's model catalog comes from the machine (`agy models`); the
     * list already carries the thinking level in each model id
     * (`gemini-4-neon-high`), so one picker changes both.
     */
    private fun loadAgyModelOptions(force: Boolean = false) {
        if (agyModels.value is AgyModelsState.Loading || agyModelsRefreshing) return
        val currentLoaded = agyModels.value as? AgyModelsState.Loaded
        val isStale = currentLoaded != null &&
            System.currentTimeMillis() - agyModelsLoadedAtMs >= 60_000L
        if (currentLoaded != null && !force && !isStale) return
        val detail = sessionStore.currentDetail(sessionId)
        val summary = sessionStore.sessions.value.firstOrNull { it.id == sessionId }
        val machineId = detail?.metadata?.machineId ?: summary?.metadata?.machineId ?: return
        val shouldRefresh = force || isStale
        if (currentLoaded == null) {
            agyModels.value = AgyModelsState.Loading
        }
        agyModelsRefreshing = true
        scope.launch {
            try {
                val response = api.getMachineAgyModels(machineId, refresh = shouldRefresh)
                val models = response.availableModels
                if (response.success && models != null) {
                    agyModelsLoadedAtMs = System.currentTimeMillis()
                    agyModels.value = AgyModelsState.Loaded(models)
                } else {
                    _events.tryEmit(ChatEvent.Notice(ChatNotice.ModelsLoadFailed(response.error)))
                    if (currentLoaded == null) {
                        agyModels.value = AgyModelsState.Failed
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _events.tryEmit(ChatEvent.Notice(ChatNotice.ModelsLoadFailed(error.message)))
                if (currentLoaded == null) {
                    agyModels.value = AgyModelsState.Failed
                }
            } finally {
                agyModelsRefreshing = false
            }
        }
    }

    /**
     * Remaining quota of the provider this session is wired to, refreshed each
     * time the config sheet opens. The CLI caches for 60s, and this side skips
     * a repeat within 30s. [force] is the manual refresh: it bypasses both
     * caches so the CLI re-reads the live CC Switch / OAuth config.
     */
    fun refreshProviderUsage(force: Boolean = false) {
        val detail = currentDetail()
        val summary = sessionStore.sessions.value.firstOrNull { it.id == sessionId }
        val flavor = detail?.metadata?.flavor ?: summary?.metadata?.flavor ?: configFlavor()
        val machineId = detail?.metadata?.machineId ?: summary?.metadata?.machineId ?: return
        if (flavor.isNullOrBlank()) return

        if (!force) {
            val current = providerUsage.value
            if (current is ProviderUsageState.Loading) return
            if (current is ProviderUsageState.Loaded &&
                System.currentTimeMillis() - current.fetchedAtMillis < 30_000
            ) {
                return
            }
        } else {
            usageRetryJob?.cancel()
        }

        val model = detail?.model ?: summary?.model
        // 已有一份读数时不要退回 Loading：刷新期间徽标不该凭空消失。
        if (providerUsage.value !is ProviderUsageState.Loaded) {
            providerUsage.value = ProviderUsageState.Loading
        }
        scope.launch {
            val next = try {
                val response = api.getMachineProviderUsage(machineId, flavor, model, force)
                val windows = response.windows
                if (response.success && !windows.isNullOrEmpty()) {
                    ProviderUsageState.Loaded(
                        providerName = response.providerName,
                        windows = windows,
                        fetchedAtMillis = System.currentTimeMillis(),
                    )
                } else {
                    keepLastUsage(response.reason, response.providerName)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                keepLastUsage("unavailable")
            }
            providerUsage.value = next
            // 一次网络抖动不该让徽标消失五分钟：失败后 30 秒补一次。
            if (next !is ProviderUsageState.Loaded) {
                usageRetryJob?.cancel()
                usageRetryJob = scope.launch {
                    delay(30_000)
                    refreshProviderUsage()
                }
            }
        }
    }

    /** 读失败时保留上一次成功的数据：网络抖一下不该让整行消失。 */
    private fun keepLastUsage(
        reason: String?,
        providerName: String? = null,
    ): ProviderUsageState =
        providerUsage.value.takeIf { it is ProviderUsageState.Loaded }
            ?: ProviderUsageState.Unavailable(reason, providerName)

    /**
     * Claude's real `/model` catalog comes from the machine, not the session.
     * A failed probe stays silent and the picker keeps the built-in presets.
     */
    private fun loadClaudeModelOptions() {
        if (claudeModels.value is ClaudeModelsState.Loading ||
            claudeModels.value is ClaudeModelsState.Loaded
        ) {
            return
        }
        val detail = sessionStore.currentDetail(sessionId)
        val summary = sessionStore.sessions.value.firstOrNull { it.id == sessionId }
        if ((detail?.active ?: summary?.active) != true) return
        val machineId = detail?.metadata?.machineId
            ?: summary?.metadata?.machineId
            ?: return
        claudeModels.value = ClaudeModelsState.Loading
        scope.launch {
            claudeModels.value = try {
                val response = api.getMachineClaudeModels(machineId)
                val models = response.availableModels
                if (response.success && !models.isNullOrEmpty()) {
                    ClaudeModelsState.Loaded(models)
                } else {
                    ClaudeModelsState.Failed
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                ClaudeModelsState.Failed
            }
        }
    }

    private fun runConfigChange(optimistic: (Session) -> Session, call: suspend () -> Unit) {
        if (!configOpPending.compareAndSet(expect = false, update = true)) return
        val current = sessionStore.currentDetail(sessionId)
        val next = current?.let(optimistic)
        sessionStore.updateDetailLocal(sessionId, optimistic)
        // 模型/强度写入后钉住本地值，挡住旧 SSE 事件重放（见 ConfigWriteGuard）。
        if (current != null && next != null &&
            (next.model != current.model ||
                next.effort != current.effort ||
                next.modelReasoningEffort != current.modelReasoningEffort)
        ) {
            configWriteGuard.value = ConfigWriteGuard(
                model = next.model,
                effort = next.effort,
                modelReasoningEffort = next.modelReasoningEffort,
                expiresAtMillis = now() + CONFIG_WRITE_GUARD_MS,
            )
        }
        scope.launch {
            try {
                call()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                // Roll back by rolling forward to server truth (an SSE patch
                // may have moved other fields since the optimistic write).
                configWriteGuard.value = null
                runCatching { sessionStore.loadSessionDetail(sessionId) }
                _events.tryEmit(ChatEvent.Notice(ChatNotice.ConfigUpdateFailed(error.message)))
            } finally {
                configOpPending.value = false
            }
        }
    }

    private fun buildConfigUi(
        detail: Session?,
        summary: SessionSummary?,
        models: CodexModels,
        claudeCatalog: ClaudeModelsState,
        agyCatalog: AgyModelsState,
        usage: ProviderUsageState = ProviderUsageState.Idle,
    ): SessionConfigUi {
        // Spawned child sessions are the rows whose detail can still be in
        // flight when the sheet opens; the list projection already carries
        // flavor/model/effort, so use it instead of degrading to a
        // permission-only sheet.
        //
        // An absent flavor falls back to claude exactly like every hub config
        // route does (`sessions.ts` `/model`, `/effort`, `/permission-mode`:
        // `metadata?.flavor ?? 'claude'`). Without that fallback the `else`
        // branch below hid model *and* effort while permission modes still
        // rendered — the "权限能设置、思考强度看不到" state.
        // Only default to claude once there is an actual session record to
        // describe. The eager `config` placeholder (before detail and summary
        // land) must keep the picker hidden: defaulting it would advertise the
        // Claude presets for a codex session on the first frame.
        val flavor = detail?.metadata?.flavor ?: summary?.metadata?.flavor
            ?: if (detail != null || summary != null) DEFAULT_CONFIG_FLAVOR else null
        val model = detail?.model ?: summary?.model
        val modelOptions: List<CatalogOption>?
        var modelOptionsLoading = false
        var cursorModelGroups: List<CursorModelGroup>? = null
        var modelCatalogLoading = false
        var modelCatalogFailed = false
        var effort: String? = null
        var effortOptions: List<CatalogOption>? = null
        var displayModel: String? = null

        when (flavor) {
            "claude" -> {
                val catalog = (claudeCatalog as? ClaudeModelsState.Loaded)?.models.orEmpty()
                modelCatalogLoading = claudeCatalog is ClaudeModelsState.Loading
                modelCatalogFailed = claudeCatalog is ClaudeModelsState.Failed
                modelOptions = if (catalog.isNotEmpty()) {
                    ClaudeModels.catalogOptions(catalog, model)
                } else {
                    ModelCatalog.claudeModelOptions(model)
                }
                effort = detail?.effort ?: summary?.effort
                effortOptions = if (catalog.isNotEmpty()) {
                    ClaudeModels.effortOptionsForLevels(
                        currentEffort = effort,
                        levels = ClaudeModels.effortLevelsForModel(model, catalog),
                    )
                } else {
                    ModelCatalog.claudeEffortOptions(effort)
                }
            }
            "codex" -> {
                effort = detail?.modelReasoningEffort ?: summary?.modelReasoningEffort
                when (models) {
                    is CodexModels.Loaded -> {
                        modelOptions = models.models.map { summaryRow ->
                            CatalogOption(
                                value = summaryRow.id,
                                label = summaryRow.displayName + if (summaryRow.isDefault) " · default" else "",
                            )
                        }.distinctBy { it.value }
                        val selected = models.models.firstOrNull { it.id == model }
                            ?: models.models.firstOrNull { it.isDefault }
                        // Web parity: a catalog entry that advertises no
                        // levels keeps the static presets usable instead of
                        // hiding the effort column.
                        effortOptions = codexEffortOptions(effort, selected?.supportedReasoningEfforts)
                    }
                    is CodexModels.Loading -> {
                        modelOptions = emptyList()
                        modelOptionsLoading = true
                        effortOptions = codexEffortOptions(effort, null)
                    }
                    else -> {
                        // The per-session catalog needs an active session; a
                        // spawned child that just ended (or has not connected
                        // yet) fails that probe. Keep effort settable with the
                        // presets — the hub persists it for the next resume.
                        modelOptions = emptyList()
                        effortOptions = codexEffortOptions(effort, null)
                    }
                }
            }
            "cursor" -> {
                modelOptions = emptyList()
                modelOptionsLoading = models is CodexModels.Loading
                cursorModelGroups = (models as? CodexModels.CursorLoaded)?.groups
            }
            "agy" -> {
                when (agyCatalog) {
                    is AgyModelsState.Loaded -> {
                        val catalog = agyCatalog.models
                        val split = model?.let { agySplitModelId(it) }
                        val currentBase = split?.first ?: model
                        effort = detail?.effort ?: summary?.effort ?: split?.second
                        val bases = LinkedHashSet<String>()
                        val levelsByBase = mutableMapOf<String, MutableSet<String>>()
                        catalog.forEach { entry ->
                            val (base, level) = agySplitModelId(entry.modelId)
                            bases += base
                            if (level != null) {
                                levelsByBase.getOrPut(base) { mutableSetOf() } += level
                            }
                        }
                        modelOptions = buildList {
                            add(CatalogOption(value = null, label = "Default"))
                            bases.forEach { base ->
                                add(CatalogOption(value = base, label = agyBaseLabel(base, catalog)))
                            }
                        }
                        // 「默认」时 hub 里没有具体模型名，但 CLI 的默认模型本身是有
                        // 档位的（agy 默认 gemini-4-neon）。拿目录里第一个带档位的模型
                        // 兜底，这样「思考强度」这一行在默认状态下不会消失。
                        val fallbackBase = catalog
                            .firstOrNull { agySplitModelId(it.modelId).second != null }
                            ?.let { agySplitModelId(it.modelId).first }
                        val levels = (currentBase ?: fallbackBase)
                            ?.let { levelsByBase[it]?.toList() }
                            .orEmpty()
                        effortOptions = if (levels.isEmpty()) {
                            null
                        } else {
                            levels
                                .sortedBy { agyEffortOrder.indexOf(it).let { rank -> if (rank < 0) 99 else rank } }
                                .map { level -> CatalogOption(value = level, label = agyEffortLabel(level)) }
                        }
                        displayModel = currentBase
                    }
                    is AgyModelsState.Loading -> {
                        modelOptions = emptyList()
                        modelOptionsLoading = true
                        displayModel = model
                    }
                    else -> {
                        modelOptions = emptyList()
                        displayModel = model
                    }
                }
            }
            else -> modelOptions = null // Generic fallback: hide the picker.
        }

        return SessionConfigUi(
            flavor = flavor,
            active = detail?.active ?: summary?.active ?: false,
            controlledByUser = detail?.agentState?.controlledByUser == true && detail?.metadata?.capabilities?.concurrentClients != true,
            permissionMode = detail?.permissionMode,
            permissionModes = PermissionModes.forFlavor(flavor).filter {
                detail?.metadata?.capabilities?.concurrentClients != true || it != PermissionMode.SafeYolo
            },
            model = displayModel ?: model,
            modelOptions = modelOptions,
            modelOptionsLoading = modelOptionsLoading,
            cursorModelGroups = cursorModelGroups,
            effort = effort,
            effortOptions = effortOptions,
            modelCatalogLoading = modelCatalogLoading,
            modelCatalogFailed = modelCatalogFailed,
            providerUsage = usage,
        )
    }

    // ------------------------------------------------------------- internals --

    private suspend fun awaitWindowStore(): MessageWindowStore =
        windowStore.filterNotNull().first()

    private fun currentDetail(): Session? =
        sessionStore.currentDetail(sessionId)

    private fun currentFlavor(): String? =
        currentDetail()?.metadata?.flavor
            ?: sessionStore.sessions.value.firstOrNull { it.id == sessionId }?.metadata?.flavor

    /**
     * Flavor used by the **config** paths (model/effort pickers and their
     * POST routes). Same source as [currentFlavor], but an absent value
     * resolves to claude — the default every hub config route applies
     * (`sessions.ts`: `metadata?.flavor ?? 'claude'`). This keeps a spawned
     * child session (detail still loading, summary briefly missing) on the
     * claude effort control instead of dropping to the flavor-less sheet
     * that renders permission modes only.
     */
    /** Antigravity thinking levels, ordered the way the picker should show them. */
    private val agyEffortOrder = listOf("low", "medium", "high", "xhigh", "max")

    /** `gemini-4-neon-high` → (`gemini-4-neon`, `high`). */
    private fun agySplitModelId(id: String): Pair<String, String?> {
        val level = agyEffortOrder.firstOrNull { id.endsWith("-$it") }
        return if (level != null) id.removeSuffix("-$level") to level else id to null
    }

    /** Catalog display names carry the level (`Gemini 4 Neon (High)`); strip it for the base row. */
    private fun agyBaseLabel(base: String, catalog: List<AgyModelSummary>): String {
        val name = catalog.firstOrNull {
            it.name != null && agySplitModelId(it.modelId).first == base
        }?.name ?: return base
        return name
            .replace(Regex("""\s*\((low|medium|high|xhigh|max)\)\s*$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun agyEffortLabel(level: String): String = when (level.lowercase()) {
        "low" -> "Low"
        "medium" -> "Medium"
        "high" -> "High"
        "xhigh" -> "XHigh"
        "max" -> "Max"
        else -> level.replaceFirstChar { it.uppercaseChar() }
    }

    private fun configFlavor(): String = currentFlavor() ?: DEFAULT_CONFIG_FLAVOR

    /**
     * Codex reasoning-effort rows. Web parity
     * (`codexReasoningEffortOptions.ts`): the per-session catalog narrows
     * the list when it is available; without it the static presets stay
     * usable. Hiding the section instead left spawned children — whose
     * catalog endpoint requires an active session — with no effort control
     * at all.
     */
    private fun codexEffortOptions(currentEffort: String?, levels: List<String>?): List<CatalogOption> {
        val normalized = currentEffort?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "default" }
        val supported = levels?.takeIf { it.isNotEmpty() } ?: CODEX_EFFORT_PRESETS
        val options = mutableListOf(CatalogOption(value = null, label = "Default"))
        if (normalized != null && normalized !in supported) {
            options += CatalogOption(normalized, codexEffortLabel(normalized))
        }
        supported.forEach { level -> options += CatalogOption(level, codexEffortLabel(level)) }
        return options
    }

    private fun codexEffortLabel(level: String): String = when (level) {
        "low" -> "Low"
        "medium" -> "Medium"
        "high" -> "High"
        "xhigh" -> "XHigh"
        "max" -> "Max"
        "ultra" -> "Ultra"
        else -> level.replaceFirstChar { it.uppercaseChar() }
    }

    private class SessionLiveState(val active: Boolean, val thinking: Boolean)

    private fun currentSessionState(): SessionLiveState {
        val detail = currentDetail()
        if (detail != null) return SessionLiveState(detail.active, detail.thinking)
        val summary = sessionStore.sessions.value.firstOrNull { it.id == sessionId }
        return SessionLiveState(summary?.active ?: false, summary?.thinking ?: false)
    }

    private fun sessionStateFlow() = combine(
        sessionStore.sessionDetail(sessionId),
        summaryFlow(),
    ) { detail, summary ->
        SessionLiveState(
            active = detail?.active ?: summary?.active ?: false,
            thinking = detail?.thinking ?: summary?.thinking ?: false,
        )
    }

    private fun summaryFlow() = sessionStore.sessions
        .map { list -> list.firstOrNull { it.id == sessionId } }
        .distinctUntilChanged()

    private suspend fun restoreDraft() {
        val store = drafts ?: return
        val draft = runCatching { store.load(sessionId) }.getOrNull() ?: return
        if (composerText.value.isEmpty()) {
            composerText.value = draft
        }
    }

    private fun pipelineInputs(values: Array<Any?>): PipelineInputs {
        @Suppress("UNCHECKED_CAST")
        return PipelineInputs(
            window = values[0] as MessageWindowState,
            detail = values[1] as Session?,
            summary = values[2] as SessionSummary?,
            sessions = values[3] as List<SessionSummary>,
            machines = values[4] as List<Machine>,
            detailLoadFailed = values[5] as Boolean,
            permissionOverrides = values[6] as Map<String, PermissionRowOverride>,
        )
    }

    // ------------------------------------------------------------- pipeline --

    /**
     * 进聊天页第一帧的标题（2026-11-04）：先查会话缓存。
     *
     * 原来这里写 `sessionId.take(8)`，于是滑进来先看到一串十六进制，等详情
     * 回来再换成真名——顶栏在 300ms 内变一次字，看着像莫名其妙地闪了一下。
     */
    private fun cachedTitle(): String? {
        sessionStore.currentDetail(sessionId)?.let(::detailTitle)?.let { return it }
        val summary = sessionStore.sessions.value.firstOrNull { it.id == sessionId }
        return summary?.let(SessionListViewModel::sessionTitle)
    }

    /**
     * 进聊天页第一帧的连接状态（2026-12-14）：从列表点进来的会话，缓存里已经
     * 有 active。旧实现硬写 false，于是底部状态胶囊先亮「离线」灰点，等详情
     * 回来再跳「在线」——转场那半秒里连变四次（录屏 00:00.33–00:00.80）。
     */
    private fun cachedActive(): Boolean =
        sessionStore.currentDetail(sessionId)?.active
            ?: sessionStore.sessions.value.firstOrNull { it.id == sessionId }?.active
            ?: false

    private fun cachedSubtitle(): String? {
        val detail = sessionStore.currentDetail(sessionId)
        val summary = sessionStore.sessions.value.firstOrNull { it.id == sessionId }
        val flavor = detail?.metadata?.flavor ?: summary?.metadata?.flavor
        val machineId = detail?.metadata?.machineId ?: summary?.metadata?.machineId
        val machineLabel = machineId?.let { id ->
            val metadata = machineStore.machines.value.firstOrNull { it.id == id }?.metadata
            metadata?.displayName?.takeIf { it.isNotBlank() } ?: metadata?.host ?: id.take(8)
        }
        val worktree = (detail?.metadata?.worktree ?: summary?.metadata?.worktree)
            ?.let { it.name.ifBlank { it.branch } }
        return listOfNotNull(flavor?.let(Flavors::label), machineLabel, worktree)
            .takeIf { it.isNotEmpty() }
            ?.joinToString(" · ")
    }

    private fun initialState() = ChatUiState(
        sessionId = sessionId,
        header = ChatHeaderUi(
            title = cachedTitle() ?: sessionId.take(8),
            subtitle = cachedSubtitle(), active = cachedActive(), thinking = false,
        ),
        flavor = null,
        basePath = null,
        blocks = emptyList(),
        permissionOverrides = emptyMap(),
        hasMore = false,
        isLoadingOlder = false,
        isSyncingTail = true,
        isInitialLoading = true,
        loadFailed = false,
        warning = null,
        tailRevision = 0,
    )

    private var lastTrace: String? = null

    /** 已经成功上报过的内容版本，避免同一版本反复 PUT。 */
    private var lastReportedRevision: Long = -1L

    private suspend fun reportReadRevision(revision: Long, expectedVersion: Long) {
        val report = markRead ?: return
        repeat(MARK_READ_MAX_ATTEMPTS) { attempt ->
            try {
                report(sessionId, revision, expectedVersion)
                lastReportedRevision = revision
                return
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                if (attempt == MARK_READ_MAX_ATTEMPTS - 1) return
                delay(MARK_READ_RETRY_BASE_DELAY_MS shl attempt)
            }
        }
    }

    private fun buildUiState(inputs: PipelineInputs): ChatUiState {
        val window = inputs.window
        // 诊断探针：窗口层面什么时候改内容（模式、历史版本、裁剪、重置标记）。
        run {
            val line = "msgs=${window.messages.size} hist=${window.historyVersion} " +
                "mode=${window.viewMode} more=${window.hasMore} reset=${window.requiresLatestReset}"
            if (line != lastTrace) {
                lastTrace = line
                DiagnosticTrace.log("window", line)
            }
        }

        // Queued-not-yet-invoked rows belong to the composer bar, not the
        // thread — shared predicate with the window store, like the web.
        val visibleMessages = window.messages.filter { !it.isQueuedForInvocation }

        val normalized = ArrayList<NormalizedMessage>(visibleMessages.size)
        val seen = HashSet<String>(visibleMessages.size * 2)
        for (message in visibleMessages) {
            if (!seen.add(message.id)) continue
            val cached = normalizeCache[message.id]
            if (cached != null && cached.source === message) {
                cached.normalized?.let(normalized::add)
                continue
            }
            // Re-attach the window row's client-side status after normalizing
            // the bare wire (web parity: `normalize.ts` copies `message.status`
            // onto the normalized row). Without this, failed sends never render
            // as failed and tap-to-retry can't trigger. Memo-safe: status
            // changes always allocate a new row instance (B-M2c contract).
            val bare = normalizeDecryptedMessage(message.wire)
            val rowStatus = message.status
            val next = if (bare is NormalizedMessage.User && (rowStatus != null || message.steered)) {
                bare.copy(
                    status = rowStatus?.wire ?: bare.status,
                    steered = bare.steered || message.steered,
                )
            } else {
                bare
            }
            normalizeCache[message.id] = NormalizeCacheEntry(message, next)
            next?.let(normalized::add)
        }
        normalizeCache.keys.retainAll(seen)

        val agentState = inputs.detail?.agentState
        val reduced = reduceChatBlocks(normalized, agentState)
        val visibleBlocks = buildVisibleChatBlocks(
            reduced.blocks,
            ToolGroupingOptions(hasMoreMessages = window.hasMore, previousGroups = previousGroups),
        )
        previousGroups = visibleBlocks.filterIsInstance<ToolGroupBlock>()
        inspection.update(visibleBlocks, window.epoch)
        val sources = visibleBlocks.mapNotNull { block ->
            when (block) {
                is AgentTextBlock -> block.text
                is AgentReasoningBlock -> block.text
                is ToolCallBlock -> planProposalMarkdown(block.tool)
                else -> null
            }
        }.toSet()
        // buildUiState runs on pipelineDispatcher, before these rows reach UI.
        markdownCache.prepare(sources - previousMarkdownSources)
        previousMarkdownSources = sources

        prunePermissionOverrides(agentState, inputs.permissionOverrides)

        val isEmpty = visibleBlocks.isEmpty()
        // syncGeneration 0 = no tail sync has even begun (the moment between
        // open and syncTail) — still "loading", never a flash of empty state.
        val syncSettled = !window.isSyncingTail && window.syncGeneration > 0
        // 分叉能力与落点只在会话详情里，摘要没有；没拉到详情就一律当「不支持」。
        val detailMetadata = inputs.detail?.metadata
        val history = detailMetadata?.capabilities?.conversationHistory
        val header = buildHeader(inputs)
        val pendingApprovals = agentState?.requests?.entries
            ?.sortedBy { it.value.createdAt ?: 0L }
            ?.map { (id, request) ->
                PendingApprovalUi(
                    id = id,
                    tool = request.tool,
                    preview = getInputStringAny(
                        request.arguments,
                        listOf(
                            "command", "cmd", "file_path", "path", "url",
                            "query", "description", "prompt",
                        ),
                    ),
                    createdAt = request.createdAt,
                )
            }
            .orEmpty()
        val turnProcesses = buildTurnProcessSummaries(
            visibleBlocks = visibleBlocks,
            thinking = header.thinking,
            pendingApprovals = pendingApprovals,
        )
        val mascotState = resolveMascotState(
            thinking = header.thinking,
            pendingApprovals = pendingApprovals,
            visibleBlocks = visibleBlocks,
        )
        val projectedBlocks = transcriptProjection.project(visibleBlocks)
        val seenTextBlockIds = HashSet<String>()
        val transcriptRows = groupTranscriptItems(
            blocks = projectedBlocks,
            thinking = header.thinking,
            markdownPieceCountForBlock = { blockId, text ->
                seenTextBlockIds.add(blockId)
                val count = app.hapi.companion.ui.markdown.markdownPieceCountNonBlocking(
                    text = text,
                    cache = markdownCache,
                    fallback = previousBlockPieceCounts[blockId] ?: 1,
                )
                previousBlockPieceCounts[blockId] = count
                count
            },
            markdownCache = markdownCache,
        )
        previousBlockPieceCounts.keys.retainAll(seenTextBlockIds)
        val imageGallery = projectedBlocks
            .filterIsInstance<app.hapi.protocol.chat.GeneratedImageBlock>()
            .distinctBy { it.imageId }
            .map { app.hapi.companion.feature.chat.blocks.ChatImageEntry(it.imageId, it.fileName) }
        return ChatUiState(
            sessionId = sessionId,
            header = header,
            flavor = inputs.detail?.metadata?.flavor ?: inputs.summary?.metadata?.flavor,
            basePath = inputs.detail?.metadata?.path ?: inputs.summary?.metadata?.path,
            blocks = projectedBlocks,
            processSteps = visibleBlocks.filterIsInstance<ToolCallBlock>().filter(::opensToolProcess)
                .associate { it.id to it.children.size },
            permissionOverrides = inputs.permissionOverrides,
            hasMore = window.hasMore,
            isLoadingOlder = window.isLoadingMore,
            isSyncingTail = window.isSyncingTail,
            isInitialLoading = isEmpty && !syncSettled && window.warning == null,
            loadFailed = isEmpty && syncSettled &&
                (window.warning != null || inputs.detailLoadFailed),
            warning = window.warning,
            tailRevision = window.tailRevision,
            historyVersion = window.historyVersion,
            messagesVersion = window.messagesVersion,
            requiresLatestReset = window.requiresLatestReset,
            latestUsage = reduced.latestUsage,
            runStatus = buildChatRunStatus(
                goal = reduced.latestGoal,
                todos = inputs.detail?.todos,
                blocks = visibleBlocks,
                backgroundTasks = inputs.detail?.backgroundTasks,
            ),
            pendingPermissions = agentState?.requests?.size ?: 0,
            pendingApprovals = pendingApprovals,
            // 分叉能力 / 落点：只看会话详情，摘要里没有这些字段。**不做乐观假设**。
            forkCurrent = history?.forkCurrent == true,
            forkAtMessage = history?.forkAtMessage == true,
            historyPoints = detailMetadata?.conversationHistoryPoints
                ?.filterValues { it }?.keys.orEmpty(),
            shareTurnInfo = buildShareTurnInfo(inputs),
            turnProcesses = turnProcesses,
            mascot = mascotState,
            transcriptRows = transcriptRows,
            imageGallery = imageGallery,
        )
    }

    /** A settled request (gone from `agentState.requests`) drops its override. */
    private fun prunePermissionOverrides(
        agentState: AgentState?,
        overrides: Map<String, PermissionRowOverride>,
    ) {
        if (overrides.isEmpty()) return
        // A missing agentState means the detail is (re)loading, not that the
        // requests settled — never prune on absence of evidence.
        if (agentState == null) return
        val pendingIds = agentState.requests?.keys ?: emptySet()
        val stale = overrides.keys.filter { it !in pendingIds }
        if (stale.isEmpty()) return
        permissionOverrides.update { current -> current - stale.toSet() }
    }

    /**
     * 分享卡片头部的会话事实：标题沿用顶栏级联，其余缺失项直接不显示。
     */
    private fun buildShareTurnInfo(inputs: PipelineInputs): ShareTurnSessionInfo {
        val detail = inputs.detail
        val summary = inputs.summary
        return ShareTurnSessionInfo(
            title = detail?.let(::detailTitle)
                ?: summary?.let(SessionListViewModel::sessionTitle)
                ?: sessionId.take(8),
            flavor = detail?.metadata?.flavor ?: summary?.metadata?.flavor,
            machineLabel = machineDisplayName(inputs),
            lastActiveAtMs = positiveTimestamp(
                detail?.activeAt ?: detail?.updatedAt ?: detail?.createdAt,
            ) ?: positiveTimestamp(summary?.activeAt ?: summary?.updatedAt),
            modelId = detail?.model ?: summary?.model,
            modelReasoningEffort = detail?.modelReasoningEffort ?: summary?.modelReasoningEffort,
            effort = detail?.effort ?: summary?.effort,
            serviceTier = detail?.serviceTier,
            createdAtMs = positiveTimestamp(detail?.createdAt),
            updatedAtMs = positiveTimestamp(detail?.updatedAt),
            worktreeBranch = (detail?.metadata?.worktree ?: summary?.metadata?.worktree)
                ?.let { it.name.ifBlank { it.branch } },
        )
    }

    private fun positiveTimestamp(value: Long?): Long? = value?.takeIf { it > 0 }

    /** Display name of the machine a session runs on; null when unknown. */
    private fun machineDisplayName(inputs: PipelineInputs): String? {
        val machineId = inputs.detail?.metadata?.machineId ?: inputs.summary?.metadata?.machineId
        return machineId?.let { id ->
            val metadata = inputs.machines.firstOrNull { it.id == id }?.metadata
            metadata?.displayName?.takeIf { it.isNotBlank() } ?: metadata?.host ?: id.take(8)
        }
    }

    private fun buildHeader(inputs: PipelineInputs): ChatHeaderUi {
        val detail = inputs.detail
        val summary = inputs.summary

        // Detail first — the fresher source once loaded (this pipe patches it
        // live); a detail without usable metadata falls through to the list
        // summary, then to the id prefix (`getSessionTitle` cascade).
        val title = detail?.let(::detailTitle)
            ?: summary?.let(SessionListViewModel::sessionTitle)
            ?: sessionId.take(8)
        val parentSessionId = detail?.metadata?.parentSessionId?.takeIf { it.isNotBlank() }
            ?: summary?.metadata?.parentSessionId?.takeIf { it.isNotBlank() }
        val parentName = parentSessionId?.let { id ->
            inputs.sessions.firstOrNull { it.id == id }
                ?.let(SessionListViewModel::sessionTitle)
                ?: id.take(8)
        }

        val flavor = detail?.metadata?.flavor ?: summary?.metadata?.flavor
        val machineId = detail?.metadata?.machineId ?: summary?.metadata?.machineId
        val machineLabel = machineId?.let { id ->
            val metadata = inputs.machines.firstOrNull { it.id == id }?.metadata
            metadata?.displayName?.takeIf { it.isNotBlank() } ?: metadata?.host ?: id.take(8)
        }
        val worktree = (detail?.metadata?.worktree ?: summary?.metadata?.worktree)
            ?.let { it.name.ifBlank { it.branch } }
        val subtitle = listOfNotNull(flavor?.let(Flavors::label), machineLabel, worktree)
            .takeIf { it.isNotEmpty() }
            ?.joinToString(" · ")

        return ChatHeaderUi(
            title = title,
            subtitle = subtitle,
            flavor = flavor,
            name = detail?.metadata?.name ?: summary?.metadata?.name,
            parentSessionId = parentSessionId,
            parentName = parentName,
            active = detail?.active ?: summary?.active ?: false,
            thinking = detail?.thinking ?: summary?.thinking ?: false,
            backgroundTaskCount = detail?.backgroundTaskCount ?: summary?.backgroundTaskCount ?: 0,
        )
    }

    /** Detail title cascade; null when the metadata carries nothing usable. */
    private fun detailTitle(detail: Session): String? {
        val metadata = detail.metadata ?: return null
        metadata.name?.takeIf { it.isNotEmpty() }?.let { return it }
        metadata.summary?.text?.takeIf { it.isNotEmpty() }?.let { return it }
        return metadata.path.split('/').lastOrNull { it.isNotEmpty() }
    }

    private companion object {
        /**
         * Hub parity for config routing: `sessions.ts` resolves
         * `metadata?.flavor ?? 'claude'` on `/model`, `/effort` and
         * `/permission-mode`.
         */
        const val DEFAULT_CONFIG_FLAVOR: String = "claude"

        /** Web `CODEX_REASONING_EFFORT_PRESETS` — fallback while the per-session catalog is unavailable. */
        val CODEX_EFFORT_PRESETS: List<String> = listOf("low", "medium", "high", "xhigh")

        /**
         * 本地配置写入的保护窗：这段时间内旧 SSE 事件重放不能把刚写入的
         * model/effort 改回去（详见 [ConfigWriteGuard]）。
         */
        const val CONFIG_WRITE_GUARD_MS: Long = 15_000

        /** Web-equivalent render batching for the pipeline (the "sample(100ms)"). */
        const val PIPELINE_INTERVAL_MS: Long = 100

        const val DRAFT_SAVE_DEBOUNCE_MS: Long = 300

        /** 已读上报最多三次；失败不推进水位，后续版本或重进会话可再试。 */
        const val MARK_READ_MAX_ATTEMPTS: Int = 3
        const val MARK_READ_RETRY_BASE_DELAY_MS: Long = 500

        /**
         * 「聊天记录」面板最多再翻几页、总共留多少条。
         *
         * 索引构建用它：窗口的保留上限是 2000 条（`HubGraph.historyRetentionLimit`），
         * 8 页 × 200 + 预载 ≈ 1640，留出余量，绝不越界。
         */
        const val MAX_INDEX_PAGES: Int = 8
        const val INDEX_MESSAGE_CAP: Int = 1_600

        /**
         * 深跳（点搜索命中）的翻页预算（2026-12-13）。
         *
         * 和索引不同，深跳必须真的把那一页翻进窗口：历史模式超上限时从**最新
         * 那端**挤人，窗口一路往回滑，目标迟早进窗。30 页 ≈ 6000 条，再配
         * 12 秒上限，足够覆盖几个月的会话；超时就报「跳转失败」，不无限转。
         */
        const val MAX_JUMP_PAGES: Int = 30
        const val JUMP_LOAD_BUDGET_MS: Long = 12_000

        /** 建索引时每次「只看不并」取多少条、最多花多久（跨多次打开累计完成）。 */
        const val HISTORY_INDEX_PAGE: Int = 200
        const val HISTORY_INDEX_BUDGET_MS: Long = 8_000

        fun Exception.isSessionInactive(): Boolean =
            this is ApiError && status == 409 && code == "session_inactive"

        /**
         * Codex-style approval UX (`PermissionFooter.isCodexSession`): codex
         * family or cursor flavor, or a codex-dialect tool name.
         */
        fun isCodexPermissionUx(flavor: String?, toolName: String?): Boolean =
            Flavors.isCodexFamily(flavor) ||
                flavor == "cursor" ||
                toolName?.let { name ->
                    name.startsWith("Codex") || name.startsWith("Gemini") ||
                        name.startsWith("OpenCode") || name.startsWith("Copilot") ||
                        name.startsWith("Cursor")
                } == true
    }

    /**
     * 预热命中时把已开的 store 作为首个窗口值（2026-12-14）。
     *
     * 必须放在类体最末：Kotlin 按声明顺序执行属性初始化与 init 块。
     * `uiState`/`queuedRows` 是 `SharingStarted.Eagerly` 的 stateIn，构造期
     * 就在 Default 线程起协程；若在属性初始化阶段就给出非空 store，协程会
     * 抢在 `queuedOrder`（2407 行）等后置字段初始化之前执行 buildQueuedRows，
     * 读到 null 直接崩（2026-12-14 真机：点会话必崩 NPE）。种子挪到这里，
     * 保证所有字段就绪后才让流水线拿到第一个值。
     */
    init {
        windowStore.value = messageWindows.peekNow(sessionId)
    }
}
