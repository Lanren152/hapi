package app.hapi.companion.feature.sessions

import app.hapi.data.api.ApiError
import app.hapi.data.store.LastSeenStore
import app.hapi.data.store.MachineListStore
import app.hapi.data.store.SessionListStore
import app.hapi.protocol.catalog.Flavors
import app.hapi.protocol.wire.AttachedJob
import app.hapi.protocol.wire.Machine
import app.hapi.protocol.wire.SessionContentSearchResponse
import app.hapi.protocol.wire.SessionListOrder
import app.hapi.protocol.wire.SessionListSort
import app.hapi.protocol.wire.SessionSummary
import app.hapi.protocol.wire.sortSessionSummaries
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Sessions whose metadata carries no machine id group under this filter id. */
const val UNKNOWN_MACHINE_ID: String = "__unknown__"

/**
 * 自动化任务自动创建的工作窗口（206）：主会话列表不显示。
 * 用户手动选择的会话不带 `routineWorkspace` 标记，照常显示。
 */
internal fun SessionSummary.isRoutineWorkspace(): Boolean =
    metadata?.routineWorkspace == true

internal fun List<SessionSummary>.withoutRoutineWorkspaces(): List<SessionSummary> =
    filterNot { it.isRoutineWorkspace() }

/** One rendered list row: the summary plus everything derived for display. */
data class SessionRowUi(
    val summary: SessionSummary,
    /** `getSessionTitle` port: name → summary text → path tail → id prefix. */
    val title: String,
    /** Secondary line: summary text, only when it is not already the title. */
    val subtitle: String?,
    /**
     * Single meta line, `project · worktree · machine`: project is the last
     * two segments of the worktree base path (session path fallback, the web
     * sidebar's group-name rule); the machine label is disambiguation only —
     * present only when several machines are known and no machine filter is
     * active. Full paths never render in the list (title tooltip territory
     * on web; here the session detail owns them).
     */
    val meta: String?,
    /** Raw flavor id (`claude`, `codex`, …); resolve labels via the catalog. */
    val flavor: String?,
    val unread: Boolean,
    val machine: MachineFilterUi? = null,
    /** 编排（2026-11-05）：在树里的层级，根 0、子 1，最多缩进三层。 */
    val depth: Int = 0,
    /** 派发它的父会话标题；根会话为 null。父不在列表里时退回 id 前 8 位。 */
    val parentName: String? = null,
    /** 名下正在跑（active/thinking/后台任务）的子会话数量。 */
    val runningChildren: Int = 0,
    /** 名下子会话总数；0 = 不是父会话。 */
    val childCount: Int = 0,
    /** 名下等你处理（有 pending request）的子会话数量。 */
    val waitingChildren: Int = 0,
    /** 名下未读的子会话数量。 */
    val unreadChildren: Int = 0,
    /** 父会话已归档、这一行被提升为根显示（不再缩进到看不见的父行下）。 */
    val parentArchived: Boolean = false,
    /**
     * 搜索词直接命中这一行；false 可能是没搜索，也可能是父行作为上下文
     * 被补进来的。折叠父行时“N 个结果已折叠”只数 true，免得把上下文
     * 祖先也算成结果。
     */
    val searchMatched: Boolean = false,
) {
    val id: String get() = summary.id

    /** 运行中的 attached job 上列表；完成后先留一行，供一次性完成流光收尾。 */
    val visibleJob: AttachedJob?
        get() = summary.attachedJob?.takeIf { it.isRunning || it.status == "completed" }

    /** 只有运行中的 attached job；语义/读屏以外的地方沿用这个口径。 */
    val runningJob: AttachedJob? get() = summary.runningAttachedJob
}

/** 会话级长任务（tiann/hapi#1404）：活过 agent 本身的工作。 */
val SessionSummary.runningAttachedJob: AttachedJob?
    get() = attachedJob?.takeIf { it.isRunning }

/**
 * 根的原始顺序不变，每个根后面紧跟它名下的子会话（递归，最多三层）。
 * 父不在列表里的孤儿、以及环，按原顺序补在最后，绝不丢行。
 */
private fun nestChildrenUnderParents(rows: List<SessionRowUi>): List<SessionRowUi> {
    val byParent = rows.groupBy { it.summary.metadata?.parentSessionId }
    val ids = rows.map { it.id }.toSet()
    val emitted = LinkedHashSet<String>()
    val out = ArrayList<SessionRowUi>(rows.size)
    fun emit(row: SessionRowUi) {
        if (!emitted.add(row.id)) return
        out.add(row)
        byParent[row.id].orEmpty().forEach { child ->
            if (child.summary.metadata?.parentSessionId == row.id) emit(child)
        }
    }
    rows.forEach { row ->
        val parentId = row.summary.metadata?.parentSessionId
        if (parentId == null || parentId !in ids) emit(row)
    }
    rows.forEach { if (it.id !in emitted) emit(it) }
    return out
}

/** 一路沿 parentSessionId 往上数，最多 3 层；环或断链就停。 */
private fun treeDepth(id: String, byId: Map<String, SessionSummary>): Int {
    var depth = 0
    var current = byId[id]?.metadata?.parentSessionId
    val seen = mutableSetOf(id)
    while (current != null && depth < 3 && seen.add(current)) {
        depth++
        current = byId[current]?.metadata?.parentSessionId
    }
    return depth
}

data class MachineFilterUi(
    /** Machine id or [UNKNOWN_MACHINE_ID]. */
    val id: String,
    val label: String,
    val sessionCount: Int,
    val unnamed: Boolean = false,
    /** Latest runner health snapshot (CPU/RAM); null = runner did not report. */
    val health: app.hapi.protocol.wire.MachineHealth? = null,
)

/** 归档判定：hub 的 `metadata.lifecycleState`（列表 payload 里就有）。 */
internal fun SessionRowUi.isArchived(): Boolean = summary.metadata?.lifecycleState == "archived"

/**
 * 列表实际显示哪些行（2026-10-11 曹大人）。
 *
 * [archivedOnly] 是「我就要看归档」的临时视图，**压过**收纳开关——归档会话永远
 * 有这么一条路能找回来，不然开关一开它们就彻底没有入口了。
 */
internal fun visibleSessionRows(
    rows: List<SessionRowUi>,
    archivedOnly: Boolean,
    hideArchived: Boolean,
): List<SessionRowUi> = when {
    archivedOnly -> rows.filter { it.isArchived() }
    hideArchived -> rows.filterNot { it.isArchived() }
    else -> rows
}

