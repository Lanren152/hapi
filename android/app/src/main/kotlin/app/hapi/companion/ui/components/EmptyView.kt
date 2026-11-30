package app.hapi.companion.ui.components
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.spacing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * 空 / 未加载 / 出错，共用一种形状（2026-11-04 统一）。
 *
 * ```
 *        ╭────╮
 *        │ ⌕  │      64 圆底，图标 28
 *        ╰────╯
 *      还没有内容      标题 16/600
 *    这里会出现…       一句说明，最宽 300，三级色
 *      [  新建  ]      至多一个按钮
 * ```
 *
 * 规则：只允许**一个**按钮；说明最多两行；整块居中但不铺满屏幕。
 * 之前各页各写一套（13sp 一行灰字、纯文字、带按钮的都有），看着不像同一个 App。
 */
@Composable
fun EmptyView(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.padding(
            horizontal = MaterialTheme.spacing.huge,
            vertical = 56.dp,
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .background(colors.surfaceContainerHigh, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
            textAlign = TextAlign.Center,
        )
        if (message != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.hapi.hint,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 300.dp),
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            // 走全 App 统一的次按钮（2026-11-06）：48 高、圆角跟 radii.block 一套。
            app.hapi.companion.ui.components.HapiSecondaryButton(text = actionLabel, onClick = onAction)
        }
    }
}
