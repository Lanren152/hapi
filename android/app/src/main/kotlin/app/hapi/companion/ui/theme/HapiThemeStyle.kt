package app.hapi.companion.ui.theme

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.components.softShadowTwoLayer
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlin.math.abs
import kotlin.math.hypot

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
    val shadowScale = LocalHapiLight.current.shadowScale
    return drawWithCache {
        softShadowTwoLayer(
            fill = fill,
            cornerRadius = radius,
            // 分组列表卡在浅色下合并为单层轻阴影，减少列表滚动时的双层模糊投影开销；
            // V3：环境阴影长度随太阳高度角缩放（正午收紧 0.78x，早晚舒展 1.24x）。
            contactAlpha = if (grouped) 0f else 0.04f,
            ambientAlpha = if (grouped) 0.06f else 0.04f,
            contactBlur = 4.dp,
            contactOffsetY = 1.dp,
            ambientBlur = (if (grouped) 10.dp else 12.dp) * shadowScale,
            ambientOffsetY = (if (grouped) 3.dp else 4.dp) * shadowScale,
            clipAbove = grouped,
        )
    }
}

/**
 * 主操作光晕（2026-12-07）：只给琉璃家族。
 *
 * 用主色的柔和外发光把「能按」的动作托起来；纸张家族保持原来的静止阴影。
 * 2026-12-14：改用 drawWithCache 缓存 Paint、BlurMaskFilter 与 Outline，消除每帧对象分配。
 */
