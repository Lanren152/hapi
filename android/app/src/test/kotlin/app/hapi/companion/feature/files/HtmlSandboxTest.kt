package app.hapi.companion.feature.files

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HtmlSandboxTest {

    @Test
    fun `keeps scripts styles frames and remote resources`() {
        val html = """<h1 onclick="steal()">Report</h1><script>alert(1)</script><iframe src="https://example.com"></iframe><link rel="stylesheet" href="https://example.com/a.css"><img src="https://example.com/a.png">"""
        val out = renderableHtmlDocument(html)
        assertTrue(out.contains("<script>alert(1)</script>"))
        assertTrue(out.contains("""onclick="steal()""""))
        assertTrue(out.contains("<iframe"))
        assertTrue(out.contains("https://example.com/a.css"))
        assertTrue(out.contains("https://example.com/a.png"))
    }

    @Test
    fun `passes a full document through unchanged`() {
        val html = """<!DOCTYPE html><html><head><script src="https://cdn.example/chart.js"></script></head><body><div id="chart"></div><script>new Chart()</script></body></html>"""
        assertEquals(html, renderableHtmlDocument(html))
    }

    @Test
    fun `wraps a fragment with a mobile viewport`() {
        val out = renderableHtmlDocument("<p>ok</p>")
        assertTrue(out.contains("""name="viewport""""))
        assertTrue(out.contains("<p>ok</p>"))
        assertFalse(out.contains("Content-Security-Policy"))
    }
}
