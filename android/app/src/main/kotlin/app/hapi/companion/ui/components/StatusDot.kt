package app.hapi.companion.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.Motion

/**
 * 统一的状态圆点：全 App 表达「在跑 / 完成 / 等你 / 失败 / 空闲」都用它。
 *
 * 之所以抽出来，是因为以前状态栏、工具行各画各的（转圈、药丸、对勾），
 * 同一件事有好几种样子。现在形状、颜色语义、脉冲行为都只有一份。
 *
 * 颜色从 [app.hapi.companion.ui.theme.HapiStatus] 取；**颜色只用在圆点上**，
 * 旁边的文字用常规前景色，避免低对比度的小字彩色文本。
 *
 * 纯装饰：不产生语义节点、不注册手势，读屏应当由旁边的文字承担。
 */
@Composable
fun StatusDot(
    color: Color,
    modifier: Modifier = Modifier,
    /** 进行中的状态才脉冲；完成/失败/空闲保持静止。 */
    pulsing: Boolean = false,
    size: Dp = 7.dp,
) {
    // 只有真正在跑的状态才创建无限动画。以前每颗灰点也建一条 transition，
    // 每帧读 alpha，列表里几十颗点会白跑动画、白触发重组。
    // 系统关闭动画时长（开发者选项/省电模式）时直接静止，满足减弱动态效果。
    val animated = pulsing && android.animation.ValueAnimator.areAnimatorsEnabled()
    // V2 §P2.3（2026-12-14）：呼吸点 = 透明度 1→0.35 + 尺寸 1→0.88 同步起伏，
    // 周期仍是 Breath（2400ms）。只改透明度的那版读起来像「闪烁」，加了尺寸
    // 收缩才像在呼吸。列表里的静止点仍然零动画（不建 transition）。
    val alpha = if (animated) {
        val transition = rememberInfiniteTransition(label = "status-dot")
        val pulse by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(
                tween(durationMillis = Motion.Breath, easing = LinearEasing),
                RepeatMode.Reverse,
            ),
            label = "status-dot-pulse",
        )
        pulse
    } else {
        1f
    }
    val scale = if (animated) {
        val transition = rememberInfiniteTransition(label = "status-dot-scale")
        val breathe by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.88f,
            animationSpec = infiniteRepeatable(
                tween(durationMillis = Motion.Breath, easing = LinearEasing),
                RepeatMode.Reverse,
            ),
            label = "status-dot-breathe",
        )
        breathe
    } else {
        1f
    }
    androidx.compose.foundation.layout.Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(alpha)
            .clip(CircleShape)
            .background(color),
    )
}
