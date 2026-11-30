package app.hapi.companion.feature.chat

import app.hapi.protocol.chat.ChatToolCall
import app.hapi.protocol.chat.ToolCallBlock
import app.hapi.protocol.wire.BackgroundTask
import app.hapi.protocol.wire.TodoItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class ChatRunStatusTest {

    @Test
    fun `goal todos and background terminals are composed`() {
        val goal = buildJsonObject {
            put("objective", "Fix the failing build")
            put("status", "active")
            put("tokensUsed", 1_200)
            put("tokenBudget", 10_000)
            put("timeUsedSeconds", 90)
        }
        val bash = ToolCallBlock(
            id = "tool-1",
            localId = null,
            createdAt = 1_000,
            invokedAt = null,
            tool = ChatToolCall(
                id = "tool-1",
                name = "Bash",
                state = "running",
                input = buildJsonObject {
                    put("command", "npm test")
                    put("cwd", "/repo")
                },
                createdAt = 1_000,
                description = "Run tests",
                result = JsonPrimitive("Command running in background with ID: bg-1"),
            ),
            children = emptyList(),
            meta = null,
        )
        val status = buildChatRunStatus(
            goal = goal,
            todos = listOf(
                TodoItem(content = "Write test", status = "in_progress"),
                TodoItem(content = "Run build", status = "completed"),
            ),
            blocks = listOf(bash),
            backgroundTasks = listOf(
                BackgroundTask(id = "bg-1", type = "local_bash", description = "tests"),
            ),
        )
        assertNotNull(status)
        assertEquals("Fix the failing build", status.goal?.objective)
        assertEquals(1_200.0, status.goal?.tokensUsed)
        assertEquals(2, status.todos.size)
        assertEquals("npm test", status.terminals.single().command)
        assertEquals("/repo", status.terminals.single().cwd)
    }

    @Test
    fun `completed subagents drop out of the running panel`() {
        val done = ToolCallBlock(
            id = "agent-1",
            localId = null,
            createdAt = 1_000,
            invokedAt = null,
            tool = ChatToolCall(
                id = "agent-1",
                name = "Agent",
                state = "completed",
                input = buildJsonObject { put("description", "Research") },
                createdAt = 1_000,
                description = "Research",
            ),
            children = emptyList(),
            meta = null,
        )
        assertTrue(
            buildChatRunStatus(
                goal = null,
                todos = emptyList(),
                blocks = listOf(done),
                backgroundTasks = emptyList(),
            ) == null,
        )
    }
}
