package app.hapi.companion.ui.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenUiTest {

    @Test
    fun `parses statements and literals`() {
        val program = parseOpenUi("a = \"x\"\nb = 42\nc = true")
        assertTrue(program.issues.isEmpty())
        assertEquals(3, program.statements.size)
        val b = program.statements.getValue("b").expr
        assertEquals(OpenUiExpr.Literal(OpenUiValue.Num(42.0)), b)
    }

    @Test
    fun `rejects malformed lines but keeps the rest`() {
        val program = parseOpenUi("junk line\nok = Text(\"hi\")")
        assertEquals("parse-failed", program.issues.first().code)
        assertTrue(program.statements.containsKey("ok"))
    }

    @Test
    fun `renders a card with nested children`() {
        val root = renderOpenUi(
            """
            head = Heading("本周用量")
            body = Text("41M tokens", "info")
            root = Card([head, body], "用量")
            """.trimIndent(),
        ).root
        val card = root as OpenUiNode.Card
        assertEquals("用量", card.title)
        assertEquals(listOf("Heading", "Text"), card.children.map {
            when (it) {
                is OpenUiNode.Heading -> "Heading"
                is OpenUiNode.Text -> "Text"
                else -> "other"
            }
        })
        assertEquals(RichBlockTone.INFO, (card.children[1] as OpenUiNode.Text).tone)
    }

    @Test
    fun `unknown component degrades to a placeholder and keeps siblings`() {
        val evaluation = renderOpenUi("root = Stack([Fancy(\"x\"), Text(\"ok\")])")
        val stack = evaluation.root as OpenUiNode.Stack
        assertTrue(stack.children[0] is OpenUiNode.Unsupported)
        assertTrue(stack.children[1] is OpenUiNode.Text)
        assertTrue(evaluation.issues.any { it.code == "unknown-component" })
    }

    @Test
    fun `missing required prop reports instead of throwing`() {
        val evaluation = renderOpenUi("root = Text()")
        assertTrue(evaluation.root is OpenUiNode.Unsupported)
        assertTrue(evaluation.issues.any { it.code == "missing-required" })
    }

    @Test
    fun `state defaults and overrides drive the tree`() {
        val source = "\$label = \"默认\"\nroot = Badge(\$label)"
        assertEquals("默认", (renderOpenUi(source).root as OpenUiNode.Badge).text)
        val overridden = renderOpenUi(source, mapOf("label" to OpenUiValue.Str("已切换")))
        assertEquals("已切换", (overridden.root as OpenUiNode.Badge).text)
    }

    @Test
    fun `ternary picks a branch from state`() {
        val root = renderOpenUi("\$compact = true\nroot = Text(\$compact ? \"紧凑\" : \"完整\")").root
        assertEquals("紧凑", (root as OpenUiNode.Text).text)
    }

    @Test
    fun `button carries its action`() {
        val root = renderOpenUi("root = Button(\"看用量\", @ToAssistant(\"打开用量统计\"))").root
        val action = (root as OpenUiNode.Button).action
        assertEquals(OpenUiAction.Send("打开用量统计"), action)
    }

    @Test
    fun `unsafe urls and unknown actions are dropped`() {
        val unsafe = renderOpenUi("root = Button(\"x\", @OpenUrl(\"javascript:alert(1)\"))")
        assertNull((unsafe.root as OpenUiNode.Button).action)
        assertTrue(unsafe.issues.any { it.code == "type-mismatch" })
        val unknown = renderOpenUi("root = Button(\"x\", @Launch(\"y\"))")
        assertTrue(unknown.issues.any { it.code == "unknown-action" })
    }

    @Test
    fun `falls back to the first component when root is absent`() {
        val evaluation = renderOpenUi("title = Heading(\"hi\")")
        assertTrue(evaluation.root is OpenUiNode.Heading)
        assertTrue(evaluation.issues.any { it.code == "no-root" })
    }

    @Test
    fun `detects reference cycles`() {
        val evaluation = renderOpenUi("root = a\na = b\nb = a")
        assertTrue(evaluation.issues.any { it.code == "unknown-ref" })
    }

    @Test
    fun `url whitelist`() {
        assertTrue(isAllowedOpenUiUrl("https://example.com"))
        assertTrue(isAllowedOpenUiUrl("hapi://session/123"))
        assertFalse(isAllowedOpenUiUrl("javascript:alert(1)"))
        assertFalse(isAllowedOpenUiUrl("file:///etc/passwd"))
    }

    @Test
    fun `component catalogue is stable`() {
        assertEquals(
            listOf(
                "Stack", "Row", "Card", "Text", "Heading", "Badge", "Callout", "Button",
                "Table", "Chart", "Metric", "Metrics",
            ),
            openUiComponentNames(),
        )
    }

    @Test
    fun `builds a table with rows and flags`() {
        val root = renderOpenUi(
            "root = Table([\"会话\", \"Token\"], [[\"开发\", \"18.2M\"], [\"压测\", 1.5]], \"本周\", true, true)",
        ).root as OpenUiNode.Table
        assertEquals(listOf("会话", "Token"), root.columns)
        assertEquals(listOf(listOf("开发", "18.2M"), listOf("压测", "1.5")), root.rows)
        assertTrue(root.sortable)
        assertTrue(root.filterable)
        assertEquals("本周", root.title)
    }

    @Test
    fun `builds a chart and rejects an unknown chart type`() {
        val chart = renderOpenUi("root = Chart(\"bar\", [\"Token\"], [[\"12-02\", 3.1], [\"12-03\", 14.8]])")
            .root as OpenUiNode.Chart
        assertEquals(2, chart.data.size)
        assertEquals(listOf("Token"), chart.series)
        assertEquals(RichBlockChartType.BAR, chart.chartType)

        val bad = renderOpenUi("root = Chart(\"donut3d\", [\"a\"], [[\"x\", 1]])")
        assertTrue(bad.root is OpenUiNode.Unsupported)
        assertTrue(bad.issues.any { it.code == "type-mismatch" })
    }

    @Test
    fun `builds metrics from rows`() {
        val root = renderOpenUi(
            "root = Metrics([[\"总 Token\", \"41M\", \"+12%\", \"neutral\"], [\"花费\", \"${'$'}4.96\"]], \"本周\")",
        ).root as OpenUiNode.Metrics
        assertEquals("本周", root.title)
        assertEquals(2, root.items.size)
        assertEquals("总 Token", root.items[0].label)
        assertEquals("+12%", root.items[0].delta)
        assertEquals(RichBlockTone.NEUTRAL, root.items[0].tone)
        assertEquals("花费", root.items[1].label)
    }

    @Test
    fun `button style defaults to primary`() {
        val primary = renderOpenUi("root = Button(\"a\")").root as OpenUiNode.Button
        assertEquals(OpenUiButtonStyle.PRIMARY, primary.style)
        val secondary = renderOpenUi("root = Button(\"b\", @ToAssistant(\"x\"), \"secondary\")")
            .root as OpenUiNode.Button
        assertEquals(OpenUiButtonStyle.SECONDARY, secondary.style)
    }

    @Test
    fun `a program joined onto one line still parses`() {
        val single = "\$mode = \"本周\" head = Heading(\"用量总览\") " +
            "tip = Text(\"说明\", \"info\") root = Card([head, tip], \"本周用量\")"
        val root = renderOpenUi(single).root
        val card = root as OpenUiNode.Card
        assertEquals("本周用量", card.title)
        assertEquals(2, card.children.size)
    }

    @Test
    fun `comparison operators are not treated as statement boundaries`() {
        val single = "a = 1 == 1 root = Badge(\"ok\")"
        val root = renderOpenUi(single).root
        assertTrue(root is OpenUiNode.Badge)
    }

    @Test
    fun `fence splitting turns a valid program into a Ui part`() {
        val text = """
            说明

            ```openui
            root = Heading("hi")
            ```

            后面
        """.trimIndent()
        val parts = splitRichBlockMarkdown(text)
        assertEquals(3, parts.size)
        assertTrue(parts[1] is RichBlockDocumentPart.Ui)
    }

    @Test
    fun `a broken program stays as markdown`() {
        val text = "```openui\nroot = Heading(\n```"
        val parts = splitRichBlockMarkdown(text)
        assertTrue(parts.single() is RichBlockDocumentPart.Markdown)
    }
}
