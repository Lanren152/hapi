package app.hapi.companion.ui.theme

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/**
 * 液态玻璃的折射层（2026-12-14，P1）。
 *
 * 输入是**这块玻璃自己的底板**：底下那条链已经画了 Haze 的实时模糊和罩色，
 * 这里在它外面再包一层 graphicsLayer，把这个底板当成 `content` 采样。
 * 已经装机验证过这条路能拿到像素（诊断包的「反转」探针把胶囊整块翻白），
 * 所以不再另录一份屏。
 *
 * 一段 AGSL 干四件事，顺序固定：
 *
 * 1. 圆角矩形 SDF 求到边的距离，只在内侧 [band] 宽的一圈里动手；
 * 2. 采样坐标沿法线往外推，越靠边推得越多（`(1-t)^3`），中心一点不动；
 *    这一推就是「玻璃把背后的东西弯了」；
 * 3. 红蓝各错开约 1px，做出极克制的色散——真玻璃边上的那道彩边；
 * 4. 提鲜：饱和度抬到 1.18。纯压暗会把背后的颜色吃掉，抬饱和才像玻璃后面的东西。
 *
 * 性能：一次 gaussian + 一段 shader，都作用在胶囊这么小的节点上；着色器只在
 * 尺寸/半径/光源变化时重建，逐帧零分配。
 *
 * API 33 以下没有 AGSL：跳过折射，只留 Haze 模糊 + 饱和度（ColorMatrix）。
 */
internal class GlassRefraction {

    private var shader: RuntimeShader? = null
    private var shaderFailed = false
    private var cached: RenderEffect? = null
    private var kW = -1f
    private var kH = -1f
    private var kRadius = -1f
    private var kBand = -1f
    private var kLightX = 0f
    private var kLightY = 0f
    private var kHasHaze = true
    private var kStrength = -1f

    /**
     * 取这块玻璃的折射效果。参数没变就返回上一次的实例——每帧新建一个
     * RenderEffect 会让图层反复重建，那是掉帧的直接原因。
     * 尺寸变化时复用同一个 [RuntimeShader] 实例，只更新 uniform，避免重复编译。
     */
    fun effect(
        widthPx: Float,
        heightPx: Float,
        radiusPx: Float,
        bandPx: Float,
        density: Density,
        lightX: Float,
        lightY: Float,
        hasHaze: Boolean = true,
        strength: Float = 1f,
    ): RenderEffect? {
        if (Build.VERSION.SDK_INT < 33) return null
        if (widthPx <= 1f || heightPx <= 1f) return null
        val s = strength.coerceIn(0f, 1f)
        if (s <= 0.01f) return null
        val rx = lightX - 0.5f
        val ry = lightY - 0.5f
        val len = kotlin.math.hypot(rx, ry).coerceAtLeast(0.0001f)
        val lx = rx / len
        val ly = ry / len
        if (widthPx == kW && heightPx == kH && radiusPx == kRadius && bandPx == kBand &&
            lx == kLightX && ly == kLightY && hasHaze == kHasHaze && s == kStrength
        ) {
            return cached
        }
        val activeShader = shader ?: run {
            if (shaderFailed) return null
            runCatching { RuntimeShader(SHADER) }.getOrNull()?.also { shader = it } ?: run {
                shaderFailed = true
                Log.e(TAG, "shader compile failed")
                return null
            }
        }
        val vibrancyNow = 1f + (VIBRANCY - 1f) * s
        activeShader.setFloatUniform("size", widthPx, heightPx)
        activeShader.setFloatUniform("radius", radiusPx)
        activeShader.setFloatUniform("band", bandPx)
        activeShader.setFloatUniform("vibrancy", vibrancyNow)
        activeShader.setFloatUniform("specStrength", 0.20f * s)
        activeShader.setFloatUniform("toLight", lx, ly)
        val bend = runCatching { RenderEffect.createRuntimeShaderEffect(activeShader, "content") }
            .getOrNull() ?: run {
            Log.e(TAG, "runtime shader effect failed")
            return null
        }
        // 外层已有 Haze 实时模糊时，跳过多余的 4dp 链式二次模糊，省掉一半离屏渲染开销；
        // 仅在无 Haze 采样源时保留轻柔化。
        val effect = if (hasHaze) {
            bend
        } else {
            val blurPx = with(density) { SOFTEN.toPx() }
            RenderEffect.createChainEffect(
                bend,
                RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP),
            )
        }
        cached = effect
        kW = widthPx
        kH = heightPx
        kRadius = radiusPx
        kBand = bandPx
        kLightX = lx
        kLightY = ly
        kHasHaze = hasHaze
        kStrength = s
        return effect
    }

    companion object {
        private const val TAG = "HapiGlassRefraction"

        /** 提鲜倍率（V-17：1.15–1.22 之间取中）。 */
        private const val VIBRANCY = 1.18f

        private val SOFTEN = 4.dp

        /**
         * API 31–32 降级路径（2026-12-14）：移除逐帧 `canvas.saveLayer` 离屏合成，
         * 避免在 Android 12 设备上多颗胶囊叠加导致帧率下降，直接保留 Haze 模糊与沿口。
         */
        fun api31Vibrancy(): Modifier = Modifier

        private val SATURATION_FILTER: ColorFilter by lazy {
            ColorFilter.colorMatrix(
                ColorMatrix().apply { setToSaturation(1.18f) },
            )
        }

        private const val SHADER = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float band;
uniform float vibrancy;
uniform float specStrength;
uniform float2 toLight;

float sdRoundBox(float2 p, float2 halfSize, float r) {
    float2 q = abs(p) - halfSize + r;
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 p = coord - halfSize;
    float d = sdRoundBox(p, halfSize, radius);
    // t：0 在沿口，1 在折射带内侧边界。
    float t = clamp(-d / max(band, 1.0), 0.0, 1.0);
    half4 col;
    if (t < 1.0) {
        float2 g = float2(
            sdRoundBox(p + float2(1.0, 0.0), halfSize, radius) -
                sdRoundBox(p - float2(1.0, 0.0), halfSize, radius),
            sdRoundBox(p + float2(0.0, 1.0), halfSize, radius) -
                sdRoundBox(p - float2(0.0, 1.0), halfSize, radius));
        float gl = length(g);
        float2 n = gl > 0.0001 ? g / gl : float2(0.0, -1.0);
        float falloff = pow(1.0 - t, 3.0);
        float bend = band * 0.85 * falloff;
        float2 lo = float2(1.0);
        float2 hi = size - float2(1.0);
        float2 uv = clamp(coord + n * bend, lo, hi);
        col = content.eval(uv);
        // 色散按像素算：1px，跟着 falloff 收，边上才有一点彩，中心干净。
        float disp = falloff;
        col.r = content.eval(clamp(uv - n * disp, lo, hi)).r;
        col.b = content.eval(clamp(uv + n * disp, lo, hi)).b;
        // 迎光面高光：法线指向光源的那一段最亮。
        float spec = pow(max(dot(n, normalize(toLight + float2(0.0001, 0.0001))), 0.0), 3.0);
        col.rgb += half3(spec * specStrength * falloff);
    } else {
        col = content.eval(coord);
    }
    float l = dot(col.rgb, half3(0.299, 0.587, 0.114));
    col.rgb = mix(half3(l), col.rgb, vibrancy);
    return col;
}
"""
    }
}
