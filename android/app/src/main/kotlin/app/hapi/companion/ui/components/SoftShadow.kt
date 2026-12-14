package app.hapi.companion.ui.components

import android.graphics.Paint
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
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

/**
 * 两层投影（V-14，2026-12-12）：贴边的近影压出接触感，散开的远影交代高度，
 * 两层共用同一个光源方向（正下方略偏），只给浅色主题的浮起容器用。
 *
 * 深色主题不投影：黑影压在墨绿底上只会糊成一圈脏边，层次靠沿口。
 */
fun CacheDrawScope.softShadowTwoLayer(
    fill: Color,
    cornerRadius: Dp,
    contactAlpha: Float = 0.06f,
    ambientAlpha: Float = 0.05f,
    contactBlur: Dp = 4.dp,
    contactOffsetY: Dp = 1.dp,
    ambientBlur: Dp = 18.dp,
    ambientOffsetY: Dp = 6.dp,
    // 卡片贴在分组里时，阴影只能往下散：往上散会盖在上一行的卡面上，
    // 在组内压出一条暗带。裁掉上沿之外的模糊，只留接触边和下方环境影。
    clipAbove: Boolean = false,
): DrawResult {
    val radius = cornerRadius.toPx()
    val contact = if (contactAlpha > 0f) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fill.toArgb()
            setShadowLayer(contactBlur.toPx(), 0f, contactOffsetY.toPx(), Color.Black.copy(alpha = contactAlpha).toArgb())
        }
    } else null
    val ambient = if (ambientAlpha > 0f) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fill.toArgb()
            setShadowLayer(ambientBlur.toPx(), 0f, ambientOffsetY.toPx(), Color.Black.copy(alpha = ambientAlpha).toArgb())
        }
    } else null
    return onDrawBehind {
        if (clipAbove) clipRect(top = 0f) {
            drawIntoCanvas { canvas ->
                // 先远后近：远影的填充会被近影盖住，只有散开的部分留在外面。
                if (ambient != null) {
                    canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, radius, radius, ambient)
                }
                if (contact != null) {
                    canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, radius, radius, contact)
                }
            }
        } else {
            drawIntoCanvas { canvas ->
                if (ambient != null) {
                    canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, radius, radius, ambient)
                }
                if (contact != null) {
                    canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, radius, radius, contact)
                }
            }
        }
    }
}