@Composable
fun Modifier.hapiActionGlow(color: Color, shape: Shape = CircleShape): Modifier {
    if (LocalHapiPalette.current != HapiPalette.GRAPHITE) return this
    return drawWithCache {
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
        val rectF = (outline as? androidx.compose.ui.graphics.Outline.Rounded)?.roundRect?.let { r ->
            android.graphics.RectF(r.left, r.top, r.right, r.bottom)
        }
        val path = (outline as? androidx.compose.ui.graphics.Outline.Generic)?.path?.asAndroidPath()
        onDrawBehind {
            val canvas = drawContext.canvas.nativeCanvas
            when (outline) {
                is androidx.compose.ui.graphics.Outline.Rectangle -> {
                    val r = outline.rect
                    canvas.drawRect(r.left, r.top, r.right, r.bottom, paint)
                }
                is androidx.compose.ui.graphics.Outline.Rounded -> {
                    val r = outline.roundRect
                    canvas.drawRoundRect(rectF!!, r.topLeftCornerRadius.x, r.topLeftCornerRadius.y, paint)
                }
                is androidx.compose.ui.graphics.Outline.Generic ->
                    canvas.drawPath(path!!, paint)
            }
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
 * 30dp 背景模糊 + 菜单烟熏色 + 跟天光转的沿口与薄雾（2026-12-14）。
 */
@Composable
fun Modifier.hapiMenuGlassSurface(reveal: Float = 1f): Modifier {
    val r = reveal.coerceIn(0f, 1f)
    val shape = RoundedCornerShape(MaterialTheme.radii.card)
    val tintBase = hapiMenuSurfaceColor()
    // V2 §P2.1：玻璃跟着出场进度长出来——罩色、模糊半径、沿口一起淡入。
    val tint = tintBase.copy(alpha = (tintBase.alpha * r).coerceIn(0f, 1f))
    val hazeState = LocalHapiHazeState.current
    val haze = if (hazeState != null) {
        Modifier.hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = tint.compositeOver(MaterialTheme.colorScheme.background),
                tints = listOf(HazeTint(tint)),
                blurRadius = 30.dp * r,
                noiseFactor = 0f,
                fallbackTint = HazeTint(tint),
            ),
        )
    } else {
        Modifier.background(tint, shape)
    }
    val material = hapiGlassMaterial()
    // 沿口、薄雾、内阴影共用一份光源（2026-12-14）：菜单以前是写死的「顶亮底暗」，
    // 和会转的胶囊并排时像另一个年代的东西。
    val lighting = rememberLitRim(material, focused = false, reveal = r)
    return this
        .clip(shape)
        .then(haze)
        .then(lighting.tracker)
        .drawWithContent {
            lighting.drawEdgeLight(this, sheenHeight = 20.dp.toPx())
            drawRect(brush = hapiGrainBrush(), alpha = material.grainAlpha)
            drawContent()
            lighting.drawRimBorder(this, shape, 0.8.dp.toPx())
        }
}

/**
 * 会话行与递话卡轻玻璃面（2026-12-15）：复用 [rememberLitRim] 随 24 小时天光转动的
 * 受光边薄雾、背光边内阴影、0.5dp 受光沿口与细微颗粒，不接 Haze 与 AGSL，
 * 避免多行列表滚动时产生离屏采样开销。
 */
@Composable
fun Modifier.hapiLightGlassCard(
    shape: Shape,
    fill: Color = hapiGlassMaterial().fill,
    focused: Boolean = false,
): Modifier {
    if (MaterialTheme.hapi.glassSurface == null) return this
    val material = hapiGlassMaterial()
    val lighting = rememberLitRim(material, focused = focused)
    return this
        .clip(shape)
        .background(fill, shape)
        .then(lighting.tracker)
        .drawWithContent {
            lighting.drawEdgeLight(this, sheenHeight = 16.dp.toPx())
            drawRect(brush = hapiGrainBrush(), alpha = material.grainAlpha)
            drawContent()
            lighting.drawRimBorder(this, shape, 0.5.dp.toPx())
        }
}

/**
 * 给外置玻璃面补一圈跟光的沿口（2026-12-14）。
 *
 * 下拉菜单这类面画在独立 Popup 里，用的是 PixelCopy 快照 + RenderNode 模糊
 * （[app.hapi.companion.ui.components.hapiMenuFrost]），没有走上面三个玻璃函数，
 * 沿口一直缺着——和会转的胶囊并排时就显得平。这里只补沿口，不碰模糊和罩色。
 */
@Composable
fun Modifier.hapiLitRim(shape: Shape, width: Dp = 0.8.dp): Modifier {
    val material = hapiGlassMaterial()
    val lighting = rememberLitRim(material, focused = false)
    return this
        .then(lighting.tracker)
        .drawWithContent {
            drawContent()
            lighting.drawRimBorder(this, shape, width.toPx())
        }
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

/** 浮层背后的页面采样状态；由 HapiOverlayHost 提供，没有 Host 的场合为 null。 */
val LocalHapiHazeState = staticCompositionLocalOf<HazeState?> { null }

/**
 * 玻璃沿口的光照层（2026-12-12 定稿；2026-12-14 改成跟光源走）。
 *
 * 液态玻璃的形态是「边缘把背后的东西轻轻弯折、中间保持清晰」。没有离屏折射
 * 的成本档里只剩三件能画的东西：受光边一道窄雾、背光边一圈内阴影，加上调用方
 * 那圈 0.5dp 受光沿口。
 *
 * 2026-12-14：窄雾和内阴影原来都写死「顶亮底暗」，和 24 小时天光是两套东西——
 * 光从侧面来时，所有玻璃的亮边还在正上方，弹窗看着就是一块僵直的灰板。
 * 现在两件都沿受光方向铺：窄雾贴着迎光的边往里收，内阴影落在背光的边；
 * 没量到位置的第一帧退回旧的顶亮底暗，不会闪。
 *
 * 调用方负责 clip 到形状；这里只绘制，不改测量、不注册语义。
 */
internal fun DrawScope.drawGlassEdgeLight(
    material: HapiMaterial,
    sheenHeight: Float,
    sheen: GlassSheen?,
) {
    // 受光方向（从中心指向光源）；没量到时按「光在正上方」画。
    val ux = sheen?.ux ?: 0f
    val uy = sheen?.uy ?: -1f
    val center = Offset(size.width / 2f, size.height / 2f)
    val half = Offset(size.width / 2f, size.height / 2f)
    // 矩形在受光方向上的半宽：渐变从迎光边起步，走到对面。
    val projection = (abs(ux) * half.x + abs(uy) * half.y).coerceAtLeast(1f)
    val sheenAlpha = sheen?.alpha ?: material.sheenAlpha
    if (sheenAlpha > 0f) {
        // 受光边薄雾：迎光边上最亮，往玻璃中心方向在 sheenHeight 内收干净。
        val lit = Offset(center.x + ux * projection, center.y + uy * projection)
        val inward = Offset(lit.x - ux * sheenHeight, lit.y - uy * sheenHeight)
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    (sheen?.color ?: Color.White).copy(alpha = sheenAlpha),
                    Color.Transparent,
                ),
                start = lit,
                end = inward,
            ),
        )
    }
    if (material.innerShadeAlpha > 0f) {
        // 背光边内阴影：最后 1dp–2dp 压暗，玻璃才有厚度，不是一张贴纸。
        val shadeHeight = (size.height * 0.10f).coerceAtMost(2.dp.toPx()).coerceAtLeast(1.dp.toPx())
        val far = Offset(center.x - ux * projection, center.y - uy * projection)
        val inward = Offset(far.x + ux * shadeHeight, far.y + uy * shadeHeight)
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Black.copy(alpha = material.innerShadeAlpha),
                    Color.Transparent,
                ),
                start = far,
                end = inward,
            ),
        )
    }
}

