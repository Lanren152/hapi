package app.hapi.companion.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapiMenuGlassSurface
import kotlin.math.roundToInt

/**
 * 全站统一 Snackbar（2026-12-14 V2 §P1.3：并入玻璃家族）。
 *
 * 原来用 M3 `Snackbar` 的实底胶囊：中性的 `surfaceContainerHigh`，和同屏的
 * 玻璃卡片并排时像另一套材质。现在换成窗口内玻璃面（[hapiMenuGlassSurface]）：
 * 同一份 Haze 采样、同一圈天光沿口、同一档圆角。
 *
 * 保留 M3 的行为，只换皮并叠加轻上浮入场动效：
 * - 时长、排队、`SnackbarHostState` 语义完全由 [SnackbarHost] 负责；
 * - 容器挂 `liveRegion = Polite`，读屏会在不打断当前朗读的前提下播报；
 * - 动作按钮仍是 `TextButton`，读屏焦点顺序 = 消息 → 动作。
 */
@Composable
fun HapiSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        val actionLabel = data.visuals.actionLabel
        val motionEnabled = ValueAnimator.areAnimatorsEnabled()
        val shiftPx = with(LocalDensity.current) { 8.dp.toPx().roundToInt() }
        var shown by remember(data) { mutableStateOf(!motionEnabled) }
        LaunchedEffect(data, motionEnabled) {
            if (motionEnabled) shown = true
        }
        val pill: @Composable () -> Unit = {
            Row(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .hapiMenuGlassSurface()
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = data.visuals.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (actionLabel != null) {
                    HapiTextButton(onClick = { data.performAction() }) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
        if (!motionEnabled) {
            pill()
        } else {
            AnimatedVisibility(
                visible = shown,
                enter = fadeIn(tween(durationMillis = Motion.Quick, easing = Motion.Effects)) +
                    slideInVertically(
                        animationSpec = Motion.Springs.snappy(),
                        initialOffsetY = { shiftPx },
                    ),
            ) {
                pill()
            }
        }
    }
}
