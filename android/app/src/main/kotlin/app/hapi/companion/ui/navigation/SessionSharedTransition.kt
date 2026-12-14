@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package app.hapi.companion.ui.navigation

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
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
 * 会话行标题 ⇄ 聊天页顶栏标题的共享元素转场入口。
 *
 * 2026-12-14 定稿：关闭标题斜飞共享动画。横向轻视差转场已提供清晰的空间进退隐喻，
 * 标题在横推中斜飞会产生矢量打架，且返回（240ms）与标题飞行（300ms）不同步导致
 * 60ms 拖尾。这里直接返回原修饰符，保留签名方便调用点零改动。
 */
@Composable
internal fun Modifier.sessionTitleSharedElement(sessionId: String?): Modifier = this
