package app.hapi.companion.feature.shared

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.spacing
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import kotlinx.coroutines.delay

/** 全局连接状态在功能页顶部的非阻断提示（S-25）。 */
internal enum class ConnectionNotice {
    Offline,
    Recovered,
}

/**
 * 离线常驻；恢复后转成功态 1.8 秒再淡出。
 * 首次进入不在线时也立即显示离线，不弹窗、不清空已有内容。
 */
@Composable
internal fun rememberConnectionNotice(isOffline: Boolean): ConnectionNotice? {
    var wasOffline by remember { mutableStateOf(false) }
    var notice by remember {
        mutableStateOf(if (isOffline) ConnectionNotice.Offline else null)
    }
    LaunchedEffect(isOffline) {
        if (isOffline) {
            wasOffline = true
            notice = ConnectionNotice.Offline
        } else if (wasOffline) {
            notice = ConnectionNotice.Recovered
            delay(1_800L)
            notice = null
            wasOffline = false
        }
    }
    return notice
}

@Composable
internal fun ConnectionBanner(
    notice: ConnectionNotice?,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = notice != null,
        enter = fadeIn(Motion.effects(Motion.Quick)),
        exit = fadeOut(Motion.effects(Motion.Quick)),
        modifier = modifier,
    ) {
        val recovered = notice == ConnectionNotice.Recovered
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (recovered) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                )
                .padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.md),
        ) {
            Text(
                text = stringResource(
                    if (recovered) R.string.runtime_reconnected else R.string.runtime_offline_cached,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = if (recovered) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                },
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}
