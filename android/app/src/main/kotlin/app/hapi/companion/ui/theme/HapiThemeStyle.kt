package app.hapi.companion.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp

/**
 * 材质与控件的公共取值（2026-11-04 合并主题后只剩一套）。
 *
 * 规范见 `android/DESIGN.md`。这里只留三个出口：卡片底色、卡片描边、顶栏配色。
 */

/**
 * 卡片底色。
 *
 * 纸张家族是不透明白；琉璃家族传入的本来就是半透玻璃色，原样返回即可。
 * 保留函数是为了以后要改卡面时只动一处。
 */
@Composable
fun hapiCardColor(base: Color): Color = base

/**
 * 卡片描边。
 *
 * 纸张家族 0.5dp 细线；曜夜用 28% 金线。琉璃深色换成玻璃高光边：
 * 顶部 55% 白往下收到 7%，这就是玻璃沿口最亮的那一圈光。
 */
@Composable
fun hapiCardBorder(): BorderStroke {
    val hapi = MaterialTheme.hapi
    if (hapi.glassSurface != null && hapi.isDark) return hapiGlassRim()
    val signature = hapi.signature
    val color = signature?.copy(alpha = 0.28f) ?: MaterialTheme.colorScheme.outlineVariant
    return BorderStroke(0.5.dp, color)
}

/** 琉璃的玻璃沿口：一束自上而下的白光。浅色版退回普通细线。 */
@Composable
fun hapiGlassRim(): BorderStroke {
    if (!MaterialTheme.hapi.isDark) {
        return BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    return BorderStroke(
        0.7.dp,
        Brush.verticalGradient(
            0.0f to Color.White.copy(alpha = 0.55f),
            0.45f to Color.White.copy(alpha = 0.18f),
            1.0f to Color.White.copy(alpha = 0.07f),
        ),
    )
}

/**
 * 卡面里的一层反光罩：顶部 12% 白 → 中段透明 → 底部 12% 黑。
 *
 * 这一层把「半透明填充」变成「有厚度的玻璃」：上沿吃光、下沿积影。
 * 只给琉璃深色用；浅色白卡不需要，纸张家族完全不叠。
 */
@Composable
fun Modifier.hapiGlassSheen(shape: Shape): Modifier {
    val hapi = MaterialTheme.hapi
    if (hapi.glassSurface == null || !hapi.isDark) return this
    return background(
        // 斜向眩光：光从左上来，扫过上半张卡面。
        Brush.linearGradient(
            0.0f to Color.White.copy(alpha = 0.07f),
            0.42f to Color.Transparent,
        ),
        shape,
    ).background(
        Brush.verticalGradient(
            0.0f to Color.White.copy(alpha = 0.14f),
            0.22f to Color.White.copy(alpha = 0.03f),
            0.65f to Color.Transparent,
            1.0f to Color.Black.copy(alpha = 0.14f),
        ),
        shape,
    )
}

/**
 * 顶栏配色：容器透明，底色交给页面和浮层遮罩（[HapiOverlayScaffold]）。
 *
 * 还留着这个函数是给非浮层的老页面兜底；新页面一律走浮层。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun hapiTopBarColors(): TopAppBarColors =
    TopAppBarDefaults.centerAlignedTopAppBarColors(
        containerColor = Color.Transparent,
        scrolledContainerColor = Color.Transparent,
    )

/** 弹层顶部圆角，跟家族圆角档走（纸张 28 / 琉璃 30）。 */
@Composable
private fun hapiSheetShape(): RoundedCornerShape = RoundedCornerShape(
    topStart = MaterialTheme.radii.sheet,
    topEnd = MaterialTheme.radii.sheet,
)

/** 92–95% 不透明；文字对比度不靠背后模糊。 */
private const val HAPI_GLASS_SURFACE_ALPHA = 0.94f
private const val HAPI_GLASS_GRAIN_ALPHA = 0.03f
private const val HAPI_GLASS_TOP_HIGHLIGHT_ALPHA = 0.10f
private const val HAPI_GLASS_BORDER_WIDTH_DP = 0.5f

/**
 * 假玻璃浮层（GlassSurface 的 faux 版，2026-11-23）。
 *
 * 纸张家族：`surfaceContainerHigh` 94%；琉璃：`glassSurface`（深 90% 近黑 /
 * 浅 91% 奶白）。统一加 0.5dp 描边 + 顶部 1px 高光 + 3% 静态颗粒。
 * 不承诺折射、不用 RenderEffect/Blur，API 26 全支持。只给底部浮层的容器用，
 * 不铺卡片/页面。真玻璃的 backdrop blur 需要 API 31+ 离屏合成，本版不做。
 */
@Composable
fun Modifier.hapiGlassSurface(): Modifier {
    val fallbackOutline = MaterialTheme.hapi.signature?.copy(alpha = 0.28f)
        ?: MaterialTheme.colorScheme.outlineVariant
    // 玻璃家族给的是近黑/奶白的深色半透层；纸张家族继续用 94% 容器色。
    val container = MaterialTheme.hapi.glassSurface
        ?: MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = HAPI_GLASS_SURFACE_ALPHA)
    val shape = hapiSheetShape()
    return this
        .clip(shape)
        .background(container, shape)
        .drawWithContent {
            // 颗粒压在底色上、文字下；SrcOver + 逐像素 alpha，API 26 稳定。
            drawRect(
                brush = hapiGrainBrush(),
                alpha = HAPI_GLASS_GRAIN_ALPHA,
            )
            val hairline = 1.dp.toPx()
            drawLine(
                color = Color.White.copy(alpha = HAPI_GLASS_TOP_HIGHLIGHT_ALPHA),
                start = Offset(0f, hairline / 2f),
                end = Offset(size.width, hairline / 2f),
                strokeWidth = hairline,
            )
            drawContent()
        }
        .border(HAPI_GLASS_BORDER_WIDTH_DP.dp, SolidColor(fallbackOutline), shape)
}
