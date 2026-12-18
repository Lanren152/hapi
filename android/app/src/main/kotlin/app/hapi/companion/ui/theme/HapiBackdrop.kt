package app.hapi.companion.ui.theme

import android.animation.ValueAnimator
import android.content.Context
import android.database.ContentObserver
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 灯的走法（2026-11-11 晚，第一性原理版）。
 *
 * 路径只管“灯在哪”，呼吸、大小、角度、色温是另外四个维度。每套主题按自己
 * 的光源性质选一种走法，不共用同一个模子：
 * - 琉璃: 顶光与地光反向慢漂，另有一条极淡的玉色光带斜穿整页（2026-12-13 起流动）；
 * - 书斋: 太阳走弧线 [Arc]（左中 → 上 → 右中），台灯钉死不动；
 * - 晴空: 云的水平漂移 [Line]（顶部左右往返），地面冷光做镜像倒影；
 * - 曜夜: 烛火不走路 [Still]，只有余烬式的明暗（浅色象牙版同样静止）；
 */
@Immutable
sealed interface HapiLightMotion {
    data object Still : HapiLightMotion

    /**
     * 直线漂移。[pingPong] = 往返（云），false = 单向循环并在两端淡入淡出（上升的空气）。
     * 坐标都是屏幕比例。
     */
    data class Line(
        val x0: Float,
        val y0: Float,
        val x1: Float,
        val y1: Float,
        val periodSeconds: Float,
        val phase: Float = 0f,
        val pingPong: Boolean = false,
        val fadeEnds: Boolean = true,
    ) : HapiLightMotion

    /** 上半个椭圆弧：从 (cx-rx, cy) 经 (cx, cy-ry) 到 (cx+rx, cy)。 */
    data class Arc(
        val cx: Float,
        val cy: Float,
        val rx: Float,
        val ry: Float,
        val periodSeconds: Float,
        val phase: Float = 0f,
        val fadeEnds: Boolean = true,
    ) : HapiLightMotion
}

/**
 * 页面背景的一盏灯（2026-11-11）。
 *
 * 颜色只带 alpha；绘制时乘上路径包络、呼吸和色温。
 * 幅度上限：角度 6°、大小 8%、色温 10%。超过就不是「透」，是「花」。
 */
@Immutable
data class HapiLight(
    val color: Color,
    val x: Float,
    val y: Float,
    val radius: Float,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    /** 走法；Still 时用 [x]/[y] 作为固定位置。 */
    val motion: HapiLightMotion = HapiLightMotion.Still,
    /** 五个维度的相位偏移，避免同步。 */
    val phase: Float = 0f,
    val angleDegrees: Float = 0f,
    val angleAmpDegrees: Float = 0f,
    val anglePeriodSeconds: Float = 60f,
    val scaleAmp: Float = 0.05f,
    val scalePeriodSeconds: Float = 32f,
    val colorAlt: Color? = null,
    val colorPeriodSeconds: Float = 60f,
)

/**
 * 主光的昼夜轨迹（2026-12-13，按本地时间）。
 *
 * 太阳从左下升起、上午停在左上、午后滑到右上、傍晚落到右侧中下、夜里沉到
 * 右下，凌晨贴着底部回左下。位置只是「灯在哪」，颜色仍取各家族自己的签名色
 * 和点缀色——换家族时灯自动换色，这张坐标表不用动。
 *
 * 返回屏幕比例坐标；[hours] 是本地时间的小时数（6.5 = 六点半）。
 */
internal fun hapiDayLightPosition(hours: Float): Offset {
    val h = ((hours % 24f) + 24f) % 24f
    // 凌晨 0–4:30 接在 24 点之后，坐标表按 4.5 → 30.5 走一圈。
    val t = if (h < 4.5f) h + 24f else h
    val anchors = DAY_LIGHT_TRACK
    for (i in 0 until anchors.size - 1) {
        val (h0, p0) = anchors[i]
        val (h1, p1) = anchors[i + 1]
        if (t <= h1) {
            val f = ((t - h0) / (h1 - h0)).coerceIn(0f, 1f)
            return Offset(lerpF(p0.x, p1.x, f), lerpF(p0.y, p1.y, f))
        }
    }
    return anchors.last().second
}

private val DAY_LIGHT_TRACK: List<Pair<Float, Offset>> = listOf(
    // V2.1 全天六段：拂晓左下蓄力 → 清晨沿左上升 → 正午顶部中段 →
    // 午后滑向右侧 → 入夜沉到右下 → 深夜贴底回流。
    4.5f to Offset(0.06f, 0.80f),
    6.5f to Offset(0.06f, 0.55f),
    9.5f to Offset(0.10f, 0.28f),
    15f to Offset(0.48f, 0.12f),
    19f to Offset(0.90f, 0.42f),
    22f to Offset(0.88f, 0.84f),
    28.5f to Offset(0.10f, 0.88f),
    30.5f to Offset(0.06f, 0.80f),
)

/** 傍晚的暖度 0–1：17 点起升，20 点到顶，23 点落回。给色温用，不动位置。 */
internal fun hapiEveningWarmth(hours: Float): Float {
    val h = ((hours % 24f) + 24f) % 24f
    return when {
        h < 17f || h >= 23f -> 0f
        h < 20f -> (h - 17f) / 3f
        else -> (23f - h) / 3f
    }.coerceIn(0f, 1f)
}

/**
 * 一天的天光色（2026-12-13 曹大人：天色从蓝到橙黄白，下午黄橙红紫，再回蓝）。
 *
 * 浅色季：清晨从蓝里透出橙，上午转金白，正午纯白；下午发暖黄，日落橙红，
 * 黄昏转紫，入夜回到蓝。
 *
 * 深色季单独一张冷色表（2026-12-14）：墨绿暗底吃不下暖红橙，四成晚霞红
 * 与底色补色中和成灰褐泥渍（18:50 实测约 #393833）。深色季的清晨换成清冷
 * 天蓝、日落换成低灰暮紫，全天避开红绿交叉的珊瑚橙。两张表的混色比例仍
 * 分开：浅色季混得重——纸是白的，光要有色温才看得见；深色季混得轻——暗底
 * 上颜色本能就显眼。深色模式不只在夜里开（2026-12-13 曹大人）：正午两张
 * 表都是白色，窗光保持月光白。颜色跟真实钟点走，跟模式无关。
 */
internal fun hapiDaySkyTint(hours: Float, dark: Boolean = false): Color {
    val h = ((hours % 24f) + 24f) % 24f
    val t = if (h < 5f) h + 24f else h
    val anchors = if (dark) DARK_DAY_SKY_TRACK else DAY_SKY_TRACK
    for (i in 0 until anchors.size - 1) {
        val (h0, c0) = anchors[i]
        val (h1, c1) = anchors[i + 1]
        if (t <= h1) {
            val f = ((t - h0) / (h1 - h0)).coerceIn(0f, 1f)
            return lerpColor(c0, c1, f)
        }
    }
    return anchors.last().second
}

