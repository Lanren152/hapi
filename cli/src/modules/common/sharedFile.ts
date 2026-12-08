import axios from 'axios'
import { execFileSync } from 'node:child_process'
import { configuration } from '@/configuration'
import { getAuthToken } from '@/api/auth'
import { buildHubRequestHeaders } from '@/api/hubExtraHeaders'

export type StagedSharedFile = {
    /** Relative path on the hub; the caller composes the reachable origin. */
    urlPath: string
    name: string
    size: number
    expiresAt: number
}

/**
 * Ask the hub to stage a machine-local file for phone download. The hub links
 * or copies it into its shared directory and returns a 7-day capability URL.
 */
export async function stageSharedFileOnHub(path: string, fileName?: string): Promise<StagedSharedFile> {
    const response = await axios.post(
        `${configuration.apiUrl}/cli/shared-files`,
        { path, ...(fileName ? { fileName } : {}) },
        {
            headers: buildHubRequestHeaders({
                Authorization: `Bearer ${getAuthToken()}`,
                'Content-Type': 'application/json'
            }),
            timeout: 30_000
        }
    )
    const data = response.data as Partial<StagedSharedFile> & { success?: boolean; error?: string }
    if (!data || data.success !== true || typeof data.urlPath !== 'string' || typeof data.name !== 'string' || typeof data.size !== 'number') {
        throw new Error(data?.error ?? 'Hub did not stage the file')
    }
    return {
        urlPath: data.urlPath,
        name: data.name,
        size: data.size,
        expiresAt: typeof data.expiresAt === 'number' ? data.expiresAt : 0
    }
}

let cachedTailscaleIp: string | null | undefined
let cachedFunnelHost: string | null | undefined

const TAILSCALE_BINARIES = ['tailscale', 'C:/Program Files/Tailscale/tailscale.exe']

function runTailscale(args: string[]): string | null {
    for (const bin of TAILSCALE_BINARIES) {
        try {
            return execFileSync(bin, args, { encoding: 'utf8', timeout: 3000 })
        } catch {
            // Try the next candidate; a missing Tailscale is not an error.
        }
    }
    return null
}

/**
 * Tailscale Funnel gives the hub a public https name. A phone that has another
 * VPN active cannot reach the 100.x CGNAT address at all, so prefer Funnel.
 */
function tailscaleFunnelHost(): string | null {
    if (cachedFunnelHost !== undefined) return cachedFunnelHost
    const out = runTailscale(['funnel', 'status', '--json'])
    if (out) {
        try {
            const config = JSON.parse(out) as { AllowFunnel?: Record<string, boolean> }
            const host = Object.keys(config.AllowFunnel ?? {}).find((key) => config.AllowFunnel?.[key])
            if (host) {
                cachedFunnelHost = host.replace(/:443$/, '')
                return cachedFunnelHost
            }
        } catch {
            // Fall through to the direct address.
        }
    }
    cachedFunnelHost = null
    return null
}

function tailscaleIpv4(): string | null {
    if (cachedTailscaleIp !== undefined) return cachedTailscaleIp
    const out = runTailscale(['ip', '-4'])
    const ip = out
        ?.split(/\r?\n/)
        .map((line) => line.trim())
        .find((line) => /^100\.\d{1,3}\.\d{1,3}\.\d{1,3}$/.test(line))
    cachedTailscaleIp = ip ?? null
    return cachedTailscaleIp
}

function isLoopbackHost(hostname: string): boolean {
    return hostname === 'localhost' || hostname === '127.0.0.1' || hostname === '::1' || hostname === '[::1]'
}

/**
 * Pick the origin phones should use for shared-file downloads.
 *
 * This is deliberately independent of the Hub public URL used for the HAPI
 * connection: the connection can stay on a stable public entry while large
 * downloads use Tailscale Funnel, which is usually much faster. An explicit
 * HAPI_SHARED_FILE_ORIGIN override wins, then Funnel, then the Hub origin.
 */
export function resolveSharedFileOrigin(
    apiUrl: string,
    explicitOrigin?: string | null,
    funnelHost?: string | null,
    tailscaleIp?: string | null
): string {
    const explicit = explicitOrigin?.trim()
    if (explicit) return explicit.replace(/\/+$/, '')
    if (funnelHost) return `https://${funnelHost.replace(/\/+$/, '')}`
    const api = new URL(apiUrl)
    if (!isLoopbackHost(api.hostname)) return api.origin
    if (tailscaleIp) return `http://${tailscaleIp}:${api.port || '3006'}`
    return api.origin
}

export function sharedFileOrigin(): string {
    return resolveSharedFileOrigin(
        configuration.apiUrl,
        process.env.HAPI_SHARED_FILE_ORIGIN,
        tailscaleFunnelHost(),
        tailscaleIpv4()
    )
}
