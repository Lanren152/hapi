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
    // 琉璃的签名色是墨玉绿：开关、选中、发送都落在这一支上（深色版提纯亮丽度）。
    HapiPalette.GRAPHITE -> if (dark) Color(0xFF82D6AE) else Color(0xFF1E6B53)
    HapiPalette.STUDY -> if (dark) Color(0xFFD8A466) else Color(0xFF96622B)
    HapiPalette.SKY -> if (dark) Color(0xFF84C4E2) else Color(0xFF25688C)
    // V4.5 素笺（存储键 obsidian）：极简中性净色配克制冷蓝紫主色。
    HapiPalette.OBSIDIAN -> if (dark) Color(0xFF9AB0FF) else Color(0xFF4A62B8)
}

/** 设置页色块用：家族底色。和 scheme.background 保持一致，别单独跑偏。 */
fun HapiPalette.previewBackground(dark: Boolean): Color = when (this) {
    HapiPalette.GRAPHITE -> if (dark) Color(0xFF0A1211) else Color(0xFFF8F7F4)
    HapiPalette.STUDY -> if (dark) Color(0xFF19140F) else Color(0xFFF5EDE0)
    HapiPalette.SKY -> if (dark) Color(0xFF0F1A24) else Color(0xFFEBF3FA)
    HapiPalette.OBSIDIAN -> if (dark) Color(0xFF131314) else Color(0xFFF8F9FA)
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
    // 夜里是清亮深墨玉（2026-12-15 提纯去闷）：底 #0A1211 去黄绿浑浊度、更沉净，
    // 卡面升到 #14201E 拉开明度层级，主色 #82D6AE 提纯亮丽度，让星野与光斑更通透。
    primary = Color(0xFF82D6AE),
    onPrimary = Color(0xFF062018),
    primaryContainer = Color(0xFF163D31),
    onPrimaryContainer = Color(0xFFD0F0E0),
    secondary = Color(0xFFA7B5B0),
    onSecondary = Color(0xFF0A1211),
    secondaryContainer = Color(0xFF1C2826),
    onSecondaryContainer = Color(0xFFE4ECE9),
    tertiary = Color(0xFFE0BA80),
    onTertiary = Color(0xFF2A1D06),
    tertiaryContainer = Color(0xFF342916),
    onTertiaryContainer = Color(0xFFF5E4C6),
    background = Color(0xFF0A1211),
    onBackground = Color(0xFFECF1EF),
    surface = Color(0xFF0A1211),
    onSurface = Color(0xFFECF1EF),
    surfaceVariant = Color(0xFF111B19),
    onSurfaceVariant = Color(0xFFA6B2AE),
    surfaceContainerLowest = Color(0xFF080E0D),
    surfaceContainerLow = Color(0xFF14201E),
    surfaceContainer = Color(0xFF182523),
    surfaceContainerHigh = Color(0xFF1D2C29),
    surfaceContainerHighest = Color(0xFF233430),
    surfaceBright = Color(0xFF2B3D38),
    surfaceDim = Color(0xFF080E0D),
    outline = Color(0xFF3B4945),
    outlineVariant = Color(0xFF25322F),
    error = Color(0xFFE48E8E),
    onError = Color(0xFF3A0A0A),
    errorContainer = Color(0xFF471519),
    onErrorContainer = Color(0xFFFFDADA),
    inverseSurface = Color(0xFFECF1EF),
    inverseOnSurface = Color(0xFF111B19),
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
            bottom = Color(0xFF080F0E),
            // 2026-12-15：颗粒降到 0.8%，暗部背景更细腻干净，衬托星野与星云。
            grainAlpha = 0.008f,
            daySky = true,
            daySkyMix = 0.28f,
            daySkyBandMix = 0.25f,
            daySkyAlphaLift = 0f,
            // 2026-12-15：星野与北斗七星透明度抬升到 0.78，随 24 小时旋转的星云设为 0.14。
            starAlpha = 0.78f,
            nebulaAlpha = 0.14f,
            candleAlpha = 0.20f,
            lights = listOf(
                // 顶部月光白提纯（0x26→0x32）：干净清亮，正午月光感更通透。
                HapiLight(
                    Color(0x32E4F2EE), x = 0.5f, y = 0.0f, radius = 0.58f,
                    scaleX = 1.35f, scaleY = 0.55f,
                    motion = HapiLightMotion.Line(
                        0.22f, 0.02f, 0.78f, 0.0f, 60f,
                        pingPong = true, fadeEnds = false,
                    ),
                    angleDegrees = -6f, angleAmpDegrees = 3f, anglePeriodSeconds = 64f,
                    scaleAmp = 0.05f, scalePeriodSeconds = 38f,
                    colorAlt = Color(0xFFF6FCFA), colorPeriodSeconds = 56f,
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
    // V4.5：书斋精修暖纸与温润琥珀（#96622B 在浅底与白字上均满足 >= 4.5:1），阅读更舒缓。
    primary = Color(0xFF96622B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0x2496622B),
    onPrimaryContainer = Color(0xFF3A2410),
    background = Color(0xFFF5EDE0),
    onBackground = Color(0xFF352A1E),
    surface = Color(0xFFF5EDE0),
    onSurface = Color(0xFF352A1E),
    surfaceVariant = Color(0xFFEEE4D3),
    onSurfaceVariant = Color(0xFF645544),
    surfaceContainerLowest = Color(0xFFFFFDF8),
    surfaceContainerLow = Color(0xFFFCF7EE),
    surfaceContainer = Color(0xFFF8F1E4),
    surfaceContainerHigh = Color(0xFFF2E8D8),
    surfaceContainerHighest = Color(0xFFEBE0CC),
    surfaceBright = Color(0xFFFFFDF8),
    surfaceDim = Color(0xFFE7D8BF),
    outline = Color(0xFFD0C0A8),
    outlineVariant = Color(0xFFE5D9C7),
    secondary = Color(0xFF665544),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEEE1CC),
    onSecondaryContainer = Color(0xFF352818),
    inverseSurface = Color(0xFF382E22),
    inverseOnSurface = Color(0xFFFCF4E6),
)

private val StudyDarkScheme: ColorScheme = DarkColorScheme.copy(
    primary = Color(0xFFD8A466),
    onPrimary = Color(0xFF281C08),
    primaryContainer = Color(0x29D8A466),
    onPrimaryContainer = Color(0xFFF3E2C4),
    background = Color(0xFF19140F),
    onBackground = Color(0xFFEFE6D8),
    surface = Color(0xFF19140F),
    onSurface = Color(0xFFEFE6D8),
    surfaceVariant = Color(0xFF2B2218),
    onSurfaceVariant = Color(0xFFBCB09C),
    surfaceContainerLowest = Color(0xFF120E0A),
    surfaceContainerLow = Color(0xFF241C15),
    surfaceContainer = Color(0xFF292018),
    surfaceContainerHigh = Color(0xFF30261C),
    surfaceContainerHighest = Color(0xFF382D22),
    surfaceBright = Color(0xFF382D22),
    surfaceDim = Color(0xFF120E0A),
    outline = Color(0xFF544636),
    outlineVariant = Color(0xFF392F23),
    secondary = Color(0xFFBCB09C),
    onSecondary = Color(0xFF1E1812),
    secondaryContainer = Color(0xFF2B2218),
    onSecondaryContainer = Color(0xFFEFE6D8),
    inverseSurface = Color(0xFFEFE6D8),
    inverseOnSurface = Color(0xFF382E22),
)

private val StudyLightExtended: HapiExtendedColors = HapiLightExtendedColors.copy(
    codeBackground = Color(0xD9F2E7D5),
    codeHeaderBackground = Color(0xFFEBDCC4),
    codeHeaderForeground = Color(0xFF685642),
    codeBorder = Color(0xFFE0CCA9),
    lineNumber = Color(0xFFA38D70),
    textDisabled = Color(0xFFC5B49A),
    inlineCodeBackground = Color(0xFFEEE0CA),
    inlineCodeForeground = Color(0xFF362818),
    blockquoteBackground = Color(0xFFF1E4CE),
    blockquoteBar = Color(0xFFD9C09C),
    blockquoteForeground = Color(0xFF665440),
    tableBackground = Color(0xFFFAF2E3),
    tableHeaderBackground = Color(0xFFF1E4CE),
    divider = Color(0xFFE1CEB0),
    hint = Color(0xFF685744),
    userBubble = Color(0xADEADAC0),
    onUserBubble = Color(0xFF362814),
    agentBubble = Color(0xFFFFFDF8),
    onAgentBubble = Color(0xFF352A1E),
    agentBubbleInner = Color(0xFFF7EEDB),
    glassSurface = Color(0xB5FDFBF7),
)

private val StudyDarkExtended: HapiExtendedColors = HapiDarkExtendedColors.copy(
    codeBackground = Color(0xCC201913),
    codeHeaderBackground = Color(0xFF292017),
    codeHeaderForeground = Color(0xFFBCB09C),
    codeBorder = Color(0xFF392F23),
    lineNumber = Color(0xFF93826B),
    textDisabled = Color(0xFF736552),
    inlineCodeBackground = Color(0xFF292017),
    inlineCodeForeground = Color(0xFFEFE6D8),
    blockquoteBackground = Color(0xFF231B14),
    blockquoteBar = Color(0xFF544636),
    blockquoteForeground = Color(0xFFBCB09C),
    tableBackground = Color(0xFF201913),
    tableHeaderBackground = Color(0xFF292017),
    divider = Color(0xFF392F23),
    hint = Color(0xFFA89984),
    userBubble = Color(0x99423320),
    onUserBubble = Color(0xFFF4E8CE),
    agentBubble = Color(0xFF241C15),
    onAgentBubble = Color(0xFFEFE6D8),
    agentBubbleInner = Color(0xFF2B2218),
    glassSurface = Color(0x6B261E17),
)

private fun studyTokens(dark: Boolean): HapiThemeTokens = HapiThemeTokens(
    dark = dark,
    scheme = if (dark) StudyDarkScheme else StudyLightScheme,
    extended = if (dark) StudyDarkExtended else StudyLightExtended,
    semantic = if (dark) DarkSemantic else LightSemantic,
    backdrop = if (dark) {
        HapiBackdropColors(
            top = StudyDarkScheme.background,
            bottom = Color(0xFF130F0B),
            grainAlpha = 0.025f,
            lights = listOf(
                // 夜里只有台灯：柔和暖晕不刺眼。
                HapiLight(
                    Color(0x28F0B264), x = 0.18f, y = 0.86f, radius = 0.55f,
                    scaleAmp = 0.03f, scalePeriodSeconds = 30f,
                    colorAlt = Color(0xFFE8C078), colorPeriodSeconds = 56f,
                ),
                HapiLight(
                    Color(0x0CE8D3B0), x = 0.9f, y = 0.1f, radius = 0.8f,
                    scaleAmp = 0.03f, scalePeriodSeconds = 40f,
                ),
                HapiLight(
                    Color(0x08E0A85C), x = 0.5f, y = 0.7f, radius = 1.4f,
                    scaleAmp = 0.08f, scalePeriodSeconds = 60f,
                ),
            ),
        )
    } else {
        HapiBackdropColors(
            top = StudyLightScheme.background,
            bottom = Color(0xFFEFE0C6),
            grainAlpha = 0.022f,
            lights = listOf(
                // 书房是唯一有"太阳"的一套：左中 → 上 → 右中，110 秒一轮。
                HapiLight(
                    Color(0x28F3B878), x = 0.5f, y = 0.5f, radius = 0.95f,
                    scaleX = 1.12f, scaleY = 0.90f,
                    motion = HapiLightMotion.Arc(0.5f, 0.53f, 0.46f, 0.46f, 110f),
                    angleDegrees = -8f, angleAmpDegrees = 4f, anglePeriodSeconds = 62f,
                    scaleAmp = 0.06f, scalePeriodSeconds = 34f,
                    colorAlt = Color(0xFFF2A45E), colorPeriodSeconds = 52f,
                ),
                HapiLight(
                    Color(0x10E2A06A), x = 0.9f, y = 0.95f, radius = 0.8f,
                    scaleAmp = 0.04f, scalePeriodSeconds = 42f,
                ),
                HapiLight(
                    Color(0x0AE9B06A), x = 0.5f, y = 0.6f, radius = 1.55f,
                    scaleAmp = 0.08f, scalePeriodSeconds = 60f,
                ),
            ),
        )
    },
)

// ---------------------------------------------------------------- 晴空 --

private val SkyLightScheme: ColorScheme = LightColorScheme.copy(
    // V4.5：晴空精修轻盈雾蓝（#EBF3FA）与清透天青主色。
    primary = Color(0xFF25688C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0x2425688C),
    onPrimaryContainer = Color(0xFF0B2A3B),
    background = Color(0xFFEBF3FA),
    onBackground = Color(0xFF132D3D),
    surface = Color(0xFFEBF3FA),
    onSurface = Color(0xFF132D3D),
    surfaceVariant = Color(0xFFE2EEF8),
    onSurfaceVariant = Color(0xFF4B6273),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FBFE),
    surfaceContainer = Color(0xFFF0F6FC),
    surfaceContainerHigh = Color(0xFFE5EFF8),
    surfaceContainerHighest = Color(0xFFDCE9F5),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFD3E4F3),
    outline = Color(0xFFB4CCE0),
    outlineVariant = Color(0xFFD2E2F0),
    secondary = Color(0xFF4C6577),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCEBF8),
    onSecondaryContainer = Color(0xFF123041),
    inverseSurface = Color(0xFF1F303D),
    inverseOnSurface = Color(0xFFF3F8FD),
)

