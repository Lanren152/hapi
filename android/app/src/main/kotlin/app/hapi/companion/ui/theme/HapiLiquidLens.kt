package app.hapi.companion.ui.theme

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt

/**
 * 真·液态玻璃（2026-12-13，小米 14 Ultra / API 36 首验）。
 *
 * 之前那套玻璃是画出来的：沿口、薄雾、内阴影都在玻璃自己身上，背后的东西
 * 不会被弯折。这里换一条真路：
 *
 * 1. 玻璃组件把自己的矩形、圆角、透镜带宽度和罩色登记到 [HapiLiquidLensState]；
 * 2. 根部的 [HapiLiquidLensHost] 给整个 Compose 视图挂一个 AGSL RuntimeShader
 *    的 RenderEffect，输入就是这一帧已经合成好的画面；
 * 3. 着色器只在玻璃矩形内侧的一圈「透镜带」里挪动采样坐标：越靠边弯得越多，
 *    中心完全不动；外沿 2px 留给组件自己画的沿口，不被改写；红蓝各偏一点，
 *    做出色散，环里回渗一点玻璃罩色和高光。画面里的列表、图片、文字都跟着
 *    弯，这是真折射。
 *
 * 限制与取舍：
 * - 需要 API 33+（AGSL）。低版本、纸张家族、没有登记的玻璃一律原样返回。
 * - 透镜带宽度必须小于玻璃内边距，否则带里的前景文字也会被弯；各表面自己
 *   传 [HapiLensRegion.edgePx]。
 * - 一帧最多 16 块玻璃；常驻玻璃（输入条、浮层、菜单、归档胶囊）加上一屏
 *   可见的会话分组卡和用户气泡都走同一条根部通道，没有逐块离屏采样。
 * - 整帧多一遍 GPU；低端机不启用就是旧玻璃。
 */
@Stable
class HapiLiquidLensState {
    internal val regions = mutableStateMapOf<Any, HapiLensRegion>()

    val isSupported: Boolean
        get() = Build.VERSION.SDK_INT >= 33

    internal fun update(key: Any, rect: Rect, radiusPx: Float, edgePx: Float, tint: Color) {
        val next = HapiLensRegion(
            rect = Rect(
                left = rect.left.snapToHalfPixel(),
                top = rect.top.snapToHalfPixel(),
                right = rect.right.snapToHalfPixel(),
                bottom = rect.bottom.snapToHalfPixel(),
            ),
            radiusPx = radiusPx,
            edgePx = edgePx,
            tint = tint,
        )
        if (regions[key] != next) regions[key] = next
    }

    internal fun remove(key: Any) {
        regions.remove(key)
    }
}

@Immutable
internal data class HapiLensRegion(
    val rect: Rect,
    val radiusPx: Float,
    val edgePx: Float,
    val tint: Color,
)

private fun Float.snapToHalfPixel(): Float = (this * 2f).roundToInt() / 2f

val LocalHapiLiquidLens = staticCompositionLocalOf<HapiLiquidLensState?> { null }

/** 这块表面能不能接真折射：琉璃家族 + API 33+ + 有 key。 */
@Composable
fun hapiLensAvailable(key: Any?): Boolean =
    key != null &&
        LocalHapiLiquidLens.current?.isSupported == true &&
        LocalHapiPalette.current == HapiPalette.GRAPHITE

/**
 * 登记一块玻璃的矩形给根部着色器；自己不画任何东西。
 * 玻璃的底色、沿口、内容仍由调用方负责，这里只负责「让背后的画面弯起来」。
 */
@Composable
fun Modifier.hapiLensRegion(
    key: Any?,
    radius: Dp,
    edge: Dp,
    tint: Color,
): Modifier {
    val lensState = LocalHapiLiquidLens.current
    if (key == null || lensState == null || !lensState.isSupported) return this
    if (LocalHapiPalette.current != HapiPalette.GRAPHITE) return this
    val density = LocalDensity.current
    val radiusPx = with(density) { radius.toPx() }
    val edgePx = with(density) { edge.toPx() }
    DisposableEffect(lensState, key) {
        onDispose { lensState.remove(key) }
    }
    return this.onGloballyPositioned { coordinates ->
        lensState.update(key, coordinates.boundsInWindow(), radiusPx, edgePx, tint)
    }
}

