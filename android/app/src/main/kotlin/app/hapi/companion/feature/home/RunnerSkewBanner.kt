package app.hapi.companion.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.companion.ui.components.HapiAlertDialog
import app.hapi.companion.ui.components.HapiTextButton

/**
 * Runner 能力代差横幅（2026-11-06）：
 * 电脑端 CLI 太旧、没有声明 hub 必需的能力时，新建会话这类操作会静默失败。
 * 与其让用户以为 App 坏了，不如把「该升级电脑那端」直接说出来。
 *
 * 颜色用「等你处理」的暖色：这不是错误（连得上），是待办。
 */
@Composable
internal fun RunnerSkewBanner(
    machineNames: List<String>,
    onShowDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (machineNames.isEmpty()) return
    PlainSurface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.hapiSemantic.attention,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.runner_skew_banner, machineNames.size),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f),
            )
            HapiTextButton(onClick = onShowDetails) {
                Text(stringResource(R.string.runner_skew_details))
            }
        }
    }
}

/** 详情：哪台机器、缺什么、怎么修。 */
@Composable
internal fun RunnerSkewDialog(
    machineNames: List<String>,
    missingCapabilities: List<String>,
    onDismiss: () -> Unit,
) {
    HapiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.runner_skew_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.runner_skew_machines, machineNames.joinToString("、")))
                Text(stringResource(R.string.runner_skew_missing, missingCapabilities.joinToString("、")))
                Text(stringResource(R.string.runner_skew_fix))
            }
        },
        confirmButton = {
            HapiTextButton(onClick = onDismiss) { Text(stringResource(R.string.runner_skew_ok)) }
        },
    )
}
