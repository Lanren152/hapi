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
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * HAPI 安卓端唯一的配色（2026-11-04 合并「经典 / 升级」两套主题）。
 *
 * 规范见仓库根目录 `android/DESIGN.md`。三条硬规则：
 *
 * 1. **一个角色只有一个值。** 选中、错误、运行中、绿，各自只有一个来源；
 *    业务代码不再直接引用颜色常量，一律从 [MaterialTheme.hapiSemantic] 取。
 * 2. **强调色只出现在交互上。** 主色 `#2F7A44` 只给发送键、选中、开关、链接、进度。
 *    页面底、卡片、正文一律中性灰。
 * 3. **一屏最多一个实心主色元素。**
 *
 * 微信绿 `#07C160` 已删除：它在白底上只有 2.38:1，连非文字控件的 3:1 都不到。
 * 用户气泡的 `#95EC69` 保留——那是「我说的话」的标识，不是控件色。
 */
private val LightColorScheme = lightColorScheme(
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
    outline = Color(0xFFC8C8CD),
    outlineVariant = Color(0xFFE5E5E5),
    error = Color(0xFFC62828),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFDE7E7),
    onErrorContainer = Color(0xFF5C1010),
    inverseSurface = Color(0xFF2F2F2F),
    inverseOnSurface = Color(0xFFF4F4F4),
    inversePrimary = Color(0xFF9FE870),
    scrim = Color(0xFF000000),
)

private val DarkColorScheme = darkColorScheme(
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

private val LightSemantic = HapiSemantic(
    success = Color(0xFF2F7A44),
    running = Color(0xFF2F7A44),
    attention = Color(0xFFB45309),
    onAttention = Color(0xFFFFFFFF),
    danger = Color(0xFFC62828),
    idle = Color(0xFF8F8F8F),
)

private val DarkSemantic = HapiSemantic(
    success = Color(0xFF46B87A),
    running = Color(0xFF46B87A),
    attention = Color(0xFFE0A85C),
    onAttention = Color(0xFF3A2400),
    danger = Color(0xFFFF8A8A),
    idle = Color(0xFF6F7780),
)

val LocalHapiSemantic = staticCompositionLocalOf { LightSemantic }

/** `MaterialTheme.hapiSemantic.danger` 这样取。 */
val MaterialTheme.hapiSemantic: HapiSemantic
    @Composable
    @ReadOnlyComposable
    get() = LocalHapiSemantic.current

/**
 * Material3 theme for the HAPI companion app.
 *
 * 固定一套配色（2026-11-04 合并「经典 / 升级」）。同时提供
 * [LocalHapiExtendedColors]（markdown/code/diff）和 [LocalHapiRadii]（圆角）。
 */
@Composable
fun HapiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) HapiDarkExtendedColors else HapiLightExtendedColors
    val semantic = if (darkTheme) DarkSemantic else LightSemantic
    // 页面背景：竖向渐变 + 两团极淡的光（2026-11-04 二稿）。
    //
    // 深色比浅色更需要它：纯 #111 摊满整屏是一块死板的板子，什么也不「浮」。
    // 深色的做法是**把底色拉开**（#171717 → #0B0B0B）再压两层光：右下偏上
    // 一层 4.5% 的白光当环境光，左下 16% 的灰蓝当冷光。都是大面积、低突变，
    // 肉眼读作「这块屏幕有纵深」，而不是「有块蓝色」。
    //
    // 浅色保持克制：只留左下 9% 的灰蓝，别让页面泛蓝。
    val backdrop = if (darkTheme) {
        HapiBackdropColors(
            // 页顶必须等于 background：顶栏遮罩用的是 background，两者一旦
            // 不同，标题栏就会像一块压在灰纸上的黑板（2026-11-05 曹大人报）。
            top = colorScheme.background,
            bottom = Color(0xFF080A0B),
            // 白光压到 5% 并往下挪：它的上半圈会把标题栏下面的区域提亮太多。
            glowPrimary = Color(0xFFFFFFFF).copy(alpha = 0.05f),
            glowSecondary = Color(0xFF7AA4CE).copy(alpha = 0.26f),
        )
    } else {
        HapiBackdropColors(
            top = colorScheme.background,
            bottom = Color(0xFFEAEBEA),
            glowSecondary = Color(0xFF5B7C99).copy(alpha = 0.09f),
        )
    }
    val radii = HapiRadii.Default

    CompositionLocalProvider(
        LocalHapiExtendedColors provides extendedColors,
        LocalHapiSemantic provides semantic,
        LocalHapiRadii provides radii,
        LocalHapiBackdrop provides backdrop,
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
            CompositionLocalProvider(LocalContentColor provides colorScheme.onBackground) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(colorScheme.background),
                ) {
                    HapiBackdrop(Modifier.matchParentSize())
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
    val card: androidx.compose.ui.unit.Dp,
    val bubble: androidx.compose.ui.unit.Dp,
    val bubbleTail: androidx.compose.ui.unit.Dp,
    val field: androidx.compose.ui.unit.Dp,
    val sheet: androidx.compose.ui.unit.Dp,
) {
    companion object {
        val Default = HapiRadii(
            small = 10.dp,
            block = 12.dp,
            card = 20.dp,
            bubble = 16.dp,
            bubbleTail = 4.dp,
            field = 20.dp,
            sheet = 28.dp,
        )
    }
}

val LocalHapiRadii = staticCompositionLocalOf { HapiRadii.Default }

/** `MaterialTheme.radii.sheet` 这样取。 */
val MaterialTheme.radii: HapiRadii
    @Composable
    @ReadOnlyComposable
    get() = LocalHapiRadii.current
