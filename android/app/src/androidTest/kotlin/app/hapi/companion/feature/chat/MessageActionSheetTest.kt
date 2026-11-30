package app.hapi.companion.feature.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.hapi.companion.ui.theme.HapiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

/**
 * 长按/「⋯」菜单的无障碍契约：8 类动作都必须是带中文名称的单个 Button，
 * 点击后先收起再执行。长按本身没有语义，读屏用户由尾部「⋯」进入同一菜单。
 */
class MessageActionSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test fun allEightActionsAreNamedButtonsAndClickDismissesFirst() {
        val labels = listOf(
            "复制整条回复",
            "查看回复详情",
            "复制这一段",
            "引用这一段",
            "自由复制",
            "从这里分叉",
            "复制",
            "从这条分叉",
        )
        var open by mutableStateOf(true)
        val selected = mutableStateOf("")

        compose.setContent {
            HapiTheme {
                if (open) {
                    MessageActionSheet(
                        actions = labels.map { label ->
                            MessageActionItem(label) { selected.value = label }
                        },
                        onDismiss = { open = false },
                    )
                }
            }
        }
        compose.waitForIdle()

        labels.forEach { label ->
            compose.onNodeWithText(label)
                .assertHasClickAction()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            compose.onNodeWithContentDescription(label).assertExists()
        }

        compose.onNodeWithText(labels.first()).performClick()
        compose.waitForIdle()
        assertFalse(open)
        assertEquals(labels.first(), selected.value)
    }
}
