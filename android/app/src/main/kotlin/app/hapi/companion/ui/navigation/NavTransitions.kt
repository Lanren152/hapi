package app.hapi.companion.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavBackStackEntry
import app.hapi.companion.ui.theme.Motion

/**
 * 微信式页面切换（2026-10-09，二稿）：**纯滑动，不掺整屏淡入淡出**。
 *
 * 首稿在滑动之外又叠了 fadeIn/fadeOut——整屏半透明的过渡阶段看起来就是
 * 「闪一下」（用户实测：从首页切任何窗口都有明显闪动）。微信的推入是
 * **不透明页盖上来**，所以这里只保留位移：新页从右滑入、旧页向左让 1/4；
 * 返回时反向。纯 transform，零重排，零透明度变化。
 */
private const val EXIT_SHIFT = 4

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.hapiEnter(): EnterTransition =
    slideInHorizontally(
        initialOffsetX = { it },
        animationSpec = Motion.enter(Motion.Page),
    )

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.hapiExit(): ExitTransition =
    slideOutHorizontally(
        targetOffsetX = { -it / EXIT_SHIFT },
        animationSpec = Motion.exit(Motion.Page),
    )

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.hapiPopEnter(): EnterTransition =
    slideInHorizontally(
        initialOffsetX = { -it / EXIT_SHIFT },
        // 返回比进入快一档：系统「预测性返回」的手势预览已经带着内容走过一段，
        // 收尾再拖满一个 Page 就显得像卡了两下（2026-11-02 曹大人提）。
        animationSpec = Motion.enter(Motion.Standard),
    )

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.hapiPopExit(): ExitTransition =
    slideOutHorizontally(
        targetOffsetX = { it },
        animationSpec = Motion.exit(Motion.Short),
    )
