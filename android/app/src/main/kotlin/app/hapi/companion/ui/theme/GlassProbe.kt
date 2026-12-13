package app.hapi.companion.ui.theme

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asComposeRenderEffect

/**
 * 玻璃管线诊断（2026-12-14，P0）。
 *
 * 目的只有一个：在动手改管线之前，把「Haze 到底有没有把模糊画出来」和
 * 「外层 graphicsLayer 的 AGSL 能不能把 Haze 的输出当成 content 读到」
 * 这两件事，用一次装机分清楚。上一轮在这两个问题上连猜两次，都猜错了。
 *
 * 三档探针只作用在顶栏标题胶囊这一块玻璃上（见 [HapiFloatingTopBar]）：
 *
 * - 关：现状，和 .1003 一样；
 * - 直通：外层挂一个原样返回的 AGSL。看起来和「关」一模一样 = 合成链路通；
 *   变成一块黑/白/透明 = 外层 RenderEffect 把 Haze 的输出吃掉了；
 * - 位移：外层把采样坐标整体右移 24px。背后那块**模糊**跟着平移，说明
 *   content 拿到的是 Haze 的输出，优先路径成立；只有清晰页面在平移，或者
 *   干脆不动，说明 content 是原始页面，优先路径作废，直接走兜底。
 *
 * 探针打开时标题胶囊的填充会被强制改成全透明，否则不透明的罩色会把整层
 * 重绘成一块板，什么都看不出来。
 */
object GlassProbe {

    const val MODE_OFF = 0
    const val MODE_PASSTHROUGH = 1
    const val MODE_SHIFT = 2

    /** 探针模式；设置页里的三选一直接改它。 */
    var mode by mutableIntStateOf(MODE_OFF)
        private set

    fun selectMode(next: Int) {
        mode = next.coerceIn(MODE_OFF, MODE_SHIFT)
        Log.i(TAG, "probe mode -> $mode")
    }

    /** 一块玻璃的实测状态。 */
    data class Record(
        val name: String,
        val hazeAttached: Boolean,
        val fillAlpha: Float,
        val widthDp: Int,
        val heightDp: Int,
    )

    private val map = mutableStateMapOf<String, Record>()

    /** 顶部状态栏实测高度（dp），由 [HapiOverlayScaffold] 上报；核 API 36 上取值是否异常。 */
    var statusBarDp by mutableIntStateOf(0)
        private set

    fun reportStatusBar(dp: Int) {
        if (statusBarDp != dp) statusBarDp = dp
    }

    /**
     * 顶栏遮罩染色（诊断）：打开后状态栏那条遮罩改成品红。
     * 它是「这条遮罩到底有没有画」的唯一判据——顶栏不透明度从 0.92 抬到 0.96
     * 之后真机上仍能读出正文，那就不是浓度问题，是这一层根本没画。
     */
    var maskDebug by mutableStateOf(false)
        private set

    fun useMaskDebug(next: Boolean) {
        maskDebug = next
    }

    val records: List<Record>
        get() = map.values.toList()

    /** 玻璃自己上报；只在 [record] 里做了去重，值没变不会触发重组。 */
    fun record(record: Record) {
        if (map[record.name] != record) {
            map[record.name] = record
            Log.i(
                TAG,
                "${record.name} haze=${record.hazeAttached} fill=${record.fillAlpha} " +
                    "${record.widthDp}x${record.heightDp}dp",
            )
        }
    }

    fun clearRecords() {
        map.clear()
    }

    /** 设置页里那一段可读屏的文本。 */
    fun summary(): String {
        val head = buildString {
            append("API ").append(Build.VERSION.SDK_INT)
            append(" · AGSL ").append(if (Build.VERSION.SDK_INT >= 33) "可用" else "不可用")
            append('\n').append("探针 ").append(
                when (mode) {
                    MODE_PASSTHROUGH -> "直通"
                    MODE_SHIFT -> "反转"
                    else -> "关"
                },
            ).append(" · 遮罩染色 ").append(if (maskDebug) "开" else "关")
        }
        val body = records.joinToString("\n") { r ->
            "${r.name}：模糊${if (r.hazeAttached) "已接" else "未接"}" +
                "，罩色 ${(r.fillAlpha * 100).toInt()}%" +
                "，${r.widthDp}×${r.heightDp}dp"
        }
        val bar = if (statusBarDp > 0) "\n状态栏 ${statusBarDp}dp" else ""
        return if (body.isEmpty()) "$head$bar\n暂无玻璃上报" else "$head$bar\n$body"
    }

    private const val TAG = "HapiGlassProbe"

    /**
     * 探针着色器。位移档给的是「反转」：图层里只要有像素，胶囊区就会翻色，
     * 一眼能看出来；图层是空的，胶囊区就照旧透明。位移那版在真机上看了半天
     * 也分不清，23 号的截图对比被滚动位置带偏，改成反转才是一次判断。
     */
    private const val PROBE_SHADER = """
uniform shader content;
uniform float2 shift;
uniform float invert;

half4 main(float2 coord) {
    half4 c = content.eval(coord + shift);
    if (invert > 0.5) {
        c.rgb = 1.0 - c.rgb;
    }
    return c;
}
"""

    private val shader: RuntimeShader? by lazy {
        if (Build.VERSION.SDK_INT < 33) {
            null
        } else {
            runCatching { RuntimeShader(PROBE_SHADER) }
                .onFailure { Log.e(TAG, "probe shader compile failed", it) }
                .getOrNull()
        }
    }

    /**
     * 当前模式对应的效果，给 `Modifier.graphicsLayer { renderEffect = ... }` 用。
     *
     * Compose 的图层只认它自己的 RenderEffect 类型，平台那份要用
     * `asComposeRenderEffect()` 包一层。按模式缓存，同一模式反复取到同一个实例，
     * 否则每次组合换一个新对象，图层会被反复重建。
     */
    fun composeEffect(): androidx.compose.ui.graphics.RenderEffect? {
        if (Build.VERSION.SDK_INT < 33) return null
        val current = mode
        effects[current]?.let { return it }
        val s = shader ?: return null
        s.setFloatUniform("shift", 0f, 0f)
        s.setFloatUniform("invert", if (current == MODE_SHIFT) 1f else 0f)
        val platform = runCatching { RenderEffect.createRuntimeShaderEffect(s, "content") }
            .onFailure { Log.e(TAG, "probe effect failed", it) }
            .getOrNull()
            ?: return null
        return platform.asComposeRenderEffect().also { effects[current] = it }
    }

    private val effects = mutableMapOf<Int, androidx.compose.ui.graphics.RenderEffect>()
}
