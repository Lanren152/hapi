package app.hapi.protocol

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The plaintext rule from the automatic-route work (2026-12-10): a LAN hub is
 * plain HTTP and must stay pairable, while public plaintext stays refused.
 */
class HubAddressesTest {

    @Test
    fun `plaintext is allowed on LAN and overlay hosts`() {
        assertTrue(HubAddresses.allowsPlaintext("192.168.31.116"))
        assertTrue(HubAddresses.allowsPlaintext("10.0.2.2"))
        assertTrue(HubAddresses.allowsPlaintext("172.20.1.5"))
        assertTrue(HubAddresses.allowsPlaintext("100.94.162.30"))
        assertTrue(HubAddresses.allowsPlaintext("127.0.0.1"))
        assertTrue(HubAddresses.allowsPlaintext("node.tailc4d6cd.ts.net"))
        assertTrue(HubAddresses.allowsPlaintext("hub.local"))
    }

    @Test
    fun `plaintext is refused on public hosts`() {
        assertFalse(HubAddresses.allowsPlaintext("198.84.127.62"))
        assertFalse(HubAddresses.allowsPlaintext("example.com"))
        assertFalse(HubAddresses.allowsPlaintext("8.8.8.8"))
    }

    @Test
    fun `hub URLs keep the LAN in and public HTTP out`() {
        assertTrue(HubAddresses.isValidHubUrl("http://192.168.31.116:3006"))
        assertTrue(HubAddresses.isValidHubUrl("http://100.94.162.30:3006"))
        assertTrue(HubAddresses.isValidHubUrl("http://192.168.31.116:3007"))
        assertTrue(HubAddresses.isValidHubUrl("https://node.tailc4d6cd.ts.net"))
        assertTrue(HubAddresses.isValidHubUrl("https://198.84.127.62.sslip.io:8443"))

        assertFalse(HubAddresses.isValidHubUrl("http://198.84.127.62:8443"))
        assertFalse(HubAddresses.isValidHubUrl("http://example.com"))
        assertFalse(HubAddresses.isValidHubUrl("ftp://192.168.31.116:3006"))
        assertFalse(HubAddresses.isValidHubUrl("not a url"))
    }
}
