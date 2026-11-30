package app.hapi.data.store

import app.hapi.protocol.wire.SessionReadState
import app.hapi.protocol.wire.SessionSummary
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

/** Snapshot payload: watermarks + which scopes already got their baseline. */
@Serializable
data class LastSeenState(
    val lastSeen: Map<String, Long> = emptyMap(),
    val baselines: Set<String> = emptySet(),
    /** 服务端已读状态缓存（0.34+）；和 lastSeen 取较大者。 */
    val server: Map<String, SessionReadState> = emptyMap(),
    /** 本机手动标回未读的会话；打开会话时清掉。 */
    val manualUnread: Set<String> = emptySet(),
)

/**
 * Per-session last-seen watermarks — port of `web/src/lib/sessionLastSeen.ts`
 * (localStorage → per-hub JSON snapshot) plus the unread derivation from
 * `web/src/lib/sessionAttention.ts`.
 *
 * The watermark is the session `updatedAt` the operator last had on screen;
 * a session is **unread** when its current `updatedAt` moved past it
 * ([isUnread] — the reference compares `updatedAt` only; message `seq` never
 * reaches the summary). [initializeBaseline] seeds missing watermarks from
 * the first session list so a fresh install does not mark every historical
 * session unread — once per [LastSeenState.baselines] scope, exactly like the
 * web's per-scope baseline flag.
 */
class LastSeenStore(
    scope: CoroutineScope,
    snapshotDir: File? = null,
) {
    private val snapshot: JsonSnapshotStore<LastSeenState>? = snapshotDir?.let { dir ->
        JsonSnapshotStore(
            file = File(dir, "last-seen.json"),
            serializer = LastSeenState.serializer(),
            scope = scope,
        )
    }

    private val _state = MutableStateFlow(snapshot?.load() ?: LastSeenState())
    val state: StateFlow<LastSeenState> = _state.asStateFlow()

    fun lastSeenAt(sessionId: String): Long = _state.value.lastSeen[sessionId] ?: 0

    /** 合并服务端推来的已读状态（SSE / 写回响应）。 */
    fun mergeServerState(sessionId: String, incoming: SessionReadState?) {
        if (incoming == null || sessionId.isEmpty()) return
        updateState { state ->
            val current = state.server[sessionId]
            val merged = SessionReadState.merge(current, incoming) ?: return@updateState state
            val incomingWins = current == null || incoming.version > current.version
            val manualUnread = if (incomingWins) {
                if (merged.manualUnread) state.manualUnread + sessionId
                else state.manualUnread - sessionId
            } else {
                state.manualUnread
            }
            state.copy(
                server = state.server + (sessionId to merged),
                manualUnread = manualUnread,
            )
        }
    }

    /** Forces the debounced snapshot to disk (app background / tests). */
    suspend fun flushPersistence() {
        snapshot?.flush()
    }

    /** `markSessionSeen`: monotonic max — a stale screen never rewinds the watermark. */
    fun markSeen(sessionId: String, seenAt: Long) {
        if (sessionId.isEmpty()) return
        updateState { state ->
            val current = state.lastSeen[sessionId] ?: 0
            val next = maxOf(current, seenAt)
            val manualUnread = state.manualUnread - sessionId
            val server = state.server[sessionId]
            // 本地已经打开并看到内容时，服务端的 manualUnread 先按已读处理；
            // 之后若有更高版本的 manualUnread=true 再重新标红（别的设备刚标的）。
            val nextServer = if (server?.manualUnread == true) {
                state.server + (sessionId to server.copy(manualUnread = false))
            } else {
                state.server
            }
            if (next == current && state.lastSeen.containsKey(sessionId) &&
                manualUnread == state.manualUnread && nextServer === state.server
            ) {
                state
            } else {
                state.copy(
                    lastSeen = state.lastSeen + (sessionId to next),
                    manualUnread = manualUnread,
                    server = nextServer,
                )
            }
        }
    }

    /** 手动标回未读；打开会话由 [markSeen] 清掉。 */
    fun markUnread(sessionId: String) {
        if (sessionId.isEmpty()) return
        updateState { state ->
            if (sessionId in state.manualUnread) state
            else state.copy(manualUnread = state.manualUnread + sessionId)
        }
    }

    /**
     * `initializeSessionLastSeen`: on the first list load for [scopeKey]
     * (e.g. the hub id), seed every session without a watermark at its
     * current `updatedAt`, then never again for that scope.
     */
    fun initializeBaseline(scopeKey: String, sessions: Iterable<SessionSummary>) {
        updateState { state ->
            if (scopeKey in state.baselines) return@updateState state
            val seeded = state.lastSeen.toMutableMap()
            for (session in sessions) {
                seeded.getOrPut(session.id) { session.updatedAt }
            }
            state.copy(lastSeen = seeded, baselines = state.baselines + scopeKey)
        }
    }

    private inline fun updateState(transform: (LastSeenState) -> LastSeenState) {
        while (true) {
            val previous = _state.value
            val next = transform(previous)
            if (next === previous) return
            if (_state.compareAndSet(previous, next)) {
                snapshot?.scheduleWrite(next)
                return
            }
        }
    }

    companion object {
        /** `sessionIsUnread`: activity newer than the operator's watermark. */
        /**
         * `sessionIsUnread`（0.34 语义）：
         * - 有 `contentRevision` 时按内容版本比：本机 lastSeen 和服务端 readRevision 取大者；
         * - 手动标未读（manualUnread）直接算未读；
         * - 老 hub 没有这些字段，退回 updatedAt 与 lastSeen 比较。
         */
        fun isUnread(summary: SessionSummary, state: LastSeenState): Boolean {
            val id = summary.id
            if (id in state.manualUnread) return true
            val server = SessionReadState.merge(state.server[id], summary.readState)
            if (server?.manualUnread == true) return true
            val revision = summary.contentRevision
            if (revision != null && server != null || revision != null) {
                val readUpTo = maxOf(server?.readRevision ?: 0, state.lastSeen[id] ?: 0)
                if (revision > readUpTo) return true
                if (server != null) return false
            }
            return summary.updatedAt > (state.lastSeen[id] ?: 0)
        }
    }
}
