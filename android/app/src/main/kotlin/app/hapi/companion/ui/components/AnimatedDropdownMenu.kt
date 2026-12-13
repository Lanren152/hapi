package app.hapi.companion.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measured
import androidx.compose.ui.layout.VerticalAlignmentLine
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapiLitRim
import app.hapi.companion.ui.theme.hapiMenuSurfaceColor
import app.hapi.companion.ui.theme.radii
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

internal const val DROPDOWN_STAGGER_MILLIS = 60
internal const val DROPDOWN_STAGGER_TOTAL_MILLIS = 400
/** 退场必须短于页面横推（300ms），否则菜单会跟着旧页滑到新页上。 */
private const val DROPDOWN_EXIT_MILLIS = 80
private const val DROPDOWN_STAGGER_FRACTION = 0.15f

internal fun dropdownStaggerDelayMillis(index: Int, reducedMotion: Boolean): Int =
    if (reducedMotion) 0 else index.coerceAtLeast(0) * DROPDOWN_STAGGER_MILLIS

/** 0=不可见，1=完全抵达；退场时末项先走，形成反向错峰。 */
internal fun dropdownItemProgress(
    clock: Float,
    index: Int,
    count: Int,
    entering: Boolean,
): Float {
    if (count <= 0) return if (entering) clock else 1f - clock
    val safeIndex = index.coerceIn(0, count - 1)
    val stagger = if (count > 1) {
        minOf(DROPDOWN_STAGGER_FRACTION, 0.75f / (count - 1))
    } else {
        0f
    }
    val itemDuration = (1f - stagger * (count - 1)).coerceAtLeast(0.25f)
    return if (entering) {
        ((clock - safeIndex * stagger) / itemDuration).coerceIn(0f, 1f)
    } else {
        val reverseDelay = (count - 1 - safeIndex) * stagger
        1f - (((1f - clock) - reverseDelay) / itemDuration).coerceIn(0f, 1f)
    }
}

/** 下拉动作项没有 weight/align 用法；保留 ColumnScope 调用形态，由 Layout 逐项绘制。 */
private object DropdownColumnScope : ColumnScope {
    override fun Modifier.weight(weight: Float, fill: Boolean): Modifier = this

    override fun Modifier.align(alignment: Alignment.Horizontal): Modifier = this

    override fun Modifier.alignBy(alignmentLineBlock: (Measured) -> Int): Modifier = this

    override fun Modifier.alignBy(alignmentLine: VerticalAlignmentLine): Modifier = this
}

/**
 * 触发控件的窗口矩形：把 [modifier] 挂在按钮（或它外层 Box）上，
 * 打开菜单时把 [bounds] 传给 [HapiDropdownMenu] 的 `anchor`。
 */
@Stable
class HapiMenuAnchorState {
    var bounds by mutableStateOf<Rect?>(null)
        private set

    val modifier: Modifier
        get() = Modifier.onGloballyPositioned { bounds = it.boundsInWindow() }
}

@Composable
fun rememberHapiMenuAnchor(): HapiMenuAnchorState = remember { HapiMenuAnchorState() }

/**
 * 下拉菜单（2026-12-07 改窗口内绘制）。
 *
 * 传了 [anchor]（触发控件在窗口坐标里的矩形）且处在根层 Host 里时，菜单直接
 * 组合进 Host：和底部浮层同一窗口、同一套 spatial 动画，磨砂由 Haze 采样
 * 整页——不再等 Popup 建窗，也不再有快照模糊。页面其余部分保持清晰。
 *
 * [anchorAtEnd] 控制缩放原点与贴边方向：true = 菜单右缘对齐控件右缘（右侧
 * overflow/聊天/权限菜单），false = 左缘对齐（左侧 hub 菜单）。
 *
 * 没有 Host 或没给 anchor（@Preview、组件测试）时退回独立 Popup 的旧实现。
 */
@Composable
fun HapiDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    anchorAtEnd: Boolean = true,
    anchor: Rect? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val host = LocalHapiOverlayHost.current
    if (host != null && anchor != null) {
        InWindowDropdownMenu(
            host = host,
            expanded = expanded,
            anchor = anchor,
            anchorAtEnd = anchorAtEnd,
            onDismissRequest = onDismissRequest,
            content = content,
        )
        return
    }
    LegacyDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        anchorAtEnd = anchorAtEnd,
        content = content,
    )
}

