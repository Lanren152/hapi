package app.hapi.companion.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.hapiActionGlow
import app.hapi.companion.ui.theme.radii

/**
 * 底部卡面的动作按钮（2026-12-08，DESIGN §4.8）。
 *
 * 排法按数量分三种：
 * - 1 个：满宽贴底，主操作独自一排；
 * - 2 个：横排等分，左边次要（取消）、右边主要（确认）；标签过长自动退回竖排；
 * - 3 个及以上：竖排整行，自上而下，取消垫底。
 *
 * 视觉与聊天卡里的 [HapiPrimaryButton] / [HapiSecondaryButton] 完全对齐：
 * 同样的圆角 block、labelLarge 字、1dp outline 描边、同样的按压缩放，
 * 两处按钮只差底色强调，改样式只改这一处。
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
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(MaterialTheme.radii.block)
    // 主按钮走主题主色填充，和聊天卡的 HapiPrimaryButton 同一套层次：
    // 强调靠颜色，不靠描边；次要按钮只留一条 1dp 描边。
    val background = when (action.emphasis) {
        SheetActionEmphasis.Secondary -> Color.Transparent
        SheetActionEmphasis.Primary -> if (action.enabled) scheme.primary else scheme.onSurface.copy(alpha = 0.12f)
        SheetActionEmphasis.Destructive ->
            if (action.enabled) scheme.errorContainer else scheme.onSurface.copy(alpha = 0.12f)
    }
    val foreground = when (action.emphasis) {
        SheetActionEmphasis.Secondary -> scheme.onSurface.copy(alpha = if (action.enabled) 1f else 0.38f)
        SheetActionEmphasis.Primary -> if (action.enabled) scheme.onPrimary else scheme.onSurface.copy(alpha = 0.38f)
        SheetActionEmphasis.Destructive ->
            if (action.enabled) scheme.onErrorContainer else scheme.onSurface.copy(alpha = 0.38f)
    }
    // 次要按钮和 HapiSecondaryButton 一样带 1dp 描边，不然只剩一行字，看不出能点。
    val border = if (action.emphasis == SheetActionEmphasis.Secondary) {
        BorderStroke(
            1.dp,
            scheme.outline.copy(alpha = if (action.enabled) 1f else 0.4f),
        )
    } else {
        null
    }
    Box(
        modifier = modifier
            .heightIn(min = minHeight)
            .then(
                if (action.emphasis == SheetActionEmphasis.Primary && action.enabled) {
                    Modifier.hapiActionGlow(scheme.primary, shape)
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(background)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = action.enabled,
                role = Role.Button,
                onClick = action.onClick,
            )
            .hapiPressScale(interactionSource, action.enabled)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = action.label,
            style = MaterialTheme.typography.labelLarge,
            color = foreground,
            maxLines = if (singleLine) 1 else 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
