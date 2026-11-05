package app.hapi.companion.feature.sessions

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.protocol.wire.SessionSummary
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 分享的「选择会话」页（2026-10-27 曹大人按微信提的改版）。
 *
 * 两条契约：
 * 1. 点会话**不直接发**，先弹确认窗，里面能补一句话；
 * 2. 顶部有「新建对话」，同样走确认窗。
 *
 * 断言全用 testTag：跑在中文/英文不同的设备上结果要一致。
 */
class ShareTargetPickerTest {
    @get:Rule val compose = createComposeRule()

    private fun row(id: String, title: String) = SessionRowUi(
        summary = SessionSummary(id = id, active = false),
        title = title,
        subtitle = null,
        meta = null,
        flavor = "claude",
        unread = false,
    )

    private val sent = AtomicReference<Pair<String, String?>?>(null)
    private val newSessionText = AtomicReference<String?>(null)
    private var newSessionTapped = false

    private fun mount(sharedText: String?) {
        compose.setContent {
            HapiTheme {
                ShareTargetPicker(
                    rows = listOf(row("s1", "记账 APP 开发"), row("s2", "小说窗口")),
                    sharedText = sharedText,
                    sharedFileCount = 0,
                    onSend = { id, text -> sent.set(id to text) },
                    onNewSession = { text -> newSessionTapped = true; newSessionText.set(text) },
                    onCancel = {},
                )
            }
        }
        compose.waitForIdle()
    }

    @Test fun tappingASessionOpensTheConfirmDialogInsteadOfSending() {
        mount(sharedText = "分享过来的一段话")

        compose.onNodeWithTag("share-row-s1").performClick()
        compose.waitForIdle()

        // 还没发：只是弹了确认窗。
        assertEquals("点会话不许直接发出去", null, sent.get())
        compose.onNodeWithTag("share-send").assertIsDisplayed()
    }

    @Test fun confirmDialogPrefillsTheSharedTextAndSendsIt() {
        mount(sharedText = "分享过来的一段话")

        compose.onNodeWithTag("share-row-s1").performClick()
        compose.waitForIdle()

        // 预填的内容就在输入框里，直接发出去时跟着走。
        compose.onNodeWithTag("share-send").performClick()
        compose.waitForIdle()

        assertEquals("s1" to "分享过来的一段话", sent.get())
    }

    @Test fun theUserCanRewriteTheTextBeforeSending() {
        mount(sharedText = "原文")

        compose.onNodeWithTag("share-row-s2").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("share-message").performTextClearance()
        compose.onNodeWithTag("share-message").performTextInput("改成我自己写的")
        compose.onNodeWithTag("share-send").performClick()
        compose.waitForIdle()

        assertEquals("s2" to "改成我自己写的", sent.get())
    }

    @Test fun newSessionEntryExistsAndGoesThroughTheDialog() {
        mount(sharedText = null)

        compose.onNodeWithTag("share-new-session").assertIsDisplayed()
        compose.onNodeWithTag("share-new-session").performClick()
        compose.waitForIdle()

        assertTrue("新建对话也要先确认文字", !newSessionTapped)
        compose.onNodeWithTag("share-message").performTextInput("建一个新的来问")
        compose.onNodeWithTag("share-send").performClick()
        compose.waitForIdle()

        assertTrue("确认后才走新建流程", newSessionTapped)
        assertEquals("建一个新的来问", newSessionText.get())
    }
}
