package app.hapi.companion.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * 配色家族（2026-11-11，2026-11-28 收口为四套）。
 *
 * 一个家族 = 一间屋子：灯的位置/大小/形状、底色温度、纸面冷暖。明暗是这间
 * 屋子的开灯/关灯，不属于家族本身。四套都同时提供浅色与深色。
 *
 * 极光 Aurora 已并入默认家族：两套在浅色下都是中性灰白 + 绿主色，差异只剩
 * 一层银白描边，留着只会让选择器多一个分不清的选项；旧存储值 `aurora`
 * 在 [fromStorageKey] 里迁回默认。默认家族 2026-12-07 由石墨换成琉璃，
 * 存储键仍是 `graphite`，老用户的选择和迁移链都不用动。
 *
 * 规范见 `android/DESIGN.md` 的颜色系统一节。三条不变量：
 * 1. 语义色（运行/成功/等授权/失败/离线）和链接蓝全部跨主题固定，明暗各一版。
 * 2. 纸张家族的动作色保持 HAPI 绿相，只按模式调明度；琉璃例外，主色是冷蓝，
 *    工作台上「执行」靠位置和形状认，不靠绿。
 * 3. 用户气泡取家族签名色的低饱和 tint，饱和度封顶；Agent 壳永远等于主题纸面。
 */
enum class HapiPalette(val storageKey: String) {
    GRAPHITE("graphite"),
    STUDY("study"),
    SKY("sky"),
    OBSIDIAN("obsidian"),
    ;

    companion object {
        fun fromStorageKey(raw: String?): HapiPalette = when (raw) {
            // 极光已并入石墨：老用户的选择不能丢，也不能落回默认以外的主题。
            "aurora" -> GRAPHITE
            else -> entries.firstOrNull { it.storageKey == raw } ?: GRAPHITE
        }
    }
}

/** 一套完整皮肤：配色方案、扩展色、语义色、背景、圆角。 */
@Immutable
data class HapiThemeTokens(
    val dark: Boolean,
    val scheme: ColorScheme,
    val extended: HapiExtendedColors,
    val semantic: HapiSemantic,
    val backdrop: HapiBackdropColors,
    /** 家族专属圆角；不填就是默认档。玻璃家族要更大的转角才立得住。 */
    val radii: HapiRadii = HapiRadii.Default,
)

/** 主题解析的唯一入口。 */
fun hapiThemeTokens(palette: HapiPalette, dark: Boolean): HapiThemeTokens = when (palette) {
    HapiPalette.GRAPHITE -> graphiteTokens(dark)
    HapiPalette.STUDY -> studyTokens(dark)
    HapiPalette.SKY -> skyTokens(dark)
    HapiPalette.OBSIDIAN -> obsidianTokens(dark)
}

/** 设置页色块用：家族签名色（装饰层），深色版提亮、浅色版压暗。 */
fun HapiPalette.signatureColor(dark: Boolean): Color = when (this) {
    // 琉璃的签名色是 HyperOS 那种冷蓝：开关、进度、选中都落在这一支上。
    HapiPalette.GRAPHITE -> if (dark) Color(0xFF46B87A) else Color(0xFF2F7A44)
    HapiPalette.STUDY -> if (dark) Color(0xFFD9A45F) else Color(0xFFB07A3C)
    HapiPalette.SKY -> if (dark) Color(0xFF8CC0D8) else Color(0xFF2E6F8E)
    HapiPalette.OBSIDIAN -> if (dark) Color(0xFFC9A96E) else Color(0xFF8C6F32)
}

/** 设置页色块用：家族底色。和 scheme.background 保持一致，别单独跑偏。 */
fun HapiPalette.previewBackground(dark: Boolean): Color = when (this) {
    HapiPalette.GRAPHITE -> if (dark) Color(0xFF000000) else Color(0xFFF1F3F6)
    HapiPalette.STUDY -> if (dark) Color(0xFF1B140D) else Color(0xFFF5E9D6)
    HapiPalette.SKY -> if (dark) Color(0xFF0E1A27) else Color(0xFFD9EAF7)
    HapiPalette.OBSIDIAN -> if (dark) Color(0xFF050505) else Color(0xFFF4F2EC)
}

// ---------------------------------------------------------------- 琉璃 --

/**
 * 琉璃（2026-12-07，接替石墨成为默认家族）。
 *
 * 黑是画布，不是颜色：页面底纯黑，光从底下透上来；卡片是 4%–18% 的白色
 * 半透层，压出「一块玻璃贴在黑纸上」的层次。主色换成 HyperOS 那种冷蓝——
 * 开关、进度、选中都在这支蓝上；绿只留给成功，红只留给失败。
 *
 * 没有真模糊：Android 31+ 的离屏 backdrop blur 代价高，长聊天列表一滚就掉帧。
 * 全部用「半透底 + 顶沿 1px 高光 + 细描边 + 颗粒」这套假玻璃，API 26 一致。
 */

