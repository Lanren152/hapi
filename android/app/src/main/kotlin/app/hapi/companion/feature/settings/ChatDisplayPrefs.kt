package app.hapi.companion.feature.settings

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.ColorScheme
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Chat display choices beyond the theme itself: the user-bubble color and
 * the session-list time grouping. Lives in the same `hapi_prefs` DataStore
 * as [ThemePrefs] and follows its degrade-to-defaults convention.
 */
/** Persisted chat-display choices. */
data class ChatDisplaySettings(
    /**
     * Group the non-pinned session list into 今天/昨天/本周/更早 sections.
     * Off restores the flat "会话" list.
     */
    val sessionTimeGroups: Boolean = true,
    /** 会话列表副标题是否显示项目/工作目录；默认只保留机器名与离线标记（217）。 */
    val showSessionPath: Boolean = false,
    /**
     * 「收纳已归档的会话」：hub 会把 `lifecycleState = archived` 的会话照样列出来，
     * 打开这个开关就把它们从列表里收起来（2026-10-09，默认开）。
     */
    val hideArchived: Boolean = true,
    /** Use a quiet outlined Markdown/code container and hide inline copy controls. */
    val quietMarkdownBlocks: Boolean = true,
    /** HH:mm stamp under every message. */
    val showTimestamps: Boolean = true,
    /** Body-text scale for messages (0.85–1.3). */
    val textScale: Float = 1f,
    /**
     * 「表格预览」：宽表格在聊天里给一个全屏预览入口（整屏可横竖拖、支持横屏）。
     * 窄表格不显示入口。默认开（曹大人点名要的功能）。
     */
    val tablePreview: Boolean = true,
    /**
     * 「完成提示音」：一轮输出结束时播放一个短促的双音提示。靠音效而不是
     * 语音播报，不打断正在读的内容；关掉后若读屏开着，会退化为一句
     * announceForAccessibility 的轻量播报。
     */
    val completionChime: Boolean = true,
    /**
     * 「发送提示音」：消息发出去时播放一个更短更轻的提示音，作为「已发出」
     * 的即时反馈。和完成提示音相互独立，可以分别开关。
     */
    val sendChime: Boolean = true,
    /**
     * 「自动下载已发送的文件」（2026-10-18，默认开）：agent 发来的图片/视频/
     * 音频/文档，在聊天里第一次看到时就整份存到手机上。
     *
     * 目的是**离线也能打开**——媒体挂在 hub 上，电脑一断联历史里的文件就没了。
     * 只下一次；空间不够时在「文件与下载」里清理。
     */
    val autoDownloadFiles: Boolean = true,
    /**
     * 「仅 Wi-Fi 自动下载」（2026-12-10，默认开）：自动下载只在不计费的网络上跑。
     * 关掉后移动数据下也会自动下，流量自己看着办。
     */
    val autoDownloadWifiOnly: Boolean = true,
    /**
     * 「外接键盘 Enter 发送」（2026-11-03）：接实体键盘时，单按 Enter 直接发送，
     * Shift+Enter 换行。默认关——软键盘上的回车是换行，误发的代价比多按一次高。
     * Ctrl / ⌘ + Enter 不受这个开关影响，任何时候都能发送。
     */
    val hardwareEnterSends: Boolean = false,
    /**
     * 「点击诊断」：D2 排查用临时开关。打开后聊天界面左上角出现一个小面板，
     * 记录每次轻点的坐标、命中的已注册区域（消息行/复制按钮/工具行）以及
     * onClick 是否真正触发，用于定位「按钮点了没反应」的命中测试分叉。
     */
)

/**
 * Chat-display persistence over the app-wide `hapi_prefs` DataStore, read
 * from the composition (see [app.hapi.companion.di.LocalChatDisplay]) and
 * written by the settings screen.
 */
class ChatDisplayPrefs(private val dataStore: DataStore<Preferences>) {

