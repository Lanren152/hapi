package app.hapi.companion.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentMascotTest {

    @Test
    fun `resolves distinct animation species for flagship agents`() {
        assertEquals(MascotSpecies.Claude, resolveMascotSpecies("claude"))
        assertEquals(MascotSpecies.Claude, resolveMascotSpecies(" Claude "))
        assertEquals(MascotSpecies.Gemini, resolveMascotSpecies("gemini"))
        assertEquals(MascotSpecies.Codex, resolveMascotSpecies("codex"))
        assertEquals(MascotSpecies.Agy, resolveMascotSpecies("agy"))
        assertEquals(MascotSpecies.Generic, resolveMascotSpecies("cursor"))
        assertEquals(MascotSpecies.Generic, resolveMascotSpecies(null))
    }

    @Test
    fun `morph scale follows elastic shrink overshoot settle curve`() {
        assertEquals(1.0f, mascotMorphScale(0f), 0.01f)
        assertEquals(0.75f, mascotMorphScale(0.35f), 0.02f)
        assertTrue(mascotMorphScale(0.75f) > 1.04f)
        assertEquals(1.0f, mascotMorphScale(1f), 0.01f)
    }
}
