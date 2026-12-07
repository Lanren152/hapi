package app.hapi.companion.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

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
 * 卡片描边：0.5dp 细线。
 *
 * 白卡压在页底上只有 1.2:1 的对比，不画线就分不出「这是一张卡」。
 * 细线比阴影安静，也扛得住深色主题。曜夜用 28% 金线代替中性细线，
 * 其他主题走 `outlineVariant`。
 */
@Composable
fun hapiCardBorder(): BorderStroke {
    val signature = MaterialTheme.hapi.signature
    val color = signature?.copy(alpha = 0.28f) ?: MaterialTheme.colorScheme.outlineVariant
    return BorderStroke(0.5.dp, color)
}

/**
 * 主操作光晕（2026-12-07）：只给琉璃家族。
 *
 * 用主色的柔和外发光把「能按」的动作托起来；纸张家族保持原来的静止阴影。
 */
@Composable
fun Modifier.hapiActionGlow(color: Color, shape: Shape = CircleShape): Modifier {
    if (LocalHapiPalette.current != HapiPalette.GRAPHITE) return this
    return drawBehind {
        // 用模糊蒙版画一圈柔光：平台阴影在纯黑底上看不见。
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color.toArgb()
            style = android.graphics.Paint.Style.FILL
            alpha = (255 * 0.55f).toInt()
            maskFilter = android.graphics.BlurMaskFilter(
                15.dp.toPx(),
                android.graphics.BlurMaskFilter.Blur.NORMAL,
            )
        }
        val outline = shape.createOutline(size, layoutDirection, this)
        val canvas = drawContext.canvas.nativeCanvas
        when (outline) {
            is androidx.compose.ui.graphics.Outline.Rectangle -> {
                val r = outline.rect
                canvas.drawRect(r.left, r.top, r.right, r.bottom, paint)
            }
            is androidx.compose.ui.graphics.Outline.Rounded -> {
                val r = outline.roundRect
                val rectF = android.graphics.RectF(r.left, r.top, r.right, r.bottom)
                canvas.drawRoundRect(rectF, r.topLeftCornerRadius.x, r.topLeftCornerRadius.y, paint)
            }
            is androidx.compose.ui.graphics.Outline.Generic ->
                canvas.drawPath(outline.path.asAndroidPath(), paint)
        }
    }
}

/**
 * 菜单/小浮片的玻璃底（2026-12-07）：比底部浮层更实一点，保证条目文字
 * 压在任意页面内容上都读得清；页面在菜单展开时整页模糊，透出来的是磨砂。
 */
@Composable
fun hapiMenuSurfaceColor(): Color {
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return base.copy(alpha = if (dark) 0.58f else 0.72f)
}

/** 菜单沿口：上亮下暗的受光细边。 */
@Composable
fun hapiMenuBorder(): BorderStroke {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return BorderStroke(
        0.8.dp,
        if (dark) Color.White.copy(alpha = 0.20f) else Color.Black.copy(alpha = 0.10f),
    )
}

/** 常驻小浮片（归档胶囊等）：实一点，靠沿口高光立住，不跟页面内容打架。 */
@Composable
fun hapiFloatingChipColor(): Color {
    val base = MaterialTheme.hapi.glassSurface ?: MaterialTheme.colorScheme.surfaceContainerHigh
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return base.copy(alpha = if (dark) 0.92f else 0.94f)
}

/** 小浮片沿口：深色用白线，浅色用极浅的中性线。 */
@Composable
fun hapiFloatingChipBorder(): BorderStroke {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return BorderStroke(
        0.8.dp,
        if (dark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.06f),
    )
}

/**
 * 菜单玻璃面（2026-12-07）：窗口内绘制，才能用 Haze 采到同窗页面。
 * 30dp 背景模糊 + 菜单烟熏色 + 上亮下暗沿口 + 顶部柔光。
 */
@Composable
fun Modifier.hapiMenuGlassSurface(): Modifier {
    val shape = RoundedCornerShape(MaterialTheme.radii.card)
    val tint = hapiMenuSurfaceColor()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val hazeState = LocalHapiHazeState.current
    val haze = if (hazeState != null) {
        Modifier.hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = tint.compositeOver(MaterialTheme.colorScheme.background),
                tints = listOf(HazeTint(tint)),
                blurRadius = 30.dp,
                noiseFactor = 0f,
                fallbackTint = HazeTint(tint),
            ),
        )
    } else {
        Modifier.background(tint, shape)
    }
    val rim = if (dark) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.55f),
                Color.White.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.10f),
            ),
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color.White,
                Color.White.copy(alpha = 0.60f),
                Color.Black.copy(alpha = 0.08f),
            ),
        )
    }
    return this
        .clip(shape)
        .then(haze)
        .drawWithContent {
            val sheenHeight = 56.dp.toPx()
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (dark) 0.10f else 0.40f),
                        Color.Transparent,
                    ),
                    startY = 0f,
                    endY = sheenHeight,
                ),
                size = Size(size.width, sheenHeight),
            )
            drawRect(brush = hapiGrainBrush(), alpha = HAPI_GLASS_GRAIN_ALPHA)
            val hairline = 1.dp.toPx()
            drawLine(
                color = Color.White.copy(alpha = if (dark) 0.26f else 0.90f),
                start = Offset(0f, hairline / 2f),
                end = Offset(size.width, hairline / 2f),
                strokeWidth = hairline,
            )
            drawContent()
        }
        .border(0.8.dp, rim, shape)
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

/** 浮层背后的页面采样状态；由 HapiOverlayHost 提供，没有 Host 的场合为 null。 */
val LocalHapiHazeState = staticCompositionLocalOf<HazeState?> { null }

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
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    // 有 Host 时采真实背景：把整页画进采样层再模糊，浮层里看到的是压扁后的
    // 页面本身（磨砂玻璃）；没有 Host（预览、独立 Dialog）退回纯色半透。
    val hazeState = LocalHapiHazeState.current
    val haze = if (hazeState != null) {
        Modifier.hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = container.compositeOver(MaterialTheme.colorScheme.background),
                tints = listOf(HazeTint(container)),
                blurRadius = 48.dp,
                noiseFactor = 0f,
                fallbackTint = HazeTint(container),
            ),
        )
    } else {
        Modifier.background(container, shape)
    }

    // 沿口受光：上亮下暗的一圈细边，配合顶部柔光罩做出玻璃的厚度感。
    val rim = if (dark) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.55f),
                Color.White.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.10f),
            ),
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color.White,
                Color.White.copy(alpha = 0.60f),
                Color.Black.copy(alpha = 0.08f),
            ),
        )
    }

    return this
        .clip(shape)
        .then(haze)
        .drawWithContent {
            // 顶部柔光罩：受光面压在模糊层上、文字下。
            val sheenHeight = 88.dp.toPx()
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (dark) 0.10f else 0.40f),
                        Color.Transparent,
                    ),
                    startY = 0f,
                    endY = sheenHeight,
                ),
                size = Size(size.width, sheenHeight),
            )
            // 颗粒压在底色上、文字下；SrcOver + 逐像素 alpha，API 26 稳定。
            drawRect(
                brush = hapiGrainBrush(),
                alpha = HAPI_GLASS_GRAIN_ALPHA,
            )
            val hairline = 1.dp.toPx()
            drawLine(
                color = Color.White.copy(alpha = if (dark) 0.30f else 0.90f),
                start = Offset(0f, hairline / 2f),
                end = Offset(size.width, hairline / 2f),
                strokeWidth = hairline,
            )
            drawContent()
        }
        .border(0.8.dp, rim, shape)
}
