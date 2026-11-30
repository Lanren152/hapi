package app.hapi.companion.feature.chat

import android.content.Context
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import app.hapi.companion.R
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.feature.settings.ChatDisplaySettings
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.data.store.ChatHistoryPagingState
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.companion.ui.markdown.MarkdownRenderCache
import app.hapi.companion.ui.markdown.LocalMarkdownRenderCache
import app.hapi.protocol.chat.VisibleChatBlock
import app.hapi.protocol.chat.ToolGroupBlock
import app.hapi.protocol.chat.UserTextBlock
import app.hapi.protocol.chat.ToolGroupingOptions
import app.hapi.protocol.chat.ToolPermission
import app.hapi.protocol.chat.buildVisibleChatBlocks
import app.hapi.companion.feature.chat.blocks.previewToolCall
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ChatTranscriptTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var list: LazyListState
    private lateinit var scope: CoroutineScope
    private val layoutVersion = AtomicLong(-1)
    private val needsOlder = AtomicReference(false)
    private val viewportReports = AtomicReference<List<Boolean>>(emptyList())
    private val shown = mutableStateOf(true)
    private val jumpToken = mutableStateOf(0L)
    private val state = mutableStateOf(makeState(emptyList()))
    private val markdown = MarkdownRenderCache()
    /** 「引用这一段」交回来的文本（长按菜单用例断言用）。 */
    private val quoted = AtomicReference<String?>(null)
    private val viewportHeight = mutableStateOf<Dp?>(null)

    @OptIn(InternalComposeTracingApi::class)
    @Test fun scrollingDoesNotRecomposeTheTranscriptOrRepeatUnchangedDemand() {
        val compositions = AtomicLong()
        Composer.setTracer(object : CompositionTracer {
            override fun isTraceInProgress() = true
            override fun traceEventEnd() = Unit
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                if (info.startsWith("app.hapi.companion.feature.chat.ChatTranscript (")) compositions.incrementAndGet()
            }
        })
        try {
            mount(turns(0..399))
            assertTrue("Tracer must observe the real transcript, not a test wrapper", compositions.get() > 0)
            browse(350, 37)
            val before = anchor()
            compositions.set(0)
            viewportReports.set(emptyList())
            compose.runOnIdle { scope.launch { list.animateScrollBy(1200f, tween(600)) } }
            compose.waitForIdle()
            assertTrue("The performance probe must actually cross rows", anchor().first != before.first)
            val count = compositions.get()
            android.util.Log.i("HapiScrollPerf", "800-row scroll: transcript compositions=$count, viewport reports=${viewportReports.get().size}")
            assertTrue("Transcript recomposed $count times during a history scroll", count <= 2)
            assertTrue("Unchanged viewport demand was republished ${viewportReports.get().size} times", viewportReports.get().size <= 1)
        } finally {
            Composer.setTracer(null)
        }
    }

    private fun rows(range: IntRange): List<VisibleChatBlock> = range.map {
        AgentTextBlock(
            id = "message-$it", localId = null, createdAt = it.toLong(), invokedAt = it.toLong(),
            text = "Message $it\n\n" + ("Variable-height history content. ".repeat(1 + it % 5)), meta = null,
        )
    }

    private fun userMsg(id: String, localId: String? = null) = UserTextBlock(
        id = id, localId = localId, createdAt = 0L, invokedAt = null, text = "u $id",
        attachments = null, status = null, originalText = null, meta = null,
    )

    /**
     * 「用户 + Agent 回合」交替的历史。**分组后 1 个连续的非用户区块串 = 1 个转录行**
     * （见 groupTranscriptItems），纯 agent 数据会整段塌成一行、行号断言全部失准——
     * 所以需要用户消息做回合边界，让转录区真的有很多行。
     */
    private fun turns(range: IntRange): List<VisibleChatBlock> = range.flatMap { i ->
        listOf(userMsg("u-$i"), rows(i..i).single())
    }

    private fun makeState(
        blocks: List<VisibleChatBlock>,
        forkAtMessage: Boolean = false,
        historyPoints: Set<String> = emptySet(),
    ) = ChatUiState(
        sessionId = "layout-test",
        header = ChatHeaderUi("Layout test", active = false, thinking = false, subtitle = null),
        flavor = null, basePath = null, blocks = blocks, permissionOverrides = emptyMap(),
        hasMore = true, isLoadingOlder = false, isSyncingTail = false, isInitialLoading = false,
        loadFailed = false, warning = null, tailRevision = 0,
        forkAtMessage = forkAtMessage, historyPoints = historyPoints,
    )

    private fun mount(
        blocks: List<VisibleChatBlock>,
        restoration: StateRestorationTester? = null,
        /** 过程折叠开关；存量用例一律 false（它们测的是别的契约）。 */
        foldProcess: Boolean = false,
        /** 分叉：能力位 + 原生落点集合（只有两条都命中才出「从这条分叉」）。 */
        forkAtMessage: Boolean = false,
        historyPoints: Set<String> = emptySet(),
        /** 转录区空白时的自救回调（见 emptyTranscriptAsksForOlderHistory）。 */
        onNeedOlder: () -> Unit = {},
    ) {
        markdown.prepare(blocks.mapNotNull { (it as? AgentTextBlock)?.text ?: (it as? AgentReasoningBlock)?.text }.toSet())
        state.value = makeState(blocks, forkAtMessage = forkAtMessage, historyPoints = historyPoints)
        val content: @Composable () -> Unit = {
            val savedScreens = rememberSaveableStateHolder()
            if (shown.value) savedScreens.SaveableStateProvider(state.value.sessionId) {
                list = rememberLazyListState()
                scope = rememberCoroutineScope()
                HapiTheme {
                    CompositionLocalProvider(
                        LocalMarkdownRenderCache provides markdown,
                        LocalChatDisplay provides ChatDisplaySettings(foldProcess = foldProcess),
                    ) {
                        ChatTranscript(
                            state = state.value, paging = ChatHistoryPagingState(), jumpToken = jumpToken.value,
                            jumpingLatest = false, onViewport = { follows, needs, _ ->
                                viewportReports.set(viewportReports.get() + follows)
                                needsOlder.set(needs)
                            },
                            onLayout = { version, _ -> layoutVersion.set(version) },
                            onRetryHistory = {}, listState = list,
                            onQuote = { quoted.set(it) },
                            onNeedOlder = onNeedOlder,
                            modifier = viewportHeight.value?.let { Modifier.height(it) } ?: Modifier,
                        )
                    }
                }
            }
        }
        if (restoration == null) compose.setContent(content) else restoration.setContent(content)
        compose.waitUntil(10_000) { layoutVersion.get() == 0L }
        compose.waitForIdle()
    }

    private fun browse(index: Int, offset: Int) {
        compose.onNodeWithTag("chat-transcript").performTouchInput { swipeDown(durationMillis = 400) }
        compose.runOnIdle { scope.launch { list.scrollToItem(index, offset) } }
        compose.waitForIdle()
        compose.runOnIdle {
            val info = list.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull()
            android.util.Log.i(
                "TranscriptDiag",
                "browse($index,$offset) -> first=${first?.key}#${first?.index}@${first?.offset} " +
                    "visible=${info.visibleItemsInfo.size} total=${info.totalItemsCount} " +
                    "canFwd=${list.canScrollForward} canBack=${list.canScrollBackward}",
            )
        }
    }

    /**
     * 阅读锚点 = 第一个**真正与视口重叠**的非头部行。
     * 不能直接取 `visibleItemsInfo.first()`——其中包含紧挨视口上方、位于复用缓存里的
     * item（offset + size <= 0），它根本没显示，会把锚点报歪一行。
     */
    private fun anchor(): Pair<Any, Int> = compose.runOnIdle {
        list.layoutInfo.visibleItemsInfo
            .first { it.key != "chat-history-control" && it.offset + it.size > 0 }
            .let { it.key to it.offset }
    }

    @Test fun planUpdatesAndRecyclingPreserveTheReadingAnchor() {
        fun plan(text: String) = previewToolCall("proposal", "ExitPlanMode", input = mapOf("plan" to text))
        val initial = "# Visible proposal\n\nRead the plan without tapping a tool."
        markdown.prepare(setOf(initial))
        // 用户消息做回合边界；拆行后行号 = markdown 块数（rows 每条约 2 段）。
        mount(rows(0..19) + userMsg("u-plan") + plan(initial) + rows(21..79))
        browse(42, 0)
        compose.onNodeWithText("Visible proposal").assertIsDisplayed()
        val before = anchor()
        val updated = "# Revised proposal\n\n" + "More plan detail. ".repeat(100)
        markdown.prepare(setOf(updated))
        compose.runOnIdle {
            state.value = state.value.copy(
                blocks = rows(0..19) + userMsg("u-plan") + plan(updated) + rows(21..79),
                messagesVersion = 1,
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText("Revised proposal").assertIsDisplayed()
        assertEquals(before, anchor())
        browse(1, 0)
        browse(42, 0)
        compose.onNodeWithText("Revised proposal").assertIsDisplayed()
        compose.onNodeWithText("Visible proposal").assertDoesNotExist()
    }

    @Test fun tailStillFollowsTallRowGrowthAppendsAndViewportResize() {
        mount(rows(0..39))
        fun assertFollowing() {
            compose.waitForIdle()
            compose.runOnIdle { assertTrue("Live tail must remain visible", !list.canScrollForward) }
            assertEquals(true, viewportReports.get().last())
        }
        assertFollowing()
        compose.runOnIdle {
            val last = state.value.blocks.last() as AgentTextBlock
            val text = last.text + "\n\n" + "Growing the live row beyond the viewport. ".repeat(100)
            markdown.prepare(setOf(text))
            state.value = state.value.copy(
                blocks = state.value.blocks.dropLast(1) + AgentTextBlock(
                    id = last.id, localId = null, createdAt = last.createdAt, invokedAt = last.invokedAt,
                    text = text, meta = null,
                ), messagesVersion = 1,
            )
        }
        assertFollowing()
        compose.runOnIdle { state.value = state.value.copy(blocks = state.value.blocks + rows(40..41), messagesVersion = 2) }
        assertFollowing()
        compose.runOnIdle { viewportHeight.value = 360.dp }
        assertFollowing()
    }

    private fun mountWithGroupSummary(restoration: StateRestorationTester? = null): ToolGroupBlock {
        val tools = (1..12).map { previewToolCall("group-child-$it", "Read", input = mapOf("file_path" to "file-$it.txt")) }
        val group = buildVisibleChatBlocks(tools, ToolGroupingOptions(hasMoreMessages = false))
            .filterIsInstance<ToolGroupBlock>().single()
        assertTrue(!group.defaultOpen)
        // 用户消息做边界：工具组与它之后的正文同属一个转录行（行号 = 头部 + 回合）。
        mount(rows(0..24) + userMsg("u-group") + group + rows(25..79), restoration)
        // Keep the preceding row outside the content-padding/spacing band.
        // Exercise a partially visible summary, not an item-boundary ambiguity.
        browse(52, 20)
        return group
    }

    /**
     * 群组行「点开原地展开」（2026-10-09）：点一下就地铺出每条工具 + 尾部入口，
     * 再点收回；锚点（组行本身）不动，只往下长。
     */
    @Test fun expandingGroupSplicesChildRowsAndCollapsesBack() {
        val group = mountWithGroupSummary()
        val collapsed = list.layoutInfo.totalItemsCount
        assertEquals(group.id, anchor().first)
        compose.onNodeWithText("12 tools").performClick()
        compose.waitForIdle()
        // 12 条工具行 + 1 条「单独页面查看全部」入口。
        compose.runOnIdle { assertEquals(collapsed + 13, list.layoutInfo.totalItemsCount) }
        assertEquals("展开只往下长，锚点不动", group.id, anchor().first)
        val childTitle = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.tool_read_file) + " · file-1.txt"
        compose.onAllNodesWithText(childTitle).assertCountEquals(1)
        // 尾部入口在 12 条子行之后（列表 index 65 = 组行 52 + 13），滚过去看它一眼。
        compose.runOnIdle { scope.launch { list.scrollToItem(65) } }
        compose.waitForIdle()
        compose.onNodeWithTag("chat-group-browser-${group.id}").assertIsDisplayed()
        // 收回：滚回组头再点，子行整体消失。
        compose.runOnIdle { scope.launch { list.scrollToItem(52, 20) } }
        compose.waitForIdle()
        compose.onNodeWithText("12 tools").performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(collapsed, list.layoutInfo.totalItemsCount) }
        compose.onAllNodesWithText(childTitle).assertCountEquals(0)
        compose.onNodeWithTag("chat-group-browser-${group.id}").assertDoesNotExist()
    }

    /** 展开状态跟着页面状态一起恢复（记住了，回来还是展开的）。 */
    @Test fun expandedGroupSurvivesStateRestoration() {
        val restoration = StateRestorationTester(compose)
        mountWithGroupSummary(restoration)
        compose.onNodeWithText("12 tools").performClick()
        compose.waitForIdle()
        val expanded = list.layoutInfo.totalItemsCount
        val childTitle = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.tool_read_file) + " · file-1.txt"
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(expanded, list.layoutInfo.totalItemsCount) }
        compose.onAllNodesWithText(childTitle).assertCountEquals(1)
    }

    @Test fun navigationReturnPreservesGroupSummaryAnchor() {
        mountWithGroupSummary()
        val before = anchor()
        compose.runOnIdle { shown.value = false }
        compose.waitForIdle()
        viewportReports.set(emptyList())
        compose.runOnIdle { shown.value = true }
        assertHistoryRestored(before)
    }

    @Test fun savedInstanceStateRestoresGroupSummaryAnchor() {
        val restoration = StateRestorationTester(compose)
        mountWithGroupSummary(restoration)
        val before = anchor()
        viewportReports.set(emptyList())
        restoration.emulateSavedInstanceStateRestore()
        assertHistoryRestored(before)
    }

    /**
     * 「过程折叠」（2026-10-10，方向 C）：一个回合里的思考/工具收成一行
     * 「过程 · 思考 N · 工具 M」，**正文原地不动**；夹着正文的过程段各折各的。
     */
    @Test fun processFoldCollapsesProcessRunAndKeepsProseInPlace() {
        val block = AgentTextBlock(
            id = "a1", localId = null, createdAt = 0L, invokedAt = null,
            text = "正文段落在这里", meta = null,
        )
        val reasoning1 = AgentReasoningBlock(
            id = "r1", localId = null, createdAt = 0L, invokedAt = null, text = "想一下", meta = null,
        )
        val reasoning2 = AgentReasoningBlock(
            id = "r2", localId = null, createdAt = 0L, invokedAt = null, text = "再想一下", meta = null,
        )
        // 一个回合：[思考][工具][正文][思考]——折叠后 = 过程行 + 正文行 + 过程行。
        markdown.prepare(setOf("正文段落在这里"))
        mount(
            listOf(reasoning1, previewToolCall("t1", "Read", input = mapOf("file_path" to "a.kt")), block, reasoning2),
            foldProcess = true,
        )
        compose.onNodeWithTag("process-fold-process:r1:0").assertIsDisplayed()
        compose.onNodeWithTag("process-fold-process:r1:1").assertIsDisplayed()
        compose.onNodeWithText("正文段落在这里", substring = true).assertIsDisplayed()
        val collapsed = list.layoutInfo.totalItemsCount
        // 展开第一段过程：子行接回来（行数变多），正文纹丝不动。
        compose.onNodeWithTag("process-fold-process:r1:0").performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertTrue("展开后应多出子行", list.layoutInfo.totalItemsCount > collapsed) }
        compose.onNodeWithText("正文段落在这里", substring = true).assertIsDisplayed()
        // 收回：行数还原。
        compose.onNodeWithTag("process-fold-process:r1:0").performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(collapsed, list.layoutInfo.totalItemsCount) }
    }

    /** 折叠的组不管数据怎么更新/恢复，都不铺子行（子行只在展开时出现）。 */
    @Test fun collapsedGroupNeverSplicesInlineChildrenAfterUpdates() {
        val restoration = StateRestorationTester(compose)
        val group = mountWithGroupSummary(restoration)
        compose.runOnIdle {
            state.value = state.value.copy(blocks = rows(0..79), messagesVersion = 1)
        }
        compose.waitForIdle()
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle {
            state.value = state.value.copy(
                blocks = rows(0..24) + userMsg("u-group") + group + rows(25..79),
                messagesVersion = 2,
            )
        }
        browse(52, 20)
        compose.onNodeWithTag("chat-row-${group.id}").assertIsDisplayed()
        compose.onNodeWithTag("chat-row-group-child-1").assertDoesNotExist()
        compose.onNodeWithTag("chat-group-browser-${group.id}").assertDoesNotExist()
        compose.runOnIdle { assertEquals(163, list.layoutInfo.totalItemsCount) }
    }

    private fun assertHistoryRestored(before: Pair<Any, Int>) {
        compose.waitForIdle()
        assertEquals(before, anchor())
        compose.onNodeWithTag("chat-latest").assertIsDisplayed()
        assertTrue("Restored viewport must never report tail mode", viewportReports.get().let {
            it.isNotEmpty() && it.none { follows -> follows }
        })
        // A genuinely new command must still work after ignoring the old one.
        compose.runOnIdle { jumpToken.value += 1 }
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(!list.canScrollForward) }
        assertEquals(true, viewportReports.get().last())
    }

    @Test fun navigationReturnRestoresHistoryIntentAndDoesNotReplayConsumedJump() {
        jumpToken.value = 1
        mount(turns(0..39))
        browse(25, 37)
        val before = anchor()
        compose.runOnIdle { shown.value = false }
        compose.waitForIdle()
        viewportReports.set(emptyList())
        compose.runOnIdle { shown.value = true }
        assertHistoryRestored(before)
    }

    @Test fun savedInstanceStateRestoresReadingPositionAndConsumedJumpTogether() {
        val restoration = StateRestorationTester(compose)
        jumpToken.value = 3
        mount(turns(0..39), restoration)
        browse(25, 37)
        val before = anchor()
        viewportReports.set(emptyList())
        restoration.emulateSavedInstanceStateRestore()
        assertHistoryRestored(before)
    }

    @Test fun recreatedViewModelRebasesJumpTokensWithoutTakingOverHistory() {
        val restoration = StateRestorationTester(compose)
        jumpToken.value = 1
        mount(turns(0..39), restoration)
        browse(25, 37)
        val before = anchor()
        // A new ViewModel starts at zero, independent of saved Compose state.
        compose.runOnIdle { jumpToken.value = 0 }
        compose.waitForIdle()
        viewportReports.set(emptyList())
        restoration.emulateSavedInstanceStateRestore()
        assertHistoryRestored(before)
    }

    @Test fun prependPreservesLatestReaderPositionWithBoundedWindowTrimming() {
        mount(turns(100..179))
        browse(15, 19)
        compose.runOnIdle { scope.launch { list.scrollToItem(21, 31) } }
        compose.waitForIdle()
        val before = anchor()
        compose.runOnIdle {
            state.value = state.value.copy(
                blocks = turns(80..89) + state.value.blocks.dropLast(20),
                historyVersion = 1, messagesVersion = 1,
            )
        }
        compose.waitUntil(10_000) { layoutVersion.get() == 1L }
        compose.waitForIdle()
        val after = anchor()
        assertEquals(before.first, after.first)
        assertTrue("Extra anchor displacement: " + (after.second - before.second), kotlin.math.abs(after.second - before.second) <= 1)
    }

    /**
     * 连续两次预置（用户还在往上滑的时候连着到两页）不许把视口甩走。
     *
     * 2026-10-23 曹大人：「往上滚的时候屏幕一闪，跳到很上面的消息，中间的全没了。」
     * 旧实现的补偿在 `LaunchedEffect` 里读 `layoutInfo`——那时布局可能已经是新的，
     * 「顶部还是不是原来那条」判断失真；而且 `scrollToItem` 是跳变，正好在用户
     * 滑动时把内容拽走。这里连着塞两页，锚点必须纹丝不动。
     */
    @Test fun backToBackPrependsKeepTheReaderInPlace() {
        mount(turns(200..399))
        browse(40, 0)
        val before = anchor()

        // 第一页：不等待布局稳定就继续塞第二页，模拟网络快的时候连着回来。
        compose.runOnIdle {
            state.value = state.value.copy(
                blocks = turns(100..199) + state.value.blocks,
                historyVersion = 1, messagesVersion = 1,
            )
        }
        compose.runOnIdle {
            state.value = state.value.copy(
                blocks = turns(0..99) + state.value.blocks,
                historyVersion = 2, messagesVersion = 2,
            )
        }
        compose.waitForIdle()

        val after = anchor()
        assertEquals("连着两页预置之后，视口顶部必须还是原来那条", before.first, after.first)
        assertTrue(
            "纵向偏移位移过大: " + (after.second - before.second),
            kotlin.math.abs(after.second - before.second) <= 2,
        )
    }

    @Test fun streamingAndTallRowGrowthDoNotReclaimHistory() {
        mount(turns(0..39))
        browse(26, 37)
        val before = anchor()
        compose.runOnIdle {
            val last = state.value.blocks.last() as AgentTextBlock
            state.value = state.value.copy(
                blocks = state.value.blocks.dropLast(1) + AgentTextBlock(
                    id = last.id, localId = null, createdAt = last.createdAt, invokedAt = last.invokedAt,
                    text = last.text + "\n\n" + "Streaming more content. ".repeat(100), meta = null,
                ),
                messagesVersion = 1,
            )
        }
        compose.waitForIdle()
        assertEquals(before, anchor())
        compose.runOnIdle {
            val row = state.value.blocks.first { it.stableId == before.first } as AgentTextBlock
            val text = row.text + "\n\n" + "More content in the current row. ".repeat(30)
            markdown.prepare(setOf(text))
            state.value = state.value.copy(
                blocks = state.value.blocks.map { block ->
                    if (block !== row) block else AgentTextBlock(
                        id = row.id, localId = null, createdAt = row.createdAt, invokedAt = row.invokedAt,
                        text = text, meta = null,
                    )
                }, messagesVersion = 2,
            )
        }
        compose.waitForIdle()
        assertEquals(before, anchor())
    }

    @Test fun expansionSurvivesCellRecycling() {
        // 思考现在折两层：外层「Thinking」折叠区（AgentTurnGroupView）＋内层
        // 「💭 Reasoning ▸」一行（AgentReasoningBlockView），两层都要展开。
        val blocks = turns(0..39).toMutableList()
        blocks.add(
            2,
            AgentReasoningBlock(
                id = "reasoning", localId = null, createdAt = 25, invokedAt = 25,
                text = "Retained reasoning content", meta = null,
            ),
        )
        mount(blocks)
        browse(2, 0)
        compose.onNodeWithTag("detail-section-Thinking").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("💭 Reasoning ▸").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Retained reasoning content").assertIsDisplayed()
        browse(60, 0)
        browse(2, 0)
        compose.onNodeWithText("Retained reasoning content").assertIsDisplayed()
    }

    /**
     * 重复 id 不许把转录区搞崩（2026-10-08）：LazyColumn 的 key 必须唯一，
     * 历史重放/窗口合并会重复投递同一条消息，之前会直接抛异常闪退
     * （用户侧表现为「点工具调用有几率闪退」）。去重后按唯一条目渲染。
     */
    @Test fun duplicateBlockIdsDoNotCrashTheTranscript() {
        mount(turns(0..4) + turns(0..4))
        // 不崩 + 去重：5 个回合（10 行）+ 头部 = 11 项（未去重会因重复 key 直接抛异常）。
        compose.runOnIdle { assertEquals(16, list.layoutInfo.totalItemsCount) }
        browse(5, 0)
        assertEquals(1, compose.onAllNodesWithText("u u-2").fetchSemanticsNodes().size)
    }

    /**
     * 复制按钮吐出的正文 = 每个文本块**各一次**（2026-10-10 修）：拆行后一个文本块按
     * 顶层 markdown 块切成 N 片、每片都指向同一个 AgentTextBlock，copyText 曾按**片**
     * 累加，段落越多复制出来重复越多（曹大人实机发现）。去重按 stableId，不同块不许被吃掉。
     */
    @Test fun turnCopyTextListsEachTextBlockExactlyOnce() {
        val first = "第一段\n\n第二段\n\n第三段"
        val second = "结尾段"
        val blocks = listOf(
            AgentTextBlock(
                id = "a-1", localId = null, createdAt = 1L, invokedAt = 1L, text = first, meta = null,
            ),
            AgentReasoningBlock(
                id = "r-1", localId = null, createdAt = 2L, invokedAt = null, text = "想一下", meta = null,
            ),
            AgentTextBlock(
                id = "a-2", localId = null, createdAt = 3L, invokedAt = 3L, text = second, meta = null,
            ),
        )
        val items = groupTranscriptItems(blocks, markdownPieceCount = { 3 })
            .filterIsInstance<TurnPieceItem>()
        // 3 片正文 + 1 片思考 + 3 片正文；每片都挂着整回合的 copyText。
        assertEquals(7, items.size)
        assertEquals("$first\n\n$second", items.first().copyText)
        assertTrue(items.all { it.copyText == items.first().copyText })
    }

    /**
     * 长按正文 → 操作菜单（2026-10-10）：三项动作都在，且「引用这一段」交出的是
     * **被长按那一片**的纯文本，不是整条回复。
     */
    @Test fun longPressQuotesOnlyTheTouchedParagraph() {
        val labels = labels()
        val text = "第一段\n\n第二段\n\n第三段"
        markdown.prepare(setOf(text))
        mount(listOf(userMsg("u-1"), agentText("a-1", text)))
        // 第一个自然段 = 回合首片，行 id 就是 turnId。
        compose.onNodeWithTag("chat-row-a-1").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText(labels.getString(R.string.chat_action_copy_turn)).assertIsDisplayed()
        compose.onNodeWithText(labels.getString(R.string.chat_action_select)).assertIsDisplayed()
        compose.onNodeWithText(labels.getString(R.string.chat_action_quote)).performClick()
        compose.waitForIdle()
        assertEquals("第一段", quoted.get())
    }

    /**
     * 行级长按检测只观察、不消费：普通点击链接必须照常落到 LinkAnnotation。
     *
     * 用一个最小 composable 复现「只观察长按 + Text/LinkAnnotation」，
     * 不挂完整 ChatTranscript 的持续动画/时钟，避免 ComposeNotIdleException。
     */
    @Test fun plainLinkClickIsNotConsumedByObserverOnlyLongPress() {
        val url = "https://example.com/hapi"
        var opened: String? = null
        var longPressed = false
        compose.setContent {
            androidx.compose.material3.MaterialTheme {
                androidx.compose.material3.Text(
                    text = buildAnnotatedString {
                        withLink(
                            LinkAnnotation.Clickable(
                                "url:$url",
                                TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline)),
                                LinkInteractionListener { opened = url },
                            ),
                        ) { append("链接") }
                    },
                    modifier = Modifier
                        .testTag("observer-row")
                        .observerOnlyLongPressForTest { longPressed = true },
                )
            }
        }
        compose.onNodeWithText("链接").performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(url, opened)
        assertTrue("普通点击不能触发长按", !longPressed)
    }

    @Test fun observerOnlyLongPressStillFires() {
        var longPressed = false
        compose.setContent {
            androidx.compose.material3.MaterialTheme {
                BasicText(
                    text = "长按正文",
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("observer-row")
                        .observerOnlyLongPressForTest { longPressed = true },
                )
            }
        }
        compose.onNodeWithTag("observer-row").performTouchInput { longClick() }
        compose.waitForIdle()
        assertTrue(longPressed)
    }

    /**
     * 测试内的最小复现，策略与生产 `ChatTranscript.rowLongPressOrNothing` 一致：
     * Initial 观察、不消费、超 slop/被消费/抬手都取消，到点才回调。
     */
    private fun Modifier.observerOnlyLongPressForTest(onLongPress: () -> Unit): Modifier =
        pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var canceled = false
                var lifted = false
                withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null) {
                            canceled = true
                            return@withTimeoutOrNull
                        }
                        if (!change.pressed) {
                            lifted = true
                            return@withTimeoutOrNull
                        }
                        if (change.isConsumed ||
                            (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        ) {
                            canceled = true
                            return@withTimeoutOrNull
                        }
                    }
                }
                if (canceled || lifted) return@awaitEachGesture
                onLongPress()
            }
        }

    /** 菜单里选「自由复制」→ 进入自由复制（提示条出现）。 */
    @Test fun freeCopyActionEntersFreeCopyMode() {
        val labels = labels()
        val text = "只有一段正文"
        markdown.prepare(setOf(text))
        mount(listOf(agentText("a-select", text)))
        compose.onNodeWithTag("chat-row-a-select").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText(labels.getString(R.string.chat_action_select)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(labels.getString(R.string.chat_selection_hint)).assertIsDisplayed()
    }

    /**
     * 自由复制**不许**把段落语义合并掉（2026-10-11）。跨段拖选靠的是把整个转录区
     * 包进一个 `SelectionContainer`；探针实测它不合并后代语义，这条就是那个结论的
     * 回归——两个段落必须仍是**各自的节点**（合并了的话两次查询会命中同一个节点、
     * bounds 相同）。
     */
    @Test fun freeCopyKeepsParagraphsAsSeparateNodes() {
        val labels = labels()
        val text = "第一段\n\n第二段"
        markdown.prepare(setOf(text))
        mount(listOf(agentText("a-free", text)))
        compose.onNodeWithTag("chat-row-a-free").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText(labels.getString(R.string.chat_action_select)).performClick()
        compose.waitForIdle()

        val first = compose.onNodeWithText("第一段").fetchSemanticsNode().boundsInRoot
        val second = compose.onNodeWithText("第二段").fetchSemanticsNode().boundsInRoot
        assertNotEquals("两段被合并成了同一个语义节点", first, second)
    }

    /**
     * 尾部「⋯」是读屏用户的等效入口（长按在触摸探索里不可发现）：
     * 点它打开同一个菜单。
     */
    @Test fun tailMoreButtonOpensTheSameActionMenu() {
        val labels = labels()
        val text = "尾部入口"
        markdown.prepare(setOf(text))
        mount(listOf(agentText("a-more", text)))
        compose.onNodeWithContentDescription(labels.getString(R.string.chat_message_actions)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(labels.getString(R.string.chat_action_copy_turn)).assertIsDisplayed()
    }

    /**
     * 待批准的权限卡**不许**被折进「过程」行（2026-10-11）：批准/拒绝按钮长在
     * 工具卡内部（`ToolCallBlockView` 的 PendingPermissionFooter），折起来 = 用户
     * 找不到按钮，会话直接卡死。资格判定复用工具组那套（`isEligibleForToolGrouping`），
     * 与网页端同款修法。
     */
    @Test fun pendingPermissionToolIsNeverFoldedIntoTheProcessRun() {
        val thinking = AgentReasoningBlock(
            id = "r-fold", localId = null, createdAt = 0L, invokedAt = null, text = "想一下", meta = null,
        )
        val pending = previewToolCall(
            "t-perm", "Bash",
            permission = ToolPermission(id = "ask", status = "pending", presence = emptySet()),
        )
        val items = groupTranscriptItems(
            listOf(thinking, pending, agentText("a-fold", "正文")),
            markdownPieceCount = { 1 },
            foldProcess = true,
        ).filterIsInstance<TurnPieceItem>()

        // 思考照常折成一行；待批准的工具必须**原地留一行**（旧行为里它被吞进折叠行）。
        val foldRows = items.filter { it.processFold != null }
        assertEquals(1, foldRows.size)
        assertEquals(0, foldRows.single().processFold!!.tools)
        assertTrue(
            "待批准的工具没有自己的行——被折进过程行了",
            items.any { it.block.stableId == "t-perm" && it.processFold == null },
        )
    }

    /**
     * 用户消息的「从这条分叉」要**两个**条件同时成立（2026-10-11）：能力位
     * `forkAtMessage` 开着，且这条消息的 localId 在 `conversationHistoryPoints` 里。
     * 落点表是接口的硬要求——不在表里的消息拿去分叉会被 hub 409。
     */
    @Test fun forkOnUserMessageNeedsCapabilityAndNativePoint() {
        val labels = labels()
        mount(
            listOf(userMsg("u-fork", localId = "local-fork")),
            forkAtMessage = true,
            historyPoints = setOf("local-fork"),
        )
        compose.onNodeWithTag("chat-row-u-fork").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText(labels.getString(R.string.chat_action_fork_message)).assertIsDisplayed()
    }

    /** 有落点、但能力位没开（或反过来）都不出分叉项。 */
    @Test fun forkHiddenWhenMessageIsNotANativePoint() {
        val labels = labels()
        mount(
            listOf(userMsg("u-nofork", localId = "local-nofork")),
            forkAtMessage = true,
            historyPoints = setOf("some-other-message"),
        )
        compose.onNodeWithTag("chat-row-u-nofork").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onAllNodesWithText(labels.getString(R.string.chat_action_fork_message)).assertCountEquals(0)
    }

    /**
     * 空白页自救（2026-10-13 曹大人实测：点进会话一条都没有、只剩「加载更早的消息」）。
     *
     * 病根：冷启动首页只取 20 条，而这一页可能**整页都是工具事件**——实测抓到的窗口
     * 40 条里含可见文本的是 0 条。渲染不出东西 → 列表空 → 没法滚 → 用户被丢在空白页，
     * 唯一出路是点底部。所以「空 + 还有更早」时必须自己继续翻。
     */
    /**
     * 内容**不满一屏**时也要自己翻历史（2026-10-23 曹大人截图：点进长会话只看到一条，
     * 上滑不加载，只剩顶上那个按钮）。
     *
     * 病根：列表短到滑不动，「滚到接近顶部」这个信号永远不会来，历史就永远不翻。
     */
    @Test fun shortTranscriptAlsoAsksForOlderHistory() {
        var asked = 0
        mount(listOf(userMsg("u-solo")), onNeedOlder = { asked++ })
        compose.waitForIdle()
        assertTrue("不满一屏时必须自己继续翻，否则用户只能干瞪眼", asked > 0)
    }

    @Test fun emptyTranscriptAsksForOlderHistory() {
        var asked = 0
        mount(emptyList(), onNeedOlder = { asked++ })
        compose.waitForIdle()
        assertTrue("空白页没有去翻历史，用户会被丢在空白页上", asked > 0)
    }

    private fun labels(): Context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun agentText(id: String, text: String) = AgentTextBlock(
        id = id, localId = null, createdAt = 1L, invokedAt = 1L, text = text, meta = null,
    )

    @Test fun hiddenOnlyPageStillAcknowledgesLayoutAndShortViewportDemandsMore() {
        mount(rows(0..0))
        assertTrue(needsOlder.get())
        compose.runOnIdle { state.value = state.value.copy(historyVersion = 1, messagesVersion = 1) }
        compose.waitUntil(10_000) { layoutVersion.get() == 1L }
        assertTrue(needsOlder.get())
    }
}
