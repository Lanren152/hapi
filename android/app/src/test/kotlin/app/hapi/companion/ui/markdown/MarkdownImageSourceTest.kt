package app.hapi.companion.ui.markdown

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MarkdownImageSourceTest {
    @Test fun `accepts https and inline data images`() {
        assertEquals("https://example.com/image.png", markdownImageSource(" https://example.com/image.png "))
        assertEquals("data:image/png;base64,AQID", markdownImageSource("data:image/png;base64,AQID"))
    }

    @Test fun `rejects public cleartext and non-image sources`() {
        assertNull(markdownImageSource("http://example.com/image.png"))
        assertNull(markdownImageSource("file:///tmp/image.png"))
        assertNull(markdownImageSource("javascript:alert(1)"))
        assertNull(markdownImageSource("data:text/html;base64,PGI+"))
        assertNull(markdownImageSource(""))
    }
}
