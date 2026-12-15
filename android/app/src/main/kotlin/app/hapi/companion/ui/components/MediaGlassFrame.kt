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
    val pressedState = if (interactionSource != null) {
        interactionSource.collectIsPressedAsState()
    } else {
        remember { mutableStateOf(false) }
    }
    val pressed by pressedState
    val material = app.hapi.companion.ui.theme.hapiGlassMaterial()
    val lighting = app.hapi.companion.ui.theme.rememberLitRim(material, focused = pressed)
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
        .then(lighting.tracker)
        .drawWithContent {
            drawContent()
            lighting.drawEdgeLight(
                this,
                sheenHeight = (size.height * 0.10f).coerceAtMost(18.dp.toPx()),
                alphaScale = 0.25f,
            )
            lighting.drawRimBorder(this, shape, 0.5.dp.toPx())
        }
}
