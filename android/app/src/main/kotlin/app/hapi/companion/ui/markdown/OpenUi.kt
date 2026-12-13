package app.hapi.companion.ui.markdown

/**
 * openui/v0.2 — Android mirror of `shared/src/openui.ts`.
 *
 * The catalogue is a set of statements, not boxes: `Compare`, `Trend`, `Rank`,
 * `Breakdown`, `Kpi`, `Table`, `Timeline`, `Progress` each declare their own
 * views, and the renderer picks one. Keep this file and the TypeScript one in
 * lockstep.
 *
 * Example:
 *   $agents = ["Claude", "Codex"]
 *   cmp = Compare($agents, [["Token", "18.2M", "9.4M"]])
 *   root = Panel("对比", [cmp])
 */
const val OPENUI_VERSION: String = "openui/v0.2"
const val OPENUI_MAX_BYTES: Int = 16 * 1024
const val OPENUI_MAX_LINES: Int = 200
const val OPENUI_MAX_DEPTH: Int = 12
const val OPENUI_MAX_CHILDREN: Int = 24
const val OPENUI_MAX_TEXT: Int = 2000
const val OPENUI_MAX_URL: Int = 1024

enum class OpenUiTextStyle { BODY, LABEL, MONO, LEAD }

enum class OpenUiButtonStyle { PRIMARY, SECONDARY }

/** 数据组件能呈现的形态。`AUTO` 交给客户端按数据形状挑。 */
enum class OpenUiView {
    AUTO,
    TABLE,
    COMPACT,
    GROUPED_BAR,
    BAR,
    DELTA,
    BARS,
    LINE,
    AREA,
    DONUT,
    STACKED_BAR,
    INLINE,
    CARDS,
    TIMELINE,
    STEPS,
    RING,
}

enum class OpenUiStatus { PENDING, ACTIVE, DONE, ERROR }

/** 一行数据：标签 + 若干值。`tone` 只对指标类有意义，`status` 只对步骤有意义。 */
data class OpenUiRow(
    val label: String,
    val values: List<String> = emptyList(),
    val tone: RichBlockTone? = null,
    val status: OpenUiStatus? = null,
)

sealed interface OpenUiNode {
    data class Panel(val title: String?, val children: List<OpenUiNode>) : OpenUiNode
    data class Section(val title: String?, val children: List<OpenUiNode>) : OpenUiNode
    data class RowNode(val gap: Float, val children: List<OpenUiNode>) : OpenUiNode
    data class Text(
        val text: String,
        val style: OpenUiTextStyle = OpenUiTextStyle.BODY,
        val tone: RichBlockTone? = null,
    ) : OpenUiNode

    data class Badge(val text: String, val tone: RichBlockTone? = null) : OpenUiNode
    data class Note(
        val title: String?,
        val body: String,
        val tone: RichBlockTone = RichBlockTone.INFO,
    ) : OpenUiNode

    data class Button(
        val label: String,
        val style: OpenUiButtonStyle = OpenUiButtonStyle.PRIMARY,
        val action: OpenUiAction? = null,
    ) : OpenUiNode

    data class Compare(
        val title: String?,
        val view: OpenUiView,
        val objects: List<String>,
        val metrics: List<OpenUiRow>,
    ) : OpenUiNode

    data class Trend(
        val title: String?,
        val view: OpenUiView,
        val series: List<String>,
        val data: List<OpenUiRow>,
        val unit: String?,
    ) : OpenUiNode

    data class Rank(
        val title: String?,
        val view: OpenUiView,
        val items: List<OpenUiRow>,
        val unit: String?,
    ) : OpenUiNode

    data class Breakdown(
        val title: String?,
        val view: OpenUiView,
        val items: List<OpenUiRow>,
        val unit: String?,
    ) : OpenUiNode

    data class Kpi(val title: String?, val view: OpenUiView, val items: List<OpenUiRow>) : OpenUiNode

    data class Table(
        val title: String?,
        val view: OpenUiView,
        val columns: List<String>,
        val rows: List<List<String>>,
        val sortable: Boolean,
        val filterable: Boolean,
    ) : OpenUiNode

    data class Timeline(val title: String?, val view: OpenUiView, val items: List<OpenUiRow>) : OpenUiNode

    data class Progress(
        val title: String?,
        val view: OpenUiView,
        val items: List<OpenUiRow>,
        val value: Double?,
    ) : OpenUiNode

    /** Placeholder for an unknown or malformed component. Never fatal. */
    data class Unsupported(val name: String, val reason: String) : OpenUiNode
}

sealed interface OpenUiAction {
    data class Send(val message: String, val context: String? = null) : OpenUiAction
    data class Open(val url: String) : OpenUiAction
    data class Set(val name: String, val value: OpenUiValue) : OpenUiAction
    data class Reset(val names: List<String>) : OpenUiAction
}

sealed interface OpenUiValue {
    data class Str(val value: String) : OpenUiValue
    data class Num(val value: Double) : OpenUiValue
    data class Bool(val value: Boolean) : OpenUiValue
    object Null : OpenUiValue
    data class Items(val items: List<OpenUiValue>) : OpenUiValue
    data class Element(val node: OpenUiNode) : OpenUiValue
    data class Act(val action: OpenUiAction) : OpenUiValue
}

data class OpenUiIssue(val code: String, val line: Int, val message: String)

data class OpenUiStatement(val name: String, val expr: OpenUiExpr, val line: Int)

data class OpenUiProgram(
    val statements: Map<String, OpenUiStatement>,
    val issues: List<OpenUiIssue>,
)

/** 渲染结果 + 可切换形态的表单，供卡片的「版式」菜单使用。 */
data class OpenUiSwitchable(val key: String, val label: String, val views: List<OpenUiView>, val current: OpenUiView)

data class OpenUiEvaluation(
    val root: OpenUiNode?,
    val issues: List<OpenUiIssue>,
    val state: Map<String, OpenUiValue>,
)

sealed interface OpenUiExpr {
    data class Literal(val value: OpenUiValue) : OpenUiExpr
    data class Ref(val name: String) : OpenUiExpr
    data class Var(val name: String) : OpenUiExpr
    data class ListExpr(val items: List<OpenUiExpr>) : OpenUiExpr
    data class Call(val name: String, val args: List<OpenUiArg>, val line: Int) : OpenUiExpr
    data class Action(val name: String, val args: List<OpenUiArg>, val line: Int) : OpenUiExpr
    data class Binary(val op: String, val left: OpenUiExpr, val right: OpenUiExpr) : OpenUiExpr
    data class Unary(val op: String, val operand: OpenUiExpr) : OpenUiExpr
    data class Ternary(val test: OpenUiExpr, val then: OpenUiExpr, val otherwise: OpenUiExpr) : OpenUiExpr
}