private fun lerpColor(start: Color, stop: Color, fraction: Float): Color = Color(
    red = lerpF(start.red, stop.red, fraction),
    green = lerpF(start.green, stop.green, fraction),
    blue = lerpF(start.blue, stop.blue, fraction),
    alpha = lerpF(start.alpha, stop.alpha, fraction),
)

private val DAY_SKY_TRACK: List<Pair<Float, Color>> = listOf(
    // 浅色季六段：拂晓蓝 → 暖橙柔黄 → 暖白日光 → 晚霞红 → 暮色紫 → 夜空蓝。
    4.5f to Color(0xFF8FA6CC),  // 拂晓：清冷蓝
    6.5f to Color(0xFFA9C4E4),  // 日出前：晨蓝
    8f to Color(0xFFFFCFA1),    // 清晨：暖橙
    9.5f to Color(0xFFFFEFC8),  // 上午：柔黄
    12f to Color(0xFFFFFFFF),   // 正午：洁净日光白
    15f to Color(0xFFFFF2D8),   // 午后：澄澈暖白
    17.5f to Color(0xFFFFC79A), // 傍晚：暖橙
    18.8f to Color(0xFFFF9E86), // 日落：晚霞红
    20f to Color(0xFFC9A8CE),   // 黄昏：低饱和暮色紫
    21.5f to Color(0xFFA3A8CF), // 入夜：暮紫转蓝
    22.5f to Color(0xFF8EA3C9), // 夜间：深蓝
    28.5f to Color(0xFF7B8CB0), // 深夜：近黑蓝
    29.5f to Color(0xFF8FA6CC), // 次晨接回拂晓
)

/**
 * 深色季专用天光表（2026-12-14）：只走冷色。
 *
 * 墨绿底上暖红橙会补色中和成泥褐，所以清晨用清冷天蓝、日落用低灰暮紫，
 * 全天不出现高红绿交叉的珊瑚橙；正午与午后保留近白，深色模式在白天仍像
 * 月光。跟浅色表共用钟点锚点，换季只换颜色。
 */
private val DARK_DAY_SKY_TRACK: List<Pair<Float, Color>> = listOf(
    4.5f to Color(0xFF7E9BC4),  // 拂晓：清冷蓝
    6.5f to Color(0xFF8FB4D6),  // 日出前：晨蓝
    8f to Color(0xFF7CB8D4),    // 清晨：清冷天蓝
    9.5f to Color(0xFFA9CEDD),  // 上午：浅天青
    12f to Color(0xFFFFFFFF),   // 正午：洁净日光白
    15f to Color(0xFFF3F0E2),   // 午后：极淡暖白
    17.5f to Color(0xFFD5C4DC), // 傍晚：淡藕紫
    18.8f to Color(0xFF7D78B8), // 日落：低灰暮紫
    20f to Color(0xFF6B6FA6),   // 黄昏：深靛
    21.5f to Color(0xFF65749F), // 入夜：靛蓝
    22.5f to Color(0xFF62779D), // 夜间：深蓝
    28.5f to Color(0xFF54688C), // 深夜：近黑蓝
    29.5f to Color(0xFF7E9BC4), // 次晨接回拂晓
)

