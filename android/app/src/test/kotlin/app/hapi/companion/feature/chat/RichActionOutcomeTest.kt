package app.hapi.companion.feature.chat

import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.UserTextBlock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 一次性富卡片（choice / confirm）的已发送判定：按聊天历史里该 Agent 回合之后的
 * 第一条真实用户回复锁定，列表回收或切会话重进后也不会重新变回可点。
 */
class RichActionOutcomeTest {

    private fun agent(id: String, text: String = "请选择") = AgentTextBlock(
        id = id, localId = null, createdAt = 1000, invokedAt = null, text = text, meta = null,
    )

    private fun user(
        id: String,
        text: String,
        meta: JsonObject? = null,
        status: String? = null,
    ) = UserTextBlock(
        id = id,
        localId = null,
        createdAt = 2000,
        invokedAt = null,
        text = text,
        attachments = null,
        status = status,
        originalText = null,
        meta = meta,
    )

    @Test
    fun `next real user reply resolves all agent blocks of the finished turn`() {
        val blocks = listOf(
            agent("a1"),
            agent("a2"),
            user("o1", "[子会话完成] 「甲」已完成。", JsonObject(mapOf("sentFrom" to JsonPrimitive("orchestrator")))),
            user(
                "p1",
                "同级窗口发来的话",
                JsonObject(
                    mapOf(
                        "peer" to JsonObject(
                            mapOf(
                                "sessionId" to JsonPrimitive("peer-1"),
                                "name" to JsonPrimitive("旁窗"),
                            ),
                        ),
                    ),
                ),
            ),
            user("u1", "  走 A：年鉴卷首体  "),
            agent("a3"),
        )

        assertEquals(
            mapOf("a1" to "走 A：年鉴卷首体", "a2" to "走 A：年鉴卷首体"),
            resolvedRichActionOutcomes(blocks),
        )
    }

    @Test
    fun `orchestrator and peer notices do not lock a pending choice`() {
        val blocks = listOf(
            agent("a1"),
            user("o1", "[子会话完成] 「甲」已完成。", JsonObject(mapOf("sentFrom" to JsonPrimitive("orchestrator")))),
            user(
                "p1",
                "同级窗口发来的话",
                JsonObject(
                    mapOf(
                        "peer" to JsonObject(mapOf("sessionId" to JsonPrimitive("peer-1"))),
                    ),
                ),
            ),
        )

        assertTrue(resolvedRichActionOutcomes(blocks).isEmpty())
    }

    @Test
    fun `failed optimistic reply still locks the earlier choice`() {
        val blocks = listOf(
            agent("a1"),
            user("u1", "走 B：群史说书体", status = "failed"),
        )

        assertEquals(mapOf("a1" to "走 B：群史说书体"), resolvedRichActionOutcomes(blocks))
    }

    @Test
    fun `grouped agent piece carries the resolved reply for the card`() {
        val rows = groupTranscriptItems(
            listOf(
                agent("a1", "```hapi-block\n{\"v\":1,\"type\":\"choice\"}\n```"),
                user("u1", "走 A：年鉴卷首体"),
            ),
        )
        val piece = rows.filterIsInstance<TurnPieceItem>().single {
            it.block is AgentTextBlock && it.block.id == "a1"
        }
        assertEquals("走 A：年鉴卷首体", piece.resolvedActionMessage)
    }
}
