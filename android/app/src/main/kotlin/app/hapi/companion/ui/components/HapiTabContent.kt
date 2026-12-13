package app.hapi.companion.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.Motion

/**
 * 页签内容切换（V2 §P1.5，2026-12-14）：淡入淡出 + 8dp 同向位移。
 *
 * 为什么要位移而不是纯 Crossfade：纯淡化读起来像「换了一张图」，
 * 加 8dp 同向位移（往右切就向右让 8dp）才有「内容是排成一排的」这个直觉，
 * 也和设置页二级页、用量卡的展开方向是同一套空间语法。
 *
 * 时长沿用 V2：新页 240ms（Standard）、旧页 150ms（Quick），
 * 旧页先走完，新页在它的位置上继续淡入——两页不会同时半透明地叠着。
 * 减弱动效时由调用方直接换内容，本组件不负责。
 */
@Composable
fun <T> HapiTabContent(
    targetState: T,
    indexOf: (T) -> Int,
    modifier: Modifier = Modifier,
    label: String = "hapi-tab",
    content: @Composable (T) -> Unit,
) {
    val shiftPx = with(LocalDensity.current) { 8.dp.roundToPx() }
    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            val forward = indexOf(targetState) >= indexOf(initialState)
            (
                fadeIn(tween(Motion.Standard, easing = Motion.Effects)) +
                    slideInHorizontally(tween(Motion.Standard, easing = Motion.Effects)) {
                        if (forward) shiftPx else -shiftPx
                    }
                ).togetherWith(
                fadeOut(tween(Motion.Quick, easing = Motion.Effects)) +
                    slideOutHorizontally(tween(Motion.Quick, easing = Motion.Effects)) {
                        if (forward) -shiftPx else shiftPx
                    }
                )
        },
        label = label,
    ) { state ->
        content(state)
    }
}