data class OpenUiArg(val name: String?, val value: OpenUiExpr)

// ---------------------------------------------------------------- catalogue

enum class OpenUiPropType { STRING, NUMBER, BOOLEAN, TONE, NODES, ACTION, STRINGS, ROWS, VIEW }

data class OpenUiProp(
    val name: String,
    val type: OpenUiPropType,
    val required: Boolean = false,
    val fallback: OpenUiValue? = null,
)

data class OpenUiComponentSpec(val name: String, val props: List<OpenUiProp>)

private val VIEWS: Map<String, List<OpenUiView>> = mapOf(
    "compare" to listOf(OpenUiView.TABLE, OpenUiView.GROUPED_BAR, OpenUiView.DELTA),
    "trend" to listOf(OpenUiView.LINE, OpenUiView.AREA, OpenUiView.BAR),
    "rank" to listOf(OpenUiView.BARS, OpenUiView.BAR, OpenUiView.TABLE),
    "breakdown" to listOf(OpenUiView.DONUT, OpenUiView.STACKED_BAR, OpenUiView.TABLE),
    "kpi" to listOf(OpenUiView.INLINE),
    "table" to listOf(OpenUiView.TABLE, OpenUiView.COMPACT),
    "timeline" to listOf(OpenUiView.TIMELINE, OpenUiView.STEPS),
    "progress" to listOf(OpenUiView.STEPS, OpenUiView.RING),
)

fun openUiViewsFor(kind: String): List<OpenUiView> = VIEWS[kind].orEmpty()

private fun viewProp(): OpenUiProp =
    OpenUiProp("view", OpenUiPropType.VIEW, fallback = OpenUiValue.Str("auto"))

val OPENUI_COMPONENTS: List<OpenUiComponentSpec> = listOf(
    // 容器
    OpenUiComponentSpec(
        "Panel",
        listOf(
            OpenUiProp("children", OpenUiPropType.NODES, required = true),
            OpenUiProp("title", OpenUiPropType.STRING),
        ),
    ),
    OpenUiComponentSpec(
        "Section",
        listOf(
            OpenUiProp("children", OpenUiPropType.NODES, required = true),
            OpenUiProp("title", OpenUiPropType.STRING),
        ),
    ),
    OpenUiComponentSpec(
        "Row",
        listOf(
            OpenUiProp("children", OpenUiPropType.NODES, required = true),
            OpenUiProp("gap", OpenUiPropType.NUMBER, fallback = OpenUiValue.Num(8.0)),
        ),
    ),
    // 原子
    OpenUiComponentSpec(
        "Text",
        listOf(
            OpenUiProp("text", OpenUiPropType.STRING, required = true),
            OpenUiProp("tone", OpenUiPropType.TONE),
            OpenUiProp("style", OpenUiPropType.STRING, fallback = OpenUiValue.Str("body")),
        ),
    ),
    OpenUiComponentSpec(
        "Badge",
        listOf(
            OpenUiProp("text", OpenUiPropType.STRING, required = true),
            OpenUiProp("tone", OpenUiPropType.TONE),
        ),
    ),
    OpenUiComponentSpec(
        "Note",
        listOf(
            OpenUiProp("body", OpenUiPropType.STRING, required = true),
            OpenUiProp("title", OpenUiPropType.STRING),
            OpenUiProp("tone", OpenUiPropType.TONE, fallback = OpenUiValue.Str("info")),
        ),
    ),
    OpenUiComponentSpec(
        "Button",
        listOf(
            OpenUiProp("label", OpenUiPropType.STRING, required = true),
            OpenUiProp("action", OpenUiPropType.ACTION),
            OpenUiProp("style", OpenUiPropType.STRING, fallback = OpenUiValue.Str("primary")),
        ),
    ),
    // 陈述
    OpenUiComponentSpec(
        "Compare",
        listOf(
            OpenUiProp("objects", OpenUiPropType.STRINGS, required = true),
            OpenUiProp("metrics", OpenUiPropType.ROWS, required = true),
            OpenUiProp("title", OpenUiPropType.STRING),
            viewProp(),
        ),
    ),
    OpenUiComponentSpec(
        "Trend",
        listOf(
            OpenUiProp("series", OpenUiPropType.STRINGS, required = true),
            OpenUiProp("data", OpenUiPropType.ROWS, required = true),
            OpenUiProp("title", OpenUiPropType.STRING),
            OpenUiProp("unit", OpenUiPropType.STRING),
            viewProp(),
        ),
    ),
    OpenUiComponentSpec(
        "Rank",
        listOf(
            OpenUiProp("items", OpenUiPropType.ROWS, required = true),
            OpenUiProp("title", OpenUiPropType.STRING),
            OpenUiProp("unit", OpenUiPropType.STRING),
            viewProp(),
        ),
    ),
    OpenUiComponentSpec(
        "Breakdown",
        listOf(
            OpenUiProp("items", OpenUiPropType.ROWS, required = true),
            OpenUiProp("title", OpenUiPropType.STRING),
            OpenUiProp("unit", OpenUiPropType.STRING),
            viewProp(),
        ),
    ),
    OpenUiComponentSpec(
        "Kpi",
        listOf(
            OpenUiProp("items", OpenUiPropType.ROWS, required = true),
            OpenUiProp("title", OpenUiPropType.STRING),
            viewProp(),
        ),
    ),
    OpenUiComponentSpec(
        "Table",
        listOf(
            OpenUiProp("columns", OpenUiPropType.STRINGS, required = true),
            OpenUiProp("rows", OpenUiPropType.ROWS, required = true),
            OpenUiProp("title", OpenUiPropType.STRING),
            OpenUiProp("sortable", OpenUiPropType.BOOLEAN, fallback = OpenUiValue.Bool(false)),
            OpenUiProp("filterable", OpenUiPropType.BOOLEAN, fallback = OpenUiValue.Bool(false)),
            viewProp(),
        ),
    ),
    OpenUiComponentSpec(
        "Timeline",
        listOf(
            OpenUiProp("items", OpenUiPropType.ROWS, required = true),
            OpenUiProp("title", OpenUiPropType.STRING),
            viewProp(),
        ),
    ),
    OpenUiComponentSpec(
        "Progress",
        listOf(
            OpenUiProp("items", OpenUiPropType.ROWS, required = true),
            OpenUiProp("title", OpenUiPropType.STRING),
            OpenUiProp("value", OpenUiPropType.NUMBER),
            viewProp(),
        ),
    ),
)

