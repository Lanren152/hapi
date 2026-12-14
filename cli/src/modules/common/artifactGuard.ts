import { open } from 'node:fs/promises'
import { basename } from 'node:path'

/**
 * The schema rejects obvious binary extensions, but a PNG renamed `.txt`
 * would still be rendered as a text report. Read the first bytes and fail
 * closed before the card is emitted. Text reports are UTF-8/Markdown/HTML;
 * UTF-16 files contain NUL bytes and are rejected on purpose because the
 * viewer decodes UTF-8.
 */
const SNIFF_BYTES = 8 * 1024

export type ArtifactContentCheck =
    | { ok: true }
    | { ok: false; fileName: string; reason: string }

export async function checkArtifactContent(path: string): Promise<ArtifactContentCheck> {
    const handle = await open(path, 'r')
    try {
        const info = await handle.stat()
        if (!info.isFile()) {
            return { ok: false, fileName: basename(path), reason: 'not a regular file' }
        }
        const length = Math.min(SNIFF_BYTES, Math.max(0, info.size))
        const buffer = Buffer.alloc(length)
        const { bytesRead } = await handle.read(buffer, 0, length, 0)
        const reason = detectBinary(buffer.subarray(0, bytesRead))
        return reason
            ? { ok: false, fileName: basename(path), reason }
            : { ok: true }
    } finally {
        await handle.close()
    }
}

function detectBinary(head: Buffer): string | null {
    if (startsWith(head, [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a])) return 'a PNG image'
    if (startsWith(head, [0xff, 0xd8, 0xff])) return 'a JPEG image'
    if (ascii(head, 0, 'GIF87a') || ascii(head, 0, 'GIF89a')) return 'a GIF image'
    if (ascii(head, 0, 'RIFF') && ascii(head, 8, 'WEBP')) return 'a WebP image'
    if (ascii(head, 0, 'RIFF') && ascii(head, 8, 'WAVE')) return 'a WAV audio file'
    if (ascii(head, 0, '%PDF-')) return 'a PDF document'
    if (isZip(head)) return 'a ZIP/APK/Office archive'
    if (ascii(head, 4, 'ftyp')) return 'a media file'
    if (startsWith(head, [0x1a, 0x45, 0xdf, 0xa3])) return 'a WebM/MKV video'
    if (ascii(head, 0, 'OggS')) return 'an OGG media file'
    if (ascii(head, 0, 'fLaC')) return 'a FLAC audio file'
    if (ascii(head, 0, 'ID3')) return 'an MP3 audio file'
    if (head.length >= 2 && head[0] === 0xff && [0xfb, 0xf3, 0xf2].includes(head[1]!)) return 'an MP3 audio file'
    if (startsWith(head, [0x7f, 0x45, 0x4c, 0x46])) return 'a binary executable'
    if (startsWith(head, [0x4d, 0x5a])) return 'a Windows executable'
    if (isMachO(head)) return 'a binary executable'
    if (head.includes(0)) return 'binary data'
    return null
}

function startsWith(buffer: Buffer, signature: readonly number[]): boolean {
    if (buffer.length < signature.length) return false
    return signature.every((byte, index) => buffer[index] === byte)
}

function ascii(buffer: Buffer, offset: number, text: string): boolean {
    if (buffer.length < offset + text.length) return false
    for (let index = 0; index < text.length; index += 1) {
        if (buffer[offset + index] !== text.charCodeAt(index)) return false
    }
    return true
}

function isZip(buffer: Buffer): boolean {
    if (buffer.length < 4 || buffer[0] !== 0x50 || buffer[1] !== 0x4b) return false
    return (
        (buffer[2] === 0x03 && buffer[3] === 0x04) ||
        (buffer[2] === 0x05 && buffer[3] === 0x06) ||
        (buffer[2] === 0x07 && buffer[3] === 0x08)
    )
}

function isMachO(buffer: Buffer): boolean {
    if (buffer.length < 4) return false
    const magic = buffer.readUInt32BE(0)
    return magic === 0xfeedface || magic === 0xfeedfacf || magic === 0xcefaedfe || magic === 0xcffaedfe
}
