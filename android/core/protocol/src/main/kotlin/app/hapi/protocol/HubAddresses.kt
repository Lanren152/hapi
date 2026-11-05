package app.hapi.protocol

import java.net.URI
import java.net.URISyntaxException

/**
 * Hub address rules shared by pairing deep links (`pairing.BindLink`) and hub
 * credential normalization (`data.auth.HubUrls`).
 *
 * Upstream requires HTTPS unconditionally. That is the right default for hubs
 * reachable from the public internet, but self-hosted hubs usually live on a
 * LAN address or behind an encrypted overlay (Tailscale/WireGuard) where no
 * certificate authority will issue a certificate for a private hostname.
 *
 * This build narrows the requirement instead of removing it: **HTTP is
 * accepted only for hosts that cannot be routed from the open internet**, so
 * pointing the companion at a public plaintext URL is still refused.
 *
 * Kept in `:core:protocol` (pure JVM, no Android deps) so `:core:data` can
 * reuse it without creating a reverse module dependency.
 */
object HubAddresses {

    /**
     * True when traffic to [host] cannot leave the local network or the
     * encrypted overlay: loopback, RFC 1918 ranges, the Tailscale/Shared
     * CGNAT block `100.64.0.0/10`, link-local, and `.ts.net` / `.local` /
     * `.internal` names.
     */
    fun allowsPlaintext(host: String): Boolean {
        val cleaned = host.trim().trim('[', ']').lowercase()
        if (cleaned.isBlank()) return false

        // Names resolved only inside overlay / local networks.
        if (cleaned == "localhost" || cleaned == "::1") return true
        if (cleaned.endsWith(".ts.net") ||
            cleaned.endsWith(".local") ||
            cleaned.endsWith(".internal")
        ) {
            return true
        }

        val octets = cleaned.split('.')
        if (octets.size != 4) return false
        val parts = IntArray(4)
        for (i in 0..3) {
            val value = octets[i].toIntOrNull() ?: return false
            if (value !in 0..255) return false
            parts[i] = value
        }

        if (parts[0] == 127) return true                        // loopback
        if (parts[0] == 10) return true                         // RFC 1918 /8
        if (parts[0] == 192 && parts[1] == 168) return true     // RFC 1918 /16
        if (parts[0] == 172 && parts[1] in 16..31) return true  // RFC 1918 /12
        if (parts[0] == 100 && parts[1] in 64..127) return true // Tailscale CGNAT 100.64/10
        if (parts[0] == 169 && parts[1] == 254) return true     // link-local

        return false
    }

    /**
     * Whether [value] is a usable absolute hub URL: HTTPS always qualifies;
     * HTTP qualifies only when its host passes [allowsPlaintext].
     */
    fun isValidHubUrl(value: String): Boolean {
        val uri = try {
            URI(value.trim())
        } catch (_: URISyntaxException) {
            return false
        }
        val scheme = uri.scheme?.lowercase() ?: return false
        val host = uri.host?.takeIf { it.isNotBlank() }
            ?: uri.authority?.takeIf { it.isNotBlank() }
            ?: return false
        return when (scheme) {
            "https" -> true
            "http" -> allowsPlaintext(host)
            else -> false
        }
    }
}
