package app.hapi.data.store

import app.hapi.data.api.HapiApi
import android.util.Log
import app.hapi.protocol.wire.EventTrigger
import app.hapi.protocol.wire.FileTrigger
import app.hapi.protocol.wire.Schedule
import app.hapi.protocol.wire.ScheduleCommand
import app.hapi.protocol.wire.ScheduleRetimePayload
import app.hapi.protocol.wire.ScheduleTimePatchRequest
import app.hapi.protocol.wire.ScheduleRun
import app.hapi.protocol.wire.ScheduleUpsertRequest
import app.hapi.protocol.wire.SyncEvent
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer

/** 日程页的三态：首次加载 / 可用 / 出错（有快照时列表仍然可看）。 */
sealed interface ScheduleFeedState {
    data object Loading : ScheduleFeedState
    data object Ready : ScheduleFeedState
    data class Error(val message: String? = null) : ScheduleFeedState
}

/** 日程数据层接口（生产实现 [ScheduleStore]；测试用假实现）。 */
interface ScheduleListStore {
    val schedules: StateFlow<List<Schedule>>

    /** 服务端时钟：分组「今天」、判断「已错过」都用它，避免手机时钟漂移。 */
    val serverNow: StateFlow<Long>

    val feedState: StateFlow<ScheduleFeedState>

    /** `GET /api/schedules`；失败落到 [feedState]，不抛出。 */
    suspend fun refresh()

    /** 合并短时间内的多次刷新请求（SSE 连发 / CRUD 后）。 */
    fun scheduleRefresh()

    /** 路由 `schedule-*` 事件：updated/due/failed 触发刷新，digest 不碰列表。 */
    fun applyScheduleEvent(event: SyncEvent)

    suspend fun create(request: ScheduleUpsertRequest): Schedule

    suspend fun update(scheduleId: String, request: ScheduleUpsertRequest): Schedule

    suspend fun delete(scheduleId: String)

    /** 只改别名（PATCH alias），返回更新后的行。 */
    suspend fun updateAlias(scheduleId: String, alias: String): Schedule

    /** 只改提醒方式（PATCH notifyMode）。 */
    suspend fun updateNotifyMode(scheduleId: String, notifyMode: String): Schedule


    /** `POST /api/schedules/:id/run` — 立即运行一次。 */
    suspend fun runNow(scheduleId: String)

    /** `GET /api/schedules/:id/runs` — 最近运行历史。 */
    suspend fun fetchRuns(scheduleId: String): List<ScheduleRun>

    /**
     * 本进程见过的运行记录会话（2026-11-25）：只用于会话列表的「任务会话」标记。
     * 不是全量索引——没打开过详情的任务不会在这里出现。
     */
    val runSessionIds: StateFlow<Set<String>>

    /** `POST /api/schedules/:id/commands` — Windows 启用/停用/立即运行/改时间。 */
    suspend fun sendCommand(
        scheduleId: String,
        action: String,
        payload: ScheduleRetimePayload? = null,
    ): ScheduleCommand

    /** `PATCH /api/schedules/:id {atTime,...}` — 手填例程改时间。 */
    suspend fun updateTime(scheduleId: String, request: ScheduleTimePatchRequest): Schedule

    /** `GET /api/schedules/:id/file-trigger` — 读取文件变化触发配置。 */
    suspend fun fetchFileTrigger(scheduleId: String): FileTrigger?

    /** `PUT /api/schedules/:id/file-trigger` — upsert 配置。 */
    suspend fun saveFileTrigger(scheduleId: String, trigger: FileTrigger): FileTrigger

    /** `DELETE /api/schedules/:id/file-trigger` — 删除配置。 */
    suspend fun deleteFileTrigger(scheduleId: String)

    /** `GET /api/schedules/:id/event-trigger` — 读取事件日志触发配置。 */
    suspend fun fetchEventTrigger(scheduleId: String): EventTrigger?

    /** `PUT /api/schedules/:id/event-trigger` — upsert 配置。 */
    suspend fun saveEventTrigger(scheduleId: String, trigger: EventTrigger): EventTrigger

