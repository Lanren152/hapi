package app.hapi.companion.feature.sessions

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import app.hapi.companion.R
import app.hapi.companion.ui.theme.HapiTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 「管家 / 任务窗口」的防误删确认（2026-11-25）。
 *
 * 带标记的会话，删除/归档第一步只显示提醒；真正执行前必须再过一道
 * 「再次确认」。文案走资源读取，不写死字面量——设备语言会变。
 */
class SessionMarkDialogTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun text(id: Int): String = context.getString(id)

    private fun showScopeDialog(
        warning: String,
        destructive: Boolean,
        onSingle: () -> Unit,
    ) {
        // 主题背景有一层无限「呼吸」动画；自动推进时钟会让 waitForIdle 永远等下去。
        compose.mainClock.autoAdvance = false
        compose.setContent {
            HapiTheme(ambientMotion = false) {
                SessionScopeDialog(
                    title = "范围",
                    body = "1 个子会话",
                    note = null,
                    singleLabel = "只处理这一条",
                    cascadeLabel = "连同子会话一起",
                    cascadeEnabled = true,
                    destructive = destructive,
                    warning = warning,
                    onSingle = { onSingle() },
                    onCascade = { _ -> },
                    onDismiss = {},
                )
            }
        }
        settle()
    }

    /** 手动推进一帧再等重组完成；`autoAdvance = false` 时 waitForIdle 不会自己走时钟。 */
    private fun settle() {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    @Test
    fun deleteWarningNeedsASecondConfirmation() {
        var deleted = false
        showScopeDialog(
            warning = text(R.string.session_mark_delete_warning),
            destructive = true,
            onSingle = { deleted = true },
        )

        compose.onNodeWithTag("session-mark-warning").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.session_mark_delete_warning)).assertIsDisplayed()
        compose.onNodeWithText("只处理这一条").performClick()
        settle()

        compose.onNodeWithText(text(R.string.sessions_confirm_again)).assertIsDisplayed()
        assertFalse("第一步不能直接把会话删掉", deleted)

        compose.onNodeWithText(text(R.string.session_mark_confirm)).performClick()
        assertTrue(deleted)
    }

    @Test
    fun archiveWarningUsesTheWakeUpWordingAndAsksAgain() {
        var archived = false
        showScopeDialog(
            warning = text(R.string.session_mark_archive_warning),
            destructive = false,
            onSingle = { archived = true },
        )

        compose.onNodeWithTag("session-mark-warning").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.session_mark_archive_warning)).assertIsDisplayed()
        // 归档和删除不是一回事：这里不能误显示删除警告。
        compose.onNodeWithText(text(R.string.session_mark_delete_warning)).assertDoesNotExist()

        compose.onNodeWithText("只处理这一条").performClick()
        settle()
        compose.onNodeWithText(text(R.string.sessions_confirm_again)).assertIsDisplayed()
        assertFalse("第一步不能直接归档", archived)

        compose.onNodeWithText(text(R.string.session_mark_confirm)).performClick()
        assertTrue(archived)
    }
}
