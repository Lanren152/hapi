package app.hapi.companion.ui.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProseFenceTest {
    @Test
    fun `splits a chinese module breakdown into cards`() {
        val code = """
            网页工作台
              浏览、搜索、统计、看原文
              #/answer 只做“本地证据摘要”，不调用大模型

            本地知识库
              SQLite / FTS / 证据包 / ask_local
              只负责找原文和上下文

            Agent（HAPI / Claude Code）
              通过 MCP 调 ask_local / get_evidence
              由模型生成回答、归纳、比较、分析
        """.trimIndent()

        val groups = proseFenceGroups(code, "text")

        assertEquals(3, groups?.size)
        assertEquals("网页工作台", groups?.get(0)?.title)
        assertEquals(2, groups?.get(0)?.lines?.size)
        assertEquals("本地知识库", groups?.get(1)?.title)
        assertEquals("Agent（HAPI / Claude Code）", groups?.get(2)?.title)
    }

    @Test
    fun `keeps real code as a code block`() {
        val code = "val x = 1\nprintln(x)"
        assertNull(proseFenceGroups(code, null))
    }

    @Test
    fun `ignores fenced blocks with a language tag`() {
        val code = "网页工作台\n  浏览"
        assertNull(proseFenceGroups(code, "kotlin"))
    }

    @Test
    fun `ignores english-only content`() {
        val code = "Web workbench\n  browse and search\n\nLocal index\n  sqlite and fts"
        assertNull(proseFenceGroups(code, "text"))
    }

    @Test
    fun `ignores a single paragraph without child lines`() {
        val code = "这是一段普通的说明文字"
        assertNull(proseFenceGroups(code, "text"))
    }

    @Test
    fun `ignores content with code punctuation`() {
        val code = "配置示例\n  foo();\n  bar {}"
        assertNull(proseFenceGroups(code, "text"))
    }

    @Test
    fun `ignores overly long lines`() {
        val code = "标题\n  " + "说明".repeat(50)
        assertNull(proseFenceGroups(code, "text"))
    }
}
