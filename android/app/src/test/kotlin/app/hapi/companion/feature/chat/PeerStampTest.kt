package app.hapi.companion.feature.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PeerStampTest {
    @Test
    fun `parses peer identity from message meta`() {
        val meta = Json.parseToJsonElement(
            """
            {"sentFrom":"peer","peer":{"sessionId":"0f2c3a4b-1111-2222-3333-444455556666","name":"例程管家","machineId":"懒人的电脑","workspace":"D:/rain/龙虾"}}
            """.trimIndent(),
        ).jsonObject

        val stamp = parsePeerStamp(meta)

        assertEquals("0f2c3a4b-1111-2222-3333-444455556666", stamp?.sessionId)
        assertEquals("例程管家", stamp?.displayName)
        assertEquals("懒人的电脑 · 龙虾", stamp?.contextLabel)
    }

    @Test
    fun `falls back to the id prefix when the name is missing`() {
        val meta = Json.parseToJsonElement(
            """{"peer":{"sessionId":"1234567890abcdef"}}""",
        )

        assertEquals("12345678", parsePeerStamp(meta)?.displayName)
    }

    @Test
    fun `ignores messages without peer metadata`() {
        assertNull(parsePeerStamp(null))
        assertNull(parsePeerStamp(Json.parseToJsonElement("""{"sentFrom":"webapp"}""")))
        assertNull(parsePeerStamp(Json.parseToJsonElement("""{"peer":{"name":"no id"}}""")))
    }
}
