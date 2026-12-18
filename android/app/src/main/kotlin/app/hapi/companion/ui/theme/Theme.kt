package app.hapi.companion.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * HAPI 安卓端唯一的配色（2026-11-04 合并「经典 / 升级」两套主题）。
 *
 * 规范见仓库根目录 `android/DESIGN.md`。三条硬规则：
 *
 * 1. **一个角色只有一个值。** 选中、错误、运行中、绿，各自只有一个来源；
 *    业务代码不再直接引用颜色常量，一律从 [MaterialTheme.hapiSemantic] 取。
 * 2. **强调色只出现在交互上。** 纸张主色 `#2F7A44`、琉璃浅色 `#1E6B53` /
 *    深色 `#7CC7A4`，只给发送键、选中、开关、链接、进度；页面底、卡片、正文一律中性。
 * 3. **一屏最多一个实心主色元素。**
 *
 * 微信绿 `#07C160` 已删除：它在白底上只有 2.38:1，连非文字控件的 3:1 都不到。
 * 用户气泡的 `#95EC69` 保留——那是「我说的话」的标识，不是控件色。
 */
internal val LightColorScheme = lightColorScheme(
    primary = Color(0xFF2F7A44),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD7F0C4),
    onPrimaryContainer = Color(0xFF14310A),
    secondary = Color(0xFF4F4F4F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE7E7E7),
    onSecondaryContainer = Color(0xFF191919),
    tertiary = Color(0xFFB45309),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFF3E0),
    onTertiaryContainer = Color(0xFF5A3A00),
    background = Color(0xFFEDEDED),
    onBackground = Color(0xFF191919),
    surface = Color(0xFFEDEDED),
    onSurface = Color(0xFF191919),
    surfaceVariant = Color(0xFFE9E9E9),
    onSurfaceVariant = Color(0xFF4F4F4F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF2F2F2),
    surfaceContainerHigh = Color(0xFFECECEC),
    surfaceContainerHighest = Color(0xFFE7E7E7),
    // surfaceBright / surfaceDim 不设就会掉回 Material 基线（带紫的中性灰）。
    // 2026-11-22 上游 a7fe2cda 的配套审计：浅色亮面取纯白、暗面比页底深一档。
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFDCDCDC),
    outline = Color(0xFFC8C8CD),
    outlineVariant = Color(0xFFE5E5E5),
    error = Color(0xFFC62828),
    onError = Color(0xFFFFFFFF),
    // 浅色下的错误容器原来太淡（#FDE7E7 在实机上近乎白色），离线横幅读不出「红」。
    // 加深一档，保持文字对比 ≥ 10:1（2026-11-05）。
    errorContainer = Color(0xFFF7D6D6),
    onErrorContainer = Color(0xFF5C1010),
    inverseSurface = Color(0xFF2F2F2F),
    inverseOnSurface = Color(0xFFF4F4F4),
    inversePrimary = Color(0xFF9FE870),
    scrim = Color(0xFF000000),
)

