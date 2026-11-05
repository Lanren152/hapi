package app.hapi.companion.feature.sessions

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import app.hapi.companion.ui.theme.HapiTheme
import org.junit.Rule
import org.junit.Test

/**
 * 重命名弹窗的「一键清空」（2026-11-02 曹大人提）。
 *
 * 默认名是按发送内容第一句生成的，通常要整条换掉；一个个删太慢。
 * 清空之后字段为空，清空键自己隐藏 —— 用它当断言，不依赖本地化文案。
 */
class RenameSessionDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test fun clearButtonEmptiesThePrefilledName() {
        compose.setContent {
            HapiTheme {
                RenameSessionDialog(
                    initialName = "帮我看看这个报错，另外把测试跑一遍",
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("rename-clear").assertExists()
        compose.onNodeWithTag("rename-clear").performClick()
        compose.waitForIdle()

        // 字段空了，清空键随之消失。
        compose.onNodeWithTag("rename-clear").assertDoesNotExist()
    }
}
