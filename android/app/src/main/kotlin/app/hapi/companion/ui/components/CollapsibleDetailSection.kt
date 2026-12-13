package app.hapi.companion.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi

/**
 * 可展开／折叠的详情区。
 *
 * **为什么要有这个组件**：工具输出、终端日志、思考过程、原始 JSON 这类内容
 * 默认平铺会把正文淹掉。它们应该折成一行摘要，需要时再展开。
 *
 * **展开动效（M-17）**：容器高度平滑推开，子项按固定节奏从上到下浮现，
 * 左侧导轨竖线跟着子项逐段向下延伸；收起时整条时间线反向退回，末项先走。
 * 子项错峰只动透明度和 10dp 位移，高度动画仍由 `AnimatedVisibility` 负责。
 *
 * **无障碍约定（关键，改之前先读）**：
 * - 折叠头是唯一的可点元素，是标准按钮语义（[Role.Button]），TalkBack 能触摸
 *   探索到、能双击激活，并带「已折叠／已展开」的 `stateDescription`；
 * - 容器**不加** `mergeDescendants`，也不使用 Material3 `Surface`（它内部那个
 *   空 `pointerInput` 会截断触摸探索的悬停命中）；
 * - 展开后，里面每一项仍是各自独立的读屏焦点，朗读顺序 = 视觉顺序；
 * - 折叠只影响视觉，不改变内容本身，也不影响整条消息的复制；
 * - 动效容器不注册语义：导轨是画出来的线，子项不会被多读一遍。
 */
@Composable
internal fun CollapsibleDetailSection(
    title: String,
    itemCount: Int,
    modifier: Modifier = Modifier,
    defaultExpanded: Boolean = false,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable(title) { mutableStateOf(defaultExpanded) }
    val stateLabel = stringResource(
        if (expanded) R.string.detail_section_expanded else R.string.detail_section_collapsed,
    )
    val headerLabel = if (itemCount > 1) "$title · $itemCount" else title
    val motionEnabled = ValueAnimator.areAnimatorsEnabled()
    // 0 = 全部收起，1 = 全部到位。展开/收起共用这一条时间线：
    // 收起时时钟往回走，越靠后的子项越早消失，天然形成反向错峰。
    val revealClock = remember { Animatable(1f) }
    // 首次组合不播放入场：只有用户真正切换开合时才走这条时间线。
    var firstComposition by remember { mutableStateOf(true) }
    LaunchedEffect(expanded, motionEnabled) {
        if (firstComposition) {
            firstComposition = false
            revealClock.snapTo(if (expanded) 1f else 0f)
            return@LaunchedEffect
        }
        if (!motionEnabled) {
            revealClock.snapTo(if (expanded) 1f else 0f)
        } else if (expanded) {
            revealClock.snapTo(0f)
            revealClock.animateTo(1f, Motion.Springs.smooth<Float>())
        } else {
            // 和 AnimatedVisibility 的 shrink 同时结束，卡片不会先空掉再塌。
            revealClock.animateTo(0f, Motion.Springs.smooth<Float>())
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 折叠头原来 32–40dp，要点准很难（2026-11-06）。
                .heightIn(min = 48.dp)
                .clickable { expanded = !expanded }
                .semantics {
                    role = Role.Button
                    contentDescription = headerLabel
                    stateDescription = stateLabel
                }
                .padding(horizontal = 4.dp, vertical = 8.dp)
                .testTag("detail-section-$title"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = (if (expanded) "▾ " else "▸ ") + headerLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // 展开/收起带动画（2026-10-09）：这是全 app 最值得动的一处。
        // 内容有界、一次只有一处，高度动画在这里是安全且必要的。
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = Motion.Springs.smooth<IntSize>()),
            exit = shrinkVertically(animationSpec = Motion.Springs.smooth<IntSize>()),
        ) {
            val railColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
            Box(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                // 连接摘要与子项的层级导轨：高度跟着子项浮现的进度长出来。
                // 它只负责画线，不注册手势/语义。
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .drawBehind {
                            val endY = size.height * revealClock.value
                            if (endY > 0f) {
                                val x = 9.dp.toPx()
                                drawLine(
                                    color = railColor,
                                    start = Offset(x, 0f),
                                    end = Offset(x, endY),
                                    strokeWidth = 1.dp.toPx(),
                                )
                            }
                        },
                )
                PlainSurface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    // 左边留出导轨的位置，卡片本身仍铺满剩余宽度。
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp),
                ) {
                    StaggeredReveal(
                        clock = revealClock,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        content()
                    }
                }
            }
        }
    }
}

private const val DETAIL_STAGGER_FRACTION = 0.16f

/**
 * 子项浮现进度：0=不可见，1=完全到位。
 *
 * 错峰在总时长里按比例分配（每项固定间隔），所以时钟反向走时，
 * 末项先回 0、首项最后回 0——收起不需要另写一套公式。
 */
internal fun detailItemProgress(clock: Float, index: Int, count: Int): Float {
    if (count <= 1) return clock.coerceIn(0f, 1f)
    val safeIndex = index.coerceIn(0, count - 1)
    val stagger = minOf(DETAIL_STAGGER_FRACTION, 0.7f / (count - 1))
    val itemDuration = (1f - stagger * (count - 1)).coerceAtLeast(0.3f)
    return ((clock - safeIndex * stagger) / itemDuration).coerceIn(0f, 1f)
}

/**
 * 逐项错峰容器：不改变 content 的语义结构，只按测量顺序给每项加
 * 透明度 + 10dp 上浮。单子项时退化为整体淡入，与旧行为一致。
 */
@Composable
private fun StaggeredReveal(
    clock: Animatable<Float, AnimationVector1D>,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(
        content = content,
        modifier = modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val spacing = 6.dp.roundToPx()
        val placeables = measurables.map { it.measure(constraints) }
        val width = if (constraints.maxWidth == Constraints.Infinity) {
            placeables.maxOfOrNull { it.width } ?: 0
        } else {
            constraints.maxWidth
        }
        val height = placeables.sumOf { it.height } +
            spacing * (placeables.size - 1).coerceAtLeast(0)
        layout(width, height) {
            var y = 0
            placeables.forEachIndexed { index, placeable ->
                val progress = detailItemProgress(clock.value, index, placeables.size)
                placeable.placeWithLayer(0, y) {
                    alpha = progress
                    translationY = (1f - progress) * 10.dp.toPx()
                }
                y += placeable.height + spacing
            }
        }
    }
}
