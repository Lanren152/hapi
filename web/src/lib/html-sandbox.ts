/**
 * HTML preview document + iframe sandbox.
 *
 * File previews render the document the way a browser would: JavaScript,
 * network resources, frames, forms and external styles all work. The iframe
 * keeps an opaque origin (no `allow-same-origin`) so the page cannot read the
 * hub token from localStorage or call the hub API with the viewer's session —
 * the web counterpart of the Android viewer's disabled file access and JS
 * bridge.
 */
export const HTML_PREVIEW_SANDBOX = [
    'allow-scripts',
    'allow-forms',
    'allow-popups',
    'allow-modals',
    'allow-downloads',
].join(' ')

const FULL_DOCUMENT = /^(?:﻿)?\s*(?:<!--[\s\S]*?-->\s*)*(?:<!doctype[^>]*>\s*)?(?:<html\b|<head\b|<body\b)/i

/** Full documents pass through untouched; fragments get a mobile viewport. */
export function htmlPreviewDocument(html: string): string {
    if (FULL_DOCUMENT.test(html)) return html
    return `<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
</head>
<body>${html}</body>
</html>`
}
