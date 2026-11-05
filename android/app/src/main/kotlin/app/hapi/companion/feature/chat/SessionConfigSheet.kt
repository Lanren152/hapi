package app.hapi.companion.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.components.A11yCacheRepair
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.text.catalogDefaultLabel
import app.hapi.companion.ui.text.CatalogDefaultKind
import app.hapi.companion.ui.text.effortLabel
import app.hapi.companion.ui.text.permissionModeLabel
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.ui.theme.hapi
import app.hapi.protocol.catalog.ModelCatalog
import app.hapi.protocol.catalog.PermissionMode
import app.hapi.protocol.catalog.PermissionModes
import app.hapi.protocol.catalog.PermissionModeTone

/**
 * 会话设置面板（2026-10-09 定稿）：**三栏并排——模型 | 强度 | 权限**。
 *
 * 一轮弯路记在这：先做成三段上下铺（错），用户三次强调是「三列」——正是最初
 * 两列方案的形态。入口仍是输入栏左下「模型与权限」一处，点开就是这三栏。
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
) {
    LaunchedEffect(Unit) { onLoadModelOptions() }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        A11yCacheRepair()
        SessionConfigSheetContent(
            config = config,
            onSetPermissionMode = onSetPermissionMode,
            onSetModel = onSetModel,
            onSetEffort = onSetEffort,
        )
    }
}

@Composable
internal fun SessionConfigSheetContent(
    config: SessionConfigUi,
    onSetPermissionMode: (PermissionMode) -> Unit,
    onSetModel: (String?) -> Unit,
    onSetEffort: (String?) -> Unit,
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

        // 三栏并排：模型 | 强度 | 权限。每栏自带滚动，选项多也顶不出屏幕。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Top,
        ) {
            val modelOptions = config.modelOptions
            ConfigColumn(
                title = stringResource(R.string.chat_config_model),
                modifier = Modifier.weight(1f),
            ) {
                when {
                    config.modelOptionsLoading -> ColumnHint(
                        text = stringResource(R.string.chat_config_loading_models),
                        busy = true,
                    )
                    modelOptions.isNullOrEmpty() -> ColumnHint(
                        text = stringResource(R.string.chat_config_models_unavailable),
                    )
                    else -> {
                        val currentModel = normalizedCurrentModel(config)
                        modelOptions.forEach { option ->
                            ColumnChoice(
                                label = option.value?.let { option.label }
                                    ?: catalogDefaultLabel(CatalogDefaultKind.Model),
                                selected = option.value == currentModel,
                                onClick = { onSetModel(option.value) },
                            )
                        }
                    }
                }
            }

            config.effortOptions?.let { effortOptions ->
                ConfigColumn(
                    title = stringResource(R.string.chat_config_effort),
                    modifier = Modifier.weight(1f),
                ) {
                    val currentEffort = normalizedCurrentEffort(config)
                    effortOptions.forEach { option ->
                        ColumnChoice(
                            label = effortLabel(option.value, option.label)
                                ?: catalogDefaultLabel(CatalogDefaultKind.Effort),
                            selected = option.value == currentEffort,
                            onClick = { onSetEffort(option.value) },
                        )
                    }
                }
            }

            if (config.permissionModes.isNotEmpty()) {
                ConfigColumn(
                    title = stringResource(R.string.chat_config_permission_mode),
                    modifier = Modifier.weight(1f),
                ) {
                    val current = config.permissionMode ?: PermissionMode.Default.wireId
                    config.permissionModes.forEach { mode ->
                        ColumnChoice(
                            label = permissionModeLabel(mode),
                            selected = mode.wireId == current,
                            tone = mode.tone,
                            onClick = { onSetPermissionMode(mode) },
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- primitives --

/** Claude models normalize `auto`/`default` to the null Default row. */
private fun normalizedCurrentModel(config: SessionConfigUi): String? =
    if (config.flavor == "claude") ModelCatalog.normalizeClaudeModel(config.model) else config.model

private fun normalizedCurrentEffort(config: SessionConfigUi): String? =
    if (config.flavor == "claude") ModelCatalog.normalizeClaudeEffort(config.effort) else config.effort

/** 一栏：灰小标题 + 内凹圆角块，列表超长时栏内滚动。 */
@Composable
private fun ConfigColumn(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        PlainSurface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(MaterialTheme.radii.small),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                content()
            }
        }
    }
}

/** 栏内一行：标签（最多 3 行）+ 选中绿勾；选中整行浅绿底。 */
@Composable
private fun ColumnChoice(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tone: PermissionModeTone? = null,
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

/** 栏内占位（加载 / 不可用）。 */
@Composable
private fun ColumnHint(text: String, busy: Boolean = false) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            Spacer(Modifier.height(4.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.hapi.hint,
        )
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
                )
            }
        }
    }
}
