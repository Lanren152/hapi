package app.hapi.companion.feature.schedule

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import app.hapi.companion.feature.sessions.SessionRow
import app.hapi.companion.feature.sessions.SessionRowUi
import app.hapi.companion.feature.sessions.SessionTag
import app.hapi.companion.feature.settings.SettingsRow
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.protocol.wire.Schedule
import app.hapi.protocol.wire.SessionSummary
import app.hapi.protocol.wire.SessionSummaryMetadata
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 读屏重复播报回归（2026-11-25）。
 *
 * 规则：同一行只留一个摘要节点（contentDescription），子 Text 的语义被
 * clearAndSetSemantics 清掉；任何祖先 desc 里不得再出现子文本。
 */
class SemanticsAnnouncementAuditTest {

    @get:Rule val compose = createComposeRule()

    private fun assertNoDuplicatedAnnouncement() {
        val root = compose.onRoot().fetchSemanticsNode()
        fun walk(node: SemanticsNode, ancestors: List<String>) {
            val desc = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            val texts = node.config.getOrNull(SemanticsProperties.Text)
                ?.map { it.text }
                .orEmpty()
            for (ancestor in ancestors) {
                for (text in texts) {
                    if (text.length >= 2) {
                        assertFalse(
                            "子文本「$text」在祖先 desc「$ancestor」里重复出现",
                            ancestor.contains(text),
                        )
                    }
                }
            }
            val next = if (desc.isEmpty()) ancestors else ancestors + desc.joinToString("，")
            node.children.forEach { walk(it, next) }
        }
        walk(root, emptyList())
    }

    private fun assertSingleSummaryContaining(text: String) {
        val nodes = compose
            .onAllNodesWithContentDescription(text, substring = true)
            .fetchSemanticsNodes()
        assertEquals("摘要焦点应只有一个：$text", 1, nodes.size)
    }

    private fun assertSummaryHasNoChildSemantics(tag: String) {
        val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
        assertTrue("摘要节点下不应再挂子语义", node.children.isEmpty())
    }

    private fun sampleSchedule() = Schedule(
        id = "s-a11y",
        source = Schedule.SOURCE_MANUAL,
        title = "A11y routine",
        description = "每天整理资料",
        enabled = true,
        kind = Schedule.KIND_DAILY,
        atTime = "09:00",
        lastResult = 0L,
        nextAt = System.currentTimeMillis() + 3_600_000L,
    )

    @Test
    fun scheduleRowReadsOnce() {
        compose.setContent {
            HapiTheme {
                ScheduleRow(
                    schedule = sampleSchedule(),
                    serverNow = System.currentTimeMillis(),
                    nowTick = System.currentTimeMillis(),
                    runningSince = null,
                    enabled = true,
                    pending = null,
                    showSource = true,
                    zone = ZoneId.systemDefault(),
                    onClick = {},
                    onPrimary = {},
                    onMore = {},
                    onOpenOutput = {},
                    onRun = {},
                    onToggleIgnored = {},
                    selectionMode = false,
                    selected = false,
                    onToggleSelected = {},
                    onSwipeArchive = {},
                )
            }
        }
        assertNoDuplicatedAnnouncement()
        assertSingleSummaryContaining("A11y routine")
        assertSummaryHasNoChildSemantics("schedule-row")
    }

    @Test
    fun sessionRowReadsOnce() {
        val summary = SessionSummary(
            id = "session-a11y",
            active = true,
            updatedAt = System.currentTimeMillis(),
            metadata = SessionSummaryMetadata(path = "/repo/demo"),
        )
        val row = SessionRowUi(
            summary = summary,
            title = "任务目标会话",
            subtitle = null,
            meta = "demo",
            flavor = "claude",
            unread = false,
        )
        compose.setContent {
            HapiTheme {
                SessionRow(
                    row = row,
                    onOpen = {},
                    onLongPress = {},
                    tag = SessionTag.TASK,
                )
            }
        }
        assertNoDuplicatedAnnouncement()
        assertSingleSummaryContaining("任务目标会话")
        assertSummaryHasNoChildSemantics("session-row")
    }

    @Test
    fun settingsRowReadsOnce() {
        compose.setContent {
            HapiTheme {
                SettingsRow(
                    label = "开机自启",
                    value = "已开启",
                    description = "登录后自动启动",
                    onClick = {},
                    testTag = "settings-row",
                )
            }
        }
        assertNoDuplicatedAnnouncement()
        assertSingleSummaryContaining("开机自启")
        assertSummaryHasNoChildSemantics("settings-row")
    }
}
