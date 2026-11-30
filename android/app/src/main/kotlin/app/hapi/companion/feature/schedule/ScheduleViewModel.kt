package app.hapi.companion.feature.schedule

import androidx.lifecycle.ViewModel
import app.hapi.companion.di.ScheduleButlerStore
import app.hapi.companion.feature.directorybrowser.RemoteDirectoryBrowserController
import app.hapi.companion.feature.directorybrowser.RemoteDirectoryPath
import app.hapi.data.api.ApiError
import app.hapi.data.store.ScheduleFeedState
import app.hapi.data.store.ScheduleListStore
import app.hapi.protocol.wire.Machine
import app.hapi.protocol.wire.MachineListDirectoryResponse
import app.hapi.protocol.wire.EventTrigger
import app.hapi.protocol.wire.FileTrigger
import app.hapi.protocol.wire.Schedule
import app.hapi.protocol.wire.ScheduleCommand
import app.hapi.protocol.wire.ScheduleRetimePayload
import app.hapi.protocol.wire.ScheduleTimePatchRequest
import app.hapi.protocol.wire.ScheduleRun
import app.hapi.protocol.wire.SpawnResponse
import app.hapi.protocol.wire.ScheduleUpsertRequest
import app.hapi.protocol.wire.SessionSummary
import app.hapi.protocol.wire.SyncEvent
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 日程页的分组：今天 / 本周 / 触发 / 每月 / 循环 / 登录与一次性。 */
data class ScheduleGroups(
    val today: List<Schedule> = emptyList(),
    val week: List<Schedule> = emptyList(),
    /** triggerType=after：由上游例程完成后触发，没有固定日期。 */
    val chain: List<Schedule> = emptyList(),
    val monthly: List<Schedule> = emptyList(),
    val interval: List<Schedule> = emptyList(),
    /** 下次时间在 7 天之后（例如一次性任务排到月底）。 */
    val later: List<Schedule> = emptyList(),
    /** 只放 logon / once 且没有 nextAt 的行（登录触发、一次性无下次时间）。 */
    val other: List<Schedule> = emptyList(),
) {
    val isEmpty: Boolean
        get() = today.isEmpty() && week.isEmpty() && chain.isEmpty() && monthly.isEmpty() &&
            interval.isEmpty() && later.isEmpty() && other.isEmpty()
}

data class ScheduleUiState(
    val groups: ScheduleGroups = ScheduleGroups(),
    val loading: Boolean = true,
    /** 加载失败且没有本地快照时，页面显示错误态；有快照时列表照常显示。 */
    val error: Boolean = false,
    val serverNow: Long = System.currentTimeMillis(),
)

/** 新建/编辑/删除的瞬时状态：Working → Completed / Error。 */
sealed interface ScheduleActionState {
    data object Idle : ScheduleActionState
    data object Working : ScheduleActionState
    data object Completed : ScheduleActionState
    data class Error(val message: String? = null) : ScheduleActionState
}

/** 一次性 UI 事件：Snackbar 文案 / 发送成功后跳会话。 */
sealed interface ScheduleMessage {
    data object Saved : ScheduleMessage
    data object Deleted : ScheduleMessage
    data object ToggleFailed : ScheduleMessage
    data object RunStartFailed : ScheduleMessage
    data object SendFailed : ScheduleMessage
    /** 已把上下文发到会话；kind 决定完成提示文案。 */
    data class SentToSession(val sessionId: String, val kind: ScheduleSendKind) : ScheduleMessage

    /** Windows 命令失败：kind 决定提示（接口未部署 / 不支持 / 其它）。 */
    data class CommandFailed(
        val kind: CommandErrorKind,
        val message: String? = null,
        /** 出错的命令动作（retime 需要专门的降级文案）。 */
        val action: String? = null,
    ) : ScheduleMessage

    data object ButlerCreated : ScheduleMessage
    data class ButlerCreateFailed(val message: String? = null) : ScheduleMessage
    data object ButlerInitFailed : ScheduleMessage
    data object ButlerSendFailed : ScheduleMessage

    /** Windows 命令回执完成：页面播报「电脑端已启用/已停用」等。 */
    data class CommandDone(val action: String) : ScheduleMessage

    /** 批量动作完成：页面按动作弹撤销条或结果汇总。 */
    data class BatchFinished(
        val action: ScheduleBatchAction,
        val total: Int,
        val succeeded: Int,
        val failures: List<BatchFailure>,
        val undoIds: List<String>,
        val disabledOnPc: Boolean,
    ) : ScheduleMessage

    /** 右滑收纳：Snackbar 可撤销（只回滚收纳，电脑任务状态不变）。 */
    data class SwipeArchived(val scheduleId: String, val title: String) : ScheduleMessage

    /** 右滑恢复：Snackbar 可撤销（重新收纳）。 */
    data class SwipeRestored(val scheduleId: String, val title: String) : ScheduleMessage

    /** 手填已软删除：页面弹 5 秒撤销条。 */
    data class DeletedUndo(val scheduleId: String, val title: String) : ScheduleMessage
    data object Restored : ScheduleMessage
    data object Ignored : ScheduleMessage
    data class IgnoreFailed(val kind: CommandErrorKind, val message: String? = null) : ScheduleMessage
}

/** Windows 命令失败的归类（VM 不依赖 R，页面负责三语文案）。 */
enum class CommandErrorKind {
    /** hub 还没有 /commands 接口（404）——电脑端未升级。 */
    NOT_UPGRADED,
    /** 400 unsupported_source：不是 Windows 行。 */
    UNSUPPORTED,
    OTHER,
}

/** 「最近命令」的加载态。 */
data class ScheduleCommandsState(
    val loading: Boolean = false,
    val commands: List<ScheduleCommand> = emptyList(),
    val error: Boolean = false,
)

