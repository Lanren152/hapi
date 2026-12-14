package app.hapi.companion.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 页面底部动作条（2026-11-25）。
 *
 * 透明的底：页面渐变一直铺到屏幕底，不在内容上压一块实心板（DESIGN §4.5）。
 * 唯一的分隔是一条 0.5dp 顶部细线；没有大阴影。
 *
 * 主按钮固定走 [HapiPrimaryButton]（实心主色、48 高、圆角 12），
 * 次按钮走 [HapiSecondaryButton]（描边）；两个都在时各占一半。
 * 一行只留一个实心主色按钮，符合「一屏一个主操作」。
 * 默认让出系统导航栏 inset，页面已经自己处理过时把
 * [applyNavigationBarsPadding] 关掉。
 */
@Composable
fun HapiBottomActionBar(
    primaryLabel: String,
    onPrimaryClick: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
    primaryEnabled: Boolean = true,
    secondaryEnabled: Boolean = true,
    primaryLoading: Boolean = false,
    applyNavigationBarsPadding: Boolean = true,
) {
    val secondary = secondaryLabel
    val onSecondary = onSecondaryClick
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (applyNavigationBarsPadding) Modifier.navigationBarsPadding() else Modifier,
            ),
    ) {
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (secondary != null && onSecondary != null) {
                HapiSecondaryButton(
                    text = secondary,
                    onClick = onSecondary,
                    enabled = secondaryEnabled,
                    modifier = Modifier.weight(1f),
                )
            }
            HapiPrimaryButton(
                text = primaryLabel,
                onClick = onPrimaryClick,
                enabled = primaryEnabled,
                loading = primaryLoading,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
