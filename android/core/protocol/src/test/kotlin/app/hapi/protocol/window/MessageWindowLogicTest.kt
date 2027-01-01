package app.hapi.protocol.window

import app.hapi.protocol.wire.DecryptedMessage
import app.hapi.protocol.wire.MessagesPage
import app.hapi.protocol.wire.OptionalField
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * A4 的窗口侧纯函数（2026-11-22，上游 523decdf）：按 id 原地刷新、以及
 * gap-recovery upsert 的「保留更旧已加载行 / older 游标不回跳 / 历史预算」。
 */
class MessageWindowLogicTest {

    private fun row(id: String, seq: Long, at: Long, text: String = id): WindowMessage = WindowMessage(
        wire = DecryptedMessage(
            id = id,
            seq = seq,
            localId = null,
            createdAt = at,
            invokedAt = OptionalField.Present(null),
            content = buildJsonObject {
                put("role", "agent")
                put("content", buildJsonObject {
                    put("type", "codex")
                    put("data", buildJsonObject {
                        put("type", "message")
                        put("message", text)
                    })
                })
            },
        ),
    )

    @Test
    fun `markConsumed records live steered marker and later echoes preserve it`() {
        val local = WindowMessage(
            wire = DecryptedMessage(
                id = "srv-1",
                seq = 1,
                localId = "local-1",
                createdAt = 1000,
                invokedAt = OptionalField.Present(null),
                content = buildJsonObject {
                    put("role", "user")
                    put("content", buildJsonObject {
                        put("type", "text")
                        put("text", "插入当前回合")
                    })
                },
            ),
        )
        val previous = MessageWindowLogic.createState("s").copy(messages = listOf(local))

        val next = MessageWindowLogic.markConsumed(previous, listOf("local-1"), 2000, steered = true)
        val consumed = next.messages.single()
        assertEquals(2000L, consumed.invokedAtOrNull)
        assertTrue(consumed.steered)

        // A later refetch/echo omits the live-only marker; the in-window row keeps it.
        val echo = WindowMessage(consumed.wire)
        val merged = MessageMerge.mergeMessages(next.messages, listOf(echo))
        assertTrue(merged.single().steered)
    }

    @Test
    fun `mergeRefreshedRow swaps content in place and keeps order`() {
        val a = row("a", seq = 1, at = 1000)
        val b = row("b", seq = 2, at = 2000)
        val state = MessageWindowLogic.createState("s").copy(
            messages = listOf(a, b),
            oldestSeq = 1,
            newestSeq = 2,
        )
        val refreshedB = row("b", seq = 2, at = 2000, text = "b-refreshed")

        val next = MessageWindowLogic.mergeRefreshedRow(state, refreshedB)

        assertEquals(listOf("a", "b"), next.messages.map { it.id })
        assertEquals("b-refreshed", next.messages.last().textForTest())
        assertEquals(state.messagesVersion + 1, next.messagesVersion)
        assertEquals(1L, next.oldestSeq)
        assertEquals(2L, next.newestSeq)
    }

    @Test
    fun `upsert keeps rows older than the page and the older cursor`() {
        val older = row("older", seq = 1, at = 1000)
        val newest = row("newest", seq = 3, at = 3000)
        val previous = MessageWindowLogic.createState("s").copy(
            messages = listOf(older, newest),
            oldestPosition = MessagePosition(at = 1000, seq = 1),
            newestPosition = MessagePosition(at = 3000, seq = 3),
            epoch = 1,
        )
        val page = MessagesPage(
            direction = "latest",
            limit = 2,
            epoch = 1,
            reset = false,
            nextBeforeSeq = 2,
            nextBeforeAt = 2000,
            snapshotHeadSeq = 3,
            snapshotHeadAt = 3000,
            hasMore = true,
        )

        val next = MessageWindowLogic.applyLatestResponse(
            previous = previous,
            responseMessages = listOf(row("newest", seq = 3, at = 3000, text = "newest-refreshed")),
            page = page,
            replaceServerRows = false,
            // These rows existed when the request started; without the
            // baseline the merge would treat the stale local copy as a
            // concurrent row and overwrite the refreshed response row.
            requestBaseline = mapOf("older" to older, "newest" to newest),
            trimLimit = 10,
        )

        // 比响应页更旧的已加载行保留；older 游标停在更旧的一侧（1000/1），
        // 不跳到响应页边界（2000/2）。
        assertEquals(listOf("older", "newest"), next.messages.map { it.id })
        assertEquals(MessagePosition(at = 1000, seq = 1), next.oldestPosition)
        assertEquals("newest-refreshed", next.messages.last().textForTest())
    }

