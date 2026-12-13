package app.hapi.companion.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * 材质 token（MATERIAL_PLAN A2，2026-12-12）。
 *
 * 全站只有三种材质：
 * - 玻璃：[hapiGlassMaterial]，浮在内容之上的容器（吸顶栏、底栏、菜单、sheet、
 *   输入条、媒体边框）。只在表达层级时出现，卡片和页底不铺（V-01）。
 * - 纸面：[hapiPaperMaterial]，卡片、列表块、设置分组。
 * - 内嵌：[hapiInsetMaterial]，代码井、工具输出、只读预览。
 *
 * 每个材质给出画得出东西的四件：填充、沿口三档（上/中/下）、受光/颗粒/内阴影。
 * 阴影不在这里：统一走 `softShadow`（光源左上、同向，V-14），纸张家族用，
 * 玻璃家族靠沿口和背景模糊立住，不投影。
 *
 * 数值全部是「相对白/黑 alpha」，换配色只换填充色和页底，沿口不用重调（V-17）。
 */
@Immutable
data class HapiMaterial(
    val fill: Color,
    /** 沿口渐变的上、中、下三档；玻璃是白→白→白/黑，纸面是同一根细线。 */
    val rimTop: Color,
    val rimMiddle: Color,
    val rimBottom: Color,
    /** 受光边薄雾的起始 alpha（沿天光方向铺）；0 = 不画。 */
    val sheenAlpha: Float,
    /** 材质内部的颗粒 alpha；0 = 不画。 */
    val grainAlpha: Float,
    /** 背光边内阴影 alpha；0 = 不画。 */
    val innerShadeAlpha: Float,
)

/**
 * 玻璃：填充走 `glassSurface`（深 50% 墨绿灰 / 浅 90% 白）。沿口、薄雾、
 * 内阴影都按天光方向受光（2026-12-14 起三件共用同一个光源）。
 * 深色沿口三档用白 alpha，浅色底上改用黑线收底，否则白沿口在白纸上看不见。
 */
@Composable
fun hapiGlassMaterial(): HapiMaterial {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val fill = MaterialTheme.hapi.glassSurface
        ?: MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
    return if (dark) {
        HapiMaterial(
            fill = fill,
            // 深色玻璃的轮廓全压在沿口上（不投影，V-14）：罩子越薄，沿口越要
            // 顶得住——顶沿亮一档、顶雾加厚，暗底上才有那道「玻璃边」（2026-12-13）。
            rimTop = Color.White.copy(alpha = 0.44f),
            rimMiddle = Color.White.copy(alpha = 0.16f),
            rimBottom = Color.White.copy(alpha = 0.05f),
            sheenAlpha = 0.18f,
            grainAlpha = 0.025f,
            innerShadeAlpha = 0.24f,
        )
    } else {
        HapiMaterial(
            fill = fill,
            rimTop = Color.White,
            rimMiddle = Color.White.copy(alpha = 0.60f),
            rimBottom = Color.Black.copy(alpha = 0.08f),
            sheenAlpha = 0.42f,
            grainAlpha = 0.025f,
            innerShadeAlpha = 0.06f,
        )
    }
}

/**
 * 纸面：卡面底色 + 0.5dp 一根细线。曜夜用签名金线，其他家族走
 * `outlineVariant`；受光、颗粒、内阴影都不画——纸面靠明度差和线条分层。
 */
@Composable
fun hapiPaperMaterial(): HapiMaterial {
    val rim = MaterialTheme.hapi.signature?.copy(alpha = 0.28f)
        ?: MaterialTheme.colorScheme.outlineVariant
    return HapiMaterial(
        fill = MaterialTheme.colorScheme.surfaceContainerLow,
        rimTop = rim,
        rimMiddle = rim,
        rimBottom = rim,
        sheenAlpha = 0f,
        grainAlpha = 0f,
        innerShadeAlpha = 0f,
    )
}

/** 内嵌：比卡面低一档，外框细线用代码井自己的描边；2% 颗粒压住大色块。 */
@Composable
fun hapiInsetMaterial(): HapiMaterial {
    val extended = MaterialTheme.hapi
    return HapiMaterial(
        fill = extended.codeBackground,
        rimTop = extended.codeBorder,
        rimMiddle = extended.codeBorder,
        rimBottom = extended.codeBorder,
        sheenAlpha = 0f,
        grainAlpha = 0.02f,
        innerShadeAlpha = 0f,
    )
}
