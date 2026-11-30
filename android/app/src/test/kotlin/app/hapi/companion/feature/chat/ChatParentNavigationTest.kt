package app.hapi.companion.feature.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChatParentNavigationTest {
    @Test
    fun `root session has no parent navigation action`() {
        val header = ChatHeaderUi(
            title = "Root window",
            subtitle = null,
            active = true,
            thinking = false,
        )

        assertNull(parentSessionNavigation(header))
    }

    @Test
    fun `child session exposes its resolved parent target`() {
        val header = ChatHeaderUi(
            title = "Child window",
            subtitle = null,
            active = true,
            thinking = false,
            parentSessionId = "parent-12345678",
            parentName = "Hidden routine parent",
        )

        val action = parentSessionNavigation(header)

        assertEquals("parent-12345678", action?.sessionId)
        assertEquals("Hidden routine parent", action?.name)
    }

    @Test
    fun `missing parent name falls back to the id prefix`() {
        val header = ChatHeaderUi(
            title = "Child window",
            subtitle = null,
            active = true,
            thinking = false,
            parentSessionId = "12345678-aaaa-bbbb",
            parentName = null,
        )

        assertEquals("12345678", parentSessionNavigation(header)?.name)
    }

    @Test
    fun `blank parent id never exposes a navigation action`() {
        val header = ChatHeaderUi(
            title = "Child window",
            subtitle = null,
            active = true,
            thinking = false,
            parentSessionId = "   ",
            parentName = "Parent",
        )

        assertNull(parentSessionNavigation(header))
    }
}
