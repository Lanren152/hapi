package app.hapi.companion.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.hapi.companion.ui.theme.spacing

/**
 * 分组标题（2026-11-25 从设置页 `SettingsSection` 抽出）。
 *
 * 左右 20、上 24、下 8；labelLarge + `onSurfaceVariant`。
 * 带 heading 语义，读屏可以用「按标题跳转」在分区间直接翻页。
 *
 * 只负责标题本身，分组容器（通栏白块、卡片）由页面决定——设置页的
 * 微信式通栏和日程页的分组卡不是同一种容器。
 */
@Composable
fun HapiSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .padding(
                start = MaterialTheme.spacing.xxxl,
                end = MaterialTheme.spacing.xxxl,
                top = MaterialTheme.spacing.section,
                bottom = MaterialTheme.spacing.md,
            )
            .semantics { heading() },
    )
}
