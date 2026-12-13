package app.hapi.companion.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.HapiGlassBackdrop
import app.hapi.companion.ui.theme.radii

/**
 * 全 App 底部浮层的共用入口（2026-11-23；2026-11-28 改根层 Host）。
 *
 * 调用 API 不变：[onDismissRequest]、[modifier]、[sheetState]、[dragHandle]、
 * [opaque]、[content]；新增可选的 [originBounds]（S-34：从触发控件连续形变）。
 *
 * **内部**不再用 [ModalBottomSheet]：它渲染在独立 Dialog 窗口里，底层页面
 * 无法缩放/圆角（M-14）。现在把内容注册给根层的 [HapiOverlayHost]，由 Host
 * 在同一个窗口里画 scrim + 浮层，并按 [originBounds] 决定「从底部滑入」还是
 * 「从矩形形变」。
 *
 * 拖拽关闭（整张浮层可拖）、返回键、IME、安全区、读屏焦点都由 Host 统一处理；
 * 这里保持每次调用点的视觉参数（玻璃/不透明、手柄）不变。
 *
 * 没有 Host 的场合（@Preview、只组合单个组件的测试）回退到旧的 M3 实现，
 * 行为与改造前一致。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HapiModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: HapiSheetState = rememberHapiSheetState(),
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    /**
     * 不透明变体（211）：表单这类要盖住后层内容的浮层用实心 surface 底，
     * 顶圆角 28 与外层一致；手柄、进出场动画、关闭语义保持不变。
     */
    opaque: Boolean = false,
    /** S-34：触发控件在窗口坐标中的矩形；传了就从这个矩形形变到目标尺寸。 */
    originBounds: Rect? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val host = LocalHapiOverlayHost.current
    if (host == null) {
        // 预览/组件级测试：没有根层 Host，退回独立窗口的旧实现。
        LegacyHapiModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            dragHandle = dragHandle,
            opaque = opaque,
            content = content,
        )
        return
    }

    // 页面级 Local：浮层内容实际组合在 Host 位置，这几个要跟着调用点走，
    // 否则 rememberSaveable / 生命周期会落到 Activity 而不是当前导航条目。
    val lifecycleOwner = LocalLifecycleOwner.current
    val viewModelStoreOwner = LocalViewModelStoreOwner.current
    val saveableStateRegistry = LocalSaveableStateRegistry.current
    val transitionSettled = LocalPageTransitionSettled.current

    val entrySpec = HapiOverlaySpec(
        modifier = modifier,
        content = content,
        onDismissRequest = onDismissRequest,
        dragHandle = dragHandle,
        opaque = opaque,
        originBounds = originBounds,
        lifecycleOwner = lifecycleOwner,
        viewModelStoreOwner = viewModelStoreOwner,
        saveableStateRegistry = saveableStateRegistry,
        transitionSettled = transitionSettled,
    )
    // 首帧就把 spec 塞进 entry：DisposableEffect 先于 SideEffect 执行，
    // 否则 Host 会先画一帧空遮罩。
    val entry = remember(host) { host.newEntry().apply { spec = entrySpec } }
    SideEffect { entry.spec = entrySpec }
    DisposableEffect(host, entry) {
        host.attach(entry)
        onDispose { host.detach(entry) }
    }
}

/** 没有根层 Host 时的旧路径：行为、视觉与 2026-11-23 版完全一致。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LegacyHapiModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    dragHandle: @Composable (() -> Unit)?,
    opaque: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val useGlass = !opaque || MaterialTheme.hapi.glassSurface != null
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = rememberModalBottomSheetState(),
        // 玻璃浮层不再靠黑幕压页面：背后要看得见，玻璃才有内容可折射。
        scrimColor = if (useGlass) {
            Color.Black.copy(alpha = if (MaterialTheme.hapi.isDark) 0.26f else 0.32f)
        } else {
            Color.Black.copy(alpha = 0.42f)
        },
        // 不透明变体由 M3 的 Surface 自己铺满整张浮层（含底部导航栏 inset）；
        // 透明容器只在内容层画玻璃，盖不到 inset。
        // 琉璃家族的浮窗统一走玻璃：opaque 只对纸张家族生效。
        containerColor = if (useGlass) Color.Transparent else MaterialTheme.colorScheme.surface,
        // 拖拽手柄挪进内容容器一起铺玻璃；外层 modifier 不能挂视觉——M3 的
        // modifier 作用于弹层根节点，会把整块区域涂成纸面并裁掉内容
        // （2026-11-23 真机白屏事故）。
        dragHandle = null,
        content = {
            val sheetShape = androidx.compose.foundation.shape.RoundedCornerShape(
                topStart = MaterialTheme.radii.sheet,
                topEnd = MaterialTheme.radii.sheet,
            )
            Box(Modifier.fillMaxWidth()) {
                if (MaterialTheme.hapi.glassSurface == null) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                if (opaque) {
                                    MaterialTheme.colorScheme.surface
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                sheetShape,
                            ),
                    )
                } else {
                    // 预览路径没有 Host 的页面采样源，只画半透底板，不做折射。
                    HapiGlassBackdrop(
                        shape = sheetShape,
                        lensRadius = MaterialTheme.radii.sheet,
                        lensEdge = 14.dp,
                        blurRadius = 48.dp,
                        fillScale = 0.88f,
                    )
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    // M3 的手柄槽默认横向居中；挪进内容 Column 后要自己套居中容器，
                    // 否则 Column 的 Start 对齐会把 32dp 手柄顶到左边（2026-11-23 真机）。
                    dragHandle?.let { handle ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp, bottom = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) { handle() }
                    }
                    content()
                }
            }
        },
    )
}