/** 玻璃沿口：从上到下的三档受光，直接给 `border` 用（无光源信息时的退路）。 */
private fun HapiMaterial.rimBrush(): Brush = Brush.verticalGradient(
    listOf(rimTop, rimMiddle, rimBottom),
)

/** 迎光边薄雾的受光参数：方向、颜色、已经算好的 alpha。 */
internal class GlassSheen(
    /** 从玻璃中心指向光源的单位向量。 */
    val ux: Float,
    val uy: Float,
    /** 迎光色：白与当前时段天色的克制混合。 */
    val color: Color,
    /** 已经乘过光强和聚焦增益的薄雾 alpha。 */
    val alpha: Float,
)

/** 非 State 坐标容器：滚动时 onGloballyPositioned 只更新字段，不触发重组。 */
internal class RimBoundsHolder {
    var center: Offset = Offset.Unspecified
    var half: Offset = Offset.Zero
}

/**
 * 绘制期对象缓存：缓存玻璃沿口 Outline、沿口渐变 Brush、受光薄雾与背光内阴影 Brush。
 * 尺寸/方向/颜色未变时直接复用，消除 120Hz 滚动与静止帧的重复分配。
 */
internal class RimDrawCache {
    private var outlineShape: Shape? = null
    private var outlineSize: androidx.compose.ui.geometry.Size = androidx.compose.ui.geometry.Size.Unspecified
    private var outlineDir: androidx.compose.ui.unit.LayoutDirection? = null
    private var cachedOutline: androidx.compose.ui.graphics.Outline? = null

    private var rimSize: androidx.compose.ui.geometry.Size = androidx.compose.ui.geometry.Size.Unspecified
    private var rimUx: Float = Float.NaN
    private var rimUy: Float = Float.NaN
    private var rimLit: Color = Color.Unspecified
    private var rimMid: Color = Color.Unspecified
    private var rimBot: Color = Color.Unspecified
    private var cachedRimBrush: Brush? = null

    private var sheenSize: androidx.compose.ui.geometry.Size = androidx.compose.ui.geometry.Size.Unspecified
    private var sheenUx: Float = Float.NaN
    private var sheenUy: Float = Float.NaN
    private var sheenHeight: Float = Float.NaN
    private var sheenColor: Color = Color.Unspecified
    private var sheenAlpha: Float = Float.NaN
    private var cachedSheenBrush: Brush? = null

    private var shadeSize: androidx.compose.ui.geometry.Size = androidx.compose.ui.geometry.Size.Unspecified
    private var shadeUx: Float = Float.NaN
    private var shadeUy: Float = Float.NaN
    private var shadeHeight: Float = Float.NaN
    private var shadeAlpha: Float = Float.NaN
    private var cachedShadeBrush: Brush? = null

    fun outline(
        shape: Shape,
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): androidx.compose.ui.graphics.Outline {
        val current = cachedOutline
        if (current != null && outlineShape == shape && outlineSize == size && outlineDir == layoutDirection) {
            return current
        }
        val created = shape.createOutline(size, layoutDirection, density)
        outlineShape = shape
        outlineSize = size
        outlineDir = layoutDirection
        cachedOutline = created
        return created
    }

