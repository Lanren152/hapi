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
 * 2. 四套家族的动作色都保持 HAPI 绿相，只按模式调明度；琉璃从 2026-12-07
 *    起也统一成绿，蓝色只留给链接和数据进度。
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
    // 琉璃的签名色是墨玉绿：开关、选中、发送都落在这一支上。
    HapiPalette.GRAPHITE -> if (dark) Color(0xFF7CC7A4) else Color(0xFF1E6B53)
    HapiPalette.STUDY -> if (dark) Color(0xFFD9A45F) else Color(0xFFB07A3C)
    HapiPalette.SKY -> if (dark) Color(0xFF8CC0D8) else Color(0xFF2E6F8E)
    HapiPalette.OBSIDIAN -> if (dark) Color(0xFFC9A96E) else Color(0xFF8C6F32)
}

/** 设置页色块用：家族底色。和 scheme.background 保持一致，别单独跑偏。 */
fun HapiPalette.previewBackground(dark: Boolean): Color = when (this) {
    HapiPalette.GRAPHITE -> if (dark) Color(0xFF0E1512) else Color(0xFFF8F7F4)
    HapiPalette.STUDY -> if (dark) Color(0xFF1B140D) else Color(0xFFF5E9D6)
    HapiPalette.SKY -> if (dark) Color(0xFF0E1A27) else Color(0xFFD9EAF7)
    HapiPalette.OBSIDIAN -> if (dark) Color(0xFF050505) else Color(0xFFF4F2EC)
}

// ---------------------------------------------------------------- 琉璃 --

/**
 * 琉璃（2026-12-07 接替石墨成为默认家族；2026-12-12 定为「正白 / 深青玉」）。
 *
 * 一套两季，共用一个色相家族：
 * - 白天是正白：画布 #F8F7F4 只带一点暖、不刺眼，卡面纯白，两层差 3%；
 *   深玉绿只出现在开关、选中、发送这些真正要人看的地方；黄铜只做第三层点缀。
 * - 夜里是深青玉：底 #0E1512 有明确的绿灰相，不压到纯黑；卡片升到 #151D19
 *   的实色，比底亮 3%。光不从正面打，从纸背后慢慢透上来。
 *
 * 三条克制：全局只留三个低频光场（玉色顶光 + 黄铜地光 + 一条斜穿整页的
 * 玉色光带），2026-12-13 起全部慢速漂移，但仍不铺冷蓝；装饰色只出现在背景层，
 * 控件上仍是纯色；阴影核取表面色的同色相，不用灰。
 *
 * 玻璃分两档（2026-12-14 收口）：悬浮件在 API 33+ 走局部 AGSL 折射
 * （[GlassRefraction]，沿口一圈弯折背后的画面），大面板浮层与列表内玻璃
 * 只保留 Haze 真模糊与半透填充；低版本与纸张家族仍用「半透底 + 顶沿 1px
 * 高光 + 细描边 + 颗粒」这套画法，API 26 一致。
 */

private val GlassLightScheme: ColorScheme = LightColorScheme.copy(
    // 白天是正白（2026-12-12 曹大人定）：画布 #F8F7F4 只带一点点暖、不刺眼，
    // 卡面纯白；两层差 3%，用明度差分层次，细线只做辅助（V-04）。
    // 深玉绿只落在交互件上；黄铜做第三层点缀，不抢主色。
    primary = Color(0xFF1E6B53),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDBE8E1),
    onPrimaryContainer = Color(0xFF0E2A21),
    secondary = Color(0xFF57625C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE7E9E3),
    onSecondaryContainer = Color(0xFF1A211D),
    tertiary = Color(0xFF8A6A3A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF2E6D3),
    onTertiaryContainer = Color(0xFF2E1F0A),
    background = Color(0xFFF5F4F0),
    onBackground = Color(0xFF1A1B19),
    surface = Color(0xFFF5F4F0),
    onSurface = Color(0xFF1A1B19),
    surfaceVariant = Color(0xFFEFEDE7),
    onSurfaceVariant = Color(0xFF5A625C),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFCFBF8),
    surfaceContainerHigh = Color(0xFFF3F1EC),
    surfaceContainerHighest = Color(0xFFECE9E2),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE9E6DF),
    outline = Color(0xFFD8D4CC),
    outlineVariant = Color(0xFFE8E5DE),
    error = Color(0xFFB23A3A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF7DADA),
    onErrorContainer = Color(0xFF4A0F0F),
    inverseSurface = Color(0xFF232825),
    inverseOnSurface = Color(0xFFF8F7F4),
    inversePrimary = Color(0xFF8FD3B2),
    scrim = Color(0xFF000000),
)

