package app.hapi.companion.feature.shared

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.spacing
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * 内容区顶部的细进度条 + 一句阶段说明（S-13）。
 *
 * 加载时从 0 走到 90% 后封顶，不假装知道总量；完成后补到 100%，停留一小段
 * 再淡出。系统关闭动画时直接静态 90% / 终态，不做持续播放。
 *
 * [loading] 版本必须由调用方常驻挂载，才能在 loading=false 时播放完成态；
 * 旧的 [InlineLoading] 重载保留给一次性的临时提示。
 */
@Composable
fun InlineLoading(
    label: String,
    modifier: Modifier = Modifier,
) {
    InlineLoading(loading = true, label = label, modifier = modifier)
}

@Composable
fun InlineLoading(
    loading: Boolean,
    label: String,
    modifier: Modifier = Modifier,
    /** S-02：超过 [slowAfterMillis] 仍在加载时，换成一句更具体的当前阶段。 */
    slowLabel: String? = null,
    slowAfterMillis: Long = 3_000,
) {
    val motionEnabled = ValueAnimator.areAnimatorsEnabled()
    val progress = remember { Animatable(0f) }
    val visibility = remember { Animatable(if (loading) 1f else 0f) }
    var hasBeenLoading by remember { mutableStateOf(loading) }
    var slow by remember(loading) { mutableStateOf(false) }

    LaunchedEffect(loading, slowAfterMillis) {
        if (loading && slowLabel != null) {
            slow = false
            delay(slowAfterMillis)
            slow = true
        } else {
            slow = false
        }
    }

    LaunchedEffect(loading, motionEnabled) {
        if (loading) {
            hasBeenLoading = true
            visibility.snapTo(1f)
            if (motionEnabled) {
                progress.snapTo(0f)
                progress.animateTo(0.9f, tween(durationMillis = Motion.LoadingSlow))
            } else {
                progress.snapTo(0.9f)
            }
        } else if (hasBeenLoading) {
            if (motionEnabled) {
                progress.animateTo(1f, tween(durationMillis = Motion.LoadingFinish))
                delay(Motion.LoadingFinish.toLong())
                visibility.animateTo(0f, tween(durationMillis = Motion.LoadingFade))
            } else {
                progress.snapTo(1f)
                visibility.snapTo(0f)
            }
        } else {
            progress.snapTo(1f)
            visibility.snapTo(0f)
        }
    }

    if (visibility.value > 0f) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = visibility.value }
                .padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.xl)
                .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            LinearProgressIndicator(
                progress = { progress.value },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = MaterialTheme.hapi.progress,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (slow && slowLabel != null) slowLabel else label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
