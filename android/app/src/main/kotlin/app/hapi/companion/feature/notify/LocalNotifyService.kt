package app.hapi.companion.feature.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.hapi.companion.HapiApp
import app.hapi.companion.MainActivity
import app.hapi.companion.R
import app.hapi.companion.di.AppGraph
import app.hapi.companion.di.HubGraph
import app.hapi.companion.feature.files.MediaPrefetchWorker
import app.hapi.companion.feature.schedule.displayTitle
import app.hapi.companion.feature.sessions.SessionListViewModel
import app.hapi.companion.fcm.NotificationSettingsCache
import app.hapi.companion.fcm.PushNotifications
import app.hapi.data.api.HapiApi
import app.hapi.data.push.PushPayload
import app.hapi.data.push.PushSeverity
import app.hapi.data.push.PushType
import app.hapi.protocol.chat.NormalizedAgentContent
import app.hapi.protocol.chat.NormalizedMessage
import app.hapi.protocol.chat.normalizeDecryptedMessage
import app.hapi.protocol.wire.AttachedJob
import app.hapi.protocol.wire.ScheduleRun
import app.hapi.protocol.wire.Schedule
import app.hapi.protocol.wire.SessionSummary
import app.hapi.protocol.wire.SyncEvent
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 本地通知的前台服务（2026-11-23）。
 *
 * 自编译包没有 google-services.json，Firebase 不会初始化，服务端 FCM 推送这条
 * 路永远收不到。这里改用 App 自己的全局 SSE：退到后台时由前台服务保活，
 * 监听当前 hub 的会话列表，在「等审批 / 回合结束 / 长任务结束」时本地发系统通知。
 *
 * 连接复用 [HubGraph]：`globalPipe` 一直在跑，`sessionStore.sessions` 是
 * StateFlow；服务只做「状态边沿」的比较，不新建 SSE 连接。服务存活期间把
 * hub 的 SSE 生命周期强制按前台处理（`setLifecycleForeground(true)`），
 * 否则 SseEngine 在后台会推迟重试，断网后就接不回来。
 *
 * 通知内容走现成的 [PushNotifications.show]：渠道、锁屏隐私、回复预览、
 * Allow/Deny 与 Reply 动作、点击进会话全部复用 FCM 那条链路；这里只负责
 * 构造 [PushPayload]。
 *
 * 任务完成不能只看 summary：hub 的 `attachedJob` 只携带主 **running** 任务，
 * 终态补丁是 `null`；服务在 running→null 时回查 `GET /sessions/:id/jobs`
 * 确认 completed/failed 再发通知（见 [confirmJobTerminal]）。
 *
 * Android 15（targetSdk 36）对 dataSync 前台服务有 24 小时内累计 6 小时的
 * 限制：到点系统回调 [onTimeout]，服务主动停掉；用户下次回到 App 会重新拉起。
 */
