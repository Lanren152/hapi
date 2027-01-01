package app.hapi.data.store

import app.hapi.data.api.MessagesApi
import app.hapi.data.api.MessagesQuery
import app.hapi.protocol.chat.AGENT_MESSAGE_PAYLOAD_TYPE
import app.hapi.protocol.window.MessageMerge
import app.hapi.protocol.window.MessagePosition
import app.hapi.protocol.window.MessageStatus
import app.hapi.protocol.window.MessageViewMode
import app.hapi.protocol.window.MessageWindowLogic
import app.hapi.protocol.window.HISTORY_WINDOW_SIZE
import app.hapi.protocol.window.MessageWindowState
import app.hapi.protocol.window.OlderLoadOutcome
import app.hapi.protocol.window.INITIAL_PAGE_SIZE
import app.hapi.protocol.window.OLDER_LOAD_WINDOW_SIZE
import app.hapi.protocol.window.PAGE_SIZE
import app.hapi.protocol.window.VISIBLE_WINDOW_SIZE
import app.hapi.protocol.window.WindowMessage
import app.hapi.protocol.window.asWindowMessage
import app.hapi.protocol.window.buildOptimisticMessage
import app.hapi.protocol.wire.AttachmentMetadata
import app.hapi.protocol.wire.MessageContextResponse
import app.hapi.protocol.wire.MessagesResponse
import app.hapi.protocol.wire.SyncEvent
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the chat screen renders — mirror of the web `useMessages` return shape. */
data class MessageWindowUiState(
    val messages: List<WindowMessage>,
    val hasMore: Boolean,
    val isSyncingTail: Boolean,
    val isLoadingMore: Boolean,
    val warning: String?,
    val viewMode: MessageViewMode,
    val messagesVersion: Long,
    val historyVersion: Long,
    val tailRevision: Long,
)

/**
 * Per-session message window orchestration — the async half of the web
 * reference `web/src/lib/message-window-store.ts`, driving the pure
 * transitions in `MessageWindowLogic` over a [StateFlow].
 *
 * Concurrency model: the web store is single-threaded JS whose interleaving
 * points are its `await`s; here every synchronous read-modify-write segment
 * between transport calls runs under [stateMutex], and the generation
 * counters + request-baseline identity checks (ported as-is) handle whatever
 * interleaves across the api calls — which are deliberately made **outside**
 * the lock. Tail syncs are single-flight per session with an optional
 * trailing re-run, exactly like the web `TailSyncController`.
 */
