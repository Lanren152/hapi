package app.hapi.companion.di

import android.content.Context
import android.util.Log
import app.hapi.companion.R
import app.hapi.data.auth.CredentialStore
import app.hapi.data.auth.HubCredentials
import app.hapi.data.auth.HubRegistry
import app.hapi.data.route.DIRECT_TOLERANCE_MS
import app.hapi.data.route.HubRouteStore
import app.hapi.data.route.RouteClass
import app.hapi.data.route.RouteDecision
import app.hapi.data.route.RouteProbe
import app.hapi.data.route.RouteSwitchPolicy
import app.hapi.data.route.classifyHubOrigin
import app.hapi.data.route.pickBestRoute
import app.hapi.data.sse.AndroidNetworkMonitor
import app.hapi.protocol.wire.AuthRequest
import app.hapi.protocol.wire.HapiJson
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Automatic route selection (2026-12-10, 曹大人).
 *
 * The same hub is reachable through several origins (LAN, Tailscale, a VPS
 * reverse proxy). Every round this selector
 *
 * 1. verifies which roster entries are routes of the **same hub** — a
 *    candidate joins the active hub's group only when `POST /api/auth`
 *    accepts the active hub's access token (same token ⇒ same hub; a 401
 *    never joins anything),
 * 2. probes `GET /health` on every route of the group (1.5 s per attempt,
 *    median of up to three attempts on pooled connections — steady-state RTT
 *    is what the reader feels),
 * 3. applies [pickBestRoute] + [RouteSwitchPolicy] and swaps the active hub
 *    when the current route fails twice or a challenger wins clearly twice.
 *
 * Speed switches are suppressed while a chat is generating or sending, or
 * while a download/upload is in flight (a route switch rebuilds the hub graph
 * and closes the old client). Having a chat **open** does not block: a reader
 * who lives in the chat would otherwise never benefit. Failover always runs.
 * A manual hub pick turns [HubRouteStore.autoEnabled] off until re-enabled.
 *
 * Probe cadence: every 60 s in foreground, plus app foreground, network
 * change, and roster changes (debounced).
 */
/**
 * Self-check snapshot for Settings › 线路状态 (2026-12-10).
 *
 * One row per route of the active hub plus the last round/decision, so the
 * user can screenshot the page instead of reproducing a network scenario.
 */
data class RouteHealthEntry(
    val origin: String,
    val medianMs: Long?,
    val reachable: Boolean,
    val isActive: Boolean,
    val routeClass: RouteClass,
)

data class RouteHealth(
    val autoEnabled: Boolean = true,
    val activeOrigin: String? = null,
    val probing: Boolean = false,
    val entries: List<RouteHealthEntry> = emptyList(),
    val lastRoundAtMs: Long? = null,
    val lastDecision: RouteDecision? = null,
    val lastSwitchAtMs: Long? = null,
    val lastSwitchFrom: String? = null,
    val lastSwitchTo: String? = null,
    val lastSwitchReason: RouteDecision? = null,
)