private val SkyDarkScheme: ColorScheme = DarkColorScheme.copy(
    primary = Color(0xFF84C4E2),
    onPrimary = Color(0xFF062738),
    primaryContainer = Color(0x2984C4E2),
    onPrimaryContainer = Color(0xFFD6ECF8),
    background = Color(0xFF0F1A24),
    onBackground = Color(0xFFE0ECF6),
    surface = Color(0xFF0F1A24),
    onSurface = Color(0xFFE0ECF6),
    surfaceVariant = Color(0xFF1D2E3E),
    onSurfaceVariant = Color(0xFF9CB0C1),
    surfaceContainerLowest = Color(0xFF0A1219),
    surfaceContainerLow = Color(0xFF182633),
    surfaceContainer = Color(0xFF1C2C3B),
    surfaceContainerHigh = Color(0xFF213344),
    surfaceContainerHighest = Color(0xFF273C50),
    surfaceBright = Color(0xFF273C50),
    surfaceDim = Color(0xFF0A1219),
    outline = Color(0xFF364F67),
    outlineVariant = Color(0xFF263B4D),
    secondary = Color(0xFFA6BAC9),
    onSecondary = Color(0xFF0D1720),
    secondaryContainer = Color(0xFF1D2E3E),
    onSecondaryContainer = Color(0xFFE0ECF6),
    inverseSurface = Color(0xFFE0ECF6),
    inverseOnSurface = Color(0xFF123041),
)

