package app.hapi.companion.ui.text

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.hapi.companion.R
import app.hapi.protocol.catalog.PermissionMode

/**
 * 协议层目录（`protocol.catalog`）的英文标签 → UI 文案（2026-10-09）。
 *
 * 协议层注释写明「en labels; i18n is a UI concern」——所以中文映射放在这里，
 * 协议层保持原样（wire id 与英文标签都不动）。未知值一律回退到协议层标签，
 * 保证新增档位不会变成空白。
 */

@Composable
internal fun permissionModeLabel(mode: PermissionMode): String = stringResource(
    when (mode) {
        PermissionMode.Default -> R.string.mode_default
        PermissionMode.AcceptEdits -> R.string.mode_accept_edits
        PermissionMode.Auto -> R.string.mode_auto
        PermissionMode.BypassPermissions -> R.string.mode_bypass
        PermissionMode.Plan -> R.string.mode_plan
        PermissionMode.Ask -> R.string.mode_ask
        PermissionMode.Debug -> R.string.mode_debug
        PermissionMode.AutoReview -> R.string.mode_auto_review
        PermissionMode.ReadOnly -> R.string.mode_read_only
        PermissionMode.SafeYolo -> R.string.mode_safe_yolo
        PermissionMode.Yolo -> R.string.mode_yolo
        PermissionMode.RequestReview -> R.string.mode_request_review
        PermissionMode.AlwaysProceed -> R.string.mode_always_proceed
    },
)

/**
 * 强度档位：`null` = 跟随默认（协议层叫 "Auto"）。未知值回退到协议层标签——
 * [fallback] 由调用方从 `ClaudeEfforts.LABELS` 取。
 */
@Composable
internal fun effortLabel(value: String?, fallback: String? = null): String? = when (value) {
    null -> null
    "low" -> stringResource(R.string.effort_low)
    "medium" -> stringResource(R.string.effort_medium)
    "high" -> stringResource(R.string.effort_high)
    "xhigh" -> stringResource(R.string.effort_xhigh)
    "max" -> stringResource(R.string.effort_max)
    else -> fallback ?: value
}

/** 目录选项里的「跟随默认」行（模型 = 默认、强度 = 自动）。 */
@Composable
internal fun catalogDefaultLabel(kind: CatalogDefaultKind): String = stringResource(
    when (kind) {
        CatalogDefaultKind.Model -> R.string.model_default
        CatalogDefaultKind.Effort -> R.string.effort_auto
    },
)

internal enum class CatalogDefaultKind { Model, Effort }

/** 模型目录选项：「auto / default」= 默认，其余是专有名词，原样显示。 */
@Composable
internal fun modelOptionLabel(value: String, fallback: String): String =
    if (value == "auto" || value == "default") stringResource(R.string.model_default) else fallback

/** 强度目录选项：「auto」= 自动、「default」= 默认，档位走 [effortLabel]。 */
@Composable
internal fun effortOptionLabel(value: String, fallback: String): String = when (value) {
    "auto" -> stringResource(R.string.effort_auto)
    "default" -> stringResource(R.string.model_default)
    else -> effortLabel(value, fallback) ?: fallback
}

/** 权限目录选项：wire id 认得出来就中文化，认不出原样显示。 */
@Composable
internal fun permissionOptionLabel(value: String, fallback: String): String =
    app.hapi.protocol.catalog.PermissionMode.fromWireId(value)?.let { permissionModeLabel(it) } ?: fallback
