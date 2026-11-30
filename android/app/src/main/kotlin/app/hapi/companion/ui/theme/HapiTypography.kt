package app.hapi.companion.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hapi.companion.R

/**
 * 字阶（2026-11-03 按 dsh-Go 的表对齐）。
 *
 * **只用两档字重**：AOSP / Pixel 只带 Noto Sans CJK Regular 一个字重，w500 会被
 * 就近映射回 400，w600 以上走合成加粗。所以层级靠**字号 + 颜色 + 400/600**
 * 三样，指望 500 和 400 在中文上看得出区别是幻觉。展示字用 300，在有多字重
 * 的系统上更轻，没有时退回 400，不影响阅读。
 *
 * 行高统一在 1.35–1.65 之间：正文最松（1.65），标签最紧（1.35）。中文没有
 * 西文的 x-height 撑开行距，行高低于 1.4 会挤成一团。
 *
 * sp 会把缩放（含 Android 14 的非线性缩放）交给平台处理，不要自己乘。
 */
object HapiTypography {

    /**
     * JetBrains Mono NL（SIL OFL 1.1，2026-11-22 A13）：代码块与行内代码的等宽字体。
     * 无连字切版——agent 输出里的 `!=`、`->` 保持字面形状，不会被合成一个字。
     */
    val monoFamily = FontFamily(
        Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
        Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
    )

    /** 交给 [androidx.compose.material3.MaterialTheme] 的完整字阶。 */
    val Typography = Typography(
        displayLarge = TextStyle(
            fontSize = 36.sp, lineHeight = 43.sp, fontWeight = FontWeight.Light,
        ),
        displayMedium = TextStyle(
            fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Light,
        ),
        displaySmall = TextStyle(
            fontSize = 28.sp, lineHeight = 35.sp, fontWeight = FontWeight.Light,
        ),
        headlineLarge = TextStyle(
            fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold,
        ),
        headlineMedium = TextStyle(
            fontSize = 22.sp, lineHeight = 29.sp, fontWeight = FontWeight.SemiBold,
        ),
        headlineSmall = TextStyle(
            fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold,
        ),
        titleLarge = TextStyle(
            fontSize = 18.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold,
        ),
        titleMedium = TextStyle(
            fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold,
        ),
        titleSmall = TextStyle(
            fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
        ),
        bodyLarge = TextStyle(
            fontSize = 16.sp, lineHeight = 26.sp, fontWeight = FontWeight.Normal,
        ),
        bodyMedium = TextStyle(
            fontSize = 14.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal,
        ),
        bodySmall = TextStyle(
            fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal,
        ),
        labelLarge = TextStyle(
            fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.1.sp,
        ),
        labelMedium = TextStyle(
            fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp,
        ),
        labelSmall = TextStyle(
            fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Normal,
            letterSpacing = 0.2.sp,
        ),
    )

    /** 聊天正文。旧调用点仍按字号乘缩放，所以保持普通 [TextStyle]。 */
    val body = TextStyle(fontSize = 16.sp, lineHeight = 26.sp)

    /** 等宽正文（代码井、命令）。 */
    val code = TextStyle(fontFamily = monoFamily, fontSize = 14.sp, lineHeight = 20.sp)

    /** 说明、元信息。 */
    val caption = TextStyle(fontSize = 12.sp, lineHeight = 18.sp)

    /** 分组小标题：小字号 + 字距，替代粗分割线。 */
    val eyebrow = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
    )

    /**
     * 等宽样式统一出口：业务代码不再各写 [FontFamily.Monospace] + 字号。
     * Android 的 monospace 在不同机型上是 Droid Sans Mono / Cutive Mono，
     * 观感参差；等将来打包等宽字体，只改这一处。
     */
    fun mono(size: TextUnit = 13.sp, lineHeight: TextUnit = 20.sp): TextStyle =
        TextStyle(fontFamily = monoFamily, fontSize = size, lineHeight = lineHeight)

    /** 工具输出正文。 */
    fun monoSmall(): TextStyle = mono(size = 12.sp, lineHeight = 18.sp)

    /** 参数摘要、命令行、diff 统计。 */
    fun monoLabel(): TextStyle = mono(size = 12.sp, lineHeight = 16.sp)

    /** 展示字：大而轻，不靠粗。 */
    fun display(size: TextUnit = 28.sp): TextStyle = TextStyle(
        fontSize = size,
        lineHeight = size * 1.25f,
        fontWeight = FontWeight.Light,
    )

    /** 等宽数字：计时器、token 数、百分比不会因为数字变化抖宽度。 */
    fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")
}

/** Owns the minimum margins; children measure against this column, not the display. */
@Composable
fun ReadingColumn(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 752.dp).fillMaxWidth().padding(horizontal = 16.dp), content = content)
    }
}
