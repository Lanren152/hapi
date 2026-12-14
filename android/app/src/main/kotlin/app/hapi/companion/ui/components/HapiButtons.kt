package app.hapi.companion.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.hapi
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
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val cornerDp = MaterialTheme.radii.block
    val shape = RoundedCornerShape(cornerDp)
    val colors = MaterialTheme.colorScheme
    val container = if (enabled) containerColor else colors.onSurface.copy(alpha = 0.12f)
    val content = if (enabled) contentColor else colors.onSurface.copy(alpha = 0.38f)
    val isGlass = MaterialTheme.hapi.glassSurface != null
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(container, shape)
            .then(
                if (enabled && isGlass) {
                    // 玉质感主按钮：保留实心底色保证 4.5:1+ 对比度，仅叠极轻纵向受光与顶沿高光边。
                    Modifier.drawWithContent {
                        val r = cornerDp.toPx()
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.12f),
                                0.55f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.08f),
                            ),
                            cornerRadius = CornerRadius(r, r),
                        )
                        drawContent()
                        val stroke = 0.75.dp.toPx()
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.30f),
                                0.5f to Color.White.copy(alpha = 0.06f),
                                1f to Color.Transparent,
                            ),
                            topLeft = Offset(stroke / 2f, stroke / 2f),
                            size = Size(size.width - stroke, size.height - stroke),
                            cornerRadius = CornerRadius(r - stroke / 2f, r - stroke / 2f),
                            style = Stroke(width = stroke),
                        )
                    }
                } else {
                    Modifier
                },
            )
            .hapiActionGlow(containerColor, shape)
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
    /** 破坏性操作用 error 色文字，但底仍然是轻玻璃/描边。 */
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val cornerDp = MaterialTheme.radii.block
    val shape = RoundedCornerShape(cornerDp)
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val isGlass = MaterialTheme.hapi.glassSurface != null
    val outline = if (enabled) colors.outline else colors.outline.copy(alpha = 0.4f)
    val textColor = if (enabled) contentColor else contentColor.copy(alpha = 0.38f)
    val glassFill = when {
        !isGlass -> Color.Transparent
        !enabled -> colors.onSurface.copy(alpha = 0.04f)
        isDark -> colors.surfaceContainerHigh.copy(alpha = 0.56f)
        else -> Color.White.copy(alpha = 0.64f)
    }
    val rimBrush = if (isGlass) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (enabled) (if (isDark) 0.24f else 0.75f) else 0.10f),
            1f to outline.copy(alpha = if (enabled) (if (isDark) 0.45f else 0.35f) else 0.20f),
        )
    } else {
        null
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .then(if (isGlass) Modifier.background(glassFill, shape) else Modifier)
            .then(
                if (rimBrush != null) {
                    Modifier.border(BorderStroke(0.75.dp, rimBrush), shape)
                } else {
                    Modifier.border(BorderStroke(1.dp, outline), shape)
                },
            )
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

/**
 * M3 兼容签名的文字按钮（V2 §P0.3 收尾，2026-12-14）。
 *
 * 之前的「没做到」：M3 `TextButton` 在内部 `Surface` 里写死 `ripple()`，
 * 外部拿不到开关，玻璃对话框和菜单上的水波和 8% 按压覆膜打架。
 * 这个重载与 M3 参数一一对应（colors / contentPadding / shape / interactionSource
 * 都收），调用点只改名字；外观按 M3 文字按钮的量走：
 * 最小 58×40 + 48dp 触控扩边、labelLarge、内容居中。
 *
 * 按压：无 ripple，0.97 缩放 + 8% 覆膜（和 [HapiPrimaryButton] 同一套）。
 * 语义由 `clickable` 自带（role=Button、合并子节点）。
 */
@Composable
fun HapiTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.textShape,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    // M3 文字按钮的默认色：primary；禁用降到 onSurface 38%。
    val contentColor = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .sizeIn(minWidth = ButtonDefaults.MinWidth, minHeight = ButtonDefaults.MinHeight)
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .hapiPressScale(interaction, enabled, glowShape = shape)
            .padding(contentPadding),
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    content = content,
                )
            }
        }
    }
}

/**
 * 菜单项（V2 §P0.3 收尾，2026-12-14）：替代 M3 `DropdownMenuItem`。
 *
 * 同一个理由：M3 菜单行内部写死 ripple。菜单现在画在玻璃面上（窗口内、Haze
 * 真模糊），水波会顶掉统一按压语言。这里重写行本身：
 * - 布局对齐 M3：最小高 48dp、左右 12dp、图标 24dp、图标与文字间距 12dp；
 * - 文字 bodyLarge，颜色走 `MenuDefaults.itemColors()`，禁用态自动变淡；
 * - 按压 0.985 + 8% 白覆膜，沿 8dp 圆角裁切（菜单卡片内缩一圈，不会顶到边）；
 * - 语义 role = MenuItem，子节点合并，读屏一次读完「图标 + 文字」。
 */
@Composable
fun HapiMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    contentPadding: PaddingValues = MenuDefaults.DropdownMenuItemContentPadding,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(MaterialTheme.radii.small)
    val colors = MaterialTheme.colorScheme
    val textColor = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f)
    val iconColor = if (enabled) colors.onSurfaceVariant else colors.onSurfaceVariant.copy(alpha = 0.38f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .hapiPressScale(
                interaction,
                enabled,
                pressedScale = HAPI_PRESS_SCALE_LARGE,
                glowShape = shape,
            )
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalContentColor provides iconColor) { leadingIcon() }
            }
            Spacer(Modifier.width(12.dp))
        }
        Box(Modifier.weight(1f)) {
            CompositionLocalProvider(LocalContentColor provides textColor) {
                ProvideTextStyle(MaterialTheme.typography.bodyLarge) { text() }
            }
        }
        if (trailingIcon != null) {
            Spacer(Modifier.width(12.dp))
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalContentColor provides iconColor) { trailingIcon() }
            }
        }
    }
}
