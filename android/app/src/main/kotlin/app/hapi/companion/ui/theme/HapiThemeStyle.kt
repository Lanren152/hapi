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
import androidx.compose.ui.draw.drawWithCache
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.components.softShadowTwoLayer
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
    return BorderStroke(0.5.dp, hapiPaperMaterial().rimMiddle)
}

/**
 * 纸面卡的抬起（2026-12-13，由界面审阅方案里的「卡片投影 4% / 12dp」收敛而来）。
 *
 * 浅色家族：白卡压在浅底上只靠 0.5dp 细线分层，整页读起来是平的。按 V-14 补
 * 两层软影——接触层 4dp 模糊 / 1dp 下移，环境层 12dp 模糊 / 4dp 下移，各 4%
 * 黑，光统一从左上；只在浅色画，深色不投影（黑影压墨绿会糊边）。
 *
 * 深色家族：改在卡片顶沿画 1px 6% 白线，给卡面一条受光边；绘制放在内容之后，
 * 只压在最顶上那一条，正文有 16dp 以上内边距，碰不到字。
 *
 * [grouped]：卡片是分组里的一行时只留向下的影，向上的模糊会盖在上一行卡面上，
 * 组内压出一条暗带。
 */
@Composable
fun Modifier.hapiCardLift(
    fill: Color,
    radius: Dp,
    grouped: Boolean = false,
    topLight: Boolean = true,
): Modifier {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    if (dark) {
        if (!topLight) return this
        return drawWithContent {
            drawContent()
            val inset = radius.toPx() * 0.7f
            if (size.width > inset * 2f) {
                drawLine(
                    color = Color.White.copy(alpha = 0.06f),
                    start = Offset(inset, 0.5.dp.toPx()),
                    end = Offset(size.width - inset, 0.5.dp.toPx()),
                    strokeWidth = 1.dp.toPx(),
                )
            }
        }
    }
    return drawWithCache {
        softShadowTwoLayer(
            fill = fill,
            cornerRadius = radius,
            contactAlpha = 0.04f,
            ambientAlpha = 0.04f,
            contactBlur = 4.dp,
            contactOffsetY = 1.dp,
            ambientBlur = 12.dp,
            ambientOffsetY = 4.dp,
            clipAbove = grouped,
        )
    }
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
fun Modifier.hapiMenuGlassSurface(
    lensKey: Any? = null,
    lensRadius: Dp = 24.dp,
    lensEdge: Dp = 8.dp,
): Modifier {
    val shape = RoundedCornerShape(MaterialTheme.radii.card)
    val tint = hapiMenuSurfaceColor()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val lensModifier = if (hapiLensAvailable(lensKey)) {
        Modifier.hapiLensRegion(lensKey, lensRadius, lensEdge, tint)
    } else {
        Modifier
    }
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
    val material = hapiGlassMaterial()
    return this
        .clip(shape)
        .then(lensModifier)
        .then(haze)
        .drawWithContent {
            drawGlassEdgeLight(material = material, sheenHeight = 20.dp.toPx())
            drawRect(brush = hapiGrainBrush(), alpha = material.grainAlpha)
            val hairline = 1.dp.toPx()
            drawLine(
                color = Color.White.copy(alpha = if (dark) 0.26f else 0.90f),
                start = Offset(0f, hairline / 2f),
                end = Offset(size.width, hairline / 2f),
                strokeWidth = hairline,
            )
            drawContent()
        }
        .border(0.8.dp, material.rimBrush(), shape)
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

/**
 * 玻璃沿口的光照层（2026-12-12 定稿）。
 *
 * 液态玻璃的形态是「边缘把背后的东西轻轻弯折、中间保持清晰」。没有离屏折射
 * 的成本档里只剩三件能画的东西：顶沿一道窄雾、底沿一圈内阴影，加上调用方
 * 那圈 0.5dp 受光沿口；1px 顶高光由调用方画。四件都是静态的——玻璃的「液态」
 * 来自沿口曲线的连续，不来自反光漂移。V-01 要求发光只表达状态和层级，
 * 没有信息量的漂移光池属于装饰，2026-12-12 删掉。
 *
 * 调用方负责 clip 到形状；这里只绘制，不改测量、不注册语义。
 */
private fun DrawScope.drawGlassEdgeLight(
    material: HapiMaterial,
    sheenHeight: Float,
) {
    // 顶沿薄雾：只占顶部一条窄带，越往下越透明，中间区域一点不压。
    if (material.sheenAlpha > 0f) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = material.sheenAlpha),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = sheenHeight,
            ),
            size = Size(size.width, sheenHeight),
        )
    }
    // 底沿内阴影：最后 1dp–2dp 压暗，玻璃才有厚度，不是一张贴纸。
    if (material.innerShadeAlpha > 0f) {
        val shadeHeight = (size.height * 0.10f).coerceAtMost(2.dp.toPx()).coerceAtLeast(1.dp.toPx())
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.Black.copy(alpha = material.innerShadeAlpha),
                ),
                startY = size.height - shadeHeight,
                endY = size.height,
            ),
            topLeft = Offset(0f, size.height - shadeHeight),
            size = Size(size.width, shadeHeight),
        )
    }
}

