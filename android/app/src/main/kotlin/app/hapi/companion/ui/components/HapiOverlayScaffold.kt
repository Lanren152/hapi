package app.hapi.companion.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import app.hapi.companion.ui.theme.Motion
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
val LocalPageTransitionSettled = compositionLocalOf { true }

/**
 * 当前导航目的地的 entry id（2026-11-28）。
 *
 * 页面转场时 NavHost 会同时保留旧页和新页；只有**正在进入的那一页**需要
 * 铺不透明背景盖住旧页。旧页自己保持透明、照常滑出，不能也铺一层：
 * 旧页会在转场结束被直接销毁，那层背景来不及淡出，就会整屏闪一下。
 */
val LocalCurrentNavEntryId = compositionLocalOf<String?> { null }

/**
 * 顶层路由自身的 entry id（2026-12-14）。
 *
 * `ChatHost` 内部嵌套了子 `NavHost`，会覆写 `LocalViewModelStoreOwner`，导致
 * `HapiOverlayScaffold` 拿到内层 `"thread"` 的 UUID 而不是外层 `"chat/{id}"` 的 ID。
 * 顶层 `composable` 提供此 Local 后，`HapiOverlayScaffold` 优先读取它来识别当前页。
 */
val LocalHostNavEntryId = compositionLocalOf<String?> { null }

/**
 * 本次转场的开始时刻与遮罩应持续的上限（毫秒，uptime 基准）。
 *
 * 主线程被聊天流式更新占住时，目标页可能等到转场动画结束后才第一次组合；
 * 这时再铺遮罩，就会直接盖住旧页再淡出，看起来是整页闪一下。页面用
 * “实际过了多久”判断自己是不是迟到，迟到就不铺遮罩。
 */
val LocalPageTransitionStartedAt = compositionLocalOf { 0L }
val LocalPageTransitionDurationMs = compositionLocalOf { 0L }
val LocalPageTransitionIsPop = compositionLocalOf { false }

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
 * 羽化统一 8dp、浓度 0.85 / 0.85 / 0.72 / 0.40（2026-12-13）：全页一条口径，
 * 暗带短而淡，标准是滚到标题底下的正文能看清。`staticHeader` 只决定内容是否
 * 从羽化段之后开始（静态头部不会被遮罩洗淡）。
 */
/**
 * 页面内容的采样源（2026-12-13）：页面把滚动容器登记给 [hazeSource]，
 * 顶栏用同一份状态做轻模糊。只在顶栏那一带画，遮罩照旧压在上面。
 * 没有登记源的页面（详情、预览这类）顶栏什么都不画，和改动前一致。
 */
val LocalHapiPageHazeState = staticCompositionLocalOf<HazeState?> { null }

@Composable
fun Modifier.hapiPageHazeSource(): Modifier {
    val state = LocalHapiPageHazeState.current ?: return this
    val parallax = app.hapi.companion.ui.theme.LocalHapiScrollParallax.current
    val connection = remember(parallax) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (consumed.y != 0f) {
                    parallax.onScrollDelta(consumed.y)
                }
                return Offset.Zero
            }
        }
    }
    return this
        .nestedScroll(connection)
        .hazeSource(state)
}

