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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.LayoutDirection
import app.hapi.companion.ui.theme.Motion

/** 小控件（图标按钮、胶囊）按下缩到 0.97；V2 统一值。 */
internal const val HAPI_PRESS_SCALE = 0.97f

/** 大控件（图片、整行、卡片）最多 0.985，再大就晃眼。 */
internal const val HAPI_PRESS_SCALE_LARGE = 0.985f

/** V2 §P0.3：统一按压高光——8% 白，盖在控件自己的形状上。 */
internal const val HAPI_PRESS_GLOW_ALPHA = 0.08f

internal fun hapiPressScaleTarget(
    pressed: Boolean,
    enabled: Boolean,
    motionEnabled: Boolean,
    scale: Float = HAPI_PRESS_SCALE,
): Float = if (pressed && enabled && motionEnabled) scale else 1f

/**
 * 主/次操作的共用按压反馈（2026-12-14 V2 §P0.3）。
 *
 * - 按下：90ms 线性收到 [pressedScale]（小控件 0.97，大控件 0.985）；
 * - 松开：SpringSnappy 弹回 1，带一点过冲，手感是「玻璃被按了一下」；
 * - 高光：同一条按压状态驱动的 8% 白色覆膜，沿 [glowShape] 裁剪，
 *   只盖住控件自己的形状，不会溢出到页面；
 * - 系统减弱动效时一律保持 1、不画高光。
 *
 * 它只观察 interactionSource，不接管点击，所以调用方仍用原来的 clickable /
 * 按钮组件。玻璃控件应当同时关掉 M3 ripple（indication = null），
 * 否则水波会和这层覆膜打架。
 */
@Composable
fun Modifier.hapiPressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = HAPI_PRESS_SCALE,
    glowShape: Shape? = null,
    glow: Boolean = true,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val motionEnabled = ValueAnimator.areAnimatorsEnabled()
    val scale = remember { Animatable(1f) }
    val glowAlpha = remember { Animatable(0f) }
    LaunchedEffect(pressed, enabled, motionEnabled, pressedScale) {
        val target = hapiPressScaleTarget(pressed, enabled, motionEnabled, pressedScale)
        if (!motionEnabled || !enabled) {
            scale.snapTo(1f)
            glowAlpha.snapTo(0f)
            return@LaunchedEffect
        }
        if (target < 1f) {
            scale.animateTo(target, Motion.effects<Float>(Motion.Micro))
            glowAlpha.animateTo(HAPI_PRESS_GLOW_ALPHA, Motion.effects<Float>(Motion.Micro))
        } else {
            scale.animateTo(1f, Motion.Springs.snappy<Float>())
            glowAlpha.animateTo(0f, Motion.effects<Float>(Motion.Quick))
        }
    }
    val glowModifier = if (glow && glowShape != null) {
        Modifier.drawWithContent {
            drawContent()
            val alpha = glowAlpha.value
            if (alpha > 0.001f) drawPressGlow(glowShape, alpha)
        }
    } else {
        Modifier
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }.then(glowModifier)
}

/**
 * 按压覆膜：8% 白铺满控件形状。
 *
 * 用 `drawOutline` 而不是 `clipPath + drawRect`：胶囊/圆角形状下前者是几何路径，
 * 边缘不会出现矩形裁切的直角；这也是 V2 要求的「只亮自己那一块」。
 */
private fun DrawScope.drawPressGlow(shape: Shape, alpha: Float) {
    val outline: Outline = shape.createOutline(size, LayoutDirection.Ltr, this)
    drawIntoCanvas { canvas ->
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            this.alpha = (255 * alpha).toInt()
        }
        when (outline) {
            is Outline.Rectangle -> canvas.nativeCanvas.drawRect(
                outline.rect.left,
                outline.rect.top,
                outline.rect.right,
                outline.rect.bottom,
                paint,
            )
            is Outline.Rounded -> canvas.nativeCanvas.drawRoundRect(
                outline.roundRect.left,
                outline.roundRect.top,
                outline.roundRect.right,
                outline.roundRect.bottom,
                outline.roundRect.topLeftCornerRadius.x,
                outline.roundRect.topLeftCornerRadius.y,
                paint,
            )
            is Outline.Generic -> canvas.nativeCanvas.drawPath(outline.path.asAndroidPath(), paint)
        }
    }
}