class LocalNotifyService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val appGraph: AppGraph get() = (application as HapiApp).appGraph

    private var hubJob: Job? = null
    private var settingsJob: Job? = null

    /** 上一轮会话快照，只在 [hubJob] 的收集协程里读写。 */
    private var lastSessions: Map<String, SessionSummary> = emptyMap()

    /** 日程事件去重（SSE 重连可能重放；一次运行的两条终态事件也共用键）。 */
    private val scheduleDedup by lazy {
        ScheduleNotifyDedup(SharedPrefsDedupStore(this, SCHEDULE_DEDUP_PREFS))
    }

    override fun onCreate() {
        super.onCreate()
        // 第一件事：把前台通知挂上（182 P0）。Android 从 startForegroundService
        // 起只给 5 秒，冷启动时主线程还在初始化 Compose/Graph，排队会吃掉大半；
        // 这里先满足系统，再建渠道/起协程。失败立即自杀，绝不让系统等到 5 秒。
        runCatching { startInForeground() }.onFailure {
            Log.w(TAG, "onCreate startForeground 失败，停止服务", it)
            stopSelf()
            return
        }
        isRunning = true
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // onCreate 已调过一次；这里幂等补一次（系统重启 / onCreate 失败后补刀）。
        runCatching { startInForeground() }.onFailure {
            Log.w(TAG, "onStartCommand startForeground 失败，停止服务", it)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        startCollecting()
        // 被系统杀掉后重启：进程重建时 HapiApp/AppGraph 会自己恢复 hub 与 SSE。
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isRunning = false
        hubJob?.cancel()
        settingsJob?.cancel()
        scope.cancel()
        appGraph.activeHubGraph.value?.setLifecycleForeground(appGraph.foreground)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    /** Android 15 dataSync 时长到点：停服务，下次进 App 再拉起。 */
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    override fun onTimeout(startId: Int) {
        stopSelf()
    }

    // ------------------------------------------------------------- foreground --

    private fun startInForeground() {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_hapi)
            .setContentTitle(getString(R.string.notif_local_service_title))
            .setContentText(getString(R.string.notif_local_service_text))
            .setContentIntent(openAppIntent())
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                SERVICE_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(SERVICE_NOTIFICATION_ID, notification)
        }
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_local_service_channel),
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                description = getString(R.string.notif_local_service_channel_desc)
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            },
        )
    }

    // -------------------------------------------------------------- collectors --

    private fun startCollecting() {
        if (settingsJob?.isActive != true) {
            settingsJob = scope.launch {
                appGraph.notificationPrefs.settings.collect { settings ->
                    // 总开关关掉立即停服务（设置页也会调 stopService，这里兜底）。
                    if (!settings.backgroundNotifications) stopSelf()
                }
            }
        }
        if (hubJob?.isActive == true) return
        hubJob = scope.launch {
            appGraph.activeHubGraph.collectLatest { graph ->
                lastSessions = emptyMap()
                if (graph == null) return@collectLatest
                // 前台服务存活 = 连接必须保持活；否则 SseEngine 在后台把重试推迟，
                // 断网/换网后回不来。退出时在 finally 里还原进程真实前后台状态。
                graph.setLifecycleForeground(true)
                val readyCollector = launch {
                    graph.agentReadyEvents.collect { sessionId ->
                        // 媒体预取独立于通知开关/前台/当前聊天：先投递，再走通知过滤。
                        if (appGraph.chatDisplayPrefs.settings.first().autoDownloadFiles) {
                            MediaPrefetchWorker.enqueue(this@LocalNotifyService, sessionId)
                        }
                        onAgentReady(sessionId, graph)
                    }
                }
                // 日程到点 / 失败 / 早报（2026-11-24）：hub 是唯一的钟。
                val scheduleCollector = launch {
                    graph.scheduleEvents.collect { event -> onScheduleEvent(event, graph) }
                }
                try {
                    graph.sessionStore.sessions.collect { sessions ->
                        onSessions(sessions, graph.session.api)
                    }
                } finally {
                    readyCollector.cancel()
                    scheduleCollector.cancel()
                    graph.setLifecycleForeground(appGraph.foreground)
                }
            }
        }
    }

    private fun onSessions(sessions: List<SessionSummary>, api: HapiApi) {
        val previous = lastSessions
        lastSessions = sessions.associateBy { it.id }
        // 第一次拿到列表只建立基线：进程/服务重启前发生的状态变化不补通知。
        if (previous.isEmpty()) return
        val settings = NotificationSettingsCache.current
        if (!settings.backgroundNotifications) return
        // App 在前台、或正在看这个会话：不入通知栏（与 FCM 的抑制规则一致）。
        if (appGraph.foreground) return
        val openChat = appGraph.openChatSessionId.value

        for (summary in sessions) {
            if (summary.id == openChat) continue
            val old = previous[summary.id] ?: continue

            // 按请求 id 判断有没有「新」请求：同一会话批掉第一条后紧接着来的
            // 第二条审批，计数从 1 变 2，只看 0→>0 的老写法会把这条吞掉。
            newPendingRequestKey(old, summary)?.let { key -> notifyPending(summary, key) }
            // 一轮回复结束不在这里判：`active` 是「CLI 进程还在」，常驻
            // agent 回复完仍是 true、进程退出又可能晚很多；READY 走 CLI 的
            // ready 事件（见 onAgentReady，与 hub 的 FCM 通知同口径）。
            //
            // hub 的 session summary/SSE 只带**主 running 任务**：任务进入
            // completed/failed 时补丁是 `attachedJob: null`，terminal 状态只
            // 存在于 GET /sessions/:id/jobs。所以 running→null（或换了任务）
            // 时回查一次 jobs，按真实终态发通知。
            val oldJob = old.attachedJob
            val newJob = summary.attachedJob
            if (oldJob?.isRunning == true) {
                if (newJob == null ||
                    newJob.key != oldJob.key ||
                    newJob.startedAt != oldJob.startedAt
                ) {
                    confirmJobTerminal(api, summary, oldJob)
                } else if (!newJob.isRunning) {
                    // 防御：如果 hub 以后直接内联终态任务，同样通知。
                    notifyJob(summary, newJob)
                }
            }
        }
    }

    /**
     * 回查任务列表，把「任务从 summary 消失」翻译成完成/失败通知。
     *
     * 删任务（`hapi job clear`）和并/迁移也会让 summary 变 null，只有
     * jobs 里能查到同一个 key+startedAt 且状态是 completed/failed 才发，
     * 查不到就不打扰。
     */
    private fun confirmJobTerminal(api: HapiApi, summary: SessionSummary, ended: AttachedJob) {
        scope.launch {
            val job = runCatching { api.getSessionJobs(summary.id).jobs }
                .getOrNull()
                ?.firstOrNull { it.key == ended.key && it.startedAt == ended.startedAt }
                ?: return@launch
            if (job.status != JOB_COMPLETED && job.status != JOB_FAILED) return@launch
            // 回查期间用户可能已回到 App / 打开该会话 / 关掉总开关。
            if (appGraph.foreground) return@launch
            if (appGraph.openChatSessionId.value == summary.id) return@launch
            if (!NotificationSettingsCache.current.backgroundNotifications) return@launch
            notifyJob(summary, job)
        }
    }

    /**
     * CLI 的一轮回复结束（ready 事件）。比 `active → false` 准：常驻 agent
     * 进程回复完仍 active=true，只有进程退出才变 false。
     *
     * 正文优先用**最新一条 agent 回复**的预览：ready 事件到达时回复已经落库，
     * 回查最新一页消息即可。关掉「回复预览」不抓正文；抓取有超时，失败退回
     * 会话 summary 的文本，再不行用通用文案——网络慢不能把通知一起拖没。
     */
    private fun onAgentReady(sessionId: String, graph: HubGraph) {
        if (!NotificationSettingsCache.current.backgroundNotifications) return
        if (appGraph.foreground) return
        if (appGraph.openChatSessionId.value == sessionId) return
        val summary = graph.sessionStore.sessions.value.firstOrNull { it.id == sessionId } ?: return
        if (!NotificationSettingsCache.current.replyPreview) {
            notifyReady(summary, getString(R.string.notif_hidden_ready))
            return
        }
        scope.launch {
            val reply = fetchLatestReplyPreview(graph.session.api, sessionId)
            // 抓取期间用户可能已回到 App / 打开该会话 / 关掉总开关 / 关掉预览。
            if (appGraph.foreground) return@launch
            if (appGraph.openChatSessionId.value == sessionId) return@launch
            if (!NotificationSettingsCache.current.backgroundNotifications) return@launch
            val body = if (NotificationSettingsCache.current.replyPreview) {
                reply
                    ?: summary.metadata?.summary?.text?.trim()?.takeIf { it.isNotEmpty() }?.let(::truncate)
                    ?: getString(R.string.notif_hidden_ready)
            } else {
                getString(R.string.notif_hidden_ready)
            }
            notifyReady(summary, body)
        }
    }

    // --------------------------------------------------------------- payloads --

    /**
     * 日程事件（2026-11-24，2026-11-25 分类定稿）：到点/完成、失败、每日汇总。
     *
     * 三类各走各的渠道、各受各的 App 开关控制（[ScheduleNotifyPolicy]）：
     *  - 到点 / 完成 → `schedule_reminders`
     *  - 失败 / 超时 → `schedule_failures`（一次失败只发这一条，不补完成）
     *  - 每日汇总 → `schedule_digest`
     *
     * 到点事件超过 [Schedule.MISSED_GRACE_MS] 才送到（断网、服务刚起）就
     * 不再补发通知，页面自己标「已错过」；同一次运行/同一个 dueAt 只提醒
     * 一次（SSE 重连可能重放）。
     */
    private fun onScheduleEvent(event: SyncEvent, graph: HubGraph) {
        val settings = NotificationSettingsCache.current
        if (!settings.backgroundNotifications) return
        if (appGraph.foreground) return
        val now = System.currentTimeMillis()
        when (event) {
            is SyncEvent.ScheduleDue -> {
                if (event.dueAt < now - Schedule.MISSED_GRACE_MS) return
                val mode = graph.scheduleStore.schedules.value
                    .firstOrNull { it.id == event.id }
                    ?.notifyModeOrDefault()
                    ?: Schedule.NOTIFY_ALWAYS
                if (!shouldShowForMode(mode, failed = false)) return
                val channelId = ScheduleNotifyPolicy.channel(ScheduleAlertKind.DUE, settings)
                    ?: return
                val key = ScheduleNotifyPolicy.dueKey(event.id)
                if (!scheduleDedup.shouldNotify(key, event.dueAt)) return
                PushNotifications.showSchedule(
                    context = this,
                    tag = "schedule-due-${event.id}",
                    channelId = channelId,
                    title = getString(R.string.notif_schedule_due_title),
                    text = getString(
                        R.string.notif_schedule_due_body,
                        event.title,
                        formatDueTime(event.dueAt),
                    ),
                    severity = PushSeverity.INFO,
                    settings = settings,
                )
            }

            is SyncEvent.ScheduleFailed -> {
                val mode = graph.scheduleStore.schedules.value
                    .firstOrNull { it.id == event.id }
                    ?.notifyModeOrDefault()
                    ?: Schedule.NOTIFY_FAILURE
                if (!shouldShowForMode(mode, failed = true)) return
                val channelId = ScheduleNotifyPolicy.channel(ScheduleAlertKind.FAILED, settings)
                    ?: return
                val stamp = event.finishedAt ?: now
                val key = ScheduleNotifyPolicy.terminalKey(event.id)
                if (!scheduleDedup.shouldNotify(key, stamp, ScheduleNotifyDedup.TERMINAL_WINDOW_MS)) {
                    return
                }
                val result = event.result?.let { String.format(Locale.ROOT, "0x%X", it) } ?: "—"
                PushNotifications.showSchedule(
                    context = this,
                    tag = "schedule-failed-${event.id}",
                    channelId = channelId,
                    title = getString(R.string.notif_schedule_failed_title),
                    text = getString(R.string.notif_schedule_failed_body, event.title, result),
                    severity = PushSeverity.ERROR,
                    settings = settings,
                    scheduleId = event.id,
                    diagnoseScheduleId = event.id,
                )
            }

            is SyncEvent.ScheduleDigest -> {
                val channelId = ScheduleNotifyPolicy.channel(ScheduleAlertKind.DIGEST, settings)
                    ?: return
                val day = event.date ?: LocalDate.now().toString()
                if (!scheduleDedup.markOnce(ScheduleNotifyPolicy.digestKey(day))) return
                val nextTitle = event.nextTitle
                val nextAt = event.nextAt
                val hasCounts = event.silentCount + event.failedCount + event.needsActionCount > 0
                val text = when {
                    hasCounts && nextTitle != null && nextAt != null -> getString(
                        R.string.notif_schedule_digest_body_counts,
                        event.count,
                        event.silentCount,
                        event.failedCount,
                        event.needsActionCount,
                        nextTitle,
                        formatDueTime(nextAt),
                    )
                    hasCounts -> getString(
                        R.string.notif_schedule_digest_body_counts_plain,
                        event.count,
                        event.silentCount,
                        event.failedCount,
                        event.needsActionCount,
                    )
                    nextTitle != null && nextAt != null -> getString(
                        R.string.notif_schedule_digest_body,
                        event.count,
                        nextTitle,
                        formatDueTime(nextAt),
                    )
                    else -> getString(R.string.notif_schedule_digest_body_plain, event.count)
                }
                PushNotifications.showSchedule(
                    context = this,
                    tag = "schedule-digest",
                    channelId = channelId,
                    title = getString(R.string.notif_schedule_digest_title),
                    text = text,
                    severity = PushSeverity.INFO,
                    settings = settings,
                )
            }

            is SyncEvent.ScheduleRunFinished -> {
                val scheduleId = event.scheduleKey ?: return
                // status 缺失时宁可不发，也不能默认成「完成」——失败后补一条
                // 成功通知比少发一条更糟。
                val finishedStatus = event.status ?: return
                val schedule = graph.scheduleStore.schedules.value.firstOrNull { it.id == scheduleId }
                // schema 40：提醒方式四档（silent/digest 不弹，failure 只弹失败）。
                val mode = schedule?.notifyModeOrDefault() ?: Schedule.NOTIFY_ALWAYS
                val failed = finishedStatus == ScheduleRun.STATUS_FAILED ||
                    finishedStatus == ScheduleRun.STATUS_TIMEOUT
                if (!shouldShowForMode(mode, failed)) return
                // 纯提醒的成功事件不再补「完成」：到点通知已经提醒过。
                if (!ScheduleNotifyPolicy.shouldNotifyCompletion(schedule?.runMode, failed)) return
                val channelId = ScheduleNotifyPolicy.channel(
                    if (failed) ScheduleAlertKind.FAILED else ScheduleAlertKind.COMPLETED,
                    settings,
                ) ?: return
                val stamp = event.finishedAt ?: now
                val key = ScheduleNotifyPolicy.terminalKey(scheduleId)
                if (!scheduleDedup.shouldNotify(key, stamp, ScheduleNotifyDedup.TERMINAL_WINDOW_MS)) {
                    return
                }
                val status = finishedStatus
                val success = status == ScheduleRun.STATUS_SUCCESS
                val timeout = status == ScheduleRun.STATUS_TIMEOUT
                val statusLabel = when {
                    success -> getString(R.string.schedule_status_success)
                    timeout -> getString(R.string.schedule_run_status_timeout)
                    else -> getString(R.string.schedule_status_failed)
                }
                val detail = event.summary
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let(::truncateReply)
                // 没有细节时别再拼一遍状态：以前会显示「失败：失败」。
                val text = if (detail != null) {
                    getString(R.string.notif_schedule_run_body, statusLabel, detail)
                } else {
                    statusLabel
                }
                PushNotifications.showSchedule(
                    context = this,
                    tag = "schedule-run-$scheduleId",
                    channelId = channelId,
                    title = schedule?.displayTitle()
                        ?: event.title
                        ?: getString(R.string.home_schedule),
                    text = text,
                    severity = when {
                        success -> PushSeverity.SUCCESS
                        timeout -> PushSeverity.WARNING
                        else -> PushSeverity.ERROR
                    },
                    settings = settings,
                    scheduleId = scheduleId,
                    // Agent 例程：动作里给「打开会话」，直接回到执行会话。
                    openSessionId = schedule
                        ?.takeIf { it.isAgentRoutine }
                        ?.targetSessionId,
                    // 失败/超时：通知上给「诊断」，点开详情即弹会话选择器。
                    diagnoseScheduleId = scheduleId.takeIf { !success },
                )
            }

            else -> Unit
        }
    }

    /** 提醒方式过滤：silent/digest 不弹；failure 只弹失败/超时；always 全弹。 */
    private fun shouldShowForMode(mode: String, failed: Boolean): Boolean = when (mode) {
        Schedule.NOTIFY_SILENT, Schedule.NOTIFY_DIGEST -> false
        Schedule.NOTIFY_FAILURE -> failed
        else -> true
    }

    private fun formatDueTime(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("HH:mm"))

    /**
     * 新旧两份 summary 相比，返回**这一批新出现**的待处理请求键。
     *
     * 优先按请求 id 比：summary 最多带 5 条，同会话连续两次审批都能分辨出来。
     * 超过 5 条被截断时退回计数比较，键带上当前总数，保证同一批只提醒一次。
     */
    private fun newPendingRequestKey(old: SessionSummary, new: SessionSummary): String? {
        if (new.pendingRequestsCount <= 0) return null
        val seen = old.pendingRequests.mapTo(HashSet()) { it.id }
        new.pendingRequests.firstOrNull { it.id !in seen }?.let { return it.id }
        return if (new.pendingRequestsCount > old.pendingRequestsCount) {
            "count:${new.pendingRequestsCount}"
        } else {
            null
        }
    }

    private fun notifyPending(summary: SessionSummary, requestKey: String) {
        val request = summary.pendingRequests.firstOrNull { it.id == requestKey }
        val permission = request?.kind == KIND_PERMISSION ||
            (request == null && summary.pendingRequestKinds.contains(KIND_PERMISSION))
        val type = if (permission) PushType.PERMISSION_REQUEST else PushType.INPUT_REQUEST
        val tool = request?.tool ?: summary.pendingRequests.firstOrNull()?.tool
        val body = if (permission) {
            if (tool != null) getString(R.string.notif_local_permission_tool, tool)
            else getString(R.string.notif_hidden_permission)
        } else {
            getString(R.string.notif_hidden_input)
        }
        notify(
            type = type,
            summary = summary,
            body = body,
            requestId = if (permission) (request?.id ?: summary.pendingRequests.firstOrNull()?.id) else null,
            severity = if (permission) PushSeverity.WARNING else PushSeverity.INFO,
            // 去重键按请求，不按会话：同会话的下一条审批不该被上一条的 60 秒窗口吃掉。
            dedupKey = "pending:${summary.id}:$requestKey",
        )
    }

    private fun notifyReady(summary: SessionSummary, body: String) {
        notify(PushType.READY, summary, body, requestId = null, severity = PushSeverity.SUCCESS)
    }

    private fun notifyJob(summary: SessionSummary, job: AttachedJob) {
        val done = job.status == JOB_COMPLETED
        val body = getString(
            if (done) R.string.notif_local_task_done else R.string.notif_local_task_failed,
            job.label,
        )
        notify(
            PushType.TASK_NOTIFICATION,
            summary,
            body,
            requestId = null,
            severity = if (done) PushSeverity.SUCCESS else PushSeverity.ERROR,
        )
    }

    private fun notify(
        type: PushType,
        summary: SessionSummary,
        body: String,
        requestId: String?,
        severity: PushSeverity,
        dedupKey: String = "${type.wire}:${summary.id}",
    ) {
        if (!NotifyDedup.shouldNotify(this, dedupKey)) return
        val name = SessionListViewModel.sessionTitle(summary)
        val payload = PushPayload(
            type = type,
            rawType = type.wire,
            sessionId = summary.id,
            sessionName = name,
            url = "/sessions/${summary.id}",
            title = name,
            body = body,
            requestId = requestId,
            severity = severity,
            contractVersion = PushPayload.CONTRACT_VERSION,
            notifySummary = null,
        )
        PushNotifications.show(this, payload, NotificationSettingsCache.current)
    }

    private fun truncate(text: String): String =
        if (text.length <= MAX_PREVIEW_CHARS) text
        else text.take(MAX_PREVIEW_CHARS).trimEnd() + "…"

    /**
     * 最新一页消息里从后往前找主 agent 的文本块，拼成一条预览。
     *
     * 服务端 latest 页按时间升序返回（旧→新），所以反向找第一条合格的
     * agent 消息；ready 事件本身是 Event，会被 [normalizeDecryptedMessage]
     * 归一化掉。超过 [REPLY_PREVIEW_TIMEOUT_MS] 或请求失败返回 null，由调用
     * 方回退，绝不让通知等网络。
     */
    private suspend fun fetchLatestReplyPreview(api: HapiApi, sessionId: String): String? =
        withTimeoutOrNull(REPLY_PREVIEW_TIMEOUT_MS) {
            val page = api.getMessages(sessionId, limit = REPLY_PREVIEW_PAGE_SIZE)
            page.messages.asReversed().firstNotNullOfOrNull { message ->
                val normalized = normalizeDecryptedMessage(message) as? NormalizedMessage.Agent
                    ?: return@firstNotNullOfOrNull null
                if (normalized.isSidechain) return@firstNotNullOfOrNull null
                val text = normalized.content
                    .filterIsInstance<NormalizedAgentContent.Text>()
                    .joinToString("\n") { it.text }
                    .trim()
                if (text.isEmpty()) null else truncateReply(stripMarkdown(plainPreviewText(text)))
            }
        }

    /** 去掉代码围栏、行内代码、链接、标题/引用记号，压实空白（代码内容保留）。 */
    private fun stripMarkdown(text: String): String {
        var s = text
        s = s.replace(Regex("```[^\\n]*\\n?"), "")
        s = s.replace(Regex("`([^`]*)`"), "$1")
        s = s.replace(Regex("!\\[([^\\]]*)]\\([^)]*\\)"), "$1")
        s = s.replace(Regex("\\[([^\\]]*)]\\([^)]*\\)"), "$1")
        s = s.replace(Regex("(?m)^\\s{0,3}#{1,6}\\s+"), "")
        s = s.replace(Regex("(?m)^\\s*>\\s?"), "")
        s = s.replace(Regex("\\*\\*|__"), "")
        s = s.replace(Regex("\\s+"), " ")
        return s.trim()
    }

    private fun truncateReply(text: String): String =
        if (text.length <= REPLY_PREVIEW_MAX_CHARS) text
        else text.take(REPLY_PREVIEW_MAX_CHARS).trimEnd() + "…"

    /** 同一个键 60 秒内只提醒一次；内存 + SharedPreferences 双份。 */
    private object NotifyDedup {
        private const val PREFS = "hapi_local_notify_dedup"
        private const val WINDOW_MS = 60_000L
        private val memory = ConcurrentHashMap<String, Long>()

        fun shouldNotify(context: Context, key: String): Boolean {
            val now = System.currentTimeMillis()
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val last = memory[key] ?: prefs.getLong(key, 0L)
            if (now - last < WINDOW_MS) return false
            memory[key] = now
            prefs.edit().putLong(key, now).apply()
            return true
        }
    }

    companion object {
        private const val TAG = "LocalNotifyService"

        /**
         * 服务是否活着（同进程静态标记，进程被杀会随之清零）。
         * MainActivity 用它核对 onPause 的启动请求是否真的生效。
         */
        @Volatile
        var isRunning: Boolean = false
            private set

        /** 渠道 ID 也由 [app.hapi.companion.fcm.NotificationChannels] 预建，冷启动前就存在。 */
        const val CHANNEL_ID = "local_background_listener"
        private const val SERVICE_NOTIFICATION_ID = 0x4151 // 'HQ' — distinct from PushNotifications' id
        private const val MAX_PREVIEW_CHARS = 180
        // 回复预览：120–160 字区间取中，4–6 秒超时区间取中。超时/失败回退。
        private const val REPLY_PREVIEW_MAX_CHARS = 140
        private const val REPLY_PREVIEW_PAGE_SIZE = 20
        private const val REPLY_PREVIEW_TIMEOUT_MS = 5_000L
        private const val KIND_PERMISSION = "permission"
        private const val JOB_COMPLETED = "completed"
        private const val JOB_FAILED = "failed"
        private const val SCHEDULE_DEDUP_PREFS = "hapi_schedule_notify_dedup"
    }
}