fun openUiComponentNames(): List<String> = OPENUI_COMPONENTS.map { it.name }

// ---------------------------------------------------------------- lexer

private sealed interface Tok {
    data class Ident(val text: String) : Tok
    data class Str(val value: String) : Tok
    data class Num(val value: Double) : Tok
    data class Punct(val text: String) : Tok
    data object Eof : Tok
}

private class OpenUiSyntaxException(message: String) : Exception(message)

private val PUNCT = listOf(
    "==", "!=", "<=", ">=", "&&", "||",
    "?", ":", ",", "(", ")", "[", "]", "=", "<", ">", "+", "-", "*", "/", "%", "!",
)

private fun tokenize(line: String): List<Tok> {
    val tokens = mutableListOf<Tok>()
    var index = 0
    while (index < line.length) {
        val char = line[index]
        if (char == ' ' || char == '\t') {
            index += 1
            continue
        }
        if (char == '"' || char == '\'') {
            val quote = char
            val value = StringBuilder()
            index += 1
            var closed = false
            while (index < line.length) {
                val next = line[index]
                if (next == '\\') {
                    val escape = line.getOrNull(index + 1) ?: break
                    value.append(
                        when (escape) {
                            'n' -> '\n'
                            't' -> '\t'
                            else -> escape
                        },
                    )
                    index += 2
                    continue
                }
                if (next == quote) {
                    index += 1
                    closed = true
                    break
                }
                value.append(next)
                index += 1
            }
            if (!closed) throw OpenUiSyntaxException("unterminated string")
            tokens += Tok.Str(value.toString())
            continue
        }
        if (char.isDigit() || (char == '.' && line.getOrNull(index + 1)?.isDigit() == true)) {
            val raw = StringBuilder()
            while (index < line.length && (line[index].isDigit() || line[index] == '.')) {
                raw.append(line[index])
                index += 1
            }
            val value = raw.toString().toDoubleOrNull()
                ?: throw OpenUiSyntaxException("bad number \"$raw\"")
            tokens += Tok.Num(value)
            continue
        }
        if (char.isLetter() || char == '_' || char == '$' || char == '@') {
            val raw = StringBuilder()
            while (index < line.length) {
                val next = line[index]
                if (next.isLetterOrDigit() || next == '_' || next == '$' || next == '@') {
                    raw.append(next)
                    index += 1
                } else {
                    break
                }
            }
            tokens += Tok.Ident(raw.toString())
            continue
        }
        val two = line.substring(index, minOf(index + 2, line.length))
        if (PUNCT.contains(two)) {
            tokens += Tok.Punct(two)
            index += 2
            continue
        }
        if (PUNCT.contains(char.toString())) {
            tokens += Tok.Punct(char.toString())
            index += 1
            continue
        }
        throw OpenUiSyntaxException("unexpected character \"$char\"")
    }
    tokens += Tok.Eof
    return tokens
}

// ---------------------------------------------------------------- parser

private class OpenUiExprParser(private val tokens: List<Tok>, private val line: Int) {
    private var index = 0

    private fun peek(offset: Int = 0): Tok = tokens[minOf(index + offset, tokens.lastIndex)]

    private fun next(): Tok {
        val token = peek()
        if (token !is Tok.Eof) index += 1
        return token
    }

    private fun accept(text: String): Boolean {
        val token = peek()
        if (token is Tok.Punct && token.text == text) {
            index += 1
            return true
        }
        return false
    }

    private fun expect(text: String) {
        if (!accept(text)) throw OpenUiSyntaxException("expected \"$text\"")
    }

    fun parse(): OpenUiExpr = parseTernary()

    private fun parseTernary(): OpenUiExpr {
        val test = parseBinary(0)
        if (!accept("?")) return test
        val then = parse()
        expect(":")
        val otherwise = parse()
        return OpenUiExpr.Ternary(test, then, otherwise)
    }

    private fun parseBinary(level: Int): OpenUiExpr {
        if (level >= LEVELS.size) return parseUnary()
        var left = parseBinary(level + 1)
        while (true) {
            val token = peek()
            if (token !is Tok.Punct || !LEVELS[level].contains(token.text)) return left
            index += 1
            val right = parseBinary(level + 1)
            left = OpenUiExpr.Binary(token.text, left, right)
        }
    }

    private fun parseUnary(): OpenUiExpr {
        val token = peek()
        if (token is Tok.Punct && (token.text == "!" || token.text == "-")) {
            index += 1
            return OpenUiExpr.Unary(token.text, parseUnary())
        }
        return parsePrimary()
    }

    private fun parsePrimary(): OpenUiExpr {
        val token = next()
        return when (token) {
            is Tok.Str -> OpenUiExpr.Literal(OpenUiValue.Str(token.value))
            is Tok.Num -> OpenUiExpr.Literal(OpenUiValue.Num(token.value))
            is Tok.Punct -> when (token.text) {
                "(" -> {
                    val inner = parse()
                    expect(")")
                    inner
                }

                "[" -> {
                    val items = mutableListOf<OpenUiExpr>()
                    if (!accept("]")) {
                        // 尾逗号合法（2026-12-13）：agent 折行写表格时习惯在
                        // 每行末尾留逗号，最后一个元素后面也常带一个。
                        while (true) {
                            items += parse()
                            if (!accept(",")) break
                            val next = peek()
                            if (next is Tok.Punct && next.text == "]") break
                        }
                        expect("]")
                    }
                    OpenUiExpr.ListExpr(items)
                }

                else -> throw OpenUiSyntaxException("unexpected \"${token.text}\"")
            }

            is Tok.Ident -> when {
                token.text == "true" -> OpenUiExpr.Literal(OpenUiValue.Bool(true))
                token.text == "false" -> OpenUiExpr.Literal(OpenUiValue.Bool(false))
                token.text == "null" -> OpenUiExpr.Literal(OpenUiValue.Null)
                token.text.startsWith("$") -> OpenUiExpr.Var(token.text.removePrefix("$"))
                token.text.startsWith("@") -> {
                    val name = token.text.removePrefix("@")
                    val args = if (accept("(")) parseArgs() else emptyList()
                    OpenUiExpr.Action(name, args, line)
                }

                accept("(") -> OpenUiExpr.Call(token.text, parseArgs(), line)
                else -> OpenUiExpr.Ref(token.text)
            }

            Tok.Eof -> throw OpenUiSyntaxException("unexpected end of expression")
        }
    }