    fun rimBrush(
        size: androidx.compose.ui.geometry.Size,
        ux: Float,
        uy: Float,
        lit: Color,
        middle: Color,
        bottom: Color,
    ): Brush {
        val current = cachedRimBrush
        if (
            current != null &&
            rimSize == size &&
            abs(rimUx - ux) < 0.0005f &&
            abs(rimUy - uy) < 0.0005f &&
            rimLit == lit &&
            rimMid == middle &&
            rimBot == bottom
        ) {
            return current
        }
        val half = Offset(size.width / 2f, size.height / 2f)
        val projection = (abs(ux) * half.x + abs(uy) * half.y).coerceAtLeast(1f)
        val start = Offset(half.x + ux * projection, half.y + uy * projection)
        val end = Offset(half.x - ux * projection, half.y - uy * projection)
        val created = Brush.linearGradient(
            0f to lit,
            0.45f to middle,
            1f to bottom,
            start = start,
            end = end,
        )
        rimSize = size
        rimUx = ux
        rimUy = uy
        rimLit = lit
        rimMid = middle
        rimBot = bottom
        cachedRimBrush = created
        return created
    }

    fun sheenBrush(
        size: androidx.compose.ui.geometry.Size,
        ux: Float,
        uy: Float,
        height: Float,
        color: Color,
        alpha: Float,
    ): Brush {
        val current = cachedSheenBrush
        if (
            current != null &&
            sheenSize == size &&
            abs(sheenUx - ux) < 0.0005f &&
            abs(sheenUy - uy) < 0.0005f &&
            sheenHeight == height &&
            sheenColor == color &&
            sheenAlpha == alpha
        ) {
            return current
        }
        val half = Offset(size.width / 2f, size.height / 2f)
        val projection = (abs(ux) * half.x + abs(uy) * half.y).coerceAtLeast(1f)
        val lit = Offset(half.x + ux * projection, half.y + uy * projection)
        val inward = Offset(lit.x - ux * height, lit.y - uy * height)
        val created = Brush.linearGradient(
            colors = listOf(color.copy(alpha = alpha), Color.Transparent),
            start = lit,
            end = inward,
        )
        sheenSize = size
        sheenUx = ux
        sheenUy = uy
        sheenHeight = height
        sheenColor = color
        sheenAlpha = alpha
        cachedSheenBrush = created
        return created
    }

    fun shadeBrush(
        size: androidx.compose.ui.geometry.Size,
        ux: Float,
        uy: Float,
        height: Float,
        alpha: Float,
    ): Brush {
        val current = cachedShadeBrush
        if (
            current != null &&
            shadeSize == size &&
            abs(shadeUx - ux) < 0.0005f &&
            abs(shadeUy - uy) < 0.0005f &&
            shadeHeight == height &&
            shadeAlpha == alpha
        ) {
            return current
        }
        val half = Offset(size.width / 2f, size.height / 2f)
        val projection = (abs(ux) * half.x + abs(uy) * half.y).coerceAtLeast(1f)
        val far = Offset(half.x - ux * projection, half.y - uy * projection)
        val inward = Offset(far.x + ux * height, far.y + uy * height)
        val created = Brush.linearGradient(
            colors = listOf(Color.Black.copy(alpha = alpha), Color.Transparent),
            start = far,
            end = inward,
        )
        shadeSize = size
        shadeUx = ux
        shadeUy = uy
        shadeHeight = height
        shadeAlpha = alpha
        cachedShadeBrush = created
        return created
    }
}

/**
 * 一段玻璃的整套光照：把受光方向、沿口渐变和薄雾计算全部延迟到绘制阶段，
 * 避免聊天页气泡/文件卡在滚动中因为屏幕坐标变化每帧重组（P0-1，2026-12-14）。
 */
