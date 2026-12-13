package app.hapi.companion.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import app.hapi.companion.ui.components.HapiModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.components.A11yCacheRepair
import app.hapi.companion.feature.shared.QuotaWindowProgress
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.text.catalogDefaultLabel
import app.hapi.companion.ui.text.CatalogDefaultKind
import app.hapi.companion.ui.text.effortLabel
import app.hapi.companion.ui.text.permissionModeLabel
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.ui.theme.hapi
import app.hapi.protocol.catalog.CursorModelCatalog
import app.hapi.protocol.catalog.CursorModelGroup
import app.hapi.protocol.catalog.ModelCatalog
import app.hapi.protocol.catalog.PermissionMode
import app.hapi.protocol.catalog.PermissionModes
import app.hapi.protocol.catalog.PermissionModeTone
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import app.hapi.companion.ui.theme.Motion
import app.hapi.protocol.wire.ProviderUsageWindow

/**
 * 会话设置面板（2026-11-29 定稿）：**三排同构——模型 / 思考强度 / 权限模式**。
 *
 * 历史：2026-10-09 曾做成三栏并排；2026-11-29 曹大人指出「上面一个、下面两个」
 * 的 1+2 布局看着乱，改为三排整行入口，点开哪排在下面就地展开，一次只开一排。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionConfigSheet(
    config: SessionConfigUi,
    onDismiss: () -> Unit,
    onSetPermissionMode: (PermissionMode) -> Unit,
    onSetModel: (String?) -> Unit,
    onSetEffort: (String?) -> Unit,
    onLoadModelOptions: () -> Unit,
    onRefreshUsage: () -> Unit,
) {
    LaunchedEffect(Unit) { onLoadModelOptions() }

    HapiModalBottomSheet(
        onDismissRequest = onDismiss,
        // 英文界面下「Drag handle」的描述来自依赖库打包的 values-en-rXC 伪本地化资源，
        // 前面带一长串 U+200E/U+200F（巡检 2026-11-23）。拖动条本身没有可执行动作，
        // 清掉语义即可；关闭仍走遮罩、返回键和下滑手势。
        dragHandle = {
            BottomSheetDefaults.DragHandle(modifier = Modifier.clearAndSetSemantics {})
        },
    ) {
        A11yCacheRepair()
        SessionConfigSheetContent(
            config = config,
            onSetPermissionMode = onSetPermissionMode,
            onSetModel = onSetModel,
            onSetEffort = onSetEffort,
            onRefreshUsage = onRefreshUsage,
        )
    }
}

private const val SECTION_NONE = 0
private const val SECTION_MODEL = 1
private const val SECTION_EFFORT = 2
private const val SECTION_PERMISSION = 3
private const val SECTION_USAGE = 4

@Composable
internal fun SessionConfigSheetContent(
    config: SessionConfigUi,
    onSetPermissionMode: (PermissionMode) -> Unit,
    onSetModel: (String?) -> Unit,
    onSetEffort: (String?) -> Unit,
    onRefreshUsage: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
    ) {
        if (!config.active) {
            Notice(stringResource(R.string.chat_config_offline_note))
        } else if (config.controlledByUser) {
            Notice(stringResource(R.string.chat_config_terminal_note))
        }

        // 三排同构（2026-11-29 曹大人）：模型 / 思考强度 / 权限模式各占整行，
        // 点开哪排哪排在下方就地展开，一次只开一排。
        var openSection by rememberSaveable { mutableStateOf(SECTION_NONE) }
        val modelOptions = config.modelOptions
        val cursorGroups = config.cursorModelGroups
        val modelsReady = !modelOptions.isNullOrEmpty() || cursorGroups != null
        val modelNote = modelCatalogNote(config)
        val currentModel = normalizedCurrentModel(config)
        val cursorLabel = cursorGroups?.let { groups ->
            groups.firstNotNullOfOrNull { group ->
                group.variants.firstOrNull { it.value == currentModel }?.label
                    ?: group.base.takeIf { group.holds(currentModel) }
            }
        }
        val currentLabel = modelOptions?.firstOrNull { it.value == currentModel }
            ?.let { option ->
                option.value?.let { option.label }
                    ?: catalogDefaultLabel(CatalogDefaultKind.Model)
            }
            ?: cursorLabel
            ?: currentModel
            ?: catalogDefaultLabel(CatalogDefaultKind.Model)

        val effortOptions = config.effortOptions.orEmpty()
        val currentEffort = normalizedCurrentEffort(config)
        val currentEffortLabel = effortOptions.firstOrNull { it.value == currentEffort }
            ?.let { effortLabel(it.value, it.label) ?: catalogDefaultLabel(CatalogDefaultKind.Effort) }
            ?: catalogDefaultLabel(CatalogDefaultKind.Effort)

        val permissionModes = config.permissionModes
        val currentPermission = config.permissionMode ?: PermissionMode.Default.wireId
        val currentPermissionLabel = permissionModes.firstOrNull { it.wireId == currentPermission }
            ?.let { permissionModeLabel(it) }
            ?: currentPermission

        ConfigPickerRow(
            title = stringResource(R.string.chat_config_model),
            value = currentLabel,
            note = modelNote,
            enabled = modelsReady,
            expanded = openSection == SECTION_MODEL,
            onClick = {
                openSection = if (openSection == SECTION_MODEL) SECTION_NONE else SECTION_MODEL
            },
        )
        // V2 §P1.5：展开/收起走高度弹簧，不再瞬间弹出（旧版是 if 直接插入）。
        AnimatedVisibility(
            visible = openSection == SECTION_MODEL && modelsReady,
            enter = expandVertically(Motion.Springs.smooth<IntSize>()) +
                fadeIn(Motion.effects(Motion.Quick)),
            exit = shrinkVertically(Motion.Springs.smooth<IntSize>()) +
                fadeOut(Motion.effects(Motion.Quick)),
        ) {
            ConfigOptions {
                if (cursorGroups != null) {
                    CursorModelChoices(
                        groups = cursorGroups,
                        model = currentModel,
                        onSetModel = onSetModel,
                        onPicked = { openSection = SECTION_NONE },
                    )
                } else {
                    modelOptions?.forEach { option ->
                        ColumnChoice(
                            label = option.value?.let { option.label }
                                ?: catalogDefaultLabel(CatalogDefaultKind.Model),
                            selected = option.value == currentModel,
                            onClick = {
                                onSetModel(option.value)
                                openSection = SECTION_NONE
                            },
                        )
                    }
                }
            }
        }

        if (effortOptions.isNotEmpty()) {
            ConfigPickerRow(
                title = stringResource(R.string.chat_config_effort),
                value = currentEffortLabel,
                note = null,
                expanded = openSection == SECTION_EFFORT,
                onClick = {
                    openSection = if (openSection == SECTION_EFFORT) SECTION_NONE else SECTION_EFFORT
                },
            )
            AnimatedVisibility(
                visible = openSection == SECTION_EFFORT,
                enter = expandVertically(Motion.Springs.smooth<IntSize>()) +
                    fadeIn(Motion.effects(Motion.Quick)),
                exit = shrinkVertically(Motion.Springs.smooth<IntSize>()) +
                    fadeOut(Motion.effects(Motion.Quick)),
            ) {
                ConfigOptions {
                    effortOptions.forEach { option ->
                        ColumnChoice(
                            label = effortLabel(option.value, option.label)
                                ?: catalogDefaultLabel(CatalogDefaultKind.Effort),
                            selected = option.value == currentEffort,
                            onClick = {
                                onSetEffort(option.value)
                                openSection = SECTION_NONE
                            },
                        )
                    }
                }
            }
        }

        if (permissionModes.isNotEmpty()) {
            ConfigPickerRow(
                title = stringResource(R.string.chat_config_permission_mode),
                value = currentPermissionLabel,
                note = null,
                expanded = openSection == SECTION_PERMISSION,
                onClick = {
                    openSection = if (openSection == SECTION_PERMISSION) SECTION_NONE else SECTION_PERMISSION
                },
            )
            AnimatedVisibility(
                visible = openSection == SECTION_PERMISSION,
                enter = expandVertically(Motion.Springs.smooth<IntSize>()) +
                    fadeIn(Motion.effects(Motion.Quick)),
                exit = shrinkVertically(Motion.Springs.smooth<IntSize>()) +
                    fadeOut(Motion.effects(Motion.Quick)),
            ) {
                ConfigOptions {
                    permissionModes.forEach { mode ->
                        ColumnChoice(
                            label = permissionModeLabel(mode),
                            selected = mode.wireId == currentPermission,
                            tone = mode.tone,
                            onClick = {
                                onSetPermissionMode(mode)
                                openSection = SECTION_NONE
                            },
                        )
                    }
                }
            }
        }

        // 额度（2026-12-05）：默认显示 5 小时，点开展开全部窗口。
        // 配置了 provider 但这次没读出来时保留一排「读取失败 / 点按重试」，
        // 不再整排消失（2026-12-05 曹大人：经常不出现，要手动刷新）。
        val usage = config.providerUsage
        val usageWindows = (usage as? ProviderUsageState.Loaded)?.windows.orEmpty()
        val failed = usage as? ProviderUsageState.Unavailable
        val failedConfigured = failed != null &&
            (failed.reason == "auth-failed" || failed.reason == "unavailable")
        if (usage is ProviderUsageState.Loaded && usageWindows.isNotEmpty()) {
            val headline = usageWindows.firstOrNull { it.id == "5h" || it.id == "rolling" }
                ?: usageWindows.first()
            ConfigPickerRow(
                title = stringResource(R.string.chat_config_quota),
                value = usageWindowLabel(headline),
                note = usage.providerName,
                expanded = openSection == SECTION_USAGE,
                onClick = {
                    openSection = if (openSection == SECTION_USAGE) SECTION_NONE else SECTION_USAGE
                },
            )
            AnimatedVisibility(
                visible = openSection == SECTION_USAGE,
                enter = expandVertically(Motion.Springs.smooth<IntSize>()) +
                    fadeIn(Motion.effects(Motion.Quick)),
                exit = shrinkVertically(Motion.Springs.smooth<IntSize>()) +
                    fadeOut(Motion.effects(Motion.Quick)),
            ) {
                ConfigOptions {
                    UsageRefreshRow(onRefresh = onRefreshUsage)
                    usageWindows.forEach { window ->
                        UsageWindowRow(window)
                    }
                }
            }
        } else if (failedConfigured) {
            UsageRetryRow(note = failed.providerName, onRefresh = onRefreshUsage)
        }

    }
}

/** 「5 小时 剩余 86%」/「余额 $12.34」——没有数字时只报窗口名。 */
private fun usageWindowLabel(window: ProviderUsageWindow): String {
    val percent = window.remainingPercent
    val amount = window.remainingText
    return when {
        percent != null -> "${window.label} 剩余 ${formatPercent(percent)}"
        !amount.isNullOrBlank() -> "${window.label} $amount"
        else -> window.label
    }
}

