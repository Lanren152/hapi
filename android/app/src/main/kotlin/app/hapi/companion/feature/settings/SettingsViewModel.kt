package app.hapi.companion.feature.settings

import app.hapi.data.auth.JwtPeek
import app.hapi.protocol.wire.HubHealthResponse
import app.hapi.companion.feature.newsession.NewSessionDefaults
import app.hapi.companion.feature.newsession.NewSessionPrefs
import app.hapi.protocol.wire.HubSettingsResponse
import app.hapi.protocol.wire.SessionSummary
import kotlinx.coroutines.flow.map
import kotlin.coroutines.cancellation.CancellationException
import app.hapi.companion.ui.theme.HapiPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Namespace whose JWT belongs to the hub owner (usage/storage visible). */
const val OWNER_NAMESPACE: String = "default"

/**
 * Owner gate for the usage/storage entries: peeks the (unverified) `ns` claim
 * — the web twin is `getNamespaceFromToken(token) === 'default'`
 * (`SettingsNav.tsx`). Fails closed: no JWT / undecodable / missing claim all
 * hide the owner-only rows; the endpoints' own 403 stays the real enforcement.
 */
fun isOwnerNamespace(jwt: String?): Boolean =
    jwt != null && JwtPeek.peek(jwt)?.ns == OWNER_NAMESPACE

/** About-section hub probe (`GET /health`). */
sealed interface HubInfoState {
    data object Loading : HubInfoState
    data class Loaded(val health: HubHealthResponse) : HubInfoState
    data class Failed(val message: String?) : HubInfoState
}

/**
 * Settings-home state: appearance + language prefs (DataStore-backed), the
 * owner gate, and the About hub probe. Plain constructor for JVM tests;
 * Navigation hosts it behind a per-hub lifecycle holder.
 */