private val GlassLightScheme: ColorScheme = LightColorScheme.copy(
    // 白天照 HyperOS 的做法：浅灰画布 + 纯白卡面，靠底色差分层。
    // 强调色保持 HAPI 绿，不跟 HyperOS 的蓝走。
    primary = Color(0xFF2F7A44),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD7F0C4),
    onPrimaryContainer = Color(0xFF14310A),
    secondary = Color(0xFF4C5866),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE9EDF3),
    onSecondaryContainer = Color(0xFF131A22),
    tertiary = Color(0xFFA65A00),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE9CC),
    onTertiaryContainer = Color(0xFF3A2200),
    background = Color(0xFFF1F3F6),
    onBackground = Color(0xFF0D1117),
    surface = Color(0xFFF1F3F6),
    onSurface = Color(0xFF0D1117),
    surfaceVariant = Color(0xFFE9EDF2),
    onSurfaceVariant = Color(0xFF4C5866),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF7F8FA),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFE7EBF1),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE3E8EF),
    outline = Color(0xFFD6DCE6),
    outlineVariant = Color(0xFFE6EAF0),
    error = Color(0xFFC62828),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF7D6D6),
    onErrorContainer = Color(0xFF5C1010),
    inverseSurface = Color(0xFF20262E),
    inverseOnSurface = Color(0xFFF4F7FA),
    inversePrimary = Color(0xFF9FE870),
    scrim = Color(0xFF000000),
)

private val GlassDarkScheme: ColorScheme = DarkColorScheme.copy(
    // 夜里是烟灰玻璃：底纯黑，卡面是一层 72%–88% 的深灰罩子，不是白色 tint。
    // 罩子透出底下 28% 的冷光，再叠顶部反光和渐变描边，才有玻璃的厚度。
    primary = Color(0xFF46B87A),
    onPrimary = Color(0xFF06210F),
    primaryContainer = Color(0xFF1F3D2C),
    onPrimaryContainer = Color(0xFFCDEBD9),
    secondary = Color(0xFFA9B4C2),
    onSecondary = Color(0xFF0A1018),
    secondaryContainer = Color(0xFF2A3038),
    onSecondaryContainer = Color(0xFFE6EDF5),
    tertiary = Color(0xFFE8B269),
    onTertiary = Color(0xFF2E1C00),
    tertiaryContainer = Color(0xFF33260F),
    onTertiaryContainer = Color(0xFFFFE2B8),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF2F5F8),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF2F5F8),
    surfaceVariant = Color(0xFF20252C),
    onSurfaceVariant = Color(0xFFA5AFBA),
    // 深灰罩子按 72 / 76 / 80 / 84 / 88% 递进；透出的 12%–28% 就是背后的冷光。
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xB83A3E46),
    surfaceContainer = Color(0xC241454E),
    surfaceContainerHigh = Color(0xCC484D57),
    surfaceContainerHighest = Color(0xD6525762),
    surfaceBright = Color(0xE05E636E),
    surfaceDim = Color(0xFF000000),
    outline = Color(0x4DFFFFFF),
    outlineVariant = Color(0x2EFFFFFF),
    error = Color(0xFFFF7A7A),
    onError = Color(0xFF3B0000),
    errorContainer = Color(0xFF4A1418),
    onErrorContainer = Color(0xFFFFD9D9),
    inverseSurface = Color(0xFFF2F5F8),
    inverseOnSurface = Color(0xFF10151B),
    inversePrimary = Color(0xFF2F7A44),
    scrim = Color(0xFF000000),
)

private val GlassLightExtended: HapiExtendedColors = HapiLightExtendedColors.copy(
    codeBackground = Color(0xFFF1F5FA),
    codeHeaderBackground = Color(0xFFE9EFF7),
    codeHeaderForeground = Color(0xFF55677C),
    codeBorder = Color(0xFFD7E0EB),
    lineNumber = Color(0xFF8FA0B2),
    textDisabled = Color(0xFFB4C0CC),
    inlineCodeBackground = Color(0xFFE6EDF6),
    inlineCodeForeground = Color(0xFF0F1620),
    blockquoteBackground = Color(0xFFEDF2F8),
    blockquoteBar = Color(0xFFC9D6E5),
    blockquoteForeground = Color(0xFF4E5F70),
    tableBackground = Color(0xFFF5F8FC),
    tableHeaderBackground = Color(0xFFEAF0F7),
    divider = Color(0xFFD8E1EB),
    diffAddBackground = Color(0xFFE2F5EA),
    diffAddText = Color(0xFF14532D),
    diffRemoveBackground = Color(0xFFFDE7E7),
    diffRemoveText = Color(0xFF8C2F2A),
    diffHunkBackground = Color(0xFFE9EFF7),
    link = Color(0xFF1D4ED8),
    progress = Color(0xFF2563EB),
    hint = Color(0xFF5B6675),
    userBubble = Color(0xFFD8EFC9),
    onUserBubble = Color(0xFF17351F),
    agentBubble = Color(0xFFFFFFFF),
    onAgentBubble = Color(0xFF101419),
    agentBubbleInner = Color(0xFFF4F6F9),
    // 浮层玻璃：98% 白，落在浅灰画布上像一块悬着的磨砂片。
    glassSurface = Color(0xFAFBFCFF),
)