private val SkyLightExtended: HapiExtendedColors = HapiLightExtendedColors.copy(
    codeBackground = Color(0xD9E6F1FB),
    codeHeaderBackground = Color(0xFFDCEBF8),
    codeHeaderForeground = Color(0xFF476073),
    codeBorder = Color(0xFFC4DAEC),
    lineNumber = Color(0xFF849DB2),
    textDisabled = Color(0xFFB3C8D9),
    inlineCodeBackground = Color(0xFFE1EFFB),
    inlineCodeForeground = Color(0xFF123041),
    blockquoteBackground = Color(0xFFE8F2FC),
    blockquoteBar = Color(0xFFC1D8EA),
    blockquoteForeground = Color(0xFF4B6476),
    tableBackground = Color(0xFFF2F8FD),
    tableHeaderBackground = Color(0xFFE4F0FA),
    divider = Color(0xFFC6DCEE),
    hint = Color(0xFF486174),
    userBubble = Color(0xADCDE3F6),
    onUserBubble = Color(0xFF123247),
    agentBubble = Color(0xFFFAFDFF),
    onAgentBubble = Color(0xFF132D3D),
    agentBubbleInner = Color(0xFFEDF5FC),
    glassSurface = Color(0xB5F6FAFE),
)

private val SkyDarkExtended: HapiExtendedColors = HapiDarkExtendedColors.copy(
    codeBackground = Color(0xCC152330),
    codeHeaderBackground = Color(0xFF1B2D3D),
    codeHeaderForeground = Color(0xFF9CB0C1),
    codeBorder = Color(0xFF263B4D),
    lineNumber = Color(0xFF748CA1),
    textDisabled = Color(0xFF5C7387),
    inlineCodeBackground = Color(0xFF1B2D3D),
    inlineCodeForeground = Color(0xFFE0ECF6),
    blockquoteBackground = Color(0xFF182633),
    blockquoteBar = Color(0xFF364F67),
    blockquoteForeground = Color(0xFFA6BAC9),
    tableBackground = Color(0xFF152330),
    tableHeaderBackground = Color(0xFF1B2D3D),
    divider = Color(0xFF263B4D),
    hint = Color(0xFF8FA4B5),
    userBubble = Color(0x991F3A50),
    onUserBubble = Color(0xFFDDEBF8),
    agentBubble = Color(0xFF182633),
    onAgentBubble = Color(0xFFE0ECF6),
    agentBubbleInner = Color(0xFF1D2F3E),
    glassSurface = Color(0x6B142433),
)

