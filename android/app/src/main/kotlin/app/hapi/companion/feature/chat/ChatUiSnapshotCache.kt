package app.hapi.companion.feature.chat

import app.hapi.companion.ui.markdown.MarkdownRenderCache
import java.util.LinkedHashMap

/**
 * 热进会话的轻量内存快照缓存（2026-12-14）。
 *
 * 退出聊天页销毁 `ChatViewModelHolder` 后保留最近几个会话已经算好的
 * `ChatUiState` 与已预热的 `MarkdownRenderCache`；重进同一会话时首帧
 * 同步命中，跳过空态骨架与重复异步解析。
 *
 * 类本身公开（`ChatViewModel` 的构造参数要引用它），成员全部 `internal`：
 * `MarkdownRenderCache` 是模块内部类型，缓存只在 app 模块内使用。
 */
class ChatUiSnapshotCache(private val maxEntries: Int = 4) {

    internal data class Entry(
        val state: ChatUiState,
        val markdownCache: MarkdownRenderCache,
    )

    private val lock = Any()
    private val cache = object : LinkedHashMap<String, Entry>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean =
            size > maxEntries
    }

    internal fun get(sessionId: String): Entry? = synchronized(lock) { cache[sessionId] }

    internal fun put(sessionId: String, state: ChatUiState, markdownCache: MarkdownRenderCache) {
        if (state.blocks.isEmpty()) return
        synchronized(lock) {
            cache[sessionId] = Entry(state = state, markdownCache = markdownCache)
        }
    }

    internal fun remove(sessionId: String) {
        synchronized(lock) { cache.remove(sessionId) }
    }
}
