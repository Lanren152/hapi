package app.hapi.companion.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick as semanticsOnClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.radii

/**
 * 日历的一天（2026-11-25）。
 *
 * 选中语言按 DESIGN §3，不铺 35% 底色：
 *
 * - **选中**：主色实心圆 + `onPrimary` 数字；
 * - **今天（未选中）**：主色细描边圆 + 主色数字；
 * - **有任务**：[taskTone] 非空时在底部画一个 2dp 小点，颜色跟语义档位走；
 * - 未选中、无任务时完全透明。
 *
 * 选中态只保留一个视觉信号，避免“今天”圆和“选中”外框同时出现。
 *
 * 整格是一个读屏节点：[contentDescription] 应是一句完整的话（含日期、星期、
 * 任务数量等），不传时退化成「日期 + 星期」。触控高度默认 64dp。
 */
@Composable
fun HapiCalendarDay(
    dayOfMonth: String,
    weekdayLabel: String,
    selected: Boolean,
    today: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    taskTone: HapiTone? = null,
    contentDescription: String? = null,
    minHeight: Dp = 64.dp,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(MaterialTheme.radii.block)
    val spoken = contentDescription ?: "$dayOfMonth $weekdayLabel"
    val click = onClick
    Column(
        modifier = modifier
            .clip(shape)
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = onClick,
            )
            .heightIn(min = minHeight)
            .padding(vertical = 4.dp)
            .clearAndSetSemantics {
                this.contentDescription = spoken
                this.selected = selected
                role = Role.Tab
                semanticsOnClick {
                    click()
                    true
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .then(
                    when {
                        selected -> Modifier.background(colors.primary, CircleShape)
                        today -> Modifier.border(1.dp, colors.primary, CircleShape)
                        else -> Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = dayOfMonth,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected || today) FontWeight.SemiBold else null,
                color = when {
                    selected -> colors.onPrimary
                    today -> colors.primary
                    else -> colors.onSurface
                },
            )
        }
        Text(
            text = weekdayLabel,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) colors.primary else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (taskTone != null) {
            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .size(2.dp)
                    .background(taskTone.indicatorColor(), CircleShape),
            )
        }
    }
}
