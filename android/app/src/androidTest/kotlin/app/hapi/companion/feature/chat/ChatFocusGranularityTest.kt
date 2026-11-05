package app.hapi.companion.feature.chat

import android.content.ClipboardManager
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import app.hapi.companion.feature.chat.blocks.previewToolCall
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.companion.feature.settings.ChatDisplaySettings
import app.hapi.companion.ui.markdown.LocalMarkdownRenderCache
import app.hapi.companion.ui.markdown.MarkdownRenderCache
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.data.store.ChatHistoryPagingState
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.ToolGroupingOptions
import app.hapi.protocol.chat.UserTextBlock
import app.hapi.protocol.chat.VisibleChatBlock
import app.hapi.protocol.chat.buildVisibleChatBlocks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 焦点粒度回归测试（读屏触摸探索）。
 *
 * TalkBack 的「触摸探索」要求 **一个自然段 = 一个语义节点**。消息里任何一层
 * 把子内容合并（`clickable`/`combinedClickable`/`mergeDescendants`）或压在正文
 * 上的非惰性容器（M3 `Surface` 内部那个空 `pointerInput(Unit) {}`、
 * `horizontalScroll`/`SelectionContainer` 注册的滚动手势）都会让段落摸不到。
 *
 * 这里用**真实容器**（[ChatTranscript] → [AgentTurnGroupView] → `MessageFrame`
 * → `Markdown`）渲染，然后逐个断言：
 *  1. 每个自然段都是自己一个节点（不是被合并的大容器）；
 *  2. 这些段落节点的**祖先链上没有任何可点击容器**；
 *  3. 正文里不出现嵌套的横向滚动容器。
 *
 * 之前的回归就是这么来的：整条消息一个 `combinedClickable` / 外层一个 M3
 * `Surface`，正文于是整块只剩一个焦点。
 */
class ChatFocusGranularityTest {

    @get:Rule val compose = createComposeRule()

    private val markdown = MarkdownRenderCache()

    private val p1 = "Alpha paragraph one."
    private val p2 = "Beta paragraph two."
    private val p3 = "Gamma paragraph three."
    private val prose = "$p1\n\n$p2\n\n$p3"

    private val richProse = buildString {
        appendLine("Look at the table below.")
        appendLine()
        appendLine("| File | Added |")
        appendLine("| --- | ---: |")
        appendLine("| a.kt | 12 |")
        appendLine()
        appendLine("And the code:")
        appendLine()
        appendLine("```kotlin")
        appendLine("val cursor = MessagePosition(at, seq)")
        appendLine("```")
        appendLine()
        appendLine("That is all.")
    }

    private fun agent(id: String, text: String) = AgentTextBlock(
        id = id, localId = null, createdAt = 1L, invokedAt = null, text = text, meta = null,
    )

