package app.hapi.companion.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick as semanticsOnClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiActionGlow

/**
 * 「新建」主入口（2026-11-25 抽出；2026-12-14 V2 换成自己的按压层）。
 *
 * 材质与首页悬浮球一致：
 * - 浅色纯白球 / 深色 `surfaceContainerHigh`，深色补 0.5dp 描边
 *   （阴影在暗底不显形，靠亮度差和细线托起来，DESIGN §4）；
 * - 静止 12dp 阴影，按下 6dp（SpringSnappy 过渡，不再瞬间跳）；
 * - 圆形 56dp，或带 [label] 时是同样材质的胶囊（中性面色，不用主色容器）。
 *
 * **为什么不再用 M3 FloatingActionButton（V2 §P0.3）**：M3 Surface 内部写死
 * `ripple()`，外部关不掉；玻璃球上再叠水波，和 8% 按压覆膜打架。
 * 这里用 `clickable(indication = null)` + [hapiPressScale]，按下 0.97、
 * 松开 SpringSnappy、沿球面铺 8% 白。
 *
 * 语义只有一个节点：读屏念 [contentDescription] 并按按钮角色朗读，
 * 可见的图标和文字不再各自成节点。触控区 56dp，达标。
 */
@Composable
fun HapiNewFab(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** 传入后改成扩展胶囊；文字仍使用内容色，强调色只留给真正的动作。 */
    label: String? = null,
    icon: ImageVector = Icons.Default.Add,
    /** 首页主色实心球变体（全屏唯一主色锚点），替代原生 M3 FloatingActionButton。 */
    accent: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    // 与 SessionListScreen 首页 FAB 同一判定：不是看 isDark，而是看画布本身。
    val darkCanvas = colors.background.luminance() < 0.5f
    val container = when {
        accent -> colors.primary
        darkCanvas -> colors.surfaceContainerHigh
        else -> colors.surfaceContainerLowest
    }
    val contentTint = if (accent) colors.onPrimary else colors.onSurface
    val shape: Shape = if (label == null) CircleShape else RoundedCornerShape(percent = 50)
    val spoken = contentDescription
    val click = onClick
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val elevation by animateDpAsState(
        targetValue = if (pressed) 6.dp else 12.dp,
        animationSpec = Motion.Springs.snappy(),
        label = "fab-elevation",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        modifier = modifier
            .hapiPressScale(interaction, glowShape = shape)
            .shadow(elevation, shape, clip = false)
            .background(container, shape)
            .then(
                if (accent && MaterialTheme.hapi.signature != null) {
                    Modifier.border(
                        0.5.dp,
                        MaterialTheme.hapi.signature!!.copy(alpha = 0.45f),
                        shape,
                    )
                } else if (!accent && (darkCanvas || MaterialTheme.hapi.signature != null)) {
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
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .hapiActionGlow(colors.primary, shape)
            .clearAndSetSemantics {
                this.contentDescription = spoken
                role = Role.Button
                semanticsOnClick {
                    click()
                    true
                }
            }
            .then(
                if (label == null) {
                    Modifier.size(56.dp)
                } else {
                    Modifier.heightIn(min = 56.dp).padding(horizontal = 20.dp)
                },
            ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentTint,
            modifier = Modifier.size(24.dp),
        )
        if (label != null) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = contentTint)
        }
    }
}