private val GlassDarkExtended: HapiExtendedColors = HapiDarkExtendedColors.copy(
    codeBackground = Color(0xFF0B0F14),
    codeHeaderBackground = Color(0xFF121821),
    codeHeaderForeground = Color(0xFF9FB0C4),
    codeBorder = Color(0xFF23303E),
    lineNumber = Color(0xFF5F6E7E),
    textDisabled = Color(0xFF525E6A),
    inlineCodeBackground = Color(0xFF17212C),
    inlineCodeForeground = Color(0xFFDDE8F4),
    blockquoteBackground = Color(0xFF0E141B),
    blockquoteBar = Color(0xFF2E4055),
    blockquoteForeground = Color(0xFFA9B9C8),
    tableBackground = Color(0xFF0B0F14),
    tableHeaderBackground = Color(0xFF121821),
    divider = Color(0xFF1F2A36),
    diffAddBackground = Color(0xFF0F2A1C),
    diffAddText = Color(0xFF7FE0AA),
    diffRemoveBackground = Color(0xFF341A1E),
    diffRemoveText = Color(0xFFF2A0A6),
    diffHunkBackground = Color(0xFF16202B),
    link = Color(0xFF7FB2FF),
    progress = Color(0xFF6FA8FF),
    hint = Color(0xFF97A3AF),
    // 「我说的话」是一块绿玻璃：72% 的 HAPI 绿，透出底下的光。
    userBubble = Color(0xB82A4C39),
    onUserBubble = Color(0xFFDCEFE1),
    agentBubble = Color(0xB83A3E46),
    onAgentBubble = Color(0xFFEAF0F6),
    agentBubbleInner = Color(0xC2464B55),
    // 浮层玻璃：90% 的近黑，保证正文与代码在浮层里始终读得清。
    glassSurface = Color(0xE610141A),
)

private fun graphiteTokens(dark: Boolean): HapiThemeTokens = HapiThemeTokens(
    dark = dark,
    scheme = if (dark) GlassDarkScheme else GlassLightScheme,
    extended = if (dark) GlassDarkExtended else GlassLightExtended,
    semantic = if (dark) DarkSemantic else LightSemantic,
    radii = HapiRadii.Glass,
    backdrop = if (dark) {
        HapiBackdropColors(
            // 页顶必须等于 background：顶栏遮罩用 background，两者不同就会
            // 露出一块「压在玻璃上的黑板」。
            top = GlassDarkScheme.background,
            bottom = Color(0xFF04060A),
            grainAlpha = 0.028f,
            lights = listOf(
                // 顶部一大片冷蓝辉光，模拟 HyperOS 控制中心后面那层光。
                HapiLight(
                    Color(0x1C4E8CFF), x = 0.5f, y = 0.04f, radius = 1.0f,
                    scaleX = 1.25f, scaleY = 0.55f,
                    angleDegrees = -6f, angleAmpDegrees = 3f, anglePeriodSeconds = 60f,
                    scaleAmp = 0.06f, scalePeriodSeconds = 34f,
                    colorAlt = Color(0xFF6AA6FF), colorPeriodSeconds = 58f,
                ),
                // 斜向反光：一条极淡的宽白带，压在顶部——玻璃表面总有一道高光。
                HapiLight(
                    Color(0x10FFFFFF), x = 0.28f, y = 0.02f, radius = 0.9f,
                    scaleX = 1.6f, scaleY = 0.32f,
                    angleDegrees = -24f, angleAmpDegrees = 2f, anglePeriodSeconds = 70f,
                    scaleAmp = 0.03f, scalePeriodSeconds = 48f,
                ),
                // 左下冷光锚：钉住不动，只呼吸——玻璃要有一侧始终亮着。
                HapiLight(
                    Color(0x164E8CFF), x = 0.1f, y = 0.92f, radius = 0.6f,
                    scaleX = 1.05f, scaleY = 0.9f,
                    scaleAmp = 0.04f, scalePeriodSeconds = 38f,
                    colorAlt = Color(0xFF3D8BFF), colorPeriodSeconds = 60f,
                ),
                // 右下一点青，让黑有冷暖两层；不作方向色，只作环境。
                HapiLight(
                    Color(0x1239C6E0), x = 0.92f, y = 0.86f, radius = 0.8f,
                    scaleX = 0.9f, scaleY = 0.75f,
                    scaleAmp = 0.05f, scalePeriodSeconds = 46f,
                ),
                // 两块局部冷色：玻璃透出的颜色要有变化，不能整屏一个色。
                HapiLight(
                    Color(0x2A1E5AA8), x = 0.24f, y = 0.46f, radius = 0.45f,
                    scaleX = 1.2f, scaleY = 0.8f,
                    scaleAmp = 0.05f, scalePeriodSeconds = 44f,
                ),
                HapiLight(
                    Color(0x1A0E7C86), x = 0.86f, y = 0.72f, radius = 0.5f,
                    scaleX = 0.9f, scaleY = 1.1f,
                    scaleAmp = 0.05f, scalePeriodSeconds = 52f,
                ),
                // 底层大光：半径 1.5 屏、4%，只负责「有空气」。
                HapiLight(
                    Color(0x0C3D8BFF), x = 0.5f, y = 0.6f, radius = 1.4f,
                    scaleAmp = 0.08f, scalePeriodSeconds = 60f,
                ),
            ),
        )
    } else {
        HapiBackdropColors(
            top = GlassLightScheme.background,
            bottom = Color(0xFFE9EEF5),
            grainAlpha = 0.02f,
            lights = listOf(
                // 白天几乎是一张干净的浅灰纸：右上留一点天光，左下一点冷蓝。
                HapiLight(
                    Color(0x26FFFFFF), x = 0.72f, y = 0.06f, radius = 1.1f,
                    scaleX = 1.3f, scaleY = 0.65f,
                    scaleAmp = 0.04f, scalePeriodSeconds = 38f,
                    colorAlt = Color(0xFFF4F8FF), colorPeriodSeconds = 56f,
                ),
                HapiLight(
                    Color(0x0A5B8FE0), x = 0.1f, y = 0.9f, radius = 0.75f,
                    scaleX = 1.05f, scaleY = 0.85f,
                    scaleAmp = 0.04f, scalePeriodSeconds = 42f,
                ),
                HapiLight(
                    Color(0x074E7FC0), x = 0.5f, y = 0.6f, radius = 1.5f,
                    scaleAmp = 0.06f, scalePeriodSeconds = 60f,
                ),
            ),
        )
    },
)

