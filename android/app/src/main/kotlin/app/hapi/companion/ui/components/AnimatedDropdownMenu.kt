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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measured
import androidx.compose.ui.layout.VerticalAlignmentLine
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.companion.ui.theme.radii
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
 * 带整窗退场与动作项错峰的下拉菜单。
 *
 * 逻辑打开和 Popup 存在分开：关闭时先让末项→首项反向错峰淡出上移，再撤窗。
 * 入场从 [anchorAtEnd] 指定的锚点开始，每项间隔 60ms、淡入 + 8dp 位移；
 * 系统减弱动效时直接显隐。
 *
 * [anchorAtEnd] 控制缩放原点：默认 true = 菜单右上角（右侧 overflow/聊天/权限菜单），
 * false = 左上角（左侧 navigationIcon 的 hub 菜单），让菜单从触发图标那一侧长出。
 */
@Composable
fun HapiDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    anchorAtEnd: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    var popupVisible by remember { mutableStateOf(expanded) }
    val motionEnabled = ValueAnimator.areAnimatorsEnabled()
    val exitAlpha = remember { Animatable(1f) }
    val exitScale = remember { Animatable(1f) }
    val itemClock = remember { Animatable(if (expanded) 1f else 0f) }
    val scrim = LocalHapiMenuScrim.current
    val scrimToken = remember { Any() }

    LaunchedEffect(expanded, scrim) {
        if (scrim == null) return@LaunchedEffect
        if (expanded) scrim.show(scrimToken, onDismissRequest) else scrim.hide(scrimToken)
    }
    DisposableEffect(scrim, scrimToken) {
        onDispose { scrim?.hide(scrimToken) }
    }

    LaunchedEffect(expanded, motionEnabled) {
        if (expanded) {
            if (!motionEnabled) {
                exitAlpha.snapTo(1f)
                exitScale.snapTo(1f)
                itemClock.snapTo(1f)
                popupVisible = true
                return@LaunchedEffect
            }
            if (popupVisible) {
                coroutineScope {
                    launch { exitAlpha.animateTo(1f, Motion.effects(Motion.Quick)) }
                    launch { exitScale.animateTo(1f, Motion.spatialIn(Motion.Quick)) }
                    launch { itemClock.animateTo(1f, Motion.effects(DROPDOWN_STAGGER_TOTAL_MILLIS)) }
                }
            } else {
                // 首次展开：先把窗口落在 0.94/透明，真正的入场动画在 Popup
                // 内容首帧后启动（见下方 LaunchedEffect）——窗口创建本身可能
                // 超过 160ms，在这里起跑的话真机上根本看不到「从锚点长出」。
                exitAlpha.snapTo(0f)
                exitScale.snapTo(0.94f)
                itemClock.snapTo(0f)
                popupVisible = true
                coroutineScope {
                    launch { itemClock.animateTo(1f, Motion.effects(DROPDOWN_STAGGER_TOTAL_MILLIS)) }
                }
            }
        } else {
            if (!popupVisible) return@LaunchedEffect
            // 菜单项的退场不播动画：点击导航时父页还在横推，Popup 多留一帧
            // 就会变成一块空白圆角卡片压在目标页上（236 真机实测）。
            popupVisible = false
            exitAlpha.snapTo(1f)
            exitScale.snapTo(1f)
            itemClock.snapTo(0f)
        }
    }
    if (!popupVisible) return
    DropdownMenu(
        expanded = true,
        onDismissRequest = { if (expanded) onDismissRequest() },
        modifier = modifier.graphicsLayer {
            alpha = exitAlpha.value
            scaleX = exitScale.value
            scaleY = exitScale.value
            transformOrigin = TransformOrigin(if (anchorAtEnd) 1f else 0f, 0f)
        },
        // 菜单浮在内容之上，后面一直在变；用高不透明中性底 + 银白细边，
        // 不套底部弹层的 faux glass，避免文字透底。
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(MaterialTheme.radii.card),
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
        border = hapiCardBorder(),
    ) {
        // 首次挂窗后从这里补齐整窗的入场（原点由 anchorAtEnd 决定）。
        // 放在 Popup 内容里，才能避开窗口创建把 160ms 动画吃掉的问题。
        LaunchedEffect(Unit) {
            if (!motionEnabled) {
                exitAlpha.snapTo(1f)
                exitScale.snapTo(1f)
            } else if (exitAlpha.value < 1f || exitScale.value < 1f) {
                withFrameNanos { }
                coroutineScope {
                    launch { exitAlpha.animateTo(1f, Motion.effects(Motion.Quick)) }
                    launch { exitScale.animateTo(1f, Motion.spatialIn(Motion.Quick)) }
                }
            }
        }
        StaggeredDropdownItems(
            clock = itemClock,
            entering = expanded,
            content = content,
        )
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
    if (!motionEnabled) {
        Icon(
            imageVector = if (expanded) Icons.Filled.Close else collapsedIcon,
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
                animationSpec = Motion.spatialIn(Motion.Quick),
            )).togetherWith(
                fadeOut(Motion.effects(Motion.Quick)) + scaleOut(
                    targetScale = 0.72f,
                    animationSpec = Motion.spatialOut(Motion.Quick),
                ),
            )
        },
        label = "hapi-menu-icon",
    ) { open ->
        Icon(
            imageVector = if (open) Icons.Filled.Close else collapsedIcon,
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
