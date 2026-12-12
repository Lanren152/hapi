package app.hapi.companion.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick as semanticsOnClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiActionGlow

/**
 * 「新建」主入口（2026-11-25 抽出）。材质与首页悬浮球一致：
 *
 * - 浅色纯白球 / 深色 `surfaceContainerHigh`，深色补 0.5dp 描边
 *   （阴影在暗底不显形，靠亮度差和细线托起来，DESIGN §4）；
 * - 12dp 静止阴影，按下 6dp；
 * - 圆形 56dp，或带 [label] 时是同样材质的胶囊（中性面色，不用主色容器）。
 *
 * 语义只有一个节点：读屏念 [contentDescription] 并按按钮角色朗读，
 * 可见的图标和文字不再各自成节点。触控区不小于 48dp。
 */
@Composable
fun HapiNewFab(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** 传入后改成扩展胶囊；文字仍使用内容色，强调色只留给真正的动作。 */
    label: String? = null,
    icon: ImageVector = Icons.Default.Add,
) {
    val colors = MaterialTheme.colorScheme
    // 与 SessionListScreen 首页 FAB 同一判定：不是看 isDark，而是看画布本身。
    val darkCanvas = colors.background.luminance() < 0.5f
    val container = if (darkCanvas) colors.surfaceContainerHigh else colors.surfaceContainerLowest
    val shape: Shape = if (label == null) CircleShape else RoundedCornerShape(percent = 50)
    val elevation = FloatingActionButtonDefaults.elevation(
        defaultElevation = 12.dp,
        pressedElevation = 6.dp,
    )
    val spoken = contentDescription
    val click = onClick
    val interaction = remember { MutableInteractionSource() }
    val fabModifier = modifier
        .then(
            if (darkCanvas || MaterialTheme.hapi.signature != null) {
                Modifier.border(
                    0.5.dp,
                    MaterialTheme.hapi.signature?.copy(alpha = 0.45f)
                        ?: colors.outlineVariant,
                    shape,
                )
            } else {
                Modifier
            },
        )
        // 按下缩到 0.96 再弹回：玻璃球的手感，减弱动效时自动停。
        .hapiPressScale(interaction)
        .hapiActionGlow(colors.primary, shape)
        .clearAndSetSemantics {
            this.contentDescription = spoken
            role = Role.Button
            semanticsOnClick {
                click()
                true
            }
        }

    if (label == null) {
        FloatingActionButton(
            onClick = onClick,
            modifier = fabModifier,
            shape = shape,
            containerColor = container,
            contentColor = colors.onSurface,
            elevation = elevation,
            interactionSource = interaction,
        ) {
            Icon(icon, contentDescription = null)
        }
    } else {
        ExtendedFloatingActionButton(
            text = { Text(label, style = MaterialTheme.typography.labelLarge) },
            icon = { Icon(icon, contentDescription = null) },
            onClick = onClick,
            modifier = fabModifier,
            shape = shape,
            containerColor = container,
            contentColor = colors.onSurface,
            elevation = elevation,
            interactionSource = interaction,
        )
    }
}
