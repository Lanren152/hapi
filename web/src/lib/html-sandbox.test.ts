import { describe, expect, it } from 'vitest'
import { artifactHtmlDocument, sanitizeArtifactHtml } from './html-sandbox'

describe('artifact HTML sandbox', () => {
    it('strips scripts, frames, forms and event handlers', () => {
        const out = sanitizeArtifactHtml(
            '<h1 onclick="steal()">Report</h1><script>alert(1)</script><iframe src="https://evil"></iframe><form action="https://evil"></form><p>Body</p>',
        )
        expect(out).not.toContain('<script')
        expect(out).not.toContain('onclick')
        expect(out).not.toContain('iframe')
        expect(out).not.toContain('<form')
        expect(out).toContain('<h1>Report</h1>')
        expect(out).toContain('<p>Body</p>')
    })

    it('drops remote URLs and keeps safe CSS', () => {
        const out = sanitizeArtifactHtml(
            '<link rel="stylesheet" href="https://evil/a.css"><img src="https://evil/a.png"><style>.x { color: #123; background-image: url(https://evil/a.png); display: grid; }</style><p style="font-weight: 600; background: url(https://evil/b.png)">A</p>',
        )
        expect(out).not.toContain('https://evil')
        expect(out).not.toContain('url(')
        expect(out).not.toContain('<link')
        expect(out).toContain('color: #123')
        expect(out).toContain('display: grid')
        expect(out).toContain('font-weight: 600')
    })

    it('keeps sanitized styles declared in the head', () => {
        const out = sanitizeArtifactHtml(
            '<html><head><style>.card { display: grid; color: #123; background: url(https://evil/a.png); }</style></head><body><div class="card">A</div></body></html>',
        )
        expect(out).toContain('.card')
        expect(out).toContain('display: grid')
        expect(out).toContain('color: #123')
        expect(out).not.toContain('url(')
        expect(out).toContain('<div class="card">A</div>')
    })

    it('keeps inline data images but drops remote sources', () => {
        const pixel = 'data:image/png;base64,iVBORw0KGgo='
        const out = sanitizeArtifactHtml(
            `<img src="${pixel}"><img src="https://evil/a.png"><img src="data:image/svg+xml;base64,PHN2Zz4=">`,
        )
        expect(out).toContain(`src="${pixel}"`)
        expect(out).not.toContain('https://evil')
        expect(out).not.toContain('svg+xml')
    })

    it('builds a deny-by-default document', () => {
        const document = artifactHtmlDocument('<p>ok</p>', {
            background: '#ffffff',
            foreground: '#111111',
        })
        expect(document).toContain("default-src 'none'")
        expect(document).toContain('img-src data:')
        expect(document).toContain('<p>ok</p>')
    })
})
