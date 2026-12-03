package app.hapi.companion.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.hapi.companion.R

/** Expand-to-fullscreen corners for the table action row. */
internal val ExpandTableIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "ExpandTable",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).path(fill = SolidColor(Color.Black), pathFillType = PathFillType.NonZero) {
        moveTo(7f, 14f); horizontalLineTo(5f); verticalLineTo(19f); horizontalLineTo(10f)
        verticalLineTo(17f); horizontalLineTo(7f); close()
        moveTo(5f, 10f); horizontalLineTo(7f); verticalLineTo(7f); horizontalLineTo(10f)
        verticalLineTo(5f); horizontalLineTo(5f); close()
        moveTo(17f, 17f); horizontalLineTo(14f); verticalLineTo(19f); horizontalLineTo(19f)
        verticalLineTo(14f); horizontalLineTo(17f); close()
        moveTo(14f, 5f); verticalLineTo(7f); horizontalLineTo(17f); verticalLineTo(10f)
        horizontalLineTo(19f); verticalLineTo(5f); close()
    }.build()
}

/**
 * Table actions: preview and copy. Icons only; each keeps a 48 dp hit target
 * and a spoken label, and the copy icon flips to the copied description.
 */
@Composable
internal fun TableActionButtons(
    onPreview: (() -> Unit)?,
    copyText: String,
    modifier: Modifier = Modifier,
) {
    val copyState = rememberFullTextCopy(copyText, revertAfterMs = 2000)
    Row(modifier = modifier) {
        if (onPreview != null) {
            IconButton(onClick = onPreview, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = ExpandTableIcon,
                    contentDescription = stringResource(R.string.table_preview_open),
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(
            onClick = copyState.invoke,
            enabled = !copyState.busy,
            modifier = Modifier.size(48.dp),
        ) {
            FullTextCopyIcon(
                state = copyState,
                size = 20.dp,
                contentDescription = stringResource(
                    if (copyState.copied) R.string.table_copied else R.string.table_copy_content,
                ),
            )
        }
    }
}