    private fun parseArgs(): List<OpenUiArg> {
        val args = mutableListOf<OpenUiArg>()
        if (accept(")")) return args
        while (true) {
            val token = peek()
            val after = peek(1)
            if (token is Tok.Ident && after is Tok.Punct && after.text == ":") {
                index += 2
                args += OpenUiArg(token.text, parse())
            } else {
                args += OpenUiArg(null, parse())
            }
            if (!accept(",")) break
            // 尾逗号：`Table(..., )` 这类收尾不留空参数（2026-12-13）。
            val next = peek()
            if (next is Tok.Punct && next.text == ")") break
        }
        expect(")")
        return args
    }

    private companion object {
        val LEVELS: List<List<String>> = listOf(
            listOf("||"),
            listOf("&&"),
            listOf("==", "!="),
            listOf("<", "<=", ">", ">="),
            listOf("+", "-"),
            listOf("*", "/", "%"),
        )
    }
}

/**
 * Some agents hand back the program with literal `\n` instead of real line
 * breaks. Restore them when the block has no real newline at all.
 */
internal fun normaliseOpenUiSource(source: String): String {
    if (source.contains('\n')) return source
    return source
        .replace("\\r\\n", "\n")
        .replace("\\n", "\n")
        .replace("\\r", "\n")
        .replace("\\t", "\t")
}

/** Parse a whole program. Never throws; problems land in `issues`. */
fun parseOpenUi(source: String): OpenUiProgram {
    val normalised = normaliseOpenUiSource(source)
    val statements = LinkedHashMap<String, OpenUiStatement>()
    val issues = mutableListOf<OpenUiIssue>()
    if (normalised.toByteArray(Charsets.UTF_8).size > OPENUI_MAX_BYTES) {
        return OpenUiProgram(statements, listOf(OpenUiIssue("parse-failed", 0, "block exceeds size limit")))
    }
    val lines = normalised.split('\n')
    if (lines.size > OPENUI_MAX_LINES) {
        return OpenUiProgram(statements, listOf(OpenUiIssue("parse-failed", 0, "too many lines")))
    }
    // 一条语句可以跨多行（2026-12-13）：agent 习惯把表格按行折开写，
    // 严格按「一行一条」解析会把整段判失败、退回源码块。括号和引号没闭
    // 合就续到下一行，闭合了才作为一条语句交给表达式解析器。
    foldOpenUiStatements(lines).forEach statement@{ (lineNumber, line) ->
        val segments = splitOpenUiStatements(line)
        if (segments.isEmpty()) {
            issues += OpenUiIssue("parse-failed", lineNumber, "expected `name = expression`")
            return@statement
        }
        segments.forEach segment@{ segment ->
            val match = STATEMENT_PATTERN.find(segment)
            if (match == null) {
                issues += OpenUiIssue("parse-failed", lineNumber, "expected `name = expression`")
                return@segment
            }
            val name = match.groupValues[1]
            if (!IDENTIFIER.matches(name)) {
                issues += OpenUiIssue("parse-failed", lineNumber, "bad statement name \"$name\"")
                return@segment
            }
            try {
                val expr = OpenUiExprParser(tokenize(match.groupValues[2]), lineNumber).parse()
                statements[name] = OpenUiStatement(name, expr, lineNumber)
            } catch (error: Throwable) {
                issues += OpenUiIssue("parse-failed", lineNumber, error.message ?: "parse failed")
            }
        }
    }
    return OpenUiProgram(statements, issues)
}

/**
 * 把物理行折成逻辑语句（2026-12-13）：括号或引号没闭合就把下一行接上，
 * 空行跳过。行号取语句的起始行，报错定位不变。
 */
internal fun foldOpenUiStatements(lines: List<String>): List<Pair<Int, String>> {
    val out = mutableListOf<Pair<Int, String>>()
    val buffer = StringBuilder()
    var startLine = 0
    var depth = 0
    var quote: Char? = null
    lines.forEachIndexed { index, raw ->
        val line = raw.trim()
        if (buffer.isEmpty() && line.isEmpty()) return@forEachIndexed
        if (buffer.isEmpty()) {
            startLine = index + 1
            buffer.append(line)
        } else {
            buffer.append(' ').append(line)
        }
        var cursor = 0
        while (cursor < line.length) {
            val char = line[cursor]
            if (quote != null) {
                when {
                    char == '\\' -> {
                        cursor += 2
                        continue
                    }

                    char == quote -> quote = null
                }
            } else {
                when (char) {
                    '"', '\'' -> quote = char
                    '(', '[' -> depth += 1
                    ')', ']' -> if (depth > 0) depth -= 1
                }
            }
            cursor += 1
        }
        if (depth == 0 && quote == null) {
            out += startLine to buffer.toString()
            buffer.clear()
        }
    }
    // 结束时还有没闭合的尾巴：原样交出去，让表达式解析器报 location。
    if (buffer.isNotEmpty()) out += startLine to buffer.toString()
    return out
}

private val STATEMENT_PATTERN = Regex("""^([A-Za-z_$][A-Za-z0-9_$]*)\s*=([\s\S]*)$""")

/**
 * Models often collapse a program onto one line. Split at every top-level
 * `name =` boundary so a joined program still parses; strings, brackets and
 * comparisons are left alone.
 */
internal fun splitOpenUiStatements(line: String): List<String> {
    val starts = mutableListOf<Int>()
    var quote: Char? = null
    var depth = 0
    var index = 0
    while (index < line.length) {
        val char = line[index]
        if (quote != null) {
            when {
                char == '\\' -> {
                    index += 2
                    continue
                }

                char == quote -> quote = null
            }
            index += 1
            continue
        }
        when (char) {
            '"', '\'' -> quote = char
            '(', '[' -> depth += 1
            ')', ']' -> depth -= 1
            '=' -> if (depth == 0) {
                val prev = line.getOrNull(index - 1)
                val nextChar = line.getOrNull(index + 1)
                if (nextChar != '=' && prev != '=' && prev != '!' && prev != '<' && prev != '>') {
                    var cursor = index - 1
                    while (cursor >= 0 && line[cursor] == ' ') cursor -= 1
                    val end = cursor + 1
                    while (cursor >= 0 && (line[cursor].isLetterOrDigit() || line[cursor] == '_' || line[cursor] == '$')) {
                        cursor -= 1
                    }
                    val start = cursor + 1
                    if (start < end) starts += start
                }
            }
        }
        index += 1
    }
    if (starts.isEmpty()) return emptyList()
    val segments = mutableListOf<String>()
    starts.forEachIndexed { position, from ->
        val to = starts.getOrNull(position + 1) ?: line.length
        segments += line.substring(from, to).trim()
    }
    line.substring(0, starts.first()).trim().takeIf { it.isNotEmpty() }?.let { segments.add(0, it) }
    return segments
}

