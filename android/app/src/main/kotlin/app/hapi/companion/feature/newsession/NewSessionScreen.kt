package app.hapi.companion.feature.newsession

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import app.hapi.companion.ui.components.HapiPrimaryButton
import app.hapi.companion.ui.components.PlainSurface
import androidx.compose.material3.Text
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.feature.shared.pageTitleFocus
import app.hapi.companion.feature.shared.rememberPageTitleFocus
import app.hapi.companion.ui.components.SegmentedChoice
import app.hapi.companion.ui.components.ChoiceSheet
import app.hapi.companion.ui.components.ChoiceOption
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.clickable
import app.hapi.companion.feature.directorybrowser.RemoteDirectoryBrowserSheet
import app.hapi.companion.ui.components.AgentFlavorIcon
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.ui.theme.hapiTopBarColors
import app.hapi.companion.ui.theme.spacing
import app.hapi.companion.ui.components.HapiOverlayScaffold
import app.hapi.companion.ui.components.hapiPageHazeSource
import app.hapi.companion.ui.components.HapiFloatingTopBar
import app.hapi.companion.ui.components.hapiOverlayTopBarColors
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.companion.ui.components.HapiMenuItem
import app.hapi.companion.ui.components.HapiSwitch

/**
 * NEW SESSION (B-M3d): machine → directory → agent/options → spawn. State
 * and behavior live in [NewSessionViewModel]; this screen renders
 * [NewSessionUiState] and forwards intents. Successful spawns surface
 * through [NewSessionViewModel.spawned] → [onCreated] (navigate-replace to
 * the chat).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewSessionScreen(
    viewModel: NewSessionViewModel,
    onBack: () -> Unit,
    onCreated: (sessionId: String) -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    val titleFocus = rememberPageTitleFocus()
    val directoryBrowser by viewModel.directoryBrowser.state.collectAsState()

    LaunchedEffect(viewModel) {
        viewModel.spawned.collect(onCreated)
    }

    HapiOverlayScaffold(
        floatingTopBar = true,
        topBar = {
            HapiFloatingTopBar(
                title = "",
                navigation = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painterResource(R.drawable.ic_arrow_back_stroke),
                            contentDescription = stringResource(R.string.new_session_back),
                        )
                    }
                },
                titleContent = {
                    Text(
                        stringResource(R.string.new_session_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier
                            .pageTitleFocus(titleFocus)
                            .semantics { heading() },
                    )
                },
            )
        },
    ) { padding ->
        NewSessionContent(
            state = state,
            topInset = padding.calculateTopPadding(),
            modifier = Modifier.fillMaxSize(),
            onMachineSelected = viewModel::setMachine,
            onDirectoryChange = viewModel::setDirectory,
            onSuggestionPicked = viewModel::pickSuggestion,
            onRecentPathPicked = viewModel::pickRecentPath,
            onBrowseDirectory = viewModel::openDirectoryBrowser,
            onSessionTypeChange = viewModel::setSessionType,
            onWorktreeNameChange = viewModel::setWorktreeName,
            onAgentSelected = viewModel::setAgent,
            onRetryAgentAvailability = viewModel::retryAgentAvailability,
            onModelSelected = viewModel::setModel,
            onEffortSelected = viewModel::setEffort,
            onReasoningEffortSelected = viewModel::setModelReasoningEffort,
            onPermissionModeSelected = viewModel::setPermissionMode,
            onYoloToggle = viewModel::setYolo,
            onCollaborationModeSelected = viewModel::setCollaborationMode,
            onCopilotAgentModeSelected = viewModel::setCopilotAgentMode,
            onServiceTierSelected = viewModel::setServiceTier,
            onCreate = viewModel::create,
        )
    }
    if (directoryBrowser.open) {
        RemoteDirectoryBrowserSheet(
            state = directoryBrowser,
            onDismiss = viewModel.directoryBrowser::close,
            onNavigate = viewModel.directoryBrowser::navigate,
            onNavigateEntry = viewModel.directoryBrowser::navigateEntry,
            onNavigateUp = viewModel.directoryBrowser::navigateUp,
            onRefresh = viewModel.directoryBrowser::refresh,
            onIncludeHiddenChange = viewModel.directoryBrowser::setIncludeHidden,
            onSelect = viewModel::selectBrowsedDirectory,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NewSessionContent(
    state: NewSessionUiState,
    modifier: Modifier = Modifier,
    topInset: androidx.compose.ui.unit.Dp = 0.dp,
    onMachineSelected: (String) -> Unit,
    onDirectoryChange: (String) -> Unit,
    onSuggestionPicked: (String) -> Unit,
    onRecentPathPicked: (String) -> Unit,
    onBrowseDirectory: () -> Unit = {},
    onSessionTypeChange: (String) -> Unit,
    onWorktreeNameChange: (String) -> Unit,
    onAgentSelected: (String) -> Unit,
    onRetryAgentAvailability: () -> Unit = {},
    onModelSelected: (String) -> Unit,
    onEffortSelected: (String) -> Unit,
    onReasoningEffortSelected: (String) -> Unit,
    onPermissionModeSelected: (String) -> Unit,
    onYoloToggle: (Boolean) -> Unit,
    onCollaborationModeSelected: (String) -> Unit,
    onCopilotAgentModeSelected: (String) -> Unit,
    onServiceTierSelected: (String) -> Unit,
    onCreate: () -> Unit,
) {
    val form = state.form
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .hapiPageHazeSource()
                .verticalScroll(rememberScrollState()),
        ) {
        Spacer(Modifier.height(topInset))
        FormBlock(title = stringResource(R.string.new_session_group_place)) {
            MachineSection(state, onMachineSelected)
            FormDivider()
            DirectorySection(
                state = state,
                onDirectoryChange = onDirectoryChange,
                onSuggestionPicked = onSuggestionPicked,
                onRecentPathPicked = onRecentPathPicked,
                onBrowseDirectory = onBrowseDirectory,
            )
        }

        FormBlock(title = stringResource(R.string.new_session_group_type)) {
            SessionTypeSection(state, onSessionTypeChange, onWorktreeNameChange)
        }

        FormBlock(title = stringResource(R.string.new_session_group_agent)) {
            AgentSection(state, onAgentSelected, onRetryAgentAvailability)
            state.modelOptions?.let { options ->
                FormDivider()
                OptionDropdown(
                    label = stringResource(R.string.new_session_model),
                    options = options,
                    selected = form.model,
                    enabled = !state.isSpawning && !state.modelsLoading && state.modelsError == null,
                    loading = state.modelsLoading,
                    supportingError = state.modelsError,
                    kind = OptionLabelKind.Model,
                    onSelect = onModelSelected,
                )
            }
            state.effortOptions?.let { options ->
                FormDivider()
                OptionDropdown(
                    label = stringResource(R.string.new_session_effort),
                    options = options,
                    selected = form.effort,
                    enabled = !state.isSpawning,
                    kind = OptionLabelKind.Effort,
                    onSelect = onEffortSelected,
                )
            }
            state.reasoningEffortOptions?.let { options ->
                FormDivider()
                OptionDropdown(
                    label = stringResource(R.string.new_session_reasoning_effort),
                    options = options,
                    selected = form.modelReasoningEffort,
                    enabled = !state.isSpawning && !state.modelsLoading,
                    kind = OptionLabelKind.Effort,
                    onSelect = onReasoningEffortSelected,
                )
            }
            if (state.showCollaborationMode) {
                FormDivider()
                OptionDropdown(
                    label = stringResource(R.string.new_session_collaboration_mode),
                    options = state.collaborationModeOptions,
                    selected = form.collaborationMode,
                    enabled = !state.isSpawning,
                    onSelect = onCollaborationModeSelected,
                )
            }
            if (state.showCopilotAgentMode) {
                FormDivider()
                OptionDropdown(
                    label = stringResource(R.string.new_session_copilot_agent_mode),
                    options = state.copilotAgentModeOptions,
                    selected = form.copilotAgentMode,
                    enabled = !state.isSpawning,
                    onSelect = onCopilotAgentModeSelected,
                )
            }
            if (state.showFastMode) {
                FormDivider()
                // 两项：分段控件直接铺开，不用再点开面板。
                SegmentedChoice(
                    options = listOf(
                        ChoiceOption("standard", stringResource(R.string.new_session_fast_mode_standard)),
                        ChoiceOption("fast", stringResource(R.string.new_session_fast_mode_fast)),
                    ),
                    selected = form.serviceTier,
                    onSelect = { value -> value?.let(onServiceTierSelected) },
                    enabled = !state.isSpawning,
                )
                Text(
                    text = stringResource(R.string.new_session_fast_mode),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.xxs),
                )
            }
        }

        FormBlock(title = stringResource(R.string.new_session_group_permission)) {
            PermissionSection(state, onPermissionModeSelected, onYoloToggle)
        }

        state.spawnError?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.md),
            )
        }

        }

        // 主操作吸底（2026-11-10）：长表单滚到哪都能提交。底部用一层从透明
        // 到画布色的渐变，不铺整块实心板，页面背景继续透上来。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                            MaterialTheme.colorScheme.background,
                        ),
                    ),
                )
                .navigationBarsPadding()
                .padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.lg),
        ) {
            HapiPrimaryButton(
                text = stringResource(
                    when {
                        state.isSpawning -> R.string.new_session_creating
                        state.confirmCreateDirectory -> R.string.new_session_create_and_make_directory
                        else -> R.string.new_session_create
                    },
                ),
                onClick = onCreate,
                enabled = state.canCreate,
                loading = state.isSpawning,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// ---------------------------------------------------------------- machine --

@Composable
private fun MachineSection(state: NewSessionUiState, onMachineSelected: (String) -> Unit) {
    val selected = state.machines.firstOrNull { it.id == state.form.machineId }
    OptionDropdown(
        label = stringResource(R.string.new_session_machine),
        options = state.machines.map { OptionItem(it.id, it.label) },
        selected = state.form.machineId.orEmpty(),
        selectedLabelFallback = when {
            state.machinesLoading -> stringResource(R.string.new_session_machines_loading)
            state.machines.isEmpty() -> stringResource(R.string.new_session_no_machines)
            else -> ""
        },
        enabled = !state.isSpawning && state.machines.isNotEmpty(),
        onSelect = onMachineSelected,
    )
    selected?.healthLabel?.let { health ->
        Text(
            text = health,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = MaterialTheme.spacing.xxl, end = MaterialTheme.spacing.xxl, bottom = MaterialTheme.spacing.lg),
        )
    }
    state.runnerSpawnError?.let { error ->
        Text(
            text = stringResource(R.string.new_session_runner_spawn_error, error),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(start = MaterialTheme.spacing.xxl, end = MaterialTheme.spacing.xxl, bottom = MaterialTheme.spacing.lg),
        )
    }
}

// -------------------------------------------------------------- directory --

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DirectorySection(
    state: NewSessionUiState,
    onDirectoryChange: (String) -> Unit,
    onSuggestionPicked: (String) -> Unit,
    onRecentPathPicked: (String) -> Unit,
    onBrowseDirectory: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.lg),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
    ) {
        OutlinedTextField(
            value = state.form.directory,
            onValueChange = onDirectoryChange,
            label = { Text(stringResource(R.string.new_session_directory)) },
            placeholder = { Text(stringResource(R.string.new_session_directory_placeholder)) },
            singleLine = true,
            enabled = !state.isSpawning,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
            trailingIcon = {
                IconButton(onClick = onBrowseDirectory, enabled = !state.isSpawning) {
                    Icon(painterResource(R.drawable.ic_search_stroke), contentDescription = stringResource(R.string.new_session_browse))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )

        // Server-side autocomplete (list-directory on the parent path).
        if (state.suggestions.isNotEmpty()) {
            PlainSurface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().shadow(2.dp, MaterialTheme.shapes.small),
            ) {
                Column {
                    state.suggestions.forEachIndexed { index, suggestion ->
                        if (index > 0) HorizontalDivider()
                        HapiMenuItem(
                            text = {
                                Text(
                                    text = suggestion,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            onClick = { onSuggestionPicked(suggestion) },
                        )
                    }
                }
            }
        }

        if (state.recentPaths.isNotEmpty()) {
            Text(
                text = stringResource(R.string.new_session_recent_paths),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                state.recentPaths.forEach { path ->
                    app.hapi.companion.ui.components.HapiAssistChip(
                        onClick = { onRecentPathPicked(path) },
                        enabled = !state.isSpawning,
                        label = {
                            Text(
                                // Chips get crowded fast; lead with the tail.
                                text = path,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }

        state.directoryStatus?.let { status ->
            Text(
                text = status.message,
                style = MaterialTheme.typography.bodySmall,
                color = if (status.isError) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

// ----------------------------------------------------------- session type --

@Composable
private fun SessionTypeSection(
    state: NewSessionUiState,
    onSessionTypeChange: (String) -> Unit,
    onWorktreeNameChange: (String) -> Unit,
) {
    val worktree = state.form.sessionType == SESSION_TYPE_WORKTREE
    Column {
        // 两项：分段控件 + 当前项的说明，不用单选行。
        SegmentedChoice(
            options = listOf(
                ChoiceOption(SESSION_TYPE_SIMPLE, stringResource(R.string.new_session_type_simple)),
                ChoiceOption(SESSION_TYPE_WORKTREE, stringResource(R.string.new_session_type_worktree)),
            ),
            selected = state.form.sessionType,
            onSelect = { value -> value?.let(onSessionTypeChange) },
            enabled = !state.isSpawning,
        )
        Text(
            text = stringResource(
                if (worktree) R.string.new_session_type_worktree_desc else R.string.new_session_type_simple_desc,
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.xxs),
        )
        if (worktree) {
            OutlinedTextField(
                value = state.form.worktreeName,
                onValueChange = onWorktreeNameChange,
                label = { Text(stringResource(R.string.new_session_worktree_name)) },
                placeholder = { Text(stringResource(R.string.new_session_worktree_name_placeholder)) },
                singleLine = true,
                enabled = !state.isSpawning,
                isError = state.worktreeNameError != null,
                supportingText = state.worktreeNameError?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = MaterialTheme.spacing.sm),
            )
        }
    }
}

// ------------------------------------------------------------------ agent --

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AgentSection(
    state: NewSessionUiState,
    onAgentSelected: (String) -> Unit,
    onRetryAvailability: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.lg),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xs),
    ) {
        Text(
            text = stringResource(R.string.new_session_agent),
            style = MaterialTheme.typography.bodyLarge,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
            state.agents.forEach { agent ->
                app.hapi.companion.ui.components.HapiFilterChip(
                    selected = state.form.agent == agent.value,
                    onClick = { onAgentSelected(agent.value) },
                    enabled = !state.isSpawning && !state.agentAvailabilityLoading && state.agentAvailabilityError == null,
                    leadingIcon = { AgentFlavorIcon(agent.value, modifier = Modifier.size(16.dp)) },
                    label = { Text(agent.label) },
                )
            }
        }
        if (state.agentAvailabilityLoading) {
            Text(
                stringResource(R.string.new_session_agent_availability_loading),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.agentAvailabilityError?.let { error ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    error,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                HapiTextButton(onClick = onRetryAvailability) {
                    Text(stringResource(R.string.new_session_retry))
                }
            }
        }
    }
}

// ------------------------------------------------------------- permission --

@Composable
private fun PermissionSection(
    state: NewSessionUiState,
    onPermissionModeSelected: (String) -> Unit,
    onYoloToggle: (Boolean) -> Unit,
) {
    when (val permission = state.permission) {
        is PermissionUi.NativeSelect -> OptionDropdown(
            label = stringResource(R.string.new_session_permission_mode),
            options = permission.options,
            selected = state.form.permissionMode,
            enabled = !state.isSpawning,
            kind = OptionLabelKind.Permission,
            onSelect = onPermissionModeSelected,
        )

        is PermissionUi.YoloToggle -> Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = state.form.yolo,
                        enabled = !state.isSpawning,
                        role = Role.Switch,
                        onValueChange = onYoloToggle,
                    )
                    .padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.lg),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.new_session_yolo_title),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = stringResource(R.string.new_session_yolo_desc),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    permission.nativeModeLabel?.let { mode ->
                        Text(
                            text = stringResource(R.string.new_session_yolo_maps_to, mode),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HapiSwitch(
                    checked = state.form.yolo,
                    onCheckedChange = null,
                    enabled = !state.isSpawning,
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
        }

        PermissionUi.Managed -> Column(
            modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxs),
        ) {
            Text(
                text = stringResource(R.string.new_session_permission_managed),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(R.string.new_session_permission_managed_desc),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------- helpers --

private enum class OptionLabelKind { Generic, Model, Effort, Permission }

@Composable
private fun optionLabel(option: OptionItem, kind: OptionLabelKind): String = when (kind) {
    OptionLabelKind.Model -> app.hapi.companion.ui.text.modelOptionLabel(option.value, option.label)
    OptionLabelKind.Effort -> app.hapi.companion.ui.text.effortOptionLabel(option.value, option.label)
    OptionLabelKind.Permission -> app.hapi.companion.ui.text.permissionOptionLabel(option.value, option.label)
    OptionLabelKind.Generic -> option.label
}

/**
 * 表单里的「当前值 + 点开选择」行（2026-10-09 微信式改版）：值在右侧灰字、
 * 行尾一个箭头；点开的是全 app 同一个底部选择面板（[ChoiceSheet]）。
 * 之前是 Material 的下拉框，跟在聊天页/设置页的选择样式对不上。
 */