/** 挂在根部的效果宿主：不画任何东西，只维护视图上的 RenderEffect。
 *
 * 2026-12-13：会话卡和用户气泡也接进来之后，透镜矩形会随滚动每帧移动。
 * 旧写法按「矩形列表」重建整条 RenderEffect，滚动时等于每帧重编译一次通道；
 * 现在着色器与 Effect 只建一次，之后只改 uniform——一帧内所有可见矩形
 * 仍由同一个根部通道统一计算，没有离屏模糊采样。
 */
/**
 * 诊断开关（2026-12-13）：主力机 Android 16 上胶囊只显示一圈描边、背后文字
 * 完全锐利穿透，怀疑根部整窗 RenderEffect 与 Haze 的图层采样互相盖掉。
 * 先关宿主做 A/B；确认后再决定改局部折射还是彻底去掉。
 */
private const val HAPI_LENS_HOST_ENABLED = false

@Composable
internal fun HapiLiquidLensHost(state: HapiLiquidLensState) {
    val view = LocalView.current
    val supported = HAPI_LENS_HOST_ENABLED && state.isSupported && !view.isInEditMode
    DisposableEffect(view) {
        onDispose {
            if (Build.VERSION.SDK_INT >= 33) view.setRenderEffect(null)
        }
    }
    if (!supported) return
    LaunchedEffect(view) {
        val shader = HapiLensShader.instance ?: return@LaunchedEffect
        val effect = RenderEffect.createRuntimeShaderEffect(shader, "content")
        var applied = false
        snapshotFlow { state.regions.values.toList() }.collect { regions ->
            if (regions.isEmpty()) {
                if (applied) {
                    view.setRenderEffect(null)
                    applied = false
                }
            } else {
                pushLensUniforms(view, shader, regions)
                if (!applied) {
                    view.setRenderEffect(effect)
                    applied = true
                }
            }
        }
        view.setRenderEffect(null)
    }
}

private fun pushLensUniforms(view: View, shader: RuntimeShader, regions: List<HapiLensRegion>) {
    val location = IntArray(2)
    view.getLocationInWindow(location)
    val originX = location[0].toFloat()
    val originY = location[1].toFloat()

    val rects = FloatArray(MAX_LENS_REGIONS * 4)
    val radii = FloatArray(MAX_LENS_REGIONS)
    val edges = FloatArray(MAX_LENS_REGIONS)
    val tints = FloatArray(MAX_LENS_REGIONS * 4)
    // 尺寸为零的矩形（转场、首帧、被裁掉的行）不进采样：sdRoundedRect 在
    // 退化矩形上仍会算出一圈负距离，在屏幕角上画出一条假的透镜边。
    val active = regions
        .filter { it.rect.width > 2f && it.rect.height > 2f }
        .take(MAX_LENS_REGIONS)
    active.forEachIndexed { index, region ->
        val r = region.rect
        rects[index * 4] = r.left - originX
        rects[index * 4 + 1] = r.top - originY
        rects[index * 4 + 2] = r.right - originX
        rects[index * 4 + 3] = r.bottom - originY
        radii[index] = region.radiusPx
        edges[index] = region.edgePx
        tints[index * 4] = region.tint.red
        tints[index * 4 + 1] = region.tint.green
        tints[index * 4 + 2] = region.tint.blue
        tints[index * 4 + 3] = region.tint.alpha
    }
    shader.setFloatUniform("rects", rects)
    shader.setFloatUniform("radii", radii)
    shader.setFloatUniform("edges", edges)
    shader.setFloatUniform("tints", tints)
    shader.setFloatUniform("count", active.size.toFloat())
    shader.setFloatUniform("viewSize", view.width.toFloat(), view.height.toFloat())
}

/**
 * 同一批矩形可以超过四块（2026-12-13）：会话分组卡、用户气泡都算。
 * 16 块对一屏通常够用（一屏会话卡 2–6 组、气泡 1–4 个，加上输入条/浮层）。
 */
internal const val MAX_LENS_REGIONS = 16

/**
 * 数据驱动的透镜登记：矩形由调用方按窗口坐标给出（会话列表的分组卡用）。
 *
 * 组件滚动时矩形每帧在变，这里不走 `onGloballyPositioned` 的重组链，
 * 由调用方把已经量到的边界喂进来；本函数只把矩形写进根部状态，自己不画。
 * 传入超过 16 块时取前 16 块（列表顺序＝屏上顺序）。
 */
