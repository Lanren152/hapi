package app.hapi.companion.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import app.hapi.companion.ui.theme.Motion

/**
 * 全屏沉浸浮层统一容器（2026-12-14）。
 *
 * 收口全仓图片、文件、Markdown 代码/表格大图、全屏编辑框、分享目标选择、
 * 会话内搜索等全屏独立窗口覆盖层，统一窗口属性、背景压暗与 0.94→1.0 入场曲线。
 */
@Composable
fun HapiFullscreenOverlay(
    onDismissRequest: () -> Unit,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = false,
    dimAmount: Float = 0f,
    content: @Composable () -> Unit,
) {
    val motionEnabled = ValueAnimator.areAnimatorsEnabled()
    var revealed by remember { mutableStateOf(!motionEnabled) }
    LaunchedEffect(motionEnabled) {
        if (motionEnabled) {
            revealed = true
        }
    }
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = dismissOnClickOutside,
        ),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(window, dimAmount) {
            window?.setDimAmount(dimAmount)
        }
        if (!motionEnabled) {
            Box(modifier = Modifier.fillMaxSize()) {
                content()
            }
        } else {
            AnimatedVisibility(
                visible = revealed,
                enter = fadeIn(tween(durationMillis = Motion.Quick, easing = Motion.Effects)) +
                    scaleIn(
                        initialScale = 0.94f,
                        animationSpec = tween(durationMillis = Motion.Quick, easing = Motion.Effects),
                    ),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    content()
                }
            }
        }
    }
}
