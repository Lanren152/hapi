package app.hapi.companion.feature.sessions

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry
import app.hapi.companion.R
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.protocol.wire.SessionSummary
import app.hapi.protocol.wire.SessionSummaryMetadata
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 会话路径开关同时控制副标题与读屏（217）。 */
class SessionRowPathTest {

    @get:Rule
    val compose = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun row() = SessionRowUi(
        summary = SessionSummary(
            id = "s1",
            active = false,
            updatedAt = 0L,
            metadata = SessionSummaryMetadata(path = "/repo/demo"),
        ),
        title = "会话标题",
        subtitle = null,
        meta = "项目 / 工作目录",
        flavor = "claude",
        unread = false,
        machine = MachineFilterUi(id = "m1", label = "机器名", sessionCount = 2),
    )

    private fun spoken(showSessionPath: Boolean): String {
        compose.setContent {
            HapiTheme {
                SessionRow(
                    row = row(),
                    onOpen = {},
                    onLongPress = {},
                    showSessionPath = showSessionPath,
                )
            }
        }
        compose.onNodeWithTag("session-row").assertIsDisplayed()
        return compose.onNodeWithTag("session-row")
            .fetchSemanticsNode()
            .config[SemanticsProperties.ContentDescription]
            .joinToString("，")
    }

    @Test
    fun hiddenPathIsAbsentFromSpokenSummaryButMachineAndOfflineRemain() {
        val text = spoken(showSessionPath = false)
        assertFalse(text.contains("工作目录"))
        assertTrue(text.contains("机器名"))
        assertTrue(text.contains(context.getString(R.string.session_row_offline)))
    }

    @Test
    fun shownPathReturnsToSpokenSummary() {
        val text = spoken(showSessionPath = true)
        assertTrue(text.contains("工作目录"))
        assertTrue(text.contains("机器名"))
    }
}
