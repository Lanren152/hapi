package app.hapi.companion.feature.chat

import app.hapi.protocol.chat.GeneratedImageBlock
import app.hapi.protocol.chat.UserTextBlock
import app.hapi.protocol.chat.VisibleChatBlock
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 索引里的一条：用户消息，或一份文件。 */
data class ChatHistoryRecord(
    val blockId: String,
    val isUser: Boolean,
    val createdAt: Long,
    /** 用户消息的第一行（跳转列表上显示的那句）。 */
    val text: String = "",
    val imageId: String = "",
    val fileName: String = "",
    val mimeType: String = "",
)

/**
 * 一段对话的**本地索引**（2026-10-22）。
 *
 * 为什么要单独存：窗口为了省内存，在聊天底部时只保留 400 条，而且**每次进会话
 * 都会削回 400**（`activate()`）。所以「打开面板时把历史翻一遍」的结果留不住，
 * 下次进来还得再翻一遍——曹大人报的「每次点进去都要重新加载、非常慢」就是这个。
 *
 * 索引只记「哪条消息在第几行、几点、第一句是什么」，比正文小得多，
 * 落盘之后每次打开面板先用它渲染，再去后台补新的。
 */
data class ChatHistoryIndex(
    val records: List<ChatHistoryRecord>,
    /** 是否已经翻到最早一条。false = 后面还有没索引到的。 */
    val complete: Boolean,
    val savedAt: Long,
    /** 下次继续往下翻的游标（0 = 还没开始，从窗口最老那条起）。 */
    val nextBeforeAt: Long = 0,
    val nextBeforeSeq: Long = 0,
    val epoch: Long = -1,
) {
    val isEmpty: Boolean get() = records.isEmpty()
}

/** 从一批块里抽索引记录（只留能定位的两类：用户消息、生成文件）。 */
fun buildHistoryRecords(blocks: List<VisibleChatBlock>): List<ChatHistoryRecord> =
    blocks.mapNotNull { block ->
        when (block) {
            is UserTextBlock -> ChatHistoryRecord(
                blockId = block.stableId,
                isUser = true,
                createdAt = block.createdAt,
                text = firstLineOf(block.text),
            )
            is GeneratedImageBlock -> ChatHistoryRecord(
                blockId = block.stableId,
                isUser = false,
                createdAt = block.createdAt,
                imageId = block.imageId,
                fileName = block.fileName,
                mimeType = block.mimeType.orEmpty(),
            )
            else -> null
        }
    }

private const val FIRST_LINE_LIMIT = 90

fun firstLineOf(text: String): String {
    val line = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    return if (line.length > FIRST_LINE_LIMIT) line.take(FIRST_LINE_LIMIT) + "…" else line
}

/** 增量合并：按 blockId 去重，保留较新的那份，时间倒序。 */
fun mergeHistoryRecords(
    cached: List<ChatHistoryRecord>,
    fresh: List<ChatHistoryRecord>,
): List<ChatHistoryRecord> {
    val byId = LinkedHashMap<String, ChatHistoryRecord>(cached.size + fresh.size)
    cached.forEach { byId[it.blockId] = it }
    fresh.forEach { byId[it.blockId] = it }
    return byId.values.sortedByDescending { it.createdAt }
}

/**
 * 索引的落盘（每个 hub 一个目录、每个会话一个文件）。
 *
 * 用制表符分隔的纯文本，不引序列化框架：字段就六个、全是单行文本，
 * 坏一行的代价远小于多一个依赖。
 */
class ChatHistoryIndexStore(private val dir: File) {

    suspend fun load(sessionId: String): ChatHistoryIndex? = withContext(Dispatchers.IO) {
        val file = fileFor(sessionId)
        if (!file.isFile) return@withContext null
        runCatching { parse(file.readText()) }.getOrNull()
    }

    suspend fun save(sessionId: String, index: ChatHistoryIndex): Unit = withContext(Dispatchers.IO) {
        runCatching {
            dir.mkdirs()
            val target = fileFor(sessionId)
            val temp = File(dir, target.name + ".tmp")
            temp.writeText(serialize(index))
            if (!temp.renameTo(target)) {
                target.delete()
                temp.renameTo(target)
            }
        }
    }

    suspend fun clear(sessionId: String) = withContext(Dispatchers.IO) {
        runCatching { fileFor(sessionId).delete() }
        Unit
    }

    private fun fileFor(sessionId: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(sessionId.toByteArray())
        return File(dir, digest.joinToString("") { "%02x".format(it) }.take(32) + SUFFIX)
    }

    private companion object {
        const val SUFFIX = ".chat-history.tsv"
        const val HEADER = "v1"

        fun clean(raw: String): String =
            raw.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

        fun serialize(index: ChatHistoryIndex): String = buildString {
            append(HEADER).append('\t').append(if (index.complete) 1 else 0)
                .append('\t').append(index.savedAt)
                .append('\t').append(index.nextBeforeAt)
                .append('\t').append(index.nextBeforeSeq)
                .append('\t').append(index.epoch)
                .append('\n')
            index.records.forEach { r ->
                append(if (r.isUser) "u" else "f").append('\t')
                append(r.createdAt).append('\t')
                append(clean(r.blockId)).append('\t')
                append(clean(r.imageId)).append('\t')
                append(clean(r.mimeType)).append('\t')
                append(clean(r.fileName)).append('\t')
                append(clean(r.text)).append('\n')
            }
        }

        fun parse(raw: String): ChatHistoryIndex {
            val lines = raw.lineSequence().filter { it.isNotEmpty() }.toList()
            if (lines.isEmpty()) return ChatHistoryIndex(emptyList(), false, 0)
            val header = lines.first().split('\t')
            require(header.firstOrNull() == HEADER) { "unknown index format" }
            val complete = header.getOrNull(1) == "1"
            val savedAt = header.getOrNull(2)?.toLongOrNull() ?: 0L
            // v1 老文件没有游标字段，缺省 0 = 下次从头继续，按 id 去重不会重复。
            val nextBeforeAt = header.getOrNull(3)?.toLongOrNull() ?: 0L
            val nextBeforeSeq = header.getOrNull(4)?.toLongOrNull() ?: 0L
            val epoch = header.getOrNull(5)?.toLongOrNull() ?: -1L
            val records = lines.drop(1).mapNotNull { line ->
                val f = line.split('\t')
                if (f.size < 7) return@mapNotNull null
                ChatHistoryRecord(
                    blockId = f[2],
                    isUser = f[0] == "u",
                    createdAt = f[1].toLongOrNull() ?: return@mapNotNull null,
                    imageId = f[3],
                    mimeType = f[4],
                    fileName = f[5],
                    text = f[6],
                )
            }
            return ChatHistoryIndex(records, complete, savedAt, nextBeforeAt, nextBeforeSeq, epoch)
        }
    }
}
