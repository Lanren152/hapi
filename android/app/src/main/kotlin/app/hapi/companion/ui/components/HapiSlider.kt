package app.hapi.companion.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.Motion

/**
 * 液态水珠滑块（2026-12-14）：替代原生 Material 3 粗轨道竖杠 `Slider`。
 *
 * - 轨道：4dp 圆头细轨，未激活段低透明磨砂色，激活段品牌玉绿带轻光泽。
 * - 滑块：静止 18dp 实白圆球配轻径向接触影；按住拖动时放大至 22dp 并略微
 *   透出下方轨道与内沿高光，呈现玻璃水珠手感。
 * - 手势：统一 `awaitEachGesture` 监听按下与水平拖动，避免与列表垂直滚动冲突，
 *   按下即刻响应并在抬起/取消时触发 [onValueChangeFinished]。
 * - 性能：纯 Canvas 绘制，零硬件模糊、零 Haze/AGSL。
 */
@Composable
fun HapiSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
    activeTrackColor: Color = MaterialTheme.colorScheme.primary,
) {
    val start = valueRange.start
    val end = valueRange.endInclusive
    val span = (end - start).coerceAtLeast(0.0001f)
    val coerced = value.coerceIn(start, end)
    val fraction = ((coerced - start) / span).coerceIn(0f, 1f)

    var dragging by remember { mutableStateOf(false) }
    var widthPx by remember { mutableFloatStateOf(0f) }

    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val latestRange by rememberUpdatedState(valueRange)
    val latestEnabled by rememberUpdatedState(enabled)

    val dragScaleState = animateFloatAsState(
        targetValue = if (dragging && enabled) 1f else 0f,
        animationSpec = Motion.Springs.snappy(),
        label = "hapi-slider-drag",
    )

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(
        alpha = if (isDark) 0.28f else 0.14f,
    )
    val disabledAlpha = if (enabled) 1f else 0.42f

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .semantics(mergeDescendants = true) {
                progressBarRangeInfo = ProgressBarRangeInfo(coerced, valueRange)
                if (enabled) {
                    setProgress { targetValue ->
                        val clamped = targetValue.coerceIn(start, end)
                        if (clamped == coerced) {
                            false
                        } else {
                            latestOnValueChange(clamped)
                            latestOnFinished?.invoke()
                            true
                        }
                    }
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!latestEnabled) return@awaitEachGesture
                    val r = latestRange
                    val s = (r.endInclusive - r.start).coerceAtLeast(0.0001f)
                    val thumbInset = 11.dp.toPx()

                    fun xToValue(x: Float): Float {
                        val usable = (widthPx - thumbInset * 2f).coerceAtLeast(1f)
                        val f = ((x - thumbInset) / usable).coerceIn(0f, 1f)
                        return r.start + f * s
                    }

                    dragging = true
                    down.consume()
                    latestOnValueChange(xToValue(down.position.x))

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull()
                            ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        if (change.position != change.previousPosition) {
                            change.consume()
                            latestOnValueChange(xToValue(change.position.x))
                        }
                    }
                    dragging = false
                    latestOnFinished?.invoke()
                }
            },
    ) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        val dragT = dragScaleState.value.coerceIn(0f, 1f)
        val thumbRadius = (9.dp + 2.dp * dragT).toPx()
        val trackInset = 11.dp.toPx()
        val trackWidth = (w - trackInset * 2f).coerceAtLeast(1f)
        val trackHeight = 4.dp.toPx()
        val trackTop = (h - trackHeight) / 2f
        val trackCorner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

        // 1. 未激活底轨
        drawRoundRect(
            color = inactiveTrackColor.copy(alpha = inactiveTrackColor.alpha * disabledAlpha),
            topLeft = Offset(trackInset, trackTop),
            size = Size(trackWidth, trackHeight),
            cornerRadius = trackCorner,
        )

        // 2. 激活轨（带微光泽）
        val activeWidth = (trackWidth * fraction).coerceAtLeast(0f)
        if (activeWidth > 0.5f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        activeTrackColor.copy(alpha = 0.86f * disabledAlpha),
                        activeTrackColor.copy(alpha = 1f * disabledAlpha),
                    ),
                    startX = trackInset,
                    endX = trackInset + activeWidth,
                ),
                topLeft = Offset(trackInset, trackTop),
                size = Size(activeWidth, trackHeight),
                cornerRadius = trackCorner,
            )
        }

        // 3. 水珠滑块中心
        val thumbCenter = Offset(trackInset + activeWidth, h / 2f)

        // 3a. 径向接触影（拖动时略微抬高扩大）
        val shadowRadius = thumbRadius + (3.dp + 1.5.dp * dragT).toPx()
        val shadowCenter = Offset(thumbCenter.x, thumbCenter.y + (1.dp + 0.5.dp * dragT).toPx())
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color.Black.copy(alpha = (if (isDark) 0.30f else 0.18f) * disabledAlpha),
                0.6f to Color.Black.copy(alpha = (if (isDark) 0.12f else 0.06f) * disabledAlpha),
                1f to Color.Transparent,
                center = shadowCenter,
                radius = shadowRadius,
            ),
            radius = shadowRadius,
            center = shadowCenter,
        )

        // 3b. 水珠本体：静止时实白，拖动时略微半透呈玻璃水珠感
        val thumbAlpha = (0.98f - 0.22f * dragT) * disabledAlpha
        drawCircle(
            color = Color.White.copy(alpha = thumbAlpha),
            radius = thumbRadius,
            center = thumbCenter,
        )

        // 3c. 受光沿口描边
        drawCircle(
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = (0.85f + 0.15f * dragT) * disabledAlpha),
                1f to activeTrackColor.copy(alpha = (0.22f + 0.18f * dragT) * disabledAlpha),
                startY = thumbCenter.y - thumbRadius,
                endY = thumbCenter.y + thumbRadius,
            ),
            radius = thumbRadius - 0.5.dp.toPx(),
            center = thumbCenter,
            style = Stroke(width = (0.8.dp + 0.4.dp * dragT).toPx()),
        )
    }
}
