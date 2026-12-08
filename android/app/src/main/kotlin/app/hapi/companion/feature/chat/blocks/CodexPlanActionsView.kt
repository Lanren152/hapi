package app.hapi.companion.feature.chat.blocks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.components.HapiPrimaryButton
import app.hapi.companion.ui.components.HapiSecondaryButton
import app.hapi.companion.feature.chat.ChatInteractions

/** Client actions, not permissions. Folding the document never discards operation state. */
@Composable
internal fun CodexPlanActionsView(planId: String, interactions: ChatInteractions) {
    val state = interactions.codexPlanActions.forPlan(planId)
    if (!state.isVisible) return
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        state.error?.let { error ->
            Text(
                error.detail ?: stringResource(R.string.chat_notice_request_failed),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("plan-error-$planId").semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (state.available || state.pending) {
            // 与权限卡、actions block 共用同一套按钮组件。
            // 两个动作横排：左次要（继续）、右主要（实施），和底部卡面同一规则。
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HapiSecondaryButton(
                    text = stringResource(R.string.chat_plan_continue),
                    onClick = { interactions.continueCodexPlan(planId) },
                    enabled = state.canAct,
                    modifier = Modifier.weight(1f).testTag("plan-continue-$planId"),
                )
                HapiPrimaryButton(
                    text = stringResource(R.string.chat_plan_implement),
                    onClick = { interactions.implementCodexPlan(planId) },
                    enabled = state.canAct,
                    loading = state.pending,
                    modifier = Modifier.weight(1f).testTag("plan-implement-$planId"),
                )
            }
        }
    }
}
