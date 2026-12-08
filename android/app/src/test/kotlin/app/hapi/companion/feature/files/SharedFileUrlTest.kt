package app.hapi.companion.feature.files

import kotlin.test.Test
import kotlin.test.assertEquals

class SharedFileUrlTest {

    private val funnel = "https://node.tailc4d6cd.ts.net/api/shared-files/abc/%E5%89%AA%E8%BE%91.apk"

    @Test
    fun `LAN hub rewrites a Funnel file link to LAN`() {
        assertEquals(
            "http://192.168.31.116:3006/api/shared-files/abc/%E5%89%AA%E8%BE%91.apk",
            sharedFileDownloadUrl(funnel, "http://192.168.31.116:3006"),
        )
    }

    @Test
    fun `Tailscale hub rewrites a Funnel file link to the overlay address`() {
        assertEquals(
            "http://100.94.162.30:3006/api/shared-files/abc/%E5%89%AA%E8%BE%91.apk",
            sharedFileDownloadUrl(funnel, "http://100.94.162.30:3006"),
        )
    }

    @Test
    fun `public VPS hub keeps the Funnel link`() {
        assertEquals(
            funnel,
            sharedFileDownloadUrl(funnel, "https://198.84.127.62.sslip.io:8443"),
        )
    }

    @Test
    fun `same origin is unchanged`() {
        assertEquals(
            funnel,
            sharedFileDownloadUrl(funnel, "https://node.tailc4d6cd.ts.net"),
        )
    }

    @Test
    fun `non shared paths and blank hubs are unchanged`() {
        assertEquals(
            "https://node.tailc4d6cd.ts.net/api/sessions/1",
            sharedFileDownloadUrl("https://node.tailc4d6cd.ts.net/api/sessions/1", "http://192.168.31.116:3006"),
        )
        assertEquals(funnel, sharedFileDownloadUrl(funnel, null))
        assertEquals(funnel, sharedFileDownloadUrl(funnel, "  "))
    }

    @Test
    fun `query and fragment are preserved`() {
        val withQuery = "$funnel?download=1#part"
        assertEquals(
            "http://192.168.31.116:3006/api/shared-files/abc/%E5%89%AA%E8%BE%91.apk?download=1#part",
            sharedFileDownloadUrl(withQuery, "http://192.168.31.116:3006/"),
        )
    }
}
