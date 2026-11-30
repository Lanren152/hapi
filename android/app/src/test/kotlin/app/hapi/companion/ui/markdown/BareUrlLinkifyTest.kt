package app.hapi.companion.ui.markdown

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BareUrlLinkifyTest {

    @Test
    fun `finds bare urls and trims chinese and english punctuation`() {
        val text = "请看 https://example.github.io/docs。 然后 http://tailscale.com/status!"
        val urls = findBareUrls(text)
        assertEquals(
            listOf(
                "https://example.github.io/docs",
                "http://tailscale.com/status",
            ),
            urls.map { it.url },
        )
        assertTrue(text.substring(urls[0].range).startsWith("https://"))
        assertTrue(text.substring(urls[0].range.last + 1).startsWith("。"))
    }

    @Test
    fun `does not link email or path fragments`() {
        val text = "mail https://example.com user@example.com src/https://foo.example/path"
        val urls = findBareUrls(text)
        assertEquals(listOf("https://example.com"), urls.map { it.url })
    }

    @Test
    fun `supports multiple urls and rejects scheme without host`() {
        val text = "(https://a.example/x), https://b.example/y； https://"
        val urls = findBareUrls(text)
        assertEquals(
            listOf("https://a.example/x", "https://b.example/y"),
            urls.map { it.url },
        )
    }

    @Test
    fun `single url code block only accepts one trimmed url`() {
        assertEquals(
            "https://example.github.io/docs",
            singleUrlFromCodeBlock("  https://example.github.io/docs\n"),
        )
        assertNull(singleUrlFromCodeBlock("https://a.example\nhttps://b.example"))
        assertNull(singleUrlFromCodeBlock("curl https://example.com"))
        assertNull(singleUrlFromCodeBlock("{\"url\":\"https://example.com\"}"))
        assertNull(singleUrlFromCodeBlock("https://example.com。"))
        assertNull(singleUrlFromCodeBlock(""))
    }
}