    private fun mount(blocks: List<VisibleChatBlock>) {
        markdown.prepare(blocks.mapNotNull { (it as? AgentTextBlock)?.text }.toSet())
        val state = ChatUiState(
            sessionId = "a11y-granularity",
            header = ChatHeaderUi("A11y", subtitle = null, active = false, thinking = false),
            flavor = null, basePath = "/repo", blocks = blocks, permissionOverrides = emptyMap(),
            hasMore = false, isLoadingOlder = false, isSyncingTail = false, isInitialLoading = false,
            loadFailed = false, warning = null, tailRevision = 0,
        )
        compose.setContent {
            val list = rememberLazyListState()
            HapiTheme(darkTheme = false) {
                CompositionLocalProvider(
                    LocalMarkdownRenderCache provides markdown,
                    LocalChatDisplay provides ChatDisplaySettings(bubbles = true, foldProcess = false),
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
        android.util.Log.i("HapiA11y", "tree =\n" + compose.onRoot().printToString(maxDepth = 40))
    }

    /** 文本项只有一个、且就等于这一段 —— 说明它是独立焦点，不是合并出来的容器。 */
    private fun ownNodes(text: String): List<SemanticsNode> = compose.onAllNodes(
        SemanticsMatcher("own text node '$text'") { node ->
            val entries = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text.trim() }
            entries != null && entries.size == 1 && entries[0] == text
        },
    ).fetchSemanticsNodes()

    private fun assertOwnParagraphs(vararg paragraphs: String) {
        paragraphs.forEach { paragraph ->
            assertEquals(
                "每个自然段必须是独立焦点（不能被合并成整块）: \"$paragraph\"",
                1, ownNodes(paragraph).size,
            )
            var cursor: SemanticsNode? = ownNodes(paragraph).single().parent
            while (cursor != null) {
                assertTrue(
                    "段落 \"$paragraph\" 的祖先不该是可点击容器，否则整条消息并成一个焦点",
                    cursor.config.getOrNull(SemanticsActions.OnClick) == null,
                )
                cursor = cursor.parent
            }
        }
    }

    private fun horizontalScrollerCount(): Int = compose.onAllNodes(
        SemanticsMatcher("horizontally scrollable") { node ->
            node.config.contains(SemanticsProperties.HorizontalScrollAxisRange)
        },
    ).fetchSemanticsNodes().size

    @Test fun plainProseKeepsOneFocusPerParagraph() {
        mount(listOf(agent("a1", prose)))
        assertOwnParagraphs(p1, p2, p3)
    }

    @Test fun markdownTableAndCodeBlockKeepParagraphGranularity() {
        mount(listOf(agent("a2", richProse)))
        assertOwnParagraphs(
            "Look at the table below.",
            "File", "Added", "a.kt", "12",
            "And the code:",
            "val cursor = MessagePosition(at, seq)",
            "That is all.",
        )
        assertEquals(
            "正文里不允许出现嵌套横向滚动容器 —— 它会截断触摸探索的悬停命中",
            0, horizontalScrollerCount(),
        )
    }

    /**
     * 宽表格契约（2026-10-08 曹大人二次定稿）：**允许内部横向拖动**。
     *
     * 早先为了「不出现滚动容器」把列压进屏幕宽度，结果内容一多表格被拉得极长、
     * 操作效率很差；实际使用中横向拖动下读屏操作无缝。所以现在：窄表不留任何
     * 滚动容器（无谓的滚动会截断悬停命中），宽表保留自然列宽 + 内部横向滚动，
     * 并且每个单元格仍是各自独立的焦点。
     */
    @Test fun wideTableKeepsNaturalColumnsAndFocusableCells() {
        val wide = buildString {
            appendLine("| 列一 | 列二 | 列三 |")
            appendLine("| --- | --- | --- |")
            repeat(3) { i ->
                appendLine(
                    "| 第一列的宽内容第 $i 行把自然宽度撑爆 | 第二列的宽内容第 $i 行把自然宽度撑爆 " +
                        "| 第三列的宽内容第 $i 行把自然宽度撑爆 |",
                )
            }
        }
        mount(listOf(agent("a-wide", wide)))
        // 宽表应当有横向滚动容器（自然列宽放不下），且提供全屏预览入口。
        assertEquals("宽表应保留内部横向拖动", 1, horizontalScrollerCount())
        compose.onNodeWithTag("table-preview-open").assertExists()
        // 单元格仍是各自独立的焦点（不被滚动容器吞掉）。
        assertOwnParagraphs(
            "第一列的宽内容第 0 行把自然宽度撑爆",
            "第二列的宽内容第 2 行把自然宽度撑爆",
            "列三",
        )
    }

    /** 多列表格：允许横向拖动，但列头仍按列序各自成焦点，预览入口在。 */
    @Test fun manyColumnTableKeepsFocusableHeaders() {
        val header = (1..8).joinToString(" | ") { "列头$it" }
        val divider = (1..8).joinToString(" | ") { "---" }
        val dataRow = (1..8).joinToString(" | ") { "数据$it 内容" }
        val table = "| $header |\n| $divider |\n| $dataRow |"
        mount(listOf(agent("a-cols", table)))
        assertEquals("宽表应保留内部横向拖动", 1, horizontalScrollerCount())
        compose.onNodeWithTag("table-preview-open").assertExists()
        assertOwnParagraphs("列头1", "列头4", "列头8")
        val lefts = (1..8).map {
            compose.onNodeWithText("列头$it").getUnclippedBoundsInRoot().left
        }
        assertEquals("列头应按列序排列", lefts.sorted(), lefts)
    }

    @Test fun toolCallsDoNotSwallowProse() {
        val group = buildVisibleChatBlocks(
            listOf(
                previewToolCall("t1", "Read", input = mapOf("file_path" to "/repo/a.kt")),
                previewToolCall("t2", "Bash", input = mapOf("command" to "bun test")),
            ),
            ToolGroupingOptions(hasMoreMessages = false),
        )
        mount(listOf(agent("a3", prose)) + group)
        assertOwnParagraphs(p1, p2, p3)
    }

    @Test fun userMessageKeepsParagraphGranularity() {
        mount(listOf(UserTextBlock("u1", null, 1L, null, prose, null, null, null, null)))
        assertOwnParagraphs(p1, p2, p3)
    }

    @Test fun longAgentReplyKeepsCopyActionAndFullClipboard() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val longText = "Long agent paragraph. ".repeat(500)
        mount(listOf(agent("copy-long", longText)))

        val copyLabel = context.getString(app.hapi.companion.R.string.chat_copy_message)
        compose.onNodeWithContentDescription(copyLabel)
            .assertIsDisplayed()
            .performTouchInput { click() }
        compose.runOnIdle {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            assertEquals(longText, clipboard.primaryClip!!.getItemAt(0).text.toString())
        }
    }

    @Test fun listItemsAreOwnFocusAndBulletsStayDecorative() {
        mount(listOf(agent("a4", "- 数字样式\n- 数字颜色\n- 数字字号")))
        assertOwnParagraphs("数字样式", "数字颜色", "数字字号")
        assertEquals("普通圆点只是装饰，不该单独占一个朗读焦点", 0, ownNodes("•").size)
    }
}