@Composable
fun hapiLensRects(
    keyPrefix: String,
    rects: List<Rect>,
    radius: Dp,
    edge: Dp,
    tint: Color,
) {
    val lensState = LocalHapiLiquidLens.current ?: return
    if (!lensState.isSupported) return
    if (LocalHapiPalette.current != HapiPalette.GRAPHITE) return
    if (rects.isEmpty()) return
    val density = LocalDensity.current
    val radiusPx = with(density) { radius.toPx() }
    val edgePx = with(density) { edge.toPx() }
    val known = remember(keyPrefix) { mutableSetOf<String>() }
    DisposableEffect(lensState, keyPrefix) {
        onDispose {
            known.forEach { lensState.remove(it) }
            known.clear()
        }
    }
    SideEffect {
        val next = mutableSetOf<String>()
        rects.take(MAX_LENS_REGIONS).forEachIndexed { index, rect ->
            val key = "$keyPrefix-$index"
            lensState.update(key, rect, radiusPx, edgePx, tint)
            next += key
        }
        (known - next).forEach { lensState.remove(it) }
        known.clear()
        known += next
    }
}

/**
 * 透镜着色器。采样往玻璃外侧挪（`uv = coord + n * bend`）：
 * 沿口那圈看到的是外面画面被压进来，读起来就是玻璃边把背后的东西弯了；
 * 外沿 2px 原样保留，组件自己画的沿口不被改写。
 */
private const val LENS_SHADER = """
uniform shader content;
uniform float4 rects[16];
uniform float radii[16];
uniform float edges[16];
uniform float4 tints[16];
uniform float count;
uniform float2 viewSize;

const float RIM_GUARD = 2.0;

float sdRoundedRect(float2 p, float4 r, float radius) {
    float2 halfSize = (r.zw - r.xy) * 0.5;
    float2 center = r.xy + halfSize;
    float2 q = abs(p - center) - halfSize + radius;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
}

half4 main(float2 coord) {
    half4 base = content.eval(coord);
    for (int i = 0; i < 16; i++) {
        if (float(i) >= count) {
            break;
        }
        float4 r = rects[i];
        if (coord.x < r.x - 4.0 || coord.y < r.y - 4.0 ||
            coord.x > r.z + 4.0 || coord.y > r.w + 4.0) {
            continue;
        }
        float radius = radii[i];
        float d = sdRoundedRect(coord, r, radius);
        if (d > -RIM_GUARD) {
            continue;
        }
        float edge = max(edges[i], 1.0);
        float t = clamp((-d - RIM_GUARD) / edge, 0.0, 1.0);
        if (t >= 1.0) {
            continue;
        }
        float2 g = float2(
            sdRoundedRect(coord + float2(1.0, 0.0), r, radius) -
                sdRoundedRect(coord - float2(1.0, 0.0), r, radius),
            sdRoundedRect(coord + float2(0.0, 1.0), r, radius) -
                sdRoundedRect(coord - float2(0.0, 1.0), r, radius)
        );
        float len = length(g);
        if (len < 0.0001) {
            continue;
        }
        float2 n = g / len;
        float falloff = (1.0 - t) * (1.0 - t) * (1.0 - t);
        float bend = edge * 0.70 * falloff;
        // 往玻璃外侧采样：沿口那一圈看到的是外面的画面被压进来，
        // 玻璃里侧的罩色、薄雾在带内让位给这圈「透镜环」，中心保持原样。
        float2 uv = clamp(coord + n * bend, float2(1.0, 1.0), viewSize - float2(1.0, 1.0));
        half4 c = content.eval(uv);
        float disp = bend * 0.10;
        if (t < 0.55) {
            c.r = content.eval(clamp(uv - n * disp, float2(1.0, 1.0), viewSize - float2(1.0, 1.0))).r;
            c.b = content.eval(clamp(uv + n * disp, float2(1.0, 1.0), viewSize - float2(1.0, 1.0))).b;
        }
        // 玻璃色回渗：环里保留一点玻璃本色，不是直接抠了个洞。
        float4 tint = tints[i];
        c.rgb = mix(c.rgb, tint.rgb, 0.22 * (1.0 - t) * tint.a);
        // 定向高光：光从左上来，法线朝左上的一段最亮。
        float2 lightDir = normalize(float2(-0.45, -1.0));
        float spec = max(dot(n, lightDir), 0.0);
        c.rgb += half3(spec * falloff * 0.16);
        return c;
    }
    return base;
}
"""

private object HapiLensShader {
    val instance: RuntimeShader? by lazy {
        if (Build.VERSION.SDK_INT < 33) {
            null
        } else {
            runCatching { RuntimeShader(LENS_SHADER) }
                .onFailure { android.util.Log.e("HapiLens", "shader compile failed", it) }
                .getOrNull()
        }
    }
}
