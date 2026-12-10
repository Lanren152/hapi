package app.hapi.companion.di

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import app.hapi.companion.fcm.RegisterDeviceWorker
import app.hapi.companion.feature.newsession.DataStoreNewSessionPrefs
import app.hapi.companion.feature.newsession.NewSessionPrefs
import app.hapi.companion.feature.files.MediaPrefetchWorker
import app.hapi.companion.feature.files.syncAutoDownloadWork
import app.hapi.companion.feature.pairing.PairingClient
import app.hapi.companion.feature.pairing.PairingClientFactory
import app.hapi.companion.feature.settings.AppLanguage
import app.hapi.companion.feature.settings.LanguagePrefs
import app.hapi.companion.feature.settings.ChatDisplayPrefs
import app.hapi.companion.feature.settings.NotificationPrefs
import app.hapi.companion.feature.settings.ThemePrefs
import app.hapi.companion.fcm.NotificationSettingsCache
import app.hapi.data.push.EncryptedPrefsPushIdentityStore
import app.hapi.data.push.PushIdentityManager
import app.hapi.data.push.PushMessageDecoder
import app.hapi.companion.push.PushBinding
import app.hapi.data.api.HapiApi
import app.hapi.data.auth.AuthEvents
import app.hapi.data.auth.AuthTerminalReason
import app.hapi.data.auth.CredentialStore
import app.hapi.data.auth.EncryptedPrefsCredentialStore
import app.hapi.data.auth.HubRegistry
import app.hapi.data.auth.HubRegistryStorage
import app.hapi.data.push.ApiPushDeviceGateway
import app.hapi.data.push.DeviceRegistrar
import app.hapi.data.push.PushActionRunner
import app.hapi.data.push.PushHubAccess
import app.hapi.data.route.HubRouteStore
import app.hapi.protocol.pairing.BindLink
import app.hapi.protocol.wire.AuthResponse
import app.hapi.protocol.wire.HapiJson
import app.hapi.protocol.wire.HubHealthResponse
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/** One terminal auth failure, re-emitted off OkHttp threads as a flow. */
data class AuthTerminal(
    val hubUrl: String,
    val reason: AuthTerminalReason,
)

/** Process-wide Preferences DataStore (hub roster + future app settings). */
private val Context.hapiDataStore by preferencesDataStore(name = "hapi_prefs")

/**
 * Process-singleton graph, hand-rolled (no Hilt by design — see plan track B).
 * Constructed once in [app.hapi.companion.HapiApp]; Compose reads it via
 * [LocalAppGraph]; per-active-hub types live in [HubGraph], swapped by this
 * class whenever `HubRegistry.state`'s active hub changes.
 *
 * Call [start] right after construction: it loads the persisted roster
 * ([ready] flips true) and then keeps [activeHubGraph] in sync with the
 * registry.
 */
class AppGraph(context: Context) {

    private val appContext = context.applicationContext

    /** App-lifetime scope; nothing here is ever torn down before the process. */
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The protocol-configured Json (lenient, ignores unknown keys). */
    val json: Json = HapiJson

    val hubRegistryStorage: HubRegistryStorage =
        DataStoreHubRegistryStorage(appContext.hapiDataStore)

    val credentialStore: CredentialStore = EncryptedPrefsCredentialStore(appContext)

    val hubRegistry: HubRegistry = HubRegistry(hubRegistryStorage)

    /**
     * Create-form persistence (last machine / recent paths / draft), app-wide
     * like the web's localStorage twin — machine ids are globally unique, so
     * hub scoping is unnecessary.
     */
    val newSessionPrefs: NewSessionPrefs = DataStoreNewSessionPrefs(appContext.hapiDataStore)

    /** Appearance choice (B-M4e); MainActivity reads it at setContent. */
    val themePrefs: ThemePrefs = ThemePrefs(appContext.hapiDataStore)

