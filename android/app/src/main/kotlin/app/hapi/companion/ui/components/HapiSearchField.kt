package app.hapi.companion.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.theme.spacing
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.radii

/**
 * 搜索框（2026-11-25）。
 *
 * 20dp 圆角、`surfaceContainerHigh` 底、0.5dp `outlineVariant` 细线；
 * 左侧放大镜纯装饰，右侧清除按钮只在有内容时出现。
 *
 * 语义：输入框本身是一个可编辑节点（空态读占位文案，有内容读当前值）；
 * 放大镜不进语义树，清除按钮是独立的「清除搜索」按钮。
 * 高度不低于 48dp，符合最小触控。
 */
@Composable
fun HapiSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** 常驻标签（F-01）；为空时保留旧的纯 placeholder 形态。 */
    label: String? = null,
    placeholder: String = stringResource(R.string.components_search_placeholder),
    clearDescription: String = stringResource(R.string.components_search_clear),
    /** 默认只清空文本；会话搜索等临时视图可传「清空并收起」。 */
    onClear: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(MaterialTheme.radii.field)
    val field: @Composable () -> Unit = {
        PlainSurface(
            color = colors.surfaceContainerHigh,
            shape = shape,
            border = BorderStroke(0.5.dp, colors.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_search_stroke),
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 14.dp)
                        .then(
                            if (label != null) {
                                Modifier.semantics { contentDescription = label }
                            } else {
                                Modifier
                            },
                        ),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (value.isEmpty()) {
                                Text(
                                    text = placeholder,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.hapi.hint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                if (value.isNotEmpty()) {
                    IconButton(
                        onClick = { onClear?.invoke() ?: onValueChange("") },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close_stroke),
                            contentDescription = clearDescription,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
    if (label == null) {
        Box(modifier) { field() }
    } else {
        Column(modifier) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier
                    .padding(start = MaterialTheme.spacing.xs, bottom = MaterialTheme.spacing.xs)
                    .clearAndSetSemantics {},
            )
            field()
        }
    }
}
