package app.hapi.companion.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * 共享元素 key 的约束（M-27/M-31）：同一会话稳定复用，不同会话必须分开，
 * 否则列表滚动/会话切换时标题会从一个会话接到另一个上。
 */
class SessionSharedTransitionTest {
    @Test
    fun titleKeysAreStableAndScopedPerSession() {
        assertEquals(sessionTitleSharedKey("session-a"), sessionTitleSharedKey("session-a"))
        assertNotEquals(sessionTitleSharedKey("session-a"), sessionTitleSharedKey("session-b"))
        assertTrue(sessionTitleSharedKey("session-a").contains("session-a"))
    }
}