/** 有条归档会话才值得显示入口；一条都没有时不占地方。 */
internal fun archivedSessionCount(rows: List<SessionRowUi>): Int = rows.count { it.isArchived() }

/** Runner 能力代差（2026-11-06）：哪台机器、缺哪些能力。 */
data class SkewedMachineUi(
    val id: String,
    val label: String,
    val missingCapabilities: List<String>,
)

/** 日期范围过滤（2026-11-05，吸收上游 #2141 的内核）：按天，本地时区。 */
data class SessionDateRange(val fromEpochDay: Long, val toEpochDay: Long) {
    fun contains(epochMillis: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Boolean {
        val day = java.time.Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate().toEpochDay()
        return day in fromEpochDay..toEpochDay
    }
}

/** 列表搜索范围：标题/元信息，或跨会话的消息内容。 */
enum class SessionSearchScope { Metadata, Content }

/** 跨会话内容搜索的一条命中。 */
data class ContentSearchHitUi(
    val sessionId: String,
    val sessionTitle: String,
    val sessionMeta: String?,
    val messageId: String,
    /** `"user"` 或 `"assistant"`。 */
    val role: String,
    val snippet: String,
    val createdAt: Long,
    val truncated: Boolean,
)

data class ContentSearchState(
    val query: String = "",
    val hits: List<ContentSearchHitUi> = emptyList(),
    val isSearching: Boolean = false,
    val failed: Boolean = false,
    val incomplete: Boolean = false,
)

private data class ChromeState(
    val refreshing: Boolean,
    val offline: Boolean,
    val loaded: Boolean,
    val range: SessionDateRange?,
    val reconnecting: Boolean,
)

/** 列表过滤输入（机器 / Agent / 搜索 / Show / 仅未读），组合成一个 flow 免得 combine 参数超限。 */
private data class ListInputs(
    val machineFilter: String?,
    val agentFilter: String?,
    val query: String,
    val statusFilter: SessionListStatus,
    val unreadOnly: Boolean,
)

/**
 * Web "Show" filter（2026-11-22 上游 35898c09）。这里按**本地**语义收口：
 * - Active：会话当前连着（`active`），且不在归档里；
 * - Archived：`metadata.lifecycleState == "archived"`（就是底部「已归档 · N」那批）。
 *
 * 和上游「Active / Archived 互为补集」不同——本地把「离线」作为另一条轴展示，
 * stopped 但没归档的会话只在「全部」里出现。Show 是临时视图状态，不持久化。
 */
enum class SessionListStatus {
    All,
    Active,
    Archived;