private val IDENTIFIER = Regex("""^\$?[A-Za-z_][A-Za-z0-9_]*$""")

// ---------------------------------------------------------------- evaluator

/** 位置参数按值的形状认领 props，避免 `Panel("标题", [...])` 把字符串塞进 children。 */
internal fun acceptsOpenUiProp(type: OpenUiPropType, value: OpenUiValue): Boolean = when (type) {
    OpenUiPropType.STRING, OpenUiPropType.TONE, OpenUiPropType.VIEW -> value is OpenUiValue.Str
    OpenUiPropType.NUMBER -> value is OpenUiValue.Num
    OpenUiPropType.BOOLEAN -> value is OpenUiValue.Bool
    OpenUiPropType.ACTION -> value is OpenUiValue.Act
    OpenUiPropType.NODES -> value is OpenUiValue.Items && (value.items.isEmpty() || value.items.all {
        it is OpenUiValue.Element || (it is OpenUiValue.Items && it.items.all { item -> item is OpenUiValue.Element })
    })
    OpenUiPropType.STRINGS -> value is OpenUiValue.Items && (value.items.isEmpty() || value.items.all { it is OpenUiValue.Str })
    OpenUiPropType.ROWS -> value is OpenUiValue.Items && (value.items.isEmpty() || value.items.all { it is OpenUiValue.Items })
}

