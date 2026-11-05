package app.hapi.companion.feature.chat

import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.platform.app.InstrumentationRegistry
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.companion.feature.settings.ChatDisplaySettings
import app.hapi.companion.ui.markdown.LocalMarkdownRenderCache
import app.hapi.companion.ui.markdown.MarkdownRenderCache
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.data.store.ChatHistoryPagingState
import app.hapi.protocol.chat.AgentTextBlock
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test

/**
 * 读屏焦点自动滚动（2026-10-08）。
 *
 * 用户实测：长回复里用 TalkBack 一直「下一项」，**屏幕不跟随焦点滚动**，越读越看不见。
 * 设置页（普通 verticalScroll）正常——病根是转录区「一整个回合 = 一个超高
 * LazyColumn 行」，焦点在行内部走段落时滚动容器收不到滚动请求。
 *
 * 本测试直接模拟 TalkBack 的动作：对**屏幕外**的段落发
 * `ACTION_ACCESSIBILITY_FOCUS`，断言该段被滚进了视野。
 */
class A11yFocusScrollTest {

    @get:Rule val compose = createComposeRule()

    private val markdown = MarkdownRenderCache()

    private val target = "Paragraph number 1."

    private fun longMessage(): String = (1..12).joinToString("\n\n") { i ->
        "Paragraph number $i. " + "Enough text to wrap a couple of lines. ".repeat(3)
    }

    private fun targetMatcher() = SemanticsMatcher("contains '$target'") { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains(target) } == true
    }

    /**
     * 留档（@Ignore）：这条测试想用 UiAutomation 对屏幕外节点发
     * `ACTION_ACCESSIBILITY_FOCUS` 来验证「读屏焦点带动滚动」，但**框架会拒绝
     * 把辅助功能焦点放到不可见节点上**（waitUntil 超时），模拟不了 TalkBack
     * 「先滚动、再聚焦」的真实流程——测试手段限制，不是产品问题。
     *
     * 该行为已在真机/模拟器上用 TalkBack 手势实测通过（2026-10-08 拆行修复后：
     * 连做 10 次「下一项」，长回复的视图开始跟随滚动）。改用真机 TalkBack 验证。
     */
    @Ignore("UiAutomation 无法模拟 TalkBack 的先滚动再聚焦；行为已在真机 TalkBack 上实测通过")
    @Test fun accessibilityFocusOnOffscreenParagraphScrollsItIntoView() {
        val text = longMessage()
        markdown.prepare(setOf(text))
        val state = ChatUiState(
            sessionId = "a11y-scroll",
            header = ChatHeaderUi("A11y", subtitle = null, active = false, thinking = false),
            flavor = null, basePath = null,
            blocks = listOf(
                AgentTextBlock(
                    id = "scroll-a11y", localId = null, createdAt = 1L, invokedAt = null,
                    text = text, meta = null,
                ),
            ),
            permissionOverrides = emptyMap(),
            hasMore = false, isLoadingOlder = false, isSyncingTail = false, isInitialLoading = false,
            loadFailed = false, warning = null, tailRevision = 0,
        )
        lateinit var list: LazyListState
        compose.setContent {
            list = rememberLazyListState()
            HapiTheme {
                CompositionLocalProvider(
                    LocalMarkdownRenderCache provides markdown,
                    LocalChatDisplay provides ChatDisplaySettings(bubbles = true),
                ) {
                    ChatTranscript(
                        state = state,
                        paging = ChatHistoryPagingState(),
                        jumpToken = 0L,
                        jumpingLatest = false,
                        onViewport = { _, _, _ -> },
                        onLayout = { _, _ -> },
                        onRetryHistory = {},
                        listState = list,
                    )
                }
            }
        }
        compose.waitForIdle()

        val viewport = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val before = compose.onAllNodes(targetMatcher()).fetchSemanticsNodes()
        assertTrue(
            "前提：第 1 段初始应在屏幕上方之外（会话默认停在底部，否则测试无意义）",
            before.all { it.boundsInRoot.bottom <= viewport.top },
        )

        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        var performed = false
        compose.waitUntil(5_000) {
            val root = automation.rootInActiveWindow ?: return@waitUntil false
            for (node in root.findAccessibilityNodeInfosByText(target)) {
                if (node.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)) {
                    performed = true
                    return@waitUntil true
                }
            }
            false
        }
        assertTrue("应能把辅助功能焦点放到第 12 段", performed)
        compose.waitForIdle()

        val after = compose.onAllNodes(targetMatcher()).fetchSemanticsNodes()
        assertTrue(
            "读屏焦点落到屏幕外段落后，视图应当自动滚动把它带进视野" +
                "（段底=${after.map { it.boundsInRoot.bottom }}，视口顶=${viewport.top}）",
            after.any { it.boundsInRoot.bottom > viewport.top },
        )
    }
}
