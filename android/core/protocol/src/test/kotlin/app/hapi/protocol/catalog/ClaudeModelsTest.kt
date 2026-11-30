package app.hapi.protocol.catalog

import app.hapi.protocol.wire.ClaudeModelSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ClaudeModelsTest {

    private val catalog = listOf(
        ClaudeModelSummary(value = "default", displayName = "Default", effortLevels = listOf("low", "high")),
        ClaudeModelSummary(value = "opus", displayName = "Opus", effortLevels = listOf("low", "high", "max")),
        ClaudeModelSummary(value = "sonnet", displayName = "Sonnet 4.7", effortLevels = listOf("low", "high")),
        ClaudeModelSummary(value = "claude-opus-4-6", displayName = "Opus 4.6", effortLevels = emptyList()),
    )

    @Test
    fun `choices put each family's newest model first and omit default`() {
        val choices = ClaudeModels.choices(catalog)
        assertEquals(listOf("opus", "sonnet", "claude-opus-4-6"), choices.map { it.value })
        assertEquals(listOf("main", "main", "other"), choices.map { it.section })
    }

    @Test
    fun `catalog options keep default and a saved model the catalog dropped`() {
        val options = ClaudeModels.catalogOptions(catalog, currentModel = "legacy-custom")
        assertEquals(listOf(null, "legacy-custom", "opus", "sonnet", "claude-opus-4-6"), options.map { it.value })
        assertEquals("legacy-custom", options[1].label)
    }

    @Test
    fun `effort levels distinguish unknown from no effort control`() {
        assertEquals(listOf("low", "high", "max"), ClaudeModels.effortLevelsForModel("opus", catalog))
        assertEquals(emptyList(), ClaudeModels.effortLevelsForModel("claude-opus-4-6", catalog))
        assertNull(ClaudeModels.effortLevelsForModel("missing", catalog))
        assertEquals(listOf("low", "high"), ClaudeModels.effortLevelsForModel(null, catalog))
    }

    @Test
    fun `resolve effort clears only a level the new model rejects`() {
        assertEquals("max", ClaudeModels.resolveEffort("max", "opus", catalog))
        assertNull(ClaudeModels.resolveEffort("max", "sonnet", catalog))
        assertEquals("max", ClaudeModels.resolveEffort("max", "missing", catalog))
        assertNull(ClaudeModels.resolveEffort("max", "claude-opus-4-6", catalog))
    }
}