// ---------------------------------------------------------------- 书斋 --

private val StudyLightScheme: ColorScheme = LightColorScheme.copy(
    background = Color(0xFFF5E9D6),
    onBackground = Color(0xFF3A2D20),
    surface = Color(0xFFF5E9D6),
    onSurface = Color(0xFF3A2D20),
    surfaceVariant = Color(0xFFEFE3CF),
    onSurfaceVariant = Color(0xFF6A5A48),
    surfaceContainerLowest = Color(0xFFFFFCF6),
    surfaceContainerLow = Color(0xFFFBF3E6),
    surfaceContainer = Color(0xFFF8EFE1),
    surfaceContainerHigh = Color(0xFFF2E6D4),
    surfaceContainerHighest = Color(0xFFEBDFC9),
    surfaceBright = Color(0xFFFFFCF6),
    surfaceDim = Color(0xFFE7D6BA),
    outline = Color(0xFFD2C0A6),
    outlineVariant = Color(0xFFE6D8C4),
    secondary = Color(0xFF6A5845),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEFE0C9),
    onSecondaryContainer = Color(0xFF3A2B1A),
    inverseSurface = Color(0xFF3A2F22),
    inverseOnSurface = Color(0xFFFBF1E2),
)

private val StudyDarkScheme: ColorScheme = DarkColorScheme.copy(
    background = Color(0xFF1B140D),
    onBackground = Color(0xFFF2E8D6),
    surface = Color(0xFF1B140D),
    onSurface = Color(0xFFF2E8D6),
    surfaceVariant = Color(0xFF2E2317),
    onSurfaceVariant = Color(0xFFC0B29C),
    surfaceContainerLowest = Color(0xFF120D08),
    surfaceContainerLow = Color(0xFF261C12),
    surfaceContainer = Color(0xFF2A2015),
    surfaceContainerHigh = Color(0xFF312619),
    surfaceContainerHighest = Color(0xFF3A2E1F),
    surfaceBright = Color(0xFF3A2E1F),
    surfaceDim = Color(0xFF120D08),
    outline = Color(0xFF564733),
    outlineVariant = Color(0xFF3A2F21),
    secondary = Color(0xFFC0B29C),
    onSecondary = Color(0xFF1F1811),
    secondaryContainer = Color(0xFF2E2317),
    onSecondaryContainer = Color(0xFFF2E8D6),
    inverseSurface = Color(0xFFF2E8D6),
    inverseOnSurface = Color(0xFF3A2F22),
)

private val StudyLightExtended: HapiExtendedColors = HapiLightExtendedColors.copy(
    codeBackground = Color(0xFFF4E7D2),
    codeHeaderBackground = Color(0xFFEEDCC2),
    codeHeaderForeground = Color(0xFF6E5A44),
    codeBorder = Color(0xFFE3CCAB),
    lineNumber = Color(0xFFA78F70),
    textDisabled = Color(0xFFC9B69A),
    inlineCodeBackground = Color(0xFFF0DFC6),
    inlineCodeForeground = Color(0xFF3B2B1A),
    blockquoteBackground = Color(0xFFF2E2CA),
    blockquoteBar = Color(0xFFDDC29C),
    blockquoteForeground = Color(0xFF6B5842),
    tableBackground = Color(0xFFF9EEDB),
    tableHeaderBackground = Color(0xFFF2E2CA),
    divider = Color(0xFFE3CCAB),
    hint = Color(0xFF6E5B46),
    userBubble = Color(0xFFEAD7B4),
    onUserBubble = Color(0xFF3A2A12),
    agentBubble = Color(0xFFFFFCF6),
    onAgentBubble = Color(0xFF3A2D20),
    agentBubbleInner = Color(0xFFF7EAD5),
)