internal val DarkColorScheme = darkColorScheme(
    // 深色 = 冷石墨（2026-11-05 三版对比后定）。底偏冷蓝、卡片比底亮两档、
    // 细线跟底色走。纯中性灰在暗底上会发闷，冷调才分得出层次。
    primary = Color(0xFF46B87A),
    onPrimary = Color(0xFF06210F),
    primaryContainer = Color(0xFF1F3D2C),
    onPrimaryContainer = Color(0xFFCDEBD9),
    secondary = Color(0xFFA7B0B8),
    onSecondary = Color(0xFF14181B),
    secondaryContainer = Color(0xFF1E2327),
    onSecondaryContainer = Color(0xFFE9ECEE),
    tertiary = Color(0xFFE0A85C),
    onTertiary = Color(0xFF3A2400),
    tertiaryContainer = Color(0xFF3A2A10),
    onTertiaryContainer = Color(0xFFFFDFB0),
    background = Color(0xFF0F1214),
    onBackground = Color(0xFFE9ECEE),
    surface = Color(0xFF0F1214),
    onSurface = Color(0xFFE9ECEE),
    surfaceVariant = Color(0xFF1E2327),
    onSurfaceVariant = Color(0xFF9BA4AC),
    surfaceContainerLowest = Color(0xFF090B0C),
    surfaceContainerLow = Color(0xFF16191C),
    surfaceContainer = Color(0xFF1A1E21),
    surfaceContainerHigh = Color(0xFF1E2327),
    surfaceContainerHighest = Color(0xFF242A2F),
    // 深色的亮面比最高一档容器再亮一点，暗面压到页底之下；同样为了
    // 避开 Material 基线的紫灰（2026-11-22）。
    surfaceBright = Color(0xFF2E363D),
    surfaceDim = Color(0xFF0A0C0D),
    outline = Color(0xFF3A4249),
    outlineVariant = Color(0xFF252B31),
    error = Color(0xFFFF8A8A),
    onError = Color(0xFF4A0000),
    errorContainer = Color(0xFF8C1D1D),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFECECEC),
    inverseOnSurface = Color(0xFF2F2F2F),
    inversePrimary = Color(0xFF2F7A44),
    scrim = Color(0xFF000000),
)

/** 语义状态色的唯一来源。见 `DESIGN.md` §2.4。 */
@Immutable
data class HapiSemantic(
    /** 成功 / 就绪。 */
    val success: Color,
    /** 运行中：转圈、状态点。与主色同值，不再用蓝色。 */
    val running: Color,
    /** 等你处理：唯一允许的暖色。 */
    val attention: Color,
    /** 暖色上的文字。 */
    val onAttention: Color,
    /** 失败：唯一的红。 */
    val danger: Color,
    /** 空闲 / 离线。 */
    val idle: Color,
)

internal val LightSemantic = HapiSemantic(
    success = Color(0xFF2F7A44),
    running = Color(0xFF2F7A44),
    attention = Color(0xFFB45309),
    onAttention = Color(0xFFFFFFFF),
    danger = Color(0xFFC62828),
    idle = Color(0xFF8F8F8F),
)

internal val DarkSemantic = HapiSemantic(
    success = Color(0xFF46B87A),
    running = Color(0xFF46B87A),
    attention = Color(0xFFE0A85C),
    onAttention = Color(0xFF3A2400),
    danger = Color(0xFFFF8A8A),
    idle = Color(0xFF6F7780),
)

/**
 * 琉璃的语义色：绿只留给成功/执行，红只留给失败，暖色只留给「等你处理」。
 * 玉绿是这套家族的主色，语义绿从同一色相里提亮或压深，不再单起一支荧光绿；
 * 运行中的转圈继续用绿，和纸张家族一致。
 */
internal val GlassLightSemantic = HapiSemantic(
    success = Color(0xFF2F7D5A),
    running = Color(0xFF2F7D5A),
    attention = Color(0xFF8A5B1F),
    onAttention = Color(0xFFFFFFFF),
    danger = Color(0xFFB23A3A),
    idle = Color(0xFF7C8781),
)

internal val GlassDarkSemantic = HapiSemantic(
    success = Color(0xFF6FC3A0),
    running = Color(0xFF6FC3A0),
    attention = Color(0xFFD6B07A),
    onAttention = Color(0xFF2A1D06),
    danger = Color(0xFFE08A8A),
    idle = Color(0xFF7A867F),
)

val LocalHapiSemantic = staticCompositionLocalOf { LightSemantic }

/** 当前配色家族；主题专属材质只在这里读取，业务页面不感知主题名。 */
val LocalHapiPalette = staticCompositionLocalOf { HapiPalette.GRAPHITE }

/** `MaterialTheme.hapiSemantic.danger` 这样取。 */
val MaterialTheme.hapiSemantic: HapiSemantic
    @Composable
    @ReadOnlyComposable
    get() = LocalHapiSemantic.current

