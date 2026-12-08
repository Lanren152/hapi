package app.hapi.companion.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.radii

/**
 * 底部卡面的动作按钮（2026-12-08，DESIGN §4.8）。
 *
 * 排法按数量分三种：
 * - 1 个：满宽贴底，主操作独自一排；
 * - 2 个：横排等分，左边次要（取消）、右边主要（确认）；标签过长自动退回竖排；
 * - 3 个及以上：竖排整行，自上而下，取消垫底。
 *
 * 颜色只承担主次：次要无底，主要浅实底，破坏性用 errorContainer。
 */
@Immutable
data class SheetAction(
    val label: String,
    val emphasis: SheetActionEmphasis = SheetActionEmphasis.Primary,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

enum class SheetActionEmphasis { Secondary, Primary, Destructive }

/** 横排一格放不下就退回竖排：中文按 6 个字、其余按 12 个字符封顶。 */
private fun SheetAction.fitsInPair(): Boolean {
    val cjk = label.count { it.code in 0x4E00..0x9FFF }
    return cjk <= 6 && label.length <= 12
}

@Composable
fun SheetActionGroup(actions: List<SheetAction>, modifier: Modifier = Modifier) {
    if (actions.isEmpty()) return
    if (actions.size == 2 && actions.all { it.fitsInPair() }) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            actions.forEach { action ->
                SheetActionButton(
                    action = action,
                    modifier = Modifier.weight(1f),
                    minHeight = 48.dp,
                    singleLine = true,
                )
            }
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            actions.forEach { action ->
                SheetActionButton(
                    action = action,
                    modifier = Modifier.fillMaxWidth(),
                    minHeight = 52.dp,
                    singleLine = false,
                )
            }
        }
    }
}

@Composable
private fun SheetActionButton(
    action: SheetAction,
    modifier: Modifier,
    minHeight: Dp,
    singleLine: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val background = when (action.emphasis) {
        SheetActionEmphasis.Secondary -> Color.Transparent
        SheetActionEmphasis.Primary -> scheme.surfaceContainerHigh
        SheetActionEmphasis.Destructive -> scheme.errorContainer
    }
    val foreground = when (action.emphasis) {
        SheetActionEmphasis.Secondary -> scheme.onSurfaceVariant
        SheetActionEmphasis.Primary -> scheme.onSurface
        SheetActionEmphasis.Destructive -> scheme.onErrorContainer
    }
    val shape = RoundedCornerShape(MaterialTheme.radii.small)
    Box(
        modifier = modifier
            .heightIn(min = minHeight)
            .clip(shape)
            .background(background)
            .clickable(enabled = action.enabled, role = Role.Button, onClick = action.onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = action.label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (action.enabled) foreground else foreground.copy(alpha = 0.45f),
            maxLines = if (singleLine) 1 else 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
