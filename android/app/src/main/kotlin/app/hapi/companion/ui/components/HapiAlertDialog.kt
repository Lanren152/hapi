package app.hapi.companion.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner

/**
 * 全 app 的模态框（V2 §P1.3，2026-12-14）。
 *
 * 参数与 M3 [AlertDialog] 对齐，调用点只改名字。两种渲染路径：
 *
 * 1. **有 Host**（正常运行时）：内容组合进 [HapiOverlayHost]，和页面同窗口，
 *    玻璃由 Haze 采真实背景 + 天光沿口，入场 SpringSnappy。这是默认路径。
 * 2. **没有 Host**（@Preview、组件测试、独立窗口）：退回 M3 [AlertDialog]，
 *    行为和改造前完全一致，不为预览破坏可测性。
 *
 * 排版沿用 M3 的层级：图标 24dp、标题 headlineSmall、正文 bodyMedium（次级色）、
 * 按钮右对齐、间距 8dp；卡片内边距 24dp 由 Host 的弹层负责。
 */
@Composable
fun HapiAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    val host = LocalHapiOverlayHost.current
    if (host == null) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = confirmButton,
            modifier = modifier,
            dismissButton = dismissButton,
            icon = icon,
            title = title,
            text = text,
        )
        return
    }

    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val lifecycleOwner = LocalLifecycleOwner.current
    val viewModelStoreOwner = LocalViewModelStoreOwner.current
    val saveableStateRegistry = LocalSaveableStateRegistry.current
    val transitionSettled = LocalPageTransitionSettled.current

    val spec = HapiDialogSpec(
        onDismissRequest = onDismissRequest,
        content = {
            if (icon != null) {
                Box(Modifier.padding(bottom = 16.dp)) { icon() }
            }
            if (title != null) {
                Box(Modifier.padding(bottom = if (text == null) 0.dp else 16.dp)) {
                    CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
                        ProvideTextStyle(typography.headlineSmall) { title() }
                    }
                }
            }
            if (text != null) {
                Box(Modifier.padding(bottom = 24.dp)) {
                    CompositionLocalProvider(
                        LocalContentColor provides colors.onSurfaceVariant,
                    ) {
                        ProvideTextStyle(typography.bodyMedium) { text() }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                dismissButton?.invoke()
                confirmButton()
            }
        },
        lifecycleOwner = lifecycleOwner,
        viewModelStoreOwner = viewModelStoreOwner,
        saveableStateRegistry = saveableStateRegistry,
        transitionSettled = transitionSettled,
    )

    // 首帧就带 spec，Host 不会先画一帧空框。
    val entry = remember(host) { host.newDialogEntry().apply { this.spec = spec } }
    SideEffect { entry.spec = spec }
    LaunchedEffect(entry) { host.showDialog(entry) }
    DisposableEffect(host, entry) {
        onDispose { host.removeDialog(entry) }
    }
}
