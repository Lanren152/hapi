package app.hapi.companion.ui.components

import app.hapi.companion.ui.theme.radii
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.hapi.protocol.catalog.PermissionModeTone

/**
 * 全 app 唯一的「选择语言」（2026-10-09 定稿）：
 *
 * - 选东西（权限/模型/强度/主题/语言…）→ 底部面板 [ChoiceSheet]，
 *   一行一个选项，**选中行右侧一个品牌绿对勾**（不用绿底绿框）。
 * - 短选项、二选一（会话类型、快速模式）→ [SegmentedChoice] 分段控件：
 *   选中 = 浅绿底 + 深绿字，无边框；未选中 = 描边、常规字色。
 * - 当前值不在这里显示——它永远在入口行的右侧灰字上。
 */

/** 选择面板里的一个选项；[value] 为 null 表示「跟随默认」。 */
internal data class ChoiceOption(
    val value: String?,
    val label: String,
    val description: String? = null,
)

/**
 * 微信式选择行：左标签（可带描述），选中时右侧绿色对勾。
 * 读屏经 `selectable` 报「已选中/未选中」，对勾本身不出声。
 */
@Composable
internal fun ChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    description: String? = null,
    /** 权限档位色：危险档位标签染红、警示染橙（只染文字，底不染色）。 */
    tone: PermissionModeTone? = null,
    /** 行首附加物（配色预览色块等）。纯装饰，自带语义除外。 */
    leading: (@Composable () -> Unit)? = null,
) {
    val labelColor = when (tone) {
        PermissionModeTone.Danger -> MaterialTheme.colorScheme.error
        PermissionModeTone.Warning -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurface
    }
    // 选中：**不铺底色**，只做两件事——右侧绿勾 + 标签加粗（2026-11-04）。
    // 满幅浅绿条读起来像荧光笔涂过，不像"选中"；iOS、微信、DSH 都用勾。
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 20.dp, vertical = if (description == null) 14.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Box(modifier = Modifier.padding(end = 12.dp)) { leading() }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else null,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                    // 档位色优先：危险档（Yolo）选中后仍是红的——「选中」由
                    // 字重 + 对勾表达，警告色不该被绿色盖掉。
                    tone != null -> labelColor
                    else -> labelColor
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            description?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 10.dp).size(20.dp),
            )
        }
    }
}

/** 分段选择：等宽段，选中=浅绿底深绿字（无边框）、未选中=描边。 */
@Composable
internal fun SegmentedChoice(
    options: List<ChoiceOption>,
    selected: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            val isSelected = option.value == selected
            PlainSurface(
                color = Color.Transparent,
                contentColor = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                shape = RoundedCornerShape(MaterialTheme.radii.small),
                // 选中=主色描边，不填色；未选中=细灰边。色块类选择靠形状，不靠铺底。
                border = if (isSelected) {
                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                },
                modifier = Modifier
                    .weight(1f)
                    .selectable(selected = isSelected, enabled = enabled) { onSelect(option.value) },
            ) {
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp),
                )
            }
        }
    }
}

/** 底部选择面板：标题 + 选项行；点一条即生效并收起。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChoiceSheet(
    title: String,
    options: List<ChoiceOption>,
    selectedValue: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    HapiModalBottomSheet(onDismissRequest = onDismiss) {
        A11yCacheRepair()
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
            )
            options.forEach { option ->
                ChoiceRow(
                    label = option.label,
                    selected = option.value == selectedValue,
                    description = option.description,
                    onClick = {
                        onSelect(option.value)
                        onDismiss()
                    },
                )
            }
        }
    }
}
