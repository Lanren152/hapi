package app.hapi.companion.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.Motion

/**
 * 液态质感开关（2026-12-14）：替代原生 Material 3 `Switch`。
 *
 * - 轨道：开启态保留品牌玉绿半透基底 + 轻纵向受光渐变 + 0.5dp 受光沿口；
 *   关闭态为低对比轻磨砂槽，视觉重量比 M3 粗框轻一档。
 * - 拇指：纯白实心球 + 纯径向软影（零 BlurMaskFilter 硬件模糊开销）；
 *   切换中途与按压时横向轻微拉伸回弹，呈现水滴拨动感。
 * - 性能：动画进度在 Canvas 绘制阶段读取，零布局重组；不接 Haze/AGSL。
 * - 无障碍：`onCheckedChange != null` 时自带 48dp 最小触控区与 `Role.Switch`；
 *   为 null 时由外层行（如 [HapiSwitchRow]）统一接管点击与合并语义。
 */
@Composable
fun HapiSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    checkedTrackColor: Color = MaterialTheme.colorScheme.primary,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val progressState = animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = Motion.Springs.snappy(),
        label = "hapi-switch-progress",
    )
    val pressStretchState = animateFloatAsState(
        targetValue = if (pressed && enabled) 1f else 0f,
        animationSpec = Motion.Springs.snappy(),
        label = "hapi-switch-press",
    )

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val onSurface = MaterialTheme.colorScheme.onSurface
    val offTrackColor = onSurface.copy(alpha = if (isDark) 0.16f else 0.11f)
    val onTrackColor = checkedTrackColor.copy(alpha = 0.92f)
    val offBorderColor = onSurface.copy(alpha = if (isDark) 0.22f else 0.14f)
    val disabledAlpha = if (enabled) 1f else 0.42f

    val interactiveModifier = if (onCheckedChange != null) {
        Modifier
            .minimumInteractiveComponentSize()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = null,
                onValueChange = onCheckedChange,
            )
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .then(interactiveModifier)
            .size(width = 48.dp, height = 28.dp),
    ) {
        val p = progressState.value.coerceIn(0f, 1f)
        val pressStretch = pressStretchState.value.coerceIn(0f, 1f)
        val w = size.width
        val h = size.height
        val trackRadius = h / 2f
        val corner = CornerRadius(trackRadius, trackRadius)

        // 1. 轨道基底色插值
        val baseTrack = lerp(offTrackColor, onTrackColor, p)
        drawRoundRect(
            color = baseTrack.copy(alpha = baseTrack.alpha * disabledAlpha),
            cornerRadius = corner,
        )

        // 2. 开启态轻纵向受光（上沿微亮、下沿微沉），强化玉石/玻璃层次
        if (p > 0.01f) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.14f * p * disabledAlpha),
                    0.5f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.08f * p * disabledAlpha),
                ),
                cornerRadius = corner,
            )
        }

        // 3. 0.5dp 受光内沿口
        val rimWidth = 0.6.dp.toPx()
        val topRim = lerp(offBorderColor, Color.White.copy(alpha = 0.34f), p)
        val bottomRim = lerp(offBorderColor, Color.White.copy(alpha = 0.08f), p)
        drawRoundRect(
            brush = Brush.verticalGradient(
                0f to topRim.copy(alpha = topRim.alpha * disabledAlpha),
                1f to bottomRim.copy(alpha = bottomRim.alpha * disabledAlpha),
            ),
            topLeft = Offset(rimWidth / 2f, rimWidth / 2f),
            size = Size(w - rimWidth, h - rimWidth),
            cornerRadius = CornerRadius(trackRadius - rimWidth / 2f, trackRadius - rimWidth / 2f),
            style = Stroke(width = rimWidth),
        )

        // 4. 拇指圆球（切换中途 + 按压时轻微横向拉伸，模拟水滴弹性）
        val pad = 3.dp.toPx()
        val thumbHeight = h - pad * 2f
        val travelStretch = (4f * p * (1f - p)).coerceIn(0f, 1f) * 0.16f
        val stretchFactor = 1f + maxOf(travelStretch, pressStretch * 0.14f)
        val thumbWidth = thumbHeight * stretchFactor
        val travel = (w - pad * 2f - thumbWidth).coerceAtLeast(0f)
        val thumbLeft = pad + travel * p
        val thumbTop = pad
        val thumbRadius = thumbHeight / 2f

        // 4a. 轻量径向接触影（纯渐变绘制，无硬件模糊开销）
        val shadowExpand = 2.5.dp.toPx()
        val shadowOffsetY = 1.dp.toPx()
        val shadowCenter = Offset(thumbLeft + thumbWidth / 2f, thumbTop + thumbHeight / 2f + shadowOffsetY)
        val shadowRadius = thumbWidth / 2f + shadowExpand
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color.Black.copy(alpha = (if (isDark) 0.28f else 0.16f) * disabledAlpha),
                0.65f to Color.Black.copy(alpha = (if (isDark) 0.12f else 0.06f) * disabledAlpha),
                1f to Color.Transparent,
                center = shadowCenter,
                radius = shadowRadius,
            ),
            radius = shadowRadius,
            center = shadowCenter,
        )

        // 4b. 纯白实心水滴拇指 + 极细受光边
        drawRoundRect(
            color = Color.White.copy(alpha = if (enabled) 0.98f else 0.72f),
            topLeft = Offset(thumbLeft, thumbTop),
            size = Size(thumbWidth, thumbHeight),
            cornerRadius = CornerRadius(thumbRadius, thumbRadius),
        )
        drawRoundRect(
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.6f * disabledAlpha),
                1f to Color.Black.copy(alpha = 0.08f * disabledAlpha),
                startY = thumbTop,
                endY = thumbTop + thumbHeight,
            ),
            topLeft = Offset(thumbLeft, thumbTop),
            size = Size(thumbWidth, thumbHeight),
            cornerRadius = CornerRadius(thumbRadius, thumbRadius),
            style = Stroke(width = 0.5.dp.toPx()),
        )
    }
}