/** 本地时间的小时数（含分钟小数）。 */
internal fun localDayHours(millis: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Float {
    val time = java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalTime()
    return time.hour + time.minute / 60f + time.second / 3600f
}

/**
 * 主光位置按时间混入的比例。留一半给各家族自己摆的灯位：家族构图不被
 * 时间表完全盖掉，昼夜感又看得出来。
 */
private const val DAY_TRACK_BLEND = 0.45f

/** 光斑收紧到原来的 88%：局部透光才像照片里的窗，铺满整屏就成洗白。 */
private const val LIGHT_TIGHTEN = 0.88f

/** 收紧后补回一点亮度，整页不至于变暗。 */
private const val LIGHT_GAIN = 1.08f

/**
 * 夜空星光的可见度 0–1（2026-12-13 曹大人：加一点星光）。跟窗光同一套
 * 钟点规矩：19:30 起淡入，21 点到凌晨 4 点全亮，5:30 前淡出。跟明暗模式
 * 无关——深色模式在正午打开，天上没有星星。
 */
internal fun hapiStarVisibility(hours: Float): Float {
    val h = ((hours % 24f) + 24f) % 24f
    return when {
        h < 4f -> 1f
        h < 5.5f -> (5.5f - h) / 1.5f
        h < 19.5f -> 0f
        h < 21f -> (h - 19.5f) / 1.5f
        else -> 1f
    }.coerceIn(0f, 1f)
}

/**
 * 天色的彩度 0–1（2026-12-13）：正午纯白是 0，日落橙红接近 0.45。深色季
 * 按它给窗光补亮度——天色越彩，压在暗底上越弱，补得越多。
 */
internal fun hapiSkyColorfulness(color: Color): Float {
    val max = maxOf(color.red, color.green, color.blue)
    val min = minOf(color.red, color.green, color.blue)
    return (max - min).coerceIn(0f, 1f)
}

/**
 * 页面背景（2026-11-03，2026-11-11 改成灯位表）。
 *
 * 一条极淡的竖向渐变，再叠几团几乎看不见的光。页面自己透明，背景只在
 * 根部画一次——切页时背景不动，动的只有内容（曹大人 2026-11-03 定的）。
 */
@Immutable
data class HapiBackdropColors(
    val top: Color,
    val bottom: Color,
    val lights: List<HapiLight> = emptyList(),
    /** 颗粒质感浓度（V-12 的 3%–8% 内；曜夜 0.02）。0 = 关闭。 */
    val grainAlpha: Float = 0f,
    /** 窗光是否按一天的天色走（2026-12-13：浅色季琉璃，深色季也认钟点）。 */
    val daySky: Boolean = false,
    /** 窗光混天色的比例：浅色季 0.8，深色季 0.4。 */
    val daySkyMix: Float = 0.8f,
    /** 斜光带混天色的比例：浅色季 0.45，深色季 0.25。 */
    val daySkyBandMix: Float = 0.45f,
    /** 深色季按天色彩度补的亮度上限：最多 +30%，只有彩色时段显形。 */
    val daySkyAlphaLift: Float = 0f,
    /** 星光的最大透明度（0 = 不画）。只有琉璃深色季开，且只在真实夜里出现。 */
    val starAlpha: Float = 0f,
    /** 夜间星云的最大透明度（0 = 不画）。随 24 小时旋转与漂移，只在深色琉璃夜幕出现。 */
    val nebulaAlpha: Float = 0f,
    /**
     * 夜晚下半屏烛光的最大透明度（V2.1，0 = 不画）。
     * 浅色季也保留：只托住底部玻璃，不进星空。
     */
    val candleAlpha: Float = 0.18f,
)

val LocalHapiBackdrop = staticCompositionLocalOf {
    HapiBackdropColors(top = Color.Transparent, bottom = Color.Transparent)
}

/** 「背景流动」开关：关掉只剩呼吸，再关系统动画就完全静止。 */
val LocalAmbientMotion = staticCompositionLocalOf { true }

/** V2.1：夜间星光与烛光的出现规则。 */
val LocalNightGlow = staticCompositionLocalOf {
    app.hapi.companion.feature.settings.NightGlowMode.NIGHT_DARK
}

/** V3：夜空五通道独立开关（星野 / 北斗七星 / 24小时星云 / 流星 / 底部烛光）。 */
@Immutable
data class SkyLayerPrefs(
    val stars: Boolean = true,
    val dipper: Boolean = true,
    val nebula: Boolean = true,
    val meteor: Boolean = true,
    val candle: Boolean = true,
)

val LocalHapiSkyLayers = staticCompositionLocalOf { SkyLayerPrefs() }

/** 非 State 滚动微视差容器：列表滚动只写字段，Canvas 绘制阶段读取，零重组开销。 */
class HapiScrollParallaxHolder {
    @Volatile
    var offsetPx: Float = 0f

    fun onScrollDelta(dy: Float) {
        offsetPx = (offsetPx + dy * 0.35f).coerceIn(-480f, 480f)
    }
}

val LocalHapiScrollParallax = staticCompositionLocalOf { HapiScrollParallaxHolder() }

/**
 * 调试用的一天时刻覆盖（V2.1 §3.3）：0–24 小时，null = 跟随系统时钟。
 * 只影响根部天光/星海/烛光的取样时刻，不改任何真实时间显示。
 */
val LocalDayHourOverride = staticCompositionLocalOf<Float?> { null }

/**
 * 根部的一天时刻状态（2026-12-13）：主题层建一份，背景和玻璃沿口共用，
 * 拖动调试滑块时两边同一帧跟着变。
 */
val LocalDayHours = staticCompositionLocalOf<State<Float>?> { null }

/**
 * 当前主光源（2026-12-13）：归一化屏幕坐标 + 时段色温 + 强度。
 * 玻璃沿口按它算受光方向，高光跟着 24 小时天光走。
 *
 * 名字避开 [HapiLight]：那个是背景里的一盏灯（带轨迹、呼吸），
 * 这里是「此刻光从哪来」的单一事实，两者不是一回事。
 */
@Immutable
data class HapiDayLight(
    val x: Float,
    val y: Float,
    val color: Color,
    val intensity: Float,
    /** V3：随太阳高度角变化的投影长度倍率（正午 0.78 收紧，早晚 1.24 舒展）。 */
    val shadowScale: Float = 1f,
)

val LocalHapiLight = androidx.compose.runtime.compositionLocalOf {
    HapiDayLight(x = 0.5f, y = 0.08f, color = Color.White, intensity = 0.8f, shadowScale = 1f)
}

/** 由小时数推主光源：位置走六段轨迹，颜色取天色并混入傍晚暖调，同步计算太阳高度角投影倍率。 */
internal fun hapiLightAt(hours: Float): HapiDayLight {
    val position = hapiDayLightPosition(hours)
    val sky = hapiDaySkyTint(hours)
    val warm = hapiEveningWarmth(hours)
    val color = lerp(sky, Color(0xFFFFB168), warm * 0.55f)
    // 正午天色接近纯白，最亮；深夜蓝亮度低，沿口自然收暗。
    val intensity = (0.35f + 0.65f * sky.luminance()).coerceIn(0f, 1f)
    // 正午（12:30）太阳高度角最高，投影最短（0.78x）；早晚低斜时拉长至 1.24x。
    val h = ((hours % 24f) + 24f) % 24f
    val noonDist = (abs(h - 12.5f) / 6.5f).coerceIn(0f, 1f)
    val shadowScale = lerpF(0.78f, 1.24f, noonDist)
    return HapiDayLight(position.x, position.y, color, intensity, shadowScale)
}

@Immutable
internal data class HapiAmbientPhase(
    val seconds: Float,
    val moving: Boolean,
    val breathing: Boolean,
)

/** 系统减弱动效优先于用户开关：关闭时所有维度锁死，路径直接取中点。 */
internal fun ambientMotionPhase(
    seconds: Float,
    reducedMotion: Boolean,
    ambientMotion: Boolean,
): HapiAmbientPhase = if (reducedMotion) {
    HapiAmbientPhase(seconds = 0f, moving = false, breathing = false)
} else {
    HapiAmbientPhase(seconds = seconds, moving = ambientMotion, breathing = true)
}

/**
 * 全局背景时钟（2026-11-28）。
 *
 * 根层背景和转场遮罩必须画同一帧：各自 remember 一个时钟会从 0 重新计时，
 * 遮罩淡出时纹理/光位对不上，看起来就是整页闪一下。根层在 [HapiTheme]
 * 建一份时钟，所有临时背景副本共用。
 */
val LocalHapiAmbientClock = staticCompositionLocalOf<State<Float>?> { null }

/** 根层缓存的系统动画开关，避免转场遮罩挂起 HapiBackdrop 时反复走 Settings.Global IPC 与注册 ContentObserver。 */
val LocalSystemAnimationsEnabled = staticCompositionLocalOf<Boolean?> { null }

/**
 * 呼吸 + 路径 + 形变（2026-11-11 定稿）。
 *
 * - **20fps 上限**：慢动作在 20 和 120 帧之间看不出差别，省一半重绘。
 * - **退到后台停**、**系统关动画就静止**、**用户关「背景流动」只留呼吸**。
 * - 读数只在 Canvas 的绘制阶段被读，动画不会触发内容重组；背景单独一层
 *   graphicsLayer 并严格裁切至自身边界，防止转场页外的大半径光斑溢到首页。
 */
@Composable
fun HapiBackdrop(modifier: Modifier = Modifier) {
    val colors = LocalHapiBackdrop.current
    val ambientMotion = LocalAmbientMotion.current
    val nightGlow = LocalNightGlow.current
    val skyLayers = LocalHapiSkyLayers.current
    val scrollParallax = LocalHapiScrollParallax.current
    val systemAnimationsEnabled =
        LocalSystemAnimationsEnabled.current ?: rememberSystemAnimationsEnabled().value
    val sharedClock = LocalHapiAmbientClock.current
    val clock = sharedClock ?: rememberAmbientClock(systemAnimationsEnabled)
    // 主题层建的时刻状态优先：玻璃沿口和背景必须吃同一个值。
    val dayHours = LocalDayHours.current ?: rememberDayHours()
    Canvas(
        modifier
            .fillMaxSize()
            // 严格裁切在自身边界内：转场遮罩位于屏外或滑入途中时，大半径径向光斑绝不溢到邻页造成闪亮。
            .clipToBounds()
            // 单独一层：每帧只重画背景，不连累上面的列表和文字。
            .graphicsLayer { clip = true },
    ) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(colors.top, colors.bottom),
                startY = 0f,
                endY = size.height,
            ),
        )
        if (colors.lights.isEmpty()) {
            drawHapiGrain(colors.grainAlpha)
            return@Canvas
        }
        val longest = max(size.width, size.height)
        val phase = ambientMotionPhase(
            seconds = clock.value,
            reducedMotion = !systemAnimationsEnabled,
            ambientMotion = ambientMotion,
        )
        val seconds = phase.seconds
        val animate = phase.breathing && seconds > 0f
        val moving = phase.moving && animate
        val dayAnchor = hapiDayLightPosition(dayHours.value)
        val evening = hapiEveningWarmth(dayHours.value)
        val darkBackdrop = colors.top.luminance() < 0.5f
        val skyTint = if (colors.daySky) hapiDaySkyTint(dayHours.value, dark = darkBackdrop) else null
        // 深色季：天色越彩，窗光在暗底上越弱，按彩度补最多三成亮度
        // （2026-12-13：日落橙和清晨橙不加亮根本压不住暗底）。正午彩度为 0，
        // 深色模式在中午依然是月光白。
        val skyLift = if (skyTint != null && colors.daySkyAlphaLift > 0f) {
            1f + colors.daySkyAlphaLift * hapiSkyColorfulness(skyTint)
        } else {
            1f
        }

        fun wave(periodSeconds: Float, phase: Float): Float =
            if (!animate || periodSeconds <= 0f) 0f else sin(seconds / periodSeconds * TWO_PI + phase)

        colors.lights.forEachIndexed { index, light ->
            val phase = light.phase + index * 1.3f
            val breath = wave(14f + (index % 2) * 3f, phase + index * 1.9f)
            val sizeWave = if (moving) wave(light.scalePeriodSeconds, phase + 0.6f) else 0f
            val angleWave = if (moving) wave(light.anglePeriodSeconds, phase + 2.1f) else 0f
            val colorWave = if (moving) wave(light.colorPeriodSeconds, phase + 3.3f) else 0f

            // 主光（第一盏、且本来就会走的灯）跟着本地时间巡游；烛火这类
            // 钉死不动的灯保持原地，不硬拖。
            val mainLight = index == 0 && light.motion !is HapiLightMotion.Still
            val dayWarmth = if (mainLight) 0.06f * evening else 0f
            val baseColor = if (light.colorAlt != null && (moving || dayWarmth > 0f)) {
                // 5–10% 的邻近色摆动 + 傍晚一小档暖度：光换了温度，没换颜色。
                val swing = if (moving) 0.05f + 0.05f * colorWave else 0f
                lerp(light.color, light.colorAlt, (swing + dayWarmth).coerceIn(0f, 0.2f))
            } else {
                light.color
            }
            // 天光染色（2026-12-13）：窗光跟着一天的天色走，斜带跟一部分，
            // 地光保香槟——三盏同色会糊成一层滤镜。两季的比例各自定义。
            val tinted = when {
                skyTint == null -> baseColor
                index == 0 -> lerp(baseColor, skyTint.copy(alpha = baseColor.alpha), colors.daySkyMix)
                index == 2 -> lerp(baseColor, skyTint.copy(alpha = baseColor.alpha), colors.daySkyBandMix)
                else -> baseColor
            }
            val (motionX, motionY, envelope) = light.motionPoint(seconds, moving)
            val px = if (mainLight) lerpF(motionX, dayAnchor.x, DAY_TRACK_BLEND) else motionX
            val py = if (mainLight) lerpF(motionY, dayAnchor.y, DAY_TRACK_BLEND) else motionY
            val alpha = (tinted.alpha * envelope * (1f + 0.18f * breath) * LIGHT_GAIN *
                (if (mainLight) skyLift else 1f))
                .coerceIn(0f, 1f)
            if (alpha <= 0.001f) return@forEachIndexed
            val radius = longest * light.radius * LIGHT_TIGHTEN * (1f + light.scaleAmp * sizeWave)
            val angle = light.angleDegrees + light.angleAmpDegrees * angleWave
            val center = Offset(size.width * px, size.height * py)
            withTransform({
                translate(center.x, center.y)
                // 先压成椭圆，再整体倾斜：光和影子的角度来自这一步。
                rotate(angle, pivot = Offset.Zero)
                scale(light.scaleX, light.scaleY, pivot = Offset.Zero)
            }) {
                drawCircle(
                    // 三段渐变（2026-12-13 曹大人：光韵感看不出来）：线性两段衰减
                    // 整屏就是一片均匀的雾；中段留 52%，中间才有「一汪光」，
                    // 边缘散开，灯才立得住。
                    brush = Brush.radialGradient(
                        0f to tinted.copy(alpha = alpha),
                        0.42f to tinted.copy(alpha = alpha * 0.52f),
                        1f to tinted.copy(alpha = 0f),
                        center = Offset.Zero,
                        radius = radius,
                    ),
                    radius = radius,
                    center = Offset.Zero,
                )
            }
        }
        // 白天浅色高阶光影（V3）：清晨与午后窗棂斜影微摇 + 日间云影慢掠。
        if (!darkBackdrop && colors.daySky) {
            drawHapiDayCaustics(
                hours = dayHours.value,
                seconds = if (moving) seconds else 0f,
            )
            if (moving) {
                drawHapiDayCloudDrift(seconds = seconds)
            }
        }
        // 夜幕五通道独立渲染（V3 解耦）：星野、北斗七星、24小时星云、流星、底部烛光各自独立控制。
        val night = when (nightGlow) {
            app.hapi.companion.feature.settings.NightGlowMode.OFF -> 0f
            app.hapi.companion.feature.settings.NightGlowMode.DARK_ALWAYS ->
                if (darkBackdrop) 1f else 0f
            app.hapi.companion.feature.settings.NightGlowMode.NIGHT_DARK ->
                hapiStarVisibility(dayHours.value)
        }
        val parallaxPx = scrollParallax.offsetPx.coerceIn(-480f, 480f)
        if (night > 0.001f) {
            // 1. 夜间星云（可脱离星星单独开启，呈现暗夜极光质感）
            if (skyLayers.nebula && colors.nebulaAlpha > 0f) {
                drawHapiNebula(
                    hours = dayHours.value,
                    seconds = if (moving) seconds else 0f,
                    strength = colors.nebulaAlpha * night,
                    parallaxY = parallaxPx * 0.032f,
                )
            }
            // 2. 上半屏集中星野（76 颗背景星）
            if (skyLayers.stars && colors.starAlpha > 0f) {
                drawHapiStarfield(
                    seconds = if (moving) seconds else 0f,
                    strength = colors.starAlpha * night,
                    densityScale = density,
                    parallaxY = parallaxPx * 0.018f,
                )
            }
            // 3. 北斗七星（7+1 颗恒星 + 呼吸式星官连线 + 限量十字星芒）
            if (skyLayers.dipper && colors.starAlpha > 0f) {
                drawHapiBigDipper(
                    hours = dayHours.value,
                    seconds = if (moving) seconds else 0f,
                    strength = colors.starAlpha * night,
                    densityScale = density,
                    parallaxY = parallaxPx * 0.048f,
                )
            }
            // 4. 流星（完全独立于星野开关，流动开启时划过上半屏）
            if (skyLayers.meteor && colors.starAlpha > 0f && moving) {
                hapiMeteorAt(seconds)?.let { drawHapiMeteor(it, density) }
            }
            // 5. 下半屏暖琥珀烛光
            if (skyLayers.candle && colors.candleAlpha > 0f) {
                val breath = if (animate) 0.5f + 0.5f * sin(seconds / 10f * TWO_PI) else 0.6f
                val sway = if (moving) sin(seconds / 23f * TWO_PI) * 0.02f else 0f
                val alpha = colors.candleAlpha * night * (0.78f + 0.22f * breath)
                val center = Offset(size.width * (0.5f + sway), size.height * 0.94f)
                val radius = size.width * 0.78f
                withTransform({ scale(1f, 0.52f, pivot = center) }) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to Color(0xFFE8B268).copy(alpha = alpha),
                            0.45f to Color(0xFFD89A50).copy(alpha = alpha * 0.55f),
                            1f to Color(0xFFD89A50).copy(alpha = 0f),
                            center = center,
                            radius = radius,
                        ),
                        radius = radius,
                        center = center,
                    )
                }
            }
        }
        // 最后落一层静态胶片颗粒：只加质感，不改变灯的走向，也不覆盖内容。
        drawHapiGrain(colors.grainAlpha)
    }
}