    /** Chat display choices (bubble color, session time groups); Settings writes them. */
    val chatDisplayPrefs: ChatDisplayPrefs = ChatDisplayPrefs(appContext.hapiDataStore)

    /** 文件页浏览/搜索排序（2026-12-06）；对齐 web `hapi-directory-sort`，应用级。 */
    val directorySortPrefs: app.hapi.companion.feature.files.DirectorySortPrefs =
        app.hapi.companion.feature.files.DirectorySortPrefs(appContext.hapiDataStore)

    /** 会话树展开/收起记忆（2026-11-11）；按 hub 隔离，冷启动不丢。 */
    val sessionTreePrefs: app.hapi.companion.feature.sessions.SessionTreePrefs =
        app.hapi.companion.feature.sessions.SessionTreePrefs(appContext.hapiDataStore)

    /** 会话列表排序方式 + 活跃优先（2026-11-22）；按 hub 隔离，多 hub 不串。 */
    fun sessionListOrderPrefs(hubKey: String): app.hapi.companion.feature.sessions.SessionListOrderPrefs =
        app.hapi.companion.feature.sessions.SessionListOrderPrefs(appContext.hapiDataStore, hubKey)

    /** Language choice (B-M5a: applied via per-app locales; Settings writes it). */
    val languagePrefs: LanguagePrefs = LanguagePrefs(appContext.hapiDataStore)

    /** 通知开关与锁屏隐私（2026-11-03）；FCM 服务同步读缓存。 */
    val notificationPrefs: NotificationPrefs = NotificationPrefs(appContext.hapiDataStore)

    /** 例程「完成后通知」本地开关（2026-11-24）。 */

    /**
     * Eagerly-cached language for non-composable surfaces (B-M5a): FCM
     * notifications and WorkManager updates resolve strings from the
     * application context, which appcompat's per-app locales do not retarget
     * on API < 33 — they wrap it via `localizedForAppLanguage` instead. May
     * briefly read [AppLanguage.SYSTEM] on a cold process before the first
     * DataStore emission (a system-locale notification once — benign).
     */
    val appLanguage: StateFlow<AppLanguage> = languagePrefs.language
        .stateIn(scope, SharingStarted.Eagerly, AppLanguage.SYSTEM)

    private val mutableAuthTerminals = MutableSharedFlow<AuthTerminal>(extraBufferCapacity = 16)

    /**
     * Terminal auth failures for any hub (re-pair required). Fired by OkHttp
     * worker threads via [authEvents]; navigation collects and routes to the
     * pairing screen with an explanatory banner.
     */
    val authTerminals: SharedFlow<AuthTerminal> = mutableAuthTerminals.asSharedFlow()

    /** The [AuthEvents] sink every [HubSession][app.hapi.data.HubSession] gets. */
    val authEvents: AuthEvents = AuthEvents { hubUrl, reason ->
        mutableAuthTerminals.tryEmit(AuthTerminal(hubUrl, reason))
    }

    /**
     * The most recent unconsumed `hapicompanion://bind` deep link.
     * MainActivity posts (cold start + onNewIntent); the pairing screen
     * consumes and clears.
     */
    val pendingBindLink = MutableStateFlow<BindLink?>(null)

    /**
     * Session id from a tapped push notification, waiting for navigation
     * (the internal intent route — no public URI). MainActivity posts;
     * `HapiNavigation` consumes, clears, and opens the chat.
     */
    val pendingOpenSessionId = MutableStateFlow<String?>(null)

    /**
     * 日程通知点击（2026-11-24）：MainActivity 收到内部 intent 后投递，
     * `HapiNavigation` 消费一次并打开日程页。时间戳用于连续两次点击。
     */
    val pendingOpenSchedule = MutableStateFlow<Long?>(null)

    /** 日程/例程通知指向的具体例程 id（2026-11-24）；空则只打开列表。 */
    val pendingOpenScheduleId = MutableStateFlow<String?>(null)

