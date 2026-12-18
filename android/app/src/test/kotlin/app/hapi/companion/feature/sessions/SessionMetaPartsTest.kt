package app.hapi.companion.feature.sessions

import app.hapi.protocol.wire.SessionSummary
import app.hapi.protocol.wire.SessionSummaryMetadata
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 会话副标题与读屏共用同一份路径过滤（217）。 */
class SessionMetaPartsTest {

    private fun row(active: Boolean = true, flavor: String? = "claude") = SessionRowUi(
        summary = SessionSummary(
            id = "s1",
            active = active,
            updatedAt = 0L,
            metadata = SessionSummaryMetadata(path = "/repo/demo"),
        ),
        title = "会话标题",
        subtitle = null,
        meta = "项目 / 工作目录",
        flavor = flavor,
        unread = false,
        machine = MachineFilterUi(id = "m1", label = "机器名", sessionCount = 1),
    )

    @Test
    fun `hidden path keeps machine and offline marker`() {
        val parts = sessionMetaParts(
            row = row(active = false),
            showSessionPath = false,
            offlineLabel = "离线",
            machineLabel = "机器名",
        )
        assertEquals(listOf("Claude", "机器名", "离线"), parts)
        assertFalse(parts.any { it.contains("工作目录") })
    }

    @Test
    fun `shown path restores project and work directory`() {
        val parts = sessionMetaParts(
            row = row(),
            showSessionPath = true,
            offlineLabel = "离线",
            machineLabel = "机器名",
        )
        assertEquals(listOf("项目 / 工作目录", "Claude", "机器名"), parts)
        assertTrue(parts.any { it.contains("工作目录") })
    }

    @Test
    fun `no path and no machine yields no meta line`() {
        val parts = sessionMetaParts(
            row = row(flavor = null),
            showSessionPath = false,
            offlineLabel = "离线",
            machineLabel = null,
        )
        assertTrue(parts.isEmpty())
    }

    @Test
    fun `visual meta line omits flavor when includeFlavor is false`() {
        val parts = sessionMetaParts(
            row = row(active = true, flavor = "claude"),
            showSessionPath = true,
            offlineLabel = "离线",
            machineLabel = "机器名",
            includeFlavor = false,
        )
        assertEquals(listOf("项目 / 工作目录", "机器名"), parts)
        assertFalse(parts.contains("Claude"))
    }
}
