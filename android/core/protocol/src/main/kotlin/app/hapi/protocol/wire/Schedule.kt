package app.hapi.protocol.wire

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * 每日定时任务（日程）的 wire 模型（2026-11-24）。
 *
 * 契约见 `daily-schedule-design.md`：Windows 任务由 PC 采集器镜像进 hub，
 * 手填提醒在 App 里建；hub 是唯一的钟，客户端只消费事件、不做本地调度。
 *
 * [weekdays] 故意保留为 [JsonElement]：契约只写了 `weekdays?`，hub 可能
 * 发数组 `[1,3,5]`，也可能发字符串 `"1,3,5"`；[weekdayList] 两种都认，
 * 避免因为一个字段的编码方式让整页解析失败。
 */
@Serializable
data class Schedule(
    val id: String,
    val source: String = SOURCE_MANUAL,
    val externalId: String? = null,
    val title: String,
    val note: String? = null,
    /** [KIND_DAILY] / [KIND_WEEKLY] / [KIND_MONTHLY] / [KIND_INTERVAL]。 */
    val kind: String = KIND_DAILY,
    /** `"HH:MM"` 本地墙钟；interval 行可为空。 */
    val atTime: String? = null,
    val weekdays: JsonElement? = null,
    val monthDay: Int? = null,
    val intervalMs: Long? = null,
    /** logon：登录后延迟（毫秒，0 = 登录后立即）。 */
    val logonDelayMs: Long? = null,
    val timezone: String = "Asia/Shanghai",
    val enabled: Boolean = true,
    val remindBeforeMin: Int = 0,
    val nextAt: Long? = null,
    val lastFiredAt: Long? = null,
    val lastRunAt: Long? = null,
    /**
     * Windows `LastTaskResult`。用 Long 而不是 Int：HRESULT 类结果可能超过
     * `Int.MAX_VALUE`（实测 2147946720 = 0x80070021），Int 会让整个列表
     * 反序列化失败（183 真机「日程加载失败」的根因）。
     */
    val lastResult: Long? = null,
    val updatedAt: Long = 0,
    /**
     * Windows 任务的命令行动作（详情页只读展示）。契约字段表里没有它，
     * 属于可选扩展：hub 给了就展示，没给不影响任何行为。
     */
    val action: String? = null,

    // ---- 例程中心（2026-11-24）：提醒 / Agent 例程共用一张表 ----
    /** [RUN_MODE_REMINDER] / [RUN_MODE_AGENT]；旧行缺失按提醒处理。 */
    val runMode: String? = null,
    val description: String? = null,
    /** Agent 例程的指令正文。 */
    val prompt: String? = null,
    /** Agent 例程写入的目标会话。 */
    val targetSessionId: String? = null,
    val workspace: String? = null,
    /** Agent 例程的产出目录（PC 侧路径，详情可打开远程目录）。 */
    val outputPath: String? = null,
    val validUntil: Long? = null,
    val lastOutputAt: Long? = null,
    /** 最近一次产出数量；当前按「今日新增」展示（hub 约定）。 */
    val lastOutputCount: Int? = null,
    /** 完成后是否通知（本地通知也受设置里的总开关约束）。契约未列，可选扩展。 */
    val notify: Boolean? = null,
    /** 用户起的别名（hub 38→39 新增）；优先于技术名展示。 */
    val alias: String? = null,

    // ---- 通知分档 / 链式触发（hub schema 40，2026-11-24） ----
    /** [NOTIFY_SILENT] / [NOTIFY_FAILURE] / [NOTIFY_ALWAYS] / [NOTIFY_DIGEST]。 */
    val notifyMode: String? = null,
    /** [TRIGGER_TIME] / [TRIGGER_AFTER]（在某任务完成后）。 */
    val triggerType: String? = null,
    val afterScheduleId: String? = null,

    // ---- 交互重构（hub schema 42，2026-11-24） ----
    /** 用户收纳：不出现在主列表、不发日程提醒；电脑任务本体不变。 */
    val ignored: Boolean = false,
    val ignoredAt: Long? = null,
    /** Windows 立即运行是否在电脑白名单；null = 未知（旧 hub）。 */
    val runAllowed: Boolean? = null,

    // ---- 产出后续（hub schema 44，2026-11-25） ----
    /** 待裁决 / 待归并计数；旧 hub 不返回时整块隐藏。 */
    val followUp: ScheduleFollowUp? = null,
) {
    val isManual: Boolean get() = source == SOURCE_MANUAL

    val isWindows: Boolean get() = source == SOURCE_WINDOWS

    val isAgentRoutine: Boolean get() = runMode == RUN_MODE_AGENT

    /** 缺省提醒方式：Windows 行只报失败，Agent/提醒每次都报。 */
    fun notifyModeOrDefault(): String = notifyMode ?: if (isWindows) NOTIFY_FAILURE else NOTIFY_ALWAYS

    val isAfterTrigger: Boolean get() = triggerType == TRIGGER_AFTER

    /** ISO 星期（1=周一 … 7=周日）；兼容数组与 `"1,3,5"` 两种编码。 */
    val weekdayList: List<Int>
        get() = when (val raw = weekdays) {
            is JsonArray -> raw.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
            is JsonPrimitive -> raw.contentOrNull
                ?.split(',')
                ?.mapNotNull { it.trim().toIntOrNull() }
                ?: emptyList()
            else -> emptyList()
        }

    companion object {
        const val SOURCE_MANUAL: String = "manual"
        const val SOURCE_WINDOWS: String = "windows"

        const val KIND_DAILY: String = "daily"
        const val KIND_WEEKLY: String = "weekly"
        const val KIND_MONTHLY: String = "monthly"
        const val KIND_INTERVAL: String = "interval"

        /** Windows 镜像专用：登录触发 / 一次性（没有墙钟节奏）。 */
        const val KIND_LOGON: String = "logon"
        const val KIND_ONCE: String = "once"

        /** 到点超过这么久才收到事件 → 视为「已错过」：页面标记、通知不补发。 */
        const val MISSED_GRACE_MS: Long = 15 * 60 * 1000L

        /** 例程类型：纯提醒 / Agent 例程。 */
        const val RUN_MODE_REMINDER: String = "reminder"
        const val RUN_MODE_AGENT: String = "agent"

        const val NOTIFY_SILENT: String = "silent"
        const val NOTIFY_FAILURE: String = "failure"
        const val NOTIFY_ALWAYS: String = "always"
        const val NOTIFY_DIGEST: String = "digest"

        const val TRIGGER_TIME: String = "time"
        const val TRIGGER_AFTER: String = "after"
    }
}