private fun formatPercent(value: Double): String {
    val rounded = kotlin.math.round(value).toInt()
    return "$rounded%"
}

/** 展开后的一个额度窗口；样式与用量统计共用 [QuotaWindowProgress]。 */
@Composable
private fun UsageWindowRow(window: ProviderUsageWindow) {
    QuotaWindowProgress(
        window = window,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 0.dp),
    )
}

/** 「读取失败 / 点按重试」：整排可点，带刷新图标，不再整排消失。 */
@Composable
private fun UsageRetryRow(note: String?, onRefresh: () -> Unit) {
    val title = stringResource(R.string.chat_config_quota)
    val value = stringResource(R.string.chat_config_quota_unreadable)
    val hint = stringResource(R.string.chat_config_quota_retry)
    PlainSurface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(MaterialTheme.radii.small),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onRefresh)
                .heightIn(min = 56.dp)
                .clearAndSetSemantics {
                    contentDescription = listOfNotNull(title, value, note, hint).joinToString("，")
                    role = Role.Button
                    onClick {
                        onRefresh()
                        true
                    }
                }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                )
            }
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = null,
                tint = MaterialTheme.hapi.progress,
            )
        }
    }
}

/** 展开区里的刷新入口：44dp 命中区，按钮语义。 */
@Composable
private fun UsageRefreshRow(onRefresh: () -> Unit) {
    val label = stringResource(R.string.chat_config_quota_refresh)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onRefresh)
            .heightIn(min = 44.dp)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick {
                    onRefresh()
                    true
                }
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.Refresh,
            contentDescription = null,
            tint = MaterialTheme.hapi.progress,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.hapi.progress,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** 一项模型读取状态：只做提示，不挡列表。 */
