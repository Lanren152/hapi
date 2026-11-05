package app.hapi.companion.feature.chat

import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.GeneratedImageBlock
import app.hapi.protocol.chat.UserTextBlock
import app.hapi.protocol.chat.VisibleChatBlock
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 查找聊天记录的两份索引（2026-10-18）：按日期、按文件。
 *
 * 跳转的落点是 block id，所以索引里必须记**那天第一条消息**的 id；记错了就是
 * 「点了跳到别处」，比没有这个功能更糟。
 */
class ChatHistoryIndexTest {

    /** 某个「今天 12:00」往前推 n 天的时刻，避开夏令时/午夜边界。 */
    private fun daysAgo(n: Int): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -n)
        }
        return cal.timeInMillis
    }

    private fun user(id: String, at: Long) = UserTextBlock(
        id = id, localId = null, createdAt = at, invokedAt = null, text = "u $id",
        attachments = null, status = null, originalText = null, meta = null,
    )

    private fun agent(id: String, at: Long) = AgentTextBlock(
        id = id, localId = null, createdAt = at, invokedAt = null, text = "a $id", meta = null,
    )

    private fun file(id: String, at: Long, name: String, mime: String) = GeneratedImageBlock(
        id = id, localId = null, createdAt = at, invokedAt = null,
        imageId = id, fileName = name, mimeType = mime, source = null, meta = null,
    )

    @Test fun groupsByDayAndPointsAtTheFirstMessageOfThatDay() {
        val today = daysAgo(0)
        val yesterday = daysAgo(1)
        val blocks: List<VisibleChatBlock> = listOf(
            user("u-old", yesterday),
            agent("a-old", yesterday + 60_000),
            user("u-new", today),
        )

        val index = chatDateIndex(blocks, nowMs = System.currentTimeMillis())

        assertEquals("两天就是两堆", 2, index.size)
        // 最近的在上面。
        assertEquals("今天", index[0].label)
        assertEquals("u-new", index[0].blockId)
        assertEquals(1, index[0].count)
        assertEquals("昨天", index[1].label)
        assertEquals("要跳到那天**第一条**消息", "u-old", index[1].blockId)
        assertEquals(2, index[1].count)
    }

    @Test fun ignoresBlocksWithoutATimestamp() {
        val blocks: List<VisibleChatBlock> = listOf(user("u-0", 0L), user("u-1", daysAgo(0)))
        val index = chatDateIndex(blocks, nowMs = System.currentTimeMillis())
        assertEquals(1, index.size)
        assertEquals("u-1", index[0].blockId)
    }

    @Test fun fileListCoversEveryKindAndSortsNewestFirst() {
        val blocks: List<VisibleChatBlock> = listOf(
            user("u-1", 1_000L),
            file("f-img", 2_000L, "chart.png", "image/png"),
            file("f-pdf", 3_000L, "报告.pdf", "application/pdf"),
            file("f-video", 4_000L, "demo.mp4", "video/mp4"),
        )

        val files = chatFileList(blocks)

        assertEquals(3, files.size)
        assertEquals("最新的在最上面", "demo.mp4", files[0].fileName)
        assertEquals("报告.pdf", files[1].fileName)
        assertEquals("chart.png", files[2].fileName)
        assertTrue("跳转落点必须是块 id", files.all { it.blockId.startsWith("f-") })
    }

    @Test fun emptyConversationYieldsEmptyIndexes() {
        assertTrue(chatDateIndex(emptyList(), nowMs = System.currentTimeMillis()).isEmpty())
        assertTrue(chatFileList(emptyList()).isEmpty())
        assertTrue(chatUserMessages(emptyList()).isEmpty())
    }

    /**
     * 「我的消息」是默认那档：只列**自己发的**，最近的在最上面，每条都能跳。
     * Agent 的回复、文件卡都不许混进来（混进来就不叫「我的消息」了）。
     */
    @Test fun myMessagesListOnlyMineNewestFirst() {
        val blocks: List<VisibleChatBlock> = listOf(
            user("u-1", 1_000L),
            agent("a-1", 2_000L),
            file("f-1", 3_000L, "x.pdf", "application/pdf"),
            user("u-2", 4_000L),
        )

        val mine = chatUserMessages(blocks)

        assertEquals(2, mine.size)
        assertEquals("最近的在最上面", "u-2", mine[0].blockId)
        assertEquals("u-1", mine[1].blockId)
        assertTrue("全都是用户消息", mine.all { it.isUser })
    }

    /** 多行提示词取第一行：一行就能认出是哪次提问。 */
    @Test fun myMessageExcerptUsesTheFirstNonBlankLine() {
        val blocks: List<VisibleChatBlock> = listOf(
            UserTextBlock(
                id = "u-multi", localId = null, createdAt = 1_000L, invokedAt = null,
                text = "\n  \n修一下图片查看器\n然后跑全量测试\n", attachments = null,
                status = null, originalText = null, meta = null,
            ),
        )

        val mine = chatUserMessages(blocks)

        assertEquals("修一下图片查看器", mine[0].excerpt)
    }

    /** 昨天跨月/跨年的边界：昨天必须认成「昨天」，不能按日期字符串硬减一天。 */
    @Test fun yesterdayIsRecognizedAcrossMonthBoundaries() {
        assertEquals("昨天", dayLabel(dayKeyOf(daysAgo(1)), daysAgo(1), System.currentTimeMillis()))
        assertEquals("今天", dayLabel(dayKeyOf(daysAgo(0)), daysAgo(0), System.currentTimeMillis()))
    }
}
