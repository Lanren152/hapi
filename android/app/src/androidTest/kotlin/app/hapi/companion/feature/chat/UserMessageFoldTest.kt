package app.hapi.companion.feature.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.companion.feature.chat.blocks.UserTextBlockView
import app.hapi.companion.feature.settings.ChatDisplaySettings
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.protocol.chat.UserTextBlock
import org.junit.Rule
import org.junit.Test

/**
 * 用户长消息折叠（2026-10-18 曹大人提：十几行的提示词应当折叠）。
 *
 * 判定走 `onTextLayout.hasVisualOverflow`——**软换行也算行数**，所以这里用
 * 「一行一个字」的短行构造：12 行必定超过 5 行的预算，且不依赖屏幕宽度。
 *
 * 断言一律走 `testTag` 而不是按钮文案：跑在前面的用例会把 App 语言改成英文，
 * 硬编码中文串的用例会时红时绿（这个坑 2026-10-13 就踩过一次）。
 *
 * 宿主用可滚动列（和真实聊天一样）：折叠按钮常常落在视口下方，`performScrollTo`
 * 才够得着。
 */
class UserMessageFoldTest {
    @get:Rule val compose = createComposeRule()

    private val longText = (1..12).joinToString("\n") { "第 $it 行" }
    private val foldTag = "user-message-fold"

    private fun mount(text: String, collapse: Boolean) {
        compose.setContent {
            HapiTheme {
                CompositionLocalProvider(
                    LocalChatDisplay provides ChatDisplaySettings(collapseLongUserMessages = collapse),
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        UserTextBlockView(
                            block = UserTextBlock(
                                id = "u-1", localId = null, createdAt = 0L, invokedAt = null,
                                text = text, attachments = null, status = null,
                                originalText = null, meta = null,
                            ),
                            modifier = Modifier,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test fun longMessageFoldsWithAnExpandButton() {
        mount(longText, collapse = true)
        // 按钮只在 `hasVisualOverflow` 为真时出现——它存在本身就说明 12 行被截到了 5 行。
        // （语义树里的 Text 始终是全文，拿它证明「看不见」是证明不了的。）
        compose.onNodeWithTag(foldTag).performScrollTo().assertIsDisplayed()
    }

    @Test fun expandingRevealsTheWholeMessageAndKeepsTheButton() {
        mount(longText, collapse = true)
        compose.onNodeWithTag(foldTag).performScrollTo().performClick()
        compose.waitForIdle()

        compose.onNodeWithText("第 12 行", substring = true).performScrollTo().assertIsDisplayed()
        // 展开后按钮变成「收起」，还在原地。
        compose.onNodeWithTag(foldTag).assertExists()
    }

    @Test fun shortMessageHasNoFoldControl() {
        mount("一句话就够了", collapse = true)
        compose.onNodeWithTag(foldTag).assertDoesNotExist()
    }

    /** 关掉这个开关 = 老行为：多长的消息都铺开，没有折叠按钮。 */
    @Test fun disabledPrefLeavesTheMessageFullyExpanded() {
        mount(longText, collapse = false)
        compose.onNodeWithTag(foldTag).assertDoesNotExist()
        compose.onNodeWithText("第 12 行", substring = true).performScrollTo().assertIsDisplayed()
    }
}
