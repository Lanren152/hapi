package app.hapi.companion.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Semantic color tokens that Material3's scheme does not cover: markdown,
 * code, and diff surfaces. Values mirror the web client's CSS custom
 * properties (`web/src/index.css`) for its light / dark / OLED themes so both
 * clients read the same.
 */
@Immutable
data class HapiExtendedColors(
    /** True for the dark and OLED sets -- drives syntax highlight themes. */
    val isDark: Boolean,
    val codeBackground: Color,
    val codeHeaderBackground: Color,
    val codeHeaderForeground: Color,
    /** 代码井外框的细线。它比阴影安静，又比纯色块清楚。 */
    val codeBorder: Color,
    /** 行号。只铺在 [codeBackground] 上，别处不用。 */
    val lineNumber: Color,
    /** 禁用态文字。装饰用，永远不承载信息。 */
    val textDisabled: Color,
    val inlineCodeBackground: Color,
    val inlineCodeForeground: Color,
    val blockquoteBackground: Color,
    val blockquoteBar: Color,
    val blockquoteForeground: Color,
    val tableBackground: Color,
    val tableHeaderBackground: Color,
    val divider: Color,
    val diffAddBackground: Color,
    val diffAddText: Color,
    val diffRemoveBackground: Color,
    val diffRemoveText: Color,
    val diffHunkBackground: Color,
    /** 正文链接。蓝只服务「可以跳过去看」的文本，不参与任何控件。见 DESIGN §2.7。 */
    val link: Color,
    /**
     * 进度/度量条（配额、上下文、CPU/内存、用量图、存储环）。
     * 蓝=数据，绿=动作/成功，红=危险（2026-12-06 曹大人定）。
     * 默认沿用 [link]，整套主题换色时只改这一处。
     */
    val progress: Color = link,
    val hint: Color,
    /** 用户气泡底（「我说的话」）。唯一保留的高饱和色，见 DESIGN §6。 */
    val userBubble: Color,
    val onUserBubble: Color,
    /** Agent 外层气泡底，比用户气泡轻一档。 */
    val agentBubble: Color,
    val onAgentBubble: Color,
    /** Agent 气泡里的正文内层（再降一档）。 */
    val agentBubbleInner: Color,
    /**
     * 装饰签名色（2026-11-11）：只有曜夜配了金色，用来做细线；
     * null = 这套主题不用签名线，全部走中性描边。
     */
    val signature: Color? = null,
    /**
     * 浮层玻璃的底色（2026-12-07）。null = 沿用纸张时代的 94% 纸面；
     * 玻璃家族给近黑/奶白的深色半透值，浮层文字对比不靠背景模糊。
     */
    val glassSurface: Color? = null,
    /** 数据可视化专用分类色板与待定状态占位色（2026-12-15 收口出业务层硬编码）。 */
    val chartSeries: List<Color> = emptyList(),
    val statusPendingPlaceholder: Color = Color(0x55888888),
)

private val ChartSeriesLight = listOf(
    Color(0xFF8C3B2E),
    Color(0xFF4F7DAE),
    Color(0xFFA8843F),
    Color(0xFF7D7D7D),
)

private val ChartSeriesDark = listOf(
    Color(0xFFF0A090),
    Color(0xFFA8C6E8),
    Color(0xFFE0C27A),
    Color(0xFFC0C0C0),
)

/** Mirrors `:root` (light) tokens in web/src/index.css. */
val HapiLightExtendedColors = HapiExtendedColors(
    isDark = false,
    codeBackground = Color(0xFFF7F7F7),
    codeHeaderBackground = Color(0xFFEFEFEF),
    codeHeaderForeground = Color(0xFF6B6B6B),
    codeBorder = Color(0xFFE2E2E2),
    lineNumber = Color(0xFF9A9A9A),
    textDisabled = Color(0xFFB2B2B2),
    inlineCodeBackground = Color(0xFFEFEFEF),
    inlineCodeForeground = Color(0xFF191919),
    blockquoteBackground = Color(0xFFF2F2F2),
    blockquoteBar = Color(0xFFD0D0D0),
    blockquoteForeground = Color(0xFF555555),
    tableBackground = Color(0xFFF7F7F7),
    tableHeaderBackground = Color(0xFFEFEFEF),
    divider = Color(0xFFE5E5E5),
    diffAddBackground = Color(0xFFE6F7EC),
    diffAddText = Color(0xFF14532D),
    diffRemoveBackground = Color(0xFFFDEBEB),
    diffRemoveText = Color(0xFF8C2F2A),
    diffHunkBackground = Color(0xFFEFEFEF),
    link = Color(0xFF1D4ED8),
    // 三级文字：从 #6B6B6B 提到 #636363，对 #EDEDED 从 4.55:1 到 5.13:1，
    // 空态说明这类整句正文留出余量（2026-11-04）。
    hint = Color(0xFF636363),
    // 2026-11-11：微信绿 #95EC69 换成 HAPI 绿的低饱和 tint，整块面积不再抢眼。
    userBubble = Color(0xFFD8EFC9),
    onUserBubble = Color(0xFF17351F),
    agentBubble = Color(0xFFFFFFFF),
    onAgentBubble = Color(0xFF1C1C1E),
    agentBubbleInner = Color(0xFFF2F2F2),
    chartSeries = ChartSeriesLight,
)

/** Mirrors `[data-theme="dark"]` tokens in web/src/index.css. */
val HapiDarkExtendedColors = HapiExtendedColors(
    isDark = true,
    // 与 DarkColorScheme 同一套冷石墨（2026-11-05）：代码井比卡片低半档，
    // 描边跟底色走，别在暗底上压一条硬灰线。
    codeBackground = Color(0xFF14171A),
    codeHeaderBackground = Color(0xFF1B1F23),
    codeHeaderForeground = Color(0xFFA7B0B8),
    codeBorder = Color(0xFF252B31),
    lineNumber = Color(0xFF6E7880),
    textDisabled = Color(0xFF5F666C),
    inlineCodeBackground = Color(0xFF1F2428),
    inlineCodeForeground = Color(0xFFE4E9EC),
    blockquoteBackground = Color(0xFF1A1E21),
    blockquoteBar = Color(0xFF3A4249),
    blockquoteForeground = Color(0xFFB7C0C7),
    tableBackground = Color(0xFF16191C),
    tableHeaderBackground = Color(0xFF1E2327),
    divider = Color(0xFF252B31),
    diffAddBackground = Color(0xFF12301F),
    diffAddText = Color(0xFF7EE2A8),
    diffRemoveBackground = Color(0xFF3A1A1A),
    diffRemoveText = Color(0xFFF0A9A9),
    diffHunkBackground = Color(0xFF1E2327),
    link = Color(0xFF93BDF5),
    hint = Color(0xFF7E878F),
    userBubble = Color(0xFF2A4C39),
    onUserBubble = Color(0xFFDCEFE1),
    agentBubble = Color(0xFF16191C),
    onAgentBubble = Color(0xFFE9ECEE),
    agentBubbleInner = Color(0xFF1E2327),
    chartSeries = ChartSeriesDark,
)

val LocalHapiExtendedColors = staticCompositionLocalOf { HapiLightExtendedColors }

/** `MaterialTheme.hapi.codeBackground` etc. -- provided by [HapiTheme]. */
val MaterialTheme.hapi: HapiExtendedColors
    @Composable
    @ReadOnlyComposable
    get() = LocalHapiExtendedColors.current
