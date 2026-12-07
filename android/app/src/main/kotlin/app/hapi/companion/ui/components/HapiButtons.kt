package app.hapi.companion.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.hapiActionGlow

/**
 * 三种按钮角色（2026-11-04）。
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
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(MaterialTheme.radii.block),
        contentPadding = ButtonDefaults.ContentPadding,
        modifier = modifier
            .heightIn(min = 48.dp)
            .hapiActionGlow(MaterialTheme.colorScheme.primary, RoundedCornerShape(MaterialTheme.radii.block))
            .hapiPressScale(interactionSource, enabled),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(Modifier.size(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun HapiSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** 破坏性操作用 error 色文字，但底仍然是描边。 */
    contentColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    val interactionSource = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(MaterialTheme.radii.block),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        contentPadding = ButtonDefaults.ContentPadding,
        modifier = modifier.heightIn(min = 48.dp).hapiPressScale(interactionSource, enabled),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = contentColor)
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
    TextButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier.heightIn(min = 48.dp).padding(horizontal = 4.dp)
            .hapiPressScale(interactionSource, enabled),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}