private class OpenUiEvaluator(
    private val program: OpenUiProgram,
    private val state: MutableMap<String, OpenUiValue>,
) {
    private val issues = program.issues.toMutableList()
    private val cache = mutableMapOf<String, OpenUiValue>()
    private val resolving = mutableSetOf<String>()
    private var depth = 0

    fun run(): OpenUiEvaluation {
        val rootStatement = program.statements["root"]
        val root: OpenUiNode? = if (rootStatement != null) {
            toRootNode(evalStatement(rootStatement), rootStatement.line)
        } else {
            val fallback = program.statements.values.firstOrNull { statement ->
                val expr = statement.expr
                expr is OpenUiExpr.Call && OPENUI_COMPONENTS.any { it.name == expr.name }
            }
            if (fallback != null) {
                issues += OpenUiIssue("no-root", fallback.line, "using \"${fallback.name}\" as the entry")
                toRootNode(evalStatement(fallback), fallback.line)
            } else {
                issues += OpenUiIssue("missing-root", 0, "no `root = ...` statement")
                null
            }
        }
        return OpenUiEvaluation(root, issues, state)
    }

    private fun toRootNode(value: OpenUiValue, line: Int): OpenUiNode? = when (value) {
        is OpenUiValue.Element -> value.node
        is OpenUiValue.Items -> OpenUiNode.Panel(
            title = null,
            children = value.items.filterIsInstance<OpenUiValue.Element>()
                .map { it.node }
                .take(OPENUI_MAX_CHILDREN),
        )

        else -> {
            issues += OpenUiIssue("type-mismatch", line, "root must be a component")
            null
        }
    }

    private fun evalStatement(statement: OpenUiStatement): OpenUiValue {
        cache[statement.name]?.let { return it }
        if (!resolving.add(statement.name)) {
            issues += OpenUiIssue("unknown-ref", statement.line, "cycle at \"${statement.name}\"")
            return OpenUiValue.Null
        }
        val value = evalExpr(statement.expr)
        resolving.remove(statement.name)
        cache[statement.name] = value
        return value
    }

    private fun evalExpr(expr: OpenUiExpr): OpenUiValue {
        if (depth > OPENUI_MAX_DEPTH) {
            issues += OpenUiIssue("depth-exceeded", 0, "expression nested too deeply")
            return OpenUiValue.Null
        }
        depth += 1
        return try {
            when (expr) {
                is OpenUiExpr.Literal -> expr.value
                is OpenUiExpr.Var -> state[expr.name] ?: run {
                    issues += OpenUiIssue("unknown-ref", 0, "undeclared \$${expr.name}")
                    OpenUiValue.Null
                }

                is OpenUiExpr.Ref -> program.statements[expr.name]?.let { evalStatement(it) } ?: run {
                    issues += OpenUiIssue("unknown-ref", 0, "unknown name \"${expr.name}\"")
                    OpenUiValue.Null
                }

                is OpenUiExpr.ListExpr -> OpenUiValue.Items(expr.items.map { evalExpr(it) })
                is OpenUiExpr.Unary -> {
                    val value = evalExpr(expr.operand)
                    if (expr.op == "!") {
                        OpenUiValue.Bool(!truthy(value))
                    } else {
                        (value as? OpenUiValue.Num)?.let { OpenUiValue.Num(-it.value) } ?: OpenUiValue.Null
                    }
                }

                is OpenUiExpr.Binary -> applyBinary(expr.op, evalExpr(expr.left), evalExpr(expr.right))
                is OpenUiExpr.Ternary ->
                    if (truthy(evalExpr(expr.test))) evalExpr(expr.then) else evalExpr(expr.otherwise)

                is OpenUiExpr.Action -> resolveAction(expr)
                is OpenUiExpr.Call -> resolveCall(expr)
            }
        } finally {
            depth -= 1
        }
    }

    private fun resolveAction(expr: OpenUiExpr.Action): OpenUiValue {
        val values = expr.args.map { evalExpr(it.value) }
        val action: OpenUiAction? = when (expr.name) {
            "ToAssistant" -> {
                val message = (values.getOrNull(0) as? OpenUiValue.Str)?.value
                if (message == null) {
                    issues += OpenUiIssue("missing-required", expr.line, "@ToAssistant needs a message")
                    null
                } else {
                    OpenUiAction.Send(message, (values.getOrNull(1) as? OpenUiValue.Str)?.value)
                }
            }

            "OpenUrl" -> {
                val url = (values.getOrNull(0) as? OpenUiValue.Str)?.value
                if (url == null || !isAllowedOpenUiUrl(url)) {
                    issues += OpenUiIssue("type-mismatch", expr.line, "@OpenUrl needs an http(s) or hapi url")
                    null
                } else {
                    OpenUiAction.Open(url)
                }
            }

            "Set" -> {
                val target = expr.args.getOrNull(0)?.value as? OpenUiExpr.Var
                val value = values.getOrNull(1)
                if (target == null || value !is OpenUiValue.Str && value !is OpenUiValue.Num &&
                    value !is OpenUiValue.Bool && value != OpenUiValue.Null
                ) {
                    issues += OpenUiIssue("type-mismatch", expr.line, "@Set needs a \$variable and a literal")
                    null
                } else {
                    OpenUiAction.Set(target.name, value)
                }
            }

            "Reset" -> OpenUiAction.Reset(
                expr.args.mapNotNull { (it.value as? OpenUiExpr.Var)?.name },
            )

            else -> {
                issues += OpenUiIssue("unknown-action", expr.line, "unknown action @${expr.name}")
                null
            }
        }
        return action?.let { OpenUiValue.Act(it) } ?: OpenUiValue.Null
    }

    private fun resolveCall(expr: OpenUiExpr.Call): OpenUiValue {
        val spec = OPENUI_COMPONENTS.firstOrNull { it.name == expr.name }
        if (spec == null) {
            issues += OpenUiIssue("unknown-component", expr.line, "unknown component \"${expr.name}\"")
            return OpenUiValue.Element(OpenUiNode.Unsupported(expr.name, "unknown-component"))
        }
        val props = mutableMapOf<String, OpenUiValue>()
        val positional = expr.args.filter { it.name == null }
        val named = expr.args.filter { it.name != null }
        val values = positional.map { evalExpr(it.value) }
        val filled = mutableSetOf<String>()
        values.forEach { value ->
            val hit = spec.props.firstOrNull { it.name !in filled && acceptsOpenUiProp(it.type, value) }
            val target = hit ?: spec.props.firstOrNull { it.name !in filled }
            if (target != null) {
                props[target.name] = value
                filled += target.name
            }
        }
        named.forEach { arg ->
            val prop = spec.props.firstOrNull { it.name == arg.name }
            if (prop == null) {
                issues += OpenUiIssue("excess-args", expr.line, "\"${expr.name}\" has no prop \"${arg.name}\"")
            } else {
                props[prop.name] = evalExpr(arg.value)
            }
        }
        if (positional.size > spec.props.size) {
            issues += OpenUiIssue("excess-args", expr.line, "\"${expr.name}\" takes ${spec.props.size} arguments")
        }
        return OpenUiValue.Element(buildNode(spec, props, expr.line))
    }

    private fun buildNode(spec: OpenUiComponentSpec, props: Map<String, OpenUiValue>, line: Int): OpenUiNode {
        val missing = spec.props.filter { it.required && !props.containsKey(it.name) }
        if (missing.isNotEmpty()) {
            issues += OpenUiIssue(
                "missing-required",
                line,
                "\"${spec.name}\" needs ${missing.joinToString(", ") { it.name }}",
            )
            return OpenUiNode.Unsupported(spec.name, "missing-${missing.first().name}")
        }
        fun str(name: String): String? = (props[name] as? OpenUiValue.Str)?.value?.take(OPENUI_MAX_TEXT)

        fun num(name: String): Double? = (props[name] as? OpenUiValue.Num)?.value?.takeIf { it.isFinite() }

        fun children(): List<OpenUiNode> {
            val value = props["children"] as? OpenUiValue.Items ?: return emptyList()
            val nodes = mutableListOf<OpenUiNode>()
            for (item in value.items) {
                when (item) {
                    is OpenUiValue.Element -> nodes += item.node
                    is OpenUiValue.Items -> nodes += item.items.filterIsInstance<OpenUiValue.Element>().map { it.node }
                    else -> Unit
                }
                if (nodes.size >= OPENUI_MAX_CHILDREN) break
            }
            return nodes.take(OPENUI_MAX_CHILDREN)
        }

        fun tone(name: String, fallback: RichBlockTone? = null): RichBlockTone? =
            (props[name] as? OpenUiValue.Str)?.value?.let { parseOpenUiTone(it) } ?: fallback

        fun strings(name: String): List<String> {
            val value = props[name] as? OpenUiValue.Items ?: return emptyList()
            return value.items.mapNotNull { (it as? OpenUiValue.Str)?.value?.take(OPENUI_MAX_TEXT) }
        }

        fun cell(value: OpenUiValue?): String = when (value) {
            is OpenUiValue.Str -> value.value.take(OPENUI_MAX_TEXT)
            is OpenUiValue.Num -> if (value.value == value.value.toLong().toDouble()) {
                value.value.toLong().toString()
            } else {
                (Math.round(value.value * 100) / 100.0).toString()
            }

            is OpenUiValue.Bool -> if (value.value) "true" else "false"
            else -> ""
        }

        fun rows(name: String): List<List<String>> {
            val value = props[name] as? OpenUiValue.Items ?: return emptyList()
            return value.items.map { row ->
                when (row) {
                    is OpenUiValue.Items -> row.items.map { cell(it) }
                    else -> listOf(cell(row))
                }
            }
        }

        fun namedRows(name: String): List<OpenUiRow> {
            val value = props[name] as? OpenUiValue.Items ?: return emptyList()
            return value.items.map { row ->
                when (row) {
                    is OpenUiValue.Items -> OpenUiRow(
                        label = cell(row.items.firstOrNull()),
                        values = row.items.drop(1).map { cell(it) },
                    )

                    else -> OpenUiRow(label = cell(row))
                }
            }
        }

        fun view(kind: String): OpenUiView {
            val raw = str("view")
            val allowed = openUiViewsFor(kind)
            if (raw == null || raw == "auto") return OpenUiView.AUTO
            val parsed = parseOpenUiView(raw)
            if (parsed == null || !allowed.contains(parsed)) {
                issues += OpenUiIssue("unknown-view", line, "\"$kind\" has no view \"$raw\"")
                return OpenUiView.AUTO
            }
            return parsed
        }

        fun flag(name: String): Boolean = (props[name] as? OpenUiValue.Bool)?.value == true

        return when (spec.name) {
            "Panel" -> OpenUiNode.Panel(str("title"), children())
            "Section" -> OpenUiNode.Section(str("title"), children())
            "Row" -> OpenUiNode.RowNode((num("gap") ?: 8.0).toFloat(), children())
            "Text" -> OpenUiNode.Text(
                text = str("text") ?: "",
                style = when (str("style")) {
                    "label" -> OpenUiTextStyle.LABEL
                    "mono" -> OpenUiTextStyle.MONO
                    "lead" -> OpenUiTextStyle.LEAD
                    else -> OpenUiTextStyle.BODY
                },
                tone = tone("tone"),
            )

            "Badge" -> OpenUiNode.Badge(str("text") ?: "", tone("tone"))
            "Note" -> OpenUiNode.Note(
                title = str("title"),
                body = str("body") ?: "",
                tone = tone("tone", RichBlockTone.INFO)!!,
            )

            "Button" -> {
                val raw = props["action"]
                val action = (raw as? OpenUiValue.Act)?.action
                if (raw != null && action == null) {
                    issues += OpenUiIssue("type-mismatch", line, "Button action must be an @action")
                }
                val style = if (str("style") == "secondary") OpenUiButtonStyle.SECONDARY else OpenUiButtonStyle.PRIMARY
                OpenUiNode.Button(str("label") ?: "", style, action)
            }

            "Compare" -> OpenUiNode.Compare(str("title"), view("compare"), strings("objects"), namedRows("metrics"))
            "Trend" -> OpenUiNode.Trend(
                title = str("title"),
                view = view("trend"),
                series = strings("series"),
                data = namedRows("data"),
                unit = str("unit"),
            )

            "Rank" -> OpenUiNode.Rank(str("title"), view("rank"), namedRows("items"), str("unit"))
            "Breakdown" -> OpenUiNode.Breakdown(str("title"), view("breakdown"), namedRows("items"), str("unit"))
            "Kpi" -> OpenUiNode.Kpi(str("title"), view("kpi"), namedRows("items"))
            "Table" -> OpenUiNode.Table(
                title = str("title"),
                view = view("table"),
                columns = strings("columns"),
                rows = rows("rows"),
                sortable = flag("sortable"),
                filterable = flag("filterable"),
            )

            "Timeline" -> OpenUiNode.Timeline(str("title"), view("timeline"), namedRows("items"))
            "Progress" -> OpenUiNode.Progress(
                title = str("title"),
                view = view("progress"),
                items = namedRows("items"),
                value = num("value"),
            )

            else -> OpenUiNode.Unsupported(spec.name, "unrendered")
        }
    }

    private fun truthy(value: OpenUiValue): Boolean = when (value) {
        is OpenUiValue.Bool -> value.value
        is OpenUiValue.Null -> false
        is OpenUiValue.Items -> value.items.isNotEmpty()
        is OpenUiValue.Str -> value.value.isNotEmpty()
        is OpenUiValue.Num -> value.value != 0.0
        is OpenUiValue.Element -> true
        is OpenUiValue.Act -> true
    }

    private fun applyBinary(op: String, left: OpenUiValue, right: OpenUiValue): OpenUiValue = when (op) {
        "==" -> OpenUiValue.Bool(left == right)
        "!=" -> OpenUiValue.Bool(left != right)
        "&&" -> OpenUiValue.Bool(truthy(left) && truthy(right))
        "||" -> OpenUiValue.Bool(truthy(left) || truthy(right))
        else -> {
            val a = (left as? OpenUiValue.Num)?.value
            val b = (right as? OpenUiValue.Num)?.value
            if (a == null || b == null) OpenUiValue.Null
            else when (op) {
                "<" -> OpenUiValue.Bool(a < b)
                "<=" -> OpenUiValue.Bool(a <= b)
                ">" -> OpenUiValue.Bool(a > b)
                ">=" -> OpenUiValue.Bool(a >= b)
                "+" -> OpenUiValue.Num(a + b)
                "-" -> OpenUiValue.Num(a - b)
                "*" -> OpenUiValue.Num(a * b)
                "/" -> if (b == 0.0) OpenUiValue.Null else OpenUiValue.Num(a / b)
                "%" -> if (b == 0.0) OpenUiValue.Null else OpenUiValue.Num(a % b)
                else -> OpenUiValue.Null
            }
        }
    }
}

