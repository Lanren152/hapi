package app.hapi.data.route

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RoutePolicyTest {

    @Test
    fun `classifies LAN, overlay and public origins`() {
        assertEquals(RouteClass.LAN, classifyHubOrigin("http://192.168.31.116:3006"))
        assertEquals(RouteClass.LAN, classifyHubOrigin("http://10.0.2.2:3006"))
        assertEquals(RouteClass.LAN, classifyHubOrigin("http://172.20.0.5:3006"))
        assertEquals(RouteClass.LAN, classifyHubOrigin("https://hub.local:8443"))
        assertEquals(RouteClass.OVERLAY, classifyHubOrigin("https://100.101.102.103:8443"))
        assertEquals(RouteClass.OVERLAY, classifyHubOrigin("https://node.tailc4d6cd.ts.net"))
        assertEquals(RouteClass.OVERLAY, classifyHubOrigin("https://[fd7a:115c:a1e0::1]"))
        assertEquals(RouteClass.PUBLIC, classifyHubOrigin("https://198.84.127.62.sslip.io:8443"))
        assertEquals(RouteClass.PUBLIC, classifyHubOrigin("https://hub.example.com"))
        assertEquals(RouteClass.PUBLIC, classifyHubOrigin("not a url"))
    }

    @Test
    fun `fastest direct route wins inside the tolerance band`() {
        val probes = listOf(
            RouteProbe("https://vps.example.com:8443", 200),
            RouteProbe("https://node.tailc4d6cd.ts.net", 300),
        )
        // 300ms overlay is within 200 + 150 → preferred over the public relay.
        assertEquals("https://node.tailc4d6cd.ts.net", pickBestRoute(probes)?.origin)
    }

    @Test
    fun `a clear public win is kept`() {
        val probes = listOf(
            RouteProbe("https://vps.example.com:8443", 200),
            RouteProbe("https://node.tailc4d6cd.ts.net", 900),
        )
        assertEquals("https://vps.example.com:8443", pickBestRoute(probes)?.origin)
    }

    @Test
    fun `unreachable routes never win`() {
        val probes = listOf(
            RouteProbe("http://192.168.31.116:3006", null),
            RouteProbe("https://node.tailc4d6cd.ts.net", 410),
        )
        assertEquals("https://node.tailc4d6cd.ts.net", pickBestRoute(probes)?.origin)
        assertNull(pickBestRoute(probes.map { it.copy(medianMs = null) }))
    }

    @Test
    fun `failover needs two consecutive failed rounds`() {
        val policy = RouteSwitchPolicy()
        val down = RouteProbe("http://192.168.31.116:3006", null)
        val up = RouteProbe("https://node.tailc4d6cd.ts.net", 400)
        assertEquals(RouteDecision.STAY, policy.onRound(down, up))
        assertEquals(RouteDecision.FAILOVER, policy.onRound(down, up))
    }

    @Test
    fun `speed switch needs a sustained clear win`() {
        val policy = RouteSwitchPolicy()
        val current = RouteProbe("https://node.tailc4d6cd.ts.net", 4000)
        val best = RouteProbe("https://vps.example.com:8443", 1000)
        assertEquals(RouteDecision.STAY, policy.onRound(current, best))
        assertEquals(RouteDecision.SPEED_SWITCH, policy.onRound(current, best))
    }

    @Test
    fun `a noisy round resets the winning streak`() {
        val policy = RouteSwitchPolicy()
        val current = RouteProbe("https://node.tailc4d6cd.ts.net", 4000)
        val best = RouteProbe("https://vps.example.com:8443", 1000)
        val meh = RouteProbe("https://vps.example.com:8443", 3600)
        assertEquals(RouteDecision.STAY, policy.onRound(current, best))
        assertEquals(RouteDecision.STAY, policy.onRound(current, meh))
        assertEquals(RouteDecision.STAY, policy.onRound(current, best))
        assertEquals(RouteDecision.SPEED_SWITCH, policy.onRound(current, best))
    }
}
