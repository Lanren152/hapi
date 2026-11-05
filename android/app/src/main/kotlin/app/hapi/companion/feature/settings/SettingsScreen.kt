package app.hapi.companion.feature.settings

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.os.LocaleListCompat
import app.hapi.companion.BuildConfig
import app.hapi.companion.feature.newsession.NewSessionDefaults
import app.hapi.companion.feature.newsession.NewSessionLogic
import app.hapi.protocol.catalog.AgentFlavor
import app.hapi.protocol.catalog.ClaudeEfforts
import app.hapi.protocol.catalog.ClaudeModels
import app.hapi.protocol.catalog.Flavors
import app.hapi.protocol.catalog.PermissionMode
import app.hapi.protocol.catalog.PermissionModes
import app.hapi.companion.ui.text.permissionModeLabel
import app.hapi.companion.R
import app.hapi.companion.ui.components.ChoiceOption
import app.hapi.companion.ui.components.ChoiceRow
import app.hapi.companion.ui.components.ChoiceSheet
import app.hapi.companion.ui.components.PlainSurface
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapiCardColor
import app.hapi.companion.ui.theme.hapiTopBarColors
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.companion.ui.components.HapiOverlayScaffold
import app.hapi.companion.ui.components.hapiOverlayTopBarColors
import app.hapi.protocol.wire.SUPPORTED_PROTOCOL_VERSION
import kotlinx.coroutines.launch

/** 设置的两级结构（2026-10-09）：一级只放入口行，二级才是开关列表。 */
/** 某个 flavor 的原生权限档位列表（和新建表单用的是同一套 catalog）。 */
private fun permissionModesFor(flavor: String): List<PermissionMode> = when (flavor) {
    "claude" -> PermissionModes.CLAUDE
    "grok" -> PermissionModes.GROK
    "opencode" -> PermissionModes.OPENCODE
    else -> PermissionModes.CODEX
}

private enum class SettingsPage(val titleRes: Int) {
    Main(R.string.settings_title),
    Appearance(R.string.settings_section_appearance),
    Actions(R.string.settings_section_actions),
    Sessions(R.string.settings_section_sessions),
    Orchestration(R.string.settings_section_orchestration),
    NewSessionDefaults(R.string.settings_new_session_defaults),
    Files(R.string.settings_section_files),
    Downloads(R.string.settings_local_media_title),
    Language(R.string.settings_section_language),
    Notifications(R.string.settings_section_notifications),
    Insights(R.string.settings_section_insights),
    About(R.string.settings_section_about),
    ;

    companion object {
        /** 深链 key → 页面（`settings?page=orchestration`）；认不出就回一级。 */
        fun fromKey(key: String?): SettingsPage = when (key) {
            "orchestration" -> Orchestration
            "sessions" -> Sessions
            "appearance" -> Appearance
            else -> Main
        }
    }
}