fun isAllowedOpenUiUrl(url: String): Boolean {
    if (url.length > OPENUI_MAX_URL) return false
    return url.startsWith("http://", true) ||
        url.startsWith("https://", true) ||
        url.startsWith("hapi://", true)
}

internal fun parseOpenUiView(value: String): OpenUiView? = when (value) {
    "table" -> OpenUiView.TABLE
    "compact" -> OpenUiView.COMPACT
    "groupedBar" -> OpenUiView.GROUPED_BAR
    "bar" -> OpenUiView.BAR
    "delta" -> OpenUiView.DELTA
    "bars" -> OpenUiView.BARS
    "line" -> OpenUiView.LINE
    "area" -> OpenUiView.AREA
    "donut" -> OpenUiView.DONUT
    "stackedBar" -> OpenUiView.STACKED_BAR
    "inline" -> OpenUiView.INLINE
    "cards" -> OpenUiView.CARDS
    "timeline" -> OpenUiView.TIMELINE
    "steps" -> OpenUiView.STEPS
    "ring" -> OpenUiView.RING
    else -> null
}

internal fun parseOpenUiStatus(value: String): OpenUiStatus? = when (value) {
    "pending" -> OpenUiStatus.PENDING
    "active" -> OpenUiStatus.ACTIVE
    "done" -> OpenUiStatus.DONE
    "error" -> OpenUiStatus.ERROR
    else -> null
}

internal fun parseOpenUiTone(value: String): RichBlockTone? = when (value.lowercase()) {
    "neutral" -> RichBlockTone.NEUTRAL
    "positive" -> RichBlockTone.POSITIVE
    "negative" -> RichBlockTone.NEGATIVE
    "info" -> RichBlockTone.INFO
    "warning" -> RichBlockTone.WARNING
    "danger" -> RichBlockTone.DANGER
    "success" -> RichBlockTone.SUCCESS
    else -> null
}

/** Default state from `$name = literal` statements. */
fun openUiInitialState(program: OpenUiProgram): MutableMap<String, OpenUiValue> {
    val state = mutableMapOf<String, OpenUiValue>()
    program.statements.forEach { (name, statement) ->
        if (name.startsWith("$")) state[name.removePrefix("$")] = literalOf(statement.expr)
    }
    return state
}

private fun literalOf(expr: OpenUiExpr): OpenUiValue = when (expr) {
    is OpenUiExpr.Literal -> expr.value
    is OpenUiExpr.Unary -> {
        val inner = (expr.operand as? OpenUiExpr.Literal)?.value
        if (expr.op == "-" && inner is OpenUiValue.Num) OpenUiValue.Num(-inner.value) else OpenUiValue.Null
    }

    // `$list = ["a", "b"]` — 列表变量要能当参数用。
    is OpenUiExpr.ListExpr -> OpenUiValue.Items(expr.items.map { literalOf(it) })
    else -> OpenUiValue.Null
}

