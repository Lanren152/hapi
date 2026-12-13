package app.hapi.companion.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.hapiMenuGlassSurface

/**
 * 全站统一 Snackbar（2026-12-14 V2 §P1.3：并入玻璃家族）。
 *
 * 原来用 M3 `Snackbar` 的实底胶囊：中性的 `surfaceContainerHigh`，和同屏的
 * 玻璃卡片并排时像另一套材质。现在换成窗口内玻璃面（[hapiMenuGlassSurface]）：
 * 同一份 Haze 采样、同一圈天光沿口、同一档圆角。
 *
 * 保留 M3 的行为，只换皮：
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
                TextButton(onClick = { data.performAction() }) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}
