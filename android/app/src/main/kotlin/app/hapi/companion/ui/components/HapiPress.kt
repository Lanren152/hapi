package app.hapi.companion.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import app.hapi.companion.ui.theme.Motion

internal const val HAPI_PRESS_SCALE = 0.96f

internal fun hapiPressScaleTarget(
    pressed: Boolean,
    enabled: Boolean,
    motionEnabled: Boolean,
): Float = if (pressed && enabled && motionEnabled) HAPI_PRESS_SCALE else 1f

/**
 * 主/次操作的共用按压反馈：只观察 interactionSource，不接管 ripple 或点击。
 *
 * - 按下 90ms 到 0.96；松开用轻微 spring 回到 1。
 * - 系统减弱动效时直接保持 1，ripple 仍由原按钮/indication 负责。
 */
@Composable
fun Modifier.hapiPressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val motionEnabled = ValueAnimator.areAnimatorsEnabled()
    val scale = remember { Animatable(1f) }
    LaunchedEffect(pressed, enabled, motionEnabled) {
        val target = hapiPressScaleTarget(pressed, enabled, motionEnabled)
        if (!motionEnabled || !enabled) {
            scale.snapTo(1f)
        } else if (target < 1f) {
            scale.animateTo(target, Motion.spatialOut(Motion.Micro))
        } else {
            scale.animateTo(
                1f,
                Motion.Springs.Press,
            )
        }
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}
