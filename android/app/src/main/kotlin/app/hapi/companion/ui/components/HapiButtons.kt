package app.hapi.companion.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.hapiActionGlow
import app.hapi.companion.ui.theme.radii

/**
 * 三种按钮角色（2026-11-04，2026-12-14 V2 重做按压层）。
 *
 * 之前每个页面自己 new `Button` / `OutlinedButton`，高度 40 和 48 混着，
 * 圆角走 M3 默认的胶囊，和卡片的圆角不是一个家族。
 *
 * | 角色 | 用在哪 | 样子 |
 * |---|---|---|
 * | 主按钮 | 一屏只有一个「继续」 | 实心主色，48 高 |
 * | 次按钮 | 拒绝、取消、并列选项 | 描边，48 高 |
 * | 文字按钮 | 弱化入口、弹层里的第三选择 | 无底，44 高 |
 *
 * 高度统一 48（触点达标），圆角 12（和卡片同心），左右内边距 20。
 *
 * **为什么不用 M3 Button（V2 §P0.3）**：M3 的 Surface 内部自己挂 `ripple()`，
 * 外部拿不到开关；水波和全 app 统一的 8% 按压覆膜同时出现，会糊成一团。
 * 这三个角色改用 `clickable(indication = null)` + [hapiPressScale]，
 * 按下 0.97、松开 SpringSnappy、沿按钮形状铺 8% 白——和玻璃胶囊同一套手感。
 * 语义由 `clickable` 自带（role=Button、enabled 状态、合并子节点），不变。
 */
@Composable
fun HapiPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(MaterialTheme.radii.block)
    val colors = MaterialTheme.colorScheme
    val container = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.12f)
    val content = if (enabled) colors.onPrimary else colors.onSurface.copy(alpha = 0.38f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(container, shape)
            .hapiActionGlow(colors.primary, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .hapiPressScale(interactionSource, enabled, glowShape = shape)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = content,
                )
            }
            Text(text, style = MaterialTheme.typography.labelLarge, color = content)
        }
    }
}

@Composable
fun HapiSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** 破坏性操作用 error 色文字，但底仍然是描边。 */
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(MaterialTheme.radii.block)
    val colors = MaterialTheme.colorScheme
    val outline = if (enabled) colors.outline else colors.outline.copy(alpha = 0.4f)
    val textColor = if (enabled) contentColor else contentColor.copy(alpha = 0.38f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .border(BorderStroke(1.dp, outline), shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .hapiPressScale(interactionSource, enabled, glowShape = shape)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = textColor)
    }
}

@Composable
fun HapiTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(MaterialTheme.radii.block)
    val colors = MaterialTheme.colorScheme
    val textColor = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.38f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .hapiPressScale(interactionSource, enabled, glowShape = shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = textColor)
    }
}
