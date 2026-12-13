package app.hapi.companion.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavBackStackEntry
import app.hapi.companion.ui.theme.Motion

/**
 * 页面推入/返回（2026-12-14 V2）：**轻视差，不是整页平移**。
 *
 * 新页从侧向完整滑入，旧页同向只退让 [PAGE_PARALLAX_RETREAT]（22% 屏宽）就停住——
 * 这是 iOS 导航栈的经典层次感：旧页退得慢，新页盖得快，两层之间出现速度差。
 *
 * 旧版让旧页完整滑出（2026-11-10 那版，为了避开透明画布透字），代价是两页以
 * 相同速度一起动，看起来像一整块板在平移，没有纵深。现在的做法：
 * - 旧页只退 22%，右缘始终被新页压住，露出的只有左侧一条旧页内容；
 * - 新页是不透明页，落位后完全盖住旧页，settled 状态没有任何残影；
 * - 全程只有位移，零透明度变化（半透明过渡就是「闪一下」的来源）。
 *
 * 曲线统一 SpringGentle（临界阻尼、刚度 300）：300ms 左右落位，无回弹，
 * 和设置页二级页、共享元素用同一条时间线。
 */
private const val PAGE_PARALLAX_RETREAT = 0.22f

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.hapiEnter(): EnterTransition =
    slideInHorizontally(
        initialOffsetX = { it },
        animationSpec = Motion.Springs.gentle(),
    )

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.hapiExit(): ExitTransition =
    slideOutHorizontally(
        targetOffsetX = { -(it * PAGE_PARALLAX_RETREAT).toInt() },
        animationSpec = Motion.Springs.gentle(),
    )

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.hapiPopEnter(): EnterTransition =
    slideInHorizontally(
        initialOffsetX = { -it },
        animationSpec = Motion.Springs.gentle(),
    )

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.hapiPopExit(): ExitTransition =
    slideOutHorizontally(
        targetOffsetX = { (it * PAGE_PARALLAX_RETREAT).toInt() },
        animationSpec = Motion.Springs.gentle(),
    )
