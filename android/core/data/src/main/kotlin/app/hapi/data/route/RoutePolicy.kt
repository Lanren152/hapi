package app.hapi.data.route

import java.net.URI

/**
 * Route selection policy (2026-12-10).
 *
 * Multiple origins can address the same hub. Their reachability is measured
 * with `GET /health`; the winner is the **fastest measured route**, with one
 * preference: a direct-network route (LAN / encrypted overlay) wins when it is
 * within [DIRECT_TOLERANCE_MS] of a faster public route. Tailscale direct vs
 * DERP cannot be told apart from the URL, so latency is the only real signal.
 */
enum class RouteClass {
    /** RFC 1918, link-local, `.local` / `.internal` names. */
    LAN,

    /** Tailscale CGNAT `100.64.0.0/10`, `.ts.net` names, ULA IPv6. */
    OVERLAY,

    /** Everything else (VPS, funnel, public domains). */
    PUBLIC,
}

/** Tolerance in which a direct-network route outranks a faster public one. */
const val DIRECT_TOLERANCE_MS: Long = 150

fun classifyHubOrigin(origin: String): RouteClass {
    val host = runCatching { URI(origin).host }.getOrNull()?.lowercase()?.trim('[', ']')
        ?: return RouteClass.PUBLIC
    if (host.isEmpty()) return RouteClass.PUBLIC
    if (host.endsWith(".ts.net")) return RouteClass.OVERLAY
    if (host.endsWith(".local") || host.endsWith(".internal")) return RouteClass.LAN
    if (host.contains(':')) {
        // IPv6: ULA (fc00::/7) and link-local (fe80::/10) only exist on local
        // or overlay networks; everything else is treated as public.
        return if (host.startsWith("fc") || host.startsWith("fd") || host.startsWith("fe8")
            || host.startsWith("fe9") || host.startsWith("fea") || host.startsWith("feb")
        ) RouteClass.OVERLAY else RouteClass.PUBLIC
    }
    val octets = host.split('.')
    if (octets.size != 4) return RouteClass.PUBLIC
    val parts = IntArray(4)
    for (index in 0..3) {
        val value = octets[index].toIntOrNull() ?: return RouteClass.PUBLIC
        if (value !in 0..255) return RouteClass.PUBLIC
        parts[index] = value
    }
    return when {
        parts[0] == 127 || parts[0] == 10 -> RouteClass.LAN
        parts[0] == 192 && parts[1] == 168 -> RouteClass.LAN
        parts[0] == 172 && parts[1] in 16..31 -> RouteClass.LAN
        parts[0] == 169 && parts[1] == 254 -> RouteClass.LAN
        parts[0] == 100 && parts[1] in 64..127 -> RouteClass.OVERLAY
        else -> RouteClass.PUBLIC
    }
}

/** One probe round for one origin; `medianMs == null` means unreachable. */
data class RouteProbe(
    val origin: String,
    val medianMs: Long?,
) {
    val reachable: Boolean get() = medianMs != null
}

/**
 * Picks the route to use this round: fastest reachable origin, except that a
 * direct-network route within [toleranceMs] of the fastest public one wins
 * (public relays are a last resort even when their raw RTT is slightly lower).
 */
fun pickBestRoute(probes: List<RouteProbe>, toleranceMs: Long = DIRECT_TOLERANCE_MS): RouteProbe? {
    val reachable = probes.filter { it.reachable }.sortedBy { it.medianMs }
    val fastest = reachable.firstOrNull() ?: return null
    if (classifyHubOrigin(fastest.origin) != RouteClass.PUBLIC) return fastest
    val limit = fastest.medianMs!! + toleranceMs
    return reachable.firstOrNull { probe ->
        classifyHubOrigin(probe.origin) != RouteClass.PUBLIC && probe.medianMs!! <= limit
    } ?: fastest
}

enum class RouteDecision {
    STAY,

    /** The current route is unreachable; take the best reachable one. */
    FAILOVER,

    /** Another route is clearly faster; switch after sustained evidence. */
    SPEED_SWITCH,
}

/**
 * Anti-flap hysteresis for [pickBestRoute] results.
 *
 * - An unreachable incumbent is replaced after [requiredFailures] consecutive
 *   failed rounds (one bad round may be a probe hiccup).
 * - A reachable incumbent is only replaced when the challenger is faster by
 *   more than [minSavingMs] **and** by more than 1/[speedRatio] (i.e. below
 *   `current × speedRatio`), sustained for [requiredWins] consecutive rounds.
 */
class RouteSwitchPolicy(
    private val speedRatio: Double = 0.7,
    private val minSavingMs: Long = 150,
    private val requiredWins: Int = 2,
    private val requiredFailures: Int = 2,
) {
    private var winStreak = 0
    private var failStreak = 0

    fun onRound(current: RouteProbe, best: RouteProbe?): RouteDecision {
        if (best == null || best.medianMs == null || best.origin == current.origin) {
            winStreak = 0
            failStreak = 0
            return RouteDecision.STAY
        }
        val currentMs = current.medianMs
        if (currentMs == null) {
            winStreak = 0
            failStreak += 1
            return if (failStreak >= requiredFailures) RouteDecision.FAILOVER else RouteDecision.STAY
        }
        failStreak = 0
        val saving = currentMs - best.medianMs
        val clearlyBetter = saving > minSavingMs && best.medianMs < currentMs * speedRatio
        winStreak = if (clearlyBetter) winStreak + 1 else 0
        return if (winStreak >= requiredWins) RouteDecision.SPEED_SWITCH else RouteDecision.STAY
    }

    fun reset() {
        winStreak = 0
        failStreak = 0
    }
}
