package app.hapi.companion.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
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
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            // 底衬彻底去掉，改给字一圈同色柔光（2026-12-13 曹大人：置顶和今天
            // 下面各有一条阴影）。底衬是画布色矩形，背景有光之后，哪怕渐变起手
            // 全透明，中段 55% 仍是一条平滑的暗带——眼睛照样读成影子。字影跟着
            // 笔画走：不吸顶时看不见，吸顶时内容从字下滚过也压得住。
            shadow = Shadow(
                color = pageColor.copy(alpha = if (dark) 0.92f else 0.85f),
                blurRadius = 6f,
            ),
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = resolvedHorizontalPadding,
                end = resolvedHorizontalPadding,
                top = topPadding,
                bottom = bottomPadding,
            )
            .semantics { heading() },
    )
}