/** 星点数量：76 颗背景星野 + 8 颗北斗七星（含开阳辅星），共 84 颗，上半屏密集、下半屏稀疏。 */
private const val STAR_COUNT = 76

/** 一颗星：位置、粗细（dp）、闪烁相位与周期、亮度权重、冷暖 0–1。 */
private data class HapiStar(
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val phase: Float,
    val periodSeconds: Float,
    val gain: Float,
    val warmth: Float,
)

/** 北斗七星在当前时刻的一颗恒星投影（用于绘制与单测校验）。 */
internal data class BigDipperStarFrame(
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val brightness: Float,
    val isAlcor: Boolean = false,
)

/**
 * 北斗七星相对几何坐标（天枢 Dubhe → 天璇 Merak → 天玑 Phecda → 天权 Megrez →
 * 玉衡 Alioth → 开阳 Mizar → 摇光 Alkaid），围绕北天极极点定义。
 */
private data class DipperTemplate(
    val dx: Float,
    val dy: Float,
    val radiusDp: Float,
    val brightness: Float,
    val isAlcor: Boolean = false,
)

private val BIG_DIPPER_TEMPLATE: List<DipperTemplate> = listOf(
    DipperTemplate(dx = 0.095f, dy = -0.052f, radiusDp = 1.48f, brightness = 0.96f), // 天枢 Dubhe
    DipperTemplate(dx = 0.092f, dy = -0.012f, radiusDp = 1.38f, brightness = 0.90f), // 天璇 Merak
    DipperTemplate(dx = 0.042f, dy = -0.004f, radiusDp = 1.35f, brightness = 0.88f), // 天玑 Phecda
    DipperTemplate(dx = 0.032f, dy = -0.038f, radiusDp = 1.15f, brightness = 0.72f), // 天权 Megrez（最暗一星）
    DipperTemplate(dx = -0.014f, dy = -0.048f, radiusDp = 1.48f, brightness = 0.98f), // 玉衡 Alioth（最亮一星）
    DipperTemplate(dx = -0.056f, dy = -0.064f, radiusDp = 1.40f, brightness = 0.92f), // 开阳 Mizar
    DipperTemplate(dx = -0.064f, dy = -0.072f, radiusDp = 0.72f, brightness = 0.56f, isAlcor = true), // 辅 Alcor
    DipperTemplate(dx = -0.104f, dy = -0.052f, radiusDp = 1.46f, brightness = 0.95f), // 摇光 Alkaid
)