/** 批量执行中某一条的失败：名称给用户看，message 给展开详情。 */
data class BatchFailure(val title: String, val message: String?)

/** 批量执行进度（底部动作条展示「已处理 i/N」）。 */
data class ScheduleBatchState(
    val running: Boolean = false,
    val action: ScheduleBatchAction? = null,
    val total: Int = 0,
    val done: Int = 0,
    val succeeded: Int = 0,
    val failures: List<BatchFailure> = emptyList(),
)

/** 发到会话的消息用途：对话创建 / 对话修改 / 失败诊断 / 产出跟进。 */
enum class ScheduleSendKind {
    CREATE,
    MODIFY,
    DIAGNOSE,
    FOLLOWUP,
}

/** 单个例程的运行历史状态。 */
data class ScheduleRunsState(
    val loading: Boolean = false,
    val runs: List<ScheduleRun> = emptyList(),
    val error: Boolean = false,
)

enum class FileTriggerError {
    LOAD,
    SAVE,
    DELETE,
}

/** 详情页「文件变化触发」卡片状态；scheduleId 用来丢弃切换详情后的旧响应。 */
data class FileTriggerUiState(
    val scheduleId: String? = null,
    val loading: Boolean = false,
    val trigger: FileTrigger? = null,
    val saving: Boolean = false,
    val error: FileTriggerError? = null,
)

enum class EventTriggerError {
    LOAD,
    SAVE,
    DELETE,
}

/** 详情页「事件日志触发」卡片状态。 */
data class EventTriggerUiState(
    val scheduleId: String? = null,
    val loading: Boolean = false,
    val trigger: EventTrigger? = null,
    val saving: Boolean = false,
    val error: EventTriggerError? = null,
)

/**
 * 日程页 ViewModel（2026-11-24）。
 *
 * 只做「分组 + 表单动作转发」：时间计算以 store 的 `serverNow` 为基准（hub
 * 是唯一的钟），本机只负责把 epoch 换算成本地时区的日期做分组。
 * Windows 行只读，开关与增删改只对手填行开放。
 */