class RouteSelector(
    private val context: Context,
    private val scope: CoroutineScope,
    private val registry: HubRegistry,
    private val credentials: CredentialStore,
    private val routes: HubRouteStore,
    /** 有会话正在生成/发送；只打开聊天页不算（2026-12-10 改）。 */
    private val openChatBusy: StateFlow<Boolean>,
    /** 下载/上传中的数量；不为 0 时速度切换让路。 */
    private val transfers: StateFlow<Int>,
    private val announce: (String) -> Unit,
) {

    private val probeClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .callTimeout(PROBE_TIMEOUT_MS * 2, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    /** Token check budget: auth is heavier than health, so it gets more room. */
    private val verifyClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(VERIFY_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(VERIFY_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .callTimeout(VERIFY_TIMEOUT_MS * 2, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private val triggers = Channel<Unit>(Channel.CONFLATED)
    private val evaluationMutex = Mutex()
    private val policy = RouteSwitchPolicy()

    /** Origins already token-verified during this process (avoid re-POSTing). */
    private val verified = mutableSetOf<String>()

    private val mutableHealth = MutableStateFlow(RouteHealth())

    /** 自检页快照（设置 › 通用 › 线路状态）：每轮探测后更新。 */
    val health: StateFlow<RouteHealth> = mutableHealth.asStateFlow()

    @Volatile private var foreground = true

    /** Kept for the process lifetime; network callbacks feed [triggers]. */
    private var networkMonitor: AndroidNetworkMonitor? = null

    fun start() {
        networkMonitor = AndroidNetworkMonitor(context) { trigger() }
        Log.i(TAG, "selector started")
        scope.launch {
            registry.state.collect { trigger() }
        }
        scope.launch {
            // Debounced evaluator: bursts of triggers (roster writes, our own
            // switch) collapse into one round.
            for (ignored in triggers) {
                delay(DEBOUNCE_MS)
                // Drain anything queued during the debounce.
                while (triggers.tryReceive().isSuccess) Unit
                evaluate()
            }
        }
        scope.launch {
            while (true) {
                delay(PERIODIC_MS)
                if (foreground) trigger()
            }
        }
    }

    fun close() {
        networkMonitor?.close()
        networkMonitor = null
        triggers.close()
    }

    fun setForeground(value: Boolean) {
        val was = foreground
        foreground = value
        if (value && !was) trigger()
    }

    /** Asks for a round now (auto re-enabled, manual picks, tests). */
    fun requestEvaluation() = trigger()

    private fun trigger() {
        triggers.trySend(Unit)
    }

    private suspend fun evaluate() {
        evaluationMutex.withLock {
            val roster = registry.state.value
            val active = roster.activeHubUrl ?: return
            if (!routes.state.value.autoEnabled) {
                mutableHealth.update { it.copy(autoEnabled = false, activeOrigin = active, probing = false) }
                return
            }
            val activeCredentials = credentials.get(active) ?: run {
                Log.i(TAG, "no credential for active ${hostOf(active)}; skipping")
                return
            }
            Log.d(
                TAG,
                "round: active=$active hubs=${roster.hubs.size} " +
                    "key=${routes.groupKeyOf(active)}",
            )
            mutableHealth.update { it.copy(autoEnabled = true, activeOrigin = active, probing = true) }

            discoverSameHubRoutes(roster.hubs, active, activeCredentials.accessToken)

            val groupKey = routes.groupKeyOf(active) ?: active
            val candidates = roster.hubs
                .filter { it == active || routes.groupKeyOf(it) == groupKey }
                .take(MAX_ROUTES)
            if (candidates.size < 2) {
                policy.reset()
                publishRound(active, listOf(RouteProbe(active, null)), decision = null)
                return
            }

            val probes = withContext(Dispatchers.IO) {
                candidates.map { origin -> async { probe(origin) } }.awaitAll()
            }
            val current = probes.firstOrNull { it.origin == active }
                ?: RouteProbe(active, null)
            val best = pickBestRoute(probes, DIRECT_TOLERANCE_MS)
            val decision = policy.onRound(current, best)
            publishRound(active, probes, decision)
            Log.d(
                TAG,
                "probes " + probes.joinToString(", ") {
                    "${it.origin.substringAfter("://")}=${it.medianMs ?: "-"}ms"
                } +
                    " best=" + best?.origin?.substringAfter("://") +
                    " active=" + active.substringAfter("://") +
                    " decision=" + decision.name,
            )
            if (!current.reachable && best != null) {
                // Cold start on a dead route must not stare at a spinner for
                // a whole minute: re-probe soon so the second failed round
                // (and the failover) arrive within seconds.
                scope.launch {
                    delay(RAPID_RETRY_MS)
                    trigger()
                }
            }
            if (decision == RouteDecision.STAY || best == null) return

            if (decision == RouteDecision.SPEED_SWITCH && !canSwitchForSpeed()) {
                Log.i(
                    TAG,
                    "speed switch deferred: foreground=$foreground " +
                        "chatBusy=${openChatBusy.value} transfers=${transfers.value}",
                )
                return // keep the streak; a later idle round will act
            }
            if (best.origin == active) return

            Log.i(TAG, "route ${decision.name}: $active -> ${best.origin} (${best.medianMs}ms)")
            if (!registry.setActiveHub(best.origin)) return
            policy.reset()
            mutableHealth.update {
                it.copy(
                    activeOrigin = best.origin,
                    lastSwitchAtMs = System.currentTimeMillis(),
                    lastSwitchFrom = active,
                    lastSwitchTo = best.origin,
                    lastSwitchReason = decision,
                )
            }
            announce(
                context.getString(
                    R.string.route_switched_announcement,
                    hostOf(best.origin),
                    best.medianMs ?: 0L,
                ),
            )
        }
    }

    private fun publishRound(active: String, probes: List<RouteProbe>, decision: RouteDecision?) {
        val now = System.currentTimeMillis()
        mutableHealth.update { current ->
            current.copy(
                autoEnabled = routes.state.value.autoEnabled,
                activeOrigin = active,
                probing = false,
                entries = probes
                    .map { probe ->
                        RouteHealthEntry(
                            origin = probe.origin,
                            medianMs = probe.medianMs,
                            reachable = probe.reachable,
                            isActive = probe.origin == active,
                            routeClass = classifyHubOrigin(probe.origin),
                        )
                    }
                    .sortedWith(compareBy({ !it.isActive }, { it.medianMs ?: Long.MAX_VALUE })),
                lastRoundAtMs = now,
                lastDecision = decision,
            )
        }
    }

    /**
     * 速度切换在「有会话生成/发送」「有下载/上传」时让路：换线路会重建
     * HubGraph 并关掉旧的传输。只打开聊天页不算忙（2026-12-10 改）。
     */
    private fun canSwitchForSpeed(): Boolean =
        foreground && !openChatBusy.value && transfers.value == 0

    /**
     * Adds roster origins that accept the active hub's access token to the
     * same route group, and seeds their credential so the graph can build.
     *
     * The group key is also the local-data key, so it is chosen once and kept:
     * an existing member's key wins over the freshly paired active origin,
     * otherwise pairing a second route would move drafts to a new directory.
     * Two pre-existing groups (both routes paired earlier, before they ever
     * met) collapse into the active group's key.
     */
    private suspend fun discoverSameHubRoutes(
        roster: List<String>,
        active: String,
        accessToken: String,
    ) = withContext(Dispatchers.IO) {
        // Forget origins that left the roster (sign-out): re-pairing the same
        // URL later must verify and join again instead of trusting a stale
        // "already verified" mark.
        verified.retainAll(roster.toSet())
        var activeKey = routes.groupKeyOf(active)
        if (activeKey == null) {
            // A just-paired active route starts out ungrouped while its peers
            // already carry the hub's group key. Adopt it right away — only
            // from a peer holding the SAME access token, so a route of another
            // hub can never lend its key. (The `verified` shortcut below would
            // otherwise leave this origin out of the group and out of its
            // local-data directory.)
            val peerKey = roster.firstNotNullOfOrNull { origin ->
                when {
                    origin == active -> null
                    credentials.get(origin)?.accessToken != accessToken -> null
                    else -> routes.groupKeyOf(origin)
                }
            }
            if (peerKey != null) {
                routes.registerRoute(active, peerKey)
                activeKey = peerKey
                Log.i(TAG, "adopted route group $peerKey: $active")
            }
        }
        val accepted = mutableListOf<String>()
        for (origin in roster) {
            if (origin == active) continue
            val known = routes.groupKeyOf(origin)
            if (activeKey != null && known == activeKey) {
                verified += origin
                continue
            }
            if (origin in verified) continue
            // Never send the active token to an origin that was deliberately
            // paired with a different one — that is another hub, not a route.
            val existing = credentials.get(origin)
            if (existing != null && existing.accessToken != accessToken) {
                verified += origin
                Log.d(TAG, "skip ${hostOf(origin)}: paired with a different token")
                continue
            }
            // Definitive rejection (401/403) means "another hub": mark it seen
            // so we never resend our token there. Network errors stay unseen
            // and are retried next round.
            val code = verifySameHub(origin, accessToken)
            if (code == null) {
                Log.d(TAG, "skip ${hostOf(origin)}: auth probe failed")
                continue
            }
            verified += origin
            if (code != 200) {
                Log.i(TAG, "not a route of this hub: ${hostOf(origin)} answered $code")
                continue
            }
            accepted += origin
        }
        if (accepted.isEmpty()) return@withContext
        // Prefer the active hub's existing key, then any peer's key. When the
        // hub was a lone origin until now nobody has a key yet, and the group
        // must adopt the OLDEST roster origin: local data (drafts, downloads)
        // was written under that origin, while the just-paired route has an
        // empty directory. Roster order is pairing order.
        val target = activeKey
            ?: accepted.firstNotNullOfOrNull { routes.groupKeyOf(it) }
            ?: roster.firstOrNull()
            ?: active
        routes.registerRoute(active, target)
        for (origin in accepted) {
            val known = routes.groupKeyOf(origin)
            if (known != null && known != target) routes.mergeGroup(known, target)
            routes.registerRoute(origin, target)
            if (credentials.get(origin) == null) {
                credentials.set(HubCredentials(hubUrl = origin, accessToken = accessToken))
            }
            Log.i(TAG, "joined route group $target: $origin")
        }
    }

    /** HTTP status from `POST /api/auth`; null when the call never got one. */
    private fun verifySameHub(origin: String, accessToken: String): Int? {
        val url = runCatching {
            origin.toHttpUrl().newBuilder().addPathSegment("api").addPathSegment("auth").build()
        }.getOrNull() ?: return 0
        val body = HapiJson.encodeToString(AuthRequest(accessToken))
            .toRequestBody(JSON_MEDIA_TYPE)
        return try {
            // Auth does server work (session/JWT), so it gets a longer budget
            // than a health probe: a 1.5s read timeout fails wrongly on slow
            // links (a delayed proxy route took >1.5s and never joined).
            verifyClient.newCall(Request.Builder().url(url).post(body).build()).execute().use {
                it.code
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun probe(origin: String): RouteProbe {
        val base = runCatching { origin.toHttpUrl() }.getOrNull()
            ?: return RouteProbe(origin, null)
        val healthUrl = base.newBuilder().addPathSegment("health").build()
        // Keep-alive reuse is intentional: steady-state REST calls (and SSE
        // reconnects) reuse the pooled connection, so request RTT — not a
        // fresh TLS handshake — is what the reader actually feels.
        val samples = ArrayList<Long>(PROBE_ATTEMPTS)
        var failures = 0
        for (attempt in 0 until PROBE_ATTEMPTS) {
            val started = System.nanoTime()
            val ok = try {
                probeClient.newCall(Request.Builder().url(healthUrl).get().build()).execute().use {
                    it.code == 200
                }
            } catch (_: IOException) {
                false
            } catch (_: Exception) {
                false
            }
            if (ok) {
                samples += (System.nanoTime() - started) / 1_000_000
            } else {
                failures += 1
                // A dead route costs at most two timeouts per round.
                if (samples.isEmpty() && failures >= 2) break
            }
        }
        if (samples.isEmpty()) return RouteProbe(origin, null)
        samples.sort()
        return RouteProbe(origin, samples[samples.size / 2])
    }

    private fun hostOf(origin: String): String =
        runCatching { URI(origin).host }.getOrNull() ?: origin

    private companion object {
        const val TAG = "RouteSelector"
        const val PROBE_TIMEOUT_MS = 1_500L
        const val VERIFY_TIMEOUT_MS = 5_000L
        const val PROBE_ATTEMPTS = 3
        const val MAX_ROUTES = 4
        const val DEBOUNCE_MS = 800L
        const val PERIODIC_MS = 60_000L
        const val RAPID_RETRY_MS = 5_000L
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}
