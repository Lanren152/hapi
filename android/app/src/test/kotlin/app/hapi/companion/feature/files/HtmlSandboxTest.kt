package app.hapi.companion.feature.files

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HtmlSandboxTest {

    @Test
    fun `strips scripts and event handlers`() {
        val out = sanitizeArtifactHtml(
            """<h1 onclick="steal()">Report</h1><script>alert(1)</script><p>Body</p>""",
        )
        assertFalse(out.contains("<script"))
        assertFalse(out.contains("onclick"))
        assertTrue(out.contains("<h1>Report</h1>"))
        assertTrue(out.contains("<p>Body</p>"))
    }

    @Test
    fun `strips frames forms and remote resources`() {
        val out = sanitizeArtifactHtml(
            """<iframe src="https://evil"></iframe><form action="https://evil"></form><link rel="stylesheet" href="https://evil/a.css"><img src="https://evil/a.png">""",
        )
        assertFalse(out.contains("iframe"))
        assertFalse(out.contains("<form"))
        assertFalse(out.contains("<link"))
        assertFalse(out.contains("https://evil"))
    }

    @Test
    fun `keeps safe css and drops network css`() {
        val out = sanitizeArtifactHtml(
            """<style>.x { color: #123; background-image: url(https://evil/a.png); display: grid; }</style><p style="font-weight: 600; background: url(https://evil/b.png)">A</p>""",
        )
        assertTrue(out.contains("color: #123"))
        assertTrue(out.contains("display: grid"))
        assertTrue(out.contains("font-weight: 600"))
        assertFalse(out.contains("url("))
        assertFalse(out.contains("https://evil"))
    }

    @Test
    fun `keeps sanitized styles declared in the head`() {
        val out = sanitizeArtifactHtml(
            """<html><head><style>.card { display: grid; color: #123; background: url(https://evil/a.png); }</style></head><body><div class="card">A</div></body></html>""",
        )
        assertTrue(out.contains(".card"))
        assertTrue(out.contains("display: grid"))
        assertTrue(out.contains("color: #123"))
        assertFalse(out.contains("url("))
        assertTrue(out.contains("""<div class="card">A</div>"""))
    }

    @Test
    fun `keeps inline data images but drops remote sources`() {
        val pixel = "data:image/png;base64,iVBORw0KGgo="
        val out = sanitizeArtifactHtml(
            """<img src="$pixel"><img src="https://evil/a.png"><img src="data:image/svg+xml;base64,PHN2Zz4=">""",
        )
        assertTrue(out.contains("""src="$pixel""""))
        assertFalse(out.contains("https://evil"))
        assertFalse(out.contains("svg+xml"))
    }

    @Test
    fun `document carries a deny-by-default csp`() {
        val document = artifactHtmlDocument("<p>ok</p>", "#ffffff", "#111111")
        assertTrue(document.contains("default-src 'none'"))
        assertTrue(document.contains("img-src data:"))
        assertTrue(document.contains("<p>ok</p>"))
    }
}