private val StudyDarkExtended: HapiExtendedColors = HapiDarkExtendedColors.copy(
    codeBackground = Color(0xFF211811),
    codeHeaderBackground = Color(0xFF2A1F15),
    codeHeaderForeground = Color(0xFFC0B29C),
    codeBorder = Color(0xFF3A2F21),
    lineNumber = Color(0xFF958268),
    textDisabled = Color(0xFF756650),
    inlineCodeBackground = Color(0xFF2A1F15),
    inlineCodeForeground = Color(0xFFF2E8D6),
    blockquoteBackground = Color(0xFF241B12),
    blockquoteBar = Color(0xFF564733),
    blockquoteForeground = Color(0xFFC0B29C),
    tableBackground = Color(0xFF211811),
    tableHeaderBackground = Color(0xFF2A1F15),
    divider = Color(0xFF3A2F21),
    hint = Color(0xFFAC9B84),
    userBubble = Color(0xFF45351F),
    onUserBubble = Color(0xFFF6E9CC),
    agentBubble = Color(0xFF261C12),
    onAgentBubble = Color(0xFFF2E8D6),
    agentBubbleInner = Color(0xFF2E2317),
)

private fun studyTokens(dark: Boolean): HapiThemeTokens = HapiThemeTokens(
    dark = dark,
    scheme = if (dark) StudyDarkScheme else StudyLightScheme,
    extended = if (dark) StudyDarkExtended else StudyLightExtended,
    semantic = if (dark) DarkSemantic else LightSemantic,
    backdrop = if (dark) {
        HapiBackdropColors(
            top = StudyDarkScheme.background,
            bottom = Color(0xFF140F09),
            grainAlpha = 0.045f,
            lights = listOf(
                // 夜里只有台灯：灯不会走路，只有灯丝式的明暗、缩胀和色温。
                HapiLight(
                    Color(0x38F0B264), x = 0.18f, y = 0.86f, radius = 0.55f,
                    scaleAmp = 0.03f, scalePeriodSeconds = 30f,
                    colorAlt = Color(0xFFE8C078), colorPeriodSeconds = 56f,
                ),
                HapiLight(
                    Color(0x0FE8D3B0), x = 0.9f, y = 0.1f, radius = 0.8f,
                    scaleAmp = 0.03f, scalePeriodSeconds = 40f,
                ),
                HapiLight(
                    Color(0x0AE0A85C), x = 0.5f, y = 0.7f, radius = 1.4f,
                    scaleAmp = 0.08f, scalePeriodSeconds = 60f,
                ),
            ),
        )
    } else {
        HapiBackdropColors(
            top = StudyLightScheme.background,
            bottom = Color(0xFFF2D9B6),
            grainAlpha = 0.04f,
            lights = listOf(
                // 书房是唯一有"太阳"的一套：左中 → 上 → 右中，110 秒一轮，
                // 两端淡出接下一轮。台灯在白天不点，右下留一层地面反光。
                HapiLight(
                    Color(0x38F3B878), x = 0.5f, y = 0.5f, radius = 0.95f,
                    scaleX = 1.12f, scaleY = 0.90f,
                    motion = HapiLightMotion.Arc(0.5f, 0.53f, 0.46f, 0.46f, 110f),
                    angleDegrees = -8f, angleAmpDegrees = 4f, anglePeriodSeconds = 62f,
                    scaleAmp = 0.06f, scalePeriodSeconds = 34f,
                    colorAlt = Color(0xFFF2A45E), colorPeriodSeconds = 52f,
                ),
                HapiLight(
                    Color(0x14E2A06A), x = 0.9f, y = 0.95f, radius = 0.8f,
                    scaleAmp = 0.04f, scalePeriodSeconds = 42f,
                ),
                HapiLight(
                    Color(0x0CE9B06A), x = 0.5f, y = 0.6f, radius = 1.55f,
                    scaleAmp = 0.08f, scalePeriodSeconds = 60f,
                ),
            ),
        )
    },
)

// ---------------------------------------------------------------- 晴空 --

private val SkyLightScheme: ColorScheme = LightColorScheme.copy(
    background = Color(0xFFD9EAF7),
    onBackground = Color(0xFF13303F),
    surface = Color(0xFFD9EAF7),
    onSurface = Color(0xFF13303F),
    surfaceVariant = Color(0xFFD4E6F4),
    onSurfaceVariant = Color(0xFF4F6675),
    surfaceContainerLowest = Color(0xFFFAFDFF),
    surfaceContainerLow = Color(0xFFF4FAFE),
    surfaceContainer = Color(0xFFEBF5FC),
    surfaceContainerHigh = Color(0xFFE2EFF9),
    surfaceContainerHighest = Color(0xFFD8E8F5),
    surfaceBright = Color(0xFFFAFDFF),
    surfaceDim = Color(0xFFC6DCEE),
    outline = Color(0xFFAEC7D8),
    outlineVariant = Color(0xFFCDDFEC),
    secondary = Color(0xFF4E6779),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD8E9F9),
    onSecondaryContainer = Color(0xFF123243),
    inverseSurface = Color(0xFF20323F),
    inverseOnSurface = Color(0xFFF2F8FD),
)

