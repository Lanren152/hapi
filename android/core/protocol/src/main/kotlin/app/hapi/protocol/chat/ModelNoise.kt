package app.hapi.protocol.chat

/**
 * 模型私有标记清理（2026-12-09）。
 *
 * 经代理跑的 DeepSeek 系模型会把工具调用语法漏进正文，形如
 * `< | DSML | invoke>`、`</ | DSML | parameter>`、`</ | DSML | calls>`。
 * 这些不是内容，留着会进气泡、进复制、进搜索。在原文落块之前按行剥掉：
 * 只删整行都是标记的行，行内夹带的标记也一并去掉；原始空行不动。
 */
private val DSML_TAG = Regex("""[<＜]\s*/?\s*[|｜]\s*DSML\s*[|｜][^>＞\n]*[>＞]""", RegexOption.IGNORE_CASE)

fun stripModelNoise(text: String): String {
    if (!text.contains("DSML", ignoreCase = true)) return text
    val kept = text.lines().mapNotNull { line ->
        val cleaned = DSML_TAG.replace(line, "").trimEnd()
        when {
            cleaned == line.trimEnd() -> line
            cleaned.isBlank() -> null
            else -> cleaned
        }
    }
    return kept.joinToString("\n").trimEnd()
}
