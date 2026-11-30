package app.hapi.companion.ui.components

import android.graphics.Paint
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 均匀、扩散的卡片投影（iOS `.shadow(color:radius:y:)`，2026-11-22 A12）。
 *
 * Material elevation 的阴影按「光从屏幕上方来」打，卡片底边会压出一坨暗影，
 * 在细描边卡片下面看着像抹了一道灰；这里改成把卡片形状整体模糊一份画在下面。
 * [fill] 必须是卡片自己的不透明底色（它垫在卡片下面）。
 *
 * 硬件加速的形状阴影层要 API 28+；更老的机器只画不投影，保留细描边。
 *
 * 画在节点边界**之外**：祖先节点不能裁剪（material3 的 `Surface` 会裁内容），
 * 否则模糊会被切成硬边。用法：`Modifier.drawWithCache { softShadow(...) }`。
 * 刻意不做成 `Modifier` 工厂——本仓库这套 AGP 的 Compose lint
 * `ModifierDeclarationDetector` 会在 app 模块的工厂上崩。
 */
fun CacheDrawScope.softShadow(
    fill: Color,
    cornerRadius: Dp,
    shadowColor: Color = Color.Black.copy(alpha = 0.08f),
    blur: Dp = 8.dp,
    offsetY: Dp = 2.dp,
): DrawResult {
    val radius = cornerRadius.toPx()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fill.toArgb()
        setShadowLayer(blur.toPx(), 0f, offsetY.toPx(), shadowColor.toArgb())
    }
    return onDrawBehind {
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, radius, radius, paint)
        }
    }
}