    fun includes(summary: SessionSummary): Boolean {
        val archived = summary.metadata?.lifecycleState == "archived"
        return when (this) {
            All -> true
            Active -> !archived && summary.active
            Archived -> archived
        }
    }
}

/** Agent（flavor）筛选选项；id = 原始 flavor，null/空归到 `unknown`。 */
data class AgentFilterUi(
    val id: String,
    val label: String,
    val count: Int,
)

data class SessionListUiState(
    val rows: List<SessionRowUi>,
    /** Choices for the filter sheet, derived from all sessions. */
    val machineFilters: List<MachineFilterUi>,
    /** `null` = All. Always one of [machineFilters] ids (stale picks fall back). */
    val activeMachineFilter: String?,
    /** Agent choices, derived from all sessions. */
    val agentFilters: List<AgentFilterUi> = emptyList(),
    /** `null` = All. */
    val activeAgentFilter: String? = null,
    val isRefreshing: Boolean,
    /** True once either the snapshot or a refresh produced a list. */
    val hasLoaded: Boolean,
    /** Last refresh failed — show the offline banner over snapshot data. */
    val isOffline: Boolean,
    /** 当前日期范围；null = 不限。 */
    val dateRange: SessionDateRange? = null,
    /** 临时「Show」过滤：全部 / 未归档 / 已归档。 */
    val statusFilter: SessionListStatus = SessionListStatus.All,
    /** 临时「仅未读」。 */
    val unreadOnly: Boolean = false,
    /** 持久化的排序方式（排序键 + 活跃优先）；搜索时也按它排。 */
    val order: SessionListOrder = SessionListOrder.Default,
    /** 传输层重连中（已去抖）；和 [isOffline] 不是一回事。 */
    val isReconnecting: Boolean = false,
    /** 客户端搜索词；空白 = 不过滤。 */
    val searchQuery: String = "",
    /** 归档会话总数（不受搜索/日期/机器筛选影响，给归档入口用）。 */
    val archivedTotalCount: Int = 0,
    /** runner 能力代差；空 = 全部正常。 */
    val skewedMachines: List<SkewedMachineUi> = emptyList(),
) {
    val hasMachineFilters: Boolean get() = machineFilters.size >= 2
    val hasActiveFilters: Boolean
        get() = activeMachineFilter != null || activeAgentFilter != null || dateRange != null ||
            statusFilter != SessionListStatus.All || unreadOnly

    /** 过滤条件或非默认排序：顶栏筛选按钮的角标看这个。 */
    val isCustomized: Boolean get() = hasActiveFilters || !order.isDefault
}

/**
 * Session-list state machine: combines [SessionListStore] / [MachineListStore]
 * / [LastSeenStore] with the machine-filter selection into [uiState] and
 * forwards pin/archive actions with store-side optimistic updates.
 *
 * The global SSE subscription is NOT owned here anymore (B-M3ab): `HubGraph`
 * runs it for its whole lifetime via `GlobalSsePipe`, so queued/consumed
 * bookkeeping and list badges stay fresh while a chat screen is open.
 *
 * Plain constructor — no Android dependency, so JVM tests drive it with fake
 * stores. Navigation hosts it behind a per-hub lifecycle holder built from
 * `HubGraph`; the screen calls [start]/[stop] with its composition.
 */
class SessionListViewModel(
    private val sessionStore: SessionListStore,
    private val machineStore: MachineListStore,
    private val lastSeenStore: LastSeenStore,
    private val scope: CoroutineScope,
    /** Last-seen baseline scope, e.g. the hub origin. */
    private val hubKey: String = "default",
    /** Parent 头兜底（2026-11-06）；null = 测试/预览。 */
    private val parentStampStore: app.hapi.data.store.ParentStampStore? = null,
    /** 会话树展开/收起记忆（2026-11-11）；null = 测试/预览。 */
    private val treePrefs: SessionTreePrefs? = null,
    /**
     * 传输层"重连中"提示（2026-11-05 吸收上游 #2205 的内核）：已经按 4 秒延迟去抖，
     * 不会为一次瞬断闪横幅。测试默认不传。
     */
    connectionNotice: kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.emptyFlow(),
    /** 把已读上报服务端（0.34+）；null = 测试或老 hub。 */
    private val markRead: (suspend (String, Long, Long) -> Unit)? = null,
    /** 手动标未读（0.34+）；null = 测试或老 hub。 */
    private val markUnread: (suspend (String, Long) -> Unit)? = null,
    /** 跨会话内容搜索（0.34+）；null = 测试或老 hub。 */
    private val searchContent: (suspend (String) -> SessionContentSearchResponse)? = null,
    /**
     * 排序方式（排序键 + 活跃优先）。Home 传持久化的 prefs；默认值给测试/
     * 预览用（不落盘）。
     */
    private val orderStore: SessionListOrderStore = InMemorySessionListOrderStore(),
    /**
     * 会话标记（管家 / 任务窗口）依赖日程数据；列表进入或刷新时顺手拉一次，
     * 失败静默——日程接口挂了不能把会话列表判成离线。
     */
    private val refreshSchedules: (suspend () -> Unit)? = null,
) {
    private val machineFilter = MutableStateFlow<String?>(null)
    private val agentFilter = MutableStateFlow<String?>(null)
    private val dateRange = MutableStateFlow<SessionDateRange?>(null)
    private val statusFilter = MutableStateFlow(SessionListStatus.All)
    private val unreadOnly = MutableStateFlow(false)
    private val searchQuery = MutableStateFlow("")
    private val _searchScope = MutableStateFlow(SessionSearchScope.Metadata)
    val searchScope: StateFlow<SessionSearchScope> = _searchScope.asStateFlow()
    private val _contentSearch = MutableStateFlow(ContentSearchState())
    val contentSearch: StateFlow<ContentSearchState> = _contentSearch.asStateFlow()
    private var contentSearchJob: Job? = null
    private val reconnecting = connectionNotice
        .stateIn(scope, SharingStarted.Eagerly, false)

    /** 用户明确收起/展开的组；由 [SessionTreePrefs] 按 hub 持久化。 */
    val collapsedGroups: StateFlow<Set<String>> =
        (treePrefs?.collapsed(hubKey) ?: kotlinx.coroutines.flow.flowOf(emptySet()))
            .stateIn(scope, SharingStarted.Eagerly, emptySet())
    val expandedGroups: StateFlow<Set<String>> =
        (treePrefs?.expanded(hubKey) ?: kotlinx.coroutines.flow.flowOf(emptySet()))
            .stateIn(scope, SharingStarted.Eagerly, emptySet())
    private val isRefreshing = MutableStateFlow(false)
    private val isOffline = MutableStateFlow(false)
    private val hasRefreshedOnce = MutableStateFlow(false)

    private val _errors = MutableSharedFlow<SessionListError>(extraBufferCapacity = 8)

    /** Transient action failures (pin/archive/rename/delete/reopen) for a snackbar. */
    val errors: SharedFlow<SessionListError> = _errors.asSharedFlow()

    private val _reopened = MutableSharedFlow<String>(extraBufferCapacity = 4)

    /** Reopen succeeded — navigate into this (possibly superseding) session id. */
    val reopened: SharedFlow<String> = _reopened.asSharedFlow()

    private var refreshJob: Job? = null

    init {
        scope.launch {
            combine(sessionStore.sessions, machineFilter) { _, filter -> filter }.collect { selected ->
                // Validate against the current snapshot, not an older combined
                // emission that may have queued before the user selected a row.
                val ids = sessionStore.sessions.value.map { it.metadata?.machineId ?: UNKNOWN_MACHINE_ID }.toSet()
                if (selected != null && (ids.size < 2 || selected !in ids)) {
                    machineFilter.compareAndSet(selected, null)
                }
            }
        }
        // Live SSE data is proof of connectivity: any list emission after a
        // failed refresh clears the stale offline banner (a device-observed
        // contradiction — active sessions updating under an "offline" banner).
        scope.launch {
            sessionStore.sessions.drop(1).collect { sessions ->
                if (isOffline.value) isOffline.value = false
                // Seed the unread baseline from SSE data too — when REST
                // refresh fails but the stream works, unseeded watermarks
                // would light every row's unread dot (once-per-scope inside
                // the store, so repeated calls are no-ops).
                if (sessions.isNotEmpty()) {
                    runCatching { lastSeenStore.initializeBaseline(hubKey, sessions) }
                }
            }
        }
    }

    /**
     * 独立于列表主状态的机器健康流（P0-3，2026-12-14）：CPU/内存每秒心跳只由
     * `MachineHealthCard` 局部收集，不再触发整张 `SessionListScreen` 重组与全量排序。
     */
    val machineHealthById: StateFlow<Map<String, app.hapi.protocol.wire.MachineHealth>> =
        machineStore.machines
            .map { list ->
                buildMap {
                    list.forEach { m -> m.health?.let { put(m.id, it) } }
                }
            }
            .distinctUntilChanged()
            .stateIn(scope = scope, started = SharingStarted.Eagerly, initialValue = emptyMap())

    private val healthPresentSentinel = app.hapi.protocol.wire.MachineHealth(collectedAt = 0L)

    val uiState: StateFlow<SessionListUiState> = combine(
        sessionStore.sessions,
        machineStore.machines
            .map { list ->
                list.map { m ->
                    if (m.health != null) m.copy(health = healthPresentSentinel) else m
                }
            }
            .distinctUntilChanged(),
        lastSeenStore.state,
        combine(
            combine(machineFilter, agentFilter, searchQuery, statusFilter, unreadOnly) { filter, agent, query, status, unread ->
                ListInputs(filter, agent, query, status, unread)
            },
            orderStore.order,
        ) { inputs, order -> inputs to order },
        combine(isRefreshing, isOffline, hasRefreshedOnce, dateRange, reconnecting) { refreshing, offline, loaded, range, rc ->
            ChromeState(refreshing, offline, loaded, range, rc)
        },
    ) { sessions, machines, lastSeen, filters, chrome ->
        buildUiState(
            sessions = sessions,
            machines = machines,
            lastSeen = lastSeen,
            filter = filters.first.machineFilter,
            agentFilter = filters.first.agentFilter,
            query = filters.first.query,
            statusFilter = filters.first.statusFilter,
            unreadOnly = filters.first.unreadOnly,
            range = chrome.range,
            order = filters.second,
            isRefreshing = chrome.refreshing,
            isOffline = chrome.offline,
            hasLoaded = chrome.loaded || sessions.isNotEmpty(),
            isReconnecting = chrome.reconnecting,
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = SessionListUiState(
            rows = emptyList(),
            machineFilters = emptyList(),
            activeMachineFilter = null,
            isRefreshing = false,
            hasLoaded = sessionStore.sessions.value.isNotEmpty(),
            isOffline = false,
        ),
    )

    /**
     * Screen entry. The global SSE pipe already runs at `HubGraph` scope;
     * this only kicks the explicit entry refresh (the snapshot may be stale
     * and a `resume: ok` handshake deliberately skips the REST resync).
     * Safe to call repeatedly.
     */
    fun start() {
        refresh()
    }

    /** Screen exit. The hub-lifetime global pipe stays up by design. */
    fun stop() {
        refreshJob?.cancel()
        contentSearchJob?.cancel()
        contentSearchJob = null
        // 搜索是这一屏的临时视图状态：离开列表页就清空，下次进来回到全量列表。
        searchQuery.value = ""
        _searchScope.value = SessionSearchScope.Metadata
        _contentSearch.value = ContentSearchState()
    }

    /** Pull-to-refresh / initial load. Coalesces concurrent calls. */
    fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshSchedulesQuietly()
        refreshJob = scope.launch {
            isRefreshing.value = true
            try {
                // Only a failed *sessions* fetch means "offline". Machines and
                // the unread baseline are secondary: their failures must not
                // pin the offline banner over a perfectly live list (this
                // exact cascade shipped once — a machines decode error kept
                // the banner up while SSE streamed active sessions).
                sessionStore.refresh()
                isOffline.value = false
                hasRefreshedOnce.value = true
                // First successful list for this hub seeds the unread baseline
                // so historical sessions do not all light up as unread.
                runCatching { lastSeenStore.initializeBaseline(hubKey, sessionStore.sessions.value) }
                try {
                    machineStore.refresh()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    _errors.tryEmit(SessionListError.MachinesRefreshFailed(error.message))
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                isOffline.value = true
            } finally {
                isRefreshing.value = false
            }
        }
    }

    /**
     * 日程数据只用于给会话行打「任务窗口」标记：单独发一个协程去拉，
     * 不占列表刷新的时间，也不把它的失败算进 [isOffline]。
     */
    private fun refreshSchedulesQuietly() {
        val load = refreshSchedules ?: return
        scope.launch {
            try {
                load()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // 静默：标记晚点出现即可，列表本身不受影响。
            }
        }
    }

    fun setMachineFilter(machineId: String?) {
        machineFilter.value = machineId
        scheduleContentSearch()
    }

    /** Call when navigating into a session: stamps the last-seen watermark. */
    /** Agent（flavor）筛选（null = 全部）。 */
    fun setAgentFilter(agent: String?) {
        agentFilter.value = agent
    }

    /** 日期范围筛选（null = 不限）。 */
    fun setDateRange(range: SessionDateRange?) {
        dateRange.value = range
    }

    /** Show：全部 / 未归档 / 已归档（临时，不持久化）。 */
    fun setStatusFilter(status: SessionListStatus) {
        statusFilter.value = status
    }

    /** 仅未读（临时）。 */
    fun setUnreadOnly(enabled: Boolean) {
        unreadOnly.value = enabled
    }

    /** 排序键（持久化，应用级）。 */
    fun setSort(sort: SessionListSort) {
        scope.launch { orderStore.setSort(sort) }
    }

    /** 活跃优先（持久化，应用级）。 */
    fun setActiveFirst(enabled: Boolean) {
        scope.launch { orderStore.setActiveFirst(enabled) }
    }

    /** 重置筛选面板的条件；不动搜索词，也不动排序方式（上游口径）。 */
    fun clearFilters() {
        machineFilter.value = null
        agentFilter.value = null
        dateRange.value = null
        statusFilter.value = SessionListStatus.All
        unreadOnly.value = false
        scheduleContentSearch()
    }

    /** 客户端搜索（2026-11-05）：标题/元信息只过滤当前快照；内容搜索走服务端。 */
    fun setSearchQuery(query: String) {
        searchQuery.value = query
        scheduleContentSearch()
    }

    /** 切换「标题 / 内容」搜索范围。 */
    fun setSearchScope(scope: SessionSearchScope) {
        if (_searchScope.value == scope) return
        _searchScope.value = scope
        scheduleContentSearch()
    }

    /**
     * 内容搜索：输入停顿 350ms 再打服务端，避免每敲一下发一次。
     * 少于两个字符不搜；切回标题搜索立即清空结果。
     */
    private fun scheduleContentSearch() {
        contentSearchJob?.cancel()
        val query = searchQuery.value.trim()
        if (_searchScope.value != SessionSearchScope.Content || query.length < 2) {
            _contentSearch.value = ContentSearchState(query = query)
            return
        }
        // 防抖窗口里先把旧结果清掉并显示「正在搜索」，避免新查询下还挂着
        // 上一次命中的列表。
        _contentSearch.value = ContentSearchState(query = query, isSearching = true)
        contentSearchJob = scope.launch {
            delay(350)
            val fetcher = searchContent
            if (fetcher == null) {
                _contentSearch.value = ContentSearchState(query = query, failed = true)
                return@launch
            }
            val response = try {
                fetcher(query)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                if (searchQuery.value.trim() == query &&
                    _searchScope.value == SessionSearchScope.Content
                ) {
                    _contentSearch.value = ContentSearchState(query = query, failed = true)
                }
                return@launch
            }
            if (searchQuery.value.trim() != query ||
                _searchScope.value != SessionSearchScope.Content
            ) {
                return@launch
            }
            val machine = machineFilter.value
            val results = if (machine == null) {
                response.results
            } else {
                response.results.filter { hit ->
                    (hit.session.metadata?.machineId ?: UNKNOWN_MACHINE_ID) == machine
                }
            }
            _contentSearch.value = ContentSearchState(
                query = query,
                hits = results.map { hit ->
                    ContentSearchHitUi(
                        sessionId = hit.session.id,
                        sessionTitle = sessionTitle(hit.session),
                        sessionMeta = projectLabel(hit.session) ?: hit.session.id.take(8),
                        messageId = hit.match.messageId,
                        role = hit.match.role,
                        snippet = hit.match.snippet,
                        createdAt = hit.match.createdAt,
                        truncated = hit.match.truncated,
                    )
                },
                incomplete = response.hasPotentiallyIncompleteResults,
            )
        }
    }

    fun onSessionOpened(sessionId: String) {
        val summary = sessionStore.sessions.value.firstOrNull { it.id == sessionId } ?: return
        lastSeenStore.markSeen(sessionId, summary.updatedAt)
        val revision = summary.contentRevision
        val report = markRead
        if (revision != null && report != null) {
            scope.launch {
                runCatching { report(sessionId, revision, summary.readState?.version ?: 0) }
            }
        }
    }

    /** 手动标未读：本机立即生效，服务端用 CAS 版本写回（0.34+）。 */
    fun markSessionUnread(sessionId: String) {
        lastSeenStore.markUnread(sessionId)
        val summary = sessionStore.sessions.value.firstOrNull { it.id == sessionId }
        val report = markUnread ?: return
        scope.launch {
            runCatching { report(sessionId, summary?.readState?.version ?: 0) }
        }
    }

    /** 收起/展开一个父组；写进本机偏好，冷启动保留（2026-11-11）。 */
    fun setGroupCollapsed(sessionId: String, collapsed: Boolean) {
        val prefs = treePrefs ?: return
        scope.launch { prefs.setCollapsed(hubKey, sessionId, collapsed) }
    }

    /**
     * 一个父会话的后代统计（2026-11-15）：对话框据此决定能给出哪些选项。
     * 已归档的子会话不计入归档数量；归档判定看 active / lifecycleState。
     */
    data class DescendantSummary(
        val archivable: Int,
        val archiveBlocked: Int,
        val deletable: Int,
        val deleteBlocked: Int,
    ) {
        val total: Int get() = archivable + archiveBlocked
    }

    fun descendantSummary(sessionId: String): DescendantSummary {
        val children = descendantsDeepestFirst(sessionId)
            .filterNot { it.metadata?.lifecycleState == "archived" }
        val archivable = children.count { it.isArchivable() }
        val deletable = children.count { !it.active }
        return DescendantSummary(
            archivable = archivable,
            archiveBlocked = children.size - archivable,
            deletable = deletable,
            deleteBlocked = children.size - deletable,
        )
    }

    private fun SessionSummary.isArchivable(): Boolean =
        active || metadata?.lifecycleState == "running" || metadata?.lifecycleState == "idle"

    /** 所有后代，按深度从深到浅（先处理深层的，父会话最后）。 */
    private fun descendantsDeepestFirst(rootId: String): List<SessionSummary> {
        val all = sessionStore.sessions.value
        val childrenByParent = all.groupBy { it.metadata?.parentSessionId }
        val result = mutableListOf<SessionSummary>()
        val seen = HashSet<String>()
        fun walk(parentId: String) {
            childrenByParent[parentId].orEmpty().forEach { child ->
                if (!seen.add(child.id)) return@forEach
                walk(child.id)
                result += child
            }
        }
        walk(rootId)
        return result
    }

    /** `PUT /sessions/:id/pin` with optimistic re-sort; failures surface on [errors]. */
    fun setPinMode(sessionId: String, mode: PinMode) {
        scope.launch {
            try {
                sessionStore.setPinMode(sessionId, mode.wire)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _errors.tryEmit(SessionListError.PinFailed(sessionId, error.message))
            }
        }
    }

    /** `PUT /sessions/:id/protected`；保护会话不会被清理或删除。 */
    fun setProtected(sessionId: String, protectedState: Boolean) {
        scope.launch {
            try {
                sessionStore.setProtected(sessionId, protectedState)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _errors.tryEmit(SessionListError.ProtectFailed(sessionId, error.message))
            }
        }
    }

    /**
     * `POST /sessions/:id/archive` with optimistic removal; failures surface on [errors].
     *
     * [includeChildren] = 连同所有后代一起归档（2026-11-15）：先归档最深的子会话，
     * 父会话最后归档；任何一步失败就停，并报告已完成多少、卡在哪条。
     * 服务端没有取消归档接口，所以不做回滚承诺。
     */
    fun archiveSession(sessionId: String, includeChildren: Boolean = false) {
        scope.launch {
            if (!includeChildren) {
                // 先记下状态：store 会先乐观移除这一行，失败回滚前已经查不到了。
                val wasActive = sessionStore.sessions.value
                    .firstOrNull { it.id == sessionId }?.active == true
                try {
                    sessionStore.archiveSession(sessionId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    _errors.tryEmit(
                        SessionListError.ArchiveFailed(sessionId, error.message, stillActive = wasActive),
                    )
                }
                return@launch
            }
            val targets = descendantsDeepestFirst(sessionId)
                .filterNot { it.metadata?.lifecycleState == "archived" }
                .filter { it.isArchivable() }
            var done = 0
            for (target in targets) {
                try {
                    sessionStore.archiveSession(target.id)
                    done += 1
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    _errors.tryEmit(
                        SessionListError.ArchiveCascadeFailed(
                            sessionId = sessionId,
                            failedTitle = sessionTitle(target),
                            done = done,
                            total = targets.size + 1,
                            message = error.message,
                        ),
                    )
                    return@launch
                }
            }
            try {
                sessionStore.archiveSession(sessionId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _errors.tryEmit(
                    SessionListError.ArchiveCascadeFailed(
                        sessionId = sessionId,
                        failedTitle = sessionStore.sessions.value.firstOrNull { it.id == sessionId }
                            ?.let { sessionTitle(it) } ?: sessionId.take(8),
                        done = done,
                        total = targets.size + 1,
                        message = error.message,
                    ),
                )
            }
        }
    }

    /** `PATCH /sessions/:id` rename with optimistic `metadata.name`; failures surface on [errors]. */
    fun renameSession(sessionId: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        scope.launch {
            try {
                sessionStore.renameSession(sessionId, trimmed)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _errors.tryEmit(SessionListError.RenameFailed(sessionId, error.message))
            }
        }
    }

    /**
     * `DELETE /sessions/:id` with optimistic removal; 409 while active gets explicit wording (in the UI).
     * [includeChildren] = 连同后代一起删除，先删最深的，父会话最后（2026-11-15）。
     */
    fun deleteSession(
        sessionId: String,
        includeChildren: Boolean = false,
        deleteLocalRecords: Boolean = false,
    ) {
        scope.launch {
            if (!includeChildren) {
                try {
                    sessionStore.deleteSession(sessionId, deleteLocalRecords)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    val stillActive = error is ApiError && error.status == 409
                    _errors.tryEmit(
                        SessionListError.DeleteFailed(
                            sessionId = sessionId,
                            message = if (stillActive) null else error.message,
                            stillActive = stillActive,
                        ),
                    )
                }
                return@launch
            }
            val targets = descendantsDeepestFirst(sessionId)
                .filterNot { it.metadata?.lifecycleState == "archived" }
            var done = 0
            for (target in targets) {
                try {
                    sessionStore.deleteSession(target.id, deleteLocalRecords)
                    done += 1
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    _errors.tryEmit(
                        SessionListError.DeleteCascadeFailed(
                            sessionId = sessionId,
                            failedTitle = sessionTitle(target),
                            done = done,
                            total = targets.size + 1,
                            message = error.message,
                        ),
                    )
                    return@launch
                }
            }
            try {
                sessionStore.deleteSession(sessionId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _errors.tryEmit(
                    SessionListError.DeleteCascadeFailed(
                        sessionId = sessionId,
                        failedTitle = sessionStore.sessions.value.firstOrNull { it.id == sessionId }
                            ?.let { sessionTitle(it) } ?: sessionId.take(8),
                        done = done,
                        total = targets.size + 1,
                        message = error.message,
                    ),
                )
            }
        }
    }

    /**
     * 归档批量清理（2026-12-01）：只删 archived 且 inactive 的行。
     *
     * 子会话先删、父会话后删；父会话如果还有未选中的子会话就跳过，避免留下
     * 指向不存在父级的孤儿。单条失败不阻塞后续，最后统一报数。
     */
    fun deleteArchivedSessions(sessionIds: Collection<String>) = deleteBatch(sessionIds, requireArchived = true)

    /** 首页多选删除（2026-12-08）：已归不归档都行，规则和归档清理一致。 */
    fun deleteSessions(sessionIds: Collection<String>) = deleteBatch(sessionIds, requireArchived = false)

    private fun deleteBatch(sessionIds: Collection<String>, requireArchived: Boolean) {
        val requested = sessionIds.toSet()
        if (requested.isEmpty()) return
        scope.launch {
            val sessions = sessionStore.sessions.value
            val byId = sessions.associateBy { it.id }
            val remaining = sessions.mapTo(mutableSetOf()) { it.id }

            fun depth(id: String): Int {
                var current = byId[id]?.metadata?.parentSessionId
                var depth = 0
                val seen = mutableSetOf<String>()
                while (current != null && seen.add(current) && depth < 32) {
                    depth += 1
                    current = byId[current]?.metadata?.parentSessionId
                }
                return depth
            }

            var deleted = 0
            var skipped = 0
            var failed = 0
            var firstError: String? = null
            for (id in requested.sortedByDescending(::depth)) {
                val session = byId[id]
                if (session == null ||
                    (requireArchived && session.metadata?.lifecycleState != "archived") ||
                    session.active ||
                    session.attachedJob != null ||
                    session.metadata?.protectedAt != null
                ) {
                    skipped += 1
                    continue
                }
                if (sessions.any { it.metadata?.parentSessionId == id && it.id in remaining }) {
                    skipped += 1
                    continue
                }
                try {
                    sessionStore.deleteSession(id)
                    remaining.remove(id)
                    deleted += 1
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    failed += 1
                    if (firstError == null) firstError = error.message
                }
            }
            _errors.tryEmit(
                SessionListError.DeleteBatchFinished(
                    deleted = deleted,
                    skipped = skipped,
                    failed = failed,
                    message = firstError,
                ),
            )
        }
    }

    /**
     * `POST /sessions/:id/reopen` — success emits the (possibly superseding)
     * id on [reopened] so the screen navigates into it; 422 missing-metadata
     * and other failures surface on [errors] via [formatReopenError].
     */
    fun reopenSession(sessionId: String) {
        scope.launch {
            try {
                _reopened.tryEmit(sessionStore.reopenSession(sessionId).sessionId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _errors.tryEmit(SessionListError.ReopenFailed(sessionId, formatReopenError(error)))
            }
        }
    }

    /**
     * `POST /sessions/:id/fork` —— 从列表直接分叉（复制**整个**会话，不动原会话）。
     * 成功把新会话 id 走 [reopened] 那条通道导航过去——两条路对 UI 是同一件事：
     * 「去这个会话」。
     */
    fun forkSession(sessionId: String) {
        // 运行中或有排队消息时 hub 必回 409（2026-12-13 曹大人报「点分叉就失败」）。
        // 先在本地挡下，给一句能看懂的话，不发那个注定失败的请求。
        val row = uiState.value.rows.firstOrNull { it.id == sessionId }
        if (row?.summary?.thinking == true) {
            _errors.tryEmit(SessionListError.ForkBusy(sessionId))
            return
        }
        scope.launch {
            try {
                _reopened.tryEmit(sessionStore.forkSession(sessionId))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _errors.tryEmit(SessionListError.ForkFailed(sessionId, error.message))
            }
        }
    }

    // ------------------------------------------------------------ mapping --

    /** 搜索命中：标题、meta（项目 / worktree / 机器）、flavor 名称，大小写不敏感。 */
    private fun matchesSearch(summary: SessionSummary, needle: String, machineLabel: String?): Boolean {
        val metadata = summary.metadata
        val fields = buildList {
            add(sessionTitle(summary))
            projectLabel(summary)?.let(::add)
            metadata?.worktree?.let { add(it.name.ifBlank { it.branch }) }
            metadata?.flavor?.let { flavor ->
                add(flavor)
                add(Flavors.label(flavor))
            }
            machineLabel?.let(::add)
        }
        return fields.any { it.lowercase(java.util.Locale.ROOT).contains(needle) }
    }

    private fun buildUiState(
        sessions: List<SessionSummary>,
        machines: List<Machine>,
        lastSeen: app.hapi.data.store.LastSeenState,
        filter: String?,
        agentFilter: String?,
        query: String,
        statusFilter: SessionListStatus,
        unreadOnly: Boolean,
        range: SessionDateRange?,
        order: SessionListOrder,
        isRefreshing: Boolean,
        isOffline: Boolean,
        hasLoaded: Boolean,
        isReconnecting: Boolean,
    ): SessionListUiState {
        // 服务端没写 parentSessionId 时，用打开过的子会话记下的 Parent 头兜底。
        // 只补缺失的字段；服务端值永远优先。父子关系在全部会话上解析，
        // routineWorkspace 母窗口即使不显示，也能提供父名和层级。
        val inferredParents = parentStampStore?.parentsFor(hubKey).orEmpty()
        val allSessions = if (inferredParents.isEmpty()) {
            sessions
        } else {
            sessions.map { summary ->
                val meta = summary.metadata
                val inferred = inferredParents[summary.id]
                if (meta != null && meta.parentSessionId.isNullOrBlank() && inferred != null) {
                    summary.copy(metadata = meta.copy(parentSessionId = inferred))
                } else {
                    summary
                }
            }
        }
        // 自动创建的任务运行窗口不进主会话列表（206）；用户手动选的会话没有标记。
        val effectiveSessions = allSessions.withoutRoutineWorkspaces()
        val names = machines.mapNotNull { machine ->
            val metadata = machine.metadata ?: return@mapNotNull null
            val name = metadata.displayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: metadata.host.trim().takeIf { it.isNotEmpty() }
            name?.let { machine.id to it }
        }.toMap()
        val machinesById = machines.associateBy { it.id }
        val sessionMachineIds = effectiveSessions.map { it.metadata?.machineId ?: UNKNOWN_MACHINE_ID }.toSet()
        val nameCounts = names.filterKeys { it in sessionMachineIds }.values.groupingBy { it.lowercase(java.util.Locale.ROOT) }.eachCount()
        val shortIds = sessionMachineIds.associateWith { id ->
            var length = minOf(8, id.length)
            while (length < id.length && sessionMachineIds.any { it != id && it.take(length) == id.take(length) }) length++
            id.take(length)
        }

        // 搜索先过一遍（2026-11-05）：标题、项目/机器、flavor 名称，大小写不敏感。
        // 子会话命中而父会话没命中时把祖先补回来当上下文——否则缩进断在半截，
        // 也看不出这行是谁派发的。后续日期/机器筛选照旧在这个集合上做。
        val needle = query.trim().lowercase(java.util.Locale.ROOT)
        val matchedIds: Set<String> = if (needle.isEmpty()) {
            emptySet()
        } else {
            effectiveSessions.filter { summary ->
                val machineId = summary.metadata?.machineId ?: UNKNOWN_MACHINE_ID
                matchesSearch(summary, needle, names[machineId] ?: shortIds[machineId])
            }.mapTo(HashSet()) { it.id }
        }
        val searched = if (needle.isEmpty()) {
            effectiveSessions
        } else {
            val sessionById = effectiveSessions.associateBy { it.id }
            val included = LinkedHashSet<String>(matchedIds)
            matchedIds.forEach { id ->
                val summary = sessionById[id] ?: return@forEach
                var parentId = summary.metadata?.parentSessionId
                val seen = mutableSetOf(summary.id)
                while (parentId != null && seen.add(parentId)) {
                    val parent = sessionById[parentId] ?: break
                    included.add(parent.id)
                    parentId = parent.metadata?.parentSessionId
                }
            }
            effectiveSessions.filter { it.id in included }
        }

        // Derive choices before filtering so the selection cannot hide alternatives.
        val filters = effectiveSessions
            .groupBy { it.metadata?.machineId ?: UNKNOWN_MACHINE_ID }
            .map { (id, group) ->
                MachineFilterUi(
                    id = id,
                    label = names[id]?.let { name ->
                        if (nameCounts[name.lowercase(java.util.Locale.ROOT)]!! > 1) "$name · ${shortIds.getValue(id)}" else name
                    } ?: shortIds.getValue(id),
                    sessionCount = group.size,
                    unnamed = id !in names,
                    health = machinesById[id]?.health,
                )
            }
            .sortedWith(compareBy<MachineFilterUi> {
                when { it.id == UNKNOWN_MACHINE_ID -> 2; it.unnamed -> 1; else -> 0 }
            }.thenBy { it.label.lowercase(java.util.Locale.ROOT) }.thenBy { it.id })

        // Match the selection invalidator while its collector catches up.
        val activeFilter = filter
            ?.takeIf { filters.size >= 2 && filters.any { chip -> chip.id == it } }

        // 日期范围先过一遍，再按机器过滤；机器筛选项本身仍然按全量算，
        // 免得选了日期之后别的机器从列表里消失。
        val ranged = if (range == null) searched else searched.filter { range.contains(it.updatedAt) }
        val machineScoped = if (activeFilter == null) {
            ranged
        } else {
            ranged.filter { (it.metadata?.machineId ?: UNKNOWN_MACHINE_ID) == activeFilter }
        }

        fun agentId(summary: SessionSummary): String =
            summary.metadata?.flavor?.trim()?.takeIf { it.isNotEmpty() } ?: "unknown"

        // Agent 选项按日期/机器筛选后的集合算；计数不受当前 agent 选择影响。
        val agentFilters = machineScoped
            .groupBy(::agentId)
            .map { (id, group) -> AgentFilterUi(id = id, label = Flavors.label(id), count = group.size) }
            .sortedBy { it.label.lowercase(java.util.Locale.ROOT) }
        val activeAgent = agentFilter?.takeIf { selected -> agentFilters.any { it.id == selected } }
        val agentScoped = if (activeAgent == null) {
            machineScoped
        } else {
            machineScoped.filter { agentId(it) == activeAgent }
        }

        // Show / 仅未读（2026-11-22）：临时透镜，在机器之后、父子嵌套之前。
        val visible = agentScoped.filter { summary ->
            statusFilter.includes(summary) &&
                (!unreadOnly || LastSeenStore.isUnread(summary, lastSeen))
        }

        // 排序方式（持久化）：置顶段仍最前，其次按用户选择（活跃优先可关）。
        // 搜索时不改回基础顺序——本地的搜索是过滤，不是相关性排序。
        val orderedSessions = sortSessionSummaries(visible, order)

        // With one machine — or a machine filter active — every visible row
        // shares the machine, so repeating it per row is noise.
        val showMachine = filters.size >= 2 && activeFilter == null

        val rows = orderedSessions.map { summary ->
            val title = sessionTitle(summary)
            val summaryText = summary.metadata?.summary?.text?.takeIf { it.isNotBlank() }
            SessionRowUi(
                summary = summary,
                title = title,
                subtitle = summaryText?.takeIf { it != title },
                meta = buildList {
                    projectLabel(summary)?.let(::add)
                    summary.metadata?.worktree?.let { add(it.name.ifBlank { it.branch }) }
                }.takeIf { it.isNotEmpty() }?.joinToString(" · "),
                flavor = summary.metadata?.flavor,
                unread = LastSeenStore.isUnread(summary, lastSeen),
                searchMatched = summary.id in matchedIds,
                machine = if (showMachine) filters.find { it.id == (summary.metadata?.machineId ?: UNKNOWN_MACHINE_ID) } else null,
            )
        }

        // 编排关系（2026-11-05）：hub 在 metadata 上写 parentSessionId，这里只做
        // 展示推导——层级、父名、"调度中"的子任务数，都不额外存字段。
        val byId = rows.associateBy { it.id }
        // 父子关系用全部会话解析：routineWorkspace 母窗口虽不显示，仍是合法父节点。
        val allById = allSessions.associateBy { it.id }
        val descendants = rows.groupBy { it.summary.metadata?.parentSessionId }
        val treeRows = rows.map { row ->
            val parentId = row.summary.metadata?.parentSessionId
            val parentSummary = parentId?.let { allById[it] }
            val parentArchived = parentSummary?.metadata?.lifecycleState == "archived" &&
                row.summary.metadata?.lifecycleState != "archived"
            // 首页父行只汇总“还在列表里的子会话”；归档子会话归归档视图，
            // 不能把已归档的也算进「N 个子会话」（2026-11-07 截图 bug）。
            val children = descendants[row.id].orEmpty()
                .filter { it.summary.metadata?.lifecycleState != "archived" }
            row.copy(
                // 父已归档、子还活跃：子提升为根，不缩进到看不见的父行下。
                depth = if (parentArchived) 0 else treeDepth(row.id, allById),
                parentName = parentId?.let { id -> byId[id]?.title ?: allById[id]?.let { sessionTitle(it) } ?: id.take(8) },
                runningChildren = children.count { child ->
                    child.summary.active || child.summary.thinking || child.summary.backgroundTaskCount > 0
                },
                childCount = children.size,
                waitingChildren = children.count { it.summary.pendingRequestsCount > 0 },
                unreadChildren = children.count { LastSeenStore.isUnread(it.summary, lastSeen) },
                parentArchived = parentArchived,
            )
        }

        // 分组内嵌套（2026-11-05，对齐 web）：父会话后面紧跟它的子会话。
        // 只调顺序，不改分组；置顶段和时间分组照旧按根的原始顺序切。
        val orderedRows = nestChildrenUnderParents(treeRows)

        return SessionListUiState(
            rows = orderedRows,
            machineFilters = filters,
            activeMachineFilter = activeFilter,
            agentFilters = agentFilters,
            activeAgentFilter = activeAgent,
            isRefreshing = isRefreshing,
            hasLoaded = hasLoaded,
            isOffline = isOffline,
            dateRange = range,
            statusFilter = statusFilter,
            unreadOnly = unreadOnly,
            order = order,
            isReconnecting = isReconnecting,
            searchQuery = query,
            archivedTotalCount = effectiveSessions.count { it.metadata?.lifecycleState == "archived" },
            skewedMachines = machines.mapNotNull { machine ->
                val metadata = machine.metadata ?: return@mapNotNull null
                val missing = app.hapi.protocol.wire.RunnerSkew
                    .missingRequiredCapabilities(metadata.capabilities)
                if (missing.isEmpty()) return@mapNotNull null
                val label = metadata.displayName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: metadata.host.trim().takeIf { it.isNotEmpty() }
                    ?: machine.id.take(8)
                SkewedMachineUi(machine.id, label, missing)
            },
        )
    }

    companion object {
        /** `getSessionTitle` (`web/src/lib/sessionTitle.ts`). */
        fun sessionTitle(summary: SessionSummary): String {
            val metadata = summary.metadata
            metadata?.name?.takeIf { it.isNotEmpty() }?.let { return it }
            metadata?.summary?.text?.takeIf { it.isNotEmpty() }?.let { return it }
            metadata?.path?.let { path ->
                val tail = path.split('/').lastOrNull { it.isNotEmpty() }
                if (tail != null) return tail
            }
            return summary.id.take(8)
        }

        /**
         * Project identity for the meta line: last two segments of the
         * worktree base path, session path fallback — mirrors the web
         * sidebar's `getGroupDisplayName` rule (`SessionList.tsx`).
         */
        fun projectLabel(summary: SessionSummary): String? {
            val path = summary.metadata?.worktree?.basePath ?: summary.metadata?.path
            if (path.isNullOrEmpty()) return null
            val parts = path.split('/', '\\').filter { it.isNotEmpty() }
            return when {
                parts.isEmpty() -> path
                parts.size == 1 -> parts[0]
                else -> "${parts[parts.size - 2]}/${parts[parts.size - 1]}"
            }
        }
    }
}

/** `PUT /sessions/:id/pin` modes. */
enum class PinMode(val wire: String) {
    None("none"),
    Project("project"),
    Global("global"),
}

sealed interface SessionListError {
    val sessionId: String
    val message: String?

    data class PinFailed(override val sessionId: String, override val message: String?) : SessionListError
    data class ProtectFailed(override val sessionId: String, override val message: String?) : SessionListError
    data class ArchiveFailed(
        override val sessionId: String,
        override val message: String?,
        /** 归档时会话仍在运行：失败多半是做不到“先停再归档”，给一句话说清楚。 */
        val stillActive: Boolean = false,
    ) : SessionListError

    /** 批量归档中途失败：已完成 [done]/[total]，卡在 [failedTitle]（2026-11-15）。 */
    data class ArchiveCascadeFailed(
        override val sessionId: String,
        val failedTitle: String,
        val done: Int,
        val total: Int,
        override val message: String?,
    ) : SessionListError
    data class RenameFailed(override val sessionId: String, override val message: String?) : SessionListError
    data class DeleteFailed(
        override val sessionId: String,
        override val message: String?,
        /** `DELETE` answered 409 — session still active; UI shows the archive-first wording. */
        val stillActive: Boolean = false,
    ) : SessionListError
    /** 批量删除中途失败：已完成 [done]/[total]，卡在 [failedTitle]。 */
    data class DeleteCascadeFailed(
        override val sessionId: String,
        val failedTitle: String,
        val done: Int,
        val total: Int,
        override val message: String?,
    ) : SessionListError

    /** 归档清理完成：逐条删，失败不阻塞，最后一次性报数。 */
    data class DeleteBatchFinished(
        val deleted: Int,
        val skipped: Int,
        val failed: Int,
        override val message: String? = null,
    ) : SessionListError {
        override val sessionId: String get() = ""
    }

    data class ReopenFailed(override val sessionId: String, override val message: String?) : SessionListError

    /** 分叉失败（409 = 原生历史已不连续 / 该 flavor 不支持）。 */
    data class ForkFailed(override val sessionId: String, override val message: String?) : SessionListError

    /** 本地就挡下的分叉：会话还在跑（hub 对运行中的分叉一律 409）。 */
    data class ForkBusy(override val sessionId: String) : SessionListError {
        override val message: String? get() = null
    }

    /** Machines list refresh failed — advisory only, never the offline banner. */
    data class MachinesRefreshFailed(override val message: String?) : SessionListError {
        override val sessionId: String get() = ""
    }
}