class MessageWindowStore(
    val sessionId: String,
    private val api: MessagesApi,
    private val scope: CoroutineScope,
    private val snapshots: WindowSnapshots? = null,
    initialState: MessageWindowState? = null,
    private val historyRetentionLimit: Int = HISTORY_WINDOW_SIZE,
) {
    private val stateMutex = Mutex()
    private val _state = MutableStateFlow((initialState ?: MessageWindowLogic.createState(sessionId))
        .copy(historyRetentionLimit = historyRetentionLimit))

    /** The full window state (UI projects what it needs; see [uiState]). */
    val state: StateFlow<MessageWindowState> = _state.asStateFlow()

    /**
     * UI-facing projection — the fields the web `useMessages` hook returns;
     * cursor/generation internals stay off the render path.
     */
    val uiState: Flow<MessageWindowUiState> = state
        .map { current ->
            MessageWindowUiState(
                messages = current.messages,
                hasMore = current.hasMore,
                isSyncingTail = current.isSyncingTail,
                isLoadingMore = current.isLoadingMore,
                warning = current.warning,
                viewMode = current.viewMode,
                messagesVersion = current.messagesVersion,
                historyVersion = current.historyVersion,
                tailRevision = current.tailRevision,
            )
        }
        .distinctUntilChanged()

    // ------------------------------------------------------- tail controller --

    private val controllerLock = Any()
    private var running: TailRun? = null
    private var trailingRequested = false

    /** Bumped by [clear]/[seedFrom] so a finished run stops chaining trailing runs. */
    private var controllerEpoch = 0

    private class TailRun(val prefersLatest: Boolean, val pendingRecovery: Boolean) {
        lateinit var job: Deferred<Unit>
    }

    private sealed interface SyncDecision {
        data class Await(val job: Deferred<Unit>) : SyncDecision
        data class Drain(val observed: Deferred<Unit>) : SyncDecision
    }

    /**
     * Run (or join) a tail sync (web `syncTailMessages`). With
     * [ensureAfterCurrent] the call drains: if a run is already in flight, a
     * trailing run is requested and awaited, so the caller returns only after
     * a sync that STARTED at or after this call.
     */
    suspend fun syncTail(ensureAfterCurrent: Boolean = false, allowingHistoryReset: Boolean = false) {
        if (allowingHistoryReset) {
            val (epoch, pending) = synchronized(controllerLock) { controllerEpoch to running?.job }
            pending?.join()
            val job = synchronized(controllerLock) {
                if (epoch != controllerEpoch) return
                startTailSyncLocked(allowingHistoryReset = true)
            }
            job.join()
            return
        }
        val decision: SyncDecision = synchronized(controllerLock) {
            val current = running
            val state = _state.value
            when {
                current == null -> SyncDecision.Await(startTailSyncLocked())
                state.preferLatestOnActivation || state.pendingGapRecovery ->
                    // 已在跑的同步在启动时快照了自己的模式：新请求的 latest
                    // 对齐（缓存再入或 gap recovery）不能被更早的 run 用普通
                    // 游标合并/整体替换盖掉（A4）。
                    when {
                        current.prefersLatest && !state.pendingGapRecovery ->
                            SyncDecision.Await(current.job)
                        current.pendingRecovery && state.pendingGapRecovery ->
                            SyncDecision.Await(current.job)
                        else -> {
                            trailingRequested = false
                            SyncDecision.Await(startTailSyncLocked())
                        }
                    }
                !ensureAfterCurrent -> SyncDecision.Await(current.job)
                else -> {
                    trailingRequested = true
                    SyncDecision.Drain(current.job)
                }
            }
        }
        when (decision) {
            is SyncDecision.Await -> decision.job.join()
            is SyncDecision.Drain -> drainTailSync(decision.observed)
        }
    }

    private fun startTailSyncLocked(allowingHistoryReset: Boolean = false): Deferred<Unit> {
        val epoch = controllerEpoch
        val run = TailRun(
            prefersLatest = _state.value.preferLatestOnActivation,
            pendingRecovery = _state.value.pendingGapRecovery,
        )
        // UNDISPATCHED mirrors the web: `runTailSync` executes to its first true
        // suspension (normally the api call) before `startTailSync` returns, so
        // `beginTailSync`'s generation bump lands synchronously and an in-flight
        // run it replaces cannot commit another page in between.
        run.job = scope.async(start = CoroutineStart.UNDISPATCHED) { runTailSync(allowingHistoryReset) }
        running = run
        run.job.invokeOnCompletion {
            synchronized(controllerLock) {
                if (controllerEpoch != epoch || running !== run) return@invokeOnCompletion
                running = null
                if (!trailingRequested) return@invokeOnCompletion
                trailingRequested = false
                startTailSyncLocked()
            }
        }
        return run.job
    }

    /** Web `waitForTailSyncDrain`: follow the chain until no newer run exists. */
    private suspend fun drainTailSync(observed: Deferred<Unit>) {
        val epoch = synchronized(controllerLock) { controllerEpoch }
        var current: Deferred<Unit>? = observed
        while (current != null) {
            current.join()
            current = synchronized(controllerLock) {
                if (controllerEpoch != epoch) return
                val next = running?.job
                if (next != null && next !== current) next else null
            }
        }
    }

    private fun isCurrentTailSync(generation: Long): Boolean =
        _state.value.syncGeneration == generation

    private suspend fun runTailSync(allowingHistoryReset: Boolean) {
        val generation = update { MessageWindowLogic.beginTailSync(it) }.syncGeneration
        try {
            val initial = _state.value
            val initialCursor = initial.newestPosition
            val preferLatestOnActivation = initial.preferLatestOnActivation
            val pendingGapRecovery = initial.pendingGapRecovery
            val canIncrement = initialCursor != null
                && initial.epoch != null
                && !initial.requiresLatestReset
                // Gap recovery 必须跑游标补齐，哪怕缓存再入要求直接拿最新页：
                // 激活捷径只取最新行，会让「缓存尾 → 最新页」之间的行永远够不到。
                && (!preferLatestOnActivation || pendingGapRecovery)

            if (canIncrement && preferLatestOnActivation) {
                // recovery 的补齐 + 最新页对齐涵盖了缓存再入刷新；本次 run 先
                // 摘掉激活标志，否则会强行中断补齐循环。
                update { previous ->
                    if (previous.syncGeneration != generation) return@update previous
                    previous.copy(preferLatestOnActivation = false)
                }
            }

            if (!canIncrement) {
                val requestBaseline = baseline()
                val latestPageSize = if (initial.requiresLatestReset || pendingGapRecovery || initialCursor != null) {
                    PAGE_SIZE
                } else {
                    INITIAL_PAGE_SIZE
                }
                val response = api.getMessages(sessionId, MessagesQuery.Latest(limit = latestPageSize))
                if (!isCurrentTailSync(generation)) return
                update { previous ->
                    if (previous.syncGeneration != generation) return@update previous
                    // Even truncated history must validate the server epoch:
                    // a replay gap may have hidden messages-invalidated.
                    // Preserve its reading anchor only after that validation.
                    if (!allowingHistoryReset && previous.viewMode == MessageViewMode.History &&
                        previous.requiresLatestReset && previous.epoch != null &&
                        !response.page.reset && response.page.epoch == previous.epoch) return@update previous
                    MessageWindowLogic.applyLatestResponse(
                        previous,
                        response.windowMessages(),
                        response.page,
                        replaceServerRows = initial.requiresLatestReset
                            || (preferLatestOnActivation && !pendingGapRecovery)
                            || response.page.reset,
                        requestBaseline = requestBaseline,
                    ).copy(preferLatestOnActivation = false, pendingGapRecovery = false)
                }
                finishTailSync(generation, warning = null)
                return
            }

            var after: MessagePosition = initialCursor!!
            var until: MessagePosition? = null
            var catchUpReset = false
            while (true) {
                val requestBaseline = baseline()
                val response = api.getMessages(
                    sessionId,
                    MessagesQuery.After(
                        afterAt = after.at,
                        afterSeq = after.seq,
                        untilAt = until?.at,
                        untilSeq = until?.seq,
                        epoch = initial.epoch!!,
                        limit = PAGE_SIZE,
                    ),
                )
                if (!isCurrentTailSync(generation)) return

                if (response.page.reset || response.page.direction == "latest") {
                    catchUpReset = true
                    update { previous ->
                        if (previous.syncGeneration != generation) return@update previous
                        MessageWindowLogic.applyLatestResponse(
                            previous,
                            response.windowMessages(),
                            response.page,
                            replaceServerRows = true,
                            requestBaseline = requestBaseline,
                        ).copy(pendingGapRecovery = false, preferLatestOnActivation = false)
                    }
                    break
                }

                val nextAfter = MessageWindowLogic.pagePosition(response.page.nextAfterAt, response.page.nextAfterSeq)
                val snapshotHead =
                    MessageWindowLogic.pagePosition(response.page.snapshotHeadAt, response.page.snapshotHeadSeq)
                if (until == null) {
                    until = snapshotHead
                }

                update { previous ->
                    if (previous.syncGeneration != generation) return@update previous
                    MessageWindowLogic.applyAfterPage(previous, response.windowMessages(), response.page, nextAfter)
                }

                val current = _state.value
                if (
                    current.requiresLatestReset
                    || current.preferLatestOnActivation
                    || !response.page.hasMore
                    || nextAfter == null
                ) {
                    break
                }
                if (nextAfter <= after) {
                    throw IllegalStateException("Message tail cursor did not advance")
                }
                after = nextAfter
            }

            if (pendingGapRecovery) {
                if (catchUpReset) {
                    // 补齐期间服务端已经给了 reset 裁决：窗口已被权威替换，
                    // 没有需要再刷新的东西。
                    update { previous ->
                        if (previous.syncGeneration != generation) return@update previous
                        previous.copy(pendingGapRecovery = false, preferLatestOnActivation = false)
                    }
                } else if (_state.value.requiresLatestReset) {
                    // 补齐把窗口的历史预算撑爆了：prepend 裁剪丢掉了刚补上的
                    // 新行并标了 reset。此时再对齐最新页会把「reset 窗口」和
                    // 「最新页」之间的行夹断，两个游标都够不到——保留 reset
                    // 要求和 recovery 标志，等下一次权威替换收口。
                } else {
                    // 游标补齐成功后才允许对齐最新页：补齐失败时不能推进
                    // 最新页，否则缓存尾与页之间的行会落到新 newest 游标
                    // 之下。补齐失败时上面的 catch 会跳过本段，原游标和标志
                    // 都会留下，下次同步重试整个 recovery。
                    val requestBaseline = baseline()
                    val response = api.getMessages(sessionId, MessagesQuery.Latest(limit = PAGE_SIZE))
                    if (!isCurrentTailSync(generation)) return
                    update { previous ->
                        if (previous.syncGeneration != generation) return@update previous
                        // 裁剪按窗口自己的已加载历史预算（最多 800 行 older-load
                        // 上限）：没有新消息的重连不驱逐读者已经加载的行。
                        val trimLimit = minOf(
                            OLDER_LOAD_WINDOW_SIZE,
                            maxOf(VISIBLE_WINDOW_SIZE, previous.messages.size),
                        )
                        MessageWindowLogic.applyLatestResponse(
                            previous,
                            response.windowMessages(),
                            response.page,
                            replaceServerRows = response.page.reset
                                || (previous.epoch != null && response.page.epoch != previous.epoch),
                            requestBaseline = requestBaseline,
                            trimLimit = trimLimit,
                        ).copy(pendingGapRecovery = false, preferLatestOnActivation = false)
                    }

                    // 断线前缓存的工具调用行可能在断线期间被原地补全；如果之后
                    // 又来了超过一页的新行，游标补齐（只有新行）和最新页都够
                    // 不到它。用 message-context 端点按 id 刷新这些保留的非终
                    // 态工具行：有上限（最新的优先），补齐已经送达的（>= 恢复
                    // 游标）跳过。
                    val pageOldest = MessageWindowLogic.pagePosition(response.page.nextBeforeAt, response.page.nextBeforeSeq)
                    if (pageOldest != null) {
                        val refreshCandidates = _state.value.messages
                            .filter { message ->
                                val position = MessageWindowLogic.messagePosition(message)
                                if (position == null || position >= pageOldest) return@filter false
                                if (initialCursor != null && position > initialCursor) return@filter false
                                isNonTerminalToolCallRow(message)
                            }
                            .sortedByDescending { MessageWindowLogic.messagePosition(it)!! }
                            .take(GAP_ROW_REFRESH_LIMIT)
                        for (candidate in refreshCandidates) {
                            val context = api.getMessageContext(sessionId, candidate.id)
                            if (!isCurrentTailSync(generation)) return
                            val refreshed = context?.messages?.find { it.id == candidate.id }?.asWindowMessage()
                            if (refreshed == null) {
                                // 上下文端点里已经找不到这行：保持原样并收尾，
                                // 早退会把窗口永远停在 syncing。
                                finishTailSync(generation, "Failed to refresh a merged tool call")
                                return
                            }
                            if (context.page.epoch != _state.value.epoch) {
                                // 刷新回来的 epoch 不同：期间服务端行可能被删了。
                                // 标记窗口等权威替换，别拿旧快照对齐。
                                update { previous ->
                                    if (previous.syncGeneration != generation) return@update previous
                                    previous.copy(requiresLatestReset = true)
                                }
                                finishTailSync(generation, "Failed to refresh a merged tool call")
                                return
                            }
                            update { previous ->
                                if (previous.syncGeneration != generation) return@update previous
                                MessageWindowLogic.mergeRefreshedRow(previous, refreshed)
                            }
                        }
                    }
                }
            }

            finishTailSync(generation, warning = null)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            if (!isCurrentTailSync(generation)) return
            finishTailSync(generation, error.message ?: "Failed to synchronize messages")
        }
    }

    private suspend fun finishTailSync(generation: Long, warning: String?) {
        update { MessageWindowLogic.finishTailSync(it, generation, warning) }
        persist()
    }

    // ---------------------------------------------------------- older pages --

    /** 只读一页历史，**不并入窗口**（建聊天记录索引专用）。 */
    suspend fun peekOlder(beforeAt: Long, beforeSeq: Long, limit: Int): OlderPeek {
        val response = api.getMessages(
            sessionId,
            MessagesQuery.Before(beforeAt = beforeAt, beforeSeq = beforeSeq, limit = limit),
        )
        val page = response.page
        return OlderPeek(
            messages = response.messages.map { it.asWindowMessage() },
            hasMore = page.hasMore,
            nextBeforeAt = page.nextBeforeAt,
            nextBeforeSeq = page.nextBeforeSeq,
            epoch = page.epoch,
        )
    }


    /**
     * Load one older page (web `fetchOlderMessages`). On an epoch mismatch
     * the window is invalidated and a full tail sync (`ensureAfterCurrent`)
     * runs before the `stopped/epoch-reset` outcome is returned.
     * [onBeforeApply] runs while the state lock is held (mirror of the web's
     * synchronous updater) — it must not call back into this store.
     */
    suspend fun fetchOlder(onBeforeApply: ((Long) -> Boolean)? = null): OlderLoadOutcome {
        // Reserve atomically: concurrent consumers must not both pass the
        // precheck before either publishes isLoadingMore.
        val (initial, precheck) = stateMutex.withLock {
            val initial = _state.value
            val check = MessageWindowLogic.olderLoadPrecheck(initial)
            if (check is MessageWindowLogic.OlderPrecheck.Proceed) {
                _state.value = MessageWindowLogic.beginOlderLoad(initial, initial.olderGeneration + 1)
            }
            initial to check
        }
        when (precheck) {
            is MessageWindowLogic.OlderPrecheck.Stop -> return OlderLoadOutcome.Stopped(precheck.reason)
            is MessageWindowLogic.OlderPrecheck.Proceed -> {
                val before = precheck.before
                val generation = initial.olderGeneration + 1
                return try {
                    val response = api.getMessages(
                        sessionId,
                        MessagesQuery.Before(beforeAt = before.at, beforeSeq = before.seq, limit = PAGE_SIZE),
                    )
                    currentCoroutineContext().ensureActive()
                    if (_state.value.olderGeneration != generation) {
                        return OlderLoadOutcome.Stopped(OlderLoadOutcome.StopReason.Invalidated)
                    }

                    if (initial.epoch != null && response.page.epoch != initial.epoch) {
                        update { MessageWindowLogic.applyOlderEpochMismatch(it, generation) }
                        syncTail(ensureAfterCurrent = true)
                        return OlderLoadOutcome.Stopped(OlderLoadOutcome.StopReason.EpochReset)
                    }

                    if (response.page.hasMore) {
                        val at = response.page.nextBeforeAt
                        val seq = response.page.nextBeforeSeq
                        if (at == null || seq == null || MessagePosition(at, seq) >= before) {
                            update { MessageWindowLogic.failOlderLoad(it, generation,
                                "Message history cursor did not advance") }
                            return OlderLoadOutcome.Stopped(OlderLoadOutcome.StopReason.CursorDidNotAdvance)
                        }
                    }

                    var historyVersion = 0L
                    var addedRenderableCount = 0
                    var applyRejected = false
                    update { previous ->
                        if (previous.olderGeneration != generation) return@update previous
                        val incoming = response.windowMessages()
                        addedRenderableCount = MessageWindowLogic.countNewRenderableMessages(previous, incoming)
                        val nextHistoryVersion = previous.historyVersion + 1
                        if (onBeforeApply != null && !onBeforeApply(nextHistoryVersion)) {
                            applyRejected = true
                            return@update MessageWindowLogic.rejectOlderApply(previous)
                        }
                        historyVersion = nextHistoryVersion
                        MessageWindowLogic.applyOlderResponse(previous, incoming, response.page, nextHistoryVersion)
                    }
                    if (applyRejected || historyVersion == 0L) {
                        return OlderLoadOutcome.Stopped(OlderLoadOutcome.StopReason.Invalidated)
                    }
                    persist()
                    OlderLoadOutcome.Applied(
                        historyVersion = historyVersion,
                        hasMore = response.page.hasMore,
                        addedRenderableCount = addedRenderableCount,
                    )
                } catch (cancellation: CancellationException) {
                    withContext(NonCancellable) {
                        update {
                            if (it.olderGeneration == generation) MessageWindowLogic.cancelOlderLoad(it) else it
                        }
                    }
                    throw cancellation
                } catch (error: Throwable) {
                    if (_state.value.olderGeneration != generation) {
                        return OlderLoadOutcome.Stopped(OlderLoadOutcome.StopReason.Invalidated)
                    }
                    update {
                        MessageWindowLogic.failOlderLoad(
                            it,
                            generation,
                            error.message ?: "Failed to load older messages",
                        )
                    }
                    OlderLoadOutcome.Failed(error)
                }
            }
        }
    }

    suspend fun cancelOlderLoad() {
        update { MessageWindowLogic.cancelOlderLoad(it) }
    }

    /**
     * 搜索深跳（2026-12-13）：把 `GET /messages/:id/context` 给出的有界窗口
     * 整体换进当前会话。一次请求就能落在任何深的历史命中上，不用从底部一页页
     * 往回翻（八千条的会话要翻四十页）。调用方先确认目标消息确实在这段窗口里。
     */
    suspend fun adoptContextWindow(response: MessageContextResponse) {
        val incoming = response.messages.map { it.asWindowMessage() }
        update { previous ->
            MessageWindowLogic.applyContextWindow(
                previous = previous,
                responseMessages = incoming,
                hasMoreOlder = response.page.hasMore,
                epoch = response.page.epoch,
                nextBeforeAt = response.page.nextBeforeAt,
                nextBeforeSeq = response.page.nextBeforeSeq,
                historyVersion = previous.historyVersion + 1,
            )
        }
        persist()
    }

    // ----------------------------------------------------------- SSE ingest --

    /**
     * Route one message-stream SSE event into this window (the
     * `SyncTargets.onMessageEvent` hook). `messages-invalidated` clears the
     * window and starts a fresh tail sync; `scheduled-matured` re-syncs so
     * the released row (and its consumption) lands even if the
     * `message-received` frame was missed.
     */
    suspend fun onMessageEvent(event: SyncEvent) {
        when (event) {
            is SyncEvent.MessageReceived -> ingestSseMessages(listOf(event.message.asWindowMessage()))
            is SyncEvent.MessagesConsumed -> markConsumed(event.localIds, event.invokedAt, event.steered)
            is SyncEvent.MessagesIndeterminate -> if (event.dispatching) {
                markDispatching(event.localIds)
            } else {
                markIndeterminate(event.localIds)
            }
            is SyncEvent.MessagesRequeued -> markRequeued(event.localIds)
            is SyncEvent.MessageCancelled -> removeMessage(event.messageId)
            is SyncEvent.MessagesInvalidated -> {
                clear()
                scope.launch { syncTail() }
            }
            is SyncEvent.ScheduledMatured -> scope.launch { syncTail(ensureAfterCurrent = true) }
            else -> Unit
        }
    }

    /** SSE `message-received` ingest (web `ingestIncomingMessages`). */
    suspend fun ingestSseMessages(messages: List<WindowMessage>) {
        if (messages.isEmpty()) return
        update { MessageWindowLogic.ingestIncoming(it, messages) }
        persist()
    }

    /** SSE `messages-consumed` (web `markMessagesConsumed`). */
    suspend fun markConsumed(localIds: List<String>, invokedAt: Long, steered: Boolean = false) {
        if (localIds.isEmpty()) return
        update { MessageWindowLogic.markConsumed(it, localIds, invokedAt, steered) }
        persist()
    }

    suspend fun markIndeterminate(localIds: List<String>) {
        update { MessageWindowLogic.markIndeterminate(it, localIds) }
        persist()
    }

    suspend fun markDispatching(localIds: List<String>) {
        update { MessageWindowLogic.markDispatching(it, localIds) }
        persist()
    }

    suspend fun markRequeued(localIds: List<String>) {
        update { MessageWindowLogic.markRequeued(it, localIds) }
        persist()
    }

    /** SSE `message-cancelled` / optimistic DELETE removal (web `removeOptimisticMessage`). */
    suspend fun removeMessage(localIdOrId: String) {
        update { MessageWindowLogic.removeByLocalIdOrId(it, localIdOrId) }
        persist()
    }

    // ------------------------------------------------------ optimistic sends --

    /** Append a pre-built optimistic row (web `appendOptimisticMessage`). */
    suspend fun appendOptimistic(message: WindowMessage) {
        update { MessageWindowLogic.appendOptimistic(it, message) }
        persist()
    }

    /**
     * Append the standard optimistic row for a send
     * (`useSendMessage.createOptimisticMessage`): status `sending` until the
     * POST settles, then [updateStatus] to `queued`/`sent`/`failed`.
     */
    suspend fun appendOptimistic(
        localId: String,
        text: String,
        attachments: List<AttachmentMetadata>? = null,
        scheduledAt: Long? = null,
        deliveryMode: String = "queue",
        createdAt: Long = System.currentTimeMillis(),
    ) {
        appendOptimistic(
            buildOptimisticMessage(
                localId = localId,
                text = text,
                createdAt = createdAt,
                attachments = attachments,
                scheduledAt = scheduledAt,
                deliveryMode = deliveryMode,
                status = MessageStatus.Sending,
            ),
        )
    }

    suspend fun updateStatus(localId: String, status: MessageStatus) {
        update { MessageWindowLogic.updateStatus(it, localId, status) }
        persist()
    }

    /**
     * A cancel DELETE answered `{"status":"invoked"}` — too late, the agent
     * consumed the row. Remove the queued snapshot and ingest the returned
     * authoritative row as `sent` (web `useCancelQueuedMessage`).
     */
    suspend fun applyCancelInvoked(localId: String, message: WindowMessage) {
        removeMessage(localId)
        appendOptimistic(message.copy(status = MessageStatus.Sent))
    }

    // ------------------------------------------------- queued reconciliation --

    fun queuedReconcileCandidateLocalIds(): List<String> =
        MessageWindowLogic.queuedReconcileCandidateLocalIds(_state.value)

    suspend fun reconcileQueuedLocalIds(candidateLocalIds: List<String>, queuedLocalIds: List<String>) {
        update { MessageWindowLogic.reconcileQueuedLocalIds(it, candidateLocalIds, queuedLocalIds) }
        persist()
    }

    /**
     * 一条会话消息窗口的 gap-recovery 步骤（A4，web
     * `recoverWindowAfterGapResume`）。
     *
     * `resume: 'gap'` 的连接不能证明连续性，而原地合并的行（工具调用 tick）
     * 保持原来的游标位置，所以普通游标同步只会送来新行、送不来已持有行的
     * 新内容。给窗口打标，让下一次 tail sync 跑完整恢复：游标补齐拉回断线
     * 期间错过的所有行，再把权威最新页按 id upsert——页里存在的行按 id
     * 替换，比最新页更旧的已加载行和 hasMore/oldest 游标都保留。补齐失败
     * 时保留标志和原游标，下次同步重试整个恢复。冷窗口或结构性失效的窗口
     * 没有可保留的东西，走原来的 reset 流程。
     */
    suspend fun recoverAfterGapResume() {
        val previous = _state.value
        if (previous.requiresLatestReset || previous.newestPosition == null || previous.epoch == null) {
            return syncTail()
        }
        update { it.copy(pendingGapRecovery = true) }
        syncTail()
    }

    /**
     * Queued-state recovery after a `resume: 'gap'` reconnect (port of
     * `web/src/lib/queued-state-reconciliation.ts`): tail-sync to the drain,
     * collect candidates, ask the hub for the verdict in ≤1000-id batches,
     * stamp invoked rows like `messages-consumed`, drop deleted candidates.
     * 窗口的 gap recovery（[recoverAfterGapResume]）是另一步，由同步目标层
     * 与它并发发起（网页同样是两个 post-gap 调用）。
     */
    suspend fun reconcileQueuedState(syncFirst: Boolean = true) {
        if (syncFirst) syncTail(ensureAfterCurrent = true)
        val candidateLocalIds = queuedReconcileCandidateLocalIds()
        if (candidateLocalIds.isEmpty()) return
        val baseline = _state.value.messages.associateBy { it.localId }
        val queuedLocalIds = mutableListOf<String>()
        val dispatchingLocalIds = mutableListOf<String>()
        val indeterminateLocalIds = mutableListOf<String>()
        val invokedLocalMessages = mutableListOf<Pair<String, Long>>()
        candidateLocalIds.chunked(QUEUED_STATE_BATCH_SIZE).forEach { batch ->
            val response = api.getQueuedState(sessionId, batch)
            queuedLocalIds += response.queuedLocalIds
            dispatchingLocalIds += response.dispatchingLocalIds
            indeterminateLocalIds += response.indeterminateLocalIds
            invokedLocalMessages += response.invokedLocalMessages.map { it.localId to it.invokedAt }
        }
        val invokedByTimestamp = LinkedHashMap<Long, MutableList<String>>()
        for ((localId, invokedAt) in invokedLocalMessages) {
            invokedByTimestamp.getOrPut(invokedAt) { mutableListOf() }.add(localId)
        }
        for ((invokedAt, localIds) in invokedByTimestamp) {
            markConsumed(localIds, invokedAt)
        }
        // Nonterminal snapshots must not overwrite newer SSE or local operations
        // (web unchanged() by row identity). Hub keeps dispatching ids in
        // indeterminateLocalIds for old clients; parse dispatchingLocalIds
        // first so in-flight steers stay pending.
        val current = _state.value.messages.associateBy { it.localId }
        fun unchanged(localId: String): Boolean = baseline[localId] === current[localId]
        val dispatching = dispatchingLocalIds.toSet()
        markRequeued(queuedLocalIds.filter(::unchanged))
        markDispatching(dispatchingLocalIds.filter(::unchanged))
        markIndeterminate(indeterminateLocalIds.filter { it !in dispatching && unchanged(it) })
        reconcileQueuedLocalIds(
            candidateLocalIds.filter(::unchanged),
            queuedLocalIds + indeterminateLocalIds + dispatchingLocalIds,
        )
    }

    // ------------------------------------------------------------ lifecycle --

    /** Switch view mode (web `setMessageViewMode`); tail re-entry trims. */
    suspend fun setViewMode(mode: MessageViewMode) {
        update { MessageWindowLogic.setViewMode(it, mode) }
        persist()
    }

    /**
     * Session (re-)activation (web `activateMessageWindow`): trims back to
     * the visible window and, with usable persisted state, requests a
     * fresh-latest trailing run from an in-flight sync.
     */
    suspend fun activate() {
        var requestedLatest = false
        update { previous ->
            val activation = MessageWindowLogic.activate(previous)
            requestedLatest = activation.requestedLatest
            activation.state
        }
        if (requestedLatest) {
            synchronized(controllerLock) {
                if (running != null) {
                    trailingRequested = true
                }
            }
        }
    }

    /** Web `clearMessageWindow`: forget everything but keep generations poisoned. */
    suspend fun clear() {
        synchronized(controllerLock) {
            controllerEpoch += 1
            running = null
            trailingRequested = false
        }
        snapshots?.delete(sessionId)
        update { previous ->
            MessageWindowLogic.createState(sessionId).copy(
                syncGeneration = previous.syncGeneration + 1,
                olderGeneration = previous.olderGeneration + 1,
            )
        }
    }

    /**
     * Seed this window from another session's (web
     * `seedMessageWindowFromSession`) — resume/reopen can hand back a new
     * session id; the old rows render instantly and `requiresLatestReset`
     * forces a fresh latest page underneath.
     */
    suspend fun seedFrom(source: MessageWindowStore) {
        if (source.sessionId == sessionId) return
        synchronized(controllerLock) {
            controllerEpoch += 1
            running = null
            trailingRequested = false
        }
        val sourceState = source.state.value
        update { target -> MessageWindowLogic.seededState(sourceState, target) }
        persist()
    }

    // -------------------------------------------------------------- internals --

    private suspend fun update(transform: (MessageWindowState) -> MessageWindowState): MessageWindowState =
        stateMutex.withLock {
            val next = transform(_state.value).copy(historyRetentionLimit = historyRetentionLimit)
            _state.value = next
            next
        }

    /** Identity baseline of the current rows, keyed by id (web `requestBaseline`). */
    private fun baseline(): Map<String, WindowMessage> =
        _state.value.messages.associateBy { it.id }

    private fun MessagesResponse.windowMessages(): List<WindowMessage> =
        messages.map { it.asWindowMessage() }

    private suspend fun persist() {
        val snapshotStore = snapshots ?: return
        val state = _state.value
        if (MessageWindowLogic.shouldPersist(state)) {
            snapshotStore.save(sessionId, MessageWindowLogic.toPersisted(state))
        } else {
            snapshotStore.delete(sessionId)
        }
    }

    /**
     * 还能被原地补全的缓存工具行：payload 是 live `tool-call`，合并状态还没到
     * 终态。终态不再刷新；未知/缺失状态按 pending 处理。
     */
    private fun isNonTerminalToolCallRow(message: WindowMessage): Boolean {
        val envelope = message.wire.content as? JsonObject ?: return false
        if ((envelope["role"] as? JsonPrimitive)?.contentOrNull != "agent") return false
        val payload = envelope["content"] as? JsonObject ?: return false
        if ((payload["type"] as? JsonPrimitive)?.contentOrNull != AGENT_MESSAGE_PAYLOAD_TYPE) return false
        val data = payload["data"] as? JsonObject ?: return false
        if ((data["type"] as? JsonPrimitive)?.contentOrNull != "tool-call") return false
        val status = (data["status"] as? JsonPrimitive)?.contentOrNull
        return status != "completed" && status != "failed"
    }

    private companion object {
        const val QUEUED_STATE_BATCH_SIZE = 1000

        /** Gap recovery 最多按 id 刷新这么多条保留的非终态工具行（最新的优先）。 */
        const val GAP_ROW_REFRESH_LIMIT = 20
    }
}

/** 一页「只看不并」的历史。 */
data class OlderPeek(
    val messages: List<WindowMessage>,
    val hasMore: Boolean,
    val nextBeforeAt: Long?,
    val nextBeforeSeq: Long?,
    val epoch: Long?,
)
