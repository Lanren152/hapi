package app.hapi.companion.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapiPaperMaterial

/**
 * 统一筛选胶囊（2026-12-15）：替代原生 Material 3 `FilterChip`。
 *
 * - 层级：Level 1 内容卡面层，零 Haze 模糊、零 AGSL 折射。
 * - 尺寸：视觉高度 32dp、水平内边距 12dp；外层热区保底 48dp 满足无障碍触控红线。
 * - 配色：选中态为主色轻色晕（深 18% / 浅 12%）+ 1dp 主色描边（深 55% / 浅 45%）+ 主色半粗字；
 *   未选中态为低对比中性基底 + 0.5dp 纸面细边 + 次级文字。
 * - 动效：关闭原生水波纹，统一走 [hapiPressScale] 0.97 缩放与 8% 覆膜，色值走 150ms 光学过渡。
 */
@Composable
fun HapiFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    HapiChipImpl(
        selected = selected,
        selectable = true,
        onClick = onClick,
        label = label,
        modifier = modifier,
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
    )
}

/**
 * 统一快捷动作胶囊（2026-12-15）：替代原生 Material 3 `AssistChip`。
 *
 * 与 [HapiFilterChip] 共用同一胶囊尺寸、描边与按压手感，语义为 `Role.Button`。
 */
@Composable
fun HapiAssistChip(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    HapiChipImpl(
        selected = false,
        selectable = false,
        onClick = onClick,
        label = label,
        modifier = modifier,
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
    )
}

@Composable
private fun HapiChipImpl(
    selected: Boolean,
    selectable: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    leadingIcon: (@Composable () -> Unit)?,
    trailingIcon: (@Composable () -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val paperRim = hapiPaperMaterial().rimMiddle
    val shape = RoundedCornerShape(percent = 50)
    val interactionSource = remember { MutableInteractionSource() }

    val targetContainer = if (selected) {
        colors.primary.copy(alpha = if (isDark) 0.18f else 0.12f)
    } else {
        colors.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f)
    }
    val targetBorder = if (selected) {
        colors.primary.copy(alpha = if (isDark) 0.55f else 0.45f)
    } else {
        paperRim
    }
    val targetContent = when {
        selected -> colors.primary
        !selectable -> colors.onSurface
        else -> colors.onSurfaceVariant
    }

    val containerColor by animateColorAsState(
        targetValue = targetContainer,
        animationSpec = Motion.effects(Motion.Quick),
        label = "hapi-chip-container",
    )
    val borderColor by animateColorAsState(
        targetValue = targetBorder,
        animationSpec = Motion.effects(Motion.Quick),
        label = "hapi-chip-border",
    )
    val contentColor by animateColorAsState(
        targetValue = targetContent,
        animationSpec = Motion.effects(Motion.Quick),
        label = "hapi-chip-content",
    )

    val touchModifier = if (selectable) {
        Modifier.selectable(
            selected = selected,
            enabled = enabled,
            role = Role.Checkbox,
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick,
        )
    } else {
        Modifier.clickable(
            enabled = enabled,
            role = Role.Button,
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick,
        )
    }

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .then(touchModifier)
            .alpha(if (enabled) 1f else 0.42f),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .hapiPressScale(
                    interactionSource = interactionSource,
                    enabled = enabled,
                    pressedScale = HAPI_PRESS_SCALE,
                    glowShape = shape,
                )
                .defaultMinSize(minHeight = 32.dp)
                .background(containerColor, shape)
                .border(if (selected) 1.dp else 0.5.dp, borderColor, shape)
                .clip(shape)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                val baseStyle = MaterialTheme.typography.labelMedium
                val labelStyle = if (selected) {
                    baseStyle.copy(fontWeight = FontWeight.SemiBold)
                } else {
                    baseStyle
                }
                ProvideTextStyle(value = labelStyle) {
                    leadingIcon?.invoke()
                    label()
                    trailingIcon?.invoke()
                }
            }
        }
    }
}