/**
 * 计算北斗七星在指定小时 [hours] 的屏幕归一化坐标：
 * 围绕上半屏右上开阔区北天极（0.76, 0.22）随 24 小时周日视运动缓慢旋转。
 */
internal fun bigDipperStarsAt(hours: Float): List<BigDipperStarFrame> {
    val h = ((hours % 24f) + 24f) % 24f
    // 24 小时旋转 2π，21:00 时斗勺姿态舒展且完全避开顶部标题胶囊与状态栏。
    val angle = ((h - 21f) / 24f) * TWO_PI
    val cosA = cos(angle)
    val sinA = sin(angle)
    val poleX = 0.76f
    val poleY = 0.22f
    return BIG_DIPPER_TEMPLATE.map { star ->
        // 纵横比补偿（1080x2400 ≈ 1:2.22），旋转时保持北斗七星斗勺比例不变形。
        val rx = star.dx * cosA - star.dy * sinA
        val ry = (star.dx * sinA + star.dy * cosA) * 0.52f
        BigDipperStarFrame(
            x = poleX + rx,
            y = poleY + ry,
            radiusDp = star.radiusDp,
            brightness = star.brightness,
            isAlcor = star.isAlcor,
        )
    }
}

/** 固定种子生成：上半屏集中（88% 在 y < 0.48），下半屏仅保留极少微星（12% 在 y >= 0.48）。 */
private val HAPI_STARS: List<HapiStar> = run {
    val random = java.util.Random(20261215L)
    List(STAR_COUNT) { index ->
        val upperSky = index < (STAR_COUNT * 88) / 100
        val y = if (upperSky) {
            val roll = random.nextFloat()
            0.025f + roll * roll * 0.44f
        } else {
            0.50f + random.nextFloat() * 0.36f
        }
        val tier = random.nextFloat()
        val radiusDp = when {
            !upperSky -> 0.45f + random.nextFloat() * 0.35f
            tier > 0.84f -> 1.10f + random.nextFloat() * 0.38f // 亮星
            tier > 0.42f -> 0.75f + random.nextFloat() * 0.32f // 中星
            else -> 0.45f + random.nextFloat() * 0.28f         // 星尘
        }
        val gain = when {
            !upperSky -> 0.28f + random.nextFloat() * 0.26f
            tier > 0.84f -> 0.82f + random.nextFloat() * 0.18f
            tier > 0.42f -> 0.55f + random.nextFloat() * 0.25f
            else -> 0.32f + random.nextFloat() * 0.24f
        }
        HapiStar(
            x = 0.03f + random.nextFloat() * 0.94f,
            y = y,
            radiusDp = radiusDp,
            phase = random.nextFloat() * TWO_PI,
            periodSeconds = 4.5f + random.nextFloat() * 7.5f,
            gain = gain,
            warmth = random.nextFloat(),
        )
    }
}

/**
 * 夜间随 24 小时滚动与旋转的星云（2026-12-15；V3 支持滚动微视差）：
 * 两条低频冷碧与暮靛椭圆星云，沿 24 小时轨道缓慢巡移并随呼吸微幅起伏，
 * 集中在上半屏，克制不抢卡片文字。
 */
