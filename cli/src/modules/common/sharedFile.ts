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

function tailscaleIpv4(): string | null {
    if (cachedTailscaleIp !== undefined) return cachedTailscaleIp
    const candidates = ['tailscale', 'C:/Program Files/Tailscale/tailscale.exe']
    for (const bin of candidates) {
        try {
            const out = execFileSync(bin, ['ip', '-4'], { encoding: 'utf8', timeout: 3000 })
            const ip = out.split(/\r?\n/).map((line) => line.trim()).find((line) => /^100\.\d{1,3}\.\d{1,3}\.\d{1,3}$/.test(line))
            if (ip) {
                cachedTailscaleIp = ip
                return ip
            }
        } catch {
            // Try the next candidate; a missing Tailscale is not an error.
        }
    }
    cachedTailscaleIp = null
    return null
}

function isLoopbackHost(hostname: string): boolean {
    return hostname === 'localhost' || hostname === '127.0.0.1' || hostname === '::1' || hostname === '[::1]'
}

/**
 * The browser/phone must reach the hub over LAN/Tailscale, so `localhost` from
 * configuration.apiUrl is useless in a download link. Prefer the machine's
 * Tailscale address and fall back to the configured origin for remote hubs.
 */
export function sharedFileOrigin(): string {
    const api = new URL(configuration.apiUrl)
    if (!isLoopbackHost(api.hostname)) return api.origin
    const ip = tailscaleIpv4()
    if (ip) return `http://${ip}:${api.port || '3006'}`
    return api.origin
}
