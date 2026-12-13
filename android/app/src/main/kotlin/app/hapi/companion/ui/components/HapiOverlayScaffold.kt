package app.hapi.companion.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavBackStackEntry
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 页面转场是否已经结束。
 *
 * 页面本身是透明画布（极光在根层）。横推时新页如果直接透明，旧页会从
 * 底下透出来，FAB、菜单、图片都像残影。转场期间先铺一层不透明页面底，
 * 结束后淡出，既盖住旧页，又不在每页重复跑一套极光。
 */
val LocalPageTransitionSettled = staticCompositionLocalOf { true }

/**
 * 当前导航目的地的 entry id（2026-11-28）。
 *
 * 页面转场时 NavHost 会同时保留旧页和新页；只有**正在进入的那一页**需要
 * 铺不透明背景盖住旧页。旧页自己保持透明、照常滑出，不能也铺一层：
 * 旧页会在转场结束被直接销毁，那层背景来不及淡出，就会整屏闪一下。
 */
val LocalCurrentNavEntryId = staticCompositionLocalOf<String?> { null }

/**
 * 本次转场的开始时刻与遮罩应持续的上限（毫秒，uptime 基准）。
 *
 * 主线程被聊天流式更新占住时，目标页可能等到转场动画结束后才第一次组合；
 * 这时再铺遮罩，就会直接盖住旧页再淡出，看起来是整页闪一下。页面用
 * “实际过了多久”判断自己是不是迟到，迟到就不铺遮罩。
 */
val LocalPageTransitionStartedAt = staticCompositionLocalOf { 0L }
val LocalPageTransitionDurationMs = staticCompositionLocalOf { 0L }
val LocalPageTransitionIsPop = staticCompositionLocalOf { false }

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
/**
 * 页面内容的采样源（2026-12-13）：页面把滚动容器登记给 [hazeSource]，
 * 顶栏用同一份状态做轻模糊。只在顶栏那一带画，遮罩照旧压在上面。
 * 没有登记源的页面（详情、预览这类）顶栏什么都不画，和改动前一致。
 */
val LocalHapiPageHazeState = staticCompositionLocalOf<HazeState?> { null }

/** 页面把自己的滚动容器登记成顶栏模糊的采样源；没有 Scaffold 时原样返回。 */
@Composable
fun Modifier.hapiPageHazeSource(): Modifier {
    val state = LocalHapiPageHazeState.current ?: return this
    return hazeSource(state)
}

@Composable
fun HapiOverlayScaffold(
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    /**
     * 页面头部有静态内容（机器健康卡 / 筛选 chip / 横幅 / 搜索条）时传 true
     * （2026-12-13）：这类内容自己不会滚到顶栏背后，遮罩只需要一小段过渡，
     * 内容也从羽化段之后开始——机器块、chip 不会被洗成页面底色。
     */
    staticHeader: Boolean = false,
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
    // 羽化长度：有静态头部时只要一小段（静态内容不穿过顶栏），
    // 否则深色 56dp、浅色 28dp（滚动内容从下面化开）。
    val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val feather = when {
        staticHeader -> 8.dp
        darkCanvas -> 56.dp
        else -> 28.dp
    }
    val background = MaterialTheme.colorScheme.background
    val owner = LocalViewModelStoreOwner.current
    val myEntryId = (owner as? NavBackStackEntry)?.id
    val currentEntryId = LocalCurrentNavEntryId.current
    val isCurrentPage = currentEntryId == null || myEntryId == null || myEntryId == currentEntryId
    val transitionStartedAt = LocalPageTransitionStartedAt.current
    val transitionDurationMs = LocalPageTransitionDurationMs.current
    val lateArrival = transitionStartedAt > 0L &&
        transitionDurationMs > 0L &&
        SystemClock.uptimeMillis() - transitionStartedAt > transitionDurationMs / 2L
    val isPop = LocalPageTransitionIsPop.current
    // 旧页永远不铺遮罩：它马上会被销毁，铺上去只会让整页在退场时变暗。
    // 返回也不铺：返回动画只有 200ms，目标页经常在动画结束后才组合出来，
    // 遮罩只会变成旧页上的一层彩色洗白（2026-11-28 曹大人报）。
    val transitionSettled = when {
        !isCurrentPage -> true
        isPop -> true
        lateArrival -> true
        else -> LocalPageTransitionSettled.current
    }
    // 转场中立即变不透明（snap），结束后 120ms 淡出露出根层背景。
    val veilAlpha by animateFloatAsState(
        targetValue = if (transitionSettled) 0f else 1f,
        animationSpec = if (transitionSettled) tween(120) else snap(),
        label = "page-veil",
    )

    val pageHaze = rememberHazeState()

    Box(modifier.fillMaxSize()) {
        // 遮罩画的是根层同一帧的完整背景，不是一块平涂纸色：
        // 淡出时只有光在呼吸，不会整页变暗/变亮（2026-11-28 曹大人报）。
        if (veilAlpha > 0.001f) {
            Box(
                Modifier
                    .matchParentSize()
                    .alpha(veilAlpha),
            ) {
                app.hapi.companion.ui.theme.HapiBackdrop()
            }
        }
        CompositionLocalProvider(
            LocalHapiPageHazeState provides pageHaze,
        ) {
            content(
                PaddingValues(
                    // 有静态头部时把羽化段也算进去：内容从遮罩化开之后开始。
                    top = barHeight + if (staticHeader) feather else 0.dp,
                ),
            )
        }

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
                // 顶栏轻模糊（2026-12-13）：页面把滚动容器登记给 pageHaze，
                // 这里在顶栏那一带画 16dp 模糊，往下渐隐。滚动文字从标题下
                // 穿过时是化开的，不带一层能读出来的重影；遮罩仍压在上面管
                // 对比度。页面没登记采样源时这一层是透明的，等于没画。
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(total)
                        .hazeEffect(
                            state = pageHaze,
                            style = HazeStyle(
                                backgroundColor = Color.Transparent,
                                tints = emptyList(),
                                blurRadius = 16.dp,
                                noiseFactor = 0f,
                                fallbackTint = HazeTint(Color.Transparent),
                            ),
                        ) {
                            progressive = HazeProgressive.verticalGradient(
                                startIntensity = 1f,
                                endIntensity = 0f,
                            )
                        },
                )
                // 遮罩浓度：有静态头部时顶栏底下没有内容穿过，不需要压成实心，
                // 抬高这一段的亮度（2026-12-13 曹大人：顶部阴影面积太大）。
                // 深色下 0.85 → 0.72，页面底光透上来约两成，暗带变成一条淡压边。
                val topAlpha = if (staticHeader) 0.85f else 0.99f
                val statusAlpha = if (staticHeader) 0.85f else 0.97f
                val barAlpha = if (staticHeader) 0.72f else 0.93f
                val midAlpha = if (staticHeader) 0.40f else 0.55f
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(total)
                        .background(
                            Brush.verticalGradient(
                                // 标题那一带必须压住下面的正文：0.62 时消息会
                                // 透过标题（2026-12-12 浅色真机截图确认）；抬到
                                // 0.82 后深色下仍能看出字的轮廓（同日复查），
                                // 再抬到 0.93——只在羽化段化开，仍不是一块实心板。
                                0f to background.copy(alpha = topAlpha),
                                statusStop to background.copy(alpha = statusAlpha),
                                barStop to background.copy(alpha = barAlpha),
                                midStop to background.copy(alpha = midAlpha),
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