private fun skyTokens(dark: Boolean): HapiThemeTokens = HapiThemeTokens(
    dark = dark,
    scheme = if (dark) SkyDarkScheme else SkyLightScheme,
    extended = if (dark) SkyDarkExtended else SkyLightExtended,
    semantic = if (dark) DarkSemantic else LightSemantic,
    backdrop = if (dark) {
        HapiBackdropColors(
            top = SkyDarkScheme.background,
            bottom = Color(0xFF0B141D),
            grainAlpha = 0.015f,
            lights = listOf(
                // 晴空没有太阳，只有轻云：顶部雾蓝天光带水平往返，地面冷光做轻倒影。
                HapiLight(
                    Color(0x207FB6CF), x = 0.5f, y = -0.05f, radius = 1.0f, scaleY = 0.6f,
                    motion = HapiLightMotion.Line(
                        0.32f, -0.05f, 0.68f, -0.05f, 120f,
                        pingPong = true, fadeEnds = false,
                    ),
                    angleAmpDegrees = 2f, anglePeriodSeconds = 70f,
                    scaleAmp = 0.06f, scalePeriodSeconds = 44f,
                    colorAlt = Color(0xFF9FD0E8), colorPeriodSeconds = 58f,
                ),
                HapiLight(
                    Color(0x182E6F8E), x = 0.68f, y = 0.92f, radius = 0.75f,
                    motion = HapiLightMotion.Line(
                        0.68f, 0.92f, 0.32f, 0.92f, 120f,
                        pingPong = true, fadeEnds = false,
                    ),
                    scaleAmp = 0.04f, scalePeriodSeconds = 40f,
                ),
                HapiLight(
                    Color(0x087FB6CF), x = 0.5f, y = 0.5f, radius = 1.5f,
                    scaleAmp = 0.08f, scalePeriodSeconds = 60f,
                ),
            ),
        )
    } else {
        HapiBackdropColors(
            top = SkyLightScheme.background,
            bottom = Color(0xFFDCEBFA),
            grainAlpha = 0.015f,
            lights = listOf(
                // 雾蓝云影横移，干净无杂色。
                HapiLight(
                    Color(0x38FFFAF0), x = 0.5f, y = -0.02f, radius = 1.15f, scaleY = 0.45f,
                    motion = HapiLightMotion.Line(
                        0.30f, -0.02f, 0.70f, -0.02f, 100f,
                        pingPong = true, fadeEnds = false,
                    ),
                    angleAmpDegrees = 2f, anglePeriodSeconds = 70f,
                    scaleAmp = 0.06f, scalePeriodSeconds = 40f,
                    colorAlt = Color(0xFFCFE9FF), colorPeriodSeconds = 58f,
                ),
                HapiLight(
                    Color(0x106FA8CE), x = 0.7f, y = 0.88f, radius = 0.85f,
                    motion = HapiLightMotion.Line(
                        0.70f, 0.88f, 0.30f, 0.88f, 100f,
                        pingPong = true, fadeEnds = false,
                    ),
                    scaleAmp = 0.04f, scalePeriodSeconds = 42f,
                ),
                HapiLight(
                    Color(0x0AFFFFFF), x = 0.5f, y = 0.5f, radius = 1.6f,
                    scaleAmp = 0.08f, scalePeriodSeconds = 60f,
                ),
            ),
        )
    },
)

