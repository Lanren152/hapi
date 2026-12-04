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
import androidx.datastore.preferences.core.stringPreferencesKey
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
enum class AgentDetailLevel(val storageKey: String) {
    SUMMARY("summary"),
    REASONING("reasoning"),
    TOOLS("tools"),
    ALL("all");

    companion object {
        fun fromStorageKey(raw: String?): AgentDetailLevel =
            entries.firstOrNull { it.storageKey == raw } ?: SUMMARY
    }
}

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
    /**
     * WeChat-style two-sided layout: agent prose gets a left, light bubble and
     * the operator a right, tinted one. Off keeps the original full-width
     * markdown for the agent (better for wide tables/code).
     */
    val bubbles: Boolean = true,
    /** Full-message entry is opt-in until retained Agent text snapshots are available. */
    val showFullTextEntry: Boolean = false,
    /** Default expansion depth for an Agent reply details page. */
    val agentDetailLevel: AgentDetailLevel = AgentDetailLevel.SUMMARY,
    /** Use a quiet outlined Markdown/code container and hide inline copy controls. */
    val quietMarkdownBlocks: Boolean = true,
    /**
     * 「阅读模式」（2026-11-04）：Agent 的回复不再套一层卡片，正文直接排在页面上，
     * 工具行也变细行。用户气泡保持。默认关，经典款不变。
     */
    val readingMode: Boolean = false,
    /**
     * 「阅读模式下的富表达悬浮卡片」：阅读模式里原本用浅色平底区分富表达块；
     * 打开后用更高一层的面色加轻阴影，做成悬浮卡片。默认关。
     */
    val readingRichBlocksFloating: Boolean = false,
    /** Show copy/export action in fenced-code headers. */
    val codeBlockActions: Boolean = false,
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
     * 「过程折叠」（2026-10-10，默认开）：一个回合里的思考/工具/终端输出收成一行
     * 「过程 · 思考 N · 工具 M」，点一下原地铺开；agent 说的话永远留在外面。
     */
    val foldProcess: Boolean = true,
    /**
     * 「只听回复正文」：把思考（reasoning）与终端输出折叠成一行摘要。
     *
     * 开着时读屏不会被大段执行细节淹没，只朗读 Agent 真正说出口的正文；
     * 关着时一切都按原样铺开。
     */
    val proseOnly: Boolean = false,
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
     * 「长消息折叠」（2026-10-18，默认开）：用户发的多行消息超过 5 行就先收起，
     * 给一个「展开更多」。十几行的提示词在列表里占满屏，翻起来很累。
     */
    val collapseLongUserMessages: Boolean = true,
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
                bubbles = prefs[BUBBLES_KEY] ?: true,
                showFullTextEntry = prefs[SHOW_FULL_TEXT_ENTRY_KEY] ?: false,
                agentDetailLevel = AgentDetailLevel.fromStorageKey(prefs[AGENT_DETAIL_LEVEL_KEY]),
                quietMarkdownBlocks = prefs[QUIET_MARKDOWN_BLOCKS_KEY] ?: true,
                showTimestamps = prefs[SHOW_TIMESTAMPS_KEY] ?: true,
                textScale = (prefs[TEXT_SCALE_KEY] ?: 1f).coerceIn(MIN_TEXT_SCALE, MAX_TEXT_SCALE),
                tablePreview = prefs[TABLE_PREVIEW_KEY] ?: true,
                foldProcess = prefs[FOLD_PROCESS_KEY] ?: true,
                proseOnly = prefs[PROSE_ONLY_KEY] ?: false,
                completionChime = prefs[COMPLETION_CHIME_KEY] ?: true,
                sendChime = prefs[SEND_CHIME_KEY] ?: true,
                autoDownloadFiles = prefs[AUTO_DOWNLOAD_FILES_KEY] ?: true,
                collapseLongUserMessages = prefs[COLLAPSE_LONG_USER_MESSAGES_KEY] ?: true,
                hardwareEnterSends = prefs[HARDWARE_ENTER_SENDS_KEY] ?: false,
                readingMode = prefs[READING_MODE_KEY] ?: false,
                readingRichBlocksFloating = prefs[READING_RICH_BLOCKS_FLOATING_KEY] ?: false,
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

    suspend fun setBubbles(enabled: Boolean) {
        dataStore.edit { it[BUBBLES_KEY] = enabled }
    }

    suspend fun setShowFullTextEntry(enabled: Boolean) {
        dataStore.edit { it[SHOW_FULL_TEXT_ENTRY_KEY] = enabled }
    }

    suspend fun setAgentDetailLevel(level: AgentDetailLevel) {
        dataStore.edit { it[AGENT_DETAIL_LEVEL_KEY] = level.storageKey }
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

    suspend fun setFoldProcess(enabled: Boolean) {
        dataStore.edit { it[FOLD_PROCESS_KEY] = enabled }
    }

    suspend fun setProseOnly(enabled: Boolean) {
        dataStore.edit { it[PROSE_ONLY_KEY] = enabled }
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

    suspend fun setCollapseLongUserMessages(enabled: Boolean) {
        dataStore.edit { it[COLLAPSE_LONG_USER_MESSAGES_KEY] = enabled }
    }

    suspend fun setHardwareEnterSends(enabled: Boolean) {
        dataStore.edit { it[HARDWARE_ENTER_SENDS_KEY] = enabled }
    }

    suspend fun setReadingMode(enabled: Boolean) {
        dataStore.edit { it[READING_MODE_KEY] = enabled }
    }

    suspend fun setReadingRichBlocksFloating(enabled: Boolean) {
        dataStore.edit { it[READING_RICH_BLOCKS_FLOATING_KEY] = enabled }
    }

    companion object {
        val SESSION_TIME_GROUPS_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("sessions_time_groups")
        val SHOW_SESSION_PATH_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("show_session_path")
        val HIDE_ARCHIVED_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("sessions_hide_archived")
        val BUBBLES_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("chat_bubbles")
        val SHOW_FULL_TEXT_ENTRY_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("chat_show_full_text_entry")
        val AGENT_DETAIL_LEVEL_KEY: Preferences.Key<String> = stringPreferencesKey("chat_agent_detail_level")
        val QUIET_MARKDOWN_BLOCKS_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("chat_quiet_markdown_blocks")
        val SHOW_TIMESTAMPS_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("chat_show_timestamps")
        val TEXT_SCALE_KEY: Preferences.Key<Float> = floatPreferencesKey("chat_text_scale")
        val TABLE_PREVIEW_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("chat_table_preview")
        val PROSE_ONLY_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("chat_prose_only")
        val FOLD_PROCESS_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("chat_fold_process")
        val COMPLETION_CHIME_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("chat_completion_chime")
        val SEND_CHIME_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("chat_send_chime")
        val AUTO_DOWNLOAD_FILES_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("chat_auto_download_files")
        val COLLAPSE_LONG_USER_MESSAGES_KEY: Preferences.Key<Boolean> =
            booleanPreferencesKey("chat_collapse_long_user_messages")
        val HARDWARE_ENTER_SENDS_KEY: Preferences.Key<Boolean> =
            booleanPreferencesKey("chat_hardware_enter_sends")
        val READING_MODE_KEY: Preferences.Key<Boolean> =
            booleanPreferencesKey("chat_reading_mode")
        val READING_RICH_BLOCKS_FLOATING_KEY: Preferences.Key<Boolean> =
            booleanPreferencesKey("chat_reading_rich_blocks_floating")

        const val MIN_TEXT_SCALE = 0.85f
        const val MAX_TEXT_SCALE = 1.3f
    }
}
