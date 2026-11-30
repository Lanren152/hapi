package app.hapi.companion.feature.chat

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.protocol.wire.TodoItem
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 运行状态入口与弹层的 Compose 探针（2026-11-10）。 */
class ChatRunStatusUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun backgroundTaskStatusIsClickable() {
        var opened = false
        compose.setContent {
            HapiTheme {
                ChatStatusLine(
                    active = true,
                    thinking = false,
                    pendingPermissions = 0,
                    backgroundTaskCount = 2,
                    runStatusAvailable = true,
                    onOpenRunStatus = { opened = true },
                )
            }
        }
        compose.onNode(hasClickAction()).performClick()
        assertTrue(opened)
    }

    @Test
    fun runStatusSheetRendersGoalTodosAndTerminal() {
        compose.setContent {
            HapiTheme {
                ChatRunStatusSheet(
                    status = ChatRunStatusUi(
                        goal = ChatGoalUi(
                            objective = "Fix the build",
                            status = "active",
                            tokensUsed = 1_200.0,
                            tokenBudget = 10_000.0,
                        ),
                        todos = listOf(
                            TodoItem(content = "Write test", status = "in_progress"),
                            TodoItem(content = "Ship it", status = "completed"),
                        ),
                        subagents = listOf(
                            ChatSubagentUi(
                                id = "agent-1",
                                title = "Research",
                                detail = "reading files",
                                state = "running",
                                startedAt = 1_000,
                                endedAt = null,
                            ),
                        ),
                        terminals = listOf(
                            ChatTerminalUi(
                                id = "bg-1",
                                command = "npm test",
                                cwd = "/repo",
                                startedAt = 1_000,
                            ),
                        ),
                    ),
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Fix the build").assertExists()
        compose.onNodeWithText("Write test").assertExists()
        compose.onNodeWithText("Research").assertExists()
        compose.onNodeWithText("npm test").assertExists()
    }
}