@Composable
private fun modelCatalogNote(config: SessionConfigUi): String? = when {
    config.modelCatalogLoading -> stringResource(R.string.chat_config_loading_models)
    config.modelCatalogFailed -> stringResource(R.string.chat_config_models_fallback)
    else -> null
}

/** 三个配置区的统一入口行：整行可点，展开时箭头转 90°。 */
@Composable
private fun ConfigPickerRow(
    title: String,
    value: String,
    note: String?,
    expanded: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val activate = onClick
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = Motion.Springs.smooth<Float>(),
        label = "config-row-chevron",
    )
    val expandedState = stringResource(R.string.detail_section_expanded)
    val collapsedState = stringResource(R.string.detail_section_collapsed)
    PlainSurface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(MaterialTheme.radii.small),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = activate)
                .heightIn(min = 56.dp)
                .clearAndSetSemantics {
                    contentDescription = buildString {
                        append(title)
                        append("，")
                        append(value)
                        note?.let {
                            append("，")
                            append(it)
                        }
                    }
                    role = Role.Button
                    stateDescription = if (expanded) expandedState else collapsedState
                    if (enabled) {
                        onClick {
                            activate()
                            true
                        }
                    }
                }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                note?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.hapi.hint,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.rotate(rotation),
            )
        }
    }
}

