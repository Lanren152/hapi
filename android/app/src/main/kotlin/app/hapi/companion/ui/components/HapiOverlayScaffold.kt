package app.hapi.companion.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 顶栏浮在内容之上（2026-11-04）。
 *
 * 做法是三层叠着，从下往上：
 *
 * 1. **内容**铺满整屏，滚动时从顶栏背后穿过；
 * 2. **渐变遮罩**：顶部实心，往下 [feather] 高度内淡到全透明，内容在这里「钻进去」；
 * 3. **顶栏**本身透明，只有标题、返回键、右侧按钮浮着。
 *
 * 内容什么时候被遮住：遮罩的实区覆盖到顶栏底边，所以标题永远压在实底色上，
 * 对比度不受滚动内容影响——这是它比真毛玻璃稳的地方。
 *
 * 遮罩高度 = 顶栏实测高度（含状态栏）+ 羽化。没量到之前不画，避免第一帧抖。
 *
 * [content] 拿到的是 `PaddingValues(top = 顶栏高度)`：**把它交给列表的
 * `contentPadding`，不要用 `Modifier.padding`**——用 padding 把内容挤下去，
 * 就没有「穿过去」的效果了。
 *
 * 经典主题羽化为 0（实心块，和改动前一致）；升级主题 24dp。
 */
@Composable
fun HapiOverlayScaffold(
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    /** 遮罩底色。默认跟随主题；聊天页要传自己的聊天画布色。 */
    veilColor: Color? = null,
    topBar: @Composable () -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    val density = LocalDensity.current
    // 默认先给「状态栏 + 64dp」（2026-11-04）。真实高度要等 onSizeChanged，
    // 从 0 起步会让第一帧没遮罩、内容也顶到状态栏上，滑入时顶栏那块会闪。
    // 实测值随后覆盖，偏差最多几 dp。
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val initialBarHeightPx = with(density) { (statusBarHeight + 64.dp).roundToPx() }
    var barHeightPx by remember { mutableIntStateOf(initialBarHeightPx) }
    val barHeight: Dp = with(density) { barHeightPx.toDp() }
    // 羽化长度（2026-11-05）：深色下 24dp 太短，白字滚到这儿像被一刀切，
    // 看着就是一块实心黑板压在内容上。深色拉到 56dp，浅色 28dp。
    val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val feather = if (darkCanvas) 56.dp else 28.dp
    val background = veilColor ?: MaterialTheme.colorScheme.background

    Box(modifier.fillMaxSize()) {
        content(PaddingValues(top = barHeight))

        if (barHeightPx > 0) {
            val total = barHeight + feather
            if (feather > 0.dp) {
                // 从截图看，原来的做法是「整块实心到标题栏底，再往下化开」，
                // 读作一块压在纸上的黑板（2026-11-05 曹大人报）。现在从状态栏
                // 就开始降透明度：最上面 98%，状态栏底 90%，标题栏底 62%，
                // 再往下 30%，最后 0。静止时它和底色同色看不出来，内容滚到
                // 下面才会在后面若隐若现。
                val statusStop = (statusBarHeight.value / total.value).coerceIn(0f, 1f)
                val barStop = (barHeight.value / total.value).coerceIn(statusStop, 1f)
                val midStop = ((barHeight.value + feather.value * 0.45f) / total.value)
                    .coerceIn(barStop, 1f)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(total)
                        .background(
                            Brush.verticalGradient(
                                0f to background.copy(alpha = 0.98f),
                                statusStop to background.copy(alpha = 0.90f),
                                barStop to background.copy(alpha = 0.62f),
                                midStop to background.copy(alpha = 0.30f),
                                1f to background.copy(alpha = 0f),
                            ),
                        ),
                )
            } else {
                Box(Modifier.fillMaxWidth().height(barHeight).background(background))
            }
        }

        Box(Modifier.fillMaxWidth().onSizeChanged { barHeightPx = it.height }) { topBar() }

        Box(Modifier.align(Alignment.BottomCenter)) { snackbarHost() }
        Box(Modifier.align(Alignment.BottomEnd).padding(22.dp, 26.dp)) { floatingActionButton() }
    }
}

/**
 * `HapiOverlayScaffold` 里用的顶栏配色：容器透明，遮罩负责底色。
 * 经典主题同样透明——它的遮罩是实心的，观感和改动前一致。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun hapiOverlayTopBarColors(): TopAppBarColors =
    TopAppBarDefaults.centerAlignedTopAppBarColors(
        containerColor = Color.Transparent,
        scrolledContainerColor = Color.Transparent,
    )

/** 渐变遮罩用到的纯色，调试/预览用。 */
internal fun veilSolid(color: Color): Brush =
    Brush.linearGradient(listOf(color, color), start = Offset.Zero, end = Offset.Zero)