/**
 * 窗口内菜单：把内容注册给 Host，由 Host 在位（贴锚点、翻转、夹边、滚动）。
 * 入场/退场只有一条 progress（[HapiMenuEntry.progress]），由 Host 统一驱动。
 */
@Composable
private fun InWindowDropdownMenu(
    host: HapiOverlayHostState,
    expanded: Boolean,
    anchor: Rect,
    anchorAtEnd: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrim = LocalHapiMenuScrim.current
    val scrimToken = remember { Any() }
    LaunchedEffect(expanded, scrim) {
        if (scrim == null) return@LaunchedEffect
        if (expanded) scrim.show(scrimToken, onDismissRequest) else scrim.hide(scrimToken)
    }
    DisposableEffect(scrim, scrimToken) {
        onDispose { scrim?.hide(scrimToken) }
    }

    // 菜单内容组合在 Host 位置；rememberSaveable / 生命周期仍跟调用点。
    val lifecycleOwner = LocalLifecycleOwner.current
    val viewModelStoreOwner = LocalViewModelStoreOwner.current
    val saveableStateRegistry = LocalSaveableStateRegistry.current
    val transitionSettled = LocalPageTransitionSettled.current

    val spec = HapiMenuSpec(
        anchor = anchor,
        anchorAtEnd = anchorAtEnd,
        onDismiss = onDismissRequest,
        content = content,
        lifecycleOwner = lifecycleOwner,
        viewModelStoreOwner = viewModelStoreOwner,
        saveableStateRegistry = saveableStateRegistry,
        transitionSettled = transitionSettled,
    )
    // 首帧就带 spec，避免 Host 先画一帧空菜单。
    val entry = remember(host) { host.newMenuEntry().apply { this.spec = spec } }
    SideEffect { entry.spec = spec }
    LaunchedEffect(entry, expanded) {
        if (expanded) host.showMenu(entry) else host.hideMenu(entry)
    }
    DisposableEffect(host, entry) {
        onDispose { host.removeMenu(entry) }
    }
}

/** 没有 Host 时的旧路径：独立 Popup 窗口 + 快照磨砂，行为保持改造前一致。 */
@Composable
private fun LegacyDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    anchorAtEnd: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    var popupVisible by remember { mutableStateOf(expanded) }
    var outsideDismiss by remember { mutableStateOf(false) }
    val motionEnabled = ValueAnimator.areAnimatorsEnabled()
    // 单一进度：和底部浮层同一套 spatial 曲线，入场/退场只跑一条时间线。
    val progress = remember { Animatable(if (expanded) 1f else 0f) }
    val scrim = LocalHapiMenuScrim.current
    val scrimToken = remember { Any() }

    LaunchedEffect(expanded, scrim) {
        if (scrim == null) return@LaunchedEffect
        if (expanded) {
            scrim.show(scrimToken) {
                outsideDismiss = true
                onDismissRequest()
            }
        } else {
            scrim.hide(scrimToken)
        }
    }
    DisposableEffect(scrim, scrimToken) {
        onDispose { scrim?.hide(scrimToken) }
    }

    LaunchedEffect(expanded, motionEnabled) {
        if (expanded) {
            if (!motionEnabled) {
                progress.snapTo(1f)
                popupVisible = true
                return@LaunchedEffect
            }
            if (popupVisible) {
                progress.animateTo(1f, Motion.Springs.snappy<Float>())
            } else {
                // 首次展开：窗口先落在 0.94/透明，等 Popup 首帧再起跑，
                // 否则窗口创建会吃掉入场的前半段。
                progress.snapTo(0f)
                popupVisible = true
            }
        } else {
            if (!popupVisible) return@LaunchedEffect
            // 点菜单项会立刻关：父页同时在横推，多留一帧就会压在目标页上。
            // 点空白/返回键关的才播退场。
            if (motionEnabled && outsideDismiss) {
                progress.animateTo(0f, Motion.effects<Float>(Motion.Quick))
            }
            popupVisible = false
            progress.snapTo(1f)
            outsideDismiss = false
        }
    }
    if (!popupVisible) return
    val menuShape = RoundedCornerShape(MaterialTheme.radii.card)
    DropdownMenu(
        expanded = true,
        onDismissRequest = {
            outsideDismiss = true
            if (expanded) onDismissRequest()
        },
        modifier = modifier
            .graphicsLayer {
                val p = progress.value
                alpha = p
                // V2 统一：进场 0.92→1（SpringSnappy），退场落到 0.94。
                val start = if (expanded) 0.92f else 0.94f
                scaleX = start + (1f - start) * p
                scaleY = start + (1f - start) * p
                transformOrigin = TransformOrigin(if (anchorAtEnd) 1f else 0f, 0f)
            }
            // 玻璃只铺在菜单自己的矩形里：快照裁切 + RenderEffect 模糊，
            // 页面其余部分保持清晰。
            .hapiMenuFrost(
                radius = MaterialTheme.radii.card,
                tint = hapiMenuSurfaceColor(),
                dark = MaterialTheme.colorScheme.background.luminance() < 0.5f,
            )
            // 沿口跟着天光转（2026-12-14）：外置菜单原来没有沿口，平得像张贴纸。
            .hapiLitRim(menuShape),
        // 底色交给 hapiMenuFrost 自己画，Surface 保持透明。
        containerColor = Color.Transparent,
        shape = menuShape,
        tonalElevation = 0.dp,
        shadowElevation = 12.dp,
        border = null,
    ) {
        // 首次挂窗后补齐入场（原点由 anchorAtEnd 决定）。放在 Popup 内容里，
        // 才能避开窗口创建把动画时间吃掉的问题。
        LaunchedEffect(Unit) {
            if (!motionEnabled) {
                progress.snapTo(1f)
            } else if (progress.value < 1f) {
                withFrameNanos { }
                progress.animateTo(1f, Motion.Springs.snappy<Float>())
            }
        }
        Column { content() }
    }

}

