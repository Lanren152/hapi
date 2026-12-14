import { describe, expect, it } from 'vitest'
import { HTML_PREVIEW_SANDBOX, htmlPreviewDocument } from './html-sandbox'

describe('HTML preview document', () => {
    it('runs scripts and forms but never grants same-origin access', () => {
        expect(HTML_PREVIEW_SANDBOX).toContain('allow-scripts')
        expect(HTML_PREVIEW_SANDBOX).toContain('allow-forms')
        expect(HTML_PREVIEW_SANDBOX).not.toContain('allow-same-origin')
    })

    it('passes a full document through untouched', () => {
        const html = '<!DOCTYPE html><html><head><style>.x{color:red}</style></head><body><script>console.log(1)</script><form action="/go"></form><iframe src="https://example.com"></iframe></body></html>'
        expect(htmlPreviewDocument(html)).toBe(html)
    })

    it('wraps an HTML fragment with a mobile viewport', () => {
        const document = htmlPreviewDocument('<p>ok</p><script>run()</script>')
        expect(document).toContain('<!DOCTYPE html>')
        expect(document).toContain('name="viewport"')
        expect(document).toContain('<p>ok</p><script>run()</script>')
    })
})