/**
 * 产出后续（hub schema 44）：`GET /api/schedules` 每行可带。
 * 计数为 0 / 时间为 null 表示没有对应工作；整块缺席 = 旧 hub。
 */
@Serializable
data class ScheduleFollowUp(
    val reviewBatches: Int = 0,
    val reviewItems: Int = 0,
    val reviewLatestAt: Long? = null,
    val fillPending: Int = 0,
    val fillLatestAt: Long? = null,
    /** 最近产出文件（hub schema 45）；旧 hub 不返回时整列缺席，只显示数量。 */
    val recentOutputs: List<ScheduleRecentOutput>? = null,
) {
    val hasReview: Boolean get() = reviewBatches > 0 || reviewItems > 0
    val hasFill: Boolean get() = fillPending > 0
    val hasAny: Boolean get() = hasReview || hasFill
}

/** 产出目录里的一个文件（名字 / 修改时间 / 字节数）。 */
@Serializable
data class ScheduleRecentOutput(
    val name: String = "",
    val modifiedAt: Long = 0,
    val size: Long = 0,
)

/**
 * Windows 任务命令（2026-11-24）：手机端让电脑执行启用/停用/立即运行。
 *
 * 契约：`POST /api/schedules/{id}/commands {"action":"enable|disable|run"}`
 * → 201 `{command}`；`GET /api/schedules/{id}/commands?limit=20`。电脑侧
 * 执行进度通过 `schedule-command-updated` SSE 推回来。
 */
@Serializable
data class ScheduleCommandResult(
    val code: Long? = null,
    val message: String? = null,
)

