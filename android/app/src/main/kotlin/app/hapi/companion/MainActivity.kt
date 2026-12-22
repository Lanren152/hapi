package app.hapi.companion

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.hapi.companion.di.AppGraph
import app.hapi.companion.di.LocalAppGraph
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.companion.di.LocalMessageTextScale
import app.hapi.companion.fcm.NotificationSettingsCache
import app.hapi.companion.fcm.PushNotifications
import app.hapi.companion.feature.notify.LocalNotifyService
import app.hapi.companion.feature.notify.NotificationPermissionCard
import app.hapi.companion.feature.settings.ChatDisplaySettings
import app.hapi.companion.feature.settings.ThemeMode
import app.hapi.companion.feature.settings.ThemeSettings
import app.hapi.companion.push.PushBinding
import app.hapi.companion.ui.components.HapiOverlayHost
import app.hapi.companion.ui.components.TapProbe
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.protocol.pairing.BindLink
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Single-activity entry point (`launchMode="singleTask"`). Hosts the
 * Navigation Compose graph under the persisted theme choice
 * ([AppGraph.themePrefs], B-M4e) and feeds two intent routes — cold start and
 * [onNewIntent] — into [AppGraph] flows the navigation layer consumes:
 *
 *  - `hapicompanion://bind?hub=…&code=…` pairing deep links (parsing stays in
 *    [BindLink]) → [AppGraph.pendingBindLink];
 *  - the **internal** notification-tap route ([PushNotifications.ACTION_OPEN_SESSION]
 *    + session-id extra, B-M4a — explicit intent, deliberately no public URI)
 *    → [AppGraph.pendingOpenSessionId].
 */
// AppCompatActivity (not ComponentActivity) since B-M5a: the appcompat base
// class is what applies AppCompatDelegate.setApplicationLocales on API < 33
// (per-app language switching); on API 33+ the framework handles it.
class MainActivity : AppCompatActivity() {

    private val appGraph: AppGraph get() = (application as HapiApp).appGraph

    /** N-16：先显示自建说明卡，点同意后才请求系统通知权限。 */
    private val notificationRationaleVisible = mutableStateOf(false)
    private val notificationPermissionPrefs by lazy {
        getSharedPreferences("notification_permission", MODE_PRIVATE)
    }

    /** 上次 onPause 请求过后台监听：onResume 时用来核对是否真的起来了。 */
    private var expectedBackgroundListener = false

    /**
     * 至少完整 resume 过一次（182 P0）：冷启动 + 熄屏/立刻切后台时，主线程
     * 还在初始化 Compose/Graph，此时 onPause 拉起服务会把 startForeground
     * 拖过 5 秒 → ForegroundServiceDidNotStartInTimeException。没 resume 过就
     * 不拉；等用户真正进过一次 App，下次 onPause 再正常启动。
     */
    private var hasBeenResumed = false

    /**
     * 至少获得过一次窗口焦点（2026-11-24 P0 复现补充）：冷启动熄屏时 MIUI 会
     * 回调 onResume，但窗口从未获得焦点；此时拉起 FGS 会被系统挂起，回前台
     * stopService 时抛 ForegroundServiceDidNotStartInTimeException。焦点是
     * 「真正可见」的可靠信号。
     */
    private var hasHadWindowFocus = false

