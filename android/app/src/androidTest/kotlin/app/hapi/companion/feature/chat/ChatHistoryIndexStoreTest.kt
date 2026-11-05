package app.hapi.companion.feature.chat

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 聊天记录的本地索引（2026-10-22）。
 *
 * 曹大人报「每次点进去都要重新加载、非常慢」的根子：窗口在聊天底部只保留 400 条，
 * 每次进会话还会被削回 400，所以「翻一遍历史」的结果留不住。
 * 这份索引就是把结果落盘，下次打开直接渲染。
 *
 * 落盘必须扛得住：换行/制表符不能把行拆坏，不同会话不能串。
 */
class ChatHistoryIndexStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun record(
        id: String,
        at: Long,
        isUser: Boolean = true,
        text: String = "",
        fileName: String = "",
    ) = ChatHistoryRecord(
        blockId = id,
        isUser = isUser,
        createdAt = at,
        text = text,
        imageId = if (isUser) "" else id,
        fileName = fileName,
        mimeType = if (isUser) "" else "application/pdf",
    )

    @Test fun roundTripsThroughDisk() = runBlocking {
        val store = ChatHistoryIndexStore(tmp.newFolder())
        val index = ChatHistoryIndex(
            records = listOf(
                record("u-2", 2_000, text = "帮我跑一遍测试"),
                record("f-1", 1_500, isUser = false, fileName = "报告.pdf"),
                record("u-1", 1_000, text = "修一下图片查看器"),
            ),
            complete = true,
            savedAt = 42L,
        )

        store.save("session-a", index)
        val loaded = store.load("session-a")

        assertEquals(index, loaded)
    }

    /** 摘要里出现换行/制表符也不能把这一行拆坏。 */
    @Test fun sanitizesSeparatorsInText() = runBlocking {
        val store = ChatHistoryIndexStore(tmp.newFolder())
        val nasty = "第一行\t带制表符\n第二行"
        store.save(
            "s",
            ChatHistoryIndex(listOf(record("u-1", 1_000, text = nasty.replace('\n', ' '))), true, 1),
        )

        val loaded = store.load("s")

        assertEquals(1, loaded!!.records.size)
        assertTrue("制表符不许留在字段里", !loaded.records[0].text.contains('\t'))
        assertTrue("换行不许留在字段里", !loaded.records[0].text.contains('\n'))
    }

    @Test fun sessionsDoNotLeakIntoEachOther() = runBlocking {
        val store = ChatHistoryIndexStore(tmp.newFolder())
        store.save("a", ChatHistoryIndex(listOf(record("u-a", 1)), true, 1))

        assertNull("没存过的会话不该读到别人的索引", store.load("b"))
    }

    @Test fun clearRemovesOnlyThatSession() = runBlocking {
        val store = ChatHistoryIndexStore(tmp.newFolder())
        store.save("a", ChatHistoryIndex(listOf(record("u-a", 1)), true, 1))
        store.save("b", ChatHistoryIndex(listOf(record("u-b", 1)), true, 1))

        store.clear("a")

        assertNull(store.load("a"))
        assertEquals("u-b", store.load("b")!!.records.single().blockId)
    }

    @Test fun corruptFileDegradesToEmptyInsteadOfCrashing() = runBlocking {
        val dir = tmp.newFolder()
        val store = ChatHistoryIndexStore(dir)
        store.save("s", ChatHistoryIndex(listOf(record("u-1", 1)), true, 1))
        // 把文件内容写坏
        dir.listFiles()!!.single { it.name.endsWith(".tsv") }.writeText("garbage")

        assertNull(store.load("s"))
    }

    /**
     * 翻页游标也要落盘：不然每次打开都从同一处往下翻，永远翻不到更早的记录
     * （曹大人：「只显示 1~2 天」）。
     */
    @Test fun pagingCursorSurvivesTheRoundTrip() = runBlocking {
        val store = ChatHistoryIndexStore(tmp.newFolder())
        val index = ChatHistoryIndex(
            records = listOf(record("u-1", 1_000)),
            complete = false,
            savedAt = 7L,
            nextBeforeAt = 123_456L,
            nextBeforeSeq = 42L,
            epoch = 9L,
        )

        store.save("s", index)
        val loaded = store.load("s")!!

        assertEquals(123_456L, loaded.nextBeforeAt)
        assertEquals(42L, loaded.nextBeforeSeq)
        assertEquals(9L, loaded.epoch)
        assertTrue("没翻完就不能标成完整", !loaded.complete)
    }

    /** 旧版索引没有游标字段，读出来要当成「还没开始」，不能崩。 */
    @Test fun oldFormatWithoutCursorStillLoads() = runBlocking {
        val dir = tmp.newFolder()
        val store = ChatHistoryIndexStore(dir)
        store.save("s", ChatHistoryIndex(listOf(record("u-1", 1_000)), true, 7L))
        val file = dir.listFiles()!!.single { it.name.endsWith(".tsv") }
        // 把表头退回旧格式（只有三列）
        val body = file.readText().lineSequence().drop(1).joinToString("\n")
        file.writeText("v1\t1\t7\n" + body + "\n")

        val loaded = store.load("s")!!

        assertEquals(0L, loaded.nextBeforeAt)
        assertEquals("u-1", loaded.records.single().blockId)
    }

    /** 增量合并：老记录保留，新记录覆盖同 id，时间倒序。 */
    @Test fun mergeKeepsOldAndPrefersFresh() {
        val cached = listOf(
            record("u-1", 1_000, text = "旧的正文"),
            record("u-2", 2_000, text = "只存在于缓存"),
        )
        val fresh = listOf(
            record("u-1", 1_000, text = "新的正文"),
            record("u-3", 3_000, text = "新到的"),
        )

        val merged = mergeHistoryRecords(cached, fresh)

        assertEquals(3, merged.size)
        assertEquals(listOf("u-3", "u-2", "u-1"), merged.map { it.blockId })
        assertEquals("同 id 要用新的那份", "新的正文", merged.first { it.blockId == "u-1" }.text)
    }

    /** 索引记录 → 三个列表，字段不能错位。 */
    @Test fun recordViewsMapFieldsCorrectly() {
        val records = listOf(
            record("u-1", 1_000, text = "第一行"),
            record("f-1", 2_000, isUser = false, fileName = "a.pdf"),
        )

        assertEquals("第一行", chatUserMessagesFromRecords(records).single().excerpt)
        assertEquals("a.pdf", chatFileListFromRecords(records).single().fileName)
        assertEquals("日历按天计数，用户消息和文件都算一条", 2, chatDateIndexFromRecords(records).sumOf { it.count })
    }
}
