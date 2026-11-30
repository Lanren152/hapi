package app.hapi.companion.feature.chat.attachments

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import app.hapi.companion.ui.components.HapiModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hapi.companion.feature.chat.composer.ImageGlyph
import app.hapi.companion.feature.chat.composer.DocumentGlyph
import app.hapi.companion.feature.chat.composer.CameraGlyph
import app.hapi.companion.feature.chat.composer.ScheduleGlyph
import app.hapi.companion.R
import app.hapi.companion.ui.components.A11yCacheRepair
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.ui.theme.hapi

/**
 * The composer "+" sheet (B-M3f): three attachment sources. The launchers
 * (photo picker / TakePicture / OpenDocument) live in the screen — this is
 * pure chrome.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachmentPickerSheet(
    onDismiss: () -> Unit,
    onPickPhotos: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickFiles: () -> Unit,
    /** 有草稿才给「定时发送」；null ⇒ 不显示（2026-11-06 从输入条挪进来）。 */
    onSchedule: (() -> Unit)? = null,
) {
    HapiModalBottomSheet(onDismissRequest = onDismiss, opaque = true) {
        A11yCacheRepair()
        Column(modifier = Modifier.padding(bottom = 20.dp)) {
            Text(
                text = stringResource(R.string.chat_picker_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
            Text(
                text = stringResource(
                    R.string.chat_picker_limits,
                    "${AttachmentPolicy.MAX_UPLOAD_BYTES / (1024L * 1024L)} MB",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 6.dp),
            )
            PickerRow(icon = ImageGlyph, label = stringResource(R.string.chat_picker_photos), onClick = { onDismiss(); onPickPhotos() })
            PickerRow(icon = CameraGlyph, label = stringResource(R.string.chat_picker_camera), onClick = { onDismiss(); onTakePhoto() })
            PickerRow(icon = DocumentGlyph, label = stringResource(R.string.chat_picker_files), onClick = { onDismiss(); onPickFiles() })
            if (onSchedule != null) {
                PickerRow(icon = ScheduleGlyph, label = stringResource(R.string.chat_schedule_action), onClick = { onDismiss(); onSchedule() })
            }
        }
    }
}

@Composable
private fun PickerRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        androidx.compose.material3.Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Preview(showBackground = true)
@Composable
private fun AttachmentPickerRowsPreview() {
    HapiTheme {
        Surface {
            Column {
                PickerRow(icon = ImageGlyph, label = "Photo library", onClick = {})
                PickerRow(icon = CameraGlyph, label = "Camera", onClick = {})
                PickerRow(icon = DocumentGlyph, label = "Files", onClick = {})
            }
        }
    }
}