private val GlassDarkScheme: ColorScheme = DarkColorScheme.copy(
    // 夜里是深青玉（2026-12-12 重定）：底 #0E1512 带明确的绿灰相，卡面升到
    // #151D19 的实色，比底亮 3%。之前用 5% 白半透叠在近黑上，整屏读成一块黑，
    // 层次全靠描边；现在每层都有色、有明度差（V-04），浮层才用半透墨绿灰。
    primary = Color(0xFF7CC7A4),
    onPrimary = Color(0xFF062018),
    primaryContainer = Color(0xFF173A2D),
    onPrimaryContainer = Color(0xFFC9E9D9),
    secondary = Color(0xFFA7B3AC),
    onSecondary = Color(0xFF0B1210),
    secondaryContainer = Color(0xFF1E2722),
    onSecondaryContainer = Color(0xFFE2EAE5),
    tertiary = Color(0xFFD9B57C),
    onTertiary = Color(0xFF2A1D06),
    tertiaryContainer = Color(0xFF332815),
    onTertiaryContainer = Color(0xFFF3E2C4),
    background = Color(0xFF0C1310),
    onBackground = Color(0xFFE9EEE9),
    surface = Color(0xFF0C1310),
    onSurface = Color(0xFFE9EEE9),
    surfaceVariant = Color(0xFF121A16),
    onSurfaceVariant = Color(0xFFA4AFA8),
    surfaceContainerLowest = Color(0xFF0A100D),
    surfaceContainerLow = Color(0xFF151D19),
    surfaceContainer = Color(0xFF19221D),
    surfaceContainerHigh = Color(0xFF1E2822),
    surfaceContainerHighest = Color(0xFF243029),
    surfaceBright = Color(0xFF2C3830),
    surfaceDim = Color(0xFF0A0F0C),
    outline = Color(0xFF3C473F),
    outlineVariant = Color(0xFF27312B),
    error = Color(0xFFE08A8A),
    onError = Color(0xFF3A0A0A),
    errorContainer = Color(0xFF451518),
    onErrorContainer = Color(0xFFFFDADA),
    inverseSurface = Color(0xFFE9EEE9),
    inverseOnSurface = Color(0xFF121A16),
    inversePrimary = Color(0xFF1E6B53),
    scrim = Color(0xFF000000),
)

private val GlassLightExtended: HapiExtendedColors = HapiLightExtendedColors.copy(
    codeBackground = Color(0xD9F3F1EC),
    codeHeaderBackground = Color(0xFFEDEAE3),
    codeHeaderForeground = Color(0xFF5C675F),
    codeBorder = Color(0xFFE1DED6),
    lineNumber = Color(0xFFA0A8A1),
    textDisabled = Color(0xFFB8BBB4),
    inlineCodeBackground = Color(0xFFEFECE5),
    inlineCodeForeground = Color(0xFF1C211E),
    blockquoteBackground = Color(0xFFF3F1EC),
    blockquoteBar = Color(0xFFC9D3CC),
    blockquoteForeground = Color(0xFF5A625C),
    tableBackground = Color(0xFFFCFBF8),
    tableHeaderBackground = Color(0xFFF3F1EC),
    divider = Color(0xFFE2DFD7),
    diffAddBackground = Color(0xFFE5F2E9),
    diffAddText = Color(0xFF14532D),
    diffRemoveBackground = Color(0xFFF9E6E3),
    diffRemoveText = Color(0xFF8C2F2A),
    diffHunkBackground = Color(0xFFEDEAE3),
    // 链接用低饱和的青蓝，和玉绿同处一个冷暖带，不再跳出一支网页蓝。
    link = Color(0xFF2A6A86),
    progress = Color(0xFF4E8FA6),
    hint = Color(0xFF5E6A63),
    userBubble = Color(0xADDFEAE4),
    onUserBubble = Color(0xFF123026),
    agentBubble = Color(0xFFFFFFFF),
    onAgentBubble = Color(0xFF1A1B19),
    agentBubbleInner = Color(0xFFF7F6F2),
    // 浮层玻璃：白里混 4% 玉、68% 不透明（V2.1 去灰提透）。
    glassSurface = Color(0xADF4F8F6),
)

