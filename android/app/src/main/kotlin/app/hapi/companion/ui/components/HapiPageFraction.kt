package app.hapi.companion.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hapi.companion.R
import app.hapi.companion.ui.theme.HapiTypography
import app.hapi.companion.ui.theme.hapi

/**
 * 叠卡式内容共用的「几分之几」页码（2026-12-30）。
 *
 * 图片堆叠与子会话回执册都按时间从旧到新排列，最新一张停在 N / N。
 * 图片用右上角小徽标，回执册用书页式大页码；两处共用等宽数字和同一套顺序，
 * 只按承载物调整字号与容器。
 */

/** 图片右上角的深色半透明页码胶囊；共 1 张时不显示，读屏由外层统一播报。 */
@Composable
fun HapiPageFractionBadge(
    current: Int,
    total: Int,
    modifier: Modifier = Modifier,
) {
    if (total <= 1) return
    val safeCurrent = current.coerceIn(1, total)
    val shape = RoundedCornerShape(999.dp)
    PlainSurface(
        color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.58f),
        contentColor = Color.White,
        shape = shape,
        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.16f)),
        modifier = modifier.clearAndSetSemantics {},
    ) {
        Text(
            text = stringResource(R.string.image_page_indicator, safeCurrent, total),
            style = with(HapiTypography) { mono(size = 13.sp, lineHeight = 16.sp).tabular() },
            color = Color.White,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/** 回执册右侧的书页页码：分子大、总数小一号，等宽数字不随翻页抖动。 */
@Composable
fun HapiPageFractionFolio(
    current: Int,
    total: Int,
    modifier: Modifier = Modifier,
) {
    val safeTotal = total.coerceAtLeast(1)
    val safeCurrent = current.coerceIn(1, safeTotal)
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = safeCurrent.toString(),
            style = with(HapiTypography) { mono(size = 28.sp, lineHeight = 32.sp).tabular() },
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            text = stringResource(R.string.chat_page_fraction_total, safeTotal),
            style = with(HapiTypography) { mono(size = 15.sp, lineHeight = 20.sp).tabular() },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
    }
}