// ---------------------------------------------------------------- 素笺（原 obsidian 存储键兼容） --

private val ObsidianScheme: ColorScheme = DarkColorScheme.copy(
    // V4.5 素笺深色：Gemini 风格极简深碳灰（#131314 底 / #1E1F20 卡），克制冷蓝紫主色，零颗粒零光斑。
    primary = Color(0xFF9AB0FF),
    onPrimary = Color(0xFF141D3D),
    primaryContainer = Color(0x299AB0FF),
    onPrimaryContainer = Color(0xFFDCE4FF),
    background = Color(0xFF131314),
    onBackground = Color(0xFFE8EAED),
    surface = Color(0xFF131314),
    onSurface = Color(0xFFE8EAED),
    surfaceVariant = Color(0xFF1E1F20),
    onSurfaceVariant = Color(0xFF9FA5AE),
    surfaceContainerLowest = Color(0xFF0E0E10),
    surfaceContainerLow = Color(0xFF1E1F20),
    surfaceContainer = Color(0xFF232426),
    surfaceContainerHigh = Color(0xFF282A2C),
    surfaceContainerHighest = Color(0xFF2F3134),
    surfaceBright = Color(0xFF34363A),
    surfaceDim = Color(0xFF0E0E10),
    outline = Color(0xFF3D4045),
    outlineVariant = Color(0xFF2A2C30),
    secondary = Color(0xFFA4AAB5),
    onSecondary = Color(0xFF141619),
    secondaryContainer = Color(0xFF24262A),
    onSecondaryContainer = Color(0xFFE8EAED),
    inverseSurface = Color(0xFFE8EAED),
    inverseOnSurface = Color(0xFF1B1C1E),
)

