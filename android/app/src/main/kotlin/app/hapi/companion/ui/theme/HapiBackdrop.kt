package app.hapi.companion.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlin.math.max

/**
 * 页面背景（2026-11-03）。
 *
 * 高级感有一半来自这里：**页面是一条极淡的竖向渐变，再叠两团几乎看不见的光**。
 * 玻璃和卡片背后有了可「透」的颜色，才不像糊在平板上。
 *
 * - 经典主题：上下同色、无光晕——退化成一块纯色，和改动前像素一致。
 * - 升级主题：浅色是晨雾纸面，深色是炭灰石板；右上主色光、左下暖光。
 *
 * 光的位置和大小照 dsh-Go：右上 `(0.92w, 0)`、半径 `0.62 × 长边`；左下
 * `(0, h)`、半径 `0.55 × 长边`。数字看着大，但颜色本身只有 0.2 上下的透明度，
 * 肉眼只觉得「有点透亮」，看不出是两个圆。
 *
 * 用法：`HapiTheme` 在根部铺一层 `fillMaxSize`，页面自己的 Scaffold 底色设成
 * `Color.Transparent` 就能透出来。
 */
@Immutable
data class HapiBackdropColors(
    val top: Color,
    val bottom: Color,
    val glowPrimary: Color? = null,
    val glowSecondary: Color? = null,
)

val LocalHapiBackdrop = staticCompositionLocalOf {
    HapiBackdropColors(top = Color.Transparent, bottom = Color.Transparent)
}

@Composable
fun HapiBackdrop(modifier: Modifier = Modifier) {
    val colors = LocalHapiBackdrop.current
    Canvas(modifier.fillMaxSize()) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(colors.top, colors.bottom),
                startY = 0f,
                endY = size.height,
            ),
        )
        val longest = max(size.width, size.height)
        // 光心放在屏幕中部偏侧，**不要贴着顶边**：顶栏是不透明的，光一贴顶
        // 就会在顶栏下沿切出一条硬边（2026-11-04 曹大人报的「颜色断层」）。
        // 两团光都做成大半径、低透明度，是一层环境色，不是一个亮点。
        colors.glowPrimary?.let { glow ->
            // 光心压到 0.46h（2026-11-05）：太靠上会把标题栏下方的页面提亮，
            // 跟遮罩色拉出一道硬边。
            val center = Offset(size.width * 0.86f, size.height * 0.46f)
            val radius = longest * 0.85f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glow, glow.copy(alpha = 0f)),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }
        colors.glowSecondary?.let { glow ->
            val center = Offset(size.width * 0.08f, size.height * 0.85f)
            val radius = longest * 0.75f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glow, glow.copy(alpha = 0f)),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }
    }
}
