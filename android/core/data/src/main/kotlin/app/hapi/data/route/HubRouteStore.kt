package app.hapi.data.route

import app.hapi.protocol.wire.HapiJson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/**
 * Persistence seam for [HubRouteStore]; `:app` wires a DataStore-backed
 * implementation, tests use [InMemoryHubRouteStorage].
 */
interface HubRouteStorage {
    suspend fun read(): String?
    suspend fun write(value: String)
}

/** Hermetic in-memory [HubRouteStorage]. */
class InMemoryHubRouteStorage(initial: String? = null) : HubRouteStorage {
    @Volatile
    var stored: String? = initial
        private set

    override suspend fun read(): String? = stored

    override suspend fun write(value: String) {
        stored = value
    }
}

/**
 * Route groups for the paired-hoc roster (2026-12-10).
 *
 * The same physical hub is often reachable through several origins (LAN,
 * Tailscale, a VPS reverse proxy). The hub roster stores each origin as its
 * own entry; this store records which entries are **routes of the same hub**
 * so the app can switch transports without treating them as different hubs
 * (local snapshots, drafts and downloads stay shared under the group key).
 *
 * Membership is only ever written after `POST /api/auth` accepts the active
 * hub's access token on the candidate origin — same token means same hub.
 */
@Serializable
data class HubRouteState(
    /** origin -> canonical origin shared by every route of that hub. */
    val groupOf: Map<String, String> = emptyMap(),
    /**
     * Automatic route selection. A manual hub pick in the switcher turns this
     * off until the user re-enables it in settings.
     */
    val autoEnabled: Boolean = true,
)

/**
 * Ordered, persisted route-group bookkeeping. Mutations are serialized and
 * mirrored to [state] before they reach storage, mirroring [HubRegistry].
 */
class HubRouteStore(private val storage: HubRouteStorage) {

    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(HubRouteState())

    val state: StateFlow<HubRouteState> = mutableState.asStateFlow()

    /**
     * Canonical group key for [origin], or null when it is not a known route.
     *
     * Chains are followed to a fixpoint: an older build could leave
     * `vps -> lan` while `lan -> funnel`, and comparing the raw values would
     * split one hub into two candidate sets. Cycles stop after a few hops.
     */
    fun groupKeyOf(origin: String): String? {
        val map = mutableState.value.groupOf
        var key = map[origin] ?: return null
        var hops = 0
        while (hops++ < MAX_GROUP_HOPS) {
            val next = map[key] ?: return key
            if (next == key) return key
            key = next
        }
        return key
    }

    /** Loads the persisted snapshot (call once at startup, before mutations). */
    suspend fun load() {
        mutex.withLock {
            val raw = storage.read() ?: return
            val loaded = try {
                HapiJson.decodeFromString<HubRouteState>(raw)
            } catch (_: Exception) {
                return // corrupt snapshot: keep the empty default
            }
            mutableState.value = sanitize(loaded)
        }
    }

    /**
     * Records [origin] as a route of the hub identified by [groupKey]. The
     * group key itself stays a member of its own group.
     */
    suspend fun registerRoute(origin: String, groupKey: String) {
        if (origin.isBlank() || groupKey.isBlank()) return
        mutate { current ->
            val canonical = current.groupOf[groupKey] ?: groupKey
            current.copy(
                groupOf = current.groupOf + (canonical to canonical) + (origin to canonical),
            )
        }
    }

    /** Drops [origin] from its group (sign-out); the rest of the group stays. */
    suspend fun removeOrigin(origin: String) {
        mutate { current -> current.copy(groupOf = current.groupOf - origin) }
    }

    /**
     * Re-points every member of [fromKey]'s group to [intoKey] (2026-12-10).
     *
     * Pairing another route of the same hub can leave two groups that must
     * collapse into one. Keeping a single key matters beyond bookkeeping: the
     * key doubles as [HubGraph.dataKey], so a stale split would hide drafts
     * and downloads behind a second local-data directory.
     */
    suspend fun mergeGroup(fromKey: String, intoKey: String) {
        if (fromKey.isBlank() || intoKey.isBlank() || fromKey == intoKey) return
        mutate { current ->
            val target = current.groupOf[intoKey] ?: intoKey
            if (target == fromKey) return@mutate current // never fold a key into itself
            current.copy(
                groupOf = current.groupOf.mapValues { (_, key) ->
                    if (key == fromKey) target else key
                } + (target to target),
            )
        }
    }

    suspend fun setAutoEnabled(enabled: Boolean) {
        mutate { current -> current.copy(autoEnabled = enabled) }
    }

    private suspend fun mutate(transform: (HubRouteState) -> HubRouteState) {
        mutex.withLock {
            val next = sanitize(transform(mutableState.value))
            if (next == mutableState.value) return
            mutableState.value = next
            storage.write(HapiJson.encodeToString(next))
        }
    }

    /**
     * Restores the invariant: every group key maps to itself and every origin
     * maps straight at the final key; no blanks.
     *
     * Chains are resolved *before* rebuilding. A naive pass that self-maps
     * each key as it goes can resurrect a stale self-map (`vps -> lan` seen
     * before `lan -> node` puts `lan -> lan` back) and split one hub in two.
     */
    private fun sanitize(state: HubRouteState): HubRouteState {
        val raw = state.groupOf
        fun resolve(start: String): String {
            var key = start
            var hops = 0
            while (hops++ < MAX_GROUP_HOPS) {
                val next = raw[key] ?: return key
                if (next == key) return key
                key = next
            }
            return key
        }
        val cleaned = buildMap {
            raw.forEach { (origin, key) ->
                val o = origin.trim()
                val k = key.trim()
                if (o.isNotEmpty() && k.isNotEmpty()) {
                    val target = resolve(k)
                    put(o, target)
                    put(target, target)
                }
            }
        }
        // A group key with no member besides itself is residue from signing
        // out (the last removal leaves `key -> key` behind). Keeping it would
        // make the next pairing adopt a dead origin as the group key — and
        // with it the local-data directory.
        val members = cleaned.values.groupingBy { it }.eachCount()
        val pruned = cleaned.filter { (origin, key) -> origin != key || (members[key] ?: 0) > 1 }
        return state.copy(groupOf = pruned)
    }

    private companion object {
        /** Deep-enough bound for route-group chains (they never legitimately exceed a handful). */
        const val MAX_GROUP_HOPS = 8
    }
}