internal class GlassLighting(
    private val material: HapiMaterial,
    private val light: HapiDayLight,
    private val dark: Boolean,
    private val nebulaTint: Color?,
    private val focused: Boolean,
    private val reveal: Float,
    private val screenWidth: Float,
    private val screenHeight: Float,
    private val bounds: RimBoundsHolder,
    private val cache: RimDrawCache,
    val tracker: Modifier,
) {
    private fun resolveDirection(): Pair<Float, Float>? {
        val center = bounds.center
        if (center == Offset.Unspecified) return null
        val lightPx = Offset(light.x * screenWidth, light.y * screenHeight)
        val dx = lightPx.x - center.x
        val dy = lightPx.y - center.y
        val distance = hypot(dx, dy).coerceAtLeast(1f)
        return (dx / distance) to (dy / distance)
    }

    var refractionDirX: Float = 0f
        private set
    var refractionDirY: Float = -1f
        private set

    /** 供 AGSL 折射层在绘制期零分配读取逐块真实光向；首帧未量到坐标时退化到屏幕中心近似。 */
    fun updateRefractionDirection() {
        val center = bounds.center
        if (center != Offset.Unspecified) {
            val dx = light.x * screenWidth - center.x
            val dy = light.y * screenHeight - center.y
            val distance = hypot(dx, dy).coerceAtLeast(1f)
            refractionDirX = dx / distance
            refractionDirY = dy / distance
            return
        }
        val rx = light.x - 0.5f
        val ry = light.y - 0.5f
        val len = hypot(rx, ry)
        if (len > 0.0001f) {
            refractionDirX = rx / len
            refractionDirY = ry / len
        } else {
            refractionDirX = 0f
            refractionDirY = -1f
        }
    }

    /** 供 AGSL 折射层吃进当前时辰与星云色温（不带透明度衰减）。 */
    fun refractionTint(): Color {
        val base = lerp(Color.White, light.color, if (dark) 0.30f else 0.38f)
        return if (nebulaTint != null) lerp(base, nebulaTint, 0.10f) else base
    }

    private fun litColor(): Color {
        val boost = (0.72f + 0.55f * light.intensity) * if (focused) 1.5f else 1f
        val litAlpha = (material.rimTop.alpha * boost * reveal).coerceAtMost(1f)
        val base = lerp(Color.White, light.color, if (dark) 0.30f else 0.38f)
        val tinted = if (nebulaTint != null) lerp(base, nebulaTint, 0.10f) else base
        return tinted.copy(alpha = litAlpha)
    }

    fun drawEdgeLight(scope: DrawScope, sheenHeight: Float, alphaScale: Float = 1f) {
        val dir = resolveDirection()
        val ux = dir?.first ?: 0f
        val uy = dir?.second ?: -1f
        val sheenColor = if (dir != null) litColor() else Color.White
        val sheenAlpha = if (dir != null) {
            (
                material.sheenAlpha * (0.30f + 0.80f * light.intensity) *
                    (if (focused) 1.35f else 1f) * alphaScale
                ).coerceIn(0f, 0.92f) * reveal
        } else {
            material.sheenAlpha
        }
        if (sheenAlpha > 0f) {
            scope.drawRect(
                brush = cache.sheenBrush(scope.size, ux, uy, sheenHeight, sheenColor, sheenAlpha),
            )
        }
        if (material.innerShadeAlpha > 0f) {
            val shadeHeight = with(scope) {
                (size.height * 0.10f).coerceAtMost(2.dp.toPx()).coerceAtLeast(1.dp.toPx())
            }
            scope.drawRect(
                brush = cache.shadeBrush(scope.size, ux, uy, shadeHeight, material.innerShadeAlpha),
            )
        }
    }

    fun drawRimBorder(scope: DrawScope, shape: Shape, widthPx: Float) {
        val dir = resolveDirection()
        val brush = if (dir != null) {
            cache.rimBrush(
                size = scope.size,
                ux = dir.first,
                uy = dir.second,
                lit = litColor(),
                middle = material.rimMiddle,
                bottom = material.rimBottom,
            )
        } else {
            cache.rimBrush(
                size = scope.size,
                ux = 0f,
                uy = -1f,
                lit = material.rimTop,
                middle = material.rimMiddle,
                bottom = material.rimBottom,
            )
        }
        val outline = cache.outline(shape, scope.size, scope.layoutDirection, scope)
        scope.drawOutline(outline = outline, brush = brush, style = Stroke(width = widthPx))
    }
}

/**
 * 会跟着天光转的沿口（2026-12-13；2026-12-14 下沉至绘制阶段，零滚动重组）。
 */