@Composable
private fun OptionDropdown(
    label: String,
    options: List<OptionItem>,
    selected: String,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    loading: Boolean = false,
    supportingError: String? = null,
    selectedLabelFallback: String = "",
    kind: OptionLabelKind = OptionLabelKind.Generic,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedOption = options.firstOrNull { it.value == selected }
    val selectedLabel = when {
        loading -> stringResource(R.string.new_session_loading)
        selectedOption != null -> optionLabel(selectedOption, kind)
        else -> selectedLabelFallback
    }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled && options.isNotEmpty()) { expanded = true }
                .padding(horizontal = MaterialTheme.spacing.xxl, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = selectedLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = MaterialTheme.spacing.xl),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(start = MaterialTheme.spacing.sm),
            )
        }
        supportingError?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = MaterialTheme.spacing.xxl, end = MaterialTheme.spacing.xxl, bottom = MaterialTheme.spacing.lg),
            )
        }
    }

    if (expanded) {
        ChoiceSheet(
            title = label,
            options = options.map { ChoiceOption(it.value, optionLabel(it, kind)) },
            selectedValue = selected,
            onSelect = { value -> value?.let(onSelect) },
            onDismiss = { expanded = false },
        )
    }
}

// ---------------------------------------------------------------- 分组块 --

/** 白块 + 灰分区标题（与设置页同一套视觉）。 */
@Composable
private fun FormBlock(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = MaterialTheme.spacing.xxl, top = MaterialTheme.spacing.xxl, bottom = MaterialTheme.spacing.md),
        )
        PlainSurface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun FormDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(start = MaterialTheme.spacing.xxl),
    )
}