@Serializable
data class ScheduleCommand(
    val id: String = "",
    val scheduleId: String = "",
    /** [ACTION_ENABLE] / [ACTION_DISABLE] / [ACTION_RUN]。 */
    val action: String = "",
    /** [STATUS_PENDING] / [STATUS_DISPATCHED] / [STATUS_DONE] / [STATUS_FAILED]。 */
    val status: String = "",
    val namespace: String? = null,
    val result: ScheduleCommandResult? = null,
    val createdAt: Long? = null,
    val updatedAt: Long? = null,
    val finishedAt: Long? = null,
) {
    val isTerminal: Boolean get() = status == STATUS_DONE || status == STATUS_FAILED

    companion object {
        const val ACTION_ENABLE: String = "enable"
        const val ACTION_DISABLE: String = "disable"
        const val ACTION_RUN: String = "run"
        /** hub schema 43：修改 Windows 计划任务的触发器。 */
        const val ACTION_RETIME: String = "retime"

        const val STATUS_PENDING: String = "pending"
        const val STATUS_DISPATCHED: String = "dispatched"
        const val STATUS_DONE: String = "done"
        const val STATUS_FAILED: String = "failed"
    }
}

/**
 * `retime` 命令的 payload（hub schema 43）：
 * `POST /api/schedules/:id/commands {action:"retime", payload:{...}}`。
 */
@Serializable
data class ScheduleRetimePayload(
    /** daily/weekly/monthly/once 的墙钟 "HH:MM"；interval 可空。 */
    val atTime: String? = null,
    /** 逗号分隔的 ISO 星期（"1,3,5"），仅 weekly 使用。 */
    val weekdays: String? = null,
    val monthDay: Int? = null,
    /** once：新的触发时刻（epoch ms）。 */
    val nextAt: Long? = null,
    /** interval：重复间隔（正整数毫秒）。 */
    val intervalMs: Long? = null,
    /** logon：登录后延迟（毫秒，0 = 登录后立即）。 */
    val logonDelayMs: Long? = null,
)

@Serializable
data class ScheduleCommandRequest(
    val action: String,
    val payload: ScheduleRetimePayload? = null,
)

/**
 * 只改时间字段的 PATCH 请求（2026-11-25）：
 * `PATCH /api/schedules/:id {atTime, weekdays?, monthDay?}`。
 * hub 的 patch schema 是 partial，未传字段保持原值。
 */
@Serializable
data class ScheduleTimePatchRequest(
    /** daily/weekly/monthly/once 的墙钟；interval 可空。 */
    val atTime: String? = null,
    val weekdays: String? = null,
    val monthDay: Int? = null,
    /** once：新的触发时刻（epoch ms）。 */
    val nextAt: Long? = null,
    /** interval：重复间隔（正整数毫秒）。 */
    val intervalMs: Long? = null,
    /** logon：登录后延迟（毫秒，0 = 登录后立即）。 */
    val logonDelayMs: Long? = null,
)

@Serializable
data class ScheduleCommandResponse(val command: ScheduleCommand)

/** 文件变化触发（Hub `file-trigger` 契约）：事件取 created/modified/deleted。 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class FileTrigger(
    val path: String,
    @EncodeDefault val pattern: String = "*",
    @EncodeDefault val events: List<String> = listOf(EVENT_CREATED, EVENT_MODIFIED),
    /** 防抖毫秒；UI 以秒展示（1–60 秒）。 */
    @EncodeDefault val debounceMs: Int = 5_000,
    @EncodeDefault val enabled: Boolean = true,
) {
    companion object {
        const val EVENT_CREATED: String = "created"
        const val EVENT_MODIFIED: String = "modified"
        const val EVENT_DELETED: String = "deleted"

        val EVENT_VALUES: List<String> = listOf(EVENT_CREATED, EVENT_MODIFIED, EVENT_DELETED)
    }
}

@Serializable
data class FileTriggerResponse(val trigger: FileTrigger? = null)

/** Windows 事件日志触发（Hub `event-trigger` 契约）。 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class EventTrigger(
    @EncodeDefault val logName: String = "Application",
    val provider: String? = null,
    /** 0–65535；null = 任意事件 ID。 */
    val eventId: Int? = null,
    /** critical / error / warning / information / verbose；null = 任意级别。 */
    val level: String? = null,
    /** 冷却毫秒；UI 以秒展示（1–3600 秒）。 */
    @EncodeDefault val cooldownMs: Int = 60_000,
    @EncodeDefault val enabled: Boolean = true,
) {
    companion object {
        const val LEVEL_CRITICAL: String = "critical"
        const val LEVEL_ERROR: String = "error"
        const val LEVEL_WARNING: String = "warning"
        const val LEVEL_INFORMATION: String = "information"
        const val LEVEL_VERBOSE: String = "verbose"

        val LEVEL_VALUES: List<String> = listOf(
            LEVEL_CRITICAL,
            LEVEL_ERROR,
            LEVEL_WARNING,
            LEVEL_INFORMATION,
            LEVEL_VERBOSE,
        )
    }
}

