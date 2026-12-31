package app.hapi.companion.ui.markdown

import app.hapi.companion.feature.chat.blocks.tableCsv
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

    @Test
    fun `splits a real hapi-block fence out of an assistant message`() {
        val message = """
            **7. callout 提示**
            ```hapi-block
            {"v":1,"type":"callout","title":"提示","tone":"info","body":"这是一条 info 级别的提示卡。"}
            ```
        """.trimIndent()

        val parts = splitRichBlockMarkdown(message)

        assertTrue(parts.any { it is RichBlockDocumentPart.Rich }, "expected one rich part, got $parts")
    }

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

        val choice = assertIs<RichBlock.Choice>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("choice.json"))).block,
        )
        assertEquals(3, choice.options.size)
        assertEquals("现在发", choice.options[0].label)
        assertEquals("现在发，按原计划出发版包", choice.options[0].message)
        assertEquals(RichBlockActionStyle.PRIMARY, choice.options[0].style)

        val confirm = assertIs<RichBlock.Confirm>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("confirm.json"))).block,
        )
        assertTrue(confirm.danger)
        assertEquals("确认丢弃", confirm.confirmLabel)
        assertEquals("取消", confirm.cancelLabel)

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

        val pie = assertIs<RichBlock.Chart>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("chart-pie.json"))).block,
        )
        assertEquals(RichBlockChartType.PIE, pie.chartType)
        assertEquals(3, pie.data.size)
        assertEquals(620.0, pie.data[0].values["revenue"])

        val gauge = assertIs<RichBlock.Chart>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("chart-gauge.json"))).block,
        )
        assertEquals(RichBlockChartType.GAUGE, gauge.chartType)
        assertEquals(100.0, gauge.max)

        val scatter = assertIs<RichBlock.Chart>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("chart-scatter.json"))).block,
        )
        assertEquals(RichBlockChartType.SCATTER, scatter.chartType)

        val heatmap = assertIs<RichBlock.Chart>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("chart-heatmap.json"))).block,
        )
        assertEquals(RichBlockChartType.HEATMAP, heatmap.chartType)
        assertEquals(2, heatmap.series.size)
    }

    @Test
    fun `parses additional display fixtures`() {
        val metrics = assertIs<RichBlock.Metrics>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("metrics.json"))).block,
        )
        assertEquals(3, metrics.items.size)
        assertEquals("12.8 亿", metrics.items[0].value)
        assertEquals(6, metrics.items[0].spark?.size)

        val progress = assertIs<RichBlock.Progress>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("progress.json"))).block,
        )
        assertEquals(68.0, progress.percent)
        assertEquals(4, progress.steps.size)
        assertEquals(RichBlockProgressStatus.ACTIVE, progress.steps[2].status)

        val timeline = assertIs<RichBlock.Timeline>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("timeline.json"))).block,
        )
        assertEquals(3, timeline.items.size)
        assertEquals("09:18", timeline.items[1].time)

        val ranking = assertIs<RichBlock.Ranking>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("ranking.json"))).block,
        )
        assertEquals("%", ranking.unit)
        assertEquals("中际旭创", ranking.items[0].label)

        val citations = assertIs<RichBlock.Citations>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("citations.json"))).block,
        )
        assertEquals(2, citations.items.size)
        assertEquals("https://example.com/annual-report", citations.items[0].url)

        val gallery = assertIs<RichBlock.Gallery>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("gallery.json"))).block,
        )
        assertEquals(2, gallery.items.size)

        val tags = assertIs<RichBlock.Tags>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("tags.json"))).block,
        )
        assertEquals(3, tags.items.size)

        val details = assertIs<RichBlock.Details>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("details.json"))).block,
        )
        assertEquals("计算口径", details.title)

        val comparison = assertIs<RichBlock.Comparison>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("comparison.json"))).block,
        )
        assertEquals(2, comparison.columns.size)
        assertEquals(3, comparison.rows.size)

        val table = assertIs<RichBlock.Table>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("table-interactive.json"))).block,
        )
        assertTrue(table.sortable)
        assertTrue(table.filterable)

        val source = assertIs<RichBlock.Source>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("source.json"))).block,
        )
        assertEquals("https://example.com/annual-report", source.url)

        val qr = assertIs<RichBlock.Qr>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("qr.json"))).block,
        )
        assertEquals("https://hapi.example.com/s/demo", qr.text)

        val link = assertIs<RichBlock.Link>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("link.json"))).block,
        )
        assertEquals("https://example.com/annual-report", link.url)

        val footnotes = assertIs<RichBlock.Footnotes>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("footnotes.json"))).block,
        )
        assertEquals(2, footnotes.items.size)
    }

    @Test
    fun `accepts a private http download link and rejects a public one`() {
        val private = """{"v":1,"type":"link","title":"剪辑-0.2.15.apk","url":"http://100.94.162.30:3006/api/shared-files/abc/%E5%89%AA%E8%BE%91.apk"}"""
        assertEquals(
            "http://100.94.162.30:3006/api/shared-files/abc/%E5%89%AA%E8%BE%91.apk",
            assertIs<RichBlock.Link>(
                assertIs<RichBlockParseResult.Success>(parseRichBlock(private)).block,
            ).url,
        )

        val public = """{"v":1,"type":"link","title":"x","url":"http://example.com/a"}"""
        assertIs<RichBlockParseResult.Failure>(parseRichBlock(public))
    }

    @Test
    fun `parses a file download card and keeps size optional`() {
        val file = assertIs<RichBlock.File>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(fixture("file.json"))).block,
        )
        assertEquals("表盘工坊_基础版.face", file.fileName)
        assertEquals(1258291L, file.size)
        assertTrue(file.url.startsWith("https://"))

        val minimal = """{"v":1,"type":"file","fileName":"a.apk","url":"https://hub.example.com/api/shared-files/x/a.apk"}"""
        val parsed = assertIs<RichBlock.File>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(minimal)).block,
        )
        assertEquals(null, parsed.size)

        val missingName = """{"v":1,"type":"file","url":"https://hub.example.com/a.apk"}"""
        assertIs<RichBlockParseResult.Failure>(parseRichBlock(missingName))

        val publicHttp = """{"v":1,"type":"file","fileName":"a.apk","url":"http://example.com/a.apk"}"""
        assertIs<RichBlockParseResult.Failure>(parseRichBlock(publicHttp))
    }

    @Test
    fun `exports a table as RFC4180 csv`() {
        val columns = listOf(
            RichBlockColumn("name", "名称"),
            RichBlockColumn("note", "说明"),
        )
        val rows = listOf(
            RichBlockRow(mapOf("name" to "含,逗号", "note" to "say \"hi\"")),
            RichBlockRow(mapOf("name" to "换\n行", "note" to "")),
        )
        assertEquals(
            "名称,说明\r\n\"含,逗号\",\"say \"\"hi\"\"\"\r\n\"换\n行\",\r\n",
            tableCsv(columns, rows),
        )
    }

    @Test
    fun `rejects invalid new blocks`() {
        val httpCitation =
            """{"v":1,"type":"citations","items":[{"title":"x","url":"http://example.com"}]}"""
        assertIs<RichBlockParseResult.Failure>(parseRichBlock(httpCitation))

        val badComparison =
            """{"v":1,"type":"comparison","columns":["A","B"],"rows":[{"label":"x","values":["one"]}]}"""
        assertIs<RichBlockParseResult.Failure>(parseRichBlock(badComparison))

        val tooFewOptions =
            """{"v":1,"type":"choice","question":"x","options":[{"id":"a","label":"A"}]}"""
        assertIs<RichBlockParseResult.Failure>(parseRichBlock(tooFewOptions))

        val duplicateIds =
            """{"v":1,"type":"choice","question":"x","options":[{"id":"a","label":"A"},{"id":"a","label":"B"}]}"""
        assertIs<RichBlockParseResult.Failure>(parseRichBlock(duplicateIds))

        val missingConfirmMessage =
            """{"v":1,"type":"confirm","question":"x","confirmLabel":"Y"}"""
        assertIs<RichBlockParseResult.Failure>(parseRichBlock(missingConfirmMessage))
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
    fun `rejects binary artifact paths`() {
        val png = """{"v":1,"type":"artifact","title":"x","kind":"text","path":"reports/shot.png"}"""
        assertIs<RichBlockParseResult.Failure>(parseRichBlock(png))

        val pdf = """{"v":1,"type":"artifact","title":"x","kind":"text","path":"reports/review.pdf"}"""
        assertIs<RichBlockParseResult.Failure>(parseRichBlock(pdf))

        val markdown = """{"v":1,"type":"artifact","title":"x","kind":"markdown","path":"reports/review.md"}"""
        assertIs<RichBlockParseResult.Success>(parseRichBlock(markdown))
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
    fun `accepts the legacy table shape agents keep writing`() {
        val legacy = """{"v":1,"type":"table","title":"t","headers":["A","B"],"rows":[["1","2"]]}"""
        val table = assertIs<RichBlock.Table>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(legacy)).block,
        )
        assertEquals(listOf("A", "B"), table.columns.map { it.label })
        assertEquals("1", table.rows.single().cells["c0"])
    }

    @Test
    fun `accepts legacy actions with items and prompt`() {
        val legacy = """{"v":1,"type":"actions","items":[{"label":"Go","prompt":"go now"}]}"""
        val actions = assertIs<RichBlock.Actions>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(legacy)).block,
        )
        assertEquals("go now", actions.actions.single().message)
        assertEquals("action-1", actions.actions.single().id)
    }

    @Test
    fun `accepts a legacy primary callout tone`() {
        val legacy = """{"v":1,"type":"callout","tone":"primary","title":"x","body":"y"}"""
        val callout = assertIs<RichBlock.Callout>(
            assertIs<RichBlockParseResult.Success>(parseRichBlock(legacy)).block,
        )
        assertEquals(RichBlockTone.INFO, callout.tone)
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
        assertEquals("before\n\n营业收入 · 12.8 亿 · +18.6%\n\nafter", copy)
    }

    @Test
    fun `copy text keeps code fences and strips markdown images`() {
        val markdown = """
            看这两张图：

            ![现场照片](https://example.com/site-1.jpg "上午")

            <img src="https://example.com/site-2.jpg" alt="配电间" />

            这里是[年报](https://example.com/report)链接，`![保留](url)` 保持原样。

            ```md
            ![代码里的图片](https://example.com/in-code.png)
            ```
        """.trimIndent()
        val expected = """
            看这两张图：

            这里是[年报](https://example.com/report)链接，`![保留](url)` 保持原样。

            ```md
            ![代码里的图片](https://example.com/in-code.png)
            ```
        """.trimIndent()
        assertEquals(expected, richBlockCopyText(markdown))
    }

    @Test
    fun `copy text drops inline and reference images without stray spacing`() {
        assertEquals("请看后面。", richBlockCopyText("请看 ![示意图](https://example.com/a.png) 后面。"))
        assertEquals("A B", richBlockCopyText("A ![img](a.png) B"))
        assertEquals("前文\n后文", richBlockCopyText("前文\n![图](https://example.com/a.png)\n后文"))
        assertEquals("查看详情", richBlockCopyText("""查看 <img src="a.png" alt="图" /> 详情"""))
        assertEquals(
            "点击查看",
            richBlockCopyText("点击[![现场照片](https://example.com/a.jpg)](https://example.com/photo)查看"),
        )
        assertEquals("正文", richBlockCopyText("> ![引用图](https://example.com/quote.png)\n\n正文"))
        assertEquals("- 保留条目", richBlockCopyText("- ![列表图](https://example.com/list.png)\n- 保留条目"))

        val reference = listOf(
            "参考图：",
            "",
            "![街景][street]",
            "",
            "[street]: https://example.com/street.jpg \"街景标题\"",
            "",
            "继续。",
        ).joinToString("\n")
        assertEquals("参考图：\n\n继续。", richBlockCopyText(reference))
    }

    @Test
    fun `copy text omits gallery cards`() {
        val gallery = fixture("gallery.json")
        val markdown = "前面的说明。\n\n```hapi-block\n$gallery\n```\n\n后面的结论。"
        val copy = richBlockCopyText(markdown)
        assertEquals("前面的说明。\n\n后面的结论。", copy)
        assertTrue("现场照片" !in copy)
        assertTrue("东侧入口" !in copy)
        assertTrue("example.com" !in copy)
    }

    @Test
    fun `splitter ignores hapi block text inside an ordinary code fence`() {
        val nested = "```\n```hapi-block\n$metricJson\n```\n```"
        val parts = splitRichBlockMarkdown(nested)
        assertEquals(1, parts.size)
        assertIs<RichBlockDocumentPart.Markdown>(parts.single())
    }

    @Test
    fun `json fence holding a v1 block becomes rich`() {
        // 经代理的模型把块包成 ```json：内容过合同就按卡片出。
        val message = "前面的话\n\n```json\n$metricJson\n```\n\n后面的话"
        val parts = splitRichBlockMarkdown(message)
        assertTrue(parts.any { it is RichBlockDocumentPart.Rich }, "expected rich part, got $parts")
        assertTrue(richBlockCopyText(message).contains("营业收入"))
    }

    @Test
    fun `unlabelled fence holding a v1 block becomes rich`() {
        val message = "```\n$metricJson\n```"
        val parts = splitRichBlockMarkdown(message)
        assertIs<RichBlockDocumentPart.Rich>(parts.single())
    }

    @Test
    fun `ordinary json stays a code block`() {
        val plain = """{"name":"hapi","version":1}"""
        assertIs<RichBlockDocumentPart.Markdown>(splitRichBlockMarkdown("```json\n$plain\n```").single())
        assertEquals(null, parseRichBlockFence("json", plain))
    }

    @Test
    fun `fence helper only accepts contract languages`() {
        assertIs<RichBlockParseResult.Success>(parseRichBlockFence("hapi-block", metricJson))
        assertIs<RichBlockParseResult.Success>(parseRichBlockFence("json", metricJson))
        assertIs<RichBlockParseResult.Success>(parseRichBlockFence(null, metricJson))
        assertEquals(null, parseRichBlockFence("yaml", metricJson))
    }
}