// ---------------------------------------------------------------- preview --

private fun previewState(form: NewSessionForm): NewSessionUiState = NewSessionUiState(
    form = form,
    machines = listOf(
        MachineOptionUi("m1", "devbox (linux) · CLI 0.42.0", "CPU 12% · 内存 45%"),
        MachineOptionUi("m2", "mac-mini (darwin) · CLI 0.42.0", null),
    ),
    machinesLoading = false,
    runnerSpawnError = null,
    suggestions = listOf("/data/github/hapi", "/data/github/hub"),
    recentPaths = listOf("/data/github/hapi", "/home/dev/scratch"),
    directoryStatus = DirectoryStatusUi(
        NewSessionViewModel.MSG_DIRECTORY_MISSING,
        isError = false,
    ),
    agents = listOf(
        OptionItem("claude", "Claude"),
        OptionItem("codex", "Codex"),
        OptionItem("grok", "Grok Build"),
    ),
    agentAvailabilityLoading = false,
    agentAvailabilityError = null,
    modelOptions = NewSessionCatalogs.CLAUDE_MODELS,
    modelsLoading = false,
    modelsError = null,
    effortOptions = NewSessionCatalogs.CLAUDE_EFFORTS,
    reasoningEffortOptions = null,
    permission = PermissionUi.YoloToggle("Yolo"),
    showCollaborationMode = false,
    collaborationModeOptions = emptyList(),
    showFastMode = false,
    showCopilotAgentMode = false,
    copilotAgentModeOptions = emptyList(),
    worktreeNameError = null,
    isSpawning = false,
    spawnError = null,
    canCreate = true,
    confirmCreateDirectory = false,
)

