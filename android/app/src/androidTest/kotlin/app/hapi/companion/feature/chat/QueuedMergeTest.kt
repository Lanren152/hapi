package app.hapi.companion.feature.chat

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.hapi.companion.R
import app.hapi.companion.feature.chat.composer.QueuedMessagesBar
import app.hapi.companion.ui.theme.HapiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 排队消息合并（2026-10-11，对齐 web `QueuedMessagesBar.tsx` 的
 * `getMergeEligibleMessages` / `handleMerge`）。
 *
 * 这里钉三件事：资格判定、按钮门槛、按钮的可用态与可读性。行内的合并竞态
 * （invoked / busy / 草稿保护）走的是既有取消管道，靠 `ChatNotice` 表达，
 * 端到端要真机验。
 */
class QueuedMergeTest {
    @get:Rule val compose = createComposeRule()

    private fun row(
        id: String,
        text: String = "hello",
        scheduledAt: Long? = null,
        indeterminate: Boolean = false,
        attachmentNames: List<String> = emptyList(),
    ) = QueuedRowUi(
        id = id,
        localId = id,
        text = text,
        attachmentNames = attachmentNames,
        scheduledAt = scheduledAt,
        canAct = true,
        canSteer = false,
        indeterminate = indeterminate,
        canMerge = isMergeEligible(scheduledAt, indeterminate, text, attachmentNames),
    )

    @Test fun eligibilityNeedsAllFourConditions() {
        assertTrue("立即排队 + 纯文本非空 = 能合", isMergeEligible(null, false, "hi", emptyList()))
        assertFalse("定时的不能合", isMergeEligible(1_000L, false, "hi", emptyList()))
        assertFalse("结果未确认的不能合", isMergeEligible(null, true, "hi", emptyList()))
        assertFalse("空文本不能合", isMergeEligible(null, false, "", emptyList()))
        assertFalse("带附件的不能合", isMergeEligible(null, false, "hi", listOf("report.pdf")))
    }

    @Test fun gateNeedsAtLeastTwoEligible() {
        assertEquals(0, mergeEligibleCount(listOf(row("a", scheduledAt = 1L), row("b", indeterminate = true))))
        assertEquals(1, mergeEligibleCount(listOf(row("a"), row("b", scheduledAt = 1L))))
        assertEquals(2, mergeEligibleCount(listOf(row("a"), row("b"))))
        // 定时/带附件的留在队列里不动，不参与计数。
        assertEquals(2, mergeEligibleCount(listOf(row("a"), row("b"), row("c", attachmentNames = listOf("x.zip")))))
    }

    @Test fun mergeButtonHiddenBelowTwoEligible() {
        compose.setContent {
            HapiTheme {
                QueuedMessagesBar(
                    rows = listOf(row("a"), row("b", scheduledAt = 1L)),
                    onSteer = {}, onRetry = {}, onEdit = {}, onCancel = {},
                )
            }
        }
        compose.onAllNodesWithTag("chat-queued-merge").assertCountEquals(0)
    }

    @Test fun mergeButtonClickRunsTheMerge() {
        var merged = false
        compose.setContent {
            HapiTheme {
                QueuedMessagesBar(
                    rows = listOf(row("a"), row("b")),
                    onSteer = {}, onRetry = {}, onEdit = {}, onCancel = {},
                    onMerge = { merged = true },
                )
            }
        }
        compose.onNodeWithTag("chat-queued-merge").assertIsDisplayed().performClick()
        assertTrue("点了合并要回调上去", merged)
    }

    /** 按钮要**有可见文字**（读屏靠文字拿到名字），飞行中禁用。 */
    @Test fun mergeButtonHasVisibleLabelAndDisablesPending() {
        compose.setContent {
            HapiTheme {
                QueuedMessagesBar(
                    rows = listOf(row("a"), row("b")),
                    onSteer = {}, onRetry = {}, onEdit = {}, onCancel = {},
                    mergePending = true,
                )
            }
        }
        compose.onNodeWithText(
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .targetContext.getString(R.string.chat_queued_merge),
        ).assertIsDisplayed()
        compose.onNodeWithTag("chat-queued-merge").assertIsNotEnabled()
    }
}