class SettingsViewModel(
    private val themePrefs: ThemePrefs,
    private val chatDisplayPrefs: ChatDisplayPrefs,
    private val languagePrefs: LanguagePrefs,
    private val notificationPrefs: NotificationPrefs,
    /** Active hub origin, shown in About. */
    val hubUrl: String,
    /** Current JWT for the active hub (blocking-safe: called on a worker). */
    private val currentJwt: suspend () -> String?,
    private val fetchHealth: suspend () -> HubHealthResponse,
    private val scope: CoroutineScope,
    /** hub 级设置（2026-11-05）。null = 测试/旧 hub，不加载。 */
    private val fetchHubSettings: (suspend () -> HubSettingsResponse?)? = null,
    private val putOrchestrationMode: (suspend (String) -> HubSettingsResponse?)? = null,
    private val putDispatcherMode: (suspend (Boolean) -> HubSettingsResponse?)? = null,
    private val putRichBlocks: (suspend (Boolean) -> HubSettingsResponse?)? = null,
    /** 会话列表数据源，用来数「当前有几个子会话在跑」；测试可不传。 */
    sessions: kotlinx.coroutines.flow.StateFlow<List<SessionSummary>>? = null,
    /** 新建会话的本地默认值（2026-11-05）；测试可不传。 */
    private val newSessionPrefs: NewSessionPrefs? = null,
) {

    val themeSettings: StateFlow<ThemeSettings> = themePrefs.settings
        .stateIn(scope, SharingStarted.Eagerly, ThemeSettings())

    val language: StateFlow<AppLanguage> = languagePrefs.language
        .stateIn(scope, SharingStarted.Eagerly, AppLanguage.SYSTEM)

    val chatDisplay: StateFlow<ChatDisplaySettings> = chatDisplayPrefs.settings
        .stateIn(scope, SharingStarted.Eagerly, ChatDisplaySettings())

    /** 通知开关与锁屏隐私（2026-11-03）。 */
    val notifications: StateFlow<NotificationSettings> = notificationPrefs.settings
        .stateIn(scope, SharingStarted.Eagerly, NotificationSettings())

    /**
     * 编排权限策略（2026-11-05）：`allow` / `inherit`。
     * null 表示还没读到或者当前 hub 没有这条接口（老版本），界面据此隐藏入口。
     */
    private val mutableOrchestrationMode = MutableStateFlow<String?>(null)
    val orchestrationPermissionMode: StateFlow<String?> = mutableOrchestrationMode.asStateFlow()

    /** 调度模式（2026-11-05）；null = 当前 hub 不支持/没读到。 */
    private val mutableDispatcherMode = MutableStateFlow<Boolean?>(null)
    val orchestrationDispatcherMode: StateFlow<Boolean?> = mutableDispatcherMode.asStateFlow()

    /** 富表达输出（2026-12-02）；null = 当前 hub 不支持/没读到。 */
    private val mutableRichBlocks = MutableStateFlow<Boolean?>(null)
    val richBlocks: StateFlow<Boolean?> = mutableRichBlocks.asStateFlow()

    /** 正在跑的子会话数量（active/thinking 且带 parentSessionId）。 */
    val runningChildCount: StateFlow<Int> = (sessions ?: MutableStateFlow(emptyList()))
        .map { rows -> rows.count { it.metadata?.parentSessionId != null && (it.active || it.thinking) } }
        .stateIn(scope, SharingStarted.Eagerly, 0)

    /** agent flavor → 新建默认值；没有条目 = 跟随 agent 默认。 */
    private val mutableNewSessionDefaults =
        MutableStateFlow<Map<String, NewSessionDefaults>>(emptyMap())
    val newSessionDefaults: StateFlow<Map<String, NewSessionDefaults>> =
        mutableNewSessionDefaults.asStateFlow()

    init {
        loadHubSettings()
        loadNewSessionDefaults()
    }

    private fun loadNewSessionDefaults() {
        val prefs = newSessionPrefs ?: return
        scope.launch {
            val data = runCatching { prefs.readPrefs() }.getOrNull() ?: return@launch
            mutableNewSessionDefaults.value = data.defaults
        }
    }

    /**
     * 改某个 agent 的新建默认值。只影响之后从手机新建的会话；已开的会话、
     * 电脑上直接开的会话都不变。写失败保持内存里的旧值。
     */
    fun updateNewSessionDefault(
        flavor: String,
        transform: (NewSessionDefaults) -> NewSessionDefaults,
    ) {
        val prefs = newSessionPrefs ?: return
        scope.launch {
            val current = runCatching { prefs.readPrefs() }.getOrNull() ?: return@launch
            val next = current.defaults.toMutableMap()
            next[flavor] = transform(next[flavor] ?: NewSessionDefaults())
            runCatching { prefs.writePrefs(current.copy(defaults = next)) }
            mutableNewSessionDefaults.value = next
        }
    }

    fun loadHubSettings() {
        val fetch = fetchHubSettings ?: return
        scope.launch {
            try {
                val settings = fetch()
                mutableOrchestrationMode.value = settings?.orchestrationPermissionMode
                mutableDispatcherMode.value = settings?.orchestrationDispatcherMode
                mutableRichBlocks.value = settings?.richBlocks
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // 老 hub 没有这条路由：保持 null，设置里不显示这一项。
            }
        }
    }

    fun setOrchestrationDispatcherMode(enabled: Boolean) {
        val put = putDispatcherMode ?: return
        scope.launch {
            try {
                val updated = put(enabled)
                mutableDispatcherMode.value = updated?.orchestrationDispatcherMode ?: enabled
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // 写失败保持原值。
            }
        }
    }

    fun setRichBlocks(enabled: Boolean) {
        val put = putRichBlocks ?: return
        scope.launch {
            try {
                val updated = put(enabled)
                mutableRichBlocks.value = updated?.richBlocks ?: enabled
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // 写失败保持原值。
            }
        }
    }

    fun setOrchestrationPermissionMode(mode: String) {
        val put = putOrchestrationMode ?: return
        scope.launch {
            try {
                val updated = put(mode)
                mutableOrchestrationMode.value = updated?.orchestrationPermissionMode ?: mode
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // 写失败就保持原值，界面不假装成功。
            }
        }
    }

    private val mutableIsOwner = MutableStateFlow(false)

    /** True when the active hub's JWT namespace is [OWNER_NAMESPACE]. */
    val isOwner: StateFlow<Boolean> = mutableIsOwner.asStateFlow()

    private val mutableHubInfo = MutableStateFlow<HubInfoState>(HubInfoState.Loading)

    val hubInfo: StateFlow<HubInfoState> = mutableHubInfo.asStateFlow()

    init {
        scope.launch { mutableIsOwner.value = isOwnerNamespace(runCatching { currentJwt() }.getOrNull()) }
        scope.launch { loadHubInfo() }
    }

    fun setThemeMode(mode: ThemeMode) {
        scope.launch { themePrefs.setMode(mode) }
    }

    /** 配色家族（石墨 / 书斋 / 晴空 / 曜夜），2026-11-11。 */
    fun setThemePalette(palette: HapiPalette) {
        scope.launch { themePrefs.setPalette(palette) }
    }

    /** 背景流动开关：关闭后背景灯只呼吸不漂移。 */
    fun setAmbientMotion(enabled: Boolean) {
        scope.launch { themePrefs.setAmbientMotion(enabled) }
    }

    /** V2.1：夜间星光与烛光的三档规则。 */
    fun setNightGlow(mode: NightGlowMode) {
        scope.launch { themePrefs.setNightGlow(mode) }
    }

    /** V2.1 调试：把一天的流光定在某一时刻；null 恢复跟随系统时钟。 */
    fun setDebugDayHour(hour: Float?) {
        scope.launch { themePrefs.setDebugDayHour(hour) }
    }

    fun setHideArchived(enabled: Boolean) {
        scope.launch { chatDisplayPrefs.setHideArchived(enabled) }
    }

    fun setSessionTimeGroups(enabled: Boolean) {
        scope.launch { chatDisplayPrefs.setSessionTimeGroups(enabled) }
    }

    fun setShowSessionPath(enabled: Boolean) {
        scope.launch { chatDisplayPrefs.setShowSessionPath(enabled) }
    }

    // ------------------------------------------------------------- 通知 --

    fun setNotifyPermissionRequests(enabled: Boolean) {
        scope.launch { notificationPrefs.setPermissionRequests(enabled) }
    }

    fun setNotifyInputRequests(enabled: Boolean) {
        scope.launch { notificationPrefs.setInputRequests(enabled) }
    }

    fun setNotifyReady(enabled: Boolean) {
        scope.launch { notificationPrefs.setReady(enabled) }
    }

    fun setLockScreenPrivacy(enabled: Boolean) {
        scope.launch { notificationPrefs.setLockScreenPrivacy(enabled) }
    }

    fun setReplyPreview(enabled: Boolean) {
        scope.launch { notificationPrefs.setReplyPreview(enabled) }
    }

    /** 后台通知总开关（本地前台服务）。服务本身监听这条偏好，关掉会自行停止。 */
    fun setBackgroundNotifications(enabled: Boolean) {
        scope.launch { notificationPrefs.setBackgroundNotifications(enabled) }
    }

    fun setScheduleReminders(enabled: Boolean) {
        scope.launch { notificationPrefs.setScheduleReminders(enabled) }
    }

    fun setScheduleFailures(enabled: Boolean) {
        scope.launch { notificationPrefs.setScheduleFailures(enabled) }
    }

    fun setScheduleDigest(enabled: Boolean) {
        scope.launch { notificationPrefs.setScheduleDigest(enabled) }
    }

    fun setShowFullTextEntry(enabled: Boolean) {
        scope.launch { chatDisplayPrefs.setShowFullTextEntry(enabled) }
    }

    fun setAgentDetailLevel(level: AgentDetailLevel) {
        scope.launch { chatDisplayPrefs.setAgentDetailLevel(level) }
    }

    fun setQuietMarkdownBlocks(enabled: Boolean) {
        scope.launch { chatDisplayPrefs.setQuietMarkdownBlocks(enabled) }
    }

    fun setShowTimestamps(enabled: Boolean) {
        scope.launch { chatDisplayPrefs.setShowTimestamps(enabled) }
    }

    fun setTextScale(scale: Float) {
        scope.launch { chatDisplayPrefs.setTextScale(scale) }
    }

    fun setTablePreview(enabled: Boolean) {
        scope.launch { chatDisplayPrefs.setTablePreview(enabled) }
    }

    fun setFoldProcess(enabled: Boolean) {
        scope.launch { chatDisplayPrefs.setFoldProcess(enabled) }
    }

    fun setProseOnly(enabled: Boolean) {
        scope.launch { chatDisplayPrefs.setProseOnly(enabled) }
    }

    fun setCompletionChime(enabled: Boolean) {
        scope.launch { chatDisplayPrefs.setCompletionChime(enabled) }
    }

    fun setSendChime(enabled: Boolean) {
        scope.launch { chatDisplayPrefs.setSendChime(enabled) }
    }

    fun setAutoDownloadFiles(enabled: Boolean) {
        scope.launch { chatDisplayPrefs.setAutoDownloadFiles(enabled) }
    }

    fun setAutoDownloadWifiOnly(enabled: Boolean) {
        scope.launch { chatDisplayPrefs.setAutoDownloadWifiOnly(enabled) }
    }

    fun setCollapseLongUserMessages(enabled: Boolean) {
        scope.launch { chatDisplayPrefs.setCollapseLongUserMessages(enabled) }
    }

    fun setHardwareEnterSends(enabled: Boolean) {
        scope.launch { chatDisplayPrefs.setHardwareEnterSends(enabled) }
    }

    fun setLanguage(language: AppLanguage) {
        scope.launch { languagePrefs.setLanguage(language) }
    }

    fun retryHubInfo() {
        mutableHubInfo.value = HubInfoState.Loading
        scope.launch { loadHubInfo() }
    }

    private suspend fun loadHubInfo() {
        mutableHubInfo.value = try {
            HubInfoState.Loaded(fetchHealth())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            HubInfoState.Failed(e.message)
        }
    }
}
