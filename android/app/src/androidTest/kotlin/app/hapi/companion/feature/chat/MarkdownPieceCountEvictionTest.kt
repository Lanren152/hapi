package app.hapi.companion.feature.chat

import app.hapi.companion.ui.markdown.MarkdownRenderCache
import app.hapi.companion.ui.markdown.markdownPieceCount as pieceCount
import app.hapi.protocol.chat.AgentTextBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 滚动时被「噌」地弹走那个 bug 的回归（2026-10-12 曹大人实测报）。
 *
 * 病根：转录区**按片拆行**（一个自然段一行，读屏才能逐段滚），行的 key 是
 * `turnId` / `turnId#1` / `turnId#2`…；而 `markdownPieceCount` 在**缓存未命中时
 * 返回 1**。markdown 树是 LRU（8MB），翻历史、加载更早的消息时早先解析过的长文本
 * 会被挤出去，于是它从 N 片塌回 1 片——`turnId#1` 这些 key 当场消失，LazyColumn
 * 的锚点失效、退回按下标定位，视图就跳到很远的地方去了。
 *
 * 修法：片数在 [MarkdownRenderCache] 里**单独记账、只增不减**，树被驱逐也不忘。
 */
class MarkdownPieceCountEvictionTest {

    /**
     * 把 [text] 的树灌到被 LRU 挤出去为止。
     *
     * 注意**不能在循环里查 `cached(text)` 看进度**——那张表是访问序（accessOrder）的，
     * 每查一次就把目标顶成「最近使用」，它反而永远挤不掉（第一版就这么写错的）。
     * 所以盲灌固定次数，最后再断言一次。
     */
    private fun evict(cache: MarkdownRenderCache, text: String) {
        repeat(50) { cache.document("填充 $it " + "x".repeat(80)) }
        assertNull("前提不成立：树没被挤出去，这条用例就没意义了", cache.cached(text))
    }

    @Test fun pieceCountSurvivesCacheEviction() {
        val cache = MarkdownRenderCache(maxCost = 1_000)
        val text = "第一段\n\n第二段\n\n第三段"
        cache.document(text)
        assertEquals(3, pieceCount(text, cache))

        evict(cache, text)

        // 修复前这里会返回 1 —— 整段从 3 片塌回 1 片。
        assertEquals("树被挤走后片数塌回去了，行 key 会跟着变、锚点会丢", 3, pieceCount(text, cache))
    }

    /**
     * **只预解析、从没渲染过**的消息也要记下片数（2026-10-25 日志坐实的那条）。
     *
     * 场景：一次加载几百条，屏幕只渲染了最上面几条；后面那些的树被 LRU 挤走后，
     * 账本里也没有它们——用户滑到那儿时整段塌成 1 行。
     */
    @Test fun pieceCountIsRecordedEvenIfNeverRendered() {
        val cache = MarkdownRenderCache(maxCost = 1_000)
        val text = "第一段\n\n第二段\n\n第三段"
        cache.prepare(setOf(text))

        evict(cache, text)

        assertEquals("只预解析过的消息，树被挤走后片数也不能塌", 3, pieceCount(text, cache))
    }

    /** 用户可见的契约：**缓存驱逐前后，转录区的行 key 必须一模一样**。 */
    @Test fun rowKeysStayStableAcrossCacheEviction() {
        val cache = MarkdownRenderCache(maxCost = 1_000)
        val text = "第一段\n\n第二段\n\n第三段"
        val block = AgentTextBlock(
            id = "a-evict", localId = null, createdAt = 1L, invokedAt = 1L, text = text, meta = null,
        )
        cache.document(text)
        val before = groupTranscriptItems(listOf(block), markdownPieceCount = { pieceCount(it, cache) }).map { it.id }
        assertEquals("前提：这段本来被拆成 3 行", 3, before.size)

        evict(cache, text)

        val after = groupTranscriptItems(listOf(block), markdownPieceCount = { pieceCount(it, cache) }).map { it.id }
        assertEquals("缓存驱逐把行 key 改了——LazyColumn 会据此丢锚点、视图弹走", before, after)
    }
}