class ScheduleViewModel(
    private val store: ScheduleListStore,
    /** 例程的目标会话选择器（跨会话列表）。 */
    val sessions: StateFlow<List<SessionSummary>>,
    runEvents: Flow<SyncEvent>,
    /** 往会话里发消息（对话修改/对话创建/失败诊断）。 */
    private val sendMessage: suspend (sessionId: String, text: String) -> Unit,
    /** `POST /api/sessions/:id/resume` — 管家会话离线时先唤醒再发。 */
    private val resumeSession: suspend (sessionId: String) -> String,
    /** 机器列表：产出目录浏览用它定位 outputPath 所在的机器。 */
    private val machines: StateFlow<List<Machine>>,
    /** `POST /api/machines/:id/list-directory`：复用远程目录浏览。 */
    listDirectory: suspend (
        machineId: String,
        path: String,
        includeHidden: Boolean,
    ) -> MachineListDirectoryResponse,
    directoryLookupFailed: String,
    /** 例程管家：每 hub 一个会话 id（DataStore）。 */
    private val butler: ScheduleButlerStore,
    /** 范围筛选偏好（DataStore）。 */
    private val listPrefs: app.hapi.companion.di.ScheduleListPrefs,
    /** `POST /api/machines/:id/spawn` — 创建管家会话复用现有新建链路。 */
    private val spawnSession: suspend (machineId: String, directory: String) -> SpawnResponse,
    /** `PATCH /api/sessions/:id` — 管家会话命名。 */
    private val renameSession: suspend (sessionId: String, name: String) -> Unit,
    private val scope: CoroutineScope,
    private val zone: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {

    val uiState: StateFlow<ScheduleUiState> = combine(
        store.schedules,
        store.serverNow,
        store.feedState,
    ) { schedules, serverNow, feed ->
        ScheduleUiState(
            groups = group(schedules, serverNow),
            loading = feed is ScheduleFeedState.Loading && schedules.isEmpty(),
            error = feed is ScheduleFeedState.Error && schedules.isEmpty(),
            serverNow = serverNow,
        )
    }.stateIn(scope, SharingStarted.Eagerly, ScheduleUiState())

    private val _action = MutableStateFlow<ScheduleActionState>(ScheduleActionState.Idle)
    val action: StateFlow<ScheduleActionState> = _action.asStateFlow()

    /** 详情页运行历史；按例程 id 缓存。 */
    private val _runs = MutableStateFlow<Map<String, ScheduleRunsState>>(emptyMap())
    val runs: StateFlow<Map<String, ScheduleRunsState>> = _runs.asStateFlow()

    /** 详情页文件变化触发配置（同一时间只展示当前详情）。 */
    private val _fileTrigger = MutableStateFlow(FileTriggerUiState())
    val fileTrigger: StateFlow<FileTriggerUiState> = _fileTrigger.asStateFlow()

    /** 详情页事件日志触发配置（同一时间只展示当前详情）。 */
    private val _eventTrigger = MutableStateFlow(EventTriggerUiState())
    val eventTrigger: StateFlow<EventTriggerUiState> = _eventTrigger.asStateFlow()

    /** 本机发起、尚未收到 `schedule-run-finished` 的运行：id → 开始时间。 */
    private val _runningSince = MutableStateFlow<Map<String, Long>>(emptyMap())
    val runningSince: StateFlow<Map<String, Long>> = _runningSince.asStateFlow()

    /** 开关乐观值：PATCH 返回前先按用户意图显示，失败回滚。 */
    private val _optimisticEnabled = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val optimisticEnabled: StateFlow<Map<String, Boolean>> = _optimisticEnabled.asStateFlow()

    /** 下拉刷新进行中。 */
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** 对话消息发送中（防止重复点击）。 */
    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending.asStateFlow()

    private val _messages = MutableSharedFlow<ScheduleMessage>(extraBufferCapacity = 8)
    val messages: SharedFlow<ScheduleMessage> = _messages.asSharedFlow()

    /** 提醒方式 PATCH 失败：详情弹层内联提示（Snackbar 会被弹层挡住）。 */
    private val _notifyModeError = MutableStateFlow(false)
    val notifyModeError: StateFlow<Boolean> = _notifyModeError.asStateFlow()

    /** 产出目录浏览（复用新会话的远程目录选择器）。 */
    val outputBrowser = RemoteDirectoryBrowserController(
        scope = scope,
        listDirectory = listDirectory,
        fallbackError = directoryLookupFailed,
    )

    // ------------------------------------------------------- 例程管家 -- //

    /** 顶层范围：在用 / 全部 / 需处理（持久化）。 */
    val listScope: StateFlow<ScheduleScope> = listPrefs.scope

    /** 任务页「显示后台服务」开关（206，持久化，默认关）。 */
    val showBackgroundServices: StateFlow<Boolean> = listPrefs.showBackgroundServices

    fun setListScope(value: ScheduleScope) {
        scope.launch { listPrefs.setScope(value) }
    }

    fun setShowBackgroundServices(value: Boolean) {
        scope.launch { listPrefs.setShowBackgroundServices(value) }
    }

    val butlerSessionId: StateFlow<String?> = butler.sessionId

    /** 管家会话本身（在线 = CLI 进程还活着）；未设置/被移出列表时为 null。 */
    val butlerSession: StateFlow<SessionSummary?> = combine(
        sessions,
        butler.sessionId,
    ) { list, id ->
        if (id == null) null else list.firstOrNull { it.id == id }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    private val _butlerCreating = MutableStateFlow(false)
    val butlerCreating: StateFlow<Boolean> = _butlerCreating.asStateFlow()

    /** 创建管家：spawn → 命名 → 发初始化指令 → 记 id。 */
    fun createButler() {
        if (_butlerCreating.value) return
        if (butler.sessionId.value != null) return
        _butlerCreating.value = true
        scope.launch {
            var created: String? = null
            try {
                val machine = machines.value.firstOrNull { it.active } ?: machines.value.firstOrNull()
                val directory = machine?.let { RemoteDirectoryPath.browseRoots(it).firstOrNull() }
                    ?: machine?.metadata?.homeDir
                if (machine == null || directory.isNullOrBlank()) {
                    _messages.emit(ScheduleMessage.ButlerCreateFailed())
                    return@launch
                }
                val spawn = spawnSession(machine.id, directory)
                val sessionId = spawn.sessionId
                if (spawn.type != "success" || sessionId.isNullOrBlank()) {
                    _messages.emit(ScheduleMessage.ButlerCreateFailed(spawn.message))
                    return@launch
                }
                created = sessionId
                renameSession(sessionId, BUTLER_SESSION_NAME)
                butler.set(sessionId)
                val sent = runCatching {
                    sendMessage(sessionId, BUTLER_INIT_MESSAGE)
                }
                if (sent.isFailure) {
                    _messages.emit(ScheduleMessage.ButlerInitFailed)
                } else {
                    _messages.emit(ScheduleMessage.ButlerCreated)
                }
            } catch (cancellation: kotlinx.coroutines.CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                if (created != null) {
                    // 会话已经建出来了：留住它，提示初始化失败即可。
                    butler.set(created)
                    _messages.emit(ScheduleMessage.ButlerInitFailed)
                } else {
                    _messages.emit(ScheduleMessage.ButlerCreateFailed(error.message))
                }
            } finally {
                _butlerCreating.value = false
            }
        }
    }

    /** 对话创建：把用户描述发给管家，成功事件由页面跳会话。 */
    fun sendCreateToButler(text: String) {
        val id = butler.sessionId.value ?: return
        if (text.isBlank()) return
        val message = buildString {
            appendLine("【任务助手 · 新建任务】")
            appendLine("用户想创建这个任务：")
            append(text.trim())
        }
        sendToSession(id, message, ScheduleSendKind.CREATE)
    }

    /** 绑定一个现有会话作为任务助手（207：未绑定时引导选择一次）。 */
    suspend fun bindButler(sessionId: String) {
        if (sessionId.isBlank()) return
        butler.set(sessionId)
    }

    // ------------------------------------------------- Windows 命令态 -- //

    /** 正在下发的命令：scheduleId → 最新一条（pending/dispatched）。 */
    private val _commandPending = MutableStateFlow<Map<String, ScheduleCommand>>(emptyMap())
    val commandPending: StateFlow<Map<String, ScheduleCommand>> = _commandPending.asStateFlow()

    /** 详情页「最近命令」，按例程 id 缓存。 */
    private val _commands = MutableStateFlow<Map<String, ScheduleCommandsState>>(emptyMap())
    val commands: StateFlow<Map<String, ScheduleCommandsState>> = _commands.asStateFlow()

    /** 批量执行进度（2026-11-25）。 */
    private val _batch = MutableStateFlow(ScheduleBatchState())
    val batch: StateFlow<ScheduleBatchState> = _batch.asStateFlow()

    /** Windows 行：启用 / 停用 / 立即运行。重复点会被 pending 挡住。 */
    fun sendWindowsCommand(schedule: Schedule, action: String) {
        if (!schedule.isWindows) return
        if (_commandPending.value.containsKey(schedule.id)) return
        scope.launch {
            dispatchWindowsCommand(schedule, action)
                .onFailure { error ->
                    val api = error as? ApiError
                    _messages.emit(
                        ScheduleMessage.CommandFailed(
                            kind = commandErrorKind(error),
                            message = api?.body ?: error.message,
                            action = action,
                        ),
                    )
                }
        }
    }

    /** 下发一条 Windows 命令并维护 pending；批量与单条共用。 */
    private suspend fun dispatchWindowsCommand(
        schedule: Schedule,
        action: String,
        payload: ScheduleRetimePayload? = null,
    ): Result<ScheduleCommand> {
        if (_commandPending.value.containsKey(schedule.id)) {
            return Result.failure(IllegalStateException(schedule.displayTitle()))
        }
        _commandPending.update {
            it + (schedule.id to ScheduleCommand(
                scheduleId = schedule.id,
                action = action,
                status = ScheduleCommand.STATUS_PENDING,
                createdAt = System.currentTimeMillis(),
            ))
        }
        return runCatching { store.sendCommand(schedule.id, action, payload) }
            .onSuccess { command ->
                applyCommand(command)
                loadCommands(schedule.id, force = true)
            }
            .onFailure { _commandPending.update { it - schedule.id } }
    }

    private fun commandErrorKind(error: Throwable): CommandErrorKind =
        when ((error as? ApiError)?.status) {
            404 -> CommandErrorKind.NOT_UPGRADED
            400 -> CommandErrorKind.UNSUPPORTED
            else -> CommandErrorKind.OTHER
        }

    /** 手填提醒 / 例程改时间：PATCH 时间字段，成功即刷新。 */
    fun retimeManual(
        schedule: Schedule,
        atTime: String?,
        weekdays: String?,
        monthDay: Int?,
        nextAt: Long? = null,
        intervalMs: Long? = null,
        logonDelayMs: Long? = null,
    ) {
        if (_action.value == ScheduleActionState.Working) return
        _action.value = ScheduleActionState.Working
        scope.launch {
            runCatching {
                store.updateTime(
                    schedule.id,
                    ScheduleTimePatchRequest(
                        atTime = atTime,
                        weekdays = weekdays,
                        monthDay = monthDay,
                        nextAt = nextAt,
                        intervalMs = intervalMs,
                        logonDelayMs = logonDelayMs,
                    ),
                )
            }.onSuccess {
                _action.value = ScheduleActionState.Completed
                _messages.tryEmit(ScheduleMessage.Saved)
            }.onFailure {
                _action.value = ScheduleActionState.Error(it.message)
            }
        }
    }

    /** Windows 任务改时间：下发 retime 命令（hub schema 43）。 */
    fun retimeWindows(
        schedule: Schedule,
        atTime: String?,
        weekdays: String?,
        monthDay: Int?,
        nextAt: Long? = null,
        intervalMs: Long? = null,
        logonDelayMs: Long? = null,
    ) {
        if (!schedule.isWindows) return
        if (_commandPending.value.containsKey(schedule.id)) return
        scope.launch {
            dispatchWindowsCommand(
                schedule = schedule,
                action = ScheduleCommand.ACTION_RETIME,
                payload = ScheduleRetimePayload(
                    atTime = atTime,
                    weekdays = weekdays,
                    monthDay = monthDay,
                    nextAt = nextAt,
                    intervalMs = intervalMs,
                    logonDelayMs = logonDelayMs,
                ),
            ).onFailure { error ->
                val api = error as? ApiError
                _messages.emit(
                    ScheduleMessage.CommandFailed(
                        kind = commandErrorKind(error),
                        message = api?.body ?: error.message,
                        action = ScheduleCommand.ACTION_RETIME,
                    ),
                )
            }
        }
    }

    /**
     * 批量启用 / 停用 / 收纳 / 恢复（2026-11-25）。
     *
     * 逐条执行，Windows 走命令队列（异步回执照旧反映在行内 pending），
     * 手填走 PATCH。收纳时勾选「同时在电脑上停用」只对启用中的 Windows
     * 任务下发 disable；撤销只回滚收纳，不回滚停用。
     */
    fun runBatch(
        action: ScheduleBatchAction,
        targets: List<Schedule>,
        disableOnPc: Boolean = false,
    ) {
        if (_batch.value.running) return
        if (targets.isEmpty()) return
        _batch.value = ScheduleBatchState(
            running = true,
            action = action,
            total = targets.size,
        )
        scope.launch {
            var succeeded = 0
            val failures = mutableListOf<BatchFailure>()
            val undoIds = mutableListOf<String>()
            targets.forEachIndexed { index, schedule ->
                var undoable = false
                val error = runCatching {
                    when (action) {
                        ScheduleBatchAction.ENABLE -> {
                            if (schedule.isWindows) {
                                dispatchWindowsCommand(
                                    schedule,
                                    ScheduleCommand.ACTION_ENABLE,
                                ).getOrThrow()
                            } else {
                                store.update(
                                    schedule.id,
                                    schedule.toUpsertRequest(enabled = true),
                                )
                            }
                        }

                        ScheduleBatchAction.DISABLE -> {
                            if (schedule.isWindows) {
                                dispatchWindowsCommand(
                                    schedule,
                                    ScheduleCommand.ACTION_DISABLE,
                                ).getOrThrow()
                            } else {
                                store.update(
                                    schedule.id,
                                    schedule.toUpsertRequest(enabled = false),
                                )
                            }
                        }

                        ScheduleBatchAction.IGNORE -> {
                            store.updateIgnored(schedule.id, true)
                            undoable = true
                            if (disableOnPc && schedule.isWindows && schedule.enabled) {
                                dispatchWindowsCommand(
                                    schedule,
                                    ScheduleCommand.ACTION_DISABLE,
                                ).getOrThrow()
                            }
                        }

                        ScheduleBatchAction.RESTORE -> {
                            store.updateIgnored(schedule.id, false)
                            undoable = true
                        }
                    }
                }.exceptionOrNull()
                if (error == null) {
                    succeeded++
                } else {
                    failures += BatchFailure(schedule.displayTitle(), error.message)
                }
                if (undoable) undoIds += schedule.id
                _batch.update {
                    it.copy(
                        done = index + 1,
                        succeeded = succeeded,
                        failures = failures.toList(),
                    )
                }
            }
            store.scheduleRefresh()
            _batch.update { it.copy(running = false) }
            _messages.emit(
                ScheduleMessage.BatchFinished(
                    action = action,
                    total = targets.size,
                    succeeded = succeeded,
                    failures = failures.toList(),
                    undoIds = undoIds.toList(),
                    disabledOnPc = disableOnPc && action == ScheduleBatchAction.IGNORE,
                ),
            )
        }
    }

    /** 批量收纳的撤销：只把 ignored 改回去，电脑停用不回滚。 */
    fun undoBatchIgnore(ids: List<String>) {
        if (ids.isEmpty()) return
        scope.launch {
            var failed = false
            ids.forEach { id ->
                if (runCatching { store.updateIgnored(id, false) }.isFailure) failed = true
            }
            store.scheduleRefresh()
            _messages.tryEmit(
                if (failed) ScheduleMessage.ToggleFailed else ScheduleMessage.Restored,
            )
        }
    }

    /** 批量恢复的撤销：重新收纳。 */
    fun undoBatchRestore(ids: List<String>) {
        if (ids.isEmpty()) return
        scope.launch {
            var failed = false
            ids.forEach { id ->
                if (runCatching { store.updateIgnored(id, true) }.isFailure) failed = true
            }
            store.scheduleRefresh()
            _messages.tryEmit(
                if (failed) ScheduleMessage.ToggleFailed else ScheduleMessage.Ignored,
            )
        }
    }

    /** 右滑收纳：直接 PATCH ignored=true，页面给可撤销 Snackbar。 */
    fun swipeArchive(schedule: Schedule) {
        if (_action.value == ScheduleActionState.Working) return
        _action.value = ScheduleActionState.Working
        scope.launch {
            runCatching { store.updateIgnored(schedule.id, true) }
                .onSuccess {
                    _action.value = ScheduleActionState.Idle
                    _messages.tryEmit(
                        ScheduleMessage.SwipeArchived(schedule.id, schedule.displayTitle()),
                    )
                }
                .onFailure { error ->
                    _action.value = ScheduleActionState.Idle
                    _messages.tryEmit(
                        ScheduleMessage.IgnoreFailed(
                            commandErrorKind(error),
                            (error as? ApiError)?.body ?: error.message,
                        ),
                    )
                }
        }
    }

    /** 右滑恢复：直接 PATCH ignored=false。 */
    fun swipeRestore(schedule: Schedule) {
        if (_action.value == ScheduleActionState.Working) return
        _action.value = ScheduleActionState.Working
        scope.launch {
            runCatching { store.updateIgnored(schedule.id, false) }
                .onSuccess {
                    _action.value = ScheduleActionState.Idle
                    _messages.tryEmit(
                        ScheduleMessage.SwipeRestored(schedule.id, schedule.displayTitle()),
                    )
                }
                .onFailure { error ->
                    _action.value = ScheduleActionState.Idle
                    _messages.tryEmit(
                        ScheduleMessage.IgnoreFailed(
                            commandErrorKind(error),
                            (error as? ApiError)?.body ?: error.message,
                        ),
                    )
                }
        }
    }

    /** 没有 SSE 时：用 GET /commands 核对 pending 是否已经在电脑上完成。 */
    private suspend fun reconcilePendingCommands() {
        val pending = _commandPending.value
        if (pending.isEmpty()) return
        for ((scheduleId, waiting) in pending) {
            val commands = runCatching { store.fetchCommands(scheduleId, limit = 5) }
                .getOrDefault(emptyList())
            val threshold = (waiting.createdAt ?: 0L) - 5_000L
            val finished = commands.firstOrNull { command ->
                command.action == waiting.action &&
                    command.isTerminal &&
                    (command.createdAt ?: 0L) >= threshold
            }
            if (finished != null) applyCommand(finished)
        }
    }

    /** 拉取某个例程最近 20 条命令（详情打开时调用）。 */
    fun loadCommands(scheduleId: String, force: Boolean = false) {
        val current = _commands.value[scheduleId]
        if (!force && current?.loading == true) return
        val previous = current?.commands.orEmpty()
        _commands.update {
            it + (scheduleId to ScheduleCommandsState(loading = true, commands = previous))
        }
        scope.launch {
            runCatching { store.fetchCommands(scheduleId, limit = 20) }
                .onSuccess { list ->
                    _commands.update {
                        it + (scheduleId to ScheduleCommandsState(commands = list.take(20)))
                    }
                }
                .onFailure {
                    _commands.update {
                        it + (scheduleId to ScheduleCommandsState(
                            commands = previous,
                            error = true,
                        ))
                    }
                }
        }
    }

    private fun applyCommand(command: ScheduleCommand) {
        if (command.scheduleId.isBlank()) return
        val wasPending = _commandPending.value.containsKey(command.scheduleId)
        val active = command.status == ScheduleCommand.STATUS_PENDING ||
            command.status == ScheduleCommand.STATUS_DISPATCHED
        _commandPending.update { map ->
            if (active) map + (command.scheduleId to command) else map - command.scheduleId
        }
        _commands.update { map ->
            val state = map[command.scheduleId] ?: return@update map
            val merged = (listOf(command) + state.commands)
                .distinctBy { it.id.ifBlank { "${it.action}:${it.status}:${it.finishedAt}" } }
                .sortedByDescending { it.finishedAt ?: it.createdAt ?: 0L }
                .take(20)
            map + (command.scheduleId to state.copy(commands = merged, error = false))
        }
        when (command.status) {
            ScheduleCommand.STATUS_DONE -> {
                store.scheduleRefresh()
                loadCommands(command.scheduleId, force = true)
                // 只播报用户真的等过的那条命令，避免 SSE 重放刷屏。
                if (wasPending) _messages.tryEmit(ScheduleMessage.CommandDone(command.action))
            }
            ScheduleCommand.STATUS_FAILED -> {
                store.scheduleRefresh()
                loadCommands(command.scheduleId, force = true)
                _messages.tryEmit(
                    ScheduleMessage.CommandFailed(
                        kind = CommandErrorKind.OTHER,
                        message = command.result?.message,
                    ),
                )
            }
        }
    }

    init {
        // 运行结束事件：清掉行上的「运行中」，并把历史刷新一次。
        scope.launch {
            runEvents.collect { event ->
                when (event) {
                    is SyncEvent.ScheduleRunFinished -> {
                        val id = event.scheduleKey ?: return@collect
                        _runningSince.update { it - id }
                        loadRuns(id)
                    }

                    is SyncEvent.ScheduleCommandUpdated -> {
                        val scheduleId = event.scheduleId ?: return@collect
                        applyCommand(
                            ScheduleCommand(
                                id = event.id.orEmpty(),
                                scheduleId = scheduleId,
                                action = event.action.orEmpty(),
                                status = event.status.orEmpty(),
                                result = event.result,
                                finishedAt = event.finishedAt,
                            ),
                        )
                    }

                    else -> Unit
                }
            }
        }
    }

    fun refresh() {
        if (_refreshing.value) return
        _refreshing.value = true
        scope.launch {
            try {
                store.refresh()
                // SSE 缺席时的兜底：刷新列表顺手核对一次未完成的命令。
                reconcilePendingCommands()
            } finally {
                _refreshing.value = false
            }
        }
    }

    /**
     * 把一段上下文/描述发到会话；成功事件由页面负责跳转与提示。
     * 管家会话离线时先 resume 一次再发（与聊天页的 409 恢复一致）。
     */
    fun sendToSession(
        sessionId: String,
        text: String,
        kind: ScheduleSendKind = ScheduleSendKind.CREATE,
    ) {
        if (text.isBlank() || _sending.value) return
        _sending.value = true
        scope.launch {
            runCatching { sendWithResume(sessionId, text) }
                .onSuccess { target -> _messages.emit(ScheduleMessage.SentToSession(target, kind)) }
                .onFailure { _messages.emit(ScheduleMessage.SendFailed) }
            _sending.value = false
        }
    }

    private suspend fun sendWithResume(sessionId: String, text: String): String =
        try {
            sendMessage(sessionId, text)
            sessionId
        } catch (error: ApiError) {
            if (error.status == 409 && error.code == "session_inactive") {
                val resumed = resumeSession(sessionId)
                sendMessage(resumed, text)
                resumed
            } else {
                throw error
            }
        }

    /** 失败诊断：把例程上下文发到用户选的会话，成功后跳会话。 */
    fun diagnose(sessionId: String, text: String) {
        sendToSession(sessionId, text, ScheduleSendKind.DIAGNOSE)
    }

    /**
     * 打开产出目录：优先用例程目标会话所在机器，其次活跃机器。
     * outputPath 不在工作区根内时把盘符根加进 roots，保证能定位到该目录。
     */
    fun openOutputBrowser(schedule: Schedule) {
        val path = schedule.outputPath?.takeIf { it.isNotBlank() } ?: return
        val sessionMachineId = schedule.targetSessionId?.let { id ->
            sessions.value.firstOrNull { it.id == id }?.metadata?.machineId
        }
        val machine = machines.value.firstOrNull { it.id == sessionMachineId }
            ?: machines.value.firstOrNull { it.active }
            ?: machines.value.firstOrNull()
            ?: return
        val roots = RemoteDirectoryPath.browseRoots(machine) + listOfNotNull(driveRoot(path))
        outputBrowser.open(machine.id, roots.distinct(), path)
    }

    fun closeOutputBrowser() {
        outputBrowser.close()
    }

    private fun driveRoot(path: String): String? =
        Regex("^[A-Za-z]:[\\\\/]").find(path.trim())?.value

    /** 拉取某个例程最近 10 条运行历史（详情页打开时调用）。 */
    fun loadRuns(scheduleId: String) {
        if (_runs.value[scheduleId]?.loading == true) return
        val previous = _runs.value[scheduleId]?.runs.orEmpty()
        _runs.update { it + (scheduleId to ScheduleRunsState(loading = true, runs = previous)) }
        scope.launch {
            runCatching { store.fetchRuns(scheduleId) }
                .onSuccess { list ->
                    _runs.update {
                        it + (scheduleId to ScheduleRunsState(runs = list.take(10)))
                    }
                }
                .onFailure {
                    _runs.update {
                        it + (scheduleId to ScheduleRunsState(runs = previous, error = true))
                    }
                }
        }
    }

    /** 读取当前 Agent 任务的「文件变化触发」配置。 */
    fun loadFileTrigger(scheduleId: String) {
        _fileTrigger.value = FileTriggerUiState(scheduleId = scheduleId, loading = true)
        scope.launch {
            runCatching { store.fetchFileTrigger(scheduleId) }
                .onSuccess { trigger ->
                    _fileTrigger.update {
                        if (it.scheduleId != scheduleId) it
                        else FileTriggerUiState(scheduleId = scheduleId, trigger = trigger)
                    }
                }
                .onFailure {
                    _fileTrigger.update {
                        if (it.scheduleId != scheduleId) it
                        else it.copy(loading = false, error = FileTriggerError.LOAD)
                    }
                }
        }
    }

    /** 保存文件变化触发配置；成功后卡片用服务端返回值刷新。 */
    fun saveFileTrigger(scheduleId: String, trigger: FileTrigger) {
        if (_fileTrigger.value.saving) return
        _fileTrigger.update {
            if (it.scheduleId == scheduleId) it.copy(saving = true, error = null) else it
        }
        scope.launch {
            runCatching { store.saveFileTrigger(scheduleId, trigger) }
                .onSuccess { saved ->
                    _fileTrigger.value = FileTriggerUiState(
                        scheduleId = scheduleId,
                        trigger = saved,
                    )
                }
                .onFailure {
                    _fileTrigger.update {
                        if (it.scheduleId != scheduleId) it
                        else it.copy(saving = false, error = FileTriggerError.SAVE)
                    }
                }
        }
    }

    /** 删除文件变化触发配置。 */
    fun deleteFileTrigger(scheduleId: String) {
        if (_fileTrigger.value.saving) return
        _fileTrigger.update {
            if (it.scheduleId == scheduleId) it.copy(saving = true, error = null) else it
        }
        scope.launch {
            runCatching { store.deleteFileTrigger(scheduleId) }
                .onSuccess {
                    _fileTrigger.value = FileTriggerUiState(scheduleId = scheduleId)
                }
                .onFailure {
                    _fileTrigger.update {
                        if (it.scheduleId != scheduleId) it
                        else it.copy(saving = false, error = FileTriggerError.DELETE)
                    }
                }
        }
    }

    /** 读取当前 Agent 任务的「事件日志触发」配置。 */
    fun loadEventTrigger(scheduleId: String) {
        _eventTrigger.value = EventTriggerUiState(scheduleId = scheduleId, loading = true)
        scope.launch {
            runCatching { store.fetchEventTrigger(scheduleId) }
                .onSuccess { trigger ->
                    _eventTrigger.update {
                        if (it.scheduleId != scheduleId) it
                        else EventTriggerUiState(scheduleId = scheduleId, trigger = trigger)
                    }
                }
                .onFailure {
                    _eventTrigger.update {
                        if (it.scheduleId != scheduleId) it
                        else it.copy(loading = false, error = EventTriggerError.LOAD)
                    }
                }
        }
    }

    /** 保存事件日志触发配置；成功后卡片用服务端返回值刷新。 */
    fun saveEventTrigger(scheduleId: String, trigger: EventTrigger) {
        if (_eventTrigger.value.saving) return
        _eventTrigger.update {
            if (it.scheduleId == scheduleId) it.copy(saving = true, error = null) else it
        }
        scope.launch {
            runCatching { store.saveEventTrigger(scheduleId, trigger) }
                .onSuccess { saved ->
                    _eventTrigger.value = EventTriggerUiState(
                        scheduleId = scheduleId,
                        trigger = saved,
                    )
                }
                .onFailure {
                    _eventTrigger.update {
                        if (it.scheduleId != scheduleId) it
                        else it.copy(saving = false, error = EventTriggerError.SAVE)
                    }
                }
        }
    }

    /** 删除事件日志触发配置。 */
    fun deleteEventTrigger(scheduleId: String) {
        if (_eventTrigger.value.saving) return
        _eventTrigger.update {
            if (it.scheduleId == scheduleId) it.copy(saving = true, error = null) else it
        }
        scope.launch {
            runCatching { store.deleteEventTrigger(scheduleId) }
                .onSuccess {
                    _eventTrigger.value = EventTriggerUiState(scheduleId = scheduleId)
                }
                .onFailure {
                    _eventTrigger.update {
                        if (it.scheduleId != scheduleId) it
                        else it.copy(saving = false, error = EventTriggerError.DELETE)
                    }
                }
        }
    }

    /** 立即运行一次。行上的「运行中」由本地状态 + 结束事件维护。 */
    fun runNow(schedule: Schedule) {
        if (!schedule.isManual) return
        if (_runningSince.value.containsKey(schedule.id)) return
        _runningSince.update { it + (schedule.id to System.currentTimeMillis()) }
        scope.launch {
            runCatching { store.runNow(schedule.id) }
                .onSuccess { loadRuns(schedule.id) }
                .onFailure {
                    _runningSince.update { it - schedule.id }
                    _messages.tryEmit(ScheduleMessage.RunStartFailed)
                }
        }
    }

    /** 只有手填行能切开关：先乐观更新，PATCH 失败回滚并提示。 */
    fun setEnabled(schedule: Schedule, enabled: Boolean) {
        if (!schedule.isManual) return
        _optimisticEnabled.update { it + (schedule.id to enabled) }
        scope.launch {
            runCatching { store.update(schedule.id, schedule.toUpsertRequest(enabled = enabled)) }
                .onSuccess { _optimisticEnabled.update { it - schedule.id } }
                .onFailure {
                    _optimisticEnabled.update { it - schedule.id }
                    store.scheduleRefresh()
                    _messages.tryEmit(ScheduleMessage.ToggleFailed)
                }
        }
    }

    fun save(editingId: String?, request: ScheduleUpsertRequest) {
        if (_action.value == ScheduleActionState.Working) return
        _action.value = ScheduleActionState.Working
        scope.launch {
            runCatching {
                if (editingId == null) store.create(request) else store.update(editingId, request)
            }.onSuccess {
                _action.value = ScheduleActionState.Completed
                _messages.tryEmit(ScheduleMessage.Saved)
            }.onFailure {
                _action.value = ScheduleActionState.Error(it.message)
            }
        }
    }

    /** 换一个详情页时清掉上一页的提醒方式错误。 */
    fun clearNotifyModeError() {
        _notifyModeError.value = false
    }

    /** 提醒方式四档（schema 40）：改动即时 PATCH，失败提示并回读列表。 */
    fun setNotifyMode(schedule: Schedule, mode: String) {
        if (schedule.notifyMode == mode) return
        _action.value = ScheduleActionState.Working
        scope.launch {
            runCatching { store.updateNotifyMode(schedule.id, mode) }
                .onSuccess {
                    _notifyModeError.value = false
                    _action.value = ScheduleActionState.Idle
                }
                .onFailure {
                    _notifyModeError.value = true
                    _action.value = ScheduleActionState.Idle
                    store.scheduleRefresh()
                }
        }
    }

    /** 只改别名（Windows 行唯一可写字段）；空串表示清除。 */
    fun setAlias(schedule: Schedule, alias: String) {
        if (_action.value == ScheduleActionState.Working) return
        _action.value = ScheduleActionState.Working
        scope.launch {
            runCatching { store.updateAlias(schedule.id, alias.trim()) }
                .onSuccess {
                    _action.value = ScheduleActionState.Completed
                    _messages.tryEmit(ScheduleMessage.Saved)
                }
                .onFailure {
                    _action.value = ScheduleActionState.Error(it.message)
                }
        }
    }

    /** 手填删除：直接软删除，页面弹 5 秒撤销条（列表见 DeleteUndo）。 */
    fun delete(schedule: Schedule) {
        if (!schedule.isManual) return
        if (_action.value == ScheduleActionState.Working) return
        _action.value = ScheduleActionState.Working
        scope.launch {
            runCatching { store.delete(schedule.id) }
                .onSuccess {
                    _action.value = ScheduleActionState.Completed
                    _messages.tryEmit(ScheduleMessage.DeletedUndo(schedule.id, schedule.displayTitle()))
                }
                .onFailure { _action.value = ScheduleActionState.Error(it.message) }
        }
    }

    /** 撤销软删除（POST /restore）。 */
    fun restoreDeleted(scheduleId: String) {
        scope.launch {
            runCatching { store.restoreDeleted(scheduleId) }
                .onSuccess { _messages.tryEmit(ScheduleMessage.Restored) }
                .onFailure {
                    _messages.tryEmit(
                        ScheduleMessage.CommandFailed(CommandErrorKind.OTHER, it.message),
                    )
                }
        }
    }

    /** 收纳 / 恢复（PATCH ignored）；收纳 Windows 行时可同时下发停用命令。 */
    fun setIgnored(schedule: Schedule, ignored: Boolean, disableOnPc: Boolean = false) {
        if (_action.value == ScheduleActionState.Working) return
        _action.value = ScheduleActionState.Working
        scope.launch {
            runCatching { store.updateIgnored(schedule.id, ignored) }
                .onSuccess {
                    _action.value = ScheduleActionState.Idle
                    _messages.tryEmit(
                        if (ignored) ScheduleMessage.Ignored else ScheduleMessage.Restored,
                    )
                    if (ignored && disableOnPc && schedule.isWindows && schedule.enabled) {
                        sendWindowsCommand(schedule, ScheduleCommand.ACTION_DISABLE)
                    }
                }
                .onFailure { error ->
                    _action.value = ScheduleActionState.Idle
                    val api = error as? ApiError
                    val kind = when (api?.status) {
                        404 -> CommandErrorKind.NOT_UPGRADED
                        400 -> CommandErrorKind.UNSUPPORTED
                        else -> CommandErrorKind.OTHER
                    }
                    _messages.tryEmit(
                        ScheduleMessage.IgnoreFailed(kind, api?.body ?: error.message),
                    )
                }
        }
    }

    /** 页面消费掉 Completed/Error 后复位，避免下一次打开表单立刻被关掉。 */
    fun consumeAction() {
        _action.value = ScheduleActionState.Idle
    }

    private fun group(schedules: List<Schedule>, serverNow: Long): ScheduleGroups {
        val today = Instant.ofEpochMilli(serverNow).atZone(zone).toLocalDate()
        val weekEnd = today.plusDays(7)
        val todayRows = mutableListOf<Schedule>()
        val weekRows = mutableListOf<Schedule>()
        val chainRows = mutableListOf<Schedule>()
        val monthlyRows = mutableListOf<Schedule>()
        val intervalRows = mutableListOf<Schedule>()
        val laterRows = mutableListOf<Schedule>()
        val otherRows = mutableListOf<Schedule>()

        for (schedule in schedules) {
            val nextDate = schedule.nextAt
                ?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            when {
                // 链式触发（triggerType=after）独立成组：没有固定日期。
                schedule.isAfterTrigger -> chainRows += schedule

                // 登录触发 / 一次性且没有下次时间：没有「哪一天」可归。
                (schedule.kind == Schedule.KIND_LOGON || schedule.kind == Schedule.KIND_ONCE) &&
                    nextDate == null -> otherRows += schedule

                // 今天：nextAt 是今天（daily/weekly/monthly/once；interval 不进今天）。
                schedule.kind != Schedule.KIND_INTERVAL && nextDate == today ->
                    todayRows += schedule

                schedule.kind == Schedule.KIND_MONTHLY -> monthlyRows += schedule
                schedule.kind == Schedule.KIND_INTERVAL -> intervalRows += schedule

                // 本周：nextAt 在今天之后 7 天内。
                nextDate != null && nextDate > today && nextDate <= weekEnd ->
                    weekRows += schedule

                // 7 天之后：一次性任务排到更远的日子。
                nextDate != null && nextDate > weekEnd -> laterRows += schedule

                // 兜底：daily/weekly 缺 nextAt 等异常数据。
                else -> otherRows += schedule
            }
        }
        return ScheduleGroups(
            today = todayRows,
            week = weekRows,
            chain = chainRows,
            monthly = monthlyRows,
            interval = intervalRows,
            later = laterRows,
            other = otherRows,
        )
    }
}

/** 把已有行转成 PATCH 的整份可编辑字段（开关切换走这里）。 */
fun Schedule.toUpsertRequest(enabled: Boolean = this.enabled): ScheduleUpsertRequest =
    ScheduleUpsertRequest(
        title = title,
        note = note,
        kind = kind,
        atTime = atTime,
        // hub 的 weekdays 是 "1,3,5" 字符串，不是数组。
        weekdays = weekdayList.takeIf { it.isNotEmpty() }?.joinToString(","),
        monthDay = monthDay,
        timezone = timezone,
        remindBeforeMin = remindBeforeMin,
        enabled = enabled,
    )