private fun DrawScope.drawHapiNebula(
    hours: Float,
    seconds: Float,
    strength: Float,
    parallaxY: Float = 0f,
) {
    val h = ((hours % 24f) + 24f) % 24f
    // 夜间进程：19:30 -> 05:30 映射到 0..1，驱动星云自东向西缓缓横移。
    val nightSpan = if (h >= 19.5f) (h - 19.5f) / 10f else ((h + 4.5f) / 10f).coerceIn(0f, 1f)
    val drift = sin(nightSpan * PI.toFloat())
    val waveA = if (seconds > 0f) sin(seconds / 28f * TWO_PI) else 0f
    val waveB = if (seconds > 0f) sin(seconds / 36f * TWO_PI + 1.4f) else 0f

    // 第一团：清冷碧青星云（环绕北斗七星一带）
    val centerA = Offset(
        size.width * (0.78f - 0.36f * nightSpan + 0.02f * waveA),
        size.height * (0.24f - 0.06f * drift + 0.015f * waveB) + parallaxY,
    )
    val radiusA = max(size.width, size.height) * 0.44f
    val alphaA = (strength * (0.85f + 0.15f * waveA)).coerceIn(0f, 0.45f)
    withTransform({
        translate(centerA.x, centerA.y)
        rotate(-22f + 18f * nightSpan + 3f * waveA, pivot = Offset.Zero)
        scale(1.45f, 0.52f, pivot = Offset.Zero)
    }) {
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color(0xFF56B8A8).copy(alpha = alphaA),
                0.45f to Color(0xFF3A8F9E).copy(alpha = alphaA * 0.50f),
                1f to Color.Transparent,
                center = Offset.Zero,
                radius = radiusA,
            ),
            radius = radiusA,
            center = Offset.Zero,
        )
    }

    // 第二团：暮空靛紫星云（左侧呼应，形成斜向银河带层次）
    val centerB = Offset(
        size.width * (0.24f + 0.30f * nightSpan - 0.02f * waveB),
        size.height * (0.16f + 0.08f * drift) + parallaxY * 0.78f,
    )
    val radiusB = max(size.width, size.height) * 0.40f
    val alphaB = (strength * 0.78f * (0.85f + 0.15f * waveB)).coerceIn(0f, 0.40f)
    withTransform({
        translate(centerB.x, centerB.y)
        rotate(16f - 14f * nightSpan + 2.5f * waveB, pivot = Offset.Zero)
        scale(1.38f, 0.48f, pivot = Offset.Zero)
    }) {
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color(0xFF6B7CC4).copy(alpha = alphaB),
                0.45f to Color(0xFF4B649E).copy(alpha = alphaB * 0.48f),
                1f to Color.Transparent,
                center = Offset.Zero,
                radius = radiusB,
            ),
            radius = radiusB,
            center = Offset.Zero,
        )
    }
}

/**
 * 画上半屏集中星野（76 颗背景星，独立于北斗七星与流星开关）。
 */
private fun DrawScope.drawHapiStarfield(
    seconds: Float,
    strength: Float,
    densityScale: Float,
    parallaxY: Float = 0f,
) {
    HAPI_STARS.forEach { star ->
        val pulse = if (seconds > 0f) {
            0.5f + 0.5f * sin(seconds / star.periodSeconds * TWO_PI + star.phase)
        } else {
            0.75f
        }
        val alpha = strength * star.gain * (0.38f + 0.62f * pulse)
        if (alpha <= 0.01f) return@forEach
        val center = Offset(size.width * star.x, size.height * star.y + parallaxY)
        val coreColor = lerp(Color(0xFFEAF3FF), Color(0xFFFFF4E0), star.warmth * 0.32f)
        if (star.gain >= 0.72f) {
            val haloRadius = star.radiusDp * densityScale * 3.8f
            drawCircle(
                brush = Brush.radialGradient(
                    0f to coreColor.copy(alpha = alpha * 0.52f),
                    1f to coreColor.copy(alpha = 0f),
                    center = center,
                    radius = haloRadius,
                ),
                radius = haloRadius,
                center = center,
            )
        }
        drawCircle(
            color = coreColor,
            radius = star.radiusDp * densityScale,
            center = center,
            alpha = alpha.coerceIn(0f, 0.95f),
        )
    }
}