private val SkyDarkScheme: ColorScheme = DarkColorScheme.copy(
    background = Color(0xFF0E1A27),
    onBackground = Color(0xFFDEEBF6),
    surface = Color(0xFF0E1A27),
    onSurface = Color(0xFFDEEBF6),
    surfaceVariant = Color(0xFF1E3142),
    onSurfaceVariant = Color(0xFF9DB1C2),
    surfaceContainerLowest = Color(0xFF080F16),
    surfaceContainerLow = Color(0xFF172734),
    surfaceContainer = Color(0xFF1A2B3A),
    surfaceContainerHigh = Color(0xFF1E3142),
    surfaceContainerHighest = Color(0xFF24394C),
    surfaceBright = Color(0xFF24394C),
    surfaceDim = Color(0xFF080F16),
    outline = Color(0xFF35506A),
    outlineVariant = Color(0xFF263C4E),
    secondary = Color(0xFFA9BCCB),
    onSecondary = Color(0xFF0D1720),
    secondaryContainer = Color(0xFF1E3142),
    onSecondaryContainer = Color(0xFFDEEBF6),
    inverseSurface = Color(0xFFDEEBF6),
    inverseOnSurface = Color(0xFF123243),
)

private val SkyLightExtended: HapiExtendedColors = HapiLightExtendedColors.copy(
    codeBackground = Color(0xFFE3F0FB),
    codeHeaderBackground = Color(0xFFD9EAFA),
    codeHeaderForeground = Color(0xFF4A6478),
    codeBorder = Color(0xFFC0D9EC),
    lineNumber = Color(0xFF87A0B4),
    textDisabled = Color(0xFFB5C9DA),
    inlineCodeBackground = Color(0xFFDDEDFB),
    inlineCodeForeground = Color(0xFF123243),
    blockquoteBackground = Color(0xFFE5F1FC),
    blockquoteBar = Color(0xFFBFD7EA),
    blockquoteForeground = Color(0xFF4E6779),
    tableBackground = Color(0xFFE7F2FC),
    tableHeaderBackground = Color(0xFFDDEDFB),
    divider = Color(0xFFC0D9EC),
    hint = Color(0xFF4A6478),
    userBubble = Color(0xFFC7E0F4),
    onUserBubble = Color(0xFF123449),
    agentBubble = Color(0xFFF9FDFF),
    onAgentBubble = Color(0xFF13303F),
    agentBubbleInner = Color(0xFFE9F4FD),
)

private val SkyDarkExtended: HapiExtendedColors = HapiDarkExtendedColors.copy(
    codeBackground = Color(0xFF14222F),
    codeHeaderBackground = Color(0xFF1B2D3D),
    codeHeaderForeground = Color(0xFF9DB1C2),
    codeBorder = Color(0xFF263C4E),
    lineNumber = Color(0xFF748CA1),
    textDisabled = Color(0xFF5C7387),
    inlineCodeBackground = Color(0xFF1B2D3D),
    inlineCodeForeground = Color(0xFFDEEBF6),
    blockquoteBackground = Color(0xFF172734),
    blockquoteBar = Color(0xFF35506A),
    blockquoteForeground = Color(0xFFA9BCCB),
    tableBackground = Color(0xFF14222F),
    tableHeaderBackground = Color(0xFF1B2D3D),
    divider = Color(0xFF263C4E),
    hint = Color(0xFF8FA4B5),
    userBubble = Color(0xFF1F3A50),
    onUserBubble = Color(0xFFDDEBF8),
    agentBubble = Color(0xFF172734),
    onAgentBubble = Color(0xFFDEEBF6),
    agentBubbleInner = Color(0xFF1D2F3E),
)

private fun skyTokens(dark: Boolean): HapiThemeTokens = HapiThemeTokens(
    dark = dark,
    scheme = if (dark) SkyDarkScheme else SkyLightScheme,
    extended = if (dark) SkyDarkExtended else SkyLightExtended,
    semantic = if (dark) DarkSemantic else LightSemantic,
    backdrop = if (dark) {
        HapiBackdropColors(
            top = SkyDarkScheme.background,
            bottom = Color(0xFF0A131D),
            grainAlpha = 0.035f,
            lights = listOf(
                // 晴空没有太阳，只有云：顶部天光带水平往返，地面冷光做镜像倒影。
                HapiLight(
                    Color(0x2E7FB6CF), x = 0.5f, y = -0.05f, radius = 1.0f, scaleY = 0.6f,
                    motion = HapiLightMotion.Line(
                        0.32f, -0.05f, 0.68f, -0.05f, 120f,
                        pingPong = true, fadeEnds = false,
                    ),
                    angleAmpDegrees = 2f, anglePeriodSeconds = 70f,
                    scaleAmp = 0.06f, scalePeriodSeconds = 44f,
                    colorAlt = Color(0xFF9FD0E8), colorPeriodSeconds = 58f,
                ),
                HapiLight(
                    Color(0x242E6F8E), x = 0.68f, y = 0.92f, radius = 0.75f,
                    motion = HapiLightMotion.Line(
                        0.68f, 0.92f, 0.32f, 0.92f, 120f,
                        pingPong = true, fadeEnds = false,
                    ),
                    scaleAmp = 0.04f, scalePeriodSeconds = 40f,
                ),
                HapiLight(
                    Color(0x0A7FB6CF), x = 0.5f, y = 0.5f, radius = 1.5f,
                    scaleAmp = 0.08f, scalePeriodSeconds = 60f,
                ),
            ),
        )
    } else {
        HapiBackdropColors(
            top = SkyLightScheme.background,
            bottom = Color(0xFFC3DCF3),
            grainAlpha = 0.03f,
            lights = listOf(
                // 云影横移：顶部光带左右往返，底部冷光反向跟随——光在水面上的倒影。
                HapiLight(
                    Color(0x55FFFAF0), x = 0.5f, y = -0.02f, radius = 1.15f, scaleY = 0.45f,
                    motion = HapiLightMotion.Line(
                        0.30f, -0.02f, 0.70f, -0.02f, 100f,
                        pingPong = true, fadeEnds = false,
                    ),
                    angleAmpDegrees = 2f, anglePeriodSeconds = 70f,
                    scaleAmp = 0.06f, scalePeriodSeconds = 40f,
                    colorAlt = Color(0xFFCFE9FF), colorPeriodSeconds = 58f,
                ),
                HapiLight(
                    Color(0x166FA8CE), x = 0.7f, y = 0.88f, radius = 0.85f,
                    motion = HapiLightMotion.Line(
                        0.70f, 0.88f, 0.30f, 0.88f, 100f,
                        pingPong = true, fadeEnds = false,
                    ),
                    scaleAmp = 0.04f, scalePeriodSeconds = 42f,
                ),
                HapiLight(
                    Color(0x0DFFFFFF), x = 0.5f, y = 0.5f, radius = 1.6f,
                    scaleAmp = 0.08f, scalePeriodSeconds = 60f,
                ),
            ),
        )
    },
)