/** 展开区：与入口行同宽的内缩容器。 */
@Composable
private fun ConfigOptions(content: @Composable ColumnScope.() -> Unit) {
    PlainSurface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(MaterialTheme.radii.small),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            content = content,
        )
    }
}

// ---------------------------------------------------------------- primitives --

/** Claude models normalize `auto`/`default` to the null Default row. */
private fun normalizedCurrentModel(config: SessionConfigUi): String? =
    if (config.flavor == "claude") ModelCatalog.normalizeClaudeModel(config.model) else config.model

private fun normalizedCurrentEffort(config: SessionConfigUi): String? =
    if (config.flavor == "claude") ModelCatalog.normalizeClaudeEffort(config.effort) else config.effort

/** 栏内一行：标签（最多 3 行）+ 选中绿勾；选中整行浅绿底。 */
/**
 * Cursor 双段选择（web 同款）：多档 base 先展开变体，只有选中完整变体 id 才发请求。
 */
@Composable
private fun CursorModelChoices(
    groups: List<CursorModelGroup>,
    model: String?,
    onSetModel: (String?) -> Unit,
    onPicked: () -> Unit,
) {
    var openedBase by remember(model, groups) {
        mutableStateOf(groups.firstOrNull { it.holds(model) }?.base)
    }
    ColumnChoice(
        label = "Auto",
        selected = CursorModelCatalog.isAuto(model),
        onClick = {
            onSetModel("auto")
            onPicked()
        },
    )
    groups.forEach { group ->
        val single = group.variants.singleOrNull()
        ColumnChoice(
            label = group.base,
            selected = group.holds(model),
            onClick = {
                if (single != null) {
                    onSetModel(single.value)
                    onPicked()
                } else {
                    openedBase = group.base
                }
            },
        )
        if (single == null && openedBase == group.base) {
            group.variants.forEach { variant ->
                ColumnChoice(
                    label = variant.label,
                    selected = variant.value == model,
                    onClick = {
                        onSetModel(variant.value)
                        onPicked()
                    },
                    indent = 20.dp,
                )
            }
        }
    }
}

@Composable
private fun ColumnChoice(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tone: PermissionModeTone? = null,
    indent: Dp = 0.dp,
) {
    val toneColor = when (tone) {
        PermissionModeTone.Danger -> MaterialTheme.colorScheme.error
        PermissionModeTone.Warning -> MaterialTheme.colorScheme.tertiary
        PermissionModeTone.Info, PermissionModeTone.Neutral, null -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick)
            .padding(start = indent)
            .heightIn(min = 48.dp)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
            // 档位色优先（危险档选中后仍是红的），「选中」由字重 + 对勾表达。
            color = toneColor,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 2.dp).size(14.dp),
            )
        }
    }
}

@Composable
private fun Notice(text: String) {
    PlainSurface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(MaterialTheme.radii.small),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.hapi.hint,
            modifier = Modifier.padding(10.dp),
        )
    }
}

// -------------------------------------------------------------- previews --

@Preview(showBackground = true)
@Composable
private fun SessionConfigSheetPreview() {
    HapiTheme {
        PlainSurface(color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface) {
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                SessionConfigSheetContent(
                    config = SessionConfigUi(
                        flavor = "claude",
                        active = true,
                        controlledByUser = false,
                        permissionMode = "acceptEdits",
                        permissionModes = PermissionModes.CLAUDE,
                        model = "opus",
                        modelOptions = ModelCatalog.claudeModelOptions("opus"),
                        modelOptionsLoading = false,
                        effort = "high",
                        effortOptions = ModelCatalog.claudeEffortOptions("high"),
                    ),
                    onSetPermissionMode = {},
                    onSetModel = {},
                    onSetEffort = {},
                    onRefreshUsage = {},
                )
            }
        }
    }
}
