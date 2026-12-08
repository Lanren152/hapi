/**
 * Strip model-private markup that leaks into assistant text (2026-12-09).
 *
 * Proxy-routed DeepSeek models emit their tool syntax as text —
 * `< | DSML | invoke>`, `</ | DSML | parameter>`, `</ | DSML | calls>`.
 * Those lines are not content: they reach the bubble, the copy text and the
 * search index. Mirrors android/core/protocol/.../ModelNoise.kt.
 */
const DSML_TAG = /[<＜]\s*\/?\s*[|｜]\s*DSML\s*[|｜][^>＞\n]*[>＞]/gi

export function stripModelNoise(text: string): string {
    if (!/DSML/i.test(text)) return text
    const kept: string[] = []
    for (const line of text.split('\n')) {
        const trimmed = line.trimEnd()
        const cleaned = trimmed.replace(DSML_TAG, '').trimEnd()
        if (cleaned === trimmed) {
            kept.push(line)
        } else if (cleaned.length > 0) {
            kept.push(cleaned)
        }
    }
    return kept.join('\n').replace(/\s+$/, '')
}