@Composable
internal fun rememberLitRim(
    material: HapiMaterial,
    focused: Boolean,
    reveal: Float = 1f,
): GlassLighting {
    val r = reveal.coerceIn(0f, 1f)
    val light = LocalHapiLight.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = LocalHapiPalette.current
    val dayHours = LocalDayHours.current
    val skyLayers = LocalHapiSkyLayers.current
    val nightGlow = LocalNightGlow.current
    val nebulaTint = if (
        dark &&
        palette == HapiPalette.GRAPHITE &&
        skyLayers.nebula &&
        nightGlow != app.hapi.companion.feature.settings.NightGlowMode.OFF
    ) {
        val h = ((dayHours?.value ?: 22f) % 24f + 24f) % 24f
        val vis = if (nightGlow == app.hapi.companion.feature.settings.NightGlowMode.DARK_ALWAYS) 1f else hapiStarVisibility(h)
        if (vis > 0.1f) {
            if (h >= 19.5f) Color(0xFF56B8A8) else Color(0xFF6B7CC4)
        } else {
            null
        }
    } else {
        null
    }
    val bounds = remember { RimBoundsHolder() }
    val drawCache = remember { RimDrawCache() }
    val tracker = remember(bounds) {
        Modifier.onGloballyPositioned { coordinates ->
            val origin = coordinates.positionOnScreen()
            bounds.center = Offset(
                origin.x + coordinates.size.width / 2f,
                origin.y + coordinates.size.height / 2f,
            )
            bounds.half = Offset(coordinates.size.width / 2f, coordinates.size.height / 2f)
        }
    }
    val screenWidth = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenHeight = with(density) { configuration.screenHeightDp.dp.toPx() }
    return GlassLighting(
        material = material,
        light = light,
        dark = dark,
        nebulaTint = nebulaTint,
        focused = focused,
        reveal = r,
        screenWidth = screenWidth,
        screenHeight = screenHeight,
        bounds = bounds,
        cache = drawCache,
        tracker = tracker,
    )
}

/**
 * 玻璃底板（2026-12-14，P1）。
 *
 * `hapiLiquidGlass` 是「把这个容器变成玻璃」——效果会裹住容器里的所有孩子，
 * 文字和图标跟着一起被弯、被糊。真机上第一版就是这么翻车的：标题整个糊成一片。
 *
 * 所以玻璃必须拆成两层：这个函数只画**底板**，铺满父容器、放在内容下面；
 * 前景文字照常组合在上面，一点特效都不沾。调用方写成：
 *
 * ```
 * Box { HapiGlassBackdrop(shape = …); 内容() }
 * ```
 */
@Composable
fun BoxScope.HapiGlassBackdrop(
    shape: Shape,
    lensRadius: Dp = 24.dp,
    lensEdge: Dp = 12.dp,
    hazeState: HazeState? = null,
    blurRadius: Dp = 24.dp,
    fillOverride: Color? = null,
    /**
     * 罩色相对原值的倍率（2026-12-14）。不传时按胶囊档位走（深 0.62 / 浅 0.78）；
     * 弹层这类大面积、文字密的玻璃传 0.88 左右，既透出背后的页面，又压得住正文。
     */
    fillScale: Float? = null,
    focused: Boolean = false,
    refract: Boolean = false,
    probeName: String? = null,
    /** 出场进度（V2 §P2.1）：0 = 无玻璃，1 = 完全成形。弹层传自己的 progress。 */
    reveal: Float = 1f,
) {
    Box(
        Modifier
            .matchParentSize()
            .hapiLiquidGlass(
                shape = shape,
                focused = focused,
                lensRadius = lensRadius,
                lensEdge = lensEdge,
                hazeState = hazeState,
                fillOverride = fillOverride,
                fillScale = fillScale,
                blurRadius = blurRadius,
                probeName = probeName,
                refract = refract,
                reveal = reveal,
            ),
    )
}

/**
 * 液态玻璃条（2026-12-12）：贴在页面里的常驻玻璃，比如输入条。
 *
 * 这个修饰符只画**底板**：背后模糊 + 半透罩色 + 沿口 + 颗粒。传 [refract]
 * 时在 API 33+ 再接一层局部 AGSL 折射（[GlassRefraction]），沿口内侧
 * [lensEdge] 宽的一圈弯折背后的画面，中心保持清晰。没有 AGSL 的设备退回
 * 旧画法：半透底色 + 顶沿薄雾 + 底沿内阴影 + 0.5dp 受光沿口。
 *
 * 效果会裹住整棵子树，所以调用方必须走「底板 + 内容」两层
 * （见 [HapiGlassBackdrop]）：直接挂在装文字的容器上，文字会跟着一起糊。
 */