/**
 * 设置（微信式两级，2026-10-09 改版）：一级是入口行（右侧带当前值 + 箭头），
 * 点进二级才是开关列表；选择类项一律走底部选择面板（[ChoiceSheet]）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenUsage: () -> Unit,
    onOpenStorage: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** 本地媒体副本（自动下载的图片/视频/文档）。null = 测试/预览，不显示这一页。 */
    mediaStore: app.hapi.companion.feature.files.DownloadedMediaStore? = null,
    /** 清理：本地副本 + 图片缓存；返回删掉的文件数。 */
    onClearMedia: suspend () -> Int = { 0 },
    /** 深链：直接打开某个二级页（目前支持 `orchestration`）。 */
    initialPage: String? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val theme by viewModel.themeSettings.collectAsState()
    val chatDisplay by viewModel.chatDisplay.collectAsState()
    val language by viewModel.language.collectAsState()
    val isOwner by viewModel.isOwner.collectAsState()
    val hubInfo by viewModel.hubInfo.collectAsState()
    // 编排权限策略；null = 当前 hub 没有这条接口（老版本），入口不显示。
    val orchestrationMode by viewModel.orchestrationPermissionMode.collectAsState()
    val dispatcherMode by viewModel.orchestrationDispatcherMode.collectAsState()
    val runningChildren by viewModel.runningChildCount.collectAsState()
    var showOrchestrationSheet by rememberSaveable { mutableStateOf(false) }
    var showOrchestrationInfo by rememberSaveable { mutableStateOf(false) }
    val newSessionDefaults by viewModel.newSessionDefaults.collectAsState()
    var defaultsAgent by rememberSaveable { mutableStateOf("claude") }
    var showDefaultsAgentSheet by rememberSaveable { mutableStateOf(false) }
    var showDefaultsModelSheet by rememberSaveable { mutableStateOf(false) }
    var showDefaultsEffortSheet by rememberSaveable { mutableStateOf(false) }
    var showDefaultsPermissionSheet by rememberSaveable { mutableStateOf(false) }

    var page by rememberSaveable { mutableStateOf(SettingsPage.fromKey(initialPage)) }
    // 二级页返回回一级，而不是直接退出设置。
    BackHandler(enabled = page != SettingsPage.Main) { page = SettingsPage.Main }


    // 顶栏浮层（2026-11-04）：内容铺满整屏，滚动时从顶栏背后穿过去。
    HapiOverlayScaffold(
        modifier = modifier,
        topBar = {
            CenterAlignedTopAppBar(
                colors = hapiOverlayTopBarColors(),
                title = {
                    // 二级页切换时标题跟着淡换，不硬切（2026-11-04）。
                    AnimatedContent(
                        targetState = page,
                        transitionSpec = {
                            androidx.compose.animation.fadeIn(tween(Motion.Quick))
                                .togetherWith(androidx.compose.animation.fadeOut(tween(Motion.Quick)))
                        },
                        label = "settings-title",
                    ) { current -> Text(stringResource(current.titleRes)) }
                },
                navigationIcon = {
                    IconButton(onClick = { if (page == SettingsPage.Main) onBack() else page = SettingsPage.Main }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        // 二级页切换是页面级的动作，跟路由同一种语言（2026-11-04）：
        // 前进从右推入、返回向右退出，纯位移不叠淡入。之前这里是一个
        // `when (page)` 直接换内容，一帧跳完，点进菜单像卡了一下。
        val pageStates = rememberSaveableStateHolder()
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                if (targetState == SettingsPage.Main) {
                    slideInHorizontally(Motion.enter(Motion.Standard)) { -it / 4 } togetherWith
                        slideOutHorizontally(Motion.exit(Motion.Short)) { it }
                } else {
                    slideInHorizontally(Motion.enter(Motion.Page)) { it } togetherWith
                        // 旧页退场用 300，跟路由推入完全一致（2026-11-04）。
                        slideOutHorizontally(Motion.exit(Motion.Page)) { -it / 4 }
                }
            },
            modifier = Modifier.fillMaxSize(),
            label = "settings-page",
        ) { current ->
            pageStates.SaveableStateProvider(current.name) {
            // 已下载文件是**整页列表**：它是 LazyColumn，不能塞进下面那个
            // `verticalScroll` 的 Column——无限高约束会让它直接抛异常闪退
            // （2026-10-18 曹大人报的崩溃就是这个）。
            if (current == SettingsPage.Downloads) {
                DownloadedFilesPage(
                    store = mediaStore,
                    modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
                )
            } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
            Spacer(Modifier.height(padding.calculateTopPadding()))
            when (current) {
                SettingsPage.Main -> MainPage(
                    themeLabel = stringResource(themeModeLabelRes(theme.mode)),
                    languageValue = languageLabel(language),
                    isOwner = isOwner,
                    showFiles = mediaStore != null,
                    orchestrationSupported = isOwner && orchestrationMode != null,
                    permissionLabel = stringResource(
                        if (orchestrationMode == "inherit") R.string.settings_orchestration_inherit
                        else R.string.settings_orchestration_allow,
                    ),
                    onOpen = { page = it },
                )

                SettingsPage.Appearance -> {
                    SettingsSection(title = stringResource(R.string.settings_theme)) {
                        // 主题直接铺成选择行（二级页面里再套一层没必要）。
                        ThemeMode.entries.forEach { mode ->
                            ChoiceRow(
                                label = stringResource(themeModeLabelRes(mode)),
                                selected = mode == theme.mode,
                                onClick = { viewModel.setThemeMode(mode) },
                            )
                        }
                    }
                    SettingsBlock {
                        SwitchRow(
                            label = stringResource(R.string.settings_chat_bubbles),
                            description = stringResource(R.string.settings_chat_bubbles_description),
                            checked = chatDisplay.bubbles,
                            enabled = true,
                            onCheckedChange = viewModel::setBubbles,
                        )
                        SettingsDivider()
                        SwitchRow(
                            label = stringResource(R.string.settings_reading_mode),
                            description = stringResource(R.string.settings_reading_mode_description),
                            checked = chatDisplay.readingMode,
                            enabled = true,
                            onCheckedChange = viewModel::setReadingMode,
                        )
                        SettingsDivider()
                        TextScaleChoiceRow(
                            selected = chatDisplay.textScale,
                            onSelect = viewModel::setTextScale,
                        )
                        SettingsDivider()
                        SwitchRow(
                            label = stringResource(R.string.settings_show_timestamps),
                            description = stringResource(R.string.settings_show_timestamps_description),
                            checked = chatDisplay.showTimestamps,
                            enabled = true,
                            onCheckedChange = viewModel::setShowTimestamps,
                        )
                        SettingsDivider()
                        SwitchRow(
                            label = stringResource(R.string.settings_quiet_markdown_blocks),
                            description = stringResource(R.string.settings_quiet_markdown_blocks_description),
                            checked = chatDisplay.quietMarkdownBlocks,
                            enabled = true,
                            onCheckedChange = viewModel::setQuietMarkdownBlocks,
                        )
                    }
                }

                SettingsPage.Actions -> SettingsBlock {
                    SwitchRow(
                        label = stringResource(R.string.settings_send_chime),
                        description = stringResource(R.string.settings_send_chime_description),
                        checked = chatDisplay.sendChime,
                        enabled = true,
                        onCheckedChange = viewModel::setSendChime,
                    )
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_completion_chime),
                        description = stringResource(R.string.settings_completion_chime_description),
                        checked = chatDisplay.completionChime,
                        enabled = true,
                        onCheckedChange = viewModel::setCompletionChime,
                    )
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_fold_process),
                        description = stringResource(R.string.settings_fold_process_description),
                        checked = chatDisplay.foldProcess,
                        enabled = true,
                        onCheckedChange = viewModel::setFoldProcess,
                    )
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_table_preview),
                        description = stringResource(R.string.settings_table_preview_description),
                        checked = chatDisplay.tablePreview,
                        enabled = true,
                        onCheckedChange = viewModel::setTablePreview,
                    )
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_prose_only),
                        description = stringResource(R.string.settings_prose_only_description),
                        checked = chatDisplay.proseOnly,
                        enabled = true,
                        onCheckedChange = viewModel::setProseOnly,
                    )
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_show_full_text_entry),
                        description = stringResource(R.string.settings_show_full_text_entry_description),
                        checked = chatDisplay.showFullTextEntry,
                        enabled = true,
                        onCheckedChange = viewModel::setShowFullTextEntry,
                    )
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_collapse_long_user_messages),
                        description = stringResource(R.string.settings_collapse_long_user_messages_description),
                        checked = chatDisplay.collapseLongUserMessages,
                        enabled = true,
                        onCheckedChange = viewModel::setCollapseLongUserMessages,
                    )
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_hardware_enter_sends),
                        description = stringResource(R.string.settings_hardware_enter_sends_description),
                        checked = chatDisplay.hardwareEnterSends,
                        enabled = true,
                        onCheckedChange = viewModel::setHardwareEnterSends,
                    )
                    SettingsDivider()
                    AgentDetailChoiceRow(
                        selected = chatDisplay.agentDetailLevel,
                        onSelect = viewModel::setAgentDetailLevel,
                    )
                }

                SettingsPage.Orchestration -> {
                    SettingsBlock {
                        SettingsRow(
                            label = stringResource(R.string.settings_orchestration_permission),
                            description = stringResource(R.string.settings_orchestration_permission_description),
                            value = stringResource(
                                if (orchestrationMode == "inherit") {
                                    R.string.settings_orchestration_inherit
                                } else {
                                    R.string.settings_orchestration_allow
                                },
                            ),
                            onClick = { showOrchestrationSheet = true },
                        )
                        SettingsDivider()
                        SwitchRow(
                            label = stringResource(R.string.settings_orchestration_dispatcher),
                            description = stringResource(R.string.settings_orchestration_dispatcher_desc),
                            checked = dispatcherMode == true,
                            enabled = dispatcherMode != null,
                            onCheckedChange = viewModel::setOrchestrationDispatcherMode,
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_orchestration_scope),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    )
                    SettingsBlock {
                        SettingsRow(
                            label = if (runningChildren > 0) {
                                stringResource(R.string.settings_orchestration_running, runningChildren)
                            } else {
                                stringResource(R.string.settings_orchestration_running_none)
                            },
                            value = if (runningChildren > 0) {
                                stringResource(R.string.settings_orchestration_view)
                            } else {
                                null
                            },
                            onClick = if (runningChildren > 0) onBack else null,
                        )
                        SettingsDivider()
                        SettingsRow(
                            label = stringResource(R.string.settings_orchestration_what),
                            onClick = { showOrchestrationInfo = true },
                        )
                    }
                }

                SettingsPage.NewSessionDefaults -> {
                    val current = newSessionDefaults[defaultsAgent] ?: NewSessionDefaults()
                    val isClaude = defaultsAgent == "claude"
                    val nativeModes = NewSessionLogic.usesNativePermissionSelect(defaultsAgent)
                    SettingsBlock {
                        SettingsRow(
                            label = stringResource(R.string.settings_new_session_agent),
                            value = Flavors.label(defaultsAgent),
                            onClick = { showDefaultsAgentSheet = true },
                        )
                    }
                    if (isClaude) {
                        SettingsBlock {
                            SettingsRow(
                                label = stringResource(R.string.settings_new_session_model),
                                value = if (current.model == "auto") {
                                    stringResource(R.string.settings_new_session_follow_default)
                                } else {
                                    ClaudeModels.label(current.model) ?: current.model
                                },
                                onClick = { showDefaultsModelSheet = true },
                            )
                            SettingsDivider()
                            SettingsRow(
                                label = stringResource(R.string.settings_new_session_effort),
                                value = if (current.effort == "auto") {
                                    stringResource(R.string.settings_new_session_follow_default)
                                } else {
                                    ClaudeEfforts.LABELS[current.effort] ?: current.effort
                                },
                                onClick = { showDefaultsEffortSheet = true },
                            )
                        }
                    }
                    SettingsBlock {
                        if (nativeModes) {
                            val modes = permissionModesFor(defaultsAgent)
                            val selected = modes.firstOrNull { it.wireId == current.permissionMode }
                            SettingsRow(
                                label = stringResource(R.string.settings_new_session_permission),
                                value = if (selected == null) current.permissionMode else permissionModeLabel(selected),
                                onClick = { showDefaultsPermissionSheet = true },
                            )
                        } else {
                            SwitchRow(
                                label = stringResource(R.string.settings_new_session_yolo),
                                description = stringResource(R.string.settings_new_session_yolo_desc),
                                checked = current.yolo,
                                enabled = true,
                                onCheckedChange = { enabled ->
                                    viewModel.updateNewSessionDefault(defaultsAgent) { it.copy(yolo = enabled) }
                                },
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.settings_new_session_defaults_scope),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    )
                    if (!isClaude) {
                        Text(
                            text = stringResource(R.string.settings_new_session_other_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        )
                    }
                }

                SettingsPage.Sessions -> SettingsBlock {
                    SwitchRow(
                        label = stringResource(R.string.settings_session_time_groups),
                        description = stringResource(R.string.settings_session_time_groups_description),
                        checked = chatDisplay.sessionTimeGroups,
                        enabled = true,
                        onCheckedChange = viewModel::setSessionTimeGroups,
                    )
                    SettingsDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_hide_archived),
                        description = stringResource(R.string.settings_hide_archived_description),
                        checked = chatDisplay.hideArchived,
                        enabled = true,
                        onCheckedChange = viewModel::setHideArchived,
                    )
                }

                // 上面已经提前 return，这里到不了；写出来只为穷尽分支。

                // Downloads 在上面单独走整页列表，这里只是让 when 穷尽。
                SettingsPage.Downloads -> Unit

                SettingsPage.Files -> SettingsBlock {
                    SwitchRow(
                        label = stringResource(R.string.settings_auto_download_files),
                        description = stringResource(R.string.settings_auto_download_files_description),
                        checked = chatDisplay.autoDownloadFiles,
                        enabled = true,
                        onCheckedChange = viewModel::setAutoDownloadFiles,
                    )
                    SettingsDivider()
                    LocalMediaSection(
                        mediaStore = mediaStore,
                        onClear = onClearMedia,
                        onBrowse = { page = SettingsPage.Downloads },
                    )
                }

                SettingsPage.Language -> SettingsBlock {
                    AppLanguage.entries.forEach { choice ->
                        ChoiceRow(
                            label = languageLabel(choice),
                            selected = choice == language,
                            onClick = {
                                viewModel.setLanguage(choice)
                                // Apply immediately (B-M5a): appcompat recreates the activity
                                // with the new locale and, thanks to autoStoreLocales in the
                                // manifest, re-applies it on every cold start. The DataStore
                                // write above keeps the settings row in sync.
                                AppCompatDelegate.setApplicationLocales(
                                    LocaleListCompat.forLanguageTags(choice.localeTags),
                                )
                            },
                        )
                    }
                }

                SettingsPage.Notifications -> {
                    val settings by viewModel.notifications.collectAsState()
                    val context = LocalContext.current
                    // 系统层面的总闸：App 里四个开关全开，系统里关了照样不响。
                    // 进这一页时现读一次，从系统设置回来再进来就是新的。
                    val systemEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()

                    SettingsSection(title = stringResource(R.string.settings_notify_system)) {
                        SettingsRow(
                            label = stringResource(R.string.settings_notify_system_row),
                            value = stringResource(
                                if (systemEnabled) R.string.settings_notify_on else R.string.settings_notify_off,
                            ),
                            onClick = { openSystemNotificationSettings(context) },
                            testTag = "settings-notify-system",
                        )
                    }

                    SettingsSection(title = stringResource(R.string.settings_notify_events)) {
                        SettingsBlock {
                            SwitchRow(
                                label = stringResource(R.string.settings_notify_permission),
                                description = stringResource(R.string.settings_notify_permission_desc),
                                checked = settings.permissionRequests,
                                enabled = systemEnabled,
                                onCheckedChange = viewModel::setNotifyPermissionRequests,
                            )
                            SettingsDivider()
                            SwitchRow(
                                label = stringResource(R.string.settings_notify_input),
                                description = stringResource(R.string.settings_notify_input_desc),
                                checked = settings.inputRequests,
                                enabled = systemEnabled,
                                onCheckedChange = viewModel::setNotifyInputRequests,
                            )
                            SettingsDivider()
                            SwitchRow(
                                label = stringResource(R.string.settings_notify_ready),
                                description = stringResource(R.string.settings_notify_ready_desc),
                                checked = settings.ready,
                                enabled = systemEnabled,
                                onCheckedChange = viewModel::setNotifyReady,
                            )
                            SettingsDivider()
                            SwitchRow(
                                label = stringResource(R.string.settings_notify_tasks),
                                description = stringResource(R.string.settings_notify_tasks_desc),
                                checked = settings.taskNotifications,
                                enabled = systemEnabled,
                                onCheckedChange = viewModel::setNotifyTasks,
                            )
                        }
                    }

                    SettingsSection(title = stringResource(R.string.settings_notify_privacy)) {
                        SettingsBlock {
                            SwitchRow(
                                label = stringResource(R.string.settings_notify_lock_privacy),
                                description = stringResource(R.string.settings_notify_lock_privacy_desc),
                                checked = settings.lockScreenPrivacy,
                                enabled = true,
                                onCheckedChange = viewModel::setLockScreenPrivacy,
                            )
                            SettingsDivider()
                            SwitchRow(
                                label = stringResource(R.string.settings_notify_reply_preview),
                                description = stringResource(R.string.settings_notify_reply_preview_desc),
                                checked = settings.replyPreview,
                                enabled = true,
                                onCheckedChange = viewModel::setReplyPreview,
                            )
                        }
                    }
                }

                SettingsPage.Insights -> SettingsBlock {
                    SettingsRow(
                        label = stringResource(R.string.settings_usage),
                        description = stringResource(R.string.settings_usage_summary),
                        onClick = onOpenUsage,
                    )
                    SettingsDivider()
                    SettingsRow(
                        label = stringResource(R.string.settings_storage),
                        description = stringResource(R.string.settings_storage_summary),
                        onClick = onOpenStorage,
                    )
                }

                SettingsPage.About -> SettingsBlock {
                    SettingsRow(
                        label = stringResource(R.string.settings_app_version),
                        value = BuildConfig.VERSION_NAME,
                    )
                    SettingsDivider()
                    SettingsRow(
                        label = stringResource(R.string.settings_protocol_version),
                        value = SUPPORTED_PROTOCOL_VERSION.toString(),
                    )
                    SettingsDivider()
                    SettingsRow(
                        label = stringResource(R.string.settings_hub),
                        value = viewModel.hubUrl,
                        description = when (val info = hubInfo) {
                            is HubInfoState.Loading -> stringResource(R.string.settings_hub_checking)
                            is HubInfoState.Loaded -> stringResource(
                                R.string.settings_hub_health,
                                info.health.status,
                                info.health.protocolVersion,
                            )
                            is HubInfoState.Failed -> stringResource(R.string.settings_hub_unreachable)
                        },
                        onClick = if (hubInfo is HubInfoState.Failed) viewModel::retryHubInfo else null,
                    )
                    SettingsDivider()
                    // 临时：滚动闪跳排查用的诊断日志（定位完删掉）。
                    SettingsRow(
                        label = stringResource(R.string.settings_export_diagnostics),
                        description = stringResource(R.string.settings_export_diagnostics_desc),
                        onClick = { shareDiagnostics(context) },
                    )
                    SettingsDivider()
                    app.hapi.companion.ui.components.PrivacyPolicyLink()
                }
            }
            Spacer(Modifier.height(24.dp))
            }
            }
            }
        }
    }

    if (showDefaultsAgentSheet) {
        ChoiceSheet(
            title = stringResource(R.string.settings_new_session_agent),
            options = AgentFlavor.CREATABLE.map { ChoiceOption(it.id, Flavors.label(it.id)) },
            selectedValue = defaultsAgent,
            onSelect = { value ->
                if (value != null) defaultsAgent = value
                showDefaultsAgentSheet = false
            },
            onDismiss = { showDefaultsAgentSheet = false },
        )
    }
    if (showDefaultsModelSheet) {
        val current = newSessionDefaults["claude"] ?: NewSessionDefaults()
        ChoiceSheet(
            title = stringResource(R.string.settings_new_session_model),
            options = listOf(ChoiceOption("auto", stringResource(R.string.settings_new_session_follow_default))) +
                ClaudeModels.PRESETS.map { ChoiceOption(it, ClaudeModels.LABELS.getValue(it)) },
            selectedValue = current.model,
            onSelect = { value ->
                if (value != null) viewModel.updateNewSessionDefault("claude") { it.copy(model = value) }
                showDefaultsModelSheet = false
            },
            onDismiss = { showDefaultsModelSheet = false },
        )
    }
    if (showDefaultsEffortSheet) {
        val current = newSessionDefaults["claude"] ?: NewSessionDefaults()
        ChoiceSheet(
            title = stringResource(R.string.settings_new_session_effort),
            options = listOf(ChoiceOption("auto", stringResource(R.string.settings_new_session_follow_default))) +
                ClaudeEfforts.LEVELS.map { ChoiceOption(it, ClaudeEfforts.LABELS.getValue(it)) },
            selectedValue = current.effort,
            onSelect = { value ->
                if (value != null) viewModel.updateNewSessionDefault("claude") { it.copy(effort = value) }
                showDefaultsEffortSheet = false
            },
            onDismiss = { showDefaultsEffortSheet = false },
        )
    }
    if (showDefaultsPermissionSheet) {
        val current = newSessionDefaults[defaultsAgent] ?: NewSessionDefaults()
        val modes = permissionModesFor(defaultsAgent)
        ChoiceSheet(
            title = stringResource(R.string.settings_new_session_permission),
            options = modes.map { ChoiceOption(it.wireId, permissionModeLabel(it)) },
            selectedValue = current.permissionMode,
            onSelect = { value ->
                if (value != null) {
                    viewModel.updateNewSessionDefault(defaultsAgent) { it.copy(permissionMode = value) }
                }
                showDefaultsPermissionSheet = false
            },
            onDismiss = { showDefaultsPermissionSheet = false },
        )
    }
    if (showOrchestrationInfo) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showOrchestrationInfo = false },
            title = { Text(stringResource(R.string.settings_orchestration_what)) },
            text = { Text(stringResource(R.string.settings_orchestration_what_body)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { showOrchestrationInfo = false }) {
                    Text(stringResource(R.string.settings_orchestration_ok))
                }
            },
        )
    }
    if (showOrchestrationSheet) {
        ChoiceSheet(
            title = stringResource(R.string.settings_orchestration_permission),
            options = listOf(
                ChoiceOption("allow", stringResource(R.string.settings_orchestration_allow)),
                ChoiceOption("inherit", stringResource(R.string.settings_orchestration_inherit)),
            ),
            selectedValue = orchestrationMode ?: "allow",
            onSelect = { value ->
                if (value != null) viewModel.setOrchestrationPermissionMode(value)
                showOrchestrationSheet = false
            },
            onDismiss = { showOrchestrationSheet = false },
        )
    }

}

