package app.hapi.protocol.wire

/**
 * The session-list order — exact port of `sortSessionSummaries`
 * (`web/src/hooks/useSSE.ts`; also stated in
 * `docs/api/client-contract/sse.md#keep-alive-noise`):
 *
 * 1. `globalPinned` first (null-safe: absent counts as false);
 * 2. then `pinned`;
 * 3. then `active`;
 * 4. among sessions with equal `active` **when both are active**:
 *    `pendingRequestsCount` descending (the reference's
 *    `left.active && …` guard — inactive ties skip straight to recency);
 * 5. finally the latest **user** input (`lastUserMessageAt`, 0.34+) descending;
 *    old hubs/rows without the field fall back to `updatedAt` (2026-11-05).
 *
 * Ties keep their prior relative order: JS `Array.prototype.sort` and
 * Kotlin's `sortedWith` are both stable.
 */
val SessionSummaryComparator: Comparator<SessionSummary> = Comparator { left, right ->
    val leftGlobal = left.globalPinned == true
    val rightGlobal = right.globalPinned == true
    if (leftGlobal != rightGlobal) {
        return@Comparator if (leftGlobal) -1 else 1
    }
    val leftPinned = left.pinned == true
    val rightPinned = right.pinned == true
    if (leftPinned != rightPinned) {
        return@Comparator if (leftPinned) -1 else 1
    }
    if (left.active != right.active) {
        return@Comparator if (left.active) -1 else 1
    }
    if (left.active && left.pendingRequestsCount != right.pendingRequestsCount) {
        return@Comparator right.pendingRequestsCount - left.pendingRequestsCount
    }
    val leftRecent = left.lastUserMessageAt ?: left.updatedAt
    val rightRecent = right.lastUserMessageAt ?: right.updatedAt
    rightRecent.compareTo(leftRecent)
}

/** Stable sort of a whole list with [SessionSummaryComparator]. */
fun sortSessionSummaries(sessions: List<SessionSummary>): List<SessionSummary> =
    sessions.sortedWith(SessionSummaryComparator)

// ------------------------------------------------ persisted list ordering --

/**
 * Session-list sort key (web `SessionListSort`, `web/src/hooks/useSessionListView.ts`).
 *
 * 2026-11-22 上游 35898c09：列表把「排序方式」交给用户选，排序键与
 * Active first 一起持久化；上面的 [SessionSummaryComparator] 仍是 store 的
 * 基础顺序（分享选择器、旧调用方继续用它）。
 */
enum class SessionListSort(val storageKey: String) {
    /** The user's latest prompt, falling back to creation. Agent output never moves it. */
    LastMessage("last-message"),

    /** Newest sessions first. */
    Created("created");

    companion object {
        /** Unknown/corrupt stored values degrade to [LastMessage]. */
        fun fromStorageKey(raw: String?): SessionListSort =
            entries.firstOrNull { it.storageKey == raw } ?: LastMessage
    }
}

/**
 * Session-list ordering choices: a sort key and whether connected sessions
 * lead each pin tier (web `SessionListView.sort` / `.activeFirst`).
 */
data class SessionListOrder(
    val sort: SessionListSort = SessionListSort.LastMessage,
    val activeFirst: Boolean = true,
) {
    val isDefault: Boolean get() = this == Default

    companion object {
        /** The list default (web `DEFAULT_SESSION_LIST_VIEW`). */
        val Default = SessionListOrder()

        /** The base order every store keeps: user input only, no liveness. */
        val Base = SessionListOrder(SessionListSort.LastMessage, activeFirst = false)
    }
}

/**
 * Mirrors web `getSessionSortKey`, with the local old-hub fallback kept:
 * rows without `createdAt`/`lastUserMessageAt` (pre-0.34 hubs) sort by
 * `updatedAt` instead of collapsing to 0 (2026-11-05 divergence).
 */
fun sessionSortKey(session: SessionSummary, sort: SessionListSort): Long = when (sort) {
    SessionListSort.Created -> session.createdAt ?: 0L
    SessionListSort.LastMessage -> session.lastUserMessageAt ?: session.createdAt ?: session.updatedAt
}

/** The chosen key descending, then creation descending, then id. */
fun sessionOrderComparator(sort: SessionListSort): Comparator<SessionSummary> =
    compareByDescending<SessionSummary> { sessionSortKey(it, sort) }
        .thenByDescending { it.createdAt ?: 0L }
        .thenBy { it.id }

/**
 * Global pins, project pins, then (with `activeFirst`) connected sessions,
 * then the sort key. Manual pins still lead every order.
 */
fun sessionSummaryComparator(order: SessionListOrder): Comparator<SessionSummary> {
    val pins = compareByDescending<SessionSummary> { it.globalPinned == true }
        .thenByDescending { it.pinned == true }
    val live = if (order.activeFirst) pins.thenByDescending { it.active } else pins
    return live.then(sessionOrderComparator(order.sort))
}

fun sortSessionSummaries(sessions: List<SessionSummary>, order: SessionListOrder): List<SessionSummary> =
    sessions.sortedWith(sessionSummaryComparator(order))
