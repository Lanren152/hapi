package app.hapi.companion.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 配色系统的对比度闸门（2026-11-11）。
 *
 * 每套主题的每个明暗版本都要过这几条，新增一套配色时不改判据、直接跑。
 * 文字一律按 4.5:1；状态色/描边这类非文字按 3:1。描边不在闸门里：本项目的
 * 细线是分隔用的装饰，卡片的边界靠底色差表达，不靠描边识别控件。
 */
class HapiPaletteContrastTest {

    private data class Pair(val name: String, val fg: Color, val bg: Color, val min: Double)

    private fun tokensFor(palette: HapiPalette, dark: Boolean) = hapiThemeTokens(palette, dark)

    private fun ratios(tokens: HapiThemeTokens): List<Pair> = with(tokens) {
        listOf(
            Pair("onBackground/background", scheme.onBackground, scheme.background, 4.5),
            Pair("onSurface/surfaceContainerHighest", scheme.onSurface, over(scheme.surfaceContainerHighest, scheme.background), 4.5),
            Pair("onSurfaceVariant/surfaceVariant", scheme.onSurfaceVariant, over(scheme.surfaceVariant, scheme.background), 4.5),
            Pair("onSurfaceVariant/background", scheme.onSurfaceVariant, scheme.background, 4.5),
            Pair("hint/background", extended.hint, scheme.background, 4.5),
            Pair("onUserBubble/userBubble", extended.onUserBubble, over(extended.userBubble, scheme.background), 4.5),
            Pair("onAgentBubble/agentBubble", extended.onAgentBubble, over(extended.agentBubble, scheme.background), 4.5),
            Pair("link/background", extended.link, scheme.background, 4.5),
            Pair("inlineCode", extended.inlineCodeForeground, extended.inlineCodeBackground, 4.5),
            Pair("codeHeader", extended.codeHeaderForeground, extended.codeHeaderBackground, 4.5),
            Pair("diffAdd", extended.diffAddText, extended.diffAddBackground, 4.5),
            Pair("diffRemove", extended.diffRemoveText, extended.diffRemoveBackground, 4.5),
            Pair("onPrimary/primary", scheme.onPrimary, scheme.primary, 4.5),
            Pair("primary/background", scheme.primary, scheme.background, 3.0),
            Pair("attention/background", semantic.attention, scheme.background, 3.0),
            Pair("danger/background", semantic.danger, scheme.background, 3.0),
        )
    }

    @Test
    fun everyPaletteAndModeMeetsTextContrast() {
        val failures = buildList {
            HapiPalette.entries.forEach { palette ->
                listOf(false, true).forEach { dark ->
                    val tokens = tokensFor(palette, dark)
                    ratios(tokens).forEach { pair ->
                        val ratio = contrast(pair.fg, pair.bg)
                        if (ratio < pair.min) {
                            add("${palette.storageKey}/${if (dark) "dark" else "light"} ${pair.name}=${"%.2f".format(ratio)} < ${pair.min}")
                        }
                    }
                }
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun obsidianHasBothLightAndDarkModes() {
        assertTrue(!hapiThemeTokens(HapiPalette.OBSIDIAN, dark = false).dark)
        assertTrue(hapiThemeTokens(HapiPalette.OBSIDIAN, dark = true).dark)
    }

    @Test
    fun palettesAreDistinguishable() {
        // 四套浅色的纸面不能同色，否则「换主题」只是个说法。
        val lightBackgrounds = HapiPalette.entries
            .map { hapiThemeTokens(it, dark = false).scheme.background }
        assertTrue(lightBackgrounds.toSet().size == lightBackgrounds.size)

        val darkBackgrounds = HapiPalette.entries
            .map { hapiThemeTokens(it, dark = true).scheme.background }
        assertTrue(darkBackgrounds.toSet().size == darkBackgrounds.size)
    }

    /** 半透玻璃色先按 SrcOver 压到页面底上，再算真实对比度。 */
    private fun over(fg: Color, bg: Color): Color {
        val a = fg.alpha.toDouble()
        if (a >= 1.0) return fg
        return Color(
            red = (fg.red * a + bg.red * (1 - a)).toFloat(),
            green = (fg.green * a + bg.green * (1 - a)).toFloat(),
            blue = (fg.blue * a + bg.blue * (1 - a)).toFloat(),
            alpha = 1f,
        )
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun luminance(color: Color): Double {
        fun channel(c: Float): Double {
            val v = c.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }
}
