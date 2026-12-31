package app.hapi.companion.feature.chat

import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.ChatAttachment
import app.hapi.protocol.chat.UserTextBlock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * 子会话回执册分组（2026-12-30）：连续终态回执收成一册，单条、等待授权和普通
 * 对话保持原来的整宽卡片，保证时间顺序和审批入口不被折叠吞掉。
 */
class OrchestratorNoticeDeckTest {

    private val orchestratorMeta = JsonObject(mapOf("sentFrom" to JsonPrimitive("orchestrator")))

    private fun notice(
        id: String,
        name: String,
        text: String,
        at: Long = 1000,
        meta: JsonObject? = orchestratorMeta,
        steered: Boolean = false,
    ) = UserTextBlock(
        id = id,
        localId = null,
        createdAt = at,
        invokedAt = null,
        text = text,
        attachments = null,
        status = null,
        originalText = null,
        meta = meta,
        steered = steered,
    )

    private fun complete(id: String, name: String, at: Long = 1000, steered: Boolean = false) = notice(
        id = id,
        name = name,
        text = "[子会话完成] 「$name」($id) 完成了一轮工作。\n摘要：$name 已完成。\n继续调度。",
        at = at,
        steered = steered,
    )

    private fun ended(id: String, name: String, at: Long = 1000) = notice(
        id = id,
        name = name,
        text = "[子会话结束] 「$name」($id) 已退出（用户结束）。",
        at = at,
    )

    private fun waiting(id: String, name: String, at: Long = 1000) = notice(
        id = id,
        name = name,
        text = "[子会话等待授权] 「$name」($id) 正在等你决定：Bash。\nrequestId：req-7。",
        at = at,
    )

    private fun ordinary(id: String, text: String, at: Long = 1000) = notice(
        id = id,
        name = "",
        text = text,
        at = at,
        meta = null,
    )

    private fun agent(id: String, text: String = "回复", at: Long = 1000) = AgentTextBlock(
        id = id, localId = null, createdAt = at, invokedAt = null, text = text, meta = null,
    )

    private fun reasoning(id: String, text: String = "思考", at: Long = 1000) = AgentReasoningBlock(
        id = id, localId = null, createdAt = at, invokedAt = null, text = text, meta = null,
    )

    private fun peer(
        id: String,
        text: String,
        at: Long = 1000,
        attachments: List<ChatAttachment>? = null,
    ) = UserTextBlock(
        id = id,
        localId = null,
        createdAt = at,
        invokedAt = null,
        text = text,
        attachments = attachments,
        status = null,
        originalText = null,
        meta = JsonObject(
            mapOf(
                "peer" to JsonObject(
                    mapOf(
                        "sessionId" to JsonPrimitive("peer-$id"),
                        "name" to JsonPrimitive("邻居窗口"),
                        "workspace" to JsonPrimitive("/repo"),
                    ),
                ),
            ),
        ),
    )

    @Test
    fun `consecutive terminal notices form one deck in chronological order`() {
        val rows = groupTranscriptItems(
            listOf(
                complete("a", "甲", at = 1000),
                ended("b", "乙", at = 2000),
                complete("c", "丙", at = 3000),
            ),
        )

        val deck = assertIs<NoticeDeckItem>(rows.single())
        assertEquals(listOf("a", "b", "c"), deck.blocks.map { it.id })
        assertEquals("notice-deck:a", deck.id)
        assertTrue(deck.containsBlock("b"))
    }

    @Test
    fun `single terminal notice stays a normal card`() {
        val rows = groupTranscriptItems(listOf(complete("a", "甲")))

        val single = assertIs<SingleItem>(rows.single())
        assertEquals("a", single.block.stableId)
    }

    @Test
    fun `waiting approval stays full width and breaks the deck`() {
        val rows = groupTranscriptItems(
            listOf(
                complete("a", "甲", at = 1000),
                complete("b", "乙", at = 2000),
                waiting("w", "审批", at = 3000),
                complete("c", "丙", at = 4000),
                ended("d", "丁", at = 5000),
            ),
        )

        assertEquals(3, rows.size)
        assertEquals(listOf("a", "b"), assertIs<NoticeDeckItem>(rows[0]).blocks.map { it.id })
        assertEquals("w", assertIs<SingleItem>(rows[1]).block.stableId)
        assertEquals(listOf("c", "d"), assertIs<NoticeDeckItem>(rows[2]).blocks.map { it.id })
    }