private val GlassDarkExtended: HapiExtendedColors = HapiDarkExtendedColors.copy(
    codeBackground = Color(0xCC0C1210),
    codeHeaderBackground = Color(0xFF131B17),
    codeHeaderForeground = Color(0xFF9FACA5),
    codeBorder = Color(0xFF26302A),
    lineNumber = Color(0xFF626E67),
    textDisabled = Color(0xFF545D57),
    inlineCodeBackground = Color(0xFF18211C),
    inlineCodeForeground = Color(0xFFDCE7E1),
    blockquoteBackground = Color(0xFF101713),
    blockquoteBar = Color(0xFF2E3D35),
    blockquoteForeground = Color(0xFFA4AFA8),
    tableBackground = Color(0xFF0C1210),
    tableHeaderBackground = Color(0xFF131B17),
    divider = Color(0xFF202A24),
    diffAddBackground = Color(0xFF102B1D),
    diffAddText = Color(0xFF82E2AC),
    diffRemoveBackground = Color(0xFF351B1F),
    diffRemoveText = Color(0xFFF2A0A6),
    diffHunkBackground = Color(0xFF17201B),
    link = Color(0xFF86B7CC),
    progress = Color(0xFF7FB9CF),
    hint = Color(0xFF98A49D),
    // 「我说的话」统一用家族玉绿：60% 的玉玻璃（V2.1）。
    userBubble = Color(0x991E3A30),
    onUserBubble = Color(0xFFD8EDE3),
    agentBubble = Color(0x14FFFFFF),
    onAgentBubble = Color(0xFFE6EDE8),
    agentBubbleInner = Color(0x1EFFFFFF),
    // 浮层玻璃：42% 的墨绿灰罩子（V2.1）。
    glassSurface = Color(0x6B1D2621),
)