    private val notificationPermissionRequest =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            // Denial is respected silently: pushes still arrive and update in-app
            // state via SSE; only the OS notification surface stays quiet.
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleShareIntent(intent)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 30) {
            // Compose's imePadding is the single keyboard-inset owner. With the
            // default adjust mode, the AppCompat subdecor ALSO resizes the
            // window for the IME (device-observed: a keyboard-sized gap above
            // the keyboard). ADJUST_NOTHING kills the legacy resize; IME
            // insets are always delivered on 30+ regardless of soft-input
            // mode. On 26–29 the ime() backport requires adjustResize, so
            // those keep the default (and tolerate the legacy behavior).
            @Suppress("DEPRECATION")
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        }
        if (savedInstanceState == null) {
            // Only a fresh launch consumes the launching intent — after a
            // config change / process restore the same (already-consumed)
            // intent is redelivered and must not resurrect the confirm card
            // (or re-trigger a notification navigation).
            handleBindIntent(intent)
            handleOpenSessionIntent(intent)
            handleOpenScheduleIntent(intent)
            handleDiagnoseScheduleIntent(intent)
            handleShortcutIntent(intent)
        }
        setContent {
            // Follow-system default renders for the first frames while the
            // DataStore read completes; the persisted choice then applies.
            val theme by appGraph.themePrefs.settings.collectAsState(initial = ThemeSettings())
            val chatDisplay by appGraph.chatDisplayPrefs.settings.collectAsState(initial = ChatDisplaySettings())
            val darkTheme = when (theme.mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // 状态栏/导航栏的图标明暗跟随**应用内主题**：enableEdgeToEdge 默认按
            // 系统夜间模式判断，白天在应用里切深色时图标会留在深色 → 顶栏看不见字。
            val hostWindow = window
            androidx.compose.runtime.LaunchedEffect(darkTheme) {
                androidx.core.view.WindowCompat.getInsetsController(hostWindow, hostWindow.decorView).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
            HapiTheme(
                darkTheme = darkTheme,
                palette = theme.palette,
                ambientMotion = theme.ambientMotion,
                nightGlow = theme.nightGlow,
                skyLayers = app.hapi.companion.ui.theme.SkyLayerPrefs(
                    stars = theme.skyStarsEnabled,
                    dipper = theme.skyDipperEnabled,
                    nebula = theme.skyNebulaEnabled,
                    meteor = theme.skyMeteorEnabled,
                    candle = theme.skyCandleEnabled,
                ),
                dayHourOverride = theme.debugDayHour,
            ) {
                // 窗口底色跟着主题走：转场、系统栏、Compose 还没画上的那一两帧
                // 露出来的是底色，不是系统默认的黑（2026-11-04 深色顶部黑条）。
                val windowBackground = MaterialTheme.colorScheme.background
                SideEffect {
                    window.setBackgroundDrawable(ColorDrawable(windowBackground.toArgb()))
                }
                CompositionLocalProvider(
                    LocalAppGraph provides appGraph,
                    LocalChatDisplay provides chatDisplay,
                    LocalMessageTextScale provides chatDisplay.textScale,
                ) {
                    // 自动切线路的读屏播报（2026-12-10）：主动说一句，不指望
                    // 用户自己发现连接换了。
                    val rootView = androidx.compose.ui.platform.LocalView.current
                    androidx.compose.runtime.LaunchedEffect(appGraph) {
                        appGraph.routeAnnouncements.collect { message ->
                            rootView.announceForAccessibility(message)
                        }
                    }
                    // 根层浮层宿主（2026-11-28）：页面缩放/圆角和底部浮层都要在
                    // 同一个 composition 里才能做（M-14）。导航和通知说明卡都放进
                    // 宿主内容，浮层打开时一起退到后面。
                    HapiOverlayHost {
                        HapiNavigation()
                        if (notificationRationaleVisible.value) {
                            NotificationPermissionCard(
                                onAgree = {
                                    notificationRationaleVisible.value = false
                                    notificationPermissionPrefs.edit().putBoolean("asked", true).apply()
                                    notificationPermissionRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
                                },
                                onLater = {
                                    notificationRationaleVisible.value = false
                                    notificationPermissionPrefs.edit().putBoolean("declined", true).apply()
                                },
                            )
                        }
                    }
                    // 根层视频播放器宿主：挂在 LazyColumn 之外，横竖屏切换时不会被列表回收关闭。
                    app.hapi.companion.feature.chat.blocks.VideoPlayerOverlayHost()
                }
            }
        }
        maybeRequestNotificationPermission()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleBindIntent(intent)
        handleOpenSessionIntent(intent)
        handleOpenScheduleIntent(intent)
        handleDiagnoseScheduleIntent(intent)
        handleShortcutIntent(intent)
        handleShareIntent(intent)
    }

    /**
     * 后台监听的生命周期（2026-11-24，2026-11-25 常开化）。
     *
     * 启动点必须是 [onPause] 而不是 onStop：熄屏/按电源键时 Activity 先
     * pause 再 stop，到 stop 时 App 已被判为后台，Android 12+ 会拒绝
     * `startForegroundService`（实测 `Background start not allowed`）。
     * pause 阶段 Activity 仍可见，FGS 启动在系统允许范围内。
     *
     * 2026-11-25：删掉「后台服务」开关后，服务不再随前后台切换启停——只要
     * 总开关「后台通知」开着，服务一次拉起后就常开；回到前台也不收回。
     * 关闭总开关时由设置页/服务自身的偏好收集器停掉。
     */
    override fun onResume() {
        super.onResume()
        hasBeenResumed = true
        if (expectedBackgroundListener) {
            expectedBackgroundListener = false
            // 用户关掉总开关导致的停止不算失败，只有「开着却没起来」才记。
            if (!LocalNotifyService.isRunning && NotificationSettingsCache.current.backgroundNotifications) {
                Log.w(TAG, "后台监听未在 onPause 启动成功（系统拒绝或进程被杀），下一次 onPause 重试")
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hasHadWindowFocus = true
            // 服务常开（2026-11-25）：窗口真正可见后再拉起，避开冷启动
            // 「startForeground 5 秒超时」；总开关关着就不拉。
            ensureBackgroundListener()
        }
    }

    override fun onPause() {
        super.onPause()
        // 冷启动还没真正可见（未 resume 或从未拿到窗口焦点）：Compose/Graph
        // 在主线程初始化，拉起服务会让 startForeground 排队超时（182 P0）。
        // 这次先不拉；等用户真正进过一次 App，下次 onPause 再正常启动。
        if (!hasBeenResumed || !hasHadWindowFocus) return
        // 退到后台/熄屏：总开关开、已配对才拉起本地通知服务。Android 12+ 的
        // 后台 FGS 限制和 MIUI 的自启动/省电策略都可能拒绝，失败就等下次再试。
        if (!NotificationSettingsCache.current.backgroundNotifications) return
        if (appGraph.activeHubGraph.value == null) return
        // onPause 仍在系统认可的前台生命周期内：立即发起，避免 250ms 后 Activity
        // 已 stop、Android 12+ 拒绝后台 FGS 启动。冷启动/未聚焦保护见上。
        ensureBackgroundListener(expected = true)
    }

    /**
     * 拉起本地通知服务（幂等）。[expected] = true 时记为「onPause 请求过」，
     * onResume 用它核对是否真的起来了。
     */
    private fun ensureBackgroundListener(expected: Boolean = false) {
        if (LocalNotifyService.isRunning) return
        if (!NotificationSettingsCache.current.backgroundNotifications) return
        if (appGraph.activeHubGraph.value == null) return
        if (expected) expectedBackgroundListener = true
        runCatching {
            ContextCompat.startForegroundService(this, Intent(this, LocalNotifyService::class.java))
        }.onFailure {
            Log.w(TAG, "后台监听启动失败，下一次退到后台/获得焦点再试", it)
        }
    }

    /**
     * 桌面快捷方式与 `hapicompanion://new`：直接开「新对话」。
     *
     * 和配对链接共用 scheme，靠 host 区分（`bind` vs `new`）。不在这里直接
     * 导航：Activity 只投递意图，Compose 导航在哪个栈位置上消费由 Navigation 决定。
     */
    private fun handleShortcutIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val data = intent.data ?: return
        if (!BindLink.SCHEME.equals(data.scheme, ignoreCase = true)) return
        if (!data.host.equals("new", ignoreCase = true)) return
        appGraph.pendingNewSession.value = System.currentTimeMillis()
    }

    /** 系统分享：先把文件抄进自己的缓存，再交给会话列表/聊天页。 */
    private fun handleShareIntent(intent: Intent?) {
        val intake = SharedIntake.read(intent) ?: return
        lifecycleScope.launch {
            val staged = SharedIntake.stage(this@MainActivity, intake.uris)
            // 文件一个都没抄进来、又没有文字：直接说清楚，别让用户以为「什么都没发生」。
            if (staged.isEmpty() && intake.uris.isNotEmpty() && intake.text == null) {
                android.widget.Toast.makeText(
                    this@MainActivity,
                    getString(R.string.chat_share_file_failed),
                    android.widget.Toast.LENGTH_LONG,
                ).show()
                return@launch
            }
            appGraph.pendingShare.value = intake.copy(uris = staged)
        }
    }

    private fun handleBindIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val data = intent.data ?: return
        val link = BindLink.parse(data.toString())
        if (link != null) {
            appGraph.pendingBindLink.value = link
        } else if (BindLink.SCHEME.equals(data.scheme, ignoreCase = true)) {
            // Ours but malformed (truncated QR, mangled copy/paste).
            appGraph.pairingNotice.value = getString(R.string.pairing_invalid_link)
        }
    }

    /** Notification tap: stash the target session for `HapiNavigation`. */
    private fun handleOpenSessionIntent(intent: Intent?) {
        if (intent?.action != PushNotifications.ACTION_OPEN_SESSION) return
        val sessionId = intent.getStringExtra(PushNotifications.EXTRA_SESSION_ID) ?: return
        appGraph.pendingOpenSessionId.value = sessionId
    }

    /** 日程通知点击（2026-11-24）：交给导航打开日程页；可带具体例程 id。 */
    private fun handleOpenScheduleIntent(intent: Intent?) {
        if (intent?.action != PushNotifications.ACTION_OPEN_SCHEDULE) return
        appGraph.pendingOpenScheduleId.value =
            intent.getStringExtra(PushNotifications.EXTRA_SCHEDULE_ID)
        appGraph.pendingOpenSchedule.value = System.currentTimeMillis()
    }

    /** 失败通知的「诊断」动作：打开该例程详情并直接弹会话选择器。 */
    private fun handleDiagnoseScheduleIntent(intent: Intent?) {
        if (intent?.action != PushNotifications.ACTION_DIAGNOSE_SCHEDULE) return
        val scheduleId = intent.getStringExtra(PushNotifications.EXTRA_SCHEDULE_ID) ?: return
        appGraph.pendingOpenScheduleId.value = scheduleId
        appGraph.pendingDiagnoseScheduleId.value = scheduleId
        appGraph.pendingOpenSchedule.value = System.currentTimeMillis()
    }

    /**
     * POST_NOTIFICATIONS (API 33+) — asked only once a hub is actually
     * paired (never on the pristine first open). FCM builds need it for
     * pushes; config-less self-builds need it for the local background
     * listener (2026-11-23), so [PushBinding.isAvailable] no longer gates
     * the prompt when that listener is enabled.
     */
    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) return
        if (!PushBinding.isAvailable(this) && !NotificationSettingsCache.current.backgroundNotifications) return
        if (notificationPermissionPrefs.getBoolean("asked", false) ||
            notificationPermissionPrefs.getBoolean("declined", false)
        ) return
        lifecycleScope.launch {
            appGraph.hubRegistry.state.first { it.hubs.isNotEmpty() }
            val granted = checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationRationaleVisible.value = true
            }
        }
    }

    private companion object {
        const val TAG = "MainActivity"
    }
}