@Composable
fun Modifier.hapiLiquidGlass(
    shape: Shape,
    focused: Boolean = false,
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
    /**
     * 罩色倍率（2026-12-14）：不传时按胶囊档位走（深 0.62 / 浅 0.78）。
     * 弹层这类面积大、文字密的玻璃传高一点，保住正文对比度。
     */
    fillScale: Float? = null,
    /**
     * 玻璃管线诊断（2026-12-14，P0）：传了名字的玻璃会上报自己的实测状态，
     * 并在探针打开时把罩色换成全透明、在 Haze 外面套一层 AGSL。
     * 只有顶栏标题胶囊、底部状态胶囊、输入条三处传，其他玻璃不受影响。
     */
    probeName: String? = null,
    /**
     * 真折射（2026-12-14，P1）。只有常驻悬浮件开：顶栏胶囊、状态胶囊、输入条。
     * 列表卡片、聊天气泡一律不开（`MATERIAL_PLAN.md:31` 的帧率红线）。
     * API 33+ 走局部 AGSL；API 31–32 只保留 Haze 模糊 + 饱和度补偿。
     */
    refract: Boolean = false,
    /**
     * 出场进度（V2 §P2.1，2026-12-14）：0 = 还没成形，1 = 完整玻璃。
     * 罩色、背后模糊半径、折射透镜、沿口/薄雾都按它线性长出来——
     * 弹层滑入的过程中玻璃和内容一起「变实」，不是先出现一块板再亮。
     * 常驻玻璃不传，默认 1，行为不变。
     */
    reveal: Float = 1f,
): Modifier {
    if (MaterialTheme.hapi.glassSurface == null) return this
    val revealFraction = reveal.coerceIn(0f, 1f)
    if (revealFraction <= 0.01f) return this
    val material = hapiGlassMaterial()
    val refraction = remember { GlassRefraction() }
    val darkFill = MaterialTheme.colorScheme.background.luminance() < 0.5f
    // 沿口、薄雾、内阴影与 AGSL 折射共用同一份逐块光照实例（2026-12-20 统一光场升级）。
    val lighting = rememberLitRim(material, focused, revealFraction)
    // 页面转场期间挂起「采样类」特效（2026-12-14 录屏定位）：
    // 两页同时在屏，Haze 每帧重采、AGSL 按位移后的坐标采样，旧页文字会被
    // 横向拉花；同时两页各建一套采样层，首帧直接掉帧。
    // 转场运行中挂起采样类特效；落位后用 160ms 平滑推进模糊半径与折射透镜，
    // 消除停稳瞬间「咔哒」开启模糊的视觉跳变（同时严格保持罩色亮度恒定）。
    val transitionRunning =
        !app.hapi.companion.ui.components.LocalPageTransitionSettled.current
    val glassActiveProgress by animateFloatAsState(
        targetValue = if (transitionRunning) 0f else 1f,
        animationSpec = if (transitionRunning) {
            snap()
        } else {
            tween(durationMillis = Motion.Quick, easing = Motion.Effects)
        },
        label = "glass-settle-reveal",
    )
    val effectiveHaze = if (!transitionRunning && glassActiveProgress > 0.02f) hazeState else null
    val effectiveRefract = refract && !transitionRunning && glassActiveProgress > 0.02f
    val refractLayer = when {
        effectiveRefract && Build.VERSION.SDK_INT >= 33 -> Modifier.graphicsLayer {
            lighting.updateRefractionDirection()
            renderEffect = refraction.effect(
                widthPx = size.width,
                heightPx = size.height,
                radiusPx = lensRadius.toPx() * revealFraction,
                bandPx = lensEdge.toPx() * revealFraction * glassActiveProgress,
                density = this,
                dirX = lighting.refractionDirX,
                dirY = lighting.refractionDirY,
                lightColor = lighting.refractionTint(),
                causticStrength = if (darkFill) 0.14f else 0.10f,
                hasHaze = effectiveHaze != null,
                strength = glassActiveProgress,
            )?.asComposeRenderEffect()
        }
        else -> Modifier
    }
    // 探针只在 API 33+ 有意义：低版本没有 RuntimeShader，打开只会把玻璃变透明。
    val probeOn = probeName != null &&
        GlassProbe.mode != GlassProbe.MODE_OFF &&
        Build.VERSION.SDK_INT >= 33
    val probeLayer = if (probeOn) {
        Modifier.graphicsLayer { renderEffect = GlassProbe.composeEffect() }
    } else {
        Modifier
    }
    val density = LocalDensity.current
    val probeTracker = if (probeName != null) {
        Modifier.onGloballyPositioned { coordinates ->
            GlassProbe.record(
                GlassProbe.Record(
                    name = probeName,
                    hazeAttached = effectiveHaze != null,
                    fillAlpha = (fillOverride ?: material.fill).alpha,
                    widthDp = (coordinates.size.width / density.density).toInt(),
                    heightDp = (coordinates.size.height / density.density).toInt(),
                ),
            )
        }
    } else {
        Modifier
    }
    // 2026-12-13 真机教训：透镜只弯沿口那几 dp，中心的可读性仍靠罩色和背后模糊；
    // 有透镜时把罩色乘 0.62，胶囊只剩一圈描边，API 33+ 上文字直接穿过去。
    // 罩色一律按 V2.1 原值，透镜只负责边缘。
    val baseFill = fillOverride ?: material.fill
    // 有真模糊和真折射之后，罩色就该让位了：玻璃靠「透」立住，不靠压暗。
    // 深色压到 62%（顶栏 55%→34%），浅色留 78%（白玻璃压在白页上，
    // 再淡文字就散了）。这一档是 1009 装机后按「看得出背后」定的。
    // 2026-12-14 闪烁修复：只要该控件开启了 refract，无论当前是否处于转场挂起态，
    // 罩色统一沿用同一套缩放系数（深色 0.62 / 浅色 0.78），避免转场起止瞬间胶囊亮度跳变。
    val fill = if (refract) {
        val scale = fillScale ?: if (darkFill) 0.62f else 0.78f
        baseFill.copy(alpha = (baseFill.alpha * scale * revealFraction).coerceIn(0f, 1f))
    } else {
        baseFill.copy(alpha = (baseFill.alpha * revealFraction).coerceIn(0f, 1f))
    }
    // 探针模式下罩色让位（见上）：否则外层拿到的永远是一块不透明的板。
    val backdropFill = if (probeOn) Color.Transparent else fill
    // 有采样源就把「背后」交给 Haze：模糊 + 罩色一次画完。
    // 2026-12-15 修复透字与闪烁（三稿）：
    // 1. HazeStyle.backgroundColor 必须是不透明的 colorScheme.background（探针模式除外），
    //    传 Color.Transparent 会导致 Haze 输出带透明通道，66%~74% 的底层未模糊清晰文字直接透到前景。
    // 2. 转场挂起态（hazeState != null 且 effectiveHaze == null）改用 fill.compositeOver(background)，
    //    与开启 Haze 后的无字区合成公式（background + HazeTint(fill)）数学一致，
    //    既保证 12dp 真毛玻璃彻底糊开背后文字，又消除开关 Haze 时的 8~15 灰度暴闪。
    val backdrop = if (effectiveHaze != null) {
        val blurScale = 0.5f + 0.5f * glassActiveProgress
        Modifier.hazeEffect(
            state = effectiveHaze,
            style = HazeStyle(
                backgroundColor = if (probeOn) Color.Transparent else MaterialTheme.colorScheme.background,
                tints = if (probeOn) emptyList() else listOf(HazeTint(fill)),
                // 常驻胶囊模糊半径收敛至 12dp 上限：视觉磨砂度接近 20dp，
                // 显著减少 Skia 高斯降采样 RenderTarget 数量与 GPU 带宽占用。
                blurRadius = blurRadius.coerceAtMost(12.dp) * revealFraction * blurScale,
                noiseFactor = 0f,
                fallbackTint = HazeTint(fill),
            ),
        )
    } else if (hazeState != null && !probeOn) {
        Modifier.background(
            backdropFill.compositeOver(MaterialTheme.colorScheme.background),
            shape,
        )
    } else {
        Modifier.background(backdropFill, shape)
    }
    return this
        .clip(shape)
        // 探针层必须包在 Haze 外面：它要读的正是 Haze 画完的那一版像素。
        .then(probeLayer)
        // 折射层同理：输入就是下面这条 backdrop 已经画好的模糊底板。
        .then(refractLayer)
        .then(backdrop)
        .then(probeTracker)
        .then(lighting.tracker)
        .drawWithContent {
            lighting.drawEdgeLight(this, sheenHeight = (if (focused) 22.dp else 16.dp).toPx())
            drawRect(brush = hapiGrainBrush(), alpha = material.grainAlpha)
            drawContent()
            lighting.drawRimBorder(this, shape, 0.5.dp.toPx())
        }
}
