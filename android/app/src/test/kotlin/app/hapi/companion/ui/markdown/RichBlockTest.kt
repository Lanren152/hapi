package app.hapi.companion.ui.markdown

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class RichBlockTest {

    private fun fixture(name: String): String {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        while (dir != null) {
            val direct = File(dir, "shared/fixtures/rich-block/$name")
            if (direct.isFile) return direct.readText(Charsets.UTF_8).trim()
            val nested = File(dir, "android/shared/fixtures/rich-block/$name")
            if (nested.isFile) return nested.readText(Charsets.UTF_8).trim()
            dir = dir.parentFile
        }
        error("fixture not found: $name")
    }

    private val metricJson = fixture("metric.json")
    private val tableJson = fixture("table.json")
    private val calloutJson = fixture("callout.json")
    private val actionsJson = fixture("actions.json")
    private val artifactJson = fixture("artifact.json")
    private val chartJson = fixture("chart.json")

    @Test
    fun `parses every v1 block type from fixtures`() {
        val metric = assertIs<RichBlock.Metric>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(metricJson)).block,
        )
        assertEquals("营业收入", metric.title)
        assertEquals("12.8 亿", metric.value)
        assertEquals("+18.6%", metric.delta)
        assertEquals(RichBlockTone.POSITIVE, metric.tone)

        val table = assertIs<RichBlock.Table>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(tableJson)).block,
        )
        assertEquals(3, table.columns.size)
        assertEquals(RichBlockAlign.RIGHT, table.columns[1].align)
        assertEquals("2024", table.rows[1].cells["year"])

        val callout = assertIs<RichBlock.Callout>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(calloutJson)).block,
        )
        assertEquals(RichBlockTone.WARNING, callout.tone)
        assertTrue(callout.body.contains("现金流"))

        val actions = assertIs<RichBlock.Actions>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(actionsJson)).block,
        )
        assertEquals(2, actions.actions.size)
        assertEquals("刷新最新数据", actions.actions[1].message)
        assertEquals(RichBlockActionStyle.PRIMARY, actions.actions[1].style)

        val artifact = assertIs<RichBlock.Artifact>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(artifactJson)).block,
        )
        assertEquals("季度复盘", artifact.title)
        assertEquals(RichBlockArtifactKind.MARKDOWN, artifact.kind)
        assertEquals("reports/2026-Q3-review.md", artifact.path)
        assertTrue(artifact.summary.orEmpty().contains("营收"))

        val chart = assertIs<RichBlock.Chart>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(chartJson)).block,
        )
        assertEquals(RichBlockChartType.LINE, chart.chartType)
        assertEquals("year", chart.xKey)
        assertEquals(2, chart.series.size)
        assertEquals("百万", chart.unit)
        assertEquals(210.0, chart.data[2].values["profit"])
        assertEquals("2024", chart.data[1].x)
    }

    @Test
    fun `rejects extra fields and unknown types`() {
        assertIs<RichBlockParseResult.Failure>(
            parseRichBlock(fixture("invalid-extra-field.json")),
        )
        assertIs<RichBlockParseResult.Failure>(
            parseRichBlock(fixture("invalid-unknown-type.json")),
        )
        assertIs<RichBlockParseResult.Failure>(
            parseRichBlock(fixture("invalid-artifact-kind.json")),
        )
        assertIs<RichBlockParseResult.Failure>(
            parseRichBlock(fixture("invalid-chart-value.json")),
        )

        val wrongVersion = """{"v":2,"type":"metric","value":"1"}"""
        assertIs<RichBlockParseResult.Failure>(parseRichBlock(wrongVersion))
    }

    @Test
    fun `rejects oversized text and invalid table cells`() {
        val oversized = """{"v":1,"type":"callout","tone":"info","body":"${"x".repeat(501)}"}"""
        assertIs<RichBlockParseResult.Failure>(parseRichBlock(oversized))

        val tooLarge = """{"v":1,"type":"callout","tone":"info","body":"${"x".repeat(17_000)}"}"""
        assertIs<RichBlockParseResult.Failure>(parseRichBlock(tooLarge))

        val unknownColumn = """{"v":1,"type":"table","columns":[{"key":"a","label":"A"}],"rows":[{"b":"x"}]}"""
        assertIs<RichBlockParseResult.Failure>(parseRichBlock(unknownColumn))

        val objectCell = """{"v":1,"type":"table","columns":[{"key":"a","label":"A"}],"rows":[{"a":{"nested":1}}]}"""
        assertIs<RichBlockParseResult.Failure>(parseRichBlock(objectCell))
    }

    @Test
    fun `enforces action and column limits`() {
        val columns = (1..9).joinToString(",") { index ->
            """{"key":"c$index","label":"C$index"}"""
        }
        assertIs<RichBlockParseResult.Failure>(
            parseRichBlock("""{"v":1,"type":"table","columns":[$columns],"rows":[]}"""),
        )

        val actions = (1..5).joinToString(",") { index ->
            """{"id":"a$index","label":"A$index","message":"M$index"}"""
        }
        assertIs<RichBlockParseResult.Failure>(
            parseRichBlock("""{"v":1,"type":"actions","actions":[$actions]}"""),
        )
    }

    @Test
    fun `table cells accept scalar values and null`() {
        val json =
            """{"v":1,"type":"table","columns":[{"key":"a","label":"A"},{"key":"b","label":"B"},{"key":"c","label":"C"}],"rows":[{"a":12.5,"b":true,"c":null}]}"""
        val table = assertIs<RichBlockParseResult.Success>(parseRichBlock(json)).block as RichBlock.Table
        assertEquals("12.5", table.rows.single().cells["a"])
        assertEquals("true", table.rows.single().cells["b"])
        assertEquals("", table.rows.single().cells["c"])
    }

    @Test
    fun `splitter replaces only complete valid fences`() {
        val markdown = "before\n\n```hapi-block\n$metricJson\n```\n\nafter"
        val parts = splitRichBlockMarkdown(markdown)
        assertEquals(3, parts.size)
        assertIs<RichBlockDocumentPart.Markdown>(parts[0])
        assertIs<RichBlockDocumentPart.Rich>(parts[1])
        assertIs<RichBlockDocumentPart.Markdown>(parts[2])
    }

    @Test
    fun `splitter keeps invalid and half fences in markdown`() {
        val invalid = "before\n\n```hapi-block\nnot-json\n```\n\nafter"
        val invalidParts = splitRichBlockMarkdown(invalid)
        assertEquals(1, invalidParts.size)
        val invalidMarkdown = assertIs<RichBlockDocumentPart.Markdown>(invalidParts.single())
        assertTrue(invalidMarkdown.text.contains("```hapi-block"))

        val half = "before\n\n```hapi-block\n$metricJson\n"
        val halfParts = splitRichBlockMarkdown(half)
        assertEquals(1, halfParts.size)
        val halfMarkdown = assertIs<RichBlockDocumentPart.Markdown>(halfParts.single())
        assertTrue(halfMarkdown.text.endsWith("$metricJson\n"))
    }

    @Test
    fun `copy text replaces raw json with readable summary`() {
        val markdown = "before\n\n```hapi-block\n$metricJson\n```\n\nafter"
        val copy = richBlockCopyText(markdown)
        assertTrue(copy.contains("营业收入"))
        assertTrue(copy.contains("12.8 亿"))
        assertTrue(!copy.contains("\"type\""))
        assertTrue(!copy.contains("hapi-block"))
    }

    @Test
    fun `splitter ignores hapi block text inside an ordinary code fence`() {
        val nested = "```\n```hapi-block\n$metricJson\n```\n```"
        val parts = splitRichBlockMarkdown(nested)
        assertEquals(1, parts.size)
        assertIs<RichBlockDocumentPart.Markdown>(parts.single())
    }
}