    /** Current settings; emits again on every change. */
    val settings: Flow<ChatDisplaySettings> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs ->
            ChatDisplaySettings(
                sessionTimeGroups = prefs[SESSION_TIME_GROUPS_KEY] ?: true,
                showSessionPath = prefs[SHOW_SESSION_PATH_KEY] ?: false,
                hideArchived = prefs[HIDE_ARCHIVED_KEY] ?: true,
                quietMarkdownBlocks = prefs[QUIET_MARKDOWN_BLOCKS_KEY] ?: true,
                showTimestamps = prefs[SHOW_TIMESTAMPS_KEY] ?: true,
                textScale = (prefs[TEXT_SCALE_KEY] ?: 1f).coerceIn(MIN_TEXT_SCALE, MAX_TEXT_SCALE),
                tablePreview = prefs[TABLE_PREVIEW_KEY] ?: true,
                completionChime = prefs[COMPLETION_CHIME_KEY] ?: true,
                sendChime = prefs[SEND_CHIME_KEY] ?: true,
                autoDownloadFiles = prefs[AUTO_DOWNLOAD_FILES_KEY] ?: true,
                autoDownloadWifiOnly = prefs[AUTO_DOWNLOAD_WIFI_ONLY_KEY] ?: true,
                hardwareEnterSends = prefs[HARDWARE_ENTER_SENDS_KEY] ?: false,
            )
        }
        .distinctUntilChanged()

    suspend fun setSessionTimeGroups(enabled: Boolean) {
        dataStore.edit { it[SESSION_TIME_GROUPS_KEY] = enabled }
    }

    suspend fun setShowSessionPath(enabled: Boolean) {
        dataStore.edit { it[SHOW_SESSION_PATH_KEY] = enabled }
    }

    suspend fun setHideArchived(enabled: Boolean) {
        dataStore.edit { it[HIDE_ARCHIVED_KEY] = enabled }
    }

    suspend fun setQuietMarkdownBlocks(enabled: Boolean) {
        dataStore.edit { it[QUIET_MARKDOWN_BLOCKS_KEY] = enabled }
    }

    suspend fun setShowTimestamps(enabled: Boolean) {
        dataStore.edit { it[SHOW_TIMESTAMPS_KEY] = enabled }
    }

    suspend fun setTextScale(scale: Float) {
        dataStore.edit { it[TEXT_SCALE_KEY] = scale.coerceIn(MIN_TEXT_SCALE, MAX_TEXT_SCALE) }
    }

    suspend fun setTablePreview(enabled: Boolean) {
        dataStore.edit { it[TABLE_PREVIEW_KEY] = enabled }
    }

    suspend fun setCompletionChime(enabled: Boolean) {
        dataStore.edit { it[COMPLETION_CHIME_KEY] = enabled }
    }

    suspend fun setSendChime(enabled: Boolean) {
        dataStore.edit { it[SEND_CHIME_KEY] = enabled }
    }

    suspend fun setAutoDownloadFiles(enabled: Boolean) {
        dataStore.edit { it[AUTO_DOWNLOAD_FILES_KEY] = enabled }
    }

    suspend fun setAutoDownloadWifiOnly(enabled: Boolean) {
        dataStore.edit { it[AUTO_DOWNLOAD_WIFI_ONLY_KEY] = enabled }
    }

    suspend fun setHardwareEnterSends(enabled: Boolean) {
        dataStore.edit { it[HARDWARE_ENTER_SENDS_KEY] = enabled }
    }

    companion object {
        val SESSION_TIME_GROUPS_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("sessions_time_groups")
        val SHOW_SESSION_PATH_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("show_session_path")
        val HIDE_ARCHIVED_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("sessions_hide_archived")
        val QUIET_MARKDOWN_BLOCKS_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("chat_quiet_markdown_blocks")
        val SHOW_TIMESTAMPS_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("chat_show_timestamps")
        val TEXT_SCALE_KEY: Preferences.Key<Float> = floatPreferencesKey("chat_text_scale")
        val TABLE_PREVIEW_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("chat_table_preview")
        val COMPLETION_CHIME_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("chat_completion_chime")
        val SEND_CHIME_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("chat_send_chime")
        val AUTO_DOWNLOAD_FILES_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("chat_auto_download_files")
        val AUTO_DOWNLOAD_WIFI_ONLY_KEY: Preferences.Key<Boolean> =
            booleanPreferencesKey("chat_auto_download_wifi_only")
        val HARDWARE_ENTER_SENDS_KEY: Preferences.Key<Boolean> =
            booleanPreferencesKey("chat_hardware_enter_sends")

        const val MIN_TEXT_SCALE = 0.85f
        const val MAX_TEXT_SCALE = 1.3f
    }
}
