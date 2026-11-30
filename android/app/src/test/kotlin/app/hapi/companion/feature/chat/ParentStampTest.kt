package app.hapi.companion.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ParentStampTest {
    private val block = """
        ## Parent
        [研究员](/sessions/123e4567-e89b-12d3-a456-426614174000)

        把这三件事查清楚。
    """.trimIndent()

    @Test fun parsesParentIdAndTitle() {
        val stamp = parseParentStamp(block)!!
        assertEquals("123e4567-e89b-12d3-a456-426614174000", stamp.sessionId)
        assertEquals("研究员", stamp.title)
    }

    @Test fun stripsTheStampAndKeepsRemit() {
        assertEquals("把这三件事查清楚。", stripParentStamp(block).trim())
    }

    @Test fun acceptsLeadingBlankLines() {
        val stamp = parseParentStamp("\n\n" + block)
        assertEquals("123e4567-e89b-12d3-a456-426614174000", stamp?.sessionId)
    }

    @Test fun noStampLeavesTextUntouched() {
        val plain = "只是一条普通消息"
        assertNull(parseParentStamp(plain))
        assertEquals(plain, stripParentStamp(plain))
    }

    @Test fun emptyRemitStripsToNothing() {
        val onlyStamp = "## Parent\n[x](/sessions/abc)"
        assertEquals("", stripParentStamp(onlyStamp).trim())
    }

    @Test fun internalSessionLinksAreRecognized() {
        assertEquals("abc", internalSessionId("/sessions/abc"))
        assertNull(internalSessionId("https://hub.example.com/sessions/abc"))
        assertNull(internalSessionId("https://example.com/sessions/abc/files"))
        assertNull(internalSessionId("https://example.com/docs"))
    }
}
