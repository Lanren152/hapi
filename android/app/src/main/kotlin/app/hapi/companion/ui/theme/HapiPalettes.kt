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
 * 极光 Aurora 已并入石墨：两套在浅色下都是中性灰白 + 绿主色，差异只剩
 * 一层银白描边，留着只会让选择器多一个分不清的选项；旧存储值 `aurora`
 * 在 [fromStorageKey] 里迁回石墨。
 *
 * 规范见 `android/DESIGN.md` 的颜色系统一节。三条不变量：
 * 1. 语义色（运行/成功/等授权/失败/离线）和链接蓝全部跨主题固定，明暗各一版。
 * 2. 动作色保持 HAPI 绿相，只按模式调明度——工作台上「执行」必须一眼认得。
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

/** 一套完整皮肤：配色方案、扩展色、语义色、背景。 */
@Immutable
data class HapiThemeTokens(
    val dark: Boolean,
    val scheme: ColorScheme,
    val extended: HapiExtendedColors,
    val semantic: HapiSemantic,
    val backdrop: HapiBackdropColors,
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
    HapiPalette.GRAPHITE -> if (dark) Color(0xFF46B87A) else Color(0xFF2F7A44)
    HapiPalette.STUDY -> if (dark) Color(0xFFD9A45F) else Color(0xFFB07A3C)
    HapiPalette.SKY -> if (dark) Color(0xFF8CC0D8) else Color(0xFF2E6F8E)
    HapiPalette.OBSIDIAN -> if (dark) Color(0xFFC9A96E) else Color(0xFF8C6F32)
}

/** 设置页色块用：家族底色。和 scheme.background 保持一致，别单独跑偏。 */
fun HapiPalette.previewBackground(dark: Boolean): Color = when (this) {
    HapiPalette.GRAPHITE -> if (dark) Color(0xFF0F1214) else Color(0xFFEDEDED)
    HapiPalette.STUDY -> if (dark) Color(0xFF1B140D) else Color(0xFFF5E9D6)
    HapiPalette.SKY -> if (dark) Color(0xFF0E1A27) else Color(0xFFD9EAF7)
    HapiPalette.OBSIDIAN -> if (dark) Color(0xFF050505) else Color(0xFFF4F2EC)
}

// ---------------------------------------------------------------- 石墨 --

private fun graphiteTokens(dark: Boolean): HapiThemeTokens = HapiThemeTokens(
    dark = dark,
    scheme = if (dark) DarkColorScheme else LightColorScheme,
    extended = if (dark) HapiDarkExtendedColors else HapiLightExtendedColors,
    semantic = if (dark) DarkSemantic else LightSemantic,
    backdrop = if (dark) {
        HapiBackdropColors(
            // 页顶必须等于 background：顶栏遮罩用的是 background，两者一旦
            // 不同，标题栏就会像一块压在灰纸上的黑板（2026-11-05 曹大人报）。
            top = DarkColorScheme.background,
            bottom = Color(0xFF080A0B),
            grainAlpha = 0.045f,
            lights = listOf(
                // 石墨的光是冷空气，不是太阳：从左下往右上"升"，两端淡入淡出。
                // 第二盏错开半个周期——前一盏将散，后一盏已经在起点出现。
                HapiLight(
                    Color(0x14FFFFFF), x = 0.1f, y = 0.9f, radius = 0.85f,
                    scaleX = 1.10f, scaleY = 0.92f,
                    motion = HapiLightMotion.Line(0.10f, 0.92f, 0.92f, 0.10f, 90f),
                    angleDegrees = -8f, angleAmpDegrees = 4f, anglePeriodSeconds = 55f,
                    scaleAmp = 0.05f, scalePeriodSeconds = 32f,
                    colorAlt = Color(0xFFEAF2FF), colorPeriodSeconds = 64f,
                ),
                HapiLight(
                    Color(0x0BFFFFFF), x = 0.1f, y = 0.9f, radius = 0.8f,
                    motion = HapiLightMotion.Line(0.10f, 0.92f, 0.92f, 0.10f, 90f, phase = 0.5f),
                    scaleAmp = 0.04f, scalePeriodSeconds = 40f,
                ),
                // 左下冷光是锚：钉住不动，只呼吸。
                HapiLight(
                    Color(0x427AA4CE), x = 0.08f, y = 0.85f, radius = 0.75f,
                    scaleAmp = 0.04f, scalePeriodSeconds = 38f,
                ),
                // 底层大光：半径 1.5 屏、透明度 4%，只负责「有空气」。
                HapiLight(
                    Color(0x0A7AA4CE), x = 0.5f, y = 0.55f, radius = 1.5f,
                    scaleAmp = 0.08f, scalePeriodSeconds = 60f,
                ),
            ),
        )
    } else {
        HapiBackdropColors(
            top = LightColorScheme.background,
            bottom = Color(0xFFEAEBEA),
            grainAlpha = 0.035f,
            lights = listOf(
                // 白天同样让冷空气上升，透明度降一档（浅底上更显眼）。
                HapiLight(
                    Color(0x145B7C99), x = 0.08f, y = 0.9f, radius = 0.8f,
                    motion = HapiLightMotion.Line(0.06f, 0.94f, 0.92f, 0.12f, 85f),
                    scaleAmp = 0.06f, scalePeriodSeconds = 36f,
                    colorAlt = Color(0xFF7FA6C8), colorPeriodSeconds = 60f,
                ),
                HapiLight(
                    Color(0x0B5B7C99), x = 0.08f, y = 0.9f, radius = 0.75f,
                    motion = HapiLightMotion.Line(0.06f, 0.94f, 0.92f, 0.12f, 85f, phase = 0.5f),
                    scaleAmp = 0.04f, scalePeriodSeconds = 44f,
                ),
                HapiLight(
                    Color(0x0A5B7C99), x = 0.5f, y = 0.5f, radius = 1.5f,
                    scaleAmp = 0.08f, scalePeriodSeconds = 60f,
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