/** 北斗七星呼吸式星官连线透明度：入场前 3.2 秒及每 36 秒周期波峰温和浮现，平时收至极淡隐线。 */
internal fun bigDipperLineAlpha(seconds: Float, strength: Float): Float {
    if (strength <= 0.001f) return 0f
    if (seconds <= 0f) return (strength * 0.08f).coerceIn(0f, 0.10f)
    val cycle = seconds % 36f
    val pulse = if (cycle < 3.2f) {
        sin((cycle / 3.2f) * PI.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    return (strength * (0.03f + 0.16f * pulse)).coerceIn(0f, 0.18f)
}

/**
 * 画北斗七星（V3 独立层）：
 * 7 颗主星 + 开阳辅星，呼吸式星官连线，按真实光谱区分冷暖星色，仅最亮 3 颗主星带细锐十字星芒。
 */
private fun DrawScope.drawHapiBigDipper(
    hours: Float,
    seconds: Float,
    strength: Float,
    densityScale: Float,
    parallaxY: Float = 0f,
) {
    val dipper = bigDipperStarsAt(hours)
    val mainDipper = dipper.filter { !it.isAlcor }
    val lineAlpha = bigDipperLineAlpha(seconds, strength)
    if (lineAlpha > 0.004f && mainDipper.size >= 7) {
        val lineColor = Color(0xFFBFE2F2).copy(alpha = lineAlpha)
        val segments = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 0, 3 to 4, 4 to 5, 5 to 6)
        val strokeW = 0.72f * densityScale
        segments.forEach { (a, b) ->
            val p0 = Offset(size.width * mainDipper[a].x, size.height * mainDipper[a].y + parallaxY)
            val p1 = Offset(size.width * mainDipper[b].x, size.height * mainDipper[b].y + parallaxY)
            drawLine(
                color = lineColor,
                start = p0,
                end = p1,
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
        }
    }
    dipper.forEachIndexed { idx, star ->
        val pulse = if (seconds > 0f) {
            0.5f + 0.5f * sin(seconds / (6.5f + idx * 0.7f) * TWO_PI + idx * 0.9f)
        } else {
            0.85f
        }
        val alpha = (strength * star.brightness * (0.72f + 0.28f * pulse)).coerceIn(0f, 0.98f)
        if (alpha <= 0.01f) return@forEachIndexed
        val center = Offset(size.width * star.x, size.height * star.y + parallaxY)
        // 天枢 Dubhe(0) 偏暖金白，玉衡 Alioth(4) 与摇光 Alkaid(7) 偏清冷蓝白
        val coreColor = when (idx) {
            0 -> Color(0xFFFFF3DC)
            4, 7 -> Color(0xFFECF6FF)
            else -> Color(0xFFF2F7FF)
        }
        val coreR = star.radiusDp * densityScale
        val haloR = coreR * 4.4f
        drawCircle(
            brush = Brush.radialGradient(
                0f to coreColor.copy(alpha = alpha * 0.62f),
                0.45f to coreColor.copy(alpha = alpha * 0.22f),
                1f to Color.Transparent,
                center = center,
                radius = haloR,
            ),
            radius = haloR,
            center = center,
        )
        // 十字星芒收紧到最亮的三颗主星（天枢、玉衡、摇光），主次更克制
        if (idx == 0 || idx == 4 || idx == 7) {
            val ray = coreR * 3.5f
            val rayColor = coreColor.copy(alpha = alpha * 0.44f)
            drawLine(
                color = rayColor,
                start = Offset(center.x - ray, center.y),
                end = Offset(center.x + ray, center.y),
                strokeWidth = 0.68f * densityScale,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = rayColor,
                start = Offset(center.x, center.y - ray),
                end = Offset(center.x, center.y + ray),
                strokeWidth = 0.68f * densityScale,
                cap = StrokeCap.Round,
            )
        }
        drawCircle(
            color = coreColor,
            radius = coreR,
            center = center,
            alpha = alpha,
        )
    }
}

/**
 * 白天浅色高阶光影一（V3）：清晨（07:30–11:30）与午后（14:00–17:45）窗棂斜影与叶影微摇。
 * 峰值透明度 3.8%，随背景流动做 22 秒正弦摆动，模拟阳光穿过窗棂洒进纸面的质感。
 */
private fun DrawScope.drawHapiDayCaustics(
    hours: Float,
    seconds: Float,
) {
    val h = ((hours % 24f) + 24f) % 24f
    val morning = if (h in 7.5f..11.5f) sin(((h - 7.5f) / 4.0f) * PI.toFloat()) else 0f
    val afternoon = if (h in 14.0f..17.8f) sin(((h - 14.0f) / 3.8f) * PI.toFloat()) else 0f
    val envelope = max(morning, afternoon).coerceIn(0f, 1f)
    if (envelope <= 0.01f) return

    val fromLeft = morning >= afternoon
    val sway = if (seconds > 0f) sin(seconds / 22f * TWO_PI) else 0f
    val alpha = 0.038f * envelope * (0.85f + 0.15f * sway)
    val baseAngle = if (fromLeft) -28f + 2.5f * sway else 26f - 2.5f * sway
    val anchorX = if (fromLeft) size.width * 0.18f else size.width * 0.82f
    val anchorY = size.height * 0.06f
    val beamColor = if (fromLeft) Color(0xFFFFFBF0) else Color(0xFFFFF3DC)

    withTransform({
        translate(anchorX, anchorY)
        rotate(baseAngle, pivot = Offset.Zero)
    }) {
        val beamOffsets = listOf(-95f, 0f, 95f)
        val beamWidths = listOf(42f, 58f, 36f)
        val beamLength = max(size.width, size.height) * 0.72f
        beamOffsets.forEachIndexed { idx, xOff ->
            val w = beamWidths[idx]
            val localAlpha = alpha * (if (idx == 1) 1f else 0.72f)
            drawRect(
                brush = Brush.verticalGradient(
                    0f to beamColor.copy(alpha = localAlpha),
                    0.55f to beamColor.copy(alpha = localAlpha * 0.45f),
                    1f to Color.Transparent,
                    startY = 0f,
                    endY = beamLength,
                ),
                topLeft = Offset(xOff - w / 2f, 0f),
                size = androidx.compose.ui.geometry.Size(w, beamLength),
            )
        }
    }
}

/**
 * 白天浅色高阶光影二（V3）：日间云影/日光斑慢掠，每 32 秒斜掠上半屏一次，替代夜间流星的日间节奏。
 */
private fun DrawScope.drawHapiDayCloudDrift(seconds: Float) {
    if (seconds <= 0f) return
    val cycle = seconds % 32f
    if (cycle > 4.8f) return
    val p = (cycle / 4.8f).coerceIn(0f, 1f)
    val envelope = sin(p * PI.toFloat()).coerceIn(0f, 1f)
    val alpha = 0.028f * envelope
    if (alpha <= 0.001f) return
    val cx = size.width * lerpF(0.15f, 0.85f, p)
    val cy = size.height * lerpF(0.10f, 0.34f, p)
    val radius = max(size.width, size.height) * 0.42f
    withTransform({
        translate(cx, cy)
        rotate(-16f, pivot = Offset.Zero)
        scale(1.5f, 0.55f, pivot = Offset.Zero)
    }) {
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color(0xFFFFFFFF).copy(alpha = alpha),
                0.5f to Color(0xFFFFF8EA).copy(alpha = alpha * 0.45f),
                1f to Color.Transparent,
                center = Offset.Zero,
                radius = radius,
            ),
            radius = radius,
            center = Offset.Zero,
        )
    }
}

/** 流星：V3 独立层，每 14–22 秒一颗，进夜间模式后 2.5–4.5 秒出现首颗，只在流动开着时出现。 */
private data class HapiMeteorEvent(
    val startSeconds: Float,
    val durationSeconds: Float,
    val x0: Float,
    val y0: Float,
    val dx: Float,
    val dy: Float,
)

private val HAPI_METEORS: List<HapiMeteorEvent> = run {
    val random = java.util.Random(20261214L)
    val events = mutableListOf<HapiMeteorEvent>()
    var t = 2.5f + random.nextFloat() * 2.0f
    while (t < 1800f) {
        val toLeft = random.nextBoolean()
        events += HapiMeteorEvent(
            startSeconds = t,
            durationSeconds = 0.85f + random.nextFloat() * 0.45f,
            x0 = if (toLeft) {
                0.25f + random.nextFloat() * 0.65f
            } else {
                0.1f + random.nextFloat() * 0.65f
            },
            y0 = 0.06f + random.nextFloat() * 0.26f,
            dx = (0.16f + random.nextFloat() * 0.12f) * (if (toLeft) -1f else 1f),
            dy = 0.05f + random.nextFloat() * 0.08f,
        )
        t += 14f + random.nextFloat() * 8f
    }
    events
}

/** 时间轴回绕：流星表排到约半小时后从头再来。 */
internal const val METEOR_LOOP_SECONDS = 1800f

/** 一帧流星：头尾位置（屏幕比例）与透明度。 */
internal data class HapiMeteorFrame(
    val tailX: Float,
    val tailY: Float,
    val headX: Float,
    val headY: Float,
    val alpha: Float,
)

/**
 * 取当前时刻的流星（2026-12-13 曹大人要流星）。纯函数，方便单测：
 * [seconds] 是背景时钟；没有流星的时刻返回 null。
 */
internal fun hapiMeteorAt(seconds: Float): HapiMeteorFrame? {
    if (seconds <= 0f) return null
    val loop = seconds % METEOR_LOOP_SECONDS
    val event = HAPI_METEORS.firstOrNull {
        loop >= it.startSeconds && loop < it.startSeconds + it.durationSeconds
    } ?: return null
    val p = ((loop - event.startSeconds) / event.durationSeconds).coerceIn(0f, 1f)
    val tailP = (p - 0.35f).coerceAtLeast(0f)
    return HapiMeteorFrame(
        tailX = event.x0 + event.dx * tailP,
        tailY = event.y0 + event.dy * tailP,
        headX = event.x0 + event.dx * p,
        headY = event.y0 + event.dy * p,
        alpha = sin(PI.toFloat() * p).coerceIn(0f, 1f),
    )
}