/**
 * Material3 theme for the HAPI companion app.
 *
 * [palette] 选屋子，[darkTheme] 选开灯/关灯（2026-11-11）。同时提供
 * [LocalHapiExtendedColors]（markdown/code/diff）和 [LocalHapiRadii]（圆角）。
 * 背景（渐变 + 灯位）由 [hapiThemeTokens] 一并给出，页面自己保持透明。
 */
@Composable
fun HapiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    palette: HapiPalette = HapiPalette.GRAPHITE,
    /** 背景流动开关；关掉只剩呼吸，再关系统动画就完全静止。 */
    ambientMotion: Boolean = true,
    /** V2.1：夜间星光与烛光的出现规则。 */
    nightGlow: app.hapi.companion.feature.settings.NightGlowMode =
        app.hapi.companion.feature.settings.NightGlowMode.NIGHT_DARK,
    /** V3：夜空五通道独立开关。 */
    skyLayers: SkyLayerPrefs = SkyLayerPrefs(),
    /** V3：天光时刻覆盖（0–24），null = 跟随系统时钟。 */
    dayHourOverride: Float? = null,
    content: @Composable () -> Unit,
) {
    val dark = darkTheme
    val tokens = remember(palette, dark) { hapiThemeTokens(palette, dark) }
    val colorScheme = tokens.scheme
    val extendedColors = tokens.extended
    val semantic = tokens.semantic
    val backdrop = tokens.backdrop
    val radii = tokens.radii
    val spacing = HapiSpacing.Default
    // 根层和转场遮罩共用一份时钟：遮罩画的是同一帧背景，淡出时不会闪色。
    val systemAnimationsEnabled = rememberSystemAnimationsEnabled().value
    val ambientClock = rememberAmbientClock(systemAnimationsEnabled)
    val scrollParallax = remember { HapiScrollParallaxHolder() }
    // 一天的时刻与主光源（2026-12-13）：背景和玻璃沿口共用一份，
    // 调试滑块一拖，光斑位置、色温、沿口方向同一帧一起变。
    // 调试滑块必须从这里显式传进来：provider 在下面几行，函数里再读
    // LocalDayHourOverride 只能读到默认的 null，滑块就永远不生效（2026-12-13 真机查）。
    val dayHours = rememberDayHours(dayHourOverride)
    val light = remember(dayHours.value) { hapiLightAt(dayHours.value) }

    CompositionLocalProvider(
        LocalHapiExtendedColors provides extendedColors,
        LocalHapiSemantic provides semantic,
        LocalHapiPalette provides palette,
        LocalHapiRadii provides radii,
        LocalHapiSpacing provides spacing,
        LocalHapiBackdrop provides backdrop,
        LocalHapiAmbientClock provides ambientClock,
        LocalSystemAnimationsEnabled provides systemAnimationsEnabled,
        LocalAmbientMotion provides ambientMotion,
        LocalNightGlow provides nightGlow,
        LocalHapiSkyLayers provides skyLayers,
        LocalHapiScrollParallax provides scrollParallax,
        LocalDayHourOverride provides dayHourOverride,
        LocalDayHours provides dayHours,
        LocalHapiLight provides light,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = HapiTypography.Typography,
            // M3 组件（对话框、菜单、输入框）的默认圆角也跟着圆角档位走。
            shapes = Shapes(
                extraSmall = RoundedCornerShape(radii.small),
                small = RoundedCornerShape(radii.block),
                medium = RoundedCornerShape(radii.card),
                large = RoundedCornerShape(radii.sheet),
                extraLarge = RoundedCornerShape(radii.sheet),
            ),
        ) {
            // 页面自己不再铺底（Scaffold 透明），也就没有 Surface 帮忙设置
            // `LocalContentColor`；Compose 的默认值是黑色，深色主题下会全黑。
            CompositionLocalProvider(
                LocalContentColor provides colorScheme.onBackground,
                // V2.1：长列表禁用 Overscroll 拉伸形变，避免 AGSL 折射坐标错位。
                androidx.compose.foundation.LocalOverscrollFactory provides null,
            ) {
                // V2.1 冷启动：根部天光第一帧 400ms 渐显，接住系统 Splash 的窗口底色。
                val backdropAlpha = remember { androidx.compose.animation.core.Animatable(0f) }
                LaunchedEffect(Unit) {
                    if (systemAnimationsEnabled) {
                        backdropAlpha.animateTo(
                            targetValue = 1f,
                            animationSpec = androidx.compose.animation.core.tween(400),
                        )
                    } else {
                        backdropAlpha.snapTo(1f)
                    }
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(colorScheme.background),
                ) {
                    HapiBackdrop(
                        Modifier
                            .matchParentSize()
                            .graphicsLayer { alpha = backdropAlpha.value },
                    )
                    content()
                }
            }
        }
    }
}

