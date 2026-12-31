package app.hapi.companion.feature.chat.blocks

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.hapi.companion.ui.markdown.RichBlock
import app.hapi.companion.ui.markdown.RichBlockActionStyle
import app.hapi.companion.ui.markdown.RichBlockChoiceOption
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
class RichChoiceResolvedUiTest {
    @get:Rule val compose = createComposeRule()

    private val choice = RichBlock.Choice(
        title = null,
        question = "概览页的语言往哪个方向走？",
        options = listOf(
            RichBlockChoiceOption("a", "年鉴卷首体", "走 A：年鉴卷首体", null, RichBlockActionStyle.PRIMARY),
            RichBlockChoiceOption("b", "群史说书体", "走 B：群史说书体", null, RichBlockActionStyle.DEFAULT),
            RichBlockChoiceOption("c", "数据导览体", "走 C：数据导览体", null, RichBlockActionStyle.DEFAULT),
        ),
        freeText = true,
        freeTextLabel = "补充说明",
    )

    @Test
    fun `choice locked by an earlier user reply is not clickable again`() {
        var clicks = 0
        compose.setContent {
            StaticHapiTheme {
                CompositionLocalProvider(LocalRichBlockResolvedMessage provides "走 A：年鉴卷首体") {
                    RichBlockView(
                        block = choice,
                        onAction = { clicks += 1 },
                        onOpenArtifact = null,
                    )
                }
            }
        }

        compose.onNodeWithTag("rich-choice-option-a").assertIsNotEnabled()
        compose.onNodeWithTag("rich-choice-option-b").assertIsNotEnabled()
        compose.onNodeWithTag("rich-choice-option-c").assertIsNotEnabled()
        compose.onNodeWithTag("rich-choice-send").assertIsNotEnabled()
        compose.onNodeWithTag("rich-choice-sent").assertExists()
        compose.onNodeWithText("已发送：走 A：年鉴卷首体").assertExists()
        assertEquals(0, clicks)
    }

    @Test
    fun `picking an option sends once and locks the card`() {
        val sent = mutableListOf<String>()
        compose.setContent {
            StaticHapiTheme {
                RichBlockView(
                    block = choice,
                    onAction = { sent += it },
                    onOpenArtifact = null,
                )
            }
        }

        compose.onNodeWithTag("rich-choice-option-a").assertIsEnabled().performClick()
        compose.waitForIdle()

        assertEquals(listOf("走 A：年鉴卷首体"), sent)
        compose.onNodeWithTag("rich-choice-sent").assertExists()
        compose.onNodeWithTag("rich-choice-option-b").assertIsNotEnabled()
        compose.onNodeWithTag("rich-choice-send").assertIsNotEnabled()
    }

    @Test
    fun `confirm locked by an earlier user reply is not clickable again`() {
        val confirm = RichBlock.Confirm(
            title = null,
            question = "丢弃未提交改动？",
            detail = "强制重置后不可恢复。",
            confirmLabel = "确认丢弃",
            confirmMessage = "确认丢弃未提交改动",
            cancelLabel = "取消",
            cancelMessage = "取消，不要重置",
            danger = true,
        )
        var clicks = 0
        compose.setContent {
            StaticHapiTheme {
                CompositionLocalProvider(LocalRichBlockResolvedMessage provides "取消，不要重置") {
                    RichBlockView(
                        block = confirm,
                        onAction = { clicks += 1 },
                        onOpenArtifact = null,
                    )
                }
            }
        }

        compose.onNodeWithTag("rich-confirm-cancel").assertIsNotEnabled()
        compose.onNodeWithTag("rich-confirm-confirm").assertIsNotEnabled()
        compose.onNodeWithTag("rich-confirm-sent").assertExists()
        assertEquals(0, clicks)
    }
}