    @Test
    fun `trimLimit bounds the merged window`() {
        val rows = (1L..5L).map { row("m$it", seq = it, at = it * 1000) }
        val previous = MessageWindowLogic.createState("s").copy(
            messages = rows,
            oldestPosition = MessagePosition(at = 1000, seq = 1),
            newestPosition = MessagePosition(at = 5000, seq = 5),
            epoch = 1,
        )
        val page = MessagesPage(
            direction = "latest",
            limit = 1,
            epoch = 1,
            reset = false,
            nextBeforeSeq = 5,
            nextBeforeAt = 5000,
            snapshotHeadSeq = 5,
            snapshotHeadAt = 5000,
            hasMore = true,
        )

        val next = MessageWindowLogic.applyLatestResponse(
            previous = previous,
            responseMessages = listOf(row("m6", seq = 6, at = 6000)),
            page = page,
            replaceServerRows = false,
            requestBaseline = emptyMap(),
            trimLimit = 3,
        )

        assertEquals(listOf("m4", "m5", "m6"), next.messages.map { it.id })
    }

    @Test
    fun `deliveryPending maps to dispatching while plain indeterminate stays unknown`() {
        fun wire(pending: Boolean) = DecryptedMessage(
            id = "srv-pending",
            seq = 1,
            localId = "local-pending",
            createdAt = 1000,
            invokedAt = OptionalField.Present(null),
            deliveryState = "indeterminate",
            deliveryPending = pending,
            content = buildJsonObject {
                put("role", "user")
                put("content", buildJsonObject {
                    put("type", "text")
                    put("text", "插入当前回合")
                })
            },
        )

        assertEquals(MessageStatus.Dispatching, wire(pending = true).asWindowMessage().status)
        assertEquals(MessageStatus.Indeterminate, wire(pending = false).asWindowMessage().status)
    }

    @Test
    fun `dispatching transitions through indeterminate requeued or consumed`() {
        val local = WindowMessage(
            wire = DecryptedMessage(
                id = "srv-2",
                seq = 1,
                localId = "local-2",
                createdAt = 1000,
                invokedAt = OptionalField.Present(null),
                content = buildJsonObject {
                    put("role", "user")
                    put("content", buildJsonObject {
                        put("type", "text")
                        put("text", "插入当前回合")
                    })
                },
            ),
            status = MessageStatus.Queued,
        )
        val previous = MessageWindowLogic.createState("s").copy(messages = listOf(local))

        val dispatching = MessageWindowLogic.markDispatching(previous, listOf("local-2"))
        assertEquals(MessageStatus.Dispatching, dispatching.messages.single().status)

        val held = MessageWindowLogic.markIndeterminate(dispatching, listOf("local-2"))
        assertEquals(MessageStatus.Indeterminate, held.messages.single().status)

        val requeued = MessageWindowLogic.markRequeued(held, listOf("local-2"))
        assertEquals(MessageStatus.Queued, requeued.messages.single().status)

        val consumed = MessageWindowLogic.markConsumed(
            MessageWindowLogic.markDispatching(requeued, listOf("local-2")),
            listOf("local-2"),
            2500,
            steered = true,
        ).messages.single()
        assertEquals(MessageStatus.Sent, consumed.status)
        assertEquals(2500L, consumed.invokedAtOrNull)
        assertTrue(consumed.steered)
    }

    private fun WindowMessage.textForTest(): String =
        (wire.content as kotlinx.serialization.json.JsonObject)["content"]!!
            .let { it as kotlinx.serialization.json.JsonObject }["data"]!!
            .let { it as kotlinx.serialization.json.JsonObject }["message"]!!
            .let { (it as kotlinx.serialization.json.JsonPrimitive).content }
}
