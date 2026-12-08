package app.hapi.protocol.chat

import kotlin.test.Test
import kotlin.test.assertEquals

class ModelNoiseTest {

    @Test
    fun `drops lines that only carry DSML tags`() {
        val text = """
            表格在这里。

            </ | DSML | parameter>
            </ | DSML | invoke>
            </ | DSML | calls>
        """.trimIndent()
        assertEquals("表格在这里。", stripModelNoise(text))
    }

    @Test
    fun `removes an inline tag and keeps the content around it`() {
        assertEquals("结果如下", stripModelNoise("结果如下</ | DSML | invoke>"))
    }

    @Test
    fun `keeps paragraph spacing of untouched text`() {
        val text = "第一段\n\n第二段"
        assertEquals(text, stripModelNoise(text))
    }

    @Test
    fun `handles full-width bars`() {
        assertEquals("正文", stripModelNoise("正文\n＜/｜DSML｜calls＞\n"))
    }

    @Test
    fun `leaves honest text that merely mentions the word alone`() {
        val text = "模型用的是 DSML 语法，这里只是说明。"
        assertEquals(text, stripModelNoise(text))
    }
}
