package app.hapi.companion.ui.theme

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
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
 * - 一帧最多四块玻璃（同一屏同时出现的常驻玻璃就输入条一块，浮层另算）。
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

/** 挂在根部的效果宿主：不画任何东西，只维护视图上的 RenderEffect。 */
@Composable
internal fun HapiLiquidLensHost(state: HapiLiquidLensState) {
    val view = LocalView.current
    val regions = state.regions.values.toList()
    val active = state.isSupported && regions.isNotEmpty() && !view.isInEditMode
    LaunchedEffect(view, active, regions) {
        if (!state.isSupported) return@LaunchedEffect
        view.setRenderEffect(
            if (active) buildLensEffect(view, regions) else null,
        )
    }
    DisposableEffect(view) {
        onDispose {
            if (Build.VERSION.SDK_INT >= 33) view.setRenderEffect(null)
        }
    }
}

private fun buildLensEffect(view: View, regions: List<HapiLensRegion>): RenderEffect? {
    if (Build.VERSION.SDK_INT < 33) return null
    val shader = HapiLensShader.instance ?: return null
    val location = IntArray(2)
    view.getLocationInWindow(location)
    val originX = location[0].toFloat()
    val originY = location[1].toFloat()

    val rects = FloatArray(MAX_LENS_REGIONS * 4)
    val radii = FloatArray(MAX_LENS_REGIONS)
    val edges = FloatArray(MAX_LENS_REGIONS)
    val tints = FloatArray(MAX_LENS_REGIONS * 4)
    val count = regions.take(MAX_LENS_REGIONS).size
    regions.take(MAX_LENS_REGIONS).forEachIndexed { index, region ->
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
    shader.setFloatUniform("count", count.toFloat())
    shader.setFloatUniform("viewSize", view.width.toFloat(), view.height.toFloat())
    return RenderEffect.createRuntimeShaderEffect(shader, "content")
}

private const val MAX_LENS_REGIONS = 4

/**
 * 透镜着色器。采样往玻璃外侧挪（`uv = coord + n * bend`）：
 * 沿口那圈看到的是外面画面被压进来，读起来就是玻璃边把背后的东西弯了；
 * 外沿 2px 原样保留，组件自己画的沿口不被改写。
 */
private const val LENS_SHADER = """
uniform shader content;
uniform float4 rects[4];
uniform float radii[4];
uniform float edges[4];
uniform float4 tints[4];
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
    for (int i = 0; i < 4; i++) {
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
