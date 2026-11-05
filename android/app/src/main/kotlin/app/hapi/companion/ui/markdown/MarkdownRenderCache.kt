package app.hapi.companion.ui.markdown

import androidx.compose.runtime.staticCompositionLocalOf

internal val LocalMarkdownRenderCache = staticCompositionLocalOf<MarkdownRenderCache?> { null }

/** Per-chat LRU. Trees are normalized before publication, then read-only.
 * Call document/prepare off the UI thread; cached is a synchronous ready hit. */
internal class MarkdownRenderCache(private val maxCost: Long = 8L * 1024 * 1024) {
    private val entries = LinkedHashMap<String, ParsedMarkdown>(16, 0.75f, true)
    private var cost = 0L

    @Synchronized fun cached(text: String): ParsedMarkdown? = entries[text]

    fun document(text: String): ParsedMarkdown {
        cached(text)?.let { return it }
        val parsed = prepareDocument(text)
        synchronized(this) {
            entries[text]?.let { return it }
            val size = costOf(text)
            if (size <= maxCost) {
                entries[text] = parsed
                cost += size
                while (cost > maxCost || entries.size > 800) {
                    val iterator = entries.iterator()
                    val oldest = iterator.next()
                    cost -= costOf(oldest.key)
                    iterator.remove()
                }
            }
        }
        return parsed
    }

    /**
     * 预解析 + **顺便把片数记进账本**（2026-10-25 设备日志坐实）。
     *
     * 只放语法树是不够的：树会被 LRU 挤走，而**从没在屏幕上渲染过的消息**
     * 根本没机会在组合阶段把片数记下来。等用户滑到它时，树没了、账本也没有，
     * 片数就塌成 1，整段行结构当场变样。
     * 这里在流水线线程上就把两件事一起做掉。
     */
    fun prepare(sources: Set<String>) {
        for (text in sources) {
            if (costOf(text) > maxCost) continue
            val parsed = document(text)
            if (knownPieceCount(text) == null) {
                var count = 0
                var child = parsed.document.firstChild
                while (child != null) {
                    count++
                    child = child.next
                }
                rememberPieceCount(text, count.coerceAtLeast(1))
            }
        }
    }

    /**
     * 已知的顶层块数（文本指纹 → 片数）。**故意不跟语法树一起被 LRU 驱逐，而且只增不减。**
     *
     * 为什么必须有这一层：`markdownPieceCount` 在缓存未命中时返回 1，而转录区是
     * **按片拆行**的（一个自然段一行，读屏才能逐段滚）。一个长回复的树被 LRU 挤出去，
     * 它就从 N 片塌回 1 片——行的 key（`turnId#1`、`turnId#2`…）当场消失，LazyColumn
     * 的锚点失效、退回按下标定位，用户往上滑着看着视图会「噌」地跳到很远的地方
     * （2026-10-12 曹大人实测报的 bug）。记住片数就等于把行结构钉住。
     *
     * 键用「hashCode + 长度」而不是原文：树被驱逐后原文就只剩这里引用了，不能把
     * 陈年历史文本一直钉在内存里。指纹碰撞的代价只是某条消息的片数算错，可接受。
     */
    private val pieceCounts = HashMap<Long, Int>()

    @Synchronized fun knownPieceCount(text: String): Int? = pieceCounts[pieceKey(text)]

    @Synchronized fun rememberPieceCount(text: String, count: Int) {
        pieceCounts[pieceKey(text)] = count.coerceAtLeast(1)
    }

    private fun pieceKey(text: String): Long =
        (text.hashCode().toLong() shl 32) or (text.length.toLong() and 0xFFFFFFFFL)

    // Approximate AST + source cost, not a heap-size guarantee.
    private fun costOf(text: String): Long = maxOf(1, text.length.toLong() * 8)
}
