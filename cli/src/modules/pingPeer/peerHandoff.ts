/**
 * Peer handoff files (2026-12-01).
 *
 * A long handoff is written into the shared files root under a stable
 * `peer-handoffs/` directory. The peer message then carries only a short
 * summary and the absolute path, keeping the recipient's context small.
 */

import { mkdir, readFile, writeFile } from 'node:fs/promises'
import { randomUUID } from 'node:crypto'
import os from 'node:os'
import path from 'node:path'
import {
    PEER_HANDOFF_DIR_NAME,
    PEER_HANDOFF_MAX_BYTES,
    buildPeerHandoffMessage
} from '@hapi/protocol'

export type PeerHandoffInput = {
    filePath: string
    summary: string
}

export type PeerHandoffResult = {
    path: string
    message: string
    bytes: number
}

export function peerHandoffRoot(): string {
    const configured = process.env.HAPI_SHARED_FILES_DIR?.trim()
    return configured || path.join(os.homedir(), '.hapi', 'shared-files')
}

function safeSegment(value: string, fallback: string): string {
    const cleaned = value
        .trim()
        .replace(/[^a-zA-Z0-9._-]+/g, '-')
        .replace(/^-+|-+$/g, '')
        .slice(0, 40)
    return cleaned || fallback
}

function compactStamp(nowMs: number): string {
    return new Date(nowMs).toISOString().replace(/[-:T]/g, '').slice(0, 14)
}

/** Copy a handoff document into the shared root and build the short message. */
export async function preparePeerHandoff(
    input: PeerHandoffInput,
    fromSessionId: string,
    toSessionId: string,
    nowMs: number = Date.now()
): Promise<PeerHandoffResult> {
    const bytes = await readFile(input.filePath)
    if (bytes.byteLength > PEER_HANDOFF_MAX_BYTES) {
        throw new Error(`handoff file must be ${PEER_HANDOFF_MAX_BYTES} bytes or smaller`)
    }

    const root = peerHandoffRoot()
    const directory = path.join(root, PEER_HANDOFF_DIR_NAME)
    await mkdir(directory, { recursive: true })

    const extension = path.extname(input.filePath) || '.md'
    const stem = path.basename(input.filePath, path.extname(input.filePath))
    const name = [
        compactStamp(nowMs),
        safeSegment(fromSessionId.slice(0, 8), 'peer'),
        'to',
        safeSegment(toSessionId.slice(0, 8), 'peer'),
        safeSegment(stem, 'handoff'),
        randomUUID().slice(0, 6)
    ].join('-') + extension

    const outputPath = path.join(directory, name)
    await writeFile(outputPath, bytes)
    return {
        path: outputPath,
        message: buildPeerHandoffMessage({ path: outputPath, summary: input.summary }),
        bytes: bytes.byteLength
    }
}
