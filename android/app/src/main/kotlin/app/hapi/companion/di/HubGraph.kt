package app.hapi.companion.di

import android.content.Context
import app.hapi.companion.feature.chat.composer.ChatDrafts
import app.hapi.data.HubSession
import app.hapi.data.auth.AuthEvents
import app.hapi.data.auth.CredentialStore
import app.hapi.data.sse.GlobalSsePipe
import app.hapi.data.sse.AndroidNetworkMonitor
import app.hapi.data.sse.OkHttpSseTransport
import app.hapi.data.sse.SseEngine
import app.hapi.data.sse.SseSubscriptionKey
import app.hapi.data.sse.SseTokenProvider
import app.hapi.data.sse.SyncEventRouter
import app.hapi.data.sse.SyncTargets
import app.hapi.data.sse.VisibilityReporter
import app.hapi.data.store.LastSeenStore
import app.hapi.data.store.MachineStore
import app.hapi.data.store.MessageWindowStores
import app.hapi.data.store.ScheduleStore
import app.hapi.data.store.ScratchlistStore
import app.hapi.data.store.SessionStore
import app.hapi.data.store.StoreSyncTargets
import app.hapi.data.store.WindowSnapshots
import app.hapi.companion.feature.files.DownloadedMediaStore
import app.hapi.protocol.wire.SyncEvent
import app.hapi.protocol.wire.isAgentReadyEvent
import coil.ImageLoader
import java.io.Closeable
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Everything scoped to the **active** hub. [AppGraph] creates one per
 * active-hub change (observing `HubRegistry.state`) and [close]s the previous
 * one — nothing here survives a hub switch.
 *
 * Wiring: [HubSession] (REST + silent re-auth, from `:core:data`) → its
 * `ensureFreshToken` adapts to the [SseEngine]'s token provider (SSE
 * authenticates only at connect time) → [SyncEventRouter] fans engine events
 * out to [StoreSyncTargets], which feeds the per-hub stores below. Screens
 * own the actual SSE subscriptions (session list = global pipe, open chat =
 * its session pipe), all against this one engine.
 */
