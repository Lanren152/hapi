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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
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
)

val LocalHapiBackdrop = staticCompositionLocalOf {
    HapiBackdropColors(top = Color.Transparent, bottom = Color.Transparent)
}

/** 「背景流动」开关：关掉只剩呼吸，再关系统动画就完全静止。 */
val LocalAmbientMotion = staticCompositionLocalOf { true }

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

/**
 * 呼吸 + 路径 + 形变（2026-11-11 定稿）。
 *
 * - **20fps 上限**：慢动作在 20 和 120 帧之间看不出差别，省一半重绘。
 * - **退到后台停**、**系统关动画就静止**、**用户关「背景流动」只留呼吸**。
 * - 读数只在 Canvas 的绘制阶段被读，动画不会触发内容重组；背景单独一层
 *   graphicsLayer，重绘只碰这一层。
 */
@Composable
fun HapiBackdrop(modifier: Modifier = Modifier) {
    val colors = LocalHapiBackdrop.current
    val ambientMotion = LocalAmbientMotion.current
    val systemAnimationsEnabled = rememberSystemAnimationsEnabled().value
    val sharedClock = LocalHapiAmbientClock.current
    val clock = sharedClock ?: rememberAmbientClock(systemAnimationsEnabled)
    Canvas(
        modifier
            .fillMaxSize()
            // 单独一层：每帧只重画背景，不连累上面的列表和文字。
            .graphicsLayer(),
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

        fun wave(periodSeconds: Float, phase: Float): Float =
            if (!animate || periodSeconds <= 0f) 0f else sin(seconds / periodSeconds * TWO_PI + phase)

        colors.lights.forEachIndexed { index, light ->
            val phase = light.phase + index * 1.3f
            val breath = wave(14f + (index % 2) * 3f, phase + index * 1.9f)
            val sizeWave = if (moving) wave(light.scalePeriodSeconds, phase + 0.6f) else 0f
            val angleWave = if (moving) wave(light.anglePeriodSeconds, phase + 2.1f) else 0f
            val colorWave = if (moving) wave(light.colorPeriodSeconds, phase + 3.3f) else 0f

            val baseColor = if (moving && light.colorAlt != null) {
                // 0–10% 的邻近色摆动：光在空气里换了温度，不是换了颜色。
                lerp(light.color, light.colorAlt, 0.05f + 0.05f * colorWave)
            } else {
                light.color
            }
            val (px, py, envelope) = light.motionPoint(seconds, moving)
            val alpha = (baseColor.alpha * envelope * (1f + 0.18f * breath))
                .coerceIn(0f, 1f)
            if (alpha <= 0.001f) return@forEachIndexed
            val radius = longest * light.radius * (1f + light.scaleAmp * sizeWave)
            val angle = light.angleDegrees + light.angleAmpDegrees * angleWave
            val center = Offset(size.width * px, size.height * py)
            withTransform({
                translate(center.x, center.y)
                // 先压成椭圆，再整体倾斜：光和影子的角度来自这一步。
                rotate(angle, pivot = Offset.Zero)
                scale(light.scaleX, light.scaleY, pivot = Offset.Zero)
            }) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(baseColor.copy(alpha = alpha), baseColor.copy(alpha = 0f)),
                        center = Offset.Zero,
                        radius = radius,
                    ),
                    radius = radius,
                    center = Offset.Zero,
                )
            }
        }
        // 最后落一层静态胶片颗粒：只加质感，不改变灯的走向，也不覆盖内容。
        drawHapiGrain(colors.grainAlpha)
    }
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