@Preview(showBackground = true)
@Composable
private fun NewSessionPreviewClaude() {
    HapiTheme {
        Surface {
            NewSessionContent(
                state = previewState(
                    NewSessionForm(machineId = "m1", directory = "/data/github/hap", agent = "claude"),
                ),
                onMachineSelected = {},
                onDirectoryChange = {},
                onSuggestionPicked = {},
                onRecentPathPicked = {},
                onSessionTypeChange = {},
                onWorktreeNameChange = {},
                onAgentSelected = {},
                onModelSelected = {},
                onEffortSelected = {},
                onReasoningEffortSelected = {},
                onPermissionModeSelected = {},
                onYoloToggle = {},
                onCollaborationModeSelected = {},
                onCopilotAgentModeSelected = {},
                onServiceTierSelected = {},
                onCreate = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun NewSessionPreviewCodexWorktree() {
    HapiTheme {
        Surface {
            NewSessionContent(
                state = previewState(
                    NewSessionForm(
                        machineId = "m1",
                        directory = "/data/github/hapi",
                        agent = "codex",
                        sessionType = SESSION_TYPE_WORKTREE,
                        worktreeName = "feature-x",
                    ),
                ).copy(
                    modelOptions = listOf(OptionItem("auto", "Default"), OptionItem("gpt-5.2-codex", "GPT-5.2 Codex")),
                    effortOptions = null,
                    reasoningEffortOptions = NewSessionCatalogs.CODEX_REASONING_EFFORTS,
                    permission = PermissionUi.NativeSelect(
                        listOf(
                            OptionItem("default", "Default"),
                            OptionItem("read-only", "Read Only"),
                            OptionItem("yolo", "Yolo"),
                        ),
                    ),
                    showCollaborationMode = true,
                    collaborationModeOptions = listOf(OptionItem("default", "Default"), OptionItem("plan", "Plan")),
                    showFastMode = true,
                    directoryStatus = null,
                ),
                onMachineSelected = {},
                onDirectoryChange = {},
                onSuggestionPicked = {},
                onRecentPathPicked = {},
                onSessionTypeChange = {},
                onWorktreeNameChange = {},
                onAgentSelected = {},
                onModelSelected = {},
                onEffortSelected = {},
                onReasoningEffortSelected = {},
                onPermissionModeSelected = {},
                onYoloToggle = {},
                onCollaborationModeSelected = {},
                onCopilotAgentModeSelected = {},
                onServiceTierSelected = {},
                onCreate = {},
            )
        }
    }
}
