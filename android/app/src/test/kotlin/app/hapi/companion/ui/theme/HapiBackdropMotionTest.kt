package app.hapi.companion.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HapiBackdropMotionTest {

    @Test
    fun `reduced motion pins every clock value to the same static phase`() {
        val expected = HapiAmbientPhase(seconds = 0f, moving = false, breathing = false)

        listOf(0f, 0.1f, 14f, 110f, 3_600f).forEach { seconds ->
            assertEquals(
                expected,
                ambientMotionPhase(seconds, reducedMotion = true, ambientMotion = true),
            )
        }
    }

    @Test
    fun `disabling ambient flow keeps breathing but freezes travel`() {
        val phase = ambientMotionPhase(seconds = 37f, reducedMotion = false, ambientMotion = false)

        assertEquals(37f, phase.seconds)
        assertFalse(phase.moving)
        assertTrue(phase.breathing)
    }

    @Test
    fun `normal motion preserves elapsed time and activates every dimension`() {
        val phase = ambientMotionPhase(seconds = 37f, reducedMotion = false, ambientMotion = true)

        assertEquals(37f, phase.seconds)
        assertTrue(phase.moving)
        assertTrue(phase.breathing)
    }
}
