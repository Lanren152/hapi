package app.hapi.companion.feature.settings

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.hapi.companion.BuildConfig
import app.hapi.companion.feature.newsession.NewSessionDefaults
import app.hapi.companion.feature.newsession.NewSessionLogic
import app.hapi.companion.feature.notify.ChannelImportance
import app.hapi.companion.feature.notify.ChannelStatus
import app.hapi.companion.feature.notify.LocalNotifyService
import app.hapi.companion.feature.notify.SystemChannelState
import app.hapi.companion.feature.notify.SystemChannelStatusLogic
import app.hapi.data.push.PushPayload
import app.hapi.protocol.catalog.AgentFlavor
import app.hapi.protocol.catalog.ClaudeEfforts
import app.hapi.protocol.catalog.ClaudeModels
import app.hapi.protocol.catalog.Flavors
import app.hapi.protocol.catalog.PermissionMode
import app.hapi.protocol.catalog.PermissionModes
import app.hapi.companion.ui.text.permissionModeLabel
import app.hapi.companion.R
import app.hapi.companion.feature.shared.pageTitleFocus
import app.hapi.companion.feature.shared.rememberPageTitleFocus
import app.hapi.companion.ui.components.HapiSwitchRow
import app.hapi.companion.ui.components.HapiSwitch
import app.hapi.companion.ui.components.HapiSlider
import app.hapi.companion.ui.components.hapiPageHazeSource
import app.hapi.companion.ui.components.HapiPrimaryButton
import app.hapi.companion.ui.components.ChoiceOption
import app.hapi.companion.ui.components.ChoiceRow
import app.hapi.companion.ui.components.ChoiceSheet
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.HAPI_PRESS_SCALE_LARGE
import app.hapi.companion.ui.components.hapiPressScale
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import app.hapi.companion.ui.components.HapiTabContent
import app.hapi.companion.ui.theme.GlassProbe
import app.hapi.companion.ui.theme.HapiPalette
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.previewBackground
import app.hapi.companion.ui.theme.signatureColor
import app.hapi.companion.ui.theme.hapiCardColor
import app.hapi.companion.ui.theme.hapiTopBarColors
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.hapiThemeTokens
import app.hapi.companion.ui.theme.spacing
import app.hapi.companion.ui.components.HapiOverlayScaffold
import app.hapi.companion.ui.components.HapiFloatingTopBar
import app.hapi.companion.ui.components.hapiOverlayTopBarColors
import app.hapi.companion.ui.components.HapiAlertDialog
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.protocol.wire.SUPPORTED_PROTOCOL_VERSION
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState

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
    RouteHealth(R.string.settings_network_routes),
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
    /** 共享文件卡的本地副本（2026-12-10）；并进「已下载」页。 */
    sharedFileStore: app.hapi.companion.feature.files.SharedFileStore? = null,
    /** 清理：本地副本 + 图片缓存；返回删掉的文件数。 */
    onClearMedia: suspend () -> Int = { 0 },
    /** 深链：直接打开某个二级页（目前支持 `orchestration`）。 */
    initialPage: String? = null,
    /** 自动选线路开关（2026-12-10）；测试/预览用默认值。 */
    routeAutoEnabled: Boolean = true,
    onRouteAutoChange: (Boolean) -> Unit = {},
    /** 线路自检快照（2026-12-10）；null = 测试/预览。 */
    routeHealth: app.hapi.companion.di.RouteHealth? = null,
    onRouteCheck: () -> Unit = {},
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
    val richBlocks by viewModel.richBlocks.collectAsState()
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
    val titleFocus = rememberPageTitleFocus(page)
    // 二级页返回回一级，而不是直接退出设置。
    BackHandler(enabled = page != SettingsPage.Main) { page = SettingsPage.Main }

    // 顶栏浮层（2026-11-04）：内容铺满整屏，滚动时从顶栏背后穿过去。
    HapiOverlayScaffold(
        modifier = modifier,
        floatingTopBar = true,
        topBar = {
            HapiFloatingTopBar(
                title = "",
                navigation = {
                    IconButton(onClick = { if (page == SettingsPage.Main) onBack() else page = SettingsPage.Main }) {
                        Icon(
                            painterResource(R.drawable.ic_arrow_back_stroke),
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
                titleContent = {
                    // 二级页切换时标题跟着淡换，不硬切（2026-11-04）。
                    AnimatedContent(
                        targetState = page,
                        transitionSpec = {
                            androidx.compose.animation.fadeIn(tween(Motion.Quick))
                                .togetherWith(androidx.compose.animation.fadeOut(tween(Motion.Quick)))
                        },
                        label = "settings-title",
                    ) { current ->
                        Text(
                            stringResource(current.titleRes),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier
                                .pageTitleFocus(titleFocus)
                                .semantics { heading() },
                        )
                    }
                },
            )
        },
    ) { padding ->
        // 二级页切换（2026-12-14）：同页切换角色，复用 HapiTabContent 轻位移交叉淡化。
        // 共用同一张根层天光背景与固定顶栏，严禁铺纯色或 HapiBackdrop 底板。
        val pageStates = rememberSaveableStateHolder()
        HapiTabContent(
            targetState = page,
            indexOf = { if (it == SettingsPage.Main) 0 else 1 },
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
                    sharedStore = sharedFileStore,
                    topInset = padding.calculateTopPadding(),
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (current == page) Modifier.hapiPageHazeSource() else Modifier)
                    .verticalScroll(rememberScrollState()),
            ) {
            Spacer(Modifier.height(padding.calculateTopPadding()))
            when (current) {
                SettingsPage.Main -> MainPage(                    themeLabel = stringResource(
                        R.string.settings_theme_summary,
                        stringResource(paletteLabelRes(theme.palette)),
                        stringResource(themeModeLabelRes(theme.mode)),
                    ),
                    languageValue = languageLabel(language),
                    isOwner = isOwner,
                    showFiles = mediaStore != null,
                    orchestrationSupported = isOwner && orchestrationMode != null,
                    permissionLabel = stringResource(
                        if (orchestrationMode == "inherit") R.string.settings_orchestration_inherit
                        else R.string.settings_orchestration_allow,
                    ),
                    routeHealth = routeHealth,
                    onOpen = { page = it },
                )

                SettingsPage.RouteHealth -> RouteHealthPage(
                    health = routeHealth,
                    autoEnabled = routeAutoEnabled,
                    onAutoRouteChange = onRouteAutoChange,
                    onCheck = onRouteCheck,
                )

                SettingsPage.Appearance -> {
                    // 一、全局通用外观（所有配色家族共用）
                    SettingsSection(title = stringResource(R.string.settings_palette)) {
                        SettingsBlock {
                            PaletteGrid(
                                selected = theme.palette,
                                onSelect = viewModel::setThemePalette,
                            )
                        }
                    }
                    SettingsSection(title = stringResource(R.string.settings_theme)) {
                        ThemeMode.entries.forEach { mode ->
                            ChoiceRow(
                                label = stringResource(themeModeLabelRes(mode)),
                                selected = mode == theme.mode,
                                onClick = { viewModel.setThemeMode(mode) },
                            )
                        }
                    }
                    // 聊天显示相关项（富表达输出/字号/时间/代码块）已迁到
                    // 「聊天界面」页；这里只保留配色、主题与当前家族气氛。
                    // 二、当前家族专属气氛（随所选配色家族动态切换，非琉璃家族自动隐藏星空与天光项）
                    PaletteAtmosphereSection(
                        theme = theme,
                        viewModel = viewModel,
                    )
                }

                // 「聊天界面」按用途分两组（2026-12-16）：显示 → 输入与提示音。
                // 消息显示项从「外观」迁来；过程折叠与长消息折叠固定生效，不再提供开关。
                SettingsPage.Actions -> Column {
                    SettingsSection(title = stringResource(R.string.settings_group_display)) {
                    SettingsBlock {
                    if (isOwner && richBlocks != null) {
                        HapiSwitchRow(
                            label = stringResource(R.string.settings_rich_blocks),
                            description = stringResource(R.string.settings_rich_blocks_description),
                            checked = richBlocks == true,
                            enabled = true,
                            onCheckedChange = viewModel::setRichBlocks,
                        )
                        SettingsDivider()
                    }
                    TextScaleChoiceRow(
                        selected = chatDisplay.textScale,
                        onSelect = viewModel::setTextScale,
                    )
                    SettingsDivider()
                    HapiSwitchRow(
                        label = stringResource(R.string.settings_show_timestamps),
                        description = stringResource(R.string.settings_show_timestamps_description),
                        checked = chatDisplay.showTimestamps,
                        enabled = true,
                        onCheckedChange = viewModel::setShowTimestamps,
                    )
                    SettingsDivider()
                    HapiSwitchRow(
                        label = stringResource(R.string.settings_quiet_markdown_blocks),
                        description = stringResource(R.string.settings_quiet_markdown_blocks_description),
                        checked = chatDisplay.quietMarkdownBlocks,
                        enabled = true,
                        onCheckedChange = viewModel::setQuietMarkdownBlocks,
                    )
                    SettingsDivider()
                    HapiSwitchRow(
                        label = stringResource(R.string.settings_table_preview),
                        description = stringResource(R.string.settings_table_preview_description),
                        checked = chatDisplay.tablePreview,
                        enabled = true,
                        onCheckedChange = viewModel::setTablePreview,
                    )
                    }
                    }
                    SettingsSection(title = stringResource(R.string.settings_group_input_feedback)) {
                    SettingsBlock {
                    HapiSwitchRow(
                        label = stringResource(R.string.settings_hardware_enter_sends),
                        description = stringResource(R.string.settings_hardware_enter_sends_description),
                        checked = chatDisplay.hardwareEnterSends,
                        enabled = true,
                        onCheckedChange = viewModel::setHardwareEnterSends,
                    )
                    SettingsDivider()
                    HapiSwitchRow(
                        label = stringResource(R.string.settings_send_chime),
                        description = stringResource(R.string.settings_send_chime_description),
                        checked = chatDisplay.sendChime,
                        enabled = true,
                        onCheckedChange = viewModel::setSendChime,
                    )
                    SettingsDivider()
                    HapiSwitchRow(
                        label = stringResource(R.string.settings_completion_chime),
                        description = stringResource(R.string.settings_completion_chime_description),
                        checked = chatDisplay.completionChime,
                        enabled = true,
                        onCheckedChange = viewModel::setCompletionChime,
                    )
                    }
                    }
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
                        HapiSwitchRow(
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
                        modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.lg),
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
                            HapiSwitchRow(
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
                        modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.lg),
                    )
                    if (!isClaude) {
                        Text(
                            // Antigravity（agy）的模型不在手机端选：新建表单对它不
                            // 给模型，聊天面板也不给，写「去新建表单里选」是错的
                            // （2026-12-10 曹大人指出）。
                            text = stringResource(
                                if (defaultsAgent == "agy") {
                                    R.string.settings_new_session_agy_hint
                                } else {
                                    R.string.settings_new_session_other_hint
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.xs),
                        )
                    }
                }

                SettingsPage.Sessions -> SettingsBlock {
                    HapiSwitchRow(
                        label = stringResource(R.string.settings_session_time_groups),
                        description = stringResource(R.string.settings_session_time_groups_description),
                        checked = chatDisplay.sessionTimeGroups,
                        enabled = true,
                        onCheckedChange = viewModel::setSessionTimeGroups,
                    )
                    SettingsDivider()
                    HapiSwitchRow(
                        label = stringResource(R.string.runtime_show_session_path),
                        description = stringResource(R.string.runtime_show_session_path_description),
                        checked = chatDisplay.showSessionPath,
                        enabled = true,
                        onCheckedChange = viewModel::setShowSessionPath,
                    )
                    SettingsDivider()
                    HapiSwitchRow(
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
                    HapiSwitchRow(
                        label = stringResource(R.string.settings_auto_download_files),
                        description = stringResource(R.string.settings_auto_download_files_description),
                        checked = chatDisplay.autoDownloadFiles,
                        enabled = true,
                        onCheckedChange = viewModel::setAutoDownloadFiles,
                    )
                    SettingsDivider()
                    HapiSwitchRow(
                        label = stringResource(R.string.settings_auto_download_wifi_only),
                        description = stringResource(R.string.settings_auto_download_wifi_only_description),
                        checked = chatDisplay.autoDownloadWifiOnly,
                        enabled = chatDisplay.autoDownloadFiles,
                        onCheckedChange = viewModel::setAutoDownloadWifiOnly,
                    )
                    SettingsDivider()
                    // 清理入口统一在「设置 → 用量 → 存储空间」页，和 hub sqlite 占用同屏。
                    LocalMediaSection(
                        mediaStore = mediaStore,
                        sharedStore = sharedFileStore,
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
                    // 从系统设置回来时重读渠道状态：在系统页改完渠道不会回调
                    // App，ON_RESUME 是唯一可靠的刷新点。
                    var refreshTick by remember { mutableStateOf(0) }
                    val lifecycleOwner = LocalLifecycleOwner.current
                    DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }
                    // 系统层面的总闸 + 每类渠道的状态（开/关/重要性），进页面
                    // 和从系统设置回来各读一次。
                    val systemEnabled = remember(refreshTick) {
                        NotificationManagerCompat.from(context).areNotificationsEnabled()
                    }
                    val channelStates = remember(refreshTick) {
                        notificationChannelStates(context, systemEnabled)
                    }
                    val closedChannels = channelStates.values.count { !it.enabled }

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

                    // 后台总开关（2026-11-25）：不再是「后台服务」开关——开着
                    // 服务就常开，关掉立即停服务。
                    SettingsSection(title = stringResource(R.string.settings_notify_background_section)) {
                        SettingsBlock {
                            HapiSwitchRow(
                                label = stringResource(R.string.settings_notify_background),
                                description = stringResource(R.string.settings_notify_background_master_desc),
                                checked = settings.backgroundNotifications,
                                enabled = true,
                                onCheckedChange = { enabled ->
                                    viewModel.setBackgroundNotifications(enabled)
                                    // 关掉总开关立即停服务；开启后等下次退到后台再拉起。
                                    if (!enabled) {
                                        context.stopService(Intent(context, LocalNotifyService::class.java))
                                    }
                                },
                            )
                        }
                    }

                    SettingsSection(title = stringResource(R.string.settings_notify_group_action)) {
                        SettingsBlock {
                            NotificationCategoryRow(
                                label = stringResource(R.string.settings_notify_permission),
                                description = stringResource(R.string.settings_notify_permission_desc),
                                checked = settings.permissionRequests,
                                channel = channelStates.getValue(PushPayload.CHANNEL_PERMISSION_REQUESTS),
                                onCheckedChange = viewModel::setNotifyPermissionRequests,
                                onOpenSystemChannel = {
                                    openSystemChannelSettings(
                                        context,
                                        PushPayload.CHANNEL_PERMISSION_REQUESTS,
                                    )
                                },
                            )
                            SettingsDivider()
                            NotificationCategoryRow(
                                label = stringResource(R.string.settings_notify_input),
                                description = stringResource(R.string.settings_notify_input_desc),
                                checked = settings.inputRequests,
                                channel = channelStates.getValue(PushPayload.CHANNEL_INPUT_REQUESTS),
                                onCheckedChange = viewModel::setNotifyInputRequests,
                                onOpenSystemChannel = {
                                    openSystemChannelSettings(
                                        context,
                                        PushPayload.CHANNEL_INPUT_REQUESTS,
                                    )
                                },
                            )
                        }
                    }

                    SettingsSection(title = stringResource(R.string.settings_notify_group_ready)) {
                        SettingsBlock {
                            NotificationCategoryRow(
                                label = stringResource(R.string.settings_notify_ready),
                                description = stringResource(R.string.settings_notify_ready_desc),
                                checked = settings.ready,
                                channel = channelStates.getValue(PushPayload.CHANNEL_READY),
                                onCheckedChange = viewModel::setNotifyReady,
                                onOpenSystemChannel = {
                                    openSystemChannelSettings(context, PushPayload.CHANNEL_READY)
                                },
                            )
                        }
                    }

                    SettingsSection(title = stringResource(R.string.settings_notify_group_schedule)) {
                        SettingsBlock {
                            NotificationCategoryRow(
                                label = stringResource(R.string.settings_notify_schedule),
                                description = stringResource(R.string.settings_notify_schedule_reminders_desc),
                                checked = settings.scheduleReminders,
                                channel = channelStates.getValue(PushPayload.CHANNEL_SCHEDULE_REMINDERS),
                                onCheckedChange = viewModel::setScheduleReminders,
                                onOpenSystemChannel = {
                                    openSystemChannelSettings(
                                        context,
                                        PushPayload.CHANNEL_SCHEDULE_REMINDERS,
                                    )
                                },
                            )
                            SettingsDivider()
                            NotificationCategoryRow(
                                label = stringResource(R.string.settings_notify_schedule_failures),
                                description = stringResource(R.string.settings_notify_schedule_failures_desc),
                                checked = settings.scheduleFailures,
                                channel = channelStates.getValue(PushPayload.CHANNEL_SCHEDULE_FAILURES),
                                onCheckedChange = viewModel::setScheduleFailures,
                                onOpenSystemChannel = {
                                    openSystemChannelSettings(
                                        context,
                                        PushPayload.CHANNEL_SCHEDULE_FAILURES,
                                    )
                                },
                            )
                            SettingsDivider()
                            NotificationCategoryRow(
                                label = stringResource(R.string.settings_notify_schedule_digest),
                                description = stringResource(R.string.settings_notify_schedule_digest_desc),
                                checked = settings.scheduleDigest,
                                channel = channelStates.getValue(PushPayload.CHANNEL_SCHEDULE_DIGEST),
                                onCheckedChange = viewModel::setScheduleDigest,
                                onOpenSystemChannel = {
                                    openSystemChannelSettings(
                                        context,
                                        PushPayload.CHANNEL_SCHEDULE_DIGEST,
                                    )
                                },
                            )
                        }
                    }

                    SettingsSection(title = stringResource(R.string.settings_notify_privacy)) {
                        SettingsBlock {
                            HapiSwitchRow(
                                label = stringResource(R.string.settings_notify_lock_privacy),
                                description = stringResource(R.string.settings_notify_lock_privacy_desc),
                                checked = settings.lockScreenPrivacy,
                                enabled = true,
                                onCheckedChange = viewModel::setLockScreenPrivacy,
                            )
                            SettingsDivider()
                            HapiSwitchRow(
                                label = stringResource(R.string.settings_notify_reply_preview),
                                description = stringResource(R.string.settings_notify_reply_preview_desc),
                                checked = settings.replyPreview,
                                enabled = true,
                                onCheckedChange = viewModel::setReplyPreview,
                            )
                        }
                    }

                    // 系统渠道汇总（2026-12-10）：每类渠道的开关状态原来铺在每行
                    // 下面，重复三行还挡读屏。现在只在关着时出红字，这里给一行总账。
                    SettingsSection(title = stringResource(R.string.settings_notify_channels_section)) {
                        SettingsBlock {
                            SettingsRow(
                                label = stringResource(R.string.settings_notify_channels_row),
                                value = if (closedChannels == 0) {
                                    stringResource(R.string.settings_notify_channels_all_on)
                                } else {
                                    stringResource(R.string.settings_notify_channels_closed, closedChannels)
                                },
                                onClick = { openSystemNotificationSettings(context) },
                                testTag = "settings-notify-channel-summary",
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

                SettingsPage.About -> {
                    SettingsBlock {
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
                        app.hapi.companion.ui.components.PrivacyPolicyLink()
                    }
                    // 开发诊断统一收口（V3）：玻璃管线探针与滑动诊断日志仅在调试包露出。
                    if (BuildConfig.DEBUG) {
                        DevDiagnosticsSection(context = context)
                    }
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
        HapiAlertDialog(
            onDismissRequest = { showOrchestrationInfo = false },
            title = { Text(stringResource(R.string.settings_orchestration_what)) },
            text = { Text(stringResource(R.string.settings_orchestration_what_body)) },
            confirmButton = {
                HapiTextButton(onClick = { showOrchestrationInfo = false }) {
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
    /** 线路自检快照；入口行显示当前线路。 */
    routeHealth: app.hapi.companion.di.RouteHealth?,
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
        // 组名和行名不能同名（2026-11-06）：两个「子会话」叠在一起，层级读不出来。
        SettingsSection(title = stringResource(R.string.settings_section_orchestration_group)) {
            SettingsRow(
                label = stringResource(R.string.settings_section_orchestration),
                value = permissionLabel,
                onClick = { onOpen(SettingsPage.Orchestration) },
                testTag = "settings-page-orchestration",
            )
        }
    }
    SettingsSection(title = stringResource(R.string.settings_group_general)) {
        // 网络与线路（2026-12-16）：自动选线路开关与线路自检合并进同一页，
        // 主页面只留一个入口，右侧显示当前线路。
        SettingsRow(
            label = stringResource(R.string.settings_network_routes),
            value = routeHealth?.activeOrigin?.let(::routeDisplayOrigin).orEmpty(),
            onClick = { onOpen(SettingsPage.RouteHealth) },
            testTag = "settings-page-route-health",
        )
        SettingsDivider()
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

/** 跳到某一条系统渠道的设置页；ROM 不认时退回 App 通知页。 */
private fun openSystemChannelSettings(context: Context, channelId: String) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
        .onFailure { openSystemNotificationSettings(context) }
}

/** 设置页里带系统渠道状态的六类通知渠道。 */
private val NOTIFICATION_CATEGORY_CHANNELS = listOf(
    PushPayload.CHANNEL_PERMISSION_REQUESTS,
    PushPayload.CHANNEL_INPUT_REQUESTS,
    PushPayload.CHANNEL_READY,
    PushPayload.CHANNEL_SCHEDULE_REMINDERS,
    PushPayload.CHANNEL_SCHEDULE_FAILURES,
    PushPayload.CHANNEL_SCHEDULE_DIGEST,
)

/** 一次读齐六条渠道的系统状态（渠道没建出来时 status = MISSING）。 */
private fun notificationChannelStates(
    context: Context,
    appEnabled: Boolean,
): Map<String, SystemChannelState> {
    val manager = context.getSystemService(NotificationManager::class.java)
    return NOTIFICATION_CATEGORY_CHANNELS.associateWith { channelId ->
        SystemChannelStatusLogic.from(appEnabled, manager?.getNotificationChannel(channelId)?.importance)
    }
}

@Composable
private fun importanceLabel(importance: ChannelImportance): String = stringResource(
    when (importance) {
        ChannelImportance.HIGH -> R.string.notify_importance_high
        ChannelImportance.DEFAULT -> R.string.notify_importance_default
        ChannelImportance.LOW -> R.string.notify_importance_low
        ChannelImportance.MIN -> R.string.notify_importance_min
        ChannelImportance.UNKNOWN -> R.string.notify_importance_unknown
    },
)

/**
 * 通知分类行（2026-11-25）：App 开关 + 系统渠道状态。
 *
 * 系统渠道关掉后，App 开关没有意义：整行变成去系统设置的入口，行下方的
 * 状态文字（开/关/重要性）也一直可点，直达该渠道的系统设置页。
 */
@Composable
private fun NotificationCategoryRow(
    label: String,
    description: String,
    checked: Boolean,
    channel: SystemChannelState,
    onCheckedChange: (Boolean) -> Unit,
    onOpenSystemChannel: () -> Unit,
) {
    val systemReady = channel.enabled
    val statusText = when (channel.status) {
        ChannelStatus.ON -> stringResource(
            R.string.notify_channel_status_on,
            importanceLabel(channel.importance),
        )
        ChannelStatus.OFF -> stringResource(R.string.notify_channel_status_off)
        ChannelStatus.MISSING -> stringResource(R.string.notify_channel_status_missing)
    }
    val openLabel = stringResource(R.string.notify_channel_open_a11y)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (systemReady) {
                        Modifier.toggleable(
                            value = checked,
                            role = Role.Switch,
                            onValueChange = onCheckedChange,
                        )
                    } else {
                        Modifier.clickable(onClick = onOpenSystemChannel)
                    },
                )
                .clearAndSetSemantics {
                    contentDescription = if (systemReady) {
                        "$label，$description"
                    } else {
                        "$label，$description，$statusText"
                    }
                    if (systemReady) {
                        role = Role.Switch
                        toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
                        onClick {
                            onCheckedChange(!checked)
                            true
                        }
                    } else {
                        role = Role.Button
                        onClick {
                            onOpenSystemChannel()
                            true
                        }
                    }
                }
                .padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = label, style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = MaterialTheme.spacing.xxs),
                )
            }
            Spacer(Modifier.width(12.dp))
            HapiSwitch(
                checked = checked,
                onCheckedChange = null,
                enabled = systemReady,
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
        // 渠道关着才出这一行（2026-12-10）：开着时每行底下重复「系统渠道：已开启」
        // 纯属噪音，读屏还要多停一次。关着时红字可直接跳系统设置。
        if (!systemReady) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenSystemChannel)
                    .heightIn(min = 44.dp)
                    .clearAndSetSemantics {
                        contentDescription = "$statusText，$openLabel"
                        role = Role.Button
                        onClick {
                            onOpenSystemChannel()
                            true
                        }
                    }
                    .padding(
                        start = MaterialTheme.spacing.xxxl,
                        end = MaterialTheme.spacing.xxxl,
                        bottom = MaterialTheme.spacing.lg,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .padding(start = MaterialTheme.spacing.xs)
                        .size(16.dp),
                )
            }
        }
    }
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
    sharedStore: app.hapi.companion.feature.files.SharedFileStore? = null,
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
        sharedStore,
        refreshKey,
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val media = mediaStore.stats()
            val shared = sharedStore?.list().orEmpty()
            app.hapi.companion.feature.files.DownloadedMediaStore.Stats(
                count = media.count + shared.size,
                bytes = media.bytes + shared.sumOf { it.sizeBytes },
            )
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.settings_local_media_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.lg),
        )
        val current = stats
        if (current == null) {
            Text(
                text = stringResource(R.string.settings_local_media_usage),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.xxl),
            )
        } else if (current.count == 0) {
            Text(
                text = stringResource(R.string.settings_local_media_empty),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.xxl),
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
        HapiAlertDialog(
            onDismissRequest = { confirmOpen = false },
            title = { Text(stringResource(R.string.settings_local_media_clear_confirm_title)) },
            text = { Text(stringResource(R.string.settings_local_media_clear_confirm_body)) },
            confirmButton = {
                HapiTextButton(onClick = {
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
                HapiTextButton(onClick = { confirmOpen = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

/**
 * 线路自检（2026-12-10）：当前线路、各线最近延迟、上次切换原因一页看完。
 *
 * 用户不用复现场景——出问题就进这页截图。文案全部是可读句子，不画图表。
 */
@Composable
private fun RouteHealthPage(
    health: app.hapi.companion.di.RouteHealth?,
    autoEnabled: Boolean,
    onAutoRouteChange: (Boolean) -> Unit,
    onCheck: () -> Unit,
) {
    val timeFormat = remember { java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()) }
    // 「网络与线路」页（2026-12-16）：自动选线路开关从一级页挪进来，和自检
    // 快照放同一页；开关在第一位，下面才是当前线路/上次检测/结论。
    SettingsSection(title = stringResource(R.string.settings_route_health)) {
        HapiSwitchRow(
            label = stringResource(R.string.settings_route_auto),
            description = stringResource(R.string.settings_route_auto_description),
            checked = autoEnabled,
            enabled = true,
            onCheckedChange = onAutoRouteChange,
        )
        SettingsDivider()
        SettingsRow(
            label = stringResource(R.string.route_health_active),
            value = health?.activeOrigin?.let(::routeDisplayOrigin)
                ?: stringResource(R.string.route_health_none),
        )
        SettingsDivider()
        SettingsRow(
            label = stringResource(R.string.route_health_last_round),
            value = health?.lastRoundAtMs
                ?.let { timeFormat.format(java.util.Date(it)) }
                ?: stringResource(R.string.route_health_none),
        )
        SettingsDivider()
        SettingsRow(
            label = stringResource(R.string.route_health_last_decision),
            value = when (health?.lastDecision) {
                app.hapi.data.route.RouteDecision.STAY -> stringResource(R.string.route_health_decision_stay)
                app.hapi.data.route.RouteDecision.SPEED_SWITCH -> stringResource(R.string.route_health_decision_speed)
                app.hapi.data.route.RouteDecision.FAILOVER -> stringResource(R.string.route_health_decision_failover)
                null -> stringResource(R.string.route_health_none)
            },
        )
    }

    val switchedAt = health?.lastSwitchAtMs
    if (switchedAt != null) {
        val from = health.lastSwitchFrom?.let(::routeDisplayOrigin).orEmpty()
        val to = health.lastSwitchTo?.let(::routeDisplayOrigin).orEmpty()
        val reason = when (health.lastSwitchReason) {
            app.hapi.data.route.RouteDecision.SPEED_SWITCH -> stringResource(R.string.route_health_decision_speed)
            app.hapi.data.route.RouteDecision.FAILOVER -> stringResource(R.string.route_health_decision_failover)
            else -> stringResource(R.string.route_health_none)
        }
        SettingsSection(title = stringResource(R.string.route_health_last_switch)) {
            SettingsRow(
                label = timeFormat.format(java.util.Date(switchedAt)),
                value = "$from → $to · $reason",
            )
        }
    }

    SettingsSection(title = stringResource(R.string.route_health_routes)) {
        val entries = health?.entries.orEmpty()
        if (entries.isEmpty()) {
            SettingsRow(label = stringResource(R.string.route_health_no_routes), value = "")
        } else {
            entries.forEachIndexed { index, entry ->
                if (index > 0) SettingsDivider()
                val cls = stringResource(
                    when (entry.routeClass) {
                        app.hapi.data.route.RouteClass.LAN -> R.string.route_health_class_lan
                        app.hapi.data.route.RouteClass.OVERLAY -> R.string.route_health_class_overlay
                        app.hapi.data.route.RouteClass.PUBLIC -> R.string.route_health_class_public
                    },
                )
                val median = entry.medianMs
                val value = when {
                    median == null -> stringResource(R.string.route_health_unreachable)
                    entry.isActive -> stringResource(R.string.route_health_current_value, median)
                    else -> stringResource(R.string.route_health_other_value, median)
                }
                SettingsRow(label = "${routeDisplayOrigin(entry.origin)} · $cls", value = value)
            }
        }
    }

    HapiPrimaryButton(
        text = stringResource(R.string.route_health_check),
        onClick = onCheck,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.lg),
    )
}

/** `https://host:port` → `host:port`（自检页不显示协议）。 */
private fun routeDisplayOrigin(origin: String): String = origin.substringAfter("://").trimEnd('/')

/**
 * 当前配色家族的专属气氛区（V3）：
 * 仅在选中「琉璃」时展开夜空五通道独立开关与天光时刻控制；其他三套皮肤只保留各自的背景流动开关。
 */
@Composable
private fun PaletteAtmosphereSection(
    theme: ThemeSettings,
    viewModel: SettingsViewModel,
) {
    val sectionTitleRes = when (theme.palette) {
        HapiPalette.GRAPHITE -> R.string.settings_atmosphere_graphite
        HapiPalette.STUDY -> R.string.settings_atmosphere_study
        HapiPalette.SKY -> R.string.settings_atmosphere_sky
        HapiPalette.OBSIDIAN -> R.string.settings_atmosphere_obsidian
    }
    val motionDescRes = when (theme.palette) {
        HapiPalette.GRAPHITE -> R.string.settings_ambient_motion_description
        HapiPalette.STUDY -> R.string.settings_ambient_motion_study_desc
        HapiPalette.SKY -> R.string.settings_ambient_motion_sky_desc
        HapiPalette.OBSIDIAN -> R.string.settings_ambient_motion_obsidian_desc
    }
    SettingsSection(title = stringResource(sectionTitleRes)) {
        SettingsBlock {
            HapiSwitchRow(
                label = stringResource(R.string.settings_ambient_motion),
                description = stringResource(motionDescRes),
                checked = theme.ambientMotion,
                enabled = true,
                onCheckedChange = viewModel::setAmbientMotion,
            )
            AnimatedVisibility(
                visible = theme.palette == HapiPalette.GRAPHITE,
                enter = Motion.bannerEnter,
                exit = Motion.bannerExit,
            ) {
                Column {
                    SettingsDivider()
                    Text(
                        text = stringResource(R.string.settings_night_glow),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            start = MaterialTheme.spacing.xxxl,
                            end = MaterialTheme.spacing.xxxl,
                            top = MaterialTheme.spacing.lg,
                            bottom = MaterialTheme.spacing.xs,
                        ),
                    )
                    NightGlowMode.entries.forEach { glow ->
                        ChoiceRow(
                            label = stringResource(nightGlowLabelRes(glow)),
                            selected = glow == theme.nightGlow,
                            onClick = { viewModel.setNightGlow(glow) },
                        )
                    }
                    AnimatedVisibility(
                        visible = theme.nightGlow != NightGlowMode.OFF,
                        enter = Motion.bannerEnter,
                        exit = Motion.bannerExit,
                    ) {
                        Column {
                            SettingsDivider()
                            HapiSwitchRow(
                                label = stringResource(R.string.settings_sky_stars),
                                description = stringResource(R.string.settings_sky_stars_desc),
                                checked = theme.skyStarsEnabled,
                                enabled = true,
                                onCheckedChange = viewModel::setSkyStarsEnabled,
                            )
                            SettingsDivider()
                            HapiSwitchRow(
                                label = stringResource(R.string.settings_sky_dipper),
                                description = stringResource(R.string.settings_sky_dipper_desc),
                                checked = theme.skyDipperEnabled,
                                enabled = true,
                                onCheckedChange = viewModel::setSkyDipperEnabled,
                            )
                            SettingsDivider()
                            HapiSwitchRow(
                                label = stringResource(R.string.settings_sky_nebula),
                                description = stringResource(R.string.settings_sky_nebula_desc),
                                checked = theme.skyNebulaEnabled,
                                enabled = true,
                                onCheckedChange = viewModel::setSkyNebulaEnabled,
                            )
                            SettingsDivider()
                            HapiSwitchRow(
                                label = stringResource(R.string.settings_sky_meteor),
                                description = stringResource(R.string.settings_sky_meteor_desc),
                                checked = theme.skyMeteorEnabled,
                                enabled = true,
                                onCheckedChange = viewModel::setSkyMeteorEnabled,
                            )
                            SettingsDivider()
                            HapiSwitchRow(
                                label = stringResource(R.string.settings_sky_candle),
                                description = stringResource(R.string.settings_sky_candle_desc),
                                checked = theme.skyCandleEnabled,
                                enabled = true,
                                onCheckedChange = viewModel::setSkyCandleEnabled,
                            )
                        }
                    }
                    SettingsDivider()
                    SkyTimeControl(
                        current = theme.debugDayHour,
                        onSet = viewModel::setDebugDayHour,
                    )
                }
            }
        }
    }
}

/**
 * 天光时刻控制（V3 正式版）：
 * 5 颗紧凑胶囊（随时间 / 清晨 / 正午 / 黄昏 / 深夜）；选中某时段后展开无级滑块微调分钟。
 */
@Composable
private fun SkyTimeControl(current: Float?, onSet: (Float?) -> Unit) {
    var draft by remember(current) { mutableStateOf(current ?: 22.5f) }
    val statusText = if (current == null) {
        stringResource(R.string.settings_sky_time_following)
    } else {
        stringResource(R.string.settings_sky_time_fixed, formatDebugHour(draft))
    }
    val presets: List<Pair<Int, Float?>> = listOf(
        R.string.settings_time_preset_auto to null,
        R.string.settings_time_preset_morning to 7.5f,
        R.string.settings_time_preset_noon to 12.5f,
        R.string.settings_time_preset_dusk to 18.8f,
        R.string.settings_time_preset_night to 22.5f,
    )
    Column(
        modifier = Modifier.padding(
            horizontal = MaterialTheme.spacing.xxxl,
            vertical = MaterialTheme.spacing.lg,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.settings_sky_time),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = statusText,
                style = app.hapi.companion.ui.theme.HapiTypography.monoLabel().let {
                    with(app.hapi.companion.ui.theme.HapiTypography) { it.tabular() }
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = MaterialTheme.spacing.md),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xs),
        ) {
            presets.forEach { (titleRes, hour) ->
                val active = if (hour == null) {
                    current == null
                } else {
                    current != null && kotlin.math.abs(current - hour) < 0.3f
                }
                app.hapi.companion.ui.components.HapiFilterChip(
                    selected = active,
                    onClick = {
                        if (hour != null) draft = hour
                        onSet(hour)
                    },
                    label = {
                        Text(
                            text = stringResource(titleRes),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        AnimatedVisibility(
            visible = current != null,
            enter = Motion.bannerEnter,
            exit = Motion.bannerExit,
        ) {
            HapiSlider(
                value = draft,
                onValueChange = { draft = it },
                valueRange = 0f..24f,
                onValueChangeFinished = { onSet(draft) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = MaterialTheme.spacing.sm),
            )
        }
    }
}

/**
 * 开发诊断统一卡片（V3）：收口玻璃管线探针与滑动诊断日志，仅在调试包「关于」底部露出。
 */
@Composable
private fun DevDiagnosticsSection(context: Context) {
    val mode = GlassProbe.mode
    val probeChoices = listOf(
        R.string.settings_glass_probe_off to GlassProbe.MODE_OFF,
        R.string.settings_glass_probe_passthrough to GlassProbe.MODE_PASSTHROUGH,
        R.string.settings_glass_probe_invert to GlassProbe.MODE_SHIFT,
    )
    SettingsSection(title = stringResource(R.string.settings_dev_diagnostics)) {
        SettingsBlock {
            Column(
                modifier = Modifier.padding(
                    horizontal = MaterialTheme.spacing.xxxl,
                    vertical = MaterialTheme.spacing.lg,
                ),
            ) {
                Text(
                    text = GlassProbe.summary(),
                    style = app.hapi.companion.ui.theme.HapiTypography.monoSmall(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.settings_glass_probe_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        top = MaterialTheme.spacing.lg,
                        bottom = MaterialTheme.spacing.xs,
                    ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
                ) {
                    probeChoices.forEach { (titleRes, value) ->
                        app.hapi.companion.ui.components.HapiFilterChip(
                            selected = mode == value,
                            onClick = { GlassProbe.selectMode(value) },
                            label = {
                                Text(
                                    text = stringResource(titleRes),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            SettingsDivider()
            HapiSwitchRow(
                label = stringResource(R.string.settings_glass_mask_debug),
                description = stringResource(R.string.settings_glass_mask_debug_desc),
                checked = GlassProbe.maskDebug,
                enabled = true,
                onCheckedChange = { GlassProbe.useMaskDebug(it) },
            )
            SettingsDivider()
            SettingsRow(
                label = stringResource(R.string.settings_export_diagnostics),
                description = stringResource(R.string.settings_export_diagnostics_desc),
                onClick = { shareDiagnostics(context) },
            )
        }
    }
}

private fun formatDebugHour(hour: Float): String {
    val totalMinutes = (hour * 60f).roundToInt().coerceIn(0, 24 * 60)
    return "%02d:%02d".format(totalMinutes / 60, totalMinutes % 60)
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
                .padding(start = MaterialTheme.spacing.xxxl, top = MaterialTheme.spacing.section, bottom = MaterialTheme.spacing.md)
                .semantics { heading() },
        )
        SettingsBlock(content = content)
    }
}

/** 通栏白块（无标题）——二级页直接用。仅保留上下 0.5dp 细线，去掉左右贴屏边防滚动白闪。 */
@Composable
private fun SettingsBlock(content: @Composable () -> Unit) {
    PlainSurface(
        // 升级主题下是半透明的，页面渐变和光晕能透一点上来；经典主题原样实色。
        color = hapiCardColor(MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            content()
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun SettingsDivider() {
    // 微信式：分隔线从文字左边缘起、右侧通到屏幕边。
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant,
        // 和文字左缘同一条线（2026-11-06）：原来 16，文字 20，差 4dp 看着像歪了。
        modifier = Modifier.padding(start = MaterialTheme.spacing.xxxl),
    )
}

@Composable
internal fun SettingsRow(
    label: String,
    value: String? = null,
    description: String? = null,
    onClick: (() -> Unit)? = null,
    testTag: String? = null,
) {
    val spoken = listOfNotNull(label, description, value).joinToString("，")
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let {
                if (onClick != null) {
                    it
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = onClick,
                        )
                        .hapiPressScale(interaction, pressedScale = HAPI_PRESS_SCALE_LARGE)
                } else {
                    it
                }
            }
            .clearAndSetSemantics {
                contentDescription = spoken
                if (onClick != null) {
                    role = Role.Button
                    onClick {
                        onClick()
                        true
                    }
                }
            }
            .let { if (testTag != null) it.testTag(testTag) else it }
            .padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.xxl),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = MaterialTheme.spacing.xxs),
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
                modifier = Modifier.padding(start = MaterialTheme.spacing.xl),
            )
        }
        if (onClick != null) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(start = MaterialTheme.spacing.sm),
            )
        }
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

private fun themeModeLabelRes(mode: ThemeMode): Int = when (mode) {
    ThemeMode.SYSTEM -> R.string.settings_theme_system
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.DARK -> R.string.settings_theme_dark
}

private fun nightGlowLabelRes(mode: NightGlowMode): Int = when (mode) {
    NightGlowMode.NIGHT_DARK -> R.string.settings_night_glow_night_dark
    NightGlowMode.DARK_ALWAYS -> R.string.settings_night_glow_dark_always
    NightGlowMode.OFF -> R.string.settings_night_glow_off
}

private fun paletteLabelRes(palette: HapiPalette): Int = when (palette) {
    HapiPalette.GRAPHITE -> R.string.settings_palette_graphite
    HapiPalette.STUDY -> R.string.settings_palette_study
    HapiPalette.SKY -> R.string.settings_palette_sky
    HapiPalette.OBSIDIAN -> R.string.settings_palette_obsidian
}

/**
 * 四套配色并排（2026-12-13）：每格一张小屋缩略图 + 名字。
 * 选中用「2dp 主色环 + 名字加粗」表达（跟选择行同一套语言，不铺底色）。
 * 整格是读屏的一个焦点，`selectable` 负责播报「已选中 / 未选中」。
 */
@Composable
private fun PaletteGrid(selected: HapiPalette, onSelect: (HapiPalette) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.lg, vertical = MaterialTheme.spacing.md),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
    ) {
        HapiPalette.entries.forEach { palette ->
            val checked = palette == selected
            val interaction = remember { MutableInteractionSource() }
            val cellShape = RoundedCornerShape(MaterialTheme.radii.small)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(cellShape)
                    .selectable(
                        selected = checked,
                        interactionSource = interaction,
                        indication = null,
                        onClick = { onSelect(palette) },
                    )
                    .hapiPressScale(interaction, glowShape = cellShape)
                    .padding(vertical = 6.dp, horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PaletteThumb(
                    palette = palette,
                    selected = checked,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(paletteLabelRes(palette)),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (checked) FontWeight.SemiBold else null,
                    color = if (checked) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 配色缩略图（2026-12-09）：画一间小屋子——底色、Agent 卡片、用户气泡、签名色。
 *  纯装饰，读屏只读格子标题与选中态。 */
@Composable
private fun PaletteThumb(
    palette: HapiPalette,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val scheme = hapiThemeTokens(palette, dark).scheme
    val shape = RoundedCornerShape(10.dp)
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 2.dp else 0.5.dp,
        animationSpec = Motion.Springs.snappy(),
        label = "palette-thumb-border-width",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = Motion.effects(Motion.Quick),
        label = "palette-thumb-border-color",
    )
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(shape)
            .background(palette.previewBackground(dark))
            // 四格并排没有放勾的位置：选中态就是一圈 2dp 主色环。
            .border(borderWidth, borderColor, shape)
            .clearAndSetSemantics { },
    ) {
        // 用户气泡（右上，家族签名色的浅层）
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(5.dp)
                .size(width = 20.dp, height = 8.dp)
                .background(scheme.primaryContainer, RoundedCornerShape(4.dp)),
        )
        // Agent 卡片 + 两行字（左下）
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(5.dp)
                .fillMaxWidth(0.72f)
                .background(scheme.surfaceContainerHigh, RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 3.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(
                Modifier.fillMaxWidth().height(2.dp)
                    .background(scheme.onSurfaceVariant.copy(alpha = 0.45f), RoundedCornerShape(1.dp)),
            )
            Box(
                Modifier.fillMaxWidth(0.6f).height(2.dp)
                    .background(scheme.onSurfaceVariant.copy(alpha = 0.28f), RoundedCornerShape(1.dp)),
            )
        }
        // 签名色点（右下）：这间屋子的动作色
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(5.dp)
                .size(7.dp)
                .background(palette.signatureColor(dark), CircleShape),
        )
    }
}


private fun textScaleLabelRes(scale: Float): Int = when {
    scale < 0.95f -> R.string.settings_text_scale_small
    scale < 1.08f -> R.string.settings_text_scale_default
    scale < 1.22f -> R.string.settings_text_scale_large
    else -> R.string.settings_text_scale_largest
}