@Serializable
data class EventTriggerResponse(val trigger: EventTrigger? = null)

@Serializable
data class ScheduleCommandsResponse(val commands: List<ScheduleCommand> = emptyList())

/** `GET /api/schedules` — 服务端时钟 + 当前 namespace 的日程列表。 */
@Serializable
data class SchedulesResponse(
    val serverNow: Long,
    val schedules: List<Schedule> = emptyList(),
)

/**
 * Agent 运行窗口的三态目标：
 *
 * - 字段本身 `null`（不传这个属性）= 不改；
 * - [Clear] = 显式写 `null`，让 hub 解绑、首次运行自己建窗口；
 * - [Session] = 指定一个已有会话。
 *
 * HapiJson 的 `explicitNulls = false` 会把普通 `null` 属性整个省掉，
 * 所以「解绑」只能用自定义序列化器直写 JsonNull。
 */
@Serializable(with = ScheduleTargetSessionSerializer::class)
sealed interface ScheduleTargetSession {
    data object Clear : ScheduleTargetSession
    data class Session(val id: String) : ScheduleTargetSession
}

object ScheduleTargetSessionSerializer : KSerializer<ScheduleTargetSession> {
    override val descriptor: SerialDescriptor = JsonElement.serializer().descriptor

    override fun serialize(encoder: Encoder, value: ScheduleTargetSession) {
        val json = encoder as? JsonEncoder
            ?: throw SerializationException("ScheduleTargetSession requires a JSON encoder")
        json.encodeJsonElement(
            when (value) {
                ScheduleTargetSession.Clear -> JsonNull
                is ScheduleTargetSession.Session -> JsonPrimitive(value.id)
            },
        )
    }

    override fun deserialize(decoder: Decoder): ScheduleTargetSession {
        val json = decoder as? JsonDecoder
            ?: throw SerializationException("ScheduleTargetSession requires a JSON decoder")
        return when (val element = json.decodeJsonElement()) {
            is JsonNull -> ScheduleTargetSession.Clear
            is JsonPrimitive -> ScheduleTargetSession.Session(element.content)
            else -> throw SerializationException("Invalid targetSessionId: $element")
        }
    }
}

/**
 * `POST /api/schedules` 与 `PATCH /api/schedules/:id` 的请求体。
 *
 * PATCH 按「整份可编辑字段」发送（不是逐字段 diff）：表单本来就是整份
 * 编辑，省掉 nullable 三态与清空字段的歧义。hub 侧对未知字段应当忽略。
 *
 * 字段与 `hub/src/sync/scheduleSchemas.ts` 的 `scheduleFields` 对齐：
 * `weekdays` 是 **逗号分隔字符串**（`"1,3,5"`）而不是数组；`timezone` 在
 * POST 时必填，取设备当前 IANA 时区。
 *
 * `remindBeforeMin` / `enabled` 的默认值故意是 `null`：HapiJson 开了
 * `ignoreUnknownKeys`/`explicitNulls=false`，而 kotlinx 默认 `encodeDefaults
 * = false`——如果默认写成 0/true，显式的「提前 0 分钟」「启用」会被当成
 * 默认值省略，PATCH 就关得掉、开不回来（183 真机实测）。
 */
@Serializable
data class ScheduleUpsertRequest(
    val title: String,
    val note: String? = null,
    val kind: String,
    val atTime: String? = null,
    val weekdays: String? = null,
    val monthDay: Int? = null,
    val timezone: String,
    val remindBeforeMin: Int? = null,
    val enabled: Boolean? = null,
    // ---- 例程中心（2026-11-24） ----
    val runMode: String? = null,
    val description: String? = null,
    val prompt: String? = null,
    /** 见 [ScheduleTargetSession]：省略 = 不改，Clear = 解绑，Session = 指定。 */
    val targetSessionId: ScheduleTargetSession? = null,
    val workspace: String? = null,
    val outputPath: String? = null,
    val validUntil: Long? = null,
    val notifyMode: String? = null,
    val triggerType: String? = null,
    val afterScheduleId: String? = null,
)

