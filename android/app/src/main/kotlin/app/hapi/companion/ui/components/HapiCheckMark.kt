package app.hapi.companion.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.Motion

/**
 * 统一多选勾选框（2026-12-15）：替代原生 Material 3 `Checkbox`。
 *
 * - 层级：Level 1 内容卡面层，单 Canvas 零布局重组绘制，零 Haze/AGSL。
 * - 视觉：20dp 柔和方圆角（6dp），选中态沿用与 [HapiSwitch] 同源的玉石纵向受光与 0.5dp 受光内沿口，
 *   内部以 2dp 圆头对勾随 [Motion.Springs.snappy] 从左向右一笔绘出。
 * - 无障碍：`onCheckedChange != null` 时自动保证 48dp 最小触控热区与 `Role.Checkbox`；
 *   为 null 时转为纯视觉指示器，交由外层整行 `toggleable` 统一接管语义与点击。
 */
@Composable
fun HapiCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val progressState = animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = Motion.Springs.snappy(),
        label = "hapi-checkbox-progress",
    )
    val pressScaleState = animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        animationSpec = Motion.Springs.snappy(),
        label = "hapi-checkbox-press",
    )

    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val onSurface = colors.onSurface
    val uncheckedBg = onSurface.copy(alpha = if (isDark) 0.08f else 0.05f)
    val uncheckedBorder = onSurface.copy(alpha = if (isDark) 0.34f else 0.28f)
    val checkedBg = colors.primary.copy(alpha = 0.92f)
    val checkTint = colors.onPrimary
    val disabledAlpha = if (enabled) 1f else 0.42f

    val interactiveModifier = if (onCheckedChange != null) {
        Modifier
            .minimumInteractiveComponentSize()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                interactionSource = interactionSource,
                indication = null,
                onValueChange = onCheckedChange,
            )
    } else {
        Modifier
    }

    val checkPath = remember { Path() }

    Canvas(
        modifier = modifier
            .then(interactiveModifier)
            .size(20.dp)
            .graphicsLayer {
                val s = pressScaleState.value
                scaleX = s
                scaleY = s
            },
    ) {
        val p = progressState.value.coerceIn(0f, 1f)
        val w = size.width
        val h = size.height
        val radius = 6.dp.toPx()
        val corner = CornerRadius(radius, radius)

        // 1. 底色插值
        val fill = lerp(uncheckedBg, checkedBg, p)
        drawRoundRect(
            color = fill.copy(alpha = fill.alpha * disabledAlpha),
            cornerRadius = corner,
        )

        // 2. 选中态轻纵向受光（上沿微亮、下沿微沉）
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

        // 3. 边框：未选中态 1.5dp 中性描边，选中态转为 0.5dp 受光内沿口
        if (p < 0.99f) {
            val stroke = 1.5.dp.toPx()
            val inset = stroke / 2f
            drawRoundRect(
                color = uncheckedBorder.copy(alpha = uncheckedBorder.alpha * (1f - p) * disabledAlpha),
                topLeft = Offset(inset, inset),
                size = Size(w - stroke, h - stroke),
                cornerRadius = CornerRadius((radius - inset).coerceAtLeast(0f)),
                style = Stroke(width = stroke),
            )
        }
        if (p > 0.01f) {
            val rim = 0.5.dp.toPx()
            val inset = rim / 2f
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.34f * p * disabledAlpha),
                    1f to Color.White.copy(alpha = 0.08f * p * disabledAlpha),
                ),
                topLeft = Offset(inset, inset),
                size = Size(w - rim, h - rim),
                cornerRadius = CornerRadius((radius - inset).coerceAtLeast(0f)),
                style = Stroke(width = rim),
            )
        }

        // 4. 对勾路径随 progress 从左向右绘制
        if (p > 0.02f) {
            val startX = w * 0.24f
            val startY = h * 0.52f
            val midX = w * 0.43f
            val midY = h * 0.70f
            val endX = w * 0.77f
            val endY = h * 0.33f

            checkPath.reset()
            checkPath.moveTo(startX, startY)
            if (p <= 0.42f) {
                val seg = (p / 0.42f).coerceIn(0f, 1f)
                checkPath.lineTo(
                    startX + (midX - startX) * seg,
                    startY + (midY - startY) * seg,
                )
            } else {
                checkPath.lineTo(midX, midY)
                val seg = ((p - 0.42f) / 0.58f).coerceIn(0f, 1f)
                checkPath.lineTo(
                    midX + (endX - midX) * seg,
                    midY + (endY - midY) * seg,
                )
            }
            drawPath(
                path = checkPath,
                color = checkTint.copy(alpha = p * disabledAlpha),
                style = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}

/**
 * 统一单选圆点（2026-12-15）：替代原生 Material 3 `RadioButton`。
 *
 * - 层级：Level 1 内容卡面层，单 Canvas 零布局重组绘制，零 Haze/AGSL。
 * - 视觉：20dp 正圆；未选中为 1.5dp 中性外环，选中为主色 1.8dp 外环 + 5dp 中心实心圆点弹入。
 * - 无障碍：`onClick != null` 时自动保证 48dp 最小触控热区与 `Role.RadioButton`；
 *   为 null 时转为纯视觉指示器，交由外层整行 `selectable` 统一接管语义与点击。
 */
@Composable
fun HapiRadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val progressState = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = Motion.Springs.snappy(),
        label = "hapi-radio-progress",
    )
    val pressScaleState = animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        animationSpec = Motion.Springs.snappy(),
        label = "hapi-radio-press",
    )

    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val onSurface = colors.onSurface
    val unselectedBg = onSurface.copy(alpha = if (isDark) 0.05f else 0.03f)
    val unselectedRing = onSurface.copy(alpha = if (isDark) 0.34f else 0.28f)
    val selectedRing = colors.primary
    val disabledAlpha = if (enabled) 1f else 0.42f

    val interactiveModifier = if (onClick != null) {
        Modifier
            .minimumInteractiveComponentSize()
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .then(interactiveModifier)
            .size(20.dp)
            .graphicsLayer {
                val s = pressScaleState.value
                scaleX = s
                scaleY = s
            },
    ) {
        val p = progressState.value.coerceIn(0f, 1f)
        val center = Offset(size.width / 2f, size.height / 2f)
        val strokeWidth = (1.5f + 0.3f * p).dp.toPx()
        val outerRadius = (size.minDimension - strokeWidth) / 2f

        // 1. 未选中态极淡背景
        if (p < 0.99f) {
            drawCircle(
                color = unselectedBg.copy(alpha = unselectedBg.alpha * (1f - p) * disabledAlpha),
                radius = outerRadius,
                center = center,
            )
        }

        // 2. 外环描边插值
        val ringColor = lerp(unselectedRing, selectedRing, p)
        drawCircle(
            color = ringColor.copy(alpha = ringColor.alpha * disabledAlpha),
            radius = outerRadius,
            center = center,
            style = Stroke(width = strokeWidth),
        )

        // 3. 中心圆点随弹簧缩放弹入
        if (p > 0.01f) {
            val dotRadius = 5.dp.toPx() * p
            drawCircle(
                color = selectedRing.copy(alpha = p * disabledAlpha),
                radius = dotRadius,
                center = center,
            )
        }
    }
}
