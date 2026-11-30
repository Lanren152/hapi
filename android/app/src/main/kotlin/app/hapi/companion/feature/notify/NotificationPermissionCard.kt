package app.hapi.companion.feature.notify

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.components.HapiModalBottomSheet
import app.hapi.companion.ui.components.HapiPrimaryButton
import app.hapi.companion.ui.components.HapiTextButton

/** 通知权限先说明用途和好处，用户点同意后才触发系统弹窗（N-16）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationPermissionCard(
    onAgree: () -> Unit,
    onLater: () -> Unit,
) {
    HapiModalBottomSheet(onDismissRequest = onLater, opaque = true) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.runtime_notification_permission_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.runtime_notification_permission_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.runtime_notification_permission_benefit),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HapiTextButton(
                    text = stringResource(R.string.runtime_notification_permission_later),
                    onClick = onLater,
                )
                Spacer(Modifier.weight(1f))
                HapiPrimaryButton(
                    text = stringResource(R.string.runtime_notification_permission_agree),
                    onClick = onAgree,
                )
            }
        }
    }
}
