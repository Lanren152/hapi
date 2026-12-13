@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package app.hapi.companion.ui.navigation

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import app.hapi.companion.ui.theme.LocalAmbientMotion
import app.hapi.companion.ui.theme.Motion

/**
 * 会话行标题 ⇄ 聊天页顶栏标题的共享元素转场（M-27/M-31，2026-11-28）。
 *
 * [SharedTransitionLayout] 在 `Navigation.kt` 里包住 NavHost，所以浮层坐标系
 * 在页面遮罩（`HapiOverlayScaffold` 的转场页底）之上：遮罩盖住页面内容，
 * 盖不住飞行中的标题。
 *
 * 这两个 Local 只在对应 destination 的 `composable {}` 里提供：
 * - [LocalSessionSharedTransitionScope]：NavHost 外层那一份
 *   `SharedTransitionLayout` 的 scope；
 * - [LocalSessionSharedVisibility]：当前 destination 的
 *   `AnimatedVisibilityScope`（`composable {}` 的 receiver）。
 */
internal val LocalSessionSharedTransitionScope =
    staticCompositionLocalOf<SharedTransitionScope?> { null }

internal val LocalSessionSharedVisibility =
    staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/** 聊天页 destination 提供自己的会话 id；其他入口（通知、例程）保持 null。 */
internal val LocalSessionSharedTitleId = staticCompositionLocalOf<String?> { null }

/** key 带会话 id：筛选、排序、滚动、会话切换都不会把 A 的标题接到 B 上。 */
internal fun sessionTitleSharedKey(sessionId: String): String = "session-title:$sessionId"

/**
 * 给标题加共享元素。条件不满足时原样返回 [this]，不注册任何转场：
 * - 页面外（预览、组件测试）没有 scope；
 * - 只有「列表 → 聊天」这对 destination 提供会话 id，例程会话等入口为 null；
 * - 减弱动效（App 的环境动效开关或系统动画时长为 0）时直接切页。
 * 通知深链等没有可见源行的入口仍会注册 key，找不到配对元素就不播动画。
 */
@Composable
internal fun Modifier.sessionTitleSharedElement(sessionId: String?): Modifier {
    val sharedScope = LocalSessionSharedTransitionScope.current ?: return this
    val visibility = LocalSessionSharedVisibility.current ?: return this
    if (sessionId == null) return this
    if (!LocalAmbientMotion.current || !ValueAnimator.areAnimatorsEnabled()) return this
    return with(sharedScope) {
        this@sessionTitleSharedElement.sharedElement(
            sharedContentState = rememberSharedContentState(key = sessionTitleSharedKey(sessionId)),
            animatedVisibilityScope = visibility,
            // 位置/尺寸走全 app 的 Motion token：和页面轻视差同一条 SpringGentle 时间线，
            // 标题落位与页面落位同时结束，不会出现「页停了标题还在追」。
            boundsTransform = { _, _ -> Motion.Springs.gentle() },
        )
    }
}