/** 玻璃沿口：从上到下的三档受光，直接给 `border` 用。 */
private fun HapiMaterial.rimBrush(): Brush = Brush.verticalGradient(
    listOf(rimTop, rimMiddle, rimBottom),
)

/**
 * 浮层玻璃（GlassSurface，2026-11-23；2026-12-13 接真折射）。
 *
 * 纸张家族：`surfaceContainerHigh` 94%；琉璃：`glassSurface`（深 50% 墨绿灰 /
 * 浅 90% 白），有 Haze Host 时采整页真模糊，否则退回半透色。
 * 2026-12-13 起，传 [lensKey] 且设备是 API 33+ 的琉璃浮层会在沿口内侧
 * [lensEdge] 宽的一圈里做 AGSL 折射（见 HapiLiquidLens），罩子同时减半透明，
 * 让背后的页面透进来；其他情况仍是 0.5dp 描边 + 1px 高光 + 3% 颗粒这套画法。
 */
@Composable
fun Modifier.hapiGlassSurface(
    lensKey: Any? = null,
    lensRadius: Dp = 30.dp,
    lensEdge: Dp = 14.dp,
): Modifier {
    // 玻璃家族给的是半透墨绿灰/白；纸张家族退回 94% 容器色。
    val material = hapiGlassMaterial()
    val container = material.fill
    val shape = hapiSheetShape()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    // API 33+ 的浮层也接真折射：沿口内侧那圈弯折背后的模糊画面。
    // 真折射是琉璃家族的特性；纸张家族保持它们自己的纸面语言。
    val lensOn = hapiLensAvailable(lensKey)
    val lensModifier = if (lensOn) {
        Modifier.hapiLensRegion(lensKey, lensRadius, lensEdge, material.fill)
    } else {
        Modifier
    }
    // 有真折射时罩子要更透：模糊交给 Haze，边缘弯折交给着色器，
    // 底色只负责把字托住，不负责把页面盖死。
    val tint = if (lensOn) {
        container.copy(alpha = container.alpha * 0.5f)
    } else {
        container
    }

    // 有 Host 时采真实背景：把整页画进采样层再模糊，浮层里看到的是压扁后的
    // 页面本身（磨砂玻璃）；没有 Host（预览、独立 Dialog）退回纯色半透。
    val hazeState = LocalHapiHazeState.current
    val haze = if (hazeState != null) {
        Modifier.hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = tint.compositeOver(MaterialTheme.colorScheme.background),
                tints = listOf(HazeTint(tint)),
                blurRadius = 48.dp,
                noiseFactor = 0f,
                fallbackTint = HazeTint(tint),
            ),
        )
    } else {
        Modifier.background(tint, shape)
    }

    return this
        .clip(shape)
        .then(lensModifier)
        .then(haze)
        .drawWithContent {
            drawGlassEdgeLight(
                material = material,
                // 浮层大、受光带要窄：88dp 时第一行像换了块底，收到 24dp 只剩一道亮沿。
                sheenHeight = 24.dp.toPx(),
            )
            // 颗粒压在底色上、文字下；SrcOver + 逐像素 alpha，API 26 稳定。
            drawRect(
                brush = hapiGrainBrush(),
                alpha = material.grainAlpha,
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
        .border(0.8.dp, material.rimBrush(), shape)
}

/**
 * 液态玻璃条（2026-12-12）：贴在页面里的常驻玻璃，比如输入条。
 *
 * 2026-12-13 起在 API 33+ 接真折射：传 [lensKey] 的玻璃把矩形登记给
 * [LocalHapiLiquidLens]，根部着色器在沿口内侧 [lensEdge] 宽的一圈里弯折
 * 背后的真实画面（列表、图片、文字都跟着弯），中心保持清晰。没有 AGSL 的
 * 设备退回旧画法：半透底色 + 顶沿薄雾 + 底沿内阴影 + 0.5dp 受光沿口。
 *
 * 透镜带要窄于玻璃内边距，否则带里的前景字会被弯；[lensRadius] 只影响
 * 着色器里的圆角，和传入的 [shape] 对上即可。
 */
@Composable
fun Modifier.hapiLiquidGlass(
    shape: Shape,
    focused: Boolean = false,
    lensKey: Any? = null,
    lensRadius: Dp = 24.dp,
    lensEdge: Dp = 12.dp,
    /**
     * 背后内容的采样源（2026-12-13）：传了就在玻璃底下垫一层真模糊——
     * 输入条压在聊天流上，滚动中的字从玻璃后面过，化开才像玻璃；
     * 不传就仍是半透底色，背后没内容时两种情况看起来一样。
     */
    hazeState: HazeState? = null,
    /**
     * 换成自己的一层颜色（2026-12-13 曹大人：自己的气泡也要液态玻璃）。
     * 玉色气泡不能走通用墨绿灰，传进来只替换填充，沿口、薄雾、颗粒照旧。
     */
    fillOverride: Color? = null,
    /** 背后采样模糊半径（V2.1 第二档：顶栏胶囊 20dp）。 */
    blurRadius: Dp = 24.dp,
): Modifier {
    if (MaterialTheme.hapi.glassSurface == null) return this
    val material = hapiGlassMaterial()
    val lensOn = hapiLensAvailable(lensKey)
    // 有真折射时玻璃可以更清：中间的清晰度交给透镜，不靠厚底罩。
    val fill = fillOverride ?: if (lensOn) {
        material.fill.copy(alpha = material.fill.alpha * 0.62f)
    } else {
        material.fill
    }
    val lensModifier = if (lensOn) {
        // 透镜环回渗的是这块玻璃自己的罩色：气泡传了 fillOverride 时
        // 回渗玉色，不是通用墨绿灰（2026-12-13）。
        Modifier.hapiLensRegion(lensKey, lensRadius, lensEdge, fill)
    } else {
        Modifier
    }
    // 有采样源就把「背后」交给 Haze：模糊 + 罩色一次画完；没有就退回半透底色。
    val backdrop = if (hazeState != null) {
        Modifier.hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = fill.compositeOver(MaterialTheme.colorScheme.background),
                tints = listOf(HazeTint(fill)),
                blurRadius = blurRadius,
                noiseFactor = 0f,
                fallbackTint = HazeTint(fill),
            ),
        )
    } else {
        Modifier.background(fill, shape)
    }
    // 聚焦是一条状态：沿口提亮（上沿最明显），不换色、不加光晕（V-01）。
    val rim = if (focused) {
        Brush.verticalGradient(
            listOf(
                material.rimTop.copy(alpha = (material.rimTop.alpha * 1.5f).coerceAtMost(1f)),
                material.rimMiddle.copy(alpha = (material.rimMiddle.alpha * 1.4f).coerceAtMost(1f)),
                material.rimBottom,
            ),
        )
    } else {
        material.rimBrush()
    }
    return this
        .clip(shape)
        .then(lensModifier)
        .then(backdrop)
        .drawWithContent {
            drawGlassEdgeLight(
                material = material,
                sheenHeight = (if (focused) 22.dp else 16.dp).toPx(),
            )
            drawRect(brush = hapiGrainBrush(), alpha = material.grainAlpha)
            drawContent()
        }
        .border(0.5.dp, rim, shape)
}