// ---------------------------------------------------------------- 曜夜 --

private val ObsidianScheme: ColorScheme = DarkColorScheme.copy(
    background = Color(0xFF050505),
    onBackground = Color(0xFFECE6D9),
    surface = Color(0xFF050505),
    onSurface = Color(0xFFECE6D9),
    surfaceVariant = Color(0xFF19191E),
    onSurfaceVariant = Color(0xFFA29C8E),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF121216),
    surfaceContainer = Color(0xFF16161A),
    surfaceContainerHigh = Color(0xFF1B1B20),
    surfaceContainerHighest = Color(0xFF222228),
    surfaceBright = Color(0xFF222228),
    surfaceDim = Color(0xFF000000),
    outline = Color(0xFF3A362D),
    outlineVariant = Color(0xFF232320),
    secondary = Color(0xFFB5AF9F),
    onSecondary = Color(0xFF121212),
    secondaryContainer = Color(0xFF1B1B1E),
    onSecondaryContainer = Color(0xFFECE6D9),
    inverseSurface = Color(0xFFECE6D9),
    inverseOnSurface = Color(0xFF1A1A1A),
)

private val ObsidianExtended: HapiExtendedColors = HapiDarkExtendedColors.copy(
    codeBackground = Color(0xFF0A0A0B),
    codeHeaderBackground = Color(0xFF121214),
    codeHeaderForeground = Color(0xFFA8A294),
    codeBorder = Color(0xFF232320),
    lineNumber = Color(0xFF6E695D),
    textDisabled = Color(0xFF57534A),
    inlineCodeBackground = Color(0xFF141416),
    inlineCodeForeground = Color(0xFFECE6D9),
    blockquoteBackground = Color(0xFF0E0E10),
    blockquoteBar = Color(0xFF3A362D),
    blockquoteForeground = Color(0xFFB5AF9F),
    tableBackground = Color(0xFF0A0A0B),
    tableHeaderBackground = Color(0xFF121214),
    divider = Color(0xFF232320),
    hint = Color(0xFF8F897B),
    userBubble = Color(0xFF2C2415),
    onUserBubble = Color(0xFFF3E5C4),
    agentBubble = Color(0xFF08080A),
    onAgentBubble = Color(0xFFECE6D9),
    agentBubbleInner = Color(0xFF121214),
    signature = Color(0xFFC9A96E),
)

private val ObsidianLightScheme: ColorScheme = LightColorScheme.copy(
    // 2026-11-28：曜夜补浅色。黑金家族的白天是象牙纸 + 墨字，不是书斋的
    // 暖棕纸；色温更中性、对比更硬，才像同一块曜石翻了个面。
    background = Color(0xFFF4F2EC),
    onBackground = Color(0xFF1A1813),
    surface = Color(0xFFF4F2EC),
    onSurface = Color(0xFF1A1813),
    surfaceVariant = Color(0xFFEAE6DB),
    onSurfaceVariant = Color(0xFF5F5A4E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFBF9F4),
    surfaceContainer = Color(0xFFF6F3EB),
    surfaceContainerHigh = Color(0xFFEFEBE1),
    surfaceContainerHighest = Color(0xFFE7E2D5),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFDDD6C7),
    outline = Color(0xFFC9C1AF),
    outlineVariant = Color(0xFFE2DCCE),
    secondary = Color(0xFF6B6355),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE9E2D2),
    onSecondaryContainer = Color(0xFF24211A),
    inverseSurface = Color(0xFF2A2720),
    inverseOnSurface = Color(0xFFF6F2E8),
)

