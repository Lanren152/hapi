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
 * 图片归上方视觉区（2026-12-15）：
 *
 * display_image 工具调用刚发完、下一块思考/工具还没到时，图片块排在分界点之后。
 * 它必须一开始就出现在折叠行上方并立即参与照片堆叠，不能先落在折叠行下面、
 * 等分界点后移才跳上去。分界点之后开头的连续图片才提前归位；正文、不可折叠的
 * 工具卡或非图片媒体仍在原位，避免打乱时间顺序。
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
        groupTranscriptItems(blocks, foldProcess = true).filterIsInstance<TurnPieceItem>()

    private fun indexOfFold(items: List<TurnPieceItem>): Int =
        items.indexOfFirst { it.processFold != null }

    private fun indexOfBlock(items: List<TurnPieceItem>, id: String): Int =
        items.indexOfFirst { it.block.stableId == id }

    @Test
    fun `trailing image after last process block sits above fold immediately`() {
        val items = pieces(listOf(reasoning("r1"), tool("t1"), image("i1"), text("a1")))
        val imageIndex = indexOfBlock(items, "i1")
        val foldIndex = indexOfFold(items)
        val textIndex = indexOfBlock(items, "a1")

        assertTrue("图片应在折叠行上方", imageIndex >= 0 && imageIndex < foldIndex)
        assertTrue("正文仍在折叠行下方", foldIndex < textIndex)
    }

    @Test
    fun `image keeps its place above fold once the next process block arrives`() {
        val before = pieces(listOf(reasoning("r1"), tool("t1"), image("i1"), text("a1")))
        val after = pieces(listOf(reasoning("r1"), tool("t1"), image("i1"), tool("t2"), text("a1")))

        assertEquals(
            "新工具到达前后，图片、折叠行、正文的相对位置不变",
            before.map { it.block.stableId },
            after.map { it.block.stableId }
        )
        assertEquals(listOf("i1", "r1", "a1"), after.map { it.block.stableId })
        assertEquals(2, after.first { it.processFold != null }.processFold!!.tools)
    }

    @Test
    fun `new screenshot stacks with the image above without waiting for another process block`() {
        val items = pieces(listOf(
            reasoning("r1"),
            tool("t1", name = "display_image"),
            image("i1"),
            tool("t2", name = "display_image"),
            image("i2"),
            text("a1"),
        ))

        val imageItems = items.filter { it.block is GeneratedImageBlock || it.imageStack != null }
        assertEquals("两张连续截图应合成一张堆叠卡", 1, imageItems.size)
        val stack = imageItems.single()
        assertEquals(listOf("i1", "i2"), stack.imageStack?.map { it.stableId })
        assertEquals("i2", stack.block.stableId)
        assertTrue("堆叠卡在折叠行上方", items.indexOf(stack) < indexOfFold(items))
        assertTrue("正文在折叠行下方", indexOfFold(items) < indexOfBlock(items, "a1"))
    }

    @Test
    fun `text before a trailing image keeps original order`() {
        val items = pieces(listOf(reasoning("r1"), text("a1"), image("i1")))

        val foldIndex = indexOfFold(items)
        val textIndex = indexOfBlock(items, "a1")
        val imageIndex = indexOfBlock(items, "i1")

        assertTrue(foldIndex >= 0 && foldIndex < textIndex)
        assertTrue("不把正文之后的图片提到正文之前", textIndex < imageIndex)
    }

    @Test
    fun `non-image generated media stays in place`() {
        val items = pieces(listOf(tool("t1"), image("v1", mime = "video/mp4"), text("a1")))

        val foldIndex = indexOfFold(items)
        val videoIndex = indexOfBlock(items, "v1")
        assertTrue(foldIndex >= 0 && foldIndex < videoIndex)
        assertTrue(videoIndex < indexOfBlock(items, "a1"))
    }

    @Test
    fun `pending permission card before trailing image keeps order`() {
        val pending = tool(
            "p1",
            name = "Bash",
            state = "pending",
            permission = ToolPermission(id = "perm", status = "pending", presence = setOf("id", "status")),
        )
        val items = pieces(listOf(reasoning("r1"), pending, image("i1")))

        val foldIndex = indexOfFold(items)
        val pendingIndex = indexOfBlock(items, "p1")
        val imageIndex = indexOfBlock(items, "i1")
        assertTrue(foldIndex >= 0 && foldIndex < pendingIndex)
        assertTrue(pendingIndex < imageIndex)
    }
}
