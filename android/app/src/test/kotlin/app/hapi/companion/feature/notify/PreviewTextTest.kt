package app.hapi.companion.feature.notify

import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewTextTest {
    @Test fun leavesPlainTextAlone() {
        assertEquals("今天跑完了三件事。", plainPreviewText("今天跑完了三件事。"))
    }

    @Test fun collapsesAClosedOpenUiFenceToItsTitle() {
        val text = """
            对比结果如下：

            ```openui
            root = Panel([Text("两个 Agent 本周开工情况")], "Agent 对比")
            ```

            结论见上。
        """.trimIndent()
        val preview = plainPreviewText(text)
        assertEquals("对比结果如下：\n\n卡片「Agent 对比」\n\n结论见上。", preview)
    }

    @Test fun collapsesAHapiBlockToItsKindAndTitle() {
        val text = "```hapi-block\n{\"type\":\"table\",\"title\":\"明细\",\"columns\":[]}\n```"
        assertEquals("表格「明细」", plainPreviewText(text))
    }

    @Test fun keepsTheCardLabelWhenTheBlockDoesNotParse() {
        assertEquals("卡片", plainPreviewText("```hapi-block\n{broken\n```"))
    }

    @Test fun collapsesAnUnclosedOpenUiFence() {
        val text = "之前的话\n```openui\nroot = Panel([Text(\"半截"
        val preview = plainPreviewText(text)
        assertEquals("之前的话\n卡片", preview)
    }

    @Test fun dropsTheTitleWhenTheProgramHasNone() {
        assertEquals("卡片", plainPreviewText("```openui\nroot = Text(\"只有一句话\")\n```"))
    }

    @Test fun leavesOtherFencesForTheMarkdownStripper() {
        val text = "跑这个：\n```bash\nls -la\n```"
        assertEquals("跑这个：\n```bash\nls -la\n```", plainPreviewText(text))
    }
}
