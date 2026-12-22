package app.hapi.companion.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.HapiGlassBackdrop

/**
 * 胶囊页签（2026-11-03）：一排等宽的胶囊，选中的那颗有一层实心底。
 *
 * 用它替代 M3 的 [androidx.compose.material3.TabRow]。下划线页签和这个 App
 * 的其余部分（微信纸感、圆角卡片、无分割线）不是一套语言，之前聊天记录页
 * 和会话文件页各顶着一排下划线，看着像另一个 App。
 *
 * - 轨道高 48（可见高 48，满足最小触点）。
 * - 选中态用 [MaterialTheme.colorScheme.surface] 实心 + 文字转 onSurface；
 *   未选中透明 + onSurfaceVariant。颜色切换 [Motion.Short]，不做滑块位移
 *   （位移要逐帧量宽度，收益不抵复杂度）。
 * - 整排是一个选择组，读屏会念「已选中」。
 */
@Composable
fun PillTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** 单个胶囊的最小高度；外层轨道高度 = 它 + 上下 [trackVerticalPadding]。 */
    itemMinHeight: Dp = 48.dp,
    /** 可点击区域高度（A-03）；默认与视觉同高，紧凑页签可传 48dp 保持 36dp 视觉。 */
    itemTouchHeight: Dp = itemMinHeight,
    itemVerticalPadding: Dp = 10.dp,
    trackVerticalPadding: Dp = 0.dp,
    labelStyle: TextStyle = MaterialTheme.typography.labelLarge,
) {
    val colors = MaterialTheme.colorScheme
    // 选中滑块（2026-11-06）：浅色用白滑块 + 主色字，和 DESIGN §3 的选中语言一致；
    // 深色没有「白」这一层，改用一层抬高的中性色，避免白块在暗底上刺眼。
    // 直接用 surface 不行：深色里 surface 比轨道还黑，选中的那颗会变成一个洞。
    val thumb = if (MaterialTheme.hapi.isDark) {
        colors.onSurface.copy(alpha = 0.14f)
    } else {
        colors.surfaceContainerLowest
    }
    // V2.1（3.4）：三颗胶囊放进同一条第二档液态玻璃分段槽；纸张家族退回实色轨道。
    // 底板和内容分两层：折射只作用在底板上，页签文字保持平直。
    val glassTrack = MaterialTheme.hapi.glassSurface != null
    val trackShape = remember { RoundedCornerShape(percent = 50) }
    Box(modifier = modifier.fillMaxWidth()) {
        if (glassTrack) {
            HapiGlassBackdrop(
                shape = trackShape,
                lensRadius = 24.dp,
                lensEdge = 7.dp,
                hazeState = LocalHapiPageHazeState.current,
                blurRadius = 20.dp,
                refract = true,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (glassTrack) {
                        Modifier
                    } else {
                        Modifier
                            .clip(trackShape)
                            .background(colors.surfaceContainerHigh)
                    },
                )
                .padding(horizontal = 4.dp, vertical = trackVerticalPadding)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            labels.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                val interactionSource = remember { MutableInteractionSource() }
                // 未选中态使用同色 0 透明度，避免纯白与透明黑（0x00000000）插值发灰。
                val background by animateColorAsState(
                    targetValue = if (selected) thumb else thumb.copy(alpha = 0f),
                    animationSpec = tween(Motion.Quick),
                    label = "pill-tab-bg-$index",
                )
                val foreground by animateColorAsState(
                    targetValue = if (selected) colors.primary else colors.onSurfaceVariant,
                    animationSpec = tween(Motion.Quick),
                    label = "pill-tab-fg-$index",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = itemTouchHeight)
                        .selectable(
                            selected = selected,
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = { if (!selected) onSelect(index) },
                        )
                        .testTag("pill-tab-$index"),
                    contentAlignment = Alignment.Center,
                ) {
                    // 视觉胶囊与触点分层：紧凑形态仍是 36dp，命中区守 48dp（A-03）。
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = itemMinHeight)
                            .hapiPressScale(interactionSource, glowShape = trackShape)
                            .clip(trackShape)
                            .background(background)
                            .padding(horizontal = 8.dp, vertical = itemVerticalPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = labelStyle,
                            fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
                            color = foreground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