private fun graphiteTokens(dark: Boolean): HapiThemeTokens = HapiThemeTokens(
    dark = dark,
    scheme = if (dark) GlassDarkScheme else GlassLightScheme,
    extended = if (dark) GlassDarkExtended else GlassLightExtended,
    semantic = if (dark) GlassDarkSemantic else GlassLightSemantic,
    radii = HapiRadii.Glass,
    backdrop = if (dark) {
        HapiBackdropColors(
            // 页顶必须等于 background：顶栏遮罩用 background，两者不同就会
            // 露出一块「压在玻璃上的黑板」。
            top = GlassDarkScheme.background,
            bottom = Color(0xFF0B110E),
            // 大面积渐变底压 1.5% 颗粒（2026-12-14，原 3%）：被窗光抬到中暗灰
            // 的区域里，3% 颗粒会显成一层蒙灰的脏噪点。只为破色带，够细就行。
            grainAlpha = 0.015f,
            // 深色季节也认一天的天色（2026-12-13 曹大人：深色模式不只在夜里
            // 开）。混得比浅色季轻：暗底上颜色本能就显眼，28% 读得出时段又
            // 不会成一盏彩色灯。深色季走专用冷色表（2026-12-14，见
            // hapiDaySkyTint），不再按彩度补亮度——0.3 的提亮会把彩色时段的
            // 光斑糊成整屏脏雾。正午天色是白的，深色模式在中午仍是月光白。
            daySky = true,
            daySkyMix = 0.28f,
            daySkyBandMix = 0.25f,
            daySkyAlphaLift = 0f,
            // 星光和流星（2026-12-13）：只在真实夜里出现，正午的深色模式
            // 天上没有星星。30 颗实心亮核、大星带光晕，明灭在 0.35–1 之间
            // 摆得看得见；每 7–16 秒一颗流星划过。
            starAlpha = 0.5f,
            candleAlpha = 0.20f,
            lights = listOf(
                // 顶部一盏月光白（2026-12-13 曹大人：绿色光晕不好看）。光只负责
                // 明暗和走位，颜色交给卡片和按钮——玉色留在签名色和状态点上，
                // 背景再铺一层绿就成绿雾了。半径收到 0.58（2026-12-14）：0.85
                // 的巨斑几乎铺满上半屏，光韵糊成整片灰雾，收紧后只留边缘一团。
                HapiLight(
                    Color(0x26DFEDE6), x = 0.5f, y = 0.0f, radius = 0.58f,
                    scaleX = 1.35f, scaleY = 0.55f,
                    motion = HapiLightMotion.Line(
                        0.22f, 0.02f, 0.78f, 0.0f, 60f,
                        pingPong = true, fadeEnds = false,
                    ),
                    angleDegrees = -6f, angleAmpDegrees = 3f, anglePeriodSeconds = 64f,
                    scaleAmp = 0.05f, scalePeriodSeconds = 38f,
                    colorAlt = Color(0xFFF4FAF6), colorPeriodSeconds = 56f,
                ),
                // 左下一点黄铜地光：给月光一个暖侧，不做第二强调色；克制到
                // 刚能觉出暖。2026-12-14 透明度减半（0x10→0x08）：暖灰地光与
                // 顶光在中屏交汇曾一起发浑。地光反向漂。
                HapiLight(
                    Color(0x08C9A46A), x = 0.14f, y = 0.92f, radius = 0.55f,
                    scaleX = 1.1f, scaleY = 0.5f,
                    motion = HapiLightMotion.Line(
                        0.1f, 0.9f, 0.3f, 0.95f, 85f,
                        pingPong = true, fadeEnds = false,
                    ),
                    scaleAmp = 0.04f, scalePeriodSeconds = 44f,
                    colorAlt = Color(0xFFDDBE7E), colorPeriodSeconds = 60f,
                ),
                // 一条极淡的白色光带斜穿整页：慢速斜漂，给静止的列表一点视效。
                // 做成中性白——同一条带子染绿，整页就又绿了。
                HapiLight(
                    Color(0x0BE9F2EC), x = 0.5f, y = 0.55f, radius = 0.95f,
                    scaleX = 1.5f, scaleY = 0.5f,
                    motion = HapiLightMotion.Line(
                        0.9f, 0.28f, 0.1f, 0.78f, 100f,
                        pingPong = true, fadeEnds = false,
                    ),
                    angleDegrees = -18f, angleAmpDegrees = 4f, anglePeriodSeconds = 72f,
                    scaleAmp = 0.06f, scalePeriodSeconds = 66f,
                    colorAlt = Color(0xFFFFFFFF), colorPeriodSeconds = 90f,
                ),
            ),
        )
    } else {
        HapiBackdropColors(
            top = GlassLightScheme.background,
            bottom = Color(0xFFEEEBE2),
            grainAlpha = 0.030f,
            // 窗光按一天的天色走（2026-12-13 曹大人定的方向）。
            daySky = true,
            candleAlpha = 0.16f,
            lights = listOf(
                // 白天的光（2026-12-13 曹大人：白色模式怎么看不出光晕）：
                // 纯白灯打在白纸上等于没开灯——白加白没有落差。改成给纸
                // 一点色温：右上暖日光、左下淡玉、底部香槟，浓度翻倍；
                // 页底同时压深一档，光才有地方「亮」出来。
                HapiLight(
                    Color(0x5CFFF0D8), x = 0.68f, y = 0.05f, radius = 1.1f,
                    scaleX = 1.35f, scaleY = 0.55f,
                    motion = HapiLightMotion.Line(
                        0.5f, 0.02f, 0.86f, 0.08f, 100f,
                        pingPong = true, fadeEnds = false,
                    ),
                    scaleAmp = 0.04f, scalePeriodSeconds = 40f,
                    colorAlt = Color(0xFFFFFBF2), colorPeriodSeconds = 56f,
                ),
                HapiLight(
                    Color(0x40CFE7DC), x = 0.12f, y = 0.9f, radius = 0.8f,
                    scaleX = 1.05f, scaleY = 0.9f,
                    motion = HapiLightMotion.Line(
                        0.1f, 0.9f, 0.3f, 0.86f, 120f,
                        pingPong = true, fadeEnds = false,
                    ),
                    scaleAmp = 0.04f, scalePeriodSeconds = 44f,
                ),
                HapiLight(
                    Color(0x3AF7E4C4), x = 0.5f, y = 0.62f, radius = 1.2f,
                    motion = HapiLightMotion.Line(
                        0.4f, 0.55f, 0.7f, 0.7f, 120f,
                        pingPong = true, fadeEnds = false,
                    ),
                    scaleAmp = 0.06f, scalePeriodSeconds = 60f,
                ),
            ),
        )
    },
)

// ---------------------------------------------------------------- 书斋 --