    /** 失败通知的「诊断」动作（2026-11-24）：打开该例程详情并弹出会话选择器。 */
    val pendingDiagnoseScheduleId = MutableStateFlow<String?>(null)

    /**
     * 「新对话」快捷方式（2026-11-03）：桌面长按图标或 `hapicompanion://new`
     * 落在这里，由导航消费一次。用时间戳而不是布尔，连点两次也能各触发一次。
     */
    val pendingNewSession = MutableStateFlow<Long?>(null)

    /**
     * 系统分享进来的内容（文本/文件）。MainActivity 抄完文件后放进这里，
     * 会话列表显示「选择一个会话」，聊天页取走并填进输入框。
     */
    val pendingShare = MutableStateFlow<app.hapi.companion.SharedIntake?>(null)

    /** 分享内容已经选好目标会话，等聊天页取走并发出去。 */
    val pendingShareTarget = MutableStateFlow<app.hapi.companion.SharedIntake?>(null)

    /** 分享内容要走「新建对话」：建好之后转成 [pendingShareTarget] 再由聊天页发出去。 */
    val pendingShareNewSession = MutableStateFlow<app.hapi.companion.SharedIntake?>(null)

    /**
     * The session id of the currently composed chat screen, or null. Feeds
     * the FCM suppress-when-open rule (`shouldSuppressPush`): while that
     * exact session is on screen in the foreground, the in-app SSE stream
     * already shows the event, so no OS notification is posted for it.
     */
    val openChatSessionId = MutableStateFlow<String?>(null)

    /** One-line banner for the pairing screen ("signed out because …"). */
    val pairingNotice = MutableStateFlow<String?>(null)

    // --------------------------------------------------- route groups (2026-12-10) --

    /**
     * 同一台 hub 常有多条线路（LAN / Tailscale / VPS 反代）。这里记住哪些
     * origin 属于同一组；本地快照、草稿、下载都按组键共享，切线路不丢数据。
     * 成员只在 `POST /api/auth` 用当前 hub 的 token 验过之后才写入。
     */
    val hubRouteStore: HubRouteStore = HubRouteStore(DataStoreHubRouteStorage(appContext.hapiDataStore))

    private val mutableRouteAnnouncements = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** 自动切线路时的读屏播报（MainActivity 收集后 announceForAccessibility）。 */
    val routeAnnouncements: SharedFlow<String> = mutableRouteAnnouncements.asSharedFlow()

    private val mutableActiveHubGroupKey = MutableStateFlow<String?>(null)

    /** 当前生效的线路组键；组内换线路时它不变，导航栈不该被清。 */
    val activeHubGroupKey: StateFlow<String?> = mutableActiveHubGroupKey.asStateFlow()

    /** 传输登记（2026-12-10）：下载/上传在跑时自动选线不切速度。 */
    val transferRegistry = TransferRegistry()

    // ---------------------------------------------- 本地副本库（2026-12-10） --
    //
    // 下载必须活得比页面和线路长：退聊天页、自动换线路都不能把在飞的传输
    // 掐掉。所以库按**线路组**（dataKey）托管在这里，HubGraph 只是借用；
    // 只有退出登录、整组配对被删掉时才 close。

    private val storeLock = Any()
    private val mediaStores = mutableMapOf<String, app.hapi.companion.feature.files.DownloadedMediaStore>()
    private val sharedFileStores = mutableMapOf<String, app.hapi.companion.feature.files.SharedFileStore>()

    private fun mediaStoreFor(dataKey: String): app.hapi.companion.feature.files.DownloadedMediaStore =
        synchronized(storeLock) {
            mediaStores.getOrPut(dataKey) {
                app.hapi.companion.feature.files.DownloadedMediaStore(
                    java.io.File(java.io.File(appContext.filesDir, "downloaded-media"), HubGraph.dirNameFor(dataKey)),
                    transfers = transferRegistry,
                )
            }
        }

