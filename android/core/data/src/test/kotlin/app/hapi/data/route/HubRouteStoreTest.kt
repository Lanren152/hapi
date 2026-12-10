package app.hapi.data.route

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class HubRouteStoreTest {

    @Test
    fun `registerRoute maps the origin and the canonical key to one group`() = runTest {
        val store = HubRouteStore(InMemoryHubRouteStorage())
        store.load()

        store.registerRoute("https://node.tailc4d6cd.ts.net", "http://192.168.31.116:3006")
        store.registerRoute("https://198.84.127.62.sslip.io:8443", "http://192.168.31.116:3006")

        assertEquals("http://192.168.31.116:3006", store.groupKeyOf("http://192.168.31.116:3006"))
        assertEquals("http://192.168.31.116:3006", store.groupKeyOf("https://node.tailc4d6cd.ts.net"))
        assertEquals("http://192.168.31.116:3006", store.groupKeyOf("https://198.84.127.62.sslip.io:8443"))
        assertNull(store.groupKeyOf("https://other.example.com"))
    }

    @Test
    fun `group membership survives a reload`() = runTest {
        val storage = InMemoryHubRouteStorage()
        val first = HubRouteStore(storage)
        first.load()
        first.registerRoute("https://node.tailc4d6cd.ts.net", "http://192.168.31.116:3006")

        val second = HubRouteStore(storage)
        second.load()
        assertEquals("http://192.168.31.116:3006", second.groupKeyOf("https://node.tailc4d6cd.ts.net"))
        assertTrue(second.state.value.autoEnabled)
    }

    @Test
    fun `manual pick can pause auto and the choice persists`() = runTest {
        val storage = InMemoryHubRouteStorage()
        val first = HubRouteStore(storage)
        first.load()
        first.setAutoEnabled(false)

        val second = HubRouteStore(storage)
        second.load()
        assertFalse(second.state.value.autoEnabled)
    }

    @Test
    fun `removing an origin keeps the rest of the group`() = runTest {
        val store = HubRouteStore(InMemoryHubRouteStorage())
        store.load()
        store.registerRoute("https://node.tailc4d6cd.ts.net", "http://192.168.31.116:3006")
        store.registerRoute("https://198.84.127.62.sslip.io:8443", "http://192.168.31.116:3006")

        store.removeOrigin("https://198.84.127.62.sslip.io:8443")

        assertNull(store.groupKeyOf("https://198.84.127.62.sslip.io:8443"))
        assertEquals("http://192.168.31.116:3006", store.groupKeyOf("https://node.tailc4d6cd.ts.net"))
    }

    @Test
    fun `mergeGroup repoints every member and keeps one key`() = runTest {
        val store = HubRouteStore(InMemoryHubRouteStorage())
        store.load()
        store.registerRoute("https://node.tailc4d6cd.ts.net", "https://198.84.127.62.sslip.io:8443")
        store.registerRoute("http://192.168.31.116:3006", "http://192.168.31.116:3006")

        // The two groups turn out to be the same hub: LAN's key survives.
        store.mergeGroup("https://198.84.127.62.sslip.io:8443", "http://192.168.31.116:3006")

        assertEquals("http://192.168.31.116:3006", store.groupKeyOf("https://node.tailc4d6cd.ts.net"))
        assertEquals("http://192.168.31.116:3006", store.groupKeyOf("https://198.84.127.62.sslip.io:8443"))
        assertEquals("http://192.168.31.116:3006", store.groupKeyOf("http://192.168.31.116:3006"))
    }

    @Test
    fun `mergeGroup never folds a key into itself`() = runTest {
        val store = HubRouteStore(InMemoryHubRouteStorage())
        store.load()
        store.registerRoute("https://b.example", "https://a.example")

        store.mergeGroup("https://a.example", "https://a.example")

        assertEquals("https://a.example", store.groupKeyOf("https://b.example"))
    }

    @Test
    fun `chained keys resolve to the final group`() = runTest {
        val store = HubRouteStore(InMemoryHubRouteStorage())
        store.load()
        store.registerRoute("https://vps.example", "http://192.168.1.2:3006")
        // An older build could repoint the middle origin at a new key.
        store.registerRoute("http://192.168.1.2:3006", "https://node.example.ts.net")

        assertEquals("https://node.example.ts.net", store.groupKeyOf("https://vps.example"))
        assertEquals("https://node.example.ts.net", store.groupKeyOf("http://192.168.1.2:3006"))
    }

    @Test
    fun `removing the last peer prunes the bare group key`() = runTest {
        val store = HubRouteStore(InMemoryHubRouteStorage())
        store.load()
        store.registerRoute("https://node.example.ts.net", "http://192.168.1.2:3006")
        store.removeOrigin("https://node.example.ts.net")

        assertNull(store.groupKeyOf("http://192.168.1.2:3006"))
        assertTrue(store.state.value.groupOf.isEmpty())
    }
}
