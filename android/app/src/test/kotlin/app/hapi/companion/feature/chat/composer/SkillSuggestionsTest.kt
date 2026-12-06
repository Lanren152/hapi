package app.hapi.companion.feature.chat.composer

import app.hapi.protocol.wire.SkillSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SkillSuggestionsTest {

    private val catalogue = listOf(
        SkillSummary("code-review", "review a diff"),
        SkillSummary("code-wiki", "explain code"),
        SkillSummary("video", "make a video"),
    )

    @Test
    fun `token only opens on a bare dollar token at the caret`() {
        assertNotNull(SkillSuggestions.token("$", 1, 1))
        assertNotNull(SkillSuggestions.token("run \$co", 7, 7))
        assertNull(SkillSuggestions.token("price$", 6, 6))
        assertNull(SkillSuggestions.token("run \$co", 3, 3))
        assertNull(SkillSuggestions.token("run \$co now", 11, 11))
    }

    @Test
    fun `filter ranks exact then prefix then substring and keeps recency`() {
        val names = SkillSuggestions.filter(catalogue, "code", listOf("code-wiki"))
            .map { it.name }
        assertEquals(listOf("code-wiki", "code-review"), names)

        val exact = SkillSuggestions.filter(catalogue, "video", emptyList()).map { it.name }
        assertEquals(listOf("video"), exact)
    }

    @Test
    fun `insert replaces the whole token and keeps the trailing prose`() {
        val text = "please \$cod and review"
        val caret = text.indexOf("\$cod") + 4
        val token = SkillSuggestions.token(text, caret, caret)!!
        val known = catalogue.map { skillNameKey(it.name) }.toSet()
        val skill = catalogue.first { it.name == "code-review" }
        val suggestion = SkillSuggestion(
            skill = skill,
            token = token,
            opening = 0L,
            replacementEnd = SkillSuggestions.replacementEnd(token, skill, known, 12),
        )
        val edit = SkillSuggestions.insert(text, suggestion)
        assertEquals("please \$code-review and review", edit.text)
        assertEquals(edit.text.indexOf("and review"), edit.caret)
    }

    @Test
    fun `insert at the tail adds one trailing space`() {
        val text = "\$vid"
        val token = SkillSuggestions.token(text, text.length, text.length)!!
        val known = catalogue.map { skillNameKey(it.name) }.toSet()
        val skill = catalogue.first { it.name == "video" }
        val edit = SkillSuggestions.insert(
            text,
            SkillSuggestion(skill, token, 0L, SkillSuggestions.replacementEnd(token, skill, known, 12)),
        )
        assertEquals("\$video ", edit.text)
        assertEquals(7, edit.caret)
    }
}