private val ObsidianLightExtended: HapiExtendedColors = HapiLightExtendedColors.copy(
    codeBackground = Color(0xFFF2EEE3),
    codeHeaderBackground = Color(0xFFEAE4D6),
    codeHeaderForeground = Color(0xFF5D574A),
    codeBorder = Color(0xFFDDD5C4),
    lineNumber = Color(0xFFA69D8B),
    textDisabled = Color(0xFFC2B9A7),
    inlineCodeBackground = Color(0xFFEDE7D9),
    inlineCodeForeground = Color(0xFF26231B),
    blockquoteBackground = Color(0xFFEFE9DC),
    blockquoteBar = Color(0xFFD6CCB6),
    blockquoteForeground = Color(0xFF5F594C),
    tableBackground = Color(0xFFFAF7F0),
    tableHeaderBackground = Color(0xFFEFE9DC),
    divider = Color(0xFFDDD5C4),
    hint = Color(0xFF6A6355),
    userBubble = Color(0xFFE9DFC7),
    onUserBubble = Color(0xFF332B18),
    agentBubble = Color(0xFFFFFFFF),
    onAgentBubble = Color(0xFF1A1813),
    agentBubbleInner = Color(0xFFF7F4EC),
    signature = Color(0xFF8C6F32),
)

private fun obsidianTokens(dark: Boolean): HapiThemeTokens = HapiThemeTokens(
    dark = dark,
    scheme = if (dark) ObsidianScheme else ObsidianLightScheme,
    extended = if (dark) ObsidianExtended else ObsidianLightExtended,
    semantic = if (dark) DarkSemantic else LightSemantic,
    backdrop = if (dark) {
        HapiBackdropColors(
            top = Color(0xFF050505),
            bottom = Color(0xFF000000),
            grainAlpha = 0.02f,
            lights = listOf(
                // 暗光帷幕（2026-11-23）：极扁、极宽的冷灰蓝椭圆，只在顶部约三分之一
                // 可见，90 秒水平往返。峰值 5%（呼吸后 4.2–6.0%），表达的是曜夜的
                // 环境层，不是新装饰；静止时停在中点，呼吸照旧。
                HapiLight(
                    Color(0x0D5A6E9A), x = 0.15f, y = 0.08f, radius = 0.55f,
                    scaleX = 1.9f, scaleY = 0.24f,
                    motion = HapiLightMotion.Line(
                        0.15f, 0.08f, 0.85f, 0.08f, 90f,
                        pingPong = true, fadeEnds = false,
                    ),
                    angleAmpDegrees = 1.5f, anglePeriodSeconds = 70f,
                    scaleAmp = 0.05f, scalePeriodSeconds = 60f,
                ),
                // 烛火不走路：只有余烬式的明暗、微缩胀和色温。
                HapiLight(
                    Color(0x2AC9A96E), x = 0.12f, y = 0.92f, radius = 0.8f,
                    scaleX = 1.15f, scaleY = 0.55f,
                    angleDegrees = 8f, angleAmpDegrees = 3f, anglePeriodSeconds = 65f,
                    scaleAmp = 0.04f, scalePeriodSeconds = 30f,
                    colorAlt = Color(0xFFE0C080), colorPeriodSeconds = 30f,
                ),
                // 冷光对照：右上一点靛蓝，让黑有冷暖两层，不再是一整块黑。
                HapiLight(
                    Color(0x104A5E8A), x = 0.9f, y = 0.16f, radius = 0.95f, scaleY = 0.8f,
                    scaleAmp = 0.05f, scalePeriodSeconds = 48f,
                ),
                HapiLight(
                    Color(0x08C9A96E), x = 0.5f, y = 0.75f, radius = 1.3f,
                    scaleAmp = 0.06f, scalePeriodSeconds = 60f,
                ),
            ),
        )
    } else {
        HapiBackdropColors(
            top = ObsidianLightScheme.background,
            bottom = Color(0xFFEAE4D7),
            grainAlpha = 0.03f,
            lights = listOf(
                // 白天的曜石是窗边的象牙纸：右上一点冷灰天光，左下一点金粉，
                // 都不走路，只呼吸——和书斋的太阳弧线分开。
                HapiLight(
                    Color(0x1AFFFFFF), x = 0.72f, y = 0.12f, radius = 1.15f,
                    scaleX = 1.35f, scaleY = 0.65f,
                    scaleAmp = 0.04f, scalePeriodSeconds = 38f,
                    colorAlt = Color(0xFFE8EEF5), colorPeriodSeconds = 56f,
                ),
                HapiLight(
                    Color(0x16C9A96E), x = 0.12f, y = 0.88f, radius = 0.85f,
                    scaleX = 1.15f, scaleY = 0.60f,
                    scaleAmp = 0.03f, scalePeriodSeconds = 32f,
                    colorAlt = Color(0xFFDDBE7E), colorPeriodSeconds = 48f,
                ),
                HapiLight(
                    Color(0x0B8A7C5E), x = 0.5f, y = 0.6f, radius = 1.5f,
                    scaleAmp = 0.06f, scalePeriodSeconds = 60f,
                ),
            ),
        )
    },
)
