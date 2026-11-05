package app.hapi.companion.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.theme.hapi

/**
 * 可展开／折叠的详情区。
 *
 * **为什么要有这个组件**：工具输出、终端日志、思考过程、原始 JSON 这类内容
 * 默认平铺会把正文淹掉。它们应该折成一行摘要，需要时再展开。
 *
 * **无障碍约定（关键，改之前先读）**：
 * - 折叠头是唯一的可点元素，是标准按钮语义（[Role.Button]），TalkBack 能触摸
 *   探索到、能双击激活，并带「已折叠／已展开」的 `stateDescription`；
 * - 容器**不加** `mergeDescendants`，也不使用 Material3 `Surface`（它内部那个
 *   空 `pointerInput` 会截断触摸探索的悬停命中）；
 * - 展开后，里面每一项仍是各自独立的读屏焦点，朗读顺序 = 视觉顺序；
 * - 折叠只影响视觉，不改变内容本身，也不影响整条消息的复制。
 */
@Composable
internal fun CollapsibleDetailSection(
    title: String,
    itemCount: Int,
    modifier: Modifier = Modifier,
    defaultExpanded: Boolean = false,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable(title) { mutableStateOf(defaultExpanded) }
    val stateLabel = stringResource(
        if (expanded) R.string.detail_section_expanded else R.string.detail_section_collapsed,
    )
    val headerLabel = if (itemCount > 1) "$title · $itemCount" else title

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .semantics {
                    role = Role.Button
                    contentDescription = headerLabel
                    stateDescription = stateLabel
                }
                .padding(horizontal = 4.dp, vertical = 8.dp)
                .testTag("detail-section-$title"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = (if (expanded) "▾ " else "▸ ") + headerLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // 展开/收起带动画（2026-10-09）：这是全 app 最值得动的一处。
        // 内容有界、一次只有一处，高度动画在这里是安全且必要的。
        androidx.compose.animation.AnimatedVisibility(
            visible = expanded,
            enter = androidx.compose.animation.expandVertically(
                animationSpec = app.hapi.companion.ui.theme.Motion.spec(),
            ) + androidx.compose.animation.fadeIn(
                animationSpec = app.hapi.companion.ui.theme.Motion.spec(),
            ),
            exit = androidx.compose.animation.shrinkVertically(
                animationSpec = app.hapi.companion.ui.theme.Motion.spec(),
            ) + androidx.compose.animation.fadeOut(
                animationSpec = app.hapi.companion.ui.theme.Motion.spec(),
            ),
        ) {
            PlainSurface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    content()
                }
            }
        }
    }
}
