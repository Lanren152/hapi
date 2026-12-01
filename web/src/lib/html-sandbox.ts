/**
 * Artifact HTML sandbox.
 *
 * Artifact HTML is untrusted model output. The iframe already uses
 * `sandbox=""` with no scripts, forms or popups, and the CSP below repeats the
 * deny-by-default rules. This module removes the obvious escape hatches before
 * the document reaches the iframe, and filters CSS to a property allowlist.
 */

const DANGEROUS_ELEMENTS = /<(script|iframe|object|embed|form|textarea|select|button)\b[^>]*>[\s\S]*?<\/\1\s*>/gi
const DANGEROUS_VOID_ELEMENTS = /<(base|link|meta|source|track|input)\b[^>]*>/gi
const EVENT_ATTRIBUTE = /\s+on[a-z0-9_-]+\s*=\s*("[^"]*"|'[^']*'|[^\s>]+)/gi
const URL_ATTRIBUTE = /\s+(href|src|action|formaction|poster|background)\s*=\s*("[^"]*"|'[^']*'|[^\s>]+)/gi
const STYLE_BLOCK = /<style\b[^>]*>([\s\S]*?)<\/style\s*>/gi
const STYLE_ATTRIBUTE = /\s+style\s*=\s*("([^"]*)"|'([^']*)')/gi
const BODY = /<body\b[^>]*>([\s\S]*?)<\/body\s*>/i
const CSS_RULE_BODY = /\{([^{}]*)\}/g
const CSS_IMPORT = /@import[^;]*;?/gi
const UNSAFE_CSS_VALUE = /url\s*\(|expression\s*\(|javascript\s*:|vbscript\s*:|@import|behavior\s*:|-moz-binding|data\s*:\s*text\/html/gi
const SAFE_DATA_IMAGE = /^data:image\/(?:png|jpe?g|gif|webp|avif);base64,[a-z0-9+/=\s]+$/i

const SAFE_CSS_PROPERTIES = new Set([
    'align-content', 'align-items', 'align-self', 'aspect-ratio',
    'background', 'background-color', 'background-image', 'background-position',
    'background-repeat', 'background-size', 'border', 'border-bottom',
    'border-bottom-color', 'border-bottom-left-radius', 'border-bottom-right-radius',
    'border-bottom-style', 'border-bottom-width', 'border-collapse', 'border-color',
    'border-left', 'border-left-color', 'border-left-style', 'border-left-width',
    'border-radius', 'border-right', 'border-right-color', 'border-right-style',
    'border-right-width', 'border-spacing', 'border-style', 'border-top',
    'border-top-color', 'border-top-left-radius', 'border-top-right-radius',
    'border-top-style', 'border-top-width', 'border-width', 'bottom', 'box-shadow',
    'box-sizing', 'caption-side', 'clear', 'color', 'column-gap', 'columns',
    'display', 'flex', 'flex-basis', 'flex-direction', 'flex-flow', 'flex-grow',
    'flex-shrink', 'flex-wrap', 'float', 'font', 'font-family', 'font-size',
    'font-style', 'font-variant', 'font-weight', 'gap', 'grid', 'grid-area',
    'grid-auto-columns', 'grid-auto-flow', 'grid-auto-rows', 'grid-column',
    'grid-column-end', 'grid-column-start', 'grid-row', 'grid-row-end',
    'grid-row-start', 'grid-template', 'grid-template-areas', 'grid-template-columns',
    'grid-template-rows', 'height', 'justify-content', 'justify-items', 'justify-self',
    'left', 'letter-spacing', 'line-height', 'list-style', 'list-style-position',
    'list-style-type', 'margin', 'margin-bottom', 'margin-left', 'margin-right',
    'margin-top', 'max-height', 'max-width', 'min-height', 'min-width', 'object-fit',
    'object-position', 'opacity', 'order', 'overflow', 'overflow-wrap', 'overflow-x',
    'overflow-y', 'padding', 'padding-bottom', 'padding-left', 'padding-right',
    'padding-top', 'position', 'right', 'row-gap', 'table-layout', 'text-align',
    'text-decoration', 'text-decoration-color', 'text-decoration-line',
    'text-decoration-style', 'text-indent', 'text-overflow', 'text-transform', 'top',
    'transform', 'transform-origin', 'vertical-align', 'white-space', 'width',
    'word-break', 'word-spacing', 'word-wrap', 'z-index',
])

export function sanitizeCssDeclarations(css: string): string {
    return css
        .split(';')
        .map((declaration) => {
            const colon = declaration.indexOf(':')
            if (colon <= 0) return null
            const property = declaration.slice(0, colon).trim().toLowerCase()
            const value = declaration.slice(colon + 1).trim()
            if (!SAFE_CSS_PROPERTIES.has(property) || !value) return null
            UNSAFE_CSS_VALUE.lastIndex = 0
            if (UNSAFE_CSS_VALUE.test(value)) return null
            return `${property}: ${value}`
        })
        .filter((value): value is string => Boolean(value))
        .join('; ')
}

function sanitizeCssRules(css: string): string {
    return css
        .replace(CSS_IMPORT, '')
        .replace(CSS_RULE_BODY, (_match, body: string) => `{${sanitizeCssDeclarations(body)}}`)
}

export function sanitizeArtifactHtml(html: string): string {
    // Report CSS commonly lives in <head>; collect it before body extraction or
    // the whole visual layer disappears.
    const styleBlocks = Array.from(html.matchAll(STYLE_BLOCK))
        .map((match) => `<style>${sanitizeCssRules(match[1] ?? '')}</style>`)
        .join('')
    const withoutStyles = html.replace(STYLE_BLOCK, '')
    const body = BODY.exec(withoutStyles)?.[1] ?? withoutStyles
    return styleBlocks + body
        .replace(DANGEROUS_ELEMENTS, '')
        .replace(DANGEROUS_VOID_ELEMENTS, '')
        .replace(EVENT_ATTRIBUTE, '')
        .replace(URL_ATTRIBUTE, (_match, attribute: string, quoted: string) => {
            const value = quoted.replace(/^["']|["']$/g, '')
            return attribute.toLowerCase() === 'src' && SAFE_DATA_IMAGE.test(value)
                ? ` src="${value}"`
                : ''
        })
        .replace(STYLE_ATTRIBUTE, (_match, _quoted: string, doubleQuoted: string, singleQuoted: string) => {
            const safe = sanitizeCssDeclarations(doubleQuoted || singleQuoted || '')
            return safe ? ` style="${safe}"` : ''
        })
}

export function artifactHtmlDocument(
    html: string,
    colors: { background: string; foreground: string },
): string {
    return `<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src data:; style-src 'unsafe-inline'; font-src data:; media-src 'none'; connect-src 'none'; frame-src 'none'; base-uri 'none'; form-action 'none'">
<style>
html, body { margin: 0; padding: 0; background: ${colors.background}; color: ${colors.foreground}; }
body { padding: 16px; font-family: system-ui, -apple-system, "Noto Sans SC", sans-serif; font-size: 16px; line-height: 1.6; overflow-wrap: break-word; }
img { max-width: 100%; height: auto; }
table { max-width: 100%; border-collapse: collapse; }
th, td { padding: 6px 8px; border: 1px solid rgba(127,127,127,.35); text-align: left; }
pre { overflow-x: auto; padding: 12px; border-radius: 8px; background: rgba(127,127,127,.12); }
code { font-family: ui-monospace, SFMono-Regular, Consolas, monospace; }
a { color: inherit; }
</style>
</head>
<body>${sanitizeArtifactHtml(html)}</body>
</html>`
}
