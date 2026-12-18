package app.hapi.companion.feature.chat

import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.ChatToolCall
import app.hapi.protocol.chat.GeneratedImageBlock
import app.hapi.protocol.chat.ToolCallBlock
import app.hapi.protocol.chat.ToolPermission
import app.hapi.protocol.chat.VisibleChatBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V4 图片在一级聊天流中的留存与堆叠：
 * 过程块移出后，连续图片（即便原本被 display_image 工具隔开）自动合并为一张堆叠卡，
 * 并保持与正文、非图片媒体、待审批卡片的先后顺序。
 */
class ImageProcessPlacementTest {

    private fun reasoning(id: String, at: Long = 1000) = AgentReasoningBlock(
        id = id, localId = null, createdAt = at, invokedAt = null, text = "思考 $id", meta = null,
    )

    private fun text(id: String, at: Long = 1000) = AgentTextBlock(
        id = id, localId = null, createdAt = at, invokedAt = null, text = "正文 $id", meta = null,
    )

    private fun tool(
        id: String,
        name: String = "Bash",
        state: String = "completed",
        permission: ToolPermission? = null,
        at: Long = 1000,
    ) = ToolCallBlock(
        id = id,
        localId = null,
        createdAt = at,
        invokedAt = null,
        tool = ChatToolCall(
            id = id,
            name = name,
            state = state,
            input = null,
            createdAt = at,
            completedAt = at.toDouble(),
            description = null,
            permission = permission,
        ),
        children = emptyList(),
        meta = null,
    )

    private fun image(id: String, mime: String = "image/png", at: Long = 1000) = GeneratedImageBlock(
        id = id,
        localId = null,
        createdAt = at,
        invokedAt = null,
        imageId = id,
        fileName = "$id.png",
        mimeType = mime,
        source = null,
        meta = null,
    )

    private fun pieces(blocks: List<VisibleChatBlock>): List<TurnPieceItem> =
        groupTranscriptItems(blocks).filterIsInstance<TurnPieceItem>()

    @Test
    fun `image stays above trailing text while process blocks are counted`() {
        val items = pieces(listOf(reasoning("r1"), tool("t1"), image("i1"), text("a1")))
        assertEquals(listOf("i1", "a1"), items.map { it.block.stableId })
        assertEquals(2, items.last().processStepCount)
    }

    @Test
    fun `consecutive screenshots across hidden tools merge into one image stack`() {
        val items = pieces(
            listOf(
                reasoning("r1"),
                tool("t1", name = "display_image"),
                image("i1"),
                tool("t2", name = "display_image"),
                image("i2"),
                text("a1"),
            ),
        )

        val imageItems = items.filter { it.block is GeneratedImageBlock || it.imageStack != null }
        assertEquals("两张连续截图应合成一张堆叠卡", 1, imageItems.size)
        val stack = imageItems.single()
        assertEquals(listOf("i1", "i2"), stack.imageStack?.map { it.stableId })
        assertEquals("i2", stack.block.stableId)
        assertEquals(listOf("i2", "a1"), items.map { it.block.stableId })
    }

    @Test
    fun `text before image keeps original order`() {
        val items = pieces(listOf(reasoning("r1"), text("a1"), image("i1")))
        assertEquals(listOf("a1", "i1"), items.map { it.block.stableId })
    }

    @Test
    fun `non-image generated media stays in place`() {
        val items = pieces(listOf(tool("t1"), image("v1", mime = "video/mp4"), text("a1")))
        assertEquals(listOf("v1", "a1"), items.map { it.block.stableId })
        assertTrue(items.first().imageStack == null)
    }

    @Test
    fun `pending permission card before image keeps order`() {
        val pending = tool(
            "p1",
            name = "Bash",
            state = "pending",
            permission = ToolPermission(id = "perm", status = "pending", presence = setOf("id", "status")),
        )
        val items = pieces(listOf(reasoning("r1"), pending, image("i1")))
        assertEquals(listOf("p1", "i1"), items.map { it.block.stableId })
    }
}