/** Parse + evaluate in one shot. */
fun renderOpenUi(source: String, overrides: Map<String, OpenUiValue>? = null): OpenUiEvaluation {
    val program = parseOpenUi(source)
    val state = openUiInitialState(program)
    overrides?.forEach { (key, value) -> state[key] = value }
    return OpenUiEvaluator(program, state).run()
}

/**
 * 流式输出时程序只写了一半：括号、引号没配平，或停在了分隔符上。
 * 这种围栏显示「正在生成卡片」，不再闪一屏源码；真正写错的程序照旧显示源码。
 */
fun openUiLooksIncomplete(source: String): Boolean {
    var parens = 0
    var brackets = 0
    var quotes = 0
    var escaped = false
    for (ch in source) {
        if (escaped) {
            escaped = false
            continue
        }
        when (ch) {
            '\\' -> escaped = true
            '"' -> quotes++
            '(' -> if (quotes % 2 == 0) parens++
            ')' -> if (quotes % 2 == 0) parens--
            '[' -> if (quotes % 2 == 0) brackets++
            ']' -> if (quotes % 2 == 0) brackets--
        }
    }
    if (quotes % 2 != 0 || parens != 0 || brackets != 0) return true
    val tail = source.trimEnd().lastOrNull() ?: return true
    return tail in "=,([?"
}

/** 收集一张卡里可切换形态的数据组件，供「版式」菜单使用。 */
fun openUiSwitchables(root: OpenUiNode?): List<OpenUiSwitchable> {
    val result = mutableListOf<OpenUiSwitchable>()
    fun visit(node: OpenUiNode, path: String) {
        val views: List<OpenUiView> = when (node) {
            is OpenUiNode.Compare -> openUiViewsFor("compare")
            is OpenUiNode.Trend -> openUiViewsFor("trend")
            is OpenUiNode.Rank -> openUiViewsFor("rank")
            is OpenUiNode.Breakdown -> openUiViewsFor("breakdown")
            is OpenUiNode.Kpi -> openUiViewsFor("kpi")
            is OpenUiNode.Table -> openUiViewsFor("table")
            is OpenUiNode.Timeline -> openUiViewsFor("timeline")
            is OpenUiNode.Progress -> openUiViewsFor("progress")
            else -> emptyList()
        }
        if (views.isNotEmpty()) {
            val label = when (node) {
                is OpenUiNode.Compare -> node.title ?: "对比"
                is OpenUiNode.Trend -> node.title ?: "趋势"
                is OpenUiNode.Rank -> node.title ?: "排名"
                is OpenUiNode.Breakdown -> node.title ?: "构成"
                is OpenUiNode.Kpi -> node.title ?: "指标"
                is OpenUiNode.Table -> node.title ?: "表格"
                is OpenUiNode.Timeline -> node.title ?: "时间线"
                is OpenUiNode.Progress -> node.title ?: "进度"
                else -> path
            }
            val current = when (node) {
                is OpenUiNode.Compare -> node.view
                is OpenUiNode.Trend -> node.view
                is OpenUiNode.Rank -> node.view
                is OpenUiNode.Breakdown -> node.view
                is OpenUiNode.Kpi -> node.view
                is OpenUiNode.Table -> node.view
                is OpenUiNode.Timeline -> node.view
                is OpenUiNode.Progress -> node.view
                else -> OpenUiView.AUTO
            }
            result += OpenUiSwitchable(key = path, label = label, views = views, current = current)
        }
        val children = when (node) {
            is OpenUiNode.Panel -> node.children
            is OpenUiNode.Section -> node.children
            is OpenUiNode.RowNode -> node.children
            else -> emptyList()
        }
        children.forEachIndexed { index, child -> visit(child, "$path.$index") }
    }
    root?.let { visit(it, "0") }
    return result
}

/** Flat text for copy/share, so a card never copies as raw source. */
fun openUiCopyText(source: String): String {
    val root = renderOpenUi(source).root ?: return ""
    val lines = mutableListOf<String>()

    fun flat(node: OpenUiNode) {
        when (node) {
            is OpenUiNode.Panel -> {
                node.title?.let { lines += it }
                node.children.forEach { flat(it) }
            }

            is OpenUiNode.Section -> {
                node.title?.let { lines += it }
                node.children.forEach { flat(it) }
            }

            is OpenUiNode.RowNode -> node.children.forEach { flat(it) }
            is OpenUiNode.Text -> lines += node.text
            is OpenUiNode.Badge -> lines += node.text
            is OpenUiNode.Note -> lines += listOfNotNull(node.title, node.body).joinToString("：")
            is OpenUiNode.Button -> lines += node.label
            is OpenUiNode.Compare -> {
                node.title?.let { lines += it }
                lines += node.objects.joinToString(" | ")
                node.metrics.forEach { lines += (listOf(it.label) + it.values).joinToString(" | ") }
            }

            is OpenUiNode.Trend -> {
                node.title?.let { lines += it }
                node.data.forEach { lines += (listOf(it.label) + it.values).joinToString(" · ") }
            }

            is OpenUiNode.Rank -> {
                node.title?.let { lines += it }
                node.items.forEach { lines += (listOf(it.label) + it.values).joinToString(" ") }
            }

            is OpenUiNode.Breakdown -> {
                node.title?.let { lines += it }
                node.items.forEach { lines += (listOf(it.label) + it.values).joinToString(" ") }
            }

            is OpenUiNode.Kpi -> {
                node.title?.let { lines += it }
                node.items.forEach { item ->
                    lines += (listOf(item.label) + item.values).joinToString("：")
                }
            }

            is OpenUiNode.Table -> {
                node.title?.let { lines += it }
                lines += node.columns.joinToString(" | ")
                node.rows.forEach { lines += it.joinToString(" | ") }
            }

            is OpenUiNode.Timeline -> {
                node.title?.let { lines += it }
                node.items.forEach { lines += (listOf(it.label) + it.values).joinToString(" ") }
            }

            is OpenUiNode.Progress -> {
                node.title?.let { lines += it }
                node.value?.let { lines += "${it.toInt()}%" }
                node.items.forEach { lines += (listOf(it.label) + it.values).joinToString(" ") }
            }

            is OpenUiNode.Unsupported -> Unit
        }
    }
    flat(root)
    return lines.filter { it.isNotBlank() }.joinToString("\n")
}
