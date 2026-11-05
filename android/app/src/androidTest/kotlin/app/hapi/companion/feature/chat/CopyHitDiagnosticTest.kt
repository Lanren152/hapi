package app.hapi.companion.feature.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.util.Log
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.companion.feature.settings.ChatDisplaySettings
import app.hapi.companion.ui.markdown.LocalMarkdownRenderCache
import app.hapi.companion.ui.markdown.MarkdownRenderCache
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.data.store.ChatHistoryPagingState
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.VisibleChatBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test

/**
 * 诊断（临时）：长消息上「点复制按钮没反应」到底是哪一环断的。
 *
 * 三步隔离：
 *  - step0 直写剪贴板        —— 测试环境里剪贴板本身能不能写；
 *  - step1 语义动作触发复制  —— 按钮的 onClick 处理器本身好不好；
 *  - step2 真触摸点击复制    —— 命中测试能不能把触摸送到按钮上。
 *
 * step1 通、step2 不通 = 命中测试断（用户报的「点了没反应」）。
 * 短消息作对照：短的通、长的不通 = 触发条件是「长」。
 */
class CopyHitDiagnosticTest {

    @get:Rule val compose = createComposeRule()

    private val markdown = MarkdownRenderCache()
    private val longText = "Long agent paragraph. ".repeat(500)
    private val shortText = "Short paragraph."

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun clipboardText(): String? {
        val cm = context.getSystemService(ClipboardManager::class.java)
        return cm.primaryClip?.getItemAt(0)?.text?.toString()
    }