/**
 * 菜单触发图标：收起时显示传入图标，展开时旋转 90° 换成叉。
 * 减弱动效时直接切换，不缩放不旋转。
 */
@Composable
fun HapiMenuIcon(
    expanded: Boolean,
    collapsedIcon: ImageVector,
    collapsedDescription: String,
    expandedDescription: String,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val motionEnabled = ValueAnimator.areAnimatorsEnabled()
    // V2.1 图标基因：展开后的叉换成 1.5dp 描边版；收起图标由调用方给，
    // 统一用 ImageVector.vectorResource 的描边资源即可保持同一线宽。
    val opened = painterResource(R.drawable.ic_close_stroke)
    val collapsed = rememberVectorPainter(collapsedIcon)
    if (!motionEnabled) {
        Icon(
            painter = if (expanded) opened else collapsed,
            contentDescription = if (expanded) expandedDescription else collapsedDescription,
            modifier = modifier,
            tint = tint,
        )
        return
    }
    AnimatedContent(
        targetState = expanded,
        modifier = modifier,
        transitionSpec = {
            (fadeIn(Motion.effects(Motion.Quick)) + scaleIn(
                initialScale = 0.72f,
                animationSpec = Motion.Springs.snappy<Float>(),
            )).togetherWith(
                fadeOut(Motion.effects(Motion.Quick)) + scaleOut(
                    targetScale = 0.72f,
                    animationSpec = Motion.Springs.snappy<Float>(),
                ),
            )
        },
        label = "hapi-menu-icon",
    ) { open ->
        Icon(
            painter = if (open) opened else collapsed,
            contentDescription = if (open) expandedDescription else collapsedDescription,
            tint = tint,
            modifier = Modifier.graphicsLayer {
                rotationZ = if (open) 90f else 0f
            },
        )
    }
}

@Composable
private fun StaggeredDropdownItems(
    clock: Animatable<Float, AnimationVector1D>,
    entering: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    Layout(
        content = { DropdownColumnScope.content() },
        measurePolicy = { measurables, constraints ->
            val placeables = measurables.map { it.measure(constraints) }
            val width = placeables.maxOfOrNull { it.width } ?: 0
            val height = placeables.sumOf { it.height }
            layout(width, height) {
                var y = 0
                placeables.forEachIndexed { index, placeable ->
                    placeable.placeWithLayer(x = 0, y = y) {
                        val progress = dropdownItemProgress(clock.value, index, placeables.size, entering)
                        alpha = progress
                        translationY = (1f - progress) * 8.dp.toPx()
                    }
                    y += placeable.height
                }
            }
        },
    )
}
