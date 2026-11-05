package app.hapi.companion.ui.components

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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
    val transition = rememberInfiniteTransition(label = "status-dot")
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 900), RepeatMode.Reverse),
        label = "status-dot-pulse",
    )
    androidx.compose.foundation.layout.Box(
        modifier = modifier
            .size(size)
            .alpha(if (pulsing) pulse else 1f)
            .clip(CircleShape)
            .background(color),
    )
}
