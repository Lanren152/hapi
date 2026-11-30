package app.hapi.companion.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 分段控件（2026-11-25）：2–4 个互斥选项，视觉与 [PillTabs] 完全一致。
 *
 * 复用同一份实现而不是另画一套，保证「轨道 + 滑块、未选中不铺底」只有一处：
 * 轨道 `surfaceContainerHigh`，浅色白滑块 / 深色 14% 抬高色，选中项主色字。
 * 整组带 `selectableGroup`，读屏按单选组播报，每项角色沿用餐胶囊页签的 Tab。
 *
 * 选项数超过 4 个时改用列表或 [PillTabs]——分段控件挤到 5 项以上每格
 * 都放不下完整词。
 */
@Composable
fun HapiSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    itemMinHeight: Dp = 48.dp,
    itemTouchHeight: Dp = itemMinHeight,
    itemVerticalPadding: Dp = 10.dp,
    trackVerticalPadding: Dp = 0.dp,
    labelStyle: TextStyle = MaterialTheme.typography.labelLarge,
) {
    PillTabs(
        labels = options,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        modifier = modifier,
        itemMinHeight = itemMinHeight,
        itemTouchHeight = itemTouchHeight,
        itemVerticalPadding = itemVerticalPadding,
        trackVerticalPadding = trackVerticalPadding,
        labelStyle = labelStyle,
    )
}