class HubGraph(
    hubUrl: String,
    credentialStore: CredentialStore,
    authEvents: AuthEvents,
    /** Application context: Coil loader + cache/files roots derive from it. */
    context: Context,
    /**
     * Canonical route-group key for **local data** (2026-12-10). Multiple
     * origins of the same hub share one key so switching routes keeps
     * snapshots, drafts and downloads; defaults to the origin itself.
     */
    private val storageKey: String = hubUrl,
    /** 传输登记（2026-12-10）：跨线路共享，自动选线据此避让下载/上传。 */
    val transfers: TransferRegistry = TransferRegistry(),
    /**
     * 本地副本库（2026-12-10）：由 [AppGraph] 按线路组托管。换线路会重建
     * 本类，但传进来的库还是同一份，在飞的下载不中断。null = 自建（测试/预览）。
     */
    downloadedMedia: DownloadedMediaStore? = null,
    sharedFiles: app.hapi.companion.feature.files.SharedFileStore? = null,
) : Closeable {

    /** Child of nothing on purpose: cancelled explicitly in [close]. */
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val session: HubSession = HubSession(
        hubUrl = hubUrl,
        credentialStore = credentialStore,
        authEvents = authEvents,
        imageCacheDir = File(File(context.cacheDir, "hub-images"), dirNameFor(storageKey)),
    )

    /** Normalized origin (via [HubSession]'s own normalization). */
    val hubUrl: String get() = session.hubUrl

    /**
     * Key for **local** per-hub data (snapshots, drafts, order prefs). All
     * routes of the same hub share it; never use [hubUrl] for persistence.
     */
    val dataKey: String get() = storageKey

    val sseEngine: SseEngine = SseEngine(
        baseUrl = session.hubUrl,
        transport = OkHttpSseTransport(),
        tokenProvider = SessionTokenProvider(session, credentialStore),
        scope = scope,
    )

    private val networkMonitor = AndroidNetworkMonitor(context, sseEngine::networkChanged)

    /** Per-hub snapshot root (filesDir — survives cache pressure). */
    private val snapshotDir: File = File(File(context.filesDir, "hubs"), dirNameFor(storageKey))

    /**
     * 会话里 agent 发来的媒体的**本地副本**（filesDir，不随缓存被清掉）。
     * 默认自动下载，电脑断联之后历史里的文件照样能打开。
     */
    val downloadedMedia: DownloadedMediaStore = downloadedMedia ?: DownloadedMediaStore(
        File(File(context.filesDir, "downloaded-media"), dirNameFor(storageKey)),
        transfers = transfers,
    )

    private val ownsDownloadedMedia = downloadedMedia == null

    /**
     * 共享文件卡（hapi-block `file`）的本地副本库。和媒体库同规则：自动下载、
     * 离线可开、按线路组共享；由 AppGraph 托管时换线路不中断。
     */
    val sharedFiles: app.hapi.companion.feature.files.SharedFileStore =
        sharedFiles ?: app.hapi.companion.feature.files.SharedFileStore(
            File(File(context.filesDir, "shared-files"), dirNameFor(storageKey)),
            transfers = transfers,
        )

    private val ownsSharedFiles = sharedFiles == null

    /**
     * 清理：本地副本 + Coil 的磁盘/内存缓存。前者是我们主动存的，
     * 后者是浏览时留下的缩略图与原图，都算手机空间。
     * 2026-12-10：共享文件卡的本地副本一起清。
     */
    suspend fun clearMediaCaches(): Int {
        val deleted = downloadedMedia.clearAll() + sharedFiles.clearAll()
        withContext(Dispatchers.IO) {
            runCatching { imageLoader.diskCache?.clear() }
            runCatching { imageLoader.memoryCache?.clear() }
        }
        return deleted
    }

    val sessionStore: SessionStore = SessionStore(session.api, scope, snapshotDir)

    /**
     * Per-session scratchlist cache (B-M4d), refetched when a session patch
     * carries the `scratchlistUpdatedAt` trigger.
     */
    val scratchlistStore: ScratchlistStore = ScratchlistStore(
        api = session.api,
        scope = scope,
        invalidations = sessionStore.scratchlistInvalidations,
    )

    val machineStore: MachineStore = MachineStore(session.api, scope, snapshotDir)

    /** 每日日程缓存（2026-11-24）：Windows 镜像 + 手填提醒，快照按 hub 存。 */
    val scheduleStore: ScheduleStore = ScheduleStore(session.api, scope, snapshotDir)

    val lastSeenStore: LastSeenStore = LastSeenStore(scope, snapshotDir)

    /** 热进会话的轻量 UI 快照缓存（容量 4），跳过返回后重进的异步开窗与解析等待。 */
    internal val chatSnapshotCache: app.hapi.companion.feature.chat.ChatUiSnapshotCache =
        app.hapi.companion.feature.chat.ChatUiSnapshotCache(maxEntries = 4)

    /** spawn_peer Parent 头的本机缓存；列表建树的服务端字段缺席时用它兜底。 */
    val parentStampStore: app.hapi.data.store.ParentStampStore =
        app.hapi.data.store.ParentStampStore(context)

    /** 每个会话的「聊天记录」本地索引（小文件，打开面板时先读它）。 */
    val chatHistoryIndex: app.hapi.companion.feature.chat.ChatHistoryIndexStore =
        app.hapi.companion.feature.chat.ChatHistoryIndexStore(File(snapshotDir, "chat-history"))

    val messageWindows: MessageWindowStores = MessageWindowStores(
        api = session.api,
        scope = scope,
        snapshots = WindowSnapshots(File(snapshotDir, "windows")),
        // 翻历史时窗口最多留多少条（2026-10-13 曹大人报「上滑闪动」后调大）。
        //
        // 病根：加载更早的消息是**滑动窗口**——加 200 条就挤掉最新 200 条，而读者刚往上
        // 滑一点，他正看的那批正好在被挤掉的那一端，于是每次加载眼前内容整个换人。
        // 上限越大，读者能连续翻的页数越多、越不容易被挤到。
        //
        // 定这个数的依据（实测量过，不是拍脑袋）：本机最大的窗口快照
        // **2.43MB / 800 条**（约 3KB 一条），内存里约是 JSON 的 2–3 倍 → 800 条约 6MB，
        // 2000 条约 15MB。一个会话一份，离开就释放，这个量级手机扛得住。
        // 2000 = 10 页（PAGE_SIZE 200）的余量，读者连翻十页都不会碰到挤人。
        //
        // 2026-10-23 提到 6000：曹大人一句「为什么要裁剪，手机装不下吗」问到点子上。
        // 文本不是负担——6000 条约 18MB JSON、内存最坏 50MB 上下，现代手机扛得住；
        // 400/2000 那套是网页端为省内存定的，在手机上属于过度保守。
        // 快照仍然只写最近 1200 条（`PERSIST_MESSAGE_CAP`），磁盘不会被撑爆。
        historyRetentionLimit = 6_000,
    )

    private val mutableToasts = MutableSharedFlow<SyncEvent.Toast>(extraBufferCapacity = 16)

    /** Hub-pushed in-app banners (never replayed); UI consumption lands in M4/M5. */
    val toasts: SharedFlow<SyncEvent.Toast> = mutableToasts.asSharedFlow()

    private val mutableAgentReady = MutableSharedFlow<String>(extraBufferCapacity = 32)

    /**
     * CLI 「一轮回复结束」事件的 sessionId（2026-11-23）。
     *
     * hub 的 `active` 只表示 CLI 进程还在，常驻 agent 回复完仍是 true；
     * 本地通知的 READY 必须听这条 ready 事件（`isAgentReadyEvent`）。
     */
    val agentReadyEvents: SharedFlow<String> = mutableAgentReady.asSharedFlow()

    private val mutableScheduleEvents = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 16)

    /**
     * 日程的到点 / 失败 / 早报事件（2026-11-24）：本地通知服务消费。
     * 只从 global 管道转发，避免与会话管道的重复事件。
     */
    val scheduleEvents: SharedFlow<SyncEvent> = mutableScheduleEvents.asSharedFlow()

    /** `POST /api/visibility` reporting, fed subscription ids by the handshake hook. */
    val visibilityReporter: VisibilityReporter =
        VisibilityReporter(session.api::setVisibility, scope)

    val syncTargets: SyncTargets = StoreSyncTargets(
        sessions = sessionStore,
        machines = machineStore,
        scope = scope,
        messageWindows = messageWindows,
        onToastEvent = { mutableToasts.tryEmit(it) },
        onMessageReceivedEvent = { event ->
            if (isAgentReadyEvent(event.message.content)) mutableAgentReady.tryEmit(event.sessionId)
        },
        onScheduleEventTap = { scope, event ->
            scheduleStore.applyScheduleEvent(event)
            if (scope is SseSubscriptionKey.Global) {
                when (event) {
                    is SyncEvent.ScheduleDue,
                    is SyncEvent.ScheduleFailed,
                    is SyncEvent.ScheduleDigest,
                    is SyncEvent.ScheduleRunFinished,
                    is SyncEvent.ScheduleCommandUpdated,
                    -> mutableScheduleEvents.tryEmit(event)

                    else -> Unit
                }
            }
        },
        onHandshakeEvent = visibilityReporter::onHandshake,
    )

    val syncEventRouter: SyncEventRouter = SyncEventRouter(syncTargets)

    /**
     * Hub-lifetime owner of the global SSE subscription (dual-subscription
     * model): queued/consumed bookkeeping and list badges stay fresh no
     * matter which screen is open. Torn down with [scope] on [close].
     */
    val globalPipe: GlobalSsePipe = GlobalSsePipe(sseEngine, syncTargets, scope).also { it.start() }

    /**
     * Process foreground/background: defer/release SSE retries and report
     * visibility to the hub (push suppression). Driven by `AppGraph` from
     * `ProcessLifecycleOwner`.
     */
    fun setLifecycleForeground(foreground: Boolean) {
        sseEngine.setLifecycleForeground(foreground)
        visibilityReporter.setForeground(foreground)
    }

    /**
     * Loads `/api/sessions/:id/generated-images/:imageId` (and any other hub
     * URL) through the authed image client: JWT interceptor + silent 401
     * re-auth + the per-hub 256 MB disk cache (images are immutable + ETagged).
     */
    val imageLoader: ImageLoader = ImageLoader.Builder(context)
        .okHttpClient(session.imageClient)
        .build()

    /**
     * Markdown 正文里内联图片的加载器——**不带 hub JWT**。
     *
     * `session.imageClient` 的 `AuthInterceptor` 会给**每个**请求加
     * `Authorization`；正文里的 `![](https://…)` 指向第三方站点，复用同一个
     * loader 等于把 hub 令牌发给对方。这里用裸 OkHttp：外部图片按普通公开请求
     * 加载，hub 自己的图片 URL 在正文里很少见，加载失败会回退成 alt 链接。
     */
    val markdownImageLoader: ImageLoader = ImageLoader.Builder(context)
        .okHttpClient(OkHttpClient.Builder().build())
        // 不落磁盘：默认的 Coil 磁盘缓存目录和 [imageLoader] 是同一个，
        // 第二个实例会和它抢同一个 OkHttp cache 目录；第三方图片也不该留盘。
        .diskCachePolicy(coil.request.CachePolicy.DISABLED)
        // A6 诊断（临时）：debug 构建把 Coil 管线打到 logcat。
        .apply {
            if (app.hapi.companion.BuildConfig.DEBUG) {
                logger(coil.util.DebugLogger())
            }
        }
        .build()

    /** Absolute URL of a generated image, for [imageLoader]. */
    fun generatedImageUrl(sessionId: String, imageId: String): String =
        "${session.hubUrl}/api/sessions/$sessionId/generated-images/$imageId"

    /**
     * 流式播放生成媒体（视频）用的鉴权请求头：VideoView 走不了 OkHttp 的
     * 拦截器，只能显式带 token（2026-10-10，agent 发文件功能）。
     */
    suspend fun mediaStreamHeaders(): Map<String, String> =
        session.ensureFreshToken()?.let { mapOf("Authorization" to "Bearer $it") }.orEmpty()

    /**
     * 生成媒体的字节数：`Range: bytes=0-0` 的小请求拿 Content-Range 总量
     * （hub 不支持 Range 时退到 Content-Length）。失败返回 null，卡片就不显示大小。
     */
    suspend fun fetchGeneratedMediaSize(sessionId: String, imageId: String): Long? =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(generatedImageUrl(sessionId, imageId))
                .header("Range", "bytes=0-0")
                .build()
            runCatching {
                session.imageClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val total = response.header("Content-Range")
                        ?.substringAfterLast('/')
                        ?.toLongOrNull()
                    total ?: response.body?.contentLength()?.takeIf { it >= 0 }
                }
            }.getOrNull()
        }

    /**
     * 下载生成媒体的**原始字节**（不走 Coil 解码，PDF/表格/压缩包都行）。
     * 工具侧封顶 25MB，这里留到 26MB；失败/超限返回 null。
     */
    suspend fun fetchGeneratedMedia(
        sessionId: String,
        imageId: String,
        /** 边下边报进度（已下载字节, 总字节；总字节为 0 表示服务端没给长度）。 */
        onProgress: ((Long, Long) -> Unit)? = null,
    ): ByteArray? =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(generatedImageUrl(sessionId, imageId)).build()
            runCatching {
                session.imageClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val body = response.body ?: return@use null
                    val total = body.contentLength().takeIf { it >= 0 } ?: 0L
                    if (total > MAX_MEDIA_BYTES) return@use null
                    if (onProgress == null) return@use body.bytes()
                    // 几十 MB 的包下载要几十秒：把进度报出去，界面上才看得出「在走」。
                    val sink = java.io.ByteArrayOutputStream(
                        total.takeIf { it in 1..Int.MAX_VALUE }?.toInt() ?: (64 * 1024),
                    )
                    val buffer = ByteArray(64 * 1024)
                    var read = 0L
                    body.byteStream().use { input ->
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            read += n
                            if (read > MAX_MEDIA_BYTES) return@use null
                            sink.write(buffer, 0, n)
                            onProgress(read, total)
                        }
                    }
                    sink.toByteArray()
                }
            }.getOrNull()
        }


    /**
     * 流式把生成媒体写进 [sink]（2026-11-24）：视频/音频另存与分享用。
     * 走 [session.imageClient]（带鉴权），边读边写，几十 MB 不整段进内存；
     * 协程取消时在 64KB 块之间中断。
     */
    suspend fun streamGeneratedMediaTo(
        sessionId: String,
        imageId: String,
        sink: java.io.OutputStream,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): Boolean = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(generatedImageUrl(sessionId, imageId)).build()
        try {
            session.imageClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use false
                val body = response.body ?: return@use false
                val total = body.contentLength().takeIf { it >= 0 } ?: 0L
                val buffer = ByteArray(64 * 1024)
                var read = 0L
                body.byteStream().use { input ->
                    while (true) {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        read += n
                        sink.write(buffer, 0, n)
                        onProgress(read, total)
                    }
                }
                true
            }
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            false
        }
    }

    /** Absolute URL of a scratchlist attachment's raw bytes, for [imageLoader]. */
    fun scratchlistAttachmentUrl(sessionId: String, attachmentId: String): String =
        "${session.hubUrl}/api/sessions/$sessionId/scratchlist/attachments/$attachmentId"

    /** Per-session composer drafts, keyed under this hub's route group. */
    val chatDrafts: ChatDrafts = DataStoreChatDrafts(context.chatDraftsDataStore, hubKey = storageKey)

    /** `$` 补全的最近使用：按 hub（线路组）隔离，个人 Hub 用固定 namespace。 */
    val recentSkills: app.hapi.companion.feature.chat.composer.RecentSkills =
        app.hapi.companion.feature.chat.composer.DataStoreRecentSkills(
            dataStore = context.chatDraftsDataStore,
            hubUrl = storageKey,
            namespace = kotlinx.coroutines.flow.flowOf("default"),
        )

    /** 「例程管家」固定会话 id（按 hub 线路组，DataStore）。 */
    val scheduleButler: ScheduleButlerStore =
        ScheduleButlerStore(context.scheduleButlerDataStore, hubKey = storageKey, scope = scope)

    /** 日程页范围筛选偏好（在使用/全部/需处理）。 */
    val scheduleListPrefs: ScheduleListPrefs =
        ScheduleListPrefs(context.scheduleListPrefsDataStore, hubKey = storageKey, scope = scope)

    override fun close() {
        networkMonitor.close()
        // 托管给 AppGraph 的库不属于本图：换线路时它们还要接着跑在飞的下载。
        if (ownsDownloadedMedia) downloadedMedia.close()
        if (ownsSharedFiles) sharedFiles.close()
        scope.cancel()
        imageLoader.shutdown()
        markdownImageLoader.shutdown()
        session.close()
    }

    internal companion object {
        const val MAX_MEDIA_BYTES = 26L * 1024 * 1024
        /**
         * Filesystem-safe per-hub directory name. Distinct hubs must map to
         * distinct directories (OkHttp caches require exclusive dirs);
         * origins differing only in `[^A-Za-z0-9._-]` characters cannot
         * collide because those are exactly `://` and `:`.
         */
        fun dirNameFor(hubUrl: String): String =
            hubUrl.replace(Regex("[^A-Za-z0-9._-]"), "_")
    }
}

/**
 * Adapts [HubSession.ensureFreshToken] to the engine's [SseTokenProvider].
 *
 * `forceRefresh` (the hub just 401'd the previous token) drops both JWT
 * caches — the persisted copy and the authenticator's in-memory one — so
 * `ensureFreshToken` has to do a genuine `POST /api/auth` exchange instead of
 * returning a token the hub already rejected (rotated jwt-secret, clock skew).
 */
class SessionTokenProvider(
    private val session: HubSession,
    private val credentialStore: CredentialStore,
) : SseTokenProvider {

    override suspend fun freshToken(forceRefresh: Boolean): String? {
        if (forceRefresh) {
            withContext(Dispatchers.IO) {
                credentialStore.get(session.hubUrl)?.let { credentials ->
                    credentialStore.set(credentials.copy(jwt = null, jwtObtainedAtMs = null))
                }
            }
            session.authenticator.clearCachedJwt()
        }
        return session.ensureFreshToken()
    }
}