    @Test
    fun `ordinary messages and agent replies break the deck`() {
        val rows = groupTranscriptItems(
            listOf(
                complete("a", "甲", at = 1000),
                complete("b", "乙", at = 2000),
                ordinary("u1", "我自己说的话", at = 3000),
                complete("c", "丙", at = 4000),
                agent("t1", at = 5000),
                complete("d", "丁", at = 6000),
                complete("e", "戊", at = 7000),
            ),
        )

        assertEquals(5, rows.size)
        assertEquals(listOf("a", "b"), assertIs<NoticeDeckItem>(rows[0]).blocks.map { it.id })
        assertEquals("u1", assertIs<SingleItem>(rows[1]).block.stableId)
        assertEquals("c", assertIs<SingleItem>(rows[2]).block.stableId)
        assertIs<TurnPieceItem>(rows[3])
        assertEquals(listOf("d", "e"), assertIs<NoticeDeckItem>(rows[4]).blocks.map { it.id })
    }

    @Test
    fun `non orchestrator user message is never decked`() {
        val rows = groupTranscriptItems(
            listOf(
                notice("u1", "", "普通消息", meta = null),
                notice("u2", "", "另一条普通消息", meta = null),
            ),
        )

        assertTrue(rows.all { it is SingleItem })
        assertEquals(2, rows.size)
    }

    @Test
    fun `peer messages join adjacent receipts into one deck`() {
        val rows = groupTranscriptItems(
            listOf(
                complete("a", "甲", at = 1000),
                peer("p", "邻居窗口发来的进展", at = 2000),
                ended("b", "乙", at = 3000),
            ),
        )

        val deck = assertIs<NoticeDeckItem>(rows.single())
        assertEquals(listOf("a", "p", "b"), deck.blocks.map { it.id })
    }

    @Test
    fun `peer message with attachments stays a full card and breaks the deck`() {
        val attachment = ChatAttachment(
            id = "att-1",
            filename = "report.pdf",
            mimeType = "application/pdf",
            size = 1024.0,
            path = "/uploads/report.pdf",
        )
        val rows = groupTranscriptItems(
            listOf(
                complete("a", "甲", at = 1000),
                complete("b", "乙", at = 2000),
                peer("p", "带附件的邻居消息", at = 3000, attachments = listOf(attachment)),
                complete("c", "丙", at = 4000),
                complete("d", "丁", at = 5000),
            ),
        )

        assertEquals(3, rows.size)
        assertEquals(listOf("a", "b"), assertIs<NoticeDeckItem>(rows[0]).blocks.map { it.id })
        assertEquals("p", assertIs<SingleItem>(rows[1]).block.stableId)
        assertEquals(listOf("c", "d"), assertIs<NoticeDeckItem>(rows[2]).blocks.map { it.id })
    }

    @Test
    fun `steered user text stays inside the running turn`() {
        val rows = groupTranscriptItems(
            listOf(
                agent("a1", "第一段", at = 1000),
                UserTextBlock(
                    id = "u1",
                    localId = "l1",
                    createdAt = 2000,
                    invokedAt = 2000,
                    text = "插入的话",
                    attachments = null,
                    status = null,
                    originalText = null,
                    meta = null,
                    steered = true,
                ),
                agent("a2", "第二段", at = 3000),
            ),
        )

        val pieces = rows.map { assertIs<TurnPieceItem>(it) }
        assertEquals(3, pieces.size)
        assertEquals(1, pieces.map { it.turnId }.distinct().size)
        assertEquals("a1", pieces.first().turnId)
        assertEquals("u1", pieces[1].block.stableId)
        assertTrue((pieces[1].block as UserTextBlock).steered)
        assertTrue(pieces.none { it.showTail && it.block is UserTextBlock })
    }

    @Test
    fun `steered receipts group into one deck inside the running turn`() {
        val rows = groupTranscriptItems(
            listOf(
                agent("a1", "输出前段", at = 1000),
                complete("r1", "甲", at = 2000, steered = true),
                reasoning("h1", at = 2100),
                complete("r2", "乙", at = 2200, steered = true),
                agent("a2", "输出后段", at = 3000),
            ),
        )

        val pieces = rows.map { assertIs<TurnPieceItem>(it) }
        assertEquals(3, pieces.size)
        assertEquals(1, pieces.map { it.turnId }.distinct().size)
        assertEquals(listOf("r1", "r2"), pieces[1].noticeDeck?.map { it.id })
        assertTrue(rows.none { it is NoticeDeckItem })
    }
}
