package app.hapi.companion.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hapi.companion.ui.theme.spacing

/**
 * 列表分组头（2026-11-28）：会话列表的「今天 / 昨天」和日程的「本周 / 更晚」
 * 共用同一套字号、字重和颜色，只让左右内边距跟着各自页面的行首对齐。
 *
 * 13sp / SemiBold 是两页对齐后的取值：12sp Medium 在浅色纸上偏灰偏小，
 * 14sp 又会把分组做得比行标题更抢眼。
 */
@Composable
fun HapiListGroupHeader(
    text: String,
    modifier: Modifier = Modifier,
    /** 与会话行首对齐：会话列表 20dp，日程卡片 16dp；null = spacing.xxl。 */
    horizontalPadding: Dp? = null,
    /** 吸顶头不要加大上边距，否则钉在顶栏下方会多出一块空。 */
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 8.dp,
    pageColor: Color = MaterialTheme.colorScheme.background,
) {
    val resolvedHorizontalPadding = horizontalPadding ?: MaterialTheme.spacing.xxl
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            // 顶部淡遮罩、底部化开（2026-11-28）。2026-12-13 曹大人：首页到处
            // 像压着向下的阴影，脏。根子在渐变顶上 90% 实底：背景有了光斑后，
            // 分组头是一刀切下去的深色矩形。改成从全透明起、中段才起雾、
            // 底边化开——没有硬边，光能穿过去，滚动时字仍压得住。
            .background(
                Brush.verticalGradient(
                    0f to pageColor.copy(alpha = 0f),
                    0.5f to pageColor.copy(alpha = 0.55f),
                    1f to pageColor.copy(alpha = 0f),
                ),
            )
            .padding(
                start = resolvedHorizontalPadding,
                end = resolvedHorizontalPadding,
                top = topPadding,
                bottom = bottomPadding,
            )
            .semantics { heading() },
    )
}