private val ObsidianExtended: HapiExtendedColors = HapiDarkExtendedColors.copy(
    codeBackground = Color(0xCC191A1C),
    codeHeaderBackground = Color(0xFF222427),
    codeHeaderForeground = Color(0xFFA2A8B2),
    codeBorder = Color(0xFF2E3035),
    lineNumber = Color(0xFF6F7580),
    textDisabled = Color(0xFF5A5E66),
    inlineCodeBackground = Color(0xFF242629),
    inlineCodeForeground = Color(0xFFE8EAED),
    blockquoteBackground = Color(0xFF1B1C1E),
    blockquoteBar = Color(0xFF3D4045),
    blockquoteForeground = Color(0xFFA8AEB8),
    tableBackground = Color(0xFF191A1C),
    tableHeaderBackground = Color(0xFF222427),
    divider = Color(0xFF2A2C30),
    link = Color(0xFF9AB0FF),
    hint = Color(0xFF989EA8),
    userBubble = Color(0xB3262A36),
    onUserBubble = Color(0xFFE5EAFA),
    agentBubble = Color(0xFF1E1F20),
    onAgentBubble = Color(0xFFE8EAED),
    agentBubbleInner = Color(0xFF252729),
    signature = Color(0xFF9AB0FF),
    glassSurface = Color(0x7A1E1F22),
)