/**
 * 一级入口页：微信式灰底 + 灰分区带，行右侧带当前值与箭头。
 */
@Composable
private fun MainPage(
    themeLabel: String,
    languageValue: String,
    isOwner: Boolean,
    showFiles: Boolean,
    /** hub 支持编排设置（老版本没有 /api/hub-settings 时为 false，整组隐藏）。 */
    orchestrationSupported: Boolean,
    /** 一级页右侧显示的当前权限档位。 */
    permissionLabel: String,
    onOpen: (SettingsPage) -> Unit,
) {
    SettingsSection(title = stringResource(R.string.settings_group_chat)) {
        // 外观 + 阅读 是一类（2026-10-09 合并）：进去先挑主题，其余显示项正常铺开。
        SettingsRow(
            label = stringResource(R.string.settings_section_appearance),
            value = themeLabel,
            onClick = { onOpen(SettingsPage.Appearance) },
        )
        SettingsDivider()
        SettingsRow(
            label = stringResource(R.string.settings_section_actions),
            onClick = { onOpen(SettingsPage.Actions) },
        )
        SettingsDivider()
        SettingsRow(
            label = stringResource(R.string.settings_section_sessions),
            onClick = { onOpen(SettingsPage.Sessions) },
        )
        SettingsDivider()
        // 新建会话的默认模型/强度/权限（2026-11-05）：只影响之后从手机新建的会话。
        SettingsRow(
            label = stringResource(R.string.settings_new_session_defaults),
            onClick = { onOpen(SettingsPage.NewSessionDefaults) },
            testTag = "settings-page-new-session-defaults",
        )
        if (showFiles) {
            SettingsDivider()
            // 文件与下载：自动下不下载、下了多少、怎么清。
            SettingsRow(
                label = stringResource(R.string.settings_section_files),
                onClick = { onOpen(SettingsPage.Files) },
                testTag = "settings-page-files",
            )
        }
    }
    // 子会话独立成组（2026-11-05）：它管的是「谁替谁干活、带什么权限」，
    // 跟聊天显示不是一类，塞进「聊天」里会被当成外观选项。
    if (orchestrationSupported) {
        SettingsSection(title = stringResource(R.string.settings_section_orchestration)) {
            SettingsRow(
                label = stringResource(R.string.settings_section_orchestration),
                value = permissionLabel,
                onClick = { onOpen(SettingsPage.Orchestration) },
                testTag = "settings-page-orchestration",
            )
        }
    }
    SettingsSection(title = stringResource(R.string.settings_group_general)) {
        SettingsRow(
            label = stringResource(R.string.settings_section_language),
            value = languageValue,
            onClick = { onOpen(SettingsPage.Language) },
        )
        SettingsDivider()
        // 通知：分事件开关 + 锁屏隐私（2026-11-03）。之前四个通道只在系统设置里改。
        SettingsRow(
            label = stringResource(R.string.settings_section_notifications),
            onClick = { onOpen(SettingsPage.Notifications) },
            testTag = "settings-page-notifications",
        )
        if (isOwner) {
            SettingsDivider()
            SettingsRow(
                label = stringResource(R.string.settings_section_insights),
                onClick = { onOpen(SettingsPage.Insights) },
            )
        }
        SettingsDivider()
        SettingsRow(
            label = stringResource(R.string.settings_section_about),
            onClick = { onOpen(SettingsPage.About) },
        )
    }
}


