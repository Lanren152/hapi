package app.hapi.companion.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavBackStackEntry
import app.hapi.companion.ui.theme.Motion

/**
 * 页面推入/返回（2026-12-14，二稿）：**固定时长的轻视差**。
 *
 * 位移关系沿用上一稿：新页整页滑入，旧页同向只退 [PAGE_PARALLAX_RETREAT]
 * （22% 屏宽）——两层之间保留速度差，但不是整块板平移。
 *
 * **为什么从弹簧退回定时曲线**：页面转场的外围逻辑全部按时长编排——
 * `PageTransitionProvider` 进入窗口 340ms、返回 220ms，聊天页也按「转场结束」
 * 才挂正文。SpringGentle（刚度 300、临界阻尼）前 70ms 就冲过七成行程，尾巴
 * 却要拖到 500ms 以上：遮罩 340ms 就撤了，页面还在慢慢挪，旧页从透明画布下
 * 透出来；正文又等代码判断「动画结束」才挂，拖到 1 秒后才硬弹（2026-12-14
 * 录屏逐帧确认）。定时曲线让「动画结束」和「时间窗」严格对齐：
 *
 * | 动作 | 时长 | 外层窗口 |
 * |---|---|---|
 * | 推入 | [Motion.Page] 300ms | 340ms |
 * | 返回（旧页让出） | [Motion.Short] 200ms | 220ms |
 * | 返回（新页盖回） | [Motion.Standard] 240ms | 220ms |
 *
 * 返回时新旧页各自跑自己的时长，先让出、后盖回，和 iOS 的手感一致。
 * 缓动统一 [Motion.Effects]（FastOutSlowIn）：起步有速度、末段自然收住。
 */
private const val PAGE_PARALLAX_RETREAT = 0.22f

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.hapiEnter(): EnterTransition =
    slideInHorizontally(
        initialOffsetX = { it },
        animationSpec = tween(durationMillis = Motion.Page, easing = Motion.PageEasing),
    )

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.hapiExit(): ExitTransition =
    slideOutHorizontally(
        targetOffsetX = { -(it * PAGE_PARALLAX_RETREAT).toInt() },
        animationSpec = tween(durationMillis = Motion.Page, easing = Motion.PageEasing),
    )

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.hapiPopEnter(): EnterTransition =
    slideInHorizontally(
        initialOffsetX = { -(it * PAGE_PARALLAX_RETREAT).toInt() },
        animationSpec = tween(durationMillis = Motion.Standard, easing = Motion.PageEasing),
    )

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.hapiPopExit(): ExitTransition =
    slideOutHorizontally(
        targetOffsetX = { it },
        animationSpec = tween(durationMillis = Motion.Standard, easing = Motion.PageEasing),
    )
