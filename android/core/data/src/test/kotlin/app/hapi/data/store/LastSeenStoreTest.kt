package app.hapi.data.store

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class LastSeenStoreTest {

    private fun unread(row: app.hapi.protocol.wire.SessionSummary, lastSeenAt: Long): Boolean =
        LastSeenStore.isUnread(row, LastSeenState(lastSeen = mapOf(row.id to lastSeenAt)))

    @Test
    fun `markSeen is monotonic max`() = runTest {
        val store = LastSeenStore(backgroundScope)
        store.markSeen("s1", 1_000)
        assertEquals(1_000, store.lastSeenAt("s1"))
        store.markSeen("s1", 500) // stale screen must not rewind
        assertEquals(1_000, store.lastSeenAt("s1"))
        store.markSeen("s1", 2_000)
        assertEquals(2_000, store.lastSeenAt("s1"))
        assertEquals(0, store.lastSeenAt("unknown"))
    }

    @Test
    fun `unread compares updatedAt against the watermark`() = runTest {
        val row = summary("s1", updatedAt = 1_000)
        assertTrue(unread(row, 0))
        assertTrue(unread(row, 999))
        assertFalse(unread(row, 1_000))
        assertFalse(unread(row, 2_000))
    }

    @Test
    fun `manual unread survives a read watermark until the session is seen`() = runTest {
        val store = LastSeenStore(backgroundScope)
        val row = summary("s1", updatedAt = 1_000)
        store.markSeen("s1", 1_000)
        assertFalse(LastSeenStore.isUnread(row, store.state.value))

        store.markUnread("s1")
        assertTrue(LastSeenStore.isUnread(row, store.state.value))

        // Opening the session clears the manual flag even when updatedAt did not move.
        store.markSeen("s1", 1_000)
        assertFalse(LastSeenStore.isUnread(row, store.state.value))
    }

    @Test
    fun `baseline seeds missing watermarks only once per scope`() = runTest {
        val store = LastSeenStore(backgroundScope)
        store.markSeen("seen", 50)
        store.initializeBaseline(
            "hub-a",
            listOf(summary("seen", updatedAt = 900), summary("fresh", updatedAt = 700)),
        )
        // Existing watermarks are never overwritten; missing ones seed at updatedAt.
        assertEquals(50, store.lastSeenAt("seen"))
        assertEquals(700, store.lastSeenAt("fresh"))
        assertFalse(unread(summary("fresh", updatedAt = 700), store.lastSeenAt("fresh")))

        // Second call for the same scope is a no-op — later sessions stay unread.
        store.initializeBaseline("hub-a", listOf(summary("later", updatedAt = 999)))
        assertEquals(0, store.lastSeenAt("later"))
        assertTrue(unread(summary("later", updatedAt = 999), store.lastSeenAt("later")))
    }

    @Test
    fun `state round-trips through the snapshot`() = runTest {
        val dir = Files.createTempDirectory("last-seen").toFile()
        val store = LastSeenStore(backgroundScope, dir)
        store.markSeen("s1", 1_234)
        store.initializeBaseline("hub-a", emptyList())
        store.flushPersistence()

        val cold = LastSeenStore(backgroundScope, dir)
        assertEquals(1_234, cold.lastSeenAt("s1"))
        // Baseline flag persists too — no re-seeding on cold start.
        cold.initializeBaseline("hub-a", listOf(summary("s2", updatedAt = 700)))
        assertEquals(0, cold.lastSeenAt("s2"))
    }
}
