package app.hapi.companion.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * 媒体玻璃边（MATERIAL_PLAN I-77，2026-12-12）。
 *
 * 图片自己不是玻璃，玻璃是包住图片的那圈边：外沿一道 0.5dp 线把图从页底分出来，
 * 内沿 1px 顶高光、顶部一条薄雾、底沿 1px 内阴影。图的本体一点不糊，中间完全
 * 清晰——V-01 允许材质表达「物体边界」，不允许盖住内容。
 *
 * 按下时整张缩到 0.985（图片面积大，用按钮的 0.96 会晃眼），沿口提亮；
 * 减弱动效时只提亮、不缩放。
 */
@Composable
fun Modifier.hapiMediaFrame(
    shape: Shape,
    interactionSource: MutableInteractionSource? = null,
): Modifier {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val pressedState = if (interactionSource != null) {
        interactionSource.collectIsPressedAsState()
    } else {
        remember { mutableStateOf(false) }
    }
    val pressed by pressedState
    val rimTop = when {
        dark -> Color.White.copy(alpha = if (pressed) 0.42f else 0.28f)
        else -> Color.White.copy(alpha = if (pressed) 0.85f else 0.60f)
    }
    val rimBottom = if (dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.12f)
    val press = if (interactionSource != null) {
        Modifier.hapiPressScale(
            interactionSource,
            pressedScale = HAPI_PRESS_SCALE_LARGE,
            glowShape = shape,
        )
    } else {
        Modifier
    }
    return this
        .then(press)
        .clip(shape)
        .drawWithContent {
            drawContent()
            val hairline = 1.dp.toPx()
            // 顶沿 1px 高光：玻璃和图片上沿的交界。
            drawLine(
                color = Color.White.copy(alpha = if (dark) 0.30f else 0.68f),
                start = Offset(0f, hairline / 2f),
                end = Offset(size.width, hairline / 2f),
                strokeWidth = hairline,
            )
            // 顶部落一层极薄的雾：只压最上面 10%，中间不碰。
            val mist = (size.height * 0.10f).coerceAtMost(18.dp.toPx())
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (dark) 0.05f else 0.08f),
                        Color.Transparent,
                    ),
                    startY = 0f,
                    endY = mist,
                ),
                size = Size(size.width, mist),
            )
            // 底沿 1px 内阴影：玻璃有厚度。
            drawLine(
                color = Color.Black.copy(alpha = if (dark) 0.22f else 0.10f),
                start = Offset(0f, size.height - hairline / 2f),
                end = Offset(size.width, size.height - hairline / 2f),
                strokeWidth = hairline,
            )
        }
        .border(0.5.dp, Brush.verticalGradient(listOf(rimTop, rimBottom)), shape)
}
