package app.hapi.companion.feature.chat.composer

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import app.hapi.companion.feature.chat.QueuedRowUi
import app.hapi.companion.ui.theme.HapiPalette
import app.hapi.companion.ui.theme.HapiRadii
import app.hapi.companion.ui.theme.HapiSpacing
import app.hapi.companion.ui.theme.HapiTypography
import app.hapi.companion.ui.theme.LocalHapiExtendedColors
import app.hapi.companion.ui.theme.LocalHapiPalette
import app.hapi.companion.ui.theme.LocalHapiRadii
import app.hapi.companion.ui.theme.LocalHapiSemantic
import app.hapi.companion.ui.theme.LocalHapiSpacing
import app.hapi.companion.ui.theme.hapiThemeTokens
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@Composable
private fun StaticHapiTheme(content: @Composable () -> Unit) {
    val tokens = hapiThemeTokens(HapiPalette.GRAPHITE, dark = false)
    CompositionLocalProvider(
        LocalHapiExtendedColors provides tokens.extended,
        LocalHapiSemantic provides tokens.semantic,
        LocalHapiPalette provides HapiPalette.GRAPHITE,
        LocalHapiRadii provides HapiRadii.Default,
        LocalHapiSpacing provides HapiSpacing.Default,
        LocalContentColor provides tokens.scheme.onBackground,
    ) {
        MaterialTheme(
            colorScheme = tokens.scheme,
            typography = HapiTypography.Typography,
        ) {
            Box { content() }
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "zh-rCN-w412dp-h915dp-xxhdpi")
class QueuedDeliveryStateUiTest {
    @get:Rule val compose = createComposeRule()

    private fun row(
        text: String,
        canAct: Boolean,
        delivering: Boolean = false,
        indeterminate: Boolean = false,
    ) = QueuedRowUi(
        id = "srv-1",
        localId = "l-1",
        text = text,
        attachmentNames = emptyList(),
        scheduledAt = null,
        canAct = canAct,
        canSteer = canAct,
        indeterminate = indeterminate,
        delivering = delivering,
        canMerge = false,
    )

    @Test
    fun `dispatching steer row shows waiting progress without resend`() {
        compose.setContent {
            StaticHapiTheme {
                QueuedMessagesBar(
                    rows = listOf(row("你工作这么长时间了，现在是个什么情况？", canAct = false, delivering = true)),
                    onSteer = {}, onRetry = {}, onEdit = {}, onCancel = {},
                )
            }
        }

        compose.onNodeWithTag("chat-queued-delivering-status").assertExists()
        compose.onNodeWithText("正在插入当前回合，等待下一次工具调用…").assertExists()
        compose.onNodeWithTag("chat-queued-retry").assertDoesNotExist()
    }

    @Test
    fun `truly held row offers explicit resend`() {
        compose.setContent {
            StaticHapiTheme {
                QueuedMessagesBar(
                    rows = listOf(row("结果未知的消息", canAct = true, indeterminate = true)),
                    onSteer = {}, onRetry = {}, onEdit = {}, onCancel = {},
                )
            }
        }

        compose.onNodeWithTag("chat-queued-indeterminate-status").assertExists()
        compose.onNodeWithText("尚未确认是否送达").assertExists()
        compose.onNodeWithTag("chat-queued-retry").assertExists()
        compose.onNodeWithText("重新发送").assertExists()
    }
}
