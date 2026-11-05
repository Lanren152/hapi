package app.hapi.companion.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * 材质与控件的公共取值（2026-11-04 合并主题后只剩一套）。
 *
 * 规范见 `android/DESIGN.md`。这里只留三个出口：卡片底色、卡片描边、顶栏配色。
 */

/**
 * 卡片底色。
 *
 * 合并后卡片是**不透明白**（深色是 `#191919`），靠细线和页面灰分开。
 * 保留函数是为了以后要改回半透明时只动一处。
 */
@Composable
fun hapiCardColor(base: Color): Color = base

/**
 * 卡片描边：0.5dp 细线。
 *
 * 白卡压在 `#EDEDED` 上只有 1.2:1 的对比，不画线就分不出「这是一张卡」。
 * 细线比阴影安静，也扛得住深色主题。
 */
@Composable
fun hapiCardBorder(): BorderStroke =
    BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)

/**
 * 顶栏配色：容器透明，底色交给页面和浮层遮罩（[HapiOverlayScaffold]）。
 *
 * 还留着这个函数是给非浮层的老页面兜底；新页面一律走浮层。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun hapiTopBarColors(): TopAppBarColors =
    TopAppBarDefaults.centerAlignedTopAppBarColors(
        containerColor = Color.Transparent,
        scrolledContainerColor = Color.Transparent,
    )