/** 圆角档位（单一套）。 */
@Immutable
data class HapiRadii(
    val small: androidx.compose.ui.unit.Dp,
    val block: androidx.compose.ui.unit.Dp,
    /** 浮层内部嵌套的内胆卡片（2026-12-13 V2.1）。 */
    val innerCard: androidx.compose.ui.unit.Dp,
    val card: androidx.compose.ui.unit.Dp,
    val bubble: androidx.compose.ui.unit.Dp,
    val bubbleTail: androidx.compose.ui.unit.Dp,
    val field: androidx.compose.ui.unit.Dp,
    val sheet: androidx.compose.ui.unit.Dp,
) {
    companion object {
        val Default = HapiRadii(
            small = 12.dp,
            block = 14.dp,
            innerCard = 18.dp,
            card = 24.dp,
            bubble = 18.dp,
            bubbleTail = 6.dp,
            field = 22.dp,
            sheet = 30.dp,
        )

        /** 琉璃：V2.1 起与纸张家族同档，全站一套圆角。 */
        val Glass = HapiRadii(
            small = 12.dp,
            block = 14.dp,
            innerCard = 18.dp,
            card = 24.dp,
            bubble = 18.dp,
            bubbleTail = 6.dp,
            field = 22.dp,
            sheet = 30.dp,
        )
    }
}

val LocalHapiRadii = staticCompositionLocalOf { HapiRadii.Default }

/** `MaterialTheme.radii.sheet` 这样取。 */
val MaterialTheme.radii: HapiRadii
    @Composable
    @ReadOnlyComposable
    get() = LocalHapiRadii.current

/**
 * 间距档位（2026-11-29）：4dp 网格，6/10 保留为半档。
 * 存量 feature 代码里 83% 的 dp 落在这一组值上，新增与改动的间距一律从这里取；
 * 尺寸（宽高、图标、描边）不属于间距，仍可写字面量。
 */
@Immutable
data class HapiSpacing(
    val xxs: androidx.compose.ui.unit.Dp = 2.dp,
    val xs: androidx.compose.ui.unit.Dp = 4.dp,
    val sm: androidx.compose.ui.unit.Dp = 6.dp,
    val md: androidx.compose.ui.unit.Dp = 8.dp,
    val lg: androidx.compose.ui.unit.Dp = 10.dp,
    val xl: androidx.compose.ui.unit.Dp = 12.dp,
    val xxl: androidx.compose.ui.unit.Dp = 16.dp,
    val xxxl: androidx.compose.ui.unit.Dp = 20.dp,
    val section: androidx.compose.ui.unit.Dp = 24.dp,
    val huge: androidx.compose.ui.unit.Dp = 32.dp,
    val hero: androidx.compose.ui.unit.Dp = 48.dp,
) {
    companion object {
        val Default = HapiSpacing()
    }
}

val LocalHapiSpacing = staticCompositionLocalOf { HapiSpacing.Default }

/** `MaterialTheme.spacing.xxl` 这样取。 */
val MaterialTheme.spacing: HapiSpacing
    @Composable
    @ReadOnlyComposable
    get() = LocalHapiSpacing.current
