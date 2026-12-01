/**
 * Peer handoff documents (2026-12-01).
 *
 * A peer message is injected into the recipient's context. Long reference
 * material belongs in a small Markdown file so the message stays a summary
 * plus a path. This module owns the shared thresholds and the message shape;
 * the CLI owns the filesystem write.
 */

export const PEER_HANDOFF_INLINE_LIMIT = 800
export const PEER_HANDOFF_SUMMARY_LIMIT = 300
export const PEER_HANDOFF_DIR_NAME = 'peer-handoffs'
export const PEER_HANDOFF_MAX_BYTES = 256 * 1024

export type PeerHandoffMessageOptions = {
    path: string
    summary: string
}

/** Canonical short message that points the recipient at a handoff file. */
export function buildPeerHandoffMessage(options: PeerHandoffMessageOptions): string {
    const summary = options.summary.trim()
    return [
        `交接文档：${options.path}`,
        `摘要：${summary}`,
        '先看摘要，需要细节再读全文。'
    ].join('\n')
}

/** True when a message is long enough that a handoff file is preferred. */
export function shouldUsePeerHandoff(message: string): boolean {
    return message.trim().length > PEER_HANDOFF_INLINE_LIMIT
}
