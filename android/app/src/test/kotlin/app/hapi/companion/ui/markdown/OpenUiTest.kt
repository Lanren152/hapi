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
        assertEquals(OpenUiExpr.Literal(OpenUiValue.Num(42.0)), program.statements.getValue("b").expr)
    }

    @Test
    fun `rejects malformed lines but keeps the rest`() {
        val program = parseOpenUi("junk line\nok = Text(\"hi\")")
        assertEquals("parse-failed", program.issues.first().code)
        assertTrue(program.statements.containsKey("ok"))
    }

    @Test
    fun `a program joined onto one line still parses`() {
        val single = "head = Text(\"用量\") cmp = Rank([[\"A\", 3], [\"B\", 2]]) root = Panel([head, cmp], \"本周\")"
        val panel = renderOpenUi(single).root as OpenUiNode.Panel
        assertEquals("本周", panel.title)
        assertEquals(2, panel.children.size)
    }

    @Test
    fun `compare keeps objects and metric rows`() {
        val node = renderOpenUi(
            "root = Compare([\"Claude\", \"Codex\"], [[\"Token\", \"18.2M\", \"9.4M\"], [\"耗时\", \"6.5\", \"3.2\"]])",
        ).root as OpenUiNode.Compare
        assertEquals(listOf("Claude", "Codex"), node.objects)
        assertEquals("Token", node.metrics[0].label)
        assertEquals(listOf("18.2M", "9.4M"), node.metrics[0].values)
        assertEquals(OpenUiView.AUTO, node.view)
    }

    @Test
    fun `a list variable feeds a statement`() {
        val source = "\$agents = [\"Claude\", \"Codex\"]\nroot = Compare(\$agents, [[\"Token\", \"1\", \"2\"]])"
        val node = renderOpenUi(source).root as OpenUiNode.Compare
        assertEquals(listOf("Claude", "Codex"), node.objects)
    }

    @Test
    fun `trend keeps series and points`() {
        val node = renderOpenUi("root = Trend([\"Token\"], [[\"12-02\", 3.1], [\"12-03\", 14.8]])")
            .root as OpenUiNode.Trend
        assertEquals(listOf("Token"), node.series)
        assertEquals("12-03", node.data[1].label)
        assertEquals(listOf("14.8"), node.data[1].values)
    }

    @Test
    fun `a view override is accepted per component`() {
        val node = renderOpenUi("root = Breakdown([[\"Claude\", 68], [\"Codex\", 20]], \"占比\", null, \"stackedBar\")")
            .root as OpenUiNode.Breakdown
        assertEquals(OpenUiView.STACKED_BAR, node.view)
    }

    @Test
    fun `an unknown view falls back to auto and reports`() {
        val evaluation = renderOpenUi("root = Rank([[\"A\", 1]], \"排名\", null, \"pie\")")
        assertEquals(OpenUiView.AUTO, (evaluation.root as OpenUiNode.Rank).view)
        assertTrue(evaluation.issues.any { it.code == "unknown-view" })
    }

    @Test
    fun `kpi table timeline and progress build`() {
        val kpi = renderOpenUi("root = Kpi([[\"总 Token\", \"41M\", \"+12%\"]])").root as OpenUiNode.Kpi
        assertEquals("总 Token", kpi.items[0].label)

        val table = renderOpenUi("root = Table([\"会话\", \"Token\"], [[\"开发\", \"18.2M\"]], \"明细\", true, true)")
            .root as OpenUiNode.Table
        assertTrue(table.sortable)
        assertEquals(listOf(listOf("开发", "18.2M")), table.rows)

        val timeline = renderOpenUi("root = Timeline([[\"09:02\", \"新建会话\"], [\"09:06\", \"定开关\"]])")
            .root as OpenUiNode.Timeline
        assertEquals(2, timeline.items.size)

        val progress = renderOpenUi("root = Progress([[\"编译\", \"done\"], [\"测试\", \"active\"]])")
            .root as OpenUiNode.Progress
        assertEquals(2, progress.items.size)
        assertNull(progress.value)

        val ring = renderOpenUi("root = Progress([], null, 62)").root as OpenUiNode.Progress
        assertEquals(62.0, ring.value!!, 0.001)
    }

    @Test
    fun `panel and section nest without extra surfaces`() {
        val panel = renderOpenUi(
            "root = Panel([Section([Text(\"a\")], \"分组\"), Note(\"说明\", \"提示\", \"warning\")], \"标题\")",
        ).root as OpenUiNode.Panel
        assertEquals("标题", panel.title)
        assertTrue(panel.children[0] is OpenUiNode.Section)
        assertTrue(panel.children[1] is OpenUiNode.Note)
    }

    @Test
    fun `state and ternary drive the tree`() {
        val source = "\$compact = true\nroot = Text(\$compact ? \"紧凑\" : \"完整\")"
        assertEquals("紧凑", (renderOpenUi(source).root as OpenUiNode.Text).text)
        val overridden = renderOpenUi(source, mapOf("compact" to OpenUiValue.Bool(false)))
        assertEquals("完整", (overridden.root as OpenUiNode.Text).text)
    }

    @Test
    fun `unknown component degrades and keeps siblings`() {
        val evaluation = renderOpenUi("root = Panel([Fancy(\"x\"), Text(\"ok\")])")
        val panel = evaluation.root as OpenUiNode.Panel
        assertTrue(panel.children[0] is OpenUiNode.Unsupported)
        assertTrue(panel.children[1] is OpenUiNode.Text)
        assertTrue(evaluation.issues.any { it.code == "unknown-component" })
    }

    @Test
    fun `missing required props degrade to a placeholder`() {
        val evaluation = renderOpenUi("root = Text()")
        assertTrue(evaluation.root is OpenUiNode.Unsupported)
        assertTrue(evaluation.issues.any { it.code == "missing-required" })
    }

    @Test
    fun `buttons carry actions and styles`() {
        val primary = renderOpenUi("root = Button(\"看用量\", @ToAssistant(\"打开用量统计\"))").root
            as OpenUiNode.Button
        assertEquals(OpenUiAction.Send("打开用量统计"), primary.action)
        assertEquals(OpenUiButtonStyle.PRIMARY, primary.style)
        val secondary = renderOpenUi("root = Button(\"b\", @ToAssistant(\"x\"), \"secondary\")").root
            as OpenUiNode.Button
        assertEquals(OpenUiButtonStyle.SECONDARY, secondary.style)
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
    fun `reference cycles are reported`() {
        assertTrue(renderOpenUi("root = a\na = b\nb = a").issues.any { it.code == "unknown-ref" })
    }

    @Test
    fun `falls back to the first component when root is missing`() {
        val evaluation = renderOpenUi("title = Text(\"hi\")")
        assertTrue(evaluation.root is OpenUiNode.Text)
        assertTrue(evaluation.issues.any { it.code == "no-root" })
    }

    @Test
    fun `component catalogue is stable`() {
        assertEquals(
            listOf(
                "Panel", "Section", "Row", "Text", "Badge", "Note", "Button",
                "Compare", "Trend", "Rank", "Breakdown", "Kpi", "Table", "Timeline", "Progress",
            ),
            openUiComponentNames(),
        )
    }

    @Test
    fun `each statement declares its own views`() {
        assertEquals(
            listOf(OpenUiView.TABLE, OpenUiView.GROUPED_BAR, OpenUiView.DELTA),
            openUiViewsFor("compare"),
        )
        assertEquals(listOf(OpenUiView.LINE, OpenUiView.AREA, OpenUiView.BAR), openUiViewsFor("trend"))
        assertEquals(emptyList<OpenUiView>(), openUiViewsFor("panel"))
    }

    @Test
    fun `switchables list what the panel menu can change`() {
        val root = renderOpenUi(
            "root = Panel([Compare([\"A\", \"B\"], [[\"Token\", \"1\", \"2\"]]), Text(\"说明\")], \"对比\")",
        ).root
        val switchables = openUiSwitchables(root)
        assertEquals(1, switchables.size)
        assertEquals("0.0", switchables[0].key)
        assertTrue(switchables[0].views.contains(OpenUiView.GROUPED_BAR))
    }

    @Test
    fun `url whitelist`() {
        assertTrue(isAllowedOpenUiUrl("https://example.com"))
        assertTrue(isAllowedOpenUiUrl("hapi://session/123"))
        assertFalse(isAllowedOpenUiUrl("javascript:alert(1)"))
        assertFalse(isAllowedOpenUiUrl("file:///etc/passwd"))
    }

    @Test
    fun `a half-written program reads as incomplete`() {
        assertTrue(openUiLooksIncomplete("root = Panel([cmp], \"标题\""))
        assertTrue(openUiLooksIncomplete("cmp = Compare([\"A\"], [[\"x\", 1]]"))
        assertTrue(openUiLooksIncomplete("root = Text(\"还没闭合"))
        assertTrue(openUiLooksIncomplete("root ="))
        assertFalse(openUiLooksIncomplete("root = Text(\"完整\")"))
        assertFalse(openUiLooksIncomplete("root = Panel([Text(\"a\")], \"T\")"))
    }

    @Test
    fun `fence splitting turns a valid program into a Ui part`() {
        val text = """
            说明

            ```openui
            root = Text("hi")
            ```

            后面
        """.trimIndent()
        val parts = splitRichBlockMarkdown(text)
        assertEquals(3, parts.size)
        assertTrue(parts[1] is RichBlockDocumentPart.Ui)
    }

    @Test
    fun `a broken program stays as markdown`() {
        assertTrue(splitRichBlockMarkdown("```openui\nroot = Text(\n```").single() is RichBlockDocumentPart.Markdown)
    }

    @Test
    fun `statements may span several lines`() {
        // 2026-12-13：agent 把表格按行折开写时，整段不能被判失败退成源码。
        val source = listOf(
            "voices = Table([\"名称\", \"体积\"], [",
            "  [\"离线语音包\", \"213 MB\"],",
            "  [\"在线接口\", \"0\"],",
            "], \"语音资源\")",
            "root = voices",
        ).joinToString("\n")
        val program = parseOpenUi(source)
        assertTrue(program.issues.isEmpty())
        val table = renderOpenUi(source).root as OpenUiNode.Table
        assertEquals("语音资源", table.title)
        assertEquals(2, table.rows.size)
        assertEquals("离线语音包", table.rows[0][0])
    }

    @Test
    fun `lead and label text styles survive parsing`() {
        val lead = renderOpenUi("root = Text(\"结论\", style: \"lead\")").root as OpenUiNode.Text
        assertEquals(OpenUiTextStyle.LEAD, lead.style)
        val label = renderOpenUi("root = Text(\"小字\", style: \"label\")").root as OpenUiNode.Text
        assertEquals(OpenUiTextStyle.LABEL, label.style)
        val unknown = renderOpenUi("root = Text(\"x\", style: \"fancy\")").root as OpenUiNode.Text
        assertEquals(OpenUiTextStyle.BODY, unknown.style)
    }
}