    private fun sharedFileStoreFor(dataKey: String): app.hapi.companion.feature.files.SharedFileStore =
        synchronized(storeLock) {
            sharedFileStores.getOrPut(dataKey) {
                app.hapi.companion.feature.files.SharedFileStore(
                    java.io.File(java.io.File(appContext.filesDir, "shared-files"), HubGraph.dirNameFor(dataKey)),
                    // 每次尝试按当前生效线路改写能力链接：换线路后重试走新线路。
                    origin = { hubRegistry.state.value.activeHubUrl },
                    transfers = transferRegistry,
                )
            }
        }

    /** 整组配对被删：收掉这组的下载库，在飞任务取消。 */
    private fun closeStoresFor(dataKey: String) {
        val (media, shared) = synchronized(storeLock) {
            mediaStores.remove(dataKey) to sharedFileStores.remove(dataKey)
        }
        media?.close()
        shared?.close()
    }

    private val busyChatSession = MutableStateFlow<String?>(null)

    /**
     * 有会话正在生成或发送（只打开聊天页不算）。自动选线路按它避让——
     * 用户长期停在聊天页，按「打开即冻结」会让自动选线形同不存在。
     */
    val openChatBusy: StateFlow<Boolean> = busyChatSession
        .map { it != null }
        .stateIn(scope, SharingStarted.Eagerly, false)

    /** ChatHost 上报入口（2026-12-10）。多会话切换时按 sessionId 对账，旧页面退出不清新会话的忙状态。 */
    fun setChatBusy(sessionId: String, busy: Boolean) {
        if (busy) {
            busyChatSession.value = sessionId
        } else if (busyChatSession.value == sessionId) {
            busyChatSession.value = null
        }
    }

    val routeSelector: RouteSelector = RouteSelector(
        context = appContext,
        scope = scope,
        registry = hubRegistry,
        credentials = credentialStore,
        routes = hubRouteStore,
        openChatBusy = openChatBusy,
        transfers = transferRegistry.active,
        announce = { message -> mutableRouteAnnouncements.tryEmit(message) },
    )

    /** 自检页（设置 › 通用 › 线路状态）：当前线路、各线路延迟、上次切换。 */
    val routeHealth: StateFlow<RouteHealth> get() = routeSelector.health

    /** 自检页的「立即检测」。 */
    fun requestRouteCheck() = routeSelector.requestEvaluation()

    /** 设置页的「自动选线路」开关。手动选 Hub 走 [HubRouteStore.setAutoEnabled] 暂停。 */
    fun setAutoRouteEnabled(enabled: Boolean) {
        scope.launch {
            hubRouteStore.setAutoEnabled(enabled)
            if (enabled) routeSelector.requestEvaluation()
        }
    }

    /** 同一 Hub 的线路归组键；没归组时返回 null（Hub 切换菜单用它区分线路与另一台机器）。 */
    fun routeGroupOf(origin: String): String? = hubRouteStore.groupKeyOf(origin)

    /**
     * Bare client for the two pre-pairing endpoints (`GET /health`,
     * `POST /api/auth`) — no interceptors: there are no credentials yet.
     */
    private val pairingHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** Builds the pairing probe for a candidate hub URL (normalized upstream). */
    val pairingClientFactory: PairingClientFactory = PairingClientFactory { hubUrl ->
        val api = HapiApi(hubUrl = hubUrl, client = pairingHttpClient)
        object : PairingClient {
            override suspend fun health(): HubHealthResponse = api.health()
            override suspend fun authenticate(accessToken: String): AuthResponse =
                api.authenticate(accessToken)
        }
    }

    // ------------------------------------------------------------ push (B-M4a) --

    /** Authed per-hub API access for background push work (no HubGraph needed). */
    val pushHubAccess: PushHubAccess = PushHubAccess(hubRegistry, credentialStore, authEvents)

    /** Executes notification actions with active-hub-first resolution. */
    val pushActionRunner: PushActionRunner = PushActionRunner(pushHubAccess)

