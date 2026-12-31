package app.hapi.companion.feature.chat.blocks

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
import app.hapi.protocol.chat.UserTextBlock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 不带动效的静态主题：主题根会跑呼吸/背景动画，Compose 测试会等不到 idle。 */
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
@Config(sdk = [35], qualifiers = "en-w412dp-h915dp-xxhdpi")
class OrchestratorNoticeDeckUiTest {
    @get:Rule val compose = createComposeRule()

    private val meta = JsonObject(mapOf("sentFrom" to JsonPrimitive("orchestrator")))

    private fun notice(id: String, name: String) = UserTextBlock(
        id = id,
        localId = null,
        createdAt = 1_000L,
        invokedAt = null,
        text = "[子会话完成] 「$name」($id) 完成了一轮工作。\n摘要：$name 已经完成。\n继续调度。",
        attachments = null,
        status = null,
        originalText = null,
        meta = meta,
    )

    @Test
    fun `deck opens on the newest page and collapses into a slim strip`() {
        val blocks = listOf(
            notice("a", "甲"),
            notice("b", "乙"),
            notice("c", "丙"),
        )
        compose.setContent {
            StaticHapiTheme {
                OrchestratorNoticeDeck(
                    blocks = blocks,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        compose.onNodeWithContentDescription("Item 3 of 3, tap to view all messages").assertExists()
        compose.onNode(hasContentDescription("丙", substring = true)).assertExists()
        compose.onNodeWithContentDescription("Collapse messages").performClick()
        compose.onNode(
            hasContentDescription("3 window messages", substring = true),
        ).assertExists()
        compose.onNode(hasContentDescription("丙", substring = true)).assertExists()
    }

    @Test
    fun `peer message opens as the newest page of the same deck`() {
        val peerMeta = JsonObject(
            mapOf(
                "peer" to JsonObject(
                    mapOf(
                        "sessionId" to JsonPrimitive("peer-1"),
                        "name" to JsonPrimitive("旁窗"),
                        "workspace" to JsonPrimitive("/repo"),
                    ),
                ),
            ),
        )
        val blocks = listOf(
            notice("a", "甲"),
            notice("b", "乙"),
            UserTextBlock(
                id = "p",
                localId = null,
                createdAt = 2_000L,
                invokedAt = null,
                text = "邻居窗口发来的进展",
                attachments = null,
                status = null,
                originalText = null,
                meta = peerMeta,
            ),
        )
        compose.setContent {
            StaticHapiTheme {
                OrchestratorNoticeDeck(
                    blocks = blocks,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        compose.onNodeWithContentDescription("Item 3 of 3, tap to view all messages").assertExists()
        compose.onNode(hasContentDescription("From 旁窗", substring = true)).assertExists()
        compose.onNodeWithContentDescription("Collapse messages").performClick()
        compose.onNode(hasContentDescription("Peer message", substring = true)).assertExists()
    }
}