/** 画流星：头亮尾淡的一条斜线，头前一小团光。 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHapiMeteor(
    frame: HapiMeteorFrame,
    densityScale: Float,
) {
    val tail = Offset(size.width * frame.tailX, size.height * frame.tailY)
    val head = Offset(size.width * frame.headX, size.height * frame.headY)
    val color = Color(0xFFEAF2FF)
    drawLine(
        brush = Brush.linearGradient(
            colors = listOf(color.copy(alpha = 0f), color.copy(alpha = 0.85f * frame.alpha)),
            start = tail,
            end = head,
        ),
        start = tail,
        end = head,
        strokeWidth = 1.4f * densityScale,
        cap = StrokeCap.Round,
    )
    val haloRadius = 7f * densityScale
    drawCircle(
        brush = Brush.radialGradient(
            0f to color.copy(alpha = 0.55f * frame.alpha),
            1f to color.copy(alpha = 0f),
            center = head,
            radius = haloRadius,
        ),
        radius = haloRadius,
        center = head,
    )
    drawCircle(color = color, radius = 1.6f * densityScale, center = head, alpha = 0.9f * frame.alpha)
}

/** 路径求值：返回屏幕比例坐标 + 透明度包络。静止时取路径中点、包络 1。 */
private fun HapiLight.motionPoint(seconds: Float, animate: Boolean): Triple<Float, Float, Float> {
    val motion = motion
    if (motion is HapiLightMotion.Still || !animate) {
        return when (motion) {
            is HapiLightMotion.Still -> Triple(x, y, 1f)
            is HapiLightMotion.Line -> {
                val p = 0.5f
                Triple(lerpF(motion.x0, motion.x1, p), lerpF(motion.y0, motion.y1, p), 1f)
            }
            is HapiLightMotion.Arc -> {
                val theta = PI + PI * 0.5
                Triple(
                    motion.cx + motion.rx * cos(theta).toFloat(),
                    motion.cy + motion.ry * sin(theta).toFloat(),
                    1f,
                )
            }
        }
    }
    return when (motion) {
        is HapiLightMotion.Still -> Triple(x, y, 1f)
        is HapiLightMotion.Line -> {
            val raw = (((seconds / motion.periodSeconds + motion.phase) % 1f) + 1f) % 1f
            val p = if (motion.pingPong) 1f - abs(2f * raw - 1f) else raw
            val envelope = if (motion.fadeEnds && !motion.pingPong) sin(p * PI).toFloat() else 1f
            Triple(lerpF(motion.x0, motion.x1, p), lerpF(motion.y0, motion.y1, p), envelope)
        }
        is HapiLightMotion.Arc -> {
            val raw = (((seconds / motion.periodSeconds + motion.phase) % 1f) + 1f) % 1f
            val theta = PI + PI * raw
            val envelope = if (motion.fadeEnds) sin(raw * PI).toFloat() else 1f
            Triple(
                motion.cx + motion.rx * cos(theta).toFloat(),
                motion.cy + motion.ry * sin(theta).toFloat(),
                envelope,
            )
        }
    }
}

private fun lerpF(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

/**
 * 静态胶片颗粒（Grainient 只借 grain 语言，不搬 WebGL）。
 *
 * 192px 灰度噪点只生成一次，固定 seed；用 [TileMode.Repeated] 铺满画布。
 * 不每帧随机、不加 Shader/Blur、不新增背景层——只叠在现有根画布的最后。
 */
private const val GRAIN_TILE_SIZE = 256
private const val GRAIN_SEED = 0x48415049

private val HAPI_GRAIN: ImageBitmap by lazy {
    val pixels = IntArray(GRAIN_TILE_SIZE * GRAIN_TILE_SIZE)
    val random = Random(GRAIN_SEED)
    for (index in pixels.indices) {
        val value = random.nextInt(256)
        // 逐像素 alpha：SrcOver 在 API 26 上就是稳定效果，不依赖 Overlay 混合。
        val alpha = 96 + random.nextInt(160)
        pixels[index] = (alpha shl 24) or (value shl 16) or (value shl 8) or value
    }
    Bitmap.createBitmap(pixels, GRAIN_TILE_SIZE, GRAIN_TILE_SIZE, Bitmap.Config.ARGB_8888)
        .asImageBitmap()
}

private val HAPI_GRAIN_BRUSH: ShaderBrush by lazy {
    ShaderBrush(ImageShader(HAPI_GRAIN, TileMode.Repeated, TileMode.Repeated))
}

/** 供背景与假玻璃共用同一张颗粒纹理。 */
internal fun hapiGrainBrush(): ShaderBrush = HAPI_GRAIN_BRUSH

/** 逐像素 alpha 的 SrcOver 颗粒，API 26 与高版本观感一致。 */
private fun DrawScope.drawHapiGrain(alpha: Float) {
    if (alpha <= 0f) return
    drawRect(
        brush = HAPI_GRAIN_BRUSH,
        alpha = alpha,
    )
}

private const val BREATH_FRAME_MS = 50L
private const val TWO_PI = 6.2831855f

/** 系统动画开关会随设置变化；监听 duration scale，不能只在首次组合时读一次。 */
@Composable
internal fun rememberSystemAnimationsEnabled(): State<Boolean> {
    val context = LocalContext.current
    val enabled = remember { mutableStateOf(readSystemAnimationsEnabled(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                enabled.value = readSystemAnimationsEnabled(context)
            }
        }
        enabled.value = readSystemAnimationsEnabled(context)
        context.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        onDispose {
            context.contentResolver.unregisterContentObserver(observer)
        }
    }
    return enabled
}

private fun readSystemAnimationsEnabled(context: Context): Boolean {
    val durationScale = Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    )
    return durationScale != 0f && ValueAnimator.areAnimatorsEnabled()
}

/** 共享时钟：返回背景动画已经跑过的秒数；0 = 静止。 */
@Composable
internal fun rememberAmbientClock(animatorsEnabled: Boolean): State<Float> {
    val state: MutableState<Float> = remember { mutableStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(animatorsEnabled, resumed) {
        if (!animatorsEnabled || !resumed) {
            state.value = 0f
            return@LaunchedEffect
        }
        val start = withFrameMillis { it }
        var lastUpdate = Long.MIN_VALUE
        while (true) {
            withFrameMillis { now ->
                val elapsed = now - start
                if (lastUpdate == Long.MIN_VALUE || elapsed - lastUpdate >= BREATH_FRAME_MS) {
                    lastUpdate = elapsed
                    state.value = elapsed / 1000f
                }
            }
        }
    }
    return state
}

/**
 * 昼夜轨迹的时钟：每分钟取一次本地时间，背景按小时数挪主光。
 * 一分钟一次足够——太阳一分钟走 0.25°，肉眼一天才看得出位移。
 */
@Composable
internal fun rememberDayHours(override: Float? = LocalDayHourOverride.current): State<Float> {
    val state = remember { mutableStateOf(localDayHours(System.currentTimeMillis())) }
    LaunchedEffect(override) {
        if (override != null) {
            state.value = ((override % 24f) + 24f) % 24f
            return@LaunchedEffect
        }
        while (true) {
            state.value = localDayHours(System.currentTimeMillis())
            kotlinx.coroutines.delay(60_000L)
        }
    }
    return state
}