    /**
     * FCM device registration fan-out: every paired hub gets this install's
     * token and persisted encryption identity (`POST /api/devices/register`).
     * All entry points no-op when Firebase isn't configured
     * ([PushBinding.currentToken] returns null).
     */
    val pushIdentityManager = PushIdentityManager(EncryptedPrefsPushIdentityStore(appContext))
    val pushMessageDecoder = PushMessageDecoder(pushIdentityManager::existingKey)

    val deviceRegistrar: DeviceRegistrar = DeviceRegistrar(
        registry = hubRegistry,
        gateway = ApiPushDeviceGateway(pushHubAccess),
        tokenSource = { PushBinding.currentToken(appContext) },
        identities = { withContext(Dispatchers.IO) { pushIdentityManager.getOrCreate() } },
        retryScheduler = { hubUrl -> RegisterDeviceWorker.enqueueRetry(appContext, hubUrl) },
        scope = scope,
    )

    /** `onNewToken` hook: waits for the roster load, then re-registers everywhere. */
    fun onPushTokenRotated(token: String) {
        scope.launch {
            awaitReady()
            deviceRegistrar.onNewToken(token)
        }
    }

    /** Suspends until the persisted hub roster is loaded (workers, FCM paths). */
    suspend fun awaitReady() {
        ready.first { it }
    }

    // --------------------------------------------------------------------------

    private val mutableActiveHubGraph = MutableStateFlow<HubGraph?>(null)

    /** Per-active-hub graph; null while unpaired. Recreated on hub switch. */
    val activeHubGraph: StateFlow<HubGraph?> = mutableActiveHubGraph.asStateFlow()

    private val mutableReady = MutableStateFlow(false)

    /** False until the persisted hub roster is loaded (gate the first frame). */
    val ready: StateFlow<Boolean> = mutableReady.asStateFlow()

    /** Idempotent-enough for the single Application.onCreate call site. */
    fun start() {
        // 通知开关与锁屏隐私：DataStore 是异步的，FCM 服务是同步的。
        // 这里常驻收集一份到同步缓存，推送到达时直接读。
        scope.launch {
            notificationPrefs.settings.collect { NotificationSettingsCache.current = it }
        }
        // 自动下载是独立功能：不跟通知总开关/前台状态绑定。关掉时取消所有
        // 预取 work，并立即收掉当前 hub 已开始的流式下载。
        scope.launch {
            syncAutoDownloadWork(
                settings = chatDisplayPrefs.settings,
                schedule = { MediaPrefetchWorker.schedulePeriodic(appContext) },
                cancel = {
                    MediaPrefetchWorker.cancelAll(appContext)
                    mutableActiveHubGraph.value?.downloadedMedia?.cancelAll()
                },
            )
        }
        scope.launch {
            hubRegistry.load()
            // Route groups load before the first graph swap: the group key is
            // what decides where local data lives.
            hubRouteStore.load()
            mutableReady.value = true
            // Roster is loaded: the registrar's first emission re-registers
            // every persisted hub (cheap upsert), then fresh pairings as added.
            deviceRegistrar.start()
            hubRegistry.state
                .map { it.activeHubUrl }
                .distinctUntilChanged()
                .collect { activeHubUrl -> swapActiveHub(activeHubUrl) }
        }
        // Auto route selection (2026-12-10): probes every route of the active
        // hub's group and keeps the fastest reachable one active.
        routeSelector.start()
        // The group key doubles as the local-data key. Discovery can move the
        // active route into a group (or a merge can repoint it) after the graph
        // was already built on its bare origin, so rebuild on key changes —
        // otherwise drafts and downloads would look lost behind the old key.
        scope.launch {
            hubRouteStore.state.collect {
                val active = hubRegistry.state.value.activeHubUrl ?: return@collect
                val key = hubRouteStore.groupKeyOf(active) ?: active
                if (key != mutableActiveHubGroupKey.value) swapActiveHub(active)
            }
        }
    }