    private fun resetClipboard() {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("probe", "probe-initial"))
    }

    private fun agent(id: String, text: String) = AgentTextBlock(
        id = id, localId = null, createdAt = 1L, invokedAt = null, text = text, meta = null,
    )

    private fun mount(blocks: List<VisibleChatBlock>, bubbles: Boolean = true) {
        markdown.prepare(blocks.mapNotNull { (it as? AgentTextBlock)?.text }.toSet())
        val state = ChatUiState(
            sessionId = "copy-diagnostic",
            header = ChatHeaderUi("Diag", subtitle = null, active = false, thinking = false),
            flavor = null, basePath = "/repo", blocks = blocks, permissionOverrides = emptyMap(),
            hasMore = false, isLoadingOlder = false, isSyncingTail = false, isInitialLoading = false,
            loadFailed = false, warning = null, tailRevision = 0,
        )
        compose.setContent {
            val list = rememberLazyListState()
            HapiTheme(darkTheme = false) {
                CompositionLocalProvider(
                    LocalMarkdownRenderCache provides markdown,
                    LocalChatDisplay provides ChatDisplaySettings(bubbles = bubbles),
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
    }

    private fun copyLabel(): String = context.getString(app.hapi.companion.R.string.chat_copy_message)

    @Test
    fun step0_environmentCanWriteClipboard() {
        resetClipboard()
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("diag", "direct-write"))
        assertEquals("direct-write", clipboardText())
    }

    @Test
    fun step1_semanticsActionOnLongMessage() {
        resetClipboard()
        mount(listOf(agent("long", longText)))
        val node = compose.onNodeWithContentDescription(copyLabel()).fetchSemanticsNode()
        Log.i("CopyDiag", "long bounds=${node.boundsInRoot} size=${node.size}")
        compose.onNodeWithContentDescription(copyLabel()).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        val got = clipboardText()
        Log.i("CopyDiag", "semantics-action clipboard=${got?.length} head=${got?.take(30)}")
        assertEquals(longText, got)
    }

    @Test
    fun step2_touchClickOnLongMessage() {
        resetClipboard()
        mount(listOf(agent("long", longText)))
        val node = compose.onNodeWithContentDescription(copyLabel()).fetchSemanticsNode()
        Log.i("CopyDiag", "long bounds=${node.boundsInRoot} size=${node.size}")
        compose.onNodeWithContentDescription(copyLabel()).performClick()
        compose.waitForIdle()
        val got = clipboardText()
        Log.i("CopyDiag", "touch-click clipboard=${got?.length} head=${got?.take(30)}")
        assertNotNull(got)
        assertEquals(longText, got)
    }

    @Test
    fun step3_touchClickOnShortMessage() {
        resetClipboard()
        mount(listOf(agent("short", shortText)))
        compose.onNodeWithContentDescription(copyLabel()).performClick()
        compose.waitForIdle()
        assertEquals(shortText, clipboardText())
    }

    /**
     * 长消息触摸点击失败时，用内置的 TapProbe 看触摸事件到底落在哪：
     * `TOUCH <id> down` = 指针事件命中了这个节点；`FIRE copy:` = onClick 真跑了。
     */
    @Test
    fun step4_touchClickWithTapProbe() {
        resetClipboard()
        app.hapi.companion.ui.components.TapProbe.enabled = true
        app.hapi.companion.ui.components.TapProbe.lines.clear()
        try {
            mount(listOf(agent("long", longText)))
            val node = compose.onNodeWithContentDescription(copyLabel()).fetchSemanticsNode()
            Log.i("CopyDiag", "probe: button bounds=${node.boundsInRoot}")
            compose.onNodeWithContentDescription(copyLabel()).performClick()
            compose.waitForIdle()
            Log.i(
                "CopyDiag",
                "probe lines: " + app.hapi.companion.ui.components.TapProbe.lines.joinToString(" || "),
            )
            Log.i("CopyDiag", "probe clipboard=${clipboardText()?.take(20)}")
        } finally {
            app.hapi.companion.ui.components.TapProbe.enabled = false
        }
    }

    /**
     * 复现用户的「往上滑一部分之后恢复正常」：
     * A) 直接点按钮 → 预期不触发；
     * B) 轻轻滑一下列表，再点同一个按钮 → 若触发，说明滚动会重建命中路径。
     */
    @Test
    fun step5_scrollRepairsHitTesting() {
        val probe = app.hapi.companion.ui.components.TapProbe
        probe.enabled = true
        probe.lines.clear()
        try {
            resetClipboard()
            mount(listOf(agent("long", longText)))
            val label = copyLabel()

            compose.onNodeWithContentDescription(label).performClick()
            compose.waitForIdle()
            Log.i(
                "CopyDiag",
                "A before-scroll clip=${clipboardText()?.take(12)} lines=${probe.lines.joinToString("; ")}",
            )

            probe.lines.clear()
            compose.onNodeWithTag("chat-transcript").performTouchInput { swipeUp() }
            compose.waitForIdle()
            Log.i("CopyDiag", "swipe lines=${probe.lines.joinToString("; ")}")

            probe.lines.clear()
            compose.onNodeWithContentDescription(label).performClick()
            compose.waitForIdle()
            Log.i(
                "CopyDiag",
                "B after-scroll clip=${clipboardText()?.take(12)} lines=${probe.lines.joinToString("; ")}",
            )
        } finally {
            probe.enabled = false
        }
    }

    /**
     * 扫描按钮纵向命中区域：报告边界 vs 真实可点区域差多少像素。
     * `touchedCopy` = 指针事件真的进了按钮节点；`fired` = onClick 跑没跑。
     */
    @Test
    fun step6_scanHitArea() {
        val probe = app.hapi.companion.ui.components.TapProbe
        probe.enabled = true
        probe.lines.clear()
        try {
            mount(listOf(agent("long", longText)))
            val bounds = compose.onNodeWithContentDescription(copyLabel()).fetchSemanticsNode().boundsInRoot
            Log.i("CopyDiag", "scan: reported bounds=$bounds")
            var y = bounds.top - 200f
            while (y <= bounds.bottom + 200f) {
                probe.lines.clear()
                resetClipboard()
                compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(bounds.center.x, y)) }
                compose.waitForIdle()
                val touched = probe.lines.any { it.contains("TOUCH copy:") }
                val fired = probe.lines.any { it.contains("FIRE copy:") }
                Log.i("CopyDiag", "scan y=$y touchedCopy=$touched fired=$fired")
                y += 30f
            }
        } finally {
            probe.enabled = false
        }
    }

    /**
     * 把渲染后的语义树（含每个节点的 bounds）打进 logcat，
     * 用来找「按钮为什么不在命中路径里」。
     */
    @Test
    fun step7_dumpSemanticsTree() {
        mount(listOf(agent("long", longText)))
        val tree = compose.onRoot().printToString(maxDepth = 40)
        android.util.Log.i("CopyDiag", "TREE-START\n" + tree + "\nTREE-END")
    }

    /** 一个尺寸档：点按钮，报告命中与触发。 */
    private fun hitProbe(chars: Int, bubbles: Boolean = true) {
        val probe = app.hapi.companion.ui.components.TapProbe
        probe.enabled = true
        probe.lines.clear()
        try {
            val text = "Long agent paragraph. ".repeat(chars / 21 + 1)
            mount(listOf(agent("size$chars", text)), bubbles = bubbles)
            val bounds = compose.onNodeWithContentDescription(copyLabel()).fetchSemanticsNode().boundsInRoot
            probe.lines.clear()
            resetClipboard()
            compose.onNodeWithContentDescription(copyLabel()).performClick()
            compose.waitForIdle()
            val touched = probe.lines.any { it.contains("TOUCH copy:") }
            val fired = probe.lines.any { it.contains("FIRE copy:") }
            Log.i("CopyDiag", "size=$chars bubbles=$bubbles bounds=$bounds touchedCopy=$touched fired=$fired")
        } finally {
            probe.enabled = false
        }
    }

    @Test fun step9a_hitAt900() = hitProbe(900)
    @Test fun step9b_hitAt2600() = hitProbe(2600)
    @Test fun step9c_hitAt6000() = hitProbe(6000)
    @Test fun step9d_hitAt12000() = hitProbe(12000)
    /** 同尺寸关掉气泡（无圆角裁剪层）：若变可点，元凶就是裁剪层。 */
    @Test fun step10a_flatAt6000() = hitProbe(6000, bubbles = false)
    @Test fun step10b_flatAt12000() = hitProbe(12000, bubbles = false)
}