private val StudyLightScheme: ColorScheme = LightColorScheme.copy(
    // V2.1：家族签名色即动作色，书斋是温润琥珀（#9E672B 在浅底与白字上均满足 ≥ 4.5:1）。
    primary = Color(0xFF9E672B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0x249E672B),
    onPrimaryContainer = Color(0xFF3A2410),
    background = Color(0xFFF4E8D4),
    onBackground = Color(0xFF3A2D20),
    surface = Color(0xFFF4E8D4),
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
    primary = Color(0xFFDFA660),
    onPrimary = Color(0xFF2A1D06),
    primaryContainer = Color(0x29DFA660),
    onPrimaryContainer = Color(0xFFF3E2C4),
    background = Color(0xFF1A130C),
    onBackground = Color(0xFFF2E8D6),
    surface = Color(0xFF1A130C),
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
    codeBackground = Color(0xD9F4E7D2),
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
    userBubble = Color(0xADEAD7B4),
    onUserBubble = Color(0xFF3A2A12),
    agentBubble = Color(0xFFFFFCF6),
    onAgentBubble = Color(0xFF3A2D20),
    agentBubbleInner = Color(0xFFF7EAD5),
    glassSurface = Color(0xADFDFBF9),
)

private val StudyDarkExtended: HapiExtendedColors = HapiDarkExtendedColors.copy(
    codeBackground = Color(0xCC211811),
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
    userBubble = Color(0x9945351F),
    onUserBubble = Color(0xFFF6E9CC),
    agentBubble = Color(0xFF261C12),
    onAgentBubble = Color(0xFFF2E8D6),
    agentBubbleInner = Color(0xFF2E2317),
    glassSurface = Color(0x6B281D17),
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
    // V2.1：晴空的动作色是清透天青。
    primary = Color(0xFF26688A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0x2426688A),
    onPrimaryContainer = Color(0xFF0B2A3B),
    background = Color(0xFFDCEBF7),
    onBackground = Color(0xFF13303F),
    surface = Color(0xFFDCEBF7),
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
    primary = Color(0xFF88C2DE),
    onPrimary = Color(0xFF06283A),
    primaryContainer = Color(0x2988C2DE),
    onPrimaryContainer = Color(0xFFD6ECF8),
    background = Color(0xFF0D1926),
    onBackground = Color(0xFFDEEBF6),
    surface = Color(0xFF0D1926),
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
    codeBackground = Color(0xD9E3F0FB),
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
    userBubble = Color(0xADC7E0F4),
    onUserBubble = Color(0xFF123449),
    agentBubble = Color(0xFFF9FDFF),
    onAgentBubble = Color(0xFF13303F),
    agentBubbleInner = Color(0xFFE9F4FD),
    glassSurface = Color(0xADF3F7FA),
)

private val SkyDarkExtended: HapiExtendedColors = HapiDarkExtendedColors.copy(
    codeBackground = Color(0xCC14222F),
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
    userBubble = Color(0x991F3A50),
    onUserBubble = Color(0xFFDDEBF8),
    agentBubble = Color(0xFF172734),
    onAgentBubble = Color(0xFFDEEBF6),
    agentBubbleInner = Color(0xFF1D2F3E),
    glassSurface = Color(0x6B11212F),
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
    // V2.1：曜夜的动作色是黑金。
    primary = Color(0xFFD4B26A),
    onPrimary = Color(0xFF241A05),
    primaryContainer = Color(0x29D4B26A),
    onPrimaryContainer = Color(0xFFF3E2C4),
    background = Color(0xFF060608),
    onBackground = Color(0xFFECE6D9),
    surface = Color(0xFF060608),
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
    codeBackground = Color(0xCC0A0A0B),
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
    userBubble = Color(0x992C2415),
    onUserBubble = Color(0xFFF3E5C4),
    agentBubble = Color(0xFF08080A),
    onAgentBubble = Color(0xFFECE6D9),
    agentBubbleInner = Color(0xFF121214),
    signature = Color(0xFFC9A96E),
    glassSurface = Color(0x6B121110),
)

private val ObsidianLightScheme: ColorScheme = LightColorScheme.copy(
    // 2026-11-28：曜夜补浅色。黑金家族的白天是象牙纸 + 墨字，不是书斋的
    // 暖棕纸；色温更中性、对比更硬，才像同一块曜石翻了个面。
    // V2.1：浅色动作色用暗金，前景对比压住 4.5:1。
    primary = Color(0xFF8A6B2E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0x248A6B2E),
    onPrimaryContainer = Color(0xFF33270C),
    background = Color(0xFFF2F0EA),
    onBackground = Color(0xFF1A1813),
    surface = Color(0xFFF2F0EA),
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
    codeBackground = Color(0xD9F2EEE3),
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
    userBubble = Color(0xADE9DFC7),
    onUserBubble = Color(0xFF332B18),
    agentBubble = Color(0xFFFFFFFF),
    onAgentBubble = Color(0xFF1A1813),
    agentBubbleInner = Color(0xFFF7F4EC),
    signature = Color(0xFF8C6F32),
    glassSurface = Color(0xADFCFBF8),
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