    /**
     * Removes [hubUrl]'s pairing: FCM registration deleted best-effort (must
     * happen first, while this hub's JWT still works — afterwards nothing
     * could ever authenticate the DELETE), then credentials wiped and the
     * roster entry dropped (the registry auto-activates the next hub, or
     * none). The active [HubGraph] swap follows via the registry observer.
     *
     * Routes of the same hub are one pairing (2026-12-10): signing out of one
     * origin drops every route in its group, otherwise the selector would
     * simply fail over to the sibling route and the button would look broken.
     */
    suspend fun signOut(hubUrl: String) {
        val canonical = hubRouteStore.groupKeyOf(hubUrl) ?: hubUrl
        val roster = hubRegistry.state.value.hubs
        val routes = roster.filter { it == hubUrl || hubRouteStore.groupKeyOf(it) == canonical }
        withTimeoutOrNull(UNREGISTER_TIMEOUT_MS) { deviceRegistrar.unregisterHub(hubUrl) }
        withContext(Dispatchers.IO) {
            for (origin in routes) {
                credentialStore.delete(origin)
                hubRouteStore.removeOrigin(origin)
            }
        }
        // Peers first, the active origin last: removing the active hub makes
        // the registry activate a remaining route and rebuild its graph for a
        // frame, which is wasted work in the middle of a sign-out.
        for (origin in routes.sortedBy { it == hubUrl }) hubRegistry.removeHub(origin)
        // 配对整组删掉：本地副本库随之关闭。下载文件本身留在磁盘上，
        // 重新配对同一台 hub 时按组键还能找回来。
        closeStoresFor(canonical)
    }

    /** Serialized by [swapMutex]: registry and route-group observers may both call it. */
    private val swapMutex = Mutex()

    private suspend fun swapActiveHub(activeHubUrl: String?) = swapMutex.withLock {
        // Routes of the same hub share one local-data key; a plain hub is its
        // own key. Resolution happens before the graph is built.
        val groupKey = activeHubUrl?.let { url -> hubRouteStore.groupKeyOf(url) ?: url }
        val current = mutableActiveHubGraph.value
        if (current?.hubUrl == activeHubUrl && current?.dataKey == (groupKey ?: activeHubUrl)) {
            mutableActiveHubGroupKey.value = groupKey
            return@withLock
        }
        mutableActiveHubGroupKey.value = groupKey
        mutableActiveHubGraph.value?.close()
        mutableActiveHubGraph.value = activeHubUrl?.let { hubUrl ->
            val dataKey = groupKey ?: hubUrl
            HubGraph(
                hubUrl = hubUrl,
                credentialStore = credentialStore,
                authEvents = authEvents,
                context = appContext,
                storageKey = dataKey,
                transfers = transferRegistry,
                downloadedMedia = mediaStoreFor(dataKey),
                sharedFiles = sharedFileStoreFor(dataKey),
            ).also { graph ->
                // A hub activated while backgrounded must not burn retries.
                if (!isForeground) graph.setLifecycleForeground(false)
            }
        }
    }

    @Volatile private var isForeground = true

    /** Current process foreground state (FCM suppress-when-open check). */
    val foreground: Boolean get() = isForeground

    /**
     * Process lifecycle input (`ProcessLifecycleOwner` via `HapiApp`):
     * forwarded to the active hub's SSE engine (retry deferral / stale-socket
     * rebuild) and visibility reporter (`POST /api/visibility`).
     */
    fun setForeground(foreground: Boolean) {
        isForeground = foreground
        mutableActiveHubGraph.value?.setLifecycleForeground(foreground)
        routeSelector.setForeground(foreground)
    }

    private companion object {
        /**
         * Sign-out unregister is best-effort: bounded so a dead hub cannot
         * hang the sign-out UX. A leaked registration self-heals hub-side
         * (FCM reports the token dead after uninstall / token rotation).
         */
        const val UNREGISTER_TIMEOUT_MS = 5_000L
    }
}
