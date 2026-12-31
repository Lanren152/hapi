package app.hapi.companion.feature.sessions

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import app.hapi.protocol.wire.SessionSummary
import app.hapi.protocol.wire.SessionSummaryMetadata
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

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
class ShareTargetPickerUiTest {
    @get:Rule val compose = createComposeRule()

    private fun row(id: String, title: String) = SessionRowUi(
        summary = SessionSummary(
            id = id,
            active = true,
            metadata = SessionSummaryMetadata(name = title, path = "/tmp/$id"),
        ),
        title = title,
        subtitle = null,
        meta = null,
        flavor = "claude",
        unread = false,
    )

    @Test
    fun `confirm dialog is visible inside fullscreen picker and sends`() {
        var sentTo: String? = null
        var sentText: String? = null
        compose.setContent {
            StaticHapiTheme {
                ShareTargetPicker(
                    rows = listOf(row("a", "杂活"), row("b", "视频制作")),
                    sharedText = "可补充的话",
                    sharedFileCount = 1,
                    onSend = { sessionId, text ->
                        sentTo = sessionId
                        sentText = text
                    },
                    onNewSession = {},
                    onCancel = {},
                )
            }
        }

        compose.onNodeWithTag("share-row-a").performClick()
        compose.onNodeWithTag("share-send").assertExists()
        compose.onNodeWithText("附件 1 个").assertExists()
        compose.onNodeWithTag("share-send").performClick()
        compose.waitForIdle()

        assertEquals("a", sentTo)
        assertEquals("可补充的话", sentText)
    }
}