@Composable
fun HapiOverlayScaffold(
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    /**
     * 页面头部有静态内容（机器健康卡 / 筛选 chip / 横幅 / 搜索条）时传 true
     * （2026-12-13）：这类内容自己不会滚到顶栏背后，内容从羽化段之后开始，
     * 机器块、chip 不会被遮罩洗成页面底色。
     */
    staticHeader: Boolean = false,
    /**
     * V2.1：顶栏改成悬浮玻璃胶囊组时传 true——不再画整块渐变遮罩，
     * 内容直接滚动到胶囊后方，由胶囊自己的 20dp 模糊化开。
     */
    floatingTopBar: Boolean = false,
    /** 首帧未测量出顶栏实测高度前的预估高度（默认 64dp；V4 聊天居中吉祥物顶栏传 82dp）。 */
    initialTopBarHeight: Dp = 64.dp,
    topBar: @Composable () -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    val density = LocalDensity.current
    // 默认先给「状态栏 + initialTopBarHeight」。真实高度要等 onSizeChanged，
    // 从 0 起步会让第一帧没遮罩、内容也顶到状态栏上，滑入时顶栏那块会闪。
    // 实测值随后覆盖，偏差最多几 dp。
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // 诊断（2026-12-14）：API 36 上时间栏背后仍能认出正文，先确认这一条的实测值。
    androidx.compose.runtime.SideEffect {
        app.hapi.companion.ui.theme.GlassProbe.reportStatusBar(statusBarHeight.value.toInt())
    }
    val initialBarHeightPx = with(density) { (statusBarHeight + initialTopBarHeight).roundToPx() }
    var barHeightPx by remember { mutableIntStateOf(initialBarHeightPx) }
    val barHeight: Dp = with(density) { barHeightPx.toDp() }
    // 羽化统一 8dp（2026-12-13 曹大人：所有界面窄一点、淡一些，标准是聊天里的
    // 正文看得清）。以前有静态头部的页面 20dp、滚动页深色 56dp / 浅色 28dp，
    // 现在顶栏下缘只留一小段过渡，暗带整体短下来；滚动内容仍从遮罩下穿过。
    val feather = 8.dp
    val background = MaterialTheme.colorScheme.background
    val owner = LocalViewModelStoreOwner.current
    val myEntryId = LocalHostNavEntryId.current ?: (owner as? NavBackStackEntry)?.id
    val currentEntryId = LocalCurrentNavEntryId.current
    val isCurrentPage = currentEntryId == null || myEntryId == null || myEntryId == currentEntryId
    val transitionRunning = !LocalPageTransitionSettled.current
    val isPop = LocalPageTransitionIsPop.current
    // 推入时由新页（isCurrentPage）铺 1f 全不透明底板盖住旧页，并在动画停稳后额外驻留
    // 80ms 直至 NavHost 彻底销毁底层旧页，杜绝透字残影；
    // 返回时只要 !isCurrentPage && isPop 即立刻锁死 popExiting（不依赖异步 transitionRunning），
    // 且 showVeil 为真时直接短路输出 1f，绕过 animateFloatAsState 的首帧异步延迟。
    var popExiting by remember { mutableStateOf(false) }
    if (isCurrentPage) {
        popExiting = false
    } else if (isPop) {
        popExiting = true
    }
    val isPushEntering = transitionRunning && !isPop && isCurrentPage
    var pushVeilHeld by remember { mutableStateOf(isPushEntering) }
    if (isPushEntering) {
        pushVeilHeld = true
    }
    LaunchedEffect(isPushEntering) {
        if (!isPushEntering && pushVeilHeld) {
            kotlinx.coroutines.delay(80L)
            pushVeilHeld = false
        }
    }
    val showVeil = popExiting || isPushEntering || pushVeilHeld
    val animatedVeilAlpha by animateFloatAsState(
        targetValue = if (showVeil) 1f else 0f,
        animationSpec = if (showVeil) {
            snap()
        } else {
            tween(durationMillis = Motion.Micro, easing = Motion.Effects)
        },
        label = "page-veil-alpha",
    )
    val veilAlpha = if (showVeil) 1f else animatedVeilAlpha
    // 前后景深：仅在推入（!isPop）时给下层退让页叠加 0f -> 0.10f 平滑压暗；
    // 返回（isPop）时下层目标页直接保持正常亮度归位，彻底消除 LaunchedEffect 首帧
    // 0f -> 0.14f -> 0f 延迟跳变导致的返回闪烁。
    val isPushUnderlay = transitionRunning && !isPop && !isCurrentPage
    val underlayScrim = remember { Animatable(0f) }
    LaunchedEffect(isPushUnderlay) {
        if (isPushUnderlay) {
            underlayScrim.snapTo(0f)
            underlayScrim.animateTo(
                0.10f,
                tween(durationMillis = Motion.Page, easing = Motion.PageEasing),
            )
        } else {
            underlayScrim.snapTo(0f)
        }
    }
    val isDarkBg = background.luminance() < 0.5f

    val pageHaze = rememberHazeState()

    // 采样源要罩住**整页**，包括顶栏：2026-12-13 主孔截图里顶栏胶囊背后
    // 的白字笔画清晰可见，底部玻璃却是糊的。原因是 provider 只包了 content，
    // 顶栏在它外面组合，读到的是 null，hapiLiquidGlass 直接退回纯色填充。
    CompositionLocalProvider(
        LocalHapiPageHazeState provides pageHaze,
    ) {
    Box(
        modifier
            .fillMaxSize()
            .drawWithContent {
                if (veilAlpha > 0.001f) {
                    val shadowW = 16.dp.toPx()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Transparent,
                            1f to Color.Black.copy(alpha = (if (isDarkBg) 0.24f else 0.12f) * veilAlpha),
                            startX = -shadowW,
                            endX = 0f,
                        ),
                        topLeft = Offset(-shadowW, 0f),
                        size = Size(shadowW, size.height),
                    )
                }
                drawContent()
                if (veilAlpha > 0.001f) {
                    drawRect(
                        color = (if (isDarkBg) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f))
                            .let { it.copy(alpha = it.alpha * veilAlpha) },
                        topLeft = Offset.Zero,
                        size = Size(0.5.dp.toPx(), size.height),
                    )
                }
                val scrimAlpha = underlayScrim.value
                if (scrimAlpha > 0.001f) {
                    drawRect(color = Color.Black.copy(alpha = scrimAlpha))
                }
            },
    ) {
        // 遮罩画的是根层同一帧的完整背景，不是一块平涂纸色：
        // 淡出时只有光在呼吸，不会整页变暗/变亮（2026-11-28 曹大人报）。
        if (veilAlpha > 0.001f) {
            Box(
                Modifier
                    .matchParentSize()
                    .clipToBounds()
                    .alpha(veilAlpha),
            ) {
                app.hapi.companion.ui.theme.HapiBackdrop()
            }
        }
        content(
            PaddingValues(
                // 有静态头部时把羽化段也算进去：内容从遮罩化开之后开始。
                top = barHeight + if (staticHeader) feather else 0.dp,
            ),
        )

        if (barHeightPx > 0 && !floatingTopBar) {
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
                //
                // 转场期间不铺（2026-12-14 二稿）：这一层不在 hapiLiquidGlass
                // 的挂起范围里，位移中仍在按旧坐标采样顶栏那 260px——录屏里
                // 「CPU 39%」和首行标题被水平切碎，就是它。落位当帧恢复。
                if (!transitionRunning) {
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
                }
                // 遮罩浓度全页统一 0.85 / 0.85 / 0.72 / 0.40（2026-12-13 曹大人）。
                // 标准只有一条：滚到标题底下的正文透出来也能看清，标题不被吃掉。
                // 0.72 的实区压住标题带，页面底光从顶栏透上来约三成，暗带是一条
                // 淡压边，聊天页铺了自己的底色后基本看不出边界。
                val topAlpha = 0.85f
                val statusAlpha = 0.85f
                val barAlpha = 0.72f
                val midAlpha = 0.40f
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

        if (floatingTopBar && barHeightPx > 0) {
            // V4.5 悬浮顶栏动态渐变遮罩：随顶栏实测高度（barHeight + 28dp）自适应延伸，
            // 覆盖状态栏与居中吉祥物/胶囊区后自然羽化到透明；保持纯垂直渐变（零全宽模糊），
            // 兼顾 120Hz 帧率与防正文透字重影。
            val debugTint = app.hapi.companion.ui.theme.GlassProbe.maskDebug
            val maskColor = if (debugTint) Color.Magenta else background
            val isDark = background.luminance() < 0.5f
            val maskTotal = barHeight + 28.dp
            val statusStop = (statusBarHeight.value / maskTotal.value).coerceIn(0f, 1f)
            val barStop = (barHeight.value / maskTotal.value).coerceIn(statusStop, 1f)
            val featherMidStop = ((barHeight.value + 14.dp.value) / maskTotal.value)
                .coerceIn(barStop, 1f)
            val topAlpha = if (debugTint) 0.96f else if (isDark) 0.92f else 0.94f
            val statusAlpha = if (debugTint) 0.96f else if (isDark) 0.84f else 0.86f
            val barAlpha = if (debugTint) 0.96f else if (isDark) 0.72f else 0.72f
            val midAlpha = if (debugTint) 0.96f else if (isDark) 0.30f else 0.32f
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(maskTotal)
                    .background(
                        Brush.verticalGradient(
                            0f to maskColor.copy(alpha = topAlpha),
                            statusStop to maskColor.copy(alpha = statusAlpha),
                            barStop to maskColor.copy(alpha = barAlpha),
                            featherMidStop to maskColor.copy(alpha = midAlpha),
                            1f to Color.Transparent,
                        ),
                    ),
            )
        }

        Box(Modifier.fillMaxWidth().onSizeChanged { barHeightPx = it.height }) { topBar() }

        Box(Modifier.align(Alignment.BottomCenter)) { snackbarHost() }
        Box(Modifier.align(Alignment.BottomEnd).padding(22.dp, 26.dp)) { floatingActionButton() }
    }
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
