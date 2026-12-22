package app.hapi.companion.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.markdown.MarkdownRenderCache
import app.hapi.companion.ui.markdown.markdownPieceCountNonBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class SmoothnessCacheTest {

    @Test
    fun `markdownPieceCountNonBlocking falls back without synchronous parse and uses prepared count`() {
        val cache = MarkdownRenderCache()
        val sample = "# Heading\n\nParagraph one.\n\nParagraph two."

        // Uncached: must not parse synchronously, must preserve previous-frame fallback count.
        assertEquals(3, markdownPieceCountNonBlocking(sample, cache, fallback = 3))
        assertNull(cache.cached(sample))

        // After background prepare(), non-blocking lookup returns the exact piece count.
        cache.prepare(setOf(sample))
        assertEquals(3, markdownPieceCountNonBlocking(sample, cache, fallback = 1))
    }

    @Test
    fun `RimDrawCache reuses Outline and Brushes for unchanged inputs and invalidates on change`() {
        val cache = RimDrawCache()
        val shape = RoundedCornerShape(16.dp)
        val size = Size(240f, 80f)
        val density = Density(3f)

        val o1 = cache.outline(shape, size, LayoutDirection.Ltr, density)
        val o2 = cache.outline(shape, size, LayoutDirection.Ltr, density)
        assertSame(o1, o2)

        val o3 = cache.outline(shape, Size(260f, 80f), LayoutDirection.Ltr, density)
        assertNotSame(o1, o3)

        val b1 = cache.rimBrush(size, 0.3f, -0.95f, Color.White, Color.Gray, Color.Black)
        val b2 = cache.rimBrush(size, 0.3001f, -0.9501f, Color.White, Color.Gray, Color.Black)
        assertSame(b1, b2)

        val b3 = cache.rimBrush(size, -0.4f, -0.91f, Color.White, Color.Gray, Color.Black)
        assertNotSame(b1, b3)
    }
}