private val ObsidianLightScheme: ColorScheme = LightColorScheme.copy(
    // V4.5 素笺浅色：清冷极浅灰白（#F8F9FA 底 / #FFFFFF 纯白卡 / 细线边界），与琉璃暖白彻底拉开。
    primary = Color(0xFF4A62B8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0x244A62B8),
    onPrimaryContainer = Color(0xFF1B2752),
    background = Color(0xFFF8F9FA),
    onBackground = Color(0xFF1B1C1F),
    surface = Color(0xFFF8F9FA),
    onSurface = Color(0xFF1B1C1F),
    surfaceVariant = Color(0xFFEEF1F5),
    onSurfaceVariant = Color(0xFF535862),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF3F5F8),
    surfaceContainerHigh = Color(0xFFECEFF3),
    surfaceContainerHighest = Color(0xFFE4E8EE),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE2E6EC),
    outline = Color(0xFFCFD5DE),
    outlineVariant = Color(0xFFE1E5EC),
    secondary = Color(0xFF5A6170),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6E9F0),
    onSecondaryContainer = Color(0xFF1F2430),
    inverseSurface = Color(0xFF1F2124),
    inverseOnSurface = Color(0xFFF5F7FA),
)

private val ObsidianLightExtended: HapiExtendedColors = HapiLightExtendedColors.copy(
    codeBackground = Color(0xD9F1F3F6),
    codeHeaderBackground = Color(0xFFE8ECF2),
    codeHeaderForeground = Color(0xFF4D535E),
    codeBorder = Color(0xFFDCE1E8),
    lineNumber = Color(0xFF959CA8),
    textDisabled = Color(0xFFB8BEC8),
    inlineCodeBackground = Color(0xFFECEFF4),
    inlineCodeForeground = Color(0xFF1E2128),
    blockquoteBackground = Color(0xFFF1F3F7),
    blockquoteBar = Color(0xFFC5CCD8),
    blockquoteForeground = Color(0xFF4E5460),
    tableBackground = Color(0xFFFFFFFF),
    tableHeaderBackground = Color(0xFFF1F3F7),
    divider = Color(0xFFE1E5EC),
    link = Color(0xFF3C56B0),
    hint = Color(0xFF5A606B),
    userBubble = Color(0xD9E4E9F6),
    onUserBubble = Color(0xFF1B243D),
    agentBubble = Color(0xFFFFFFFF),
    onAgentBubble = Color(0xFF1B1C1F),
    agentBubbleInner = Color(0xFFF4F6F9),
    signature = Color(0xFF4A62B8),
    glassSurface = Color(0xC7FFFFFF),
)

private fun obsidianTokens(dark: Boolean): HapiThemeTokens = HapiThemeTokens(
    dark = dark,
    scheme = if (dark) ObsidianScheme else ObsidianLightScheme,
    extended = if (dark) ObsidianExtended else ObsidianLightExtended,
    semantic = if (dark) DarkSemantic else LightSemantic,
    backdrop = if (dark) {
        HapiBackdropColors(
            top = ObsidianScheme.background,
            bottom = ObsidianScheme.background,
            grainAlpha = 0f,
            candleAlpha = 0f,
            lights = emptyList(),
        )
    } else {
        HapiBackdropColors(
            top = ObsidianLightScheme.background,
            bottom = Color(0xFFF4F6F9),
            grainAlpha = 0f,
            candleAlpha = 0f,
            lights = emptyList(),
        )
    },
)
