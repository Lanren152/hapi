package app.hapi.companion.ui.theme

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * 沿口扫光（V2 §P2.2，2026-12-14）：玻璃边缘跑过一道 280ms 的高光。
 *
 * 用途是**状态确认**：输入条获得焦点、思考结束收起、长按删除完成——
 * 这些时刻内容本身没有明显变化，光扫一下比弹个提示轻，也不打断读屏。
 *
 * 实现：把玻璃形状转成 Path，用 PathMeasure 取一段固定比例（默认 32%）的
 * 弧长，沿周长从 0 走到 1；透明度按 sin(π·p) 起落，首尾都不留痕迹。
 * 只画描边，不碰内容，不改布局。
 *
 * [trigger] 为 true 的瞬间播一次；变回 false 只是取消，不反向播放。
 * 系统减弱动效时整个效果跳过。
 */
@Composable
fun Modifier.hapiRimSweep(
    shape: Shape,
    trigger: Boolean,
    color: Color = Color.White,
    durationMillis: Int = Motion.RimSweep,
    bandFraction: Float = 0.32f,
    strokeWidth: Dp = 1.4.dp,
): Modifier {
    val sweep = remember { Animatable(0f) }
    // 首帧不播：进页面时 trigger 可能本来就是 true（例如「没在思考」），
    // 那不是一个状态变化，扫光留给真正的 false→true。
    var firstComposition by remember { mutableStateOf(true) }
    LaunchedEffect(trigger) {
        if (firstComposition) {
            firstComposition = false
            return@LaunchedEffect
        }
        if (!trigger) {
            sweep.snapTo(0f)
            return@LaunchedEffect
        }
        if (!ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        sweep.snapTo(0f)
        sweep.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis, easing = LinearEasing),
        )
    }
    return drawWithContent {
        drawContent()
        val p = sweep.value
        if (p <= 0f || p >= 1f) return@drawWithContent
        drawRimSweep(shape, p, color, bandFraction, strokeWidth.toPx())
    }
}

private fun DrawScope.drawRimSweep(
    shape: Shape,
    progress: Float,
    color: Color,
    bandFraction: Float,
    strokePx: Float,
) {
    val outline = shape.createOutline(size, LayoutDirection.Ltr, this)
    val path = when (outline) {
        is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
        is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
        is Outline.Generic -> outline.path
    }
    val measure = android.graphics.PathMeasure(path.asAndroidPath(), false)
    val length = measure.length
    if (length <= 0f) return
    val band = (length * bandFraction).coerceAtMost(length)
    val head = length * progress
    val start = (head - band).coerceAtLeast(0f)
    val end = head.coerceAtMost(length)
    if (end <= start) return
    val segment = android.graphics.Path()
    measure.getSegment(start, end, segment, true)
    val alpha = (sin(PI * progress).coerceIn(0.0, 1.0)).toFloat() * color.alpha
    drawPath(
        path = segment.asComposePath(),
        color = color.copy(alpha = alpha),
        style = Stroke(width = strokePx, cap = StrokeCap.Round),
    )
}

/** 供测试/预览用：给定进度，返回扫光当前应该出现的透明度。 */
internal fun rimSweepAlpha(progress: Float): Float =
    sin(PI * progress.coerceIn(0f, 1f)).toFloat().coerceIn(0f, 1f)