/** 跳到本 App 的系统通知页（Android 8+ 按应用列通道的那一页）。 */
private fun openSystemNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

/** 把诊断日志交给系统分享面板（发到微信文件传输助手就能传回电脑）。 */
private fun shareDiagnostics(context: android.content.Context) {
    app.hapi.companion.feature.chat.DiagnosticTrace.flush()
    val file = app.hapi.companion.feature.chat.DiagnosticTrace.currentFile() ?: return
    if (!file.isFile) return
    val uri = runCatching {
        androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.attachments",
            file,
        )
    }.getOrNull() ?: return
    val intent = android.content.Intent(android.content.Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(android.content.Intent.EXTRA_STREAM, uri)
        .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching {
        context.startActivity(android.content.Intent.createChooser(intent, null))
    }
}

// ------------------------------------------------------------- primitives --

/**
 * 本地副本（2026-10-18）：占了多少、一键清。
 *
 * 存的是 agent 发来的图片/视频/文档——**电脑断联之后唯一还能打开的那份**。
 * 清的时候会连图片缓存一起清，手机空间不够时一次点干净。
 */
@Composable
private fun LocalMediaSection(
    mediaStore: app.hapi.companion.feature.files.DownloadedMediaStore?,
    onClear: suspend () -> Int,
    onBrowse: () -> Unit,
) {
    if (mediaStore == null) return
    val scope = rememberCoroutineScope()
    var refreshKey by remember { mutableStateOf(0) }
    var confirmOpen by remember { mutableStateOf(false) }
    val stats by produceState<app.hapi.companion.feature.files.DownloadedMediaStore.Stats?>(
        initialValue = null,
        mediaStore,
        refreshKey,
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { mediaStore.stats() }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.settings_local_media_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )
        val current = stats
        if (current == null) {
            Text(
                text = stringResource(R.string.settings_local_media_usage),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            )
        } else if (current.count == 0) {
            Text(
                text = stringResource(R.string.settings_local_media_empty),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            )
        } else {
            // 「占用」和「查看」合成一行（2026-10-18 曹大人：没必要为浏览再开一个条目）：
            // 点这一行进浏览页，右边写着几个文件、下面写着多大。
            SettingsRow(
                label = stringResource(R.string.settings_local_media_usage),
                value = stringResource(
                    R.string.settings_local_media_count,
                    current.count,
                ),
                description = app.hapi.companion.feature.files.formatFileSize(current.bytes),
                onClick = onBrowse,
                testTag = "settings-local-media",
            )
            SettingsDivider()
            SettingsRow(
                label = stringResource(R.string.settings_local_media_clear),
                onClick = { confirmOpen = true },
            )
        }
    }

    if (confirmOpen) {
        AlertDialog(
            onDismissRequest = { confirmOpen = false },
            title = { Text(stringResource(R.string.settings_local_media_clear_confirm_title)) },
            text = { Text(stringResource(R.string.settings_local_media_clear_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmOpen = false
                    scope.launch {
                        runCatching { onClear() }
                        refreshKey += 1
                    }
                }) {
                    Text(stringResource(R.string.settings_local_media_clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmOpen = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

/**
 * 微信式分组：灰底上的**灰色小标题** + 通栏白块，分组之间由页面底色自然隔开。
 */
@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            // 标题语义：读屏可用「标题间跳转」在设置分区间直接翻页。
            modifier = Modifier
                .padding(start = 20.dp, top = 24.dp, bottom = 8.dp)
                .semantics { heading() },
        )
        SettingsBlock(content = content)
    }
}

/** 通栏白块（无标题）——二级页直接用。 */
@Composable
private fun SettingsBlock(content: @Composable () -> Unit) {
    PlainSurface(
        // 升级主题下是半透明的，页面渐变和光晕能透一点上来；经典主题原样实色。
        color = hapiCardColor(MaterialTheme.colorScheme.surfaceContainerLow),
        border = hapiCardBorder(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column { content() }
    }
}

@Composable
private fun SettingsDivider() {
    // 微信式：分隔线从文字左边缘起、右侧通到屏幕边。
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(start = 16.dp),
    )
}

@Composable
private fun SettingsRow(
    label: String,
    value: String? = null,
    description: String? = null,
    onClick: (() -> Unit)? = null,
    testTag: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .let { if (testTag != null) it.testTag(testTag) else it }
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
        if (onClick != null) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

@Composable
private fun SwitchRow(
    label: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                checkedThumbColor = Color.White,
            ),
        )
    }
}

// ------------------------------------------------- 二级页里的行内选择（单行） --

/** 一行的「当前值 + 点开选择」样式：值在右侧灰字，点开底部面板。 */
@Composable
private fun TextScaleChoiceRow(selected: Float, onSelect: (Float) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val label = stringResource(textScaleLabelRes(selected))
    SettingsRow(
        label = stringResource(R.string.settings_text_scale),
        value = label,
        onClick = { open = true },
    )
    if (open) {
        ChoiceSheet(
            title = stringResource(R.string.settings_text_scale),
            options = TEXT_SCALE_CHOICES.map {
                ChoiceOption(it.toString(), stringResource(textScaleLabelRes(it)))
            },
            selectedValue = selected.toString(),
            onSelect = { value -> value?.toFloatOrNull()?.let(onSelect) },
            onDismiss = { open = false },
        )
    }
}

@Composable
private fun AgentDetailChoiceRow(selected: AgentDetailLevel, onSelect: (AgentDetailLevel) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsRow(
        label = stringResource(R.string.settings_agent_detail_level),
        value = stringResource(agentDetailLevelLabelRes(selected)),
        description = stringResource(R.string.settings_agent_detail_level_description),
        onClick = { open = true },
    )
    if (open) {
        ChoiceSheet(
            title = stringResource(R.string.settings_agent_detail_level),
            options = AgentDetailLevel.entries.map {
                ChoiceOption(it.name, stringResource(agentDetailLevelLabelRes(it)))
            },
            selectedValue = selected.name,
            onSelect = { value -> AgentDetailLevel.entries.firstOrNull { it.name == value }?.let(onSelect) },
            onDismiss = { open = false },
        )
    }
}

/** 聊天背景：一行当前值 + 底部选择面板。 */

// ------------------------------------------------------------------ labels --

private val TEXT_SCALE_CHOICES = listOf(0.9f, 1f, 1.15f, 1.3f)

/**
 * Language names are shown in their own language (standard picker
 * convention), so they are string literals, not resources; only the
 * follow-system row translates with the app language.
 */
@Composable
private fun languageLabel(language: AppLanguage): String = when (language) {
    AppLanguage.SYSTEM -> stringResource(R.string.settings_language_system)
    AppLanguage.ENGLISH -> "English"
    AppLanguage.SIMPLIFIED_CHINESE -> "简体中文"
    AppLanguage.RUSSIAN -> "Русский"
}

private fun agentDetailLevelLabelRes(level: AgentDetailLevel): Int = when (level) {
    AgentDetailLevel.SUMMARY -> R.string.settings_agent_detail_summary
    AgentDetailLevel.REASONING -> R.string.settings_agent_detail_reasoning
    AgentDetailLevel.TOOLS -> R.string.settings_agent_detail_tools
    AgentDetailLevel.ALL -> R.string.settings_agent_detail_all
}

private fun themeModeLabelRes(mode: ThemeMode): Int = when (mode) {
    ThemeMode.SYSTEM -> R.string.settings_theme_system
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.DARK -> R.string.settings_theme_dark
}


private fun textScaleLabelRes(scale: Float): Int = when {
    scale < 0.95f -> R.string.settings_text_scale_small
    scale < 1.08f -> R.string.settings_text_scale_default
    scale < 1.22f -> R.string.settings_text_scale_large
    else -> R.string.settings_text_scale_largest
}