/**
 * routine-result/v1（Hub `shared/src/routineResult.ts`）。
 *
 * Hub 已校验并剥离 fenced block；Android 只消费结构化结果。字段全部保持
 * wire 原名，旧 run 的 `result` 为 null。
 */
@Serializable
enum class RoutineResultStatus {
    @SerialName("changed")
    CHANGED,

    @SerialName("unchanged")
    UNCHANGED,

    @SerialName("failed")
    FAILED,
}

@Serializable
enum class RoutineResultTier {
    @SerialName("official")
    OFFICIAL,

    @SerialName("model")
    MODEL,

    @SerialName("media")
    MEDIA,

    @SerialName("unknown")
    UNKNOWN,
}

@Serializable
enum class RoutineResultOutcome {
    @SerialName("hit")
    HIT,

    @SerialName("miss")
    MISS,

    @SerialName("open")
    OPEN,
}

@Serializable
data class RoutineResultReason(
    val title: String = "",
    val detail: String = "",
    val tier: RoutineResultTier = RoutineResultTier.UNKNOWN,
)

@Serializable
data class RoutineResultChange(
    val changed: Boolean = false,
    val from: String? = null,
    val to: String? = null,
    val unit: String? = null,
    val summary: String = "",
)

@Serializable
data class RoutineResultLinks(
    val report: String? = null,
    val board: String? = null,
    val source: String? = null,
)

@Serializable
data class RoutineResult(
    val v: Int = 1,
    val kind: String = "",
    val title: String = "",
    val status: RoutineResultStatus = RoutineResultStatus.UNCHANGED,
    val generatedAt: String = "",
    val conclusion: String = "",
    val change: RoutineResultChange = RoutineResultChange(),
    val reasons: List<RoutineResultReason> = emptyList(),
    val next: List<String> = emptyList(),
    val links: RoutineResultLinks = RoutineResultLinks(),
    val outcome: RoutineResultOutcome? = null,
)

/**
 * 一次例程运行记录（`GET /api/schedules/:id/runs`）。
 *
 * 契约只写了「run 记录」；这里按最自然的形状建模，并保留可选字段：
 * `id / startedAt / finishedAt / status(success|failed|timeout|running) /
 * summary / outputCount / durationMs`。hub 字段微调时只需对齐这一处。
 */
@Serializable
data class ScheduleRun(
    val id: String,
    val scheduleId: String? = null,
    val startedAt: Long,
    val finishedAt: Long? = null,
    val status: String = STATUS_RUNNING,
    val summary: String? = null,
    val outputCount: Int? = null,
    val durationMs: Long? = null,
    /** 这次运行落在哪个会话（Agent 例程）；旧 hub 缺席时为 null。 */
    val sessionId: String? = null,
    /** 链式触发：由哪一次上游运行触发。 */
    val triggeredByRunId: String? = null,
    /** 失败/超时的错误文本；旧 hub 可能为 null。 */
    val error: String? = null,
    /** routine-result/v1；旧数据或失败 run 为 null。 */
    val result: RoutineResult? = null,
) {
    companion object {
        const val STATUS_RUNNING: String = "running"
        const val STATUS_SUCCESS: String = "success"
        const val STATUS_FAILED: String = "failed"
        const val STATUS_TIMEOUT: String = "timeout"
    }
}

/**
 * 只改别名的 PATCH 请求（2026-11-24）：Windows 行也只允许这一个字段。
 * 传空串表示清除别名（hub 侧 alias 为字符串；空值按未设置处理）。
 */
@Serializable
data class ScheduleAliasRequest(
    val alias: String,
)

/** `PATCH /api/schedules/:id {notifyMode}` — 调整提醒方式（schema 40）。 */
@Serializable
data class ScheduleNotifyModeRequest(
    val notifyMode: String,
)

/** `PATCH /api/schedules/:id {ignored}` — 收纳 / 恢复（schema 42）。 */
@Serializable
data class ScheduleIgnoredRequest(
    val ignored: Boolean,
)

/** `POST /api/schedules` / `PATCH /api/schedules/:id` 的响应（hub 返回 `{ schedule }`）。 */
@Serializable
data class ScheduleResponse(
    val schedule: Schedule,
)

/** `GET /api/schedules/:id/runs` — 默认最近在前。 */
@Serializable
data class ScheduleRunsResponse(
    val runs: List<ScheduleRun> = emptyList(),
)
