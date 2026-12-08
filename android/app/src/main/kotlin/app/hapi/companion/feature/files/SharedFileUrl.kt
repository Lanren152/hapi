package app.hapi.companion.feature.files

import app.hapi.protocol.HubAddresses
import java.net.URI

/**
 * Hub file cards are generated with the shared-file origin chosen by the CLI
 * (Funnel by default). When the phone is paired to a LAN / Tailscale hub, the
 * same `/api/shared-files/...` capability URL can be served by that hub, which
 * avoids sending a LAN download out through the public Funnel.
 *
 * Rewrite only for private / overlay hubs. A public hub (VPS) keeps the
 * original Funnel URL, which is usually faster than that public origin.
 */
internal fun sharedFileDownloadUrl(url: String, hubUrl: String?): String {
    val hub = hubUrl?.trim()?.trimEnd('/') ?: return url
    if (hub.isEmpty()) return url

    val file = runCatching { URI(url) }.getOrNull() ?: return url
    val path = file.rawPath ?: return url
    if (!path.startsWith("/api/shared-files/")) return url

    val hubUri = runCatching { URI(hub) }.getOrNull() ?: return url
    val host = hubUri.host ?: return url
    if (!HubAddresses.allowsPlaintext(host)) return url

    val sameOrigin = file.scheme.equals(hubUri.scheme, ignoreCase = true) &&
        file.rawAuthority.equals(hubUri.rawAuthority, ignoreCase = true)
    if (sameOrigin) return url

    return buildString {
        append(hub)
        append(path)
        file.rawQuery?.let { append('?').append(it) }
        file.rawFragment?.let { append('#').append(it) }
    }
}