    /** `DELETE /api/schedules/:id/event-trigger` — 删除配置。 */
    suspend fun deleteEventTrigger(scheduleId: String)

    /** `GET /api/schedules/:id/commands?limit=` — 最近命令记录。 */
    suspend fun fetchCommands(scheduleId: String, limit: Int = 20): List<ScheduleCommand>

    /** `PATCH /api/schedules/:id {ignored}` — 收纳 / 恢复。 */
    suspend fun updateIgnored(scheduleId: String, ignored: Boolean): Schedule

    /** `POST /api/schedules/:id/restore` — 撤销手填软删除。 */
    suspend fun restoreDeleted(scheduleId: String): Schedule
}

/**
 * 每日日程缓存（2026-11-24）。
 *
 * 与 [MachineStore] 同构：`GET /api/schedules` 拉全量，`schedule-updated` /
 * `schedule-due` / `schedule-failed` 只作为「刷新」信号（契约没有约定
 * patch 载荷），按 `nextAt` 升序排列，快照写到每个 hub 的目录里，断网冷启动
 * 先显示上次列表。App 不做本地调度——到点提醒来自 hub 的 SSE 事件。
 */
class ScheduleStore(
    private val api: HapiApi,
    private val scope: CoroutineScope,
    snapshotDir: File? = null,
    private val refreshBatchMs: Long = REFRESH_BATCH_MS,
) : ScheduleListStore {

    private val snapshot: JsonSnapshotStore<List<Schedule>>? = snapshotDir?.let { dir ->
        JsonSnapshotStore(
            file = File(dir, "schedules.json"),
            serializer = ListSerializer(Schedule.serializer()),
            scope = scope,
        )
    }

    private val _schedules = MutableStateFlow(sortSchedules(snapshot?.load() ?: emptyList()))
    override val schedules: StateFlow<List<Schedule>> = _schedules.asStateFlow()

    // 手机与 hub 通常同一时区、时钟由系统同步；刷新成功后立刻换成 serverNow。
    private val _serverNow = MutableStateFlow(System.currentTimeMillis())
    override val serverNow: StateFlow<Long> = _serverNow.asStateFlow()

    private val _feedState = MutableStateFlow<ScheduleFeedState>(
        if (_schedules.value.isEmpty()) ScheduleFeedState.Loading else ScheduleFeedState.Ready,
    )
    override val feedState: StateFlow<ScheduleFeedState> = _feedState.asStateFlow()

    private val refreshMutex = Mutex()
    private val refreshQueued = AtomicBoolean(false)

    /** 把防抖中的快照立刻落盘（App 退后台 / 测试）。 */
    suspend fun flushPersistence() {
        snapshot?.flush()
    }

    override suspend fun refresh() {
        refreshMutex.withLock {
            try {
                val response = api.getSchedules()
                _schedules.value = sortSchedules(response.schedules)
                _serverNow.value = response.serverNow
                snapshot?.scheduleWrite(_schedules.value)
                _feedState.value = ScheduleFeedState.Ready
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                // 临时定位日志（183）：解析/网络失败时把原因打到 logcat。
                Log.w("ScheduleStore", "refresh failed", error)
                _feedState.value = ScheduleFeedState.Error(error.message)
            }
        }
    }

    override fun scheduleRefresh() {
        if (!refreshQueued.compareAndSet(false, true)) return
        scope.launch {
            delay(refreshBatchMs)
            refreshQueued.set(false)
            // 失败已经落进 feedState，这里不再传播（后台刷新没有调用方接）。
            runCatching { refresh() }
        }
    }

    override fun applyScheduleEvent(event: SyncEvent) {
        when (event) {
            is SyncEvent.ScheduleUpdated,
            is SyncEvent.ScheduleDue,
            is SyncEvent.ScheduleFailed,
            is SyncEvent.ScheduleRunFinished,
            is SyncEvent.ScheduleCommandUpdated,
            -> scheduleRefresh()

            else -> Unit
        }
    }

    override suspend fun create(request: ScheduleUpsertRequest): Schedule {
        val created = api.createSchedule(request).schedule
        refresh()
        return created
    }

    override suspend fun update(scheduleId: String, request: ScheduleUpsertRequest): Schedule {
        val updated = api.updateSchedule(scheduleId, request).schedule
        refresh()
        return updated
    }

    override suspend fun delete(scheduleId: String) {
        api.deleteSchedule(scheduleId)
        refresh()
    }

    override suspend fun updateAlias(scheduleId: String, alias: String): Schedule {
        val updated = api.updateScheduleAlias(scheduleId, alias).schedule
        refresh()
        return updated
    }

    override suspend fun updateNotifyMode(scheduleId: String, notifyMode: String): Schedule {
        val updated = api.updateScheduleNotifyMode(scheduleId, notifyMode).schedule
        refresh()
        return updated
    }


    override suspend fun runNow(scheduleId: String) {
        api.runSchedule(scheduleId)
    }

    private val _runSessionIds = MutableStateFlow<Set<String>>(emptySet())
    override val runSessionIds: StateFlow<Set<String>> = _runSessionIds.asStateFlow()

    override suspend fun fetchRuns(scheduleId: String): List<ScheduleRun> {
        val runs = api.getScheduleRuns(scheduleId).runs.sortedByDescending { it.startedAt }
        val ids = runs.mapNotNull { it.sessionId }.filter { it.isNotBlank() }.toSet()
        if (ids.isNotEmpty()) _runSessionIds.update { it + ids }
        return runs
    }

    override suspend fun sendCommand(
        scheduleId: String,
        action: String,
        payload: ScheduleRetimePayload?,
    ): ScheduleCommand = api.postScheduleCommand(scheduleId, action, payload).command

    override suspend fun updateTime(
        scheduleId: String,
        request: ScheduleTimePatchRequest,
    ): Schedule {
        val updated = api.updateScheduleTime(scheduleId, request).schedule
        refresh()
        return updated
    }

    override suspend fun fetchFileTrigger(scheduleId: String): FileTrigger? =
        api.getScheduleFileTrigger(scheduleId).trigger

    override suspend fun saveFileTrigger(scheduleId: String, trigger: FileTrigger): FileTrigger =
        api.putScheduleFileTrigger(scheduleId, trigger).trigger ?: trigger

    override suspend fun deleteFileTrigger(scheduleId: String) {
        api.deleteScheduleFileTrigger(scheduleId)
    }

    override suspend fun fetchEventTrigger(scheduleId: String): EventTrigger? =
        api.getScheduleEventTrigger(scheduleId).trigger

    override suspend fun saveEventTrigger(scheduleId: String, trigger: EventTrigger): EventTrigger =
        api.putScheduleEventTrigger(scheduleId, trigger).trigger ?: trigger

    override suspend fun deleteEventTrigger(scheduleId: String) {
        api.deleteScheduleEventTrigger(scheduleId)
    }

    override suspend fun fetchCommands(scheduleId: String, limit: Int): List<ScheduleCommand> =
        api.getScheduleCommands(scheduleId, limit).commands.sortedByDescending {
            it.finishedAt ?: it.createdAt ?: 0L
        }

    override suspend fun updateIgnored(scheduleId: String, ignored: Boolean): Schedule {
        val updated = api.updateScheduleIgnored(scheduleId, ignored).schedule
        refresh()
        return updated
    }

    override suspend fun restoreDeleted(scheduleId: String): Schedule {
        val restored = api.restoreSchedule(scheduleId).schedule
        refresh()
        return restored
    }

    private fun sortSchedules(list: List<Schedule>): List<Schedule> =
        list.sortedWith(
            compareBy<Schedule> { it.nextAt ?: Long.MAX_VALUE }
                .thenBy { it.title.lowercase() },
        )

    private companion object {
        const val REFRESH_BATCH_MS: Long = 300
    }
}
