package app.hapi.companion.feature.chat

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import app.hapi.companion.ui.theme.HapiTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 状态行右侧那颗上下文用量 chip 的**无障碍契约**（2026-10-11）。
 *
 * 背景：改成「进度条 + 百分比」之后，用 uiautomator 抓 dump 看到那颗 chip 的
 * 可点节点 text / content-desc 全空——但 uiautomator 那份是不可靠的（本项目
 * 读屏节点缓存本来就爱陈旧）。写探针打 Compose 语义树才看清：真身是**一个合并
 * 节点**，ContentDescription 带百分比、Text 带百分比、OnClick 在。
 *
 * 这里钉住的就是那个形状——进度条是装饰（不进语义树），读数在文字上，
 * 整块合并成**一个**能点、能读的节点。
 */
class ContextChipA11yTest {
    @get:Rule val compose = createComposeRule()

    private fun mount(contextSize: Double, contextBudget: Double?) {
        compose.setContent {
            HapiTheme {
                ChatStatusLine(
                    active = true,
                    thinking = false,
                    pendingPermissions = 0,
                    contextSize = contextSize,
                    contextBudget = contextBudget,
                    cacheRead = 630_000.0,
                )
            }
        }
    }

    @Test fun chipIsOneClickableNodeCarryingThePercent() {
        mount(contextSize = 632_000.0, contextBudget = 990_000.0)
        val node = compose.onNodeWithTag("chat-context-usage").fetchSemanticsNode()
        val description = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()
        val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString().orEmpty()

        assertTrue("无障碍名里必须带百分比，实际=$description", description.contains("64%"))
        assertTrue("可见文字里必须带百分比，实际=$text", text.contains("64%"))
        assertTrue("必须可点（点开明细）", node.config.contains(SemanticsActions.OnClick))
    }

    /** 没有分母：没有进度可言，退化成纯 token 数——读数照样要能听到。 */
    @Test fun chipFallsBackToTokenCountWithoutBudget() {
        mount(contextSize = 632_000.0, contextBudget = null)
        val node = compose.onNodeWithTag("chat-context-usage").fetchSemanticsNode()
        val description = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()
        val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString().orEmpty()

        assertTrue("没有分母时要报 token 数，实际=$description", description.contains("632k"))
        assertTrue("可见文字也要有 token 数，实际=$text", text.contains("632k"))
        assertTrue("必须可点", node.config.contains(SemanticsActions.OnClick))
    }
}
