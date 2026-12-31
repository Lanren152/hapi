package app.hapi.companion.ui.markdown

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * hapi-block/v1 parser. The wire contract is `shared/src/richBlock.ts`; errors
 * are values so the renderer can leave the original fenced block in Markdown.
 */
const val RICH_BLOCK_VERSION: Int = 1
const val RICH_BLOCK_MAX_BYTES: Int = 32 * 1024
const val RICH_BLOCK_MAX_TEXT: Int = 500
const val RICH_BLOCK_MAX_ROWS: Int = 50
const val RICH_BLOCK_MAX_COLUMNS: Int = 8
const val RICH_BLOCK_MAX_ACTIONS: Int = 4
const val RICH_BLOCK_MAX_ID: Int = 80
const val RICH_BLOCK_MAX_PATH: Int = 1024
const val RICH_BLOCK_MAX_CHART_POINTS: Int = 12
const val RICH_BLOCK_MAX_CHART_SERIES: Int = 4
const val RICH_BLOCK_MAX_METRIC_ITEMS: Int = 6
const val RICH_BLOCK_MAX_TIMELINE_ITEMS: Int = 12
const val RICH_BLOCK_MAX_RANKING_ITEMS: Int = 10
const val RICH_BLOCK_MAX_CITATIONS: Int = 8
const val RICH_BLOCK_MAX_GALLERY_ITEMS: Int = 6
const val RICH_BLOCK_MAX_TAGS: Int = 12
const val RICH_BLOCK_MAX_COMPARISON_ROWS: Int = 8
const val RICH_BLOCK_MAX_FOOTNOTES: Int = 8
const val RICH_BLOCK_MAX_CHOICE_OPTIONS: Int = 6

sealed interface RichBlock {
    val title: String?

    data class Metric(
        override val title: String?,
        val value: String,
        val delta: String?,
        val tone: RichBlockTone?,
    ) : RichBlock

    data class Table(
        override val title: String?,
        val columns: List<RichBlockColumn>,
        val rows: List<RichBlockRow>,
        val sortable: Boolean = false,
        val filterable: Boolean = false,
    ) : RichBlock

    data class Callout(
        override val title: String?,
        val tone: RichBlockTone,
        val body: String,
    ) : RichBlock

    data class Actions(
        override val title: String?,
        val actions: List<RichBlockAction>,
    ) : RichBlock

    data class Choice(
        override val title: String?,
        val question: String,
        val options: List<RichBlockChoiceOption>,
        val freeText: Boolean,
        val freeTextLabel: String?,
    ) : RichBlock

    data class Confirm(
        override val title: String?,
        val question: String,
        val detail: String?,
        val confirmLabel: String,
        val confirmMessage: String,
        val cancelLabel: String?,
        val cancelMessage: String?,
        val danger: Boolean,
    ) : RichBlock

    data class Artifact(
        override val title: String,
        val kind: RichBlockArtifactKind,
        val summary: String?,
        val path: String,
    ) : RichBlock

    data class Chart(
        override val title: String,
        val chartType: RichBlockChartType,
        val xKey: String,
        val series: List<RichBlockChartSeries>,
        val data: List<RichBlockChartPoint>,
        val unit: String?,
        val compact: Boolean,
        val min: Double?,
        val max: Double?,
        val annotations: List<RichBlockChartAnnotation>,
    ) : RichBlock

    data class Metrics(
        override val title: String?,
        val items: List<RichBlockMetricItem>,
    ) : RichBlock

    data class Progress(
        override val title: String?,
        val percent: Double?,
        val label: String?,
        val detail: String?,
        val steps: List<RichBlockProgressStep>,
    ) : RichBlock

    data class Timeline(
        override val title: String?,
        val items: List<RichBlockTimelineItem>,
    ) : RichBlock

    data class Ranking(
        override val title: String?,
        val items: List<RichBlockRankingItem>,
        val unit: String?,
    ) : RichBlock

    data class Citations(
        override val title: String?,
        val items: List<RichBlockCitation>,
    ) : RichBlock

    data class Qr(
        override val title: String?,
        val text: String,
        val label: String?,
    ) : RichBlock

    data class Link(
        override val title: String,
        val url: String,
        val description: String?,
        val site: String?,
    ) : RichBlock

    /** A downloadable file (hub capability URL). Rendered as a native download card. */
    data class File(
        override val title: String?,
        val url: String,
        val fileName: String,
        val size: Long?,
        val description: String?,
    ) : RichBlock

    data class Source(
        override val title: String?,
        val text: String,
        val url: String?,
    ) : RichBlock

    data class Footnotes(
        override val title: String?,
        val items: List<RichBlockFootnote>,
    ) : RichBlock

    data class Gallery(
        override val title: String?,
        val items: List<RichBlockGalleryItem>,
    ) : RichBlock

    data class Tags(
        override val title: String?,
        val items: List<RichBlockTagItem>,
    ) : RichBlock

    data class Details(
        override val title: String,
        val body: String,
    ) : RichBlock

    data class Comparison(
        override val title: String?,
        val columns: List<String>,
        val rows: List<RichBlockComparisonRow>,
    ) : RichBlock
}

data class RichBlockMetricItem(
    val label: String,
    val value: String,
    val delta: String?,
    val tone: RichBlockTone?,
    val spark: List<Double>?,
)

enum class RichBlockProgressStatus {
    PENDING,
    ACTIVE,
    DONE,
    ERROR,
}

data class RichBlockProgressStep(
    val label: String,
    val status: RichBlockProgressStatus,
)

data class RichBlockTimelineItem(
    val time: String?,
    val title: String,
    val body: String?,
    val tone: RichBlockTone?,
)

data class RichBlockRankingItem(
    val label: String,
    val value: String,
    val delta: String?,
    val tone: RichBlockTone?,
)

data class RichBlockCitation(
    val title: String,
    val url: String?,
    val snippet: String?,
)

data class RichBlockFootnote(
    val text: String,
    val url: String?,
)

data class RichBlockGalleryItem(
    val url: String,
    val alt: String?,
    val caption: String?,
)

data class RichBlockTagItem(
    val label: String,
    val tone: RichBlockTone?,
)

data class RichBlockComparisonRow(
    val label: String,
    val values: List<String>,
)

enum class RichBlockChartType {
    BAR,
    LINE,
    PIE,
    DONUT,
    AREA,
    STACKED_BAR,
    SCATTER,
    HEATMAP,
    GAUGE,
}

enum class RichBlockChartTone {
    PRIMARY,
    DANGER,
    NEUTRAL,
}

data class RichBlockChartSeries(
    val key: String,
    val label: String,
    val tone: RichBlockChartTone = RichBlockChartTone.PRIMARY,
)

data class RichBlockChartPoint(
    val x: String,
    val values: Map<String, Double?>,
)

data class RichBlockChartAnnotation(
    val x: String,
    val label: String,
)

enum class RichBlockArtifactKind {
    MARKDOWN,
    TEXT,
    HTML,
}

enum class RichBlockTone {
    NEUTRAL,
    POSITIVE,
    NEGATIVE,
    INFO,
    WARNING,
    DANGER,
    SUCCESS,
}

enum class RichBlockAlign {
    LEFT,
    CENTER,
    RIGHT,
}

enum class RichBlockActionStyle {
    DEFAULT,
    PRIMARY,
    DANGER,
}

data class RichBlockColumn(
    val key: String,
    val label: String,
    val align: RichBlockAlign = RichBlockAlign.LEFT,
)

data class RichBlockRow(val cells: Map<String, String>)

data class RichBlockChoiceOption(
    val id: String,
    val label: String,
    val message: String,
    val description: String?,
    val style: RichBlockActionStyle,
)

data class RichBlockAction(
    val id: String,
    val label: String,
    val message: String,
    val style: RichBlockActionStyle = RichBlockActionStyle.DEFAULT,
)

sealed interface RichBlockParseResult {
    data class Success(val block: RichBlock) : RichBlockParseResult

    data class Failure(val reason: String) : RichBlockParseResult
}

sealed interface RichBlockDocumentPart {
    data class Markdown(val text: String) : RichBlockDocumentPart

    data class Rich(val block: RichBlock, val raw: String) : RichBlockDocumentPart

    /** openui/v0.1 program, rendered by OpenUiBlockView. */
    data class Ui(val source: String, val raw: String) : RichBlockDocumentPart
}

/** Parse one fenced hapi-block body. Never throws on malformed input. */
fun parseRichBlock(raw: String): RichBlockParseResult {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return RichBlockParseResult.Failure("empty block")
    if (trimmed.toByteArray(Charsets.UTF_8).size > RICH_BLOCK_MAX_BYTES) {
        return RichBlockParseResult.Failure("block exceeds size limit")
    }
    return try {
        val root = Json.parseToJsonElement(trimmed) as? JsonObject
            ?: return RichBlockParseResult.Failure("block must be an object")
        RichBlockParseResult.Success(parseObject(root))
    } catch (error: RichBlockInvalid) {
        RichBlockParseResult.Failure(error.message ?: "invalid block")
    } catch (error: Throwable) {
        // Malformed/deep JSON must degrade to CodeBlock, never take the app down.
        RichBlockParseResult.Failure(error.message ?: "invalid JSON")
    }
}

/**
 * 围栏 → 合同块，容忍写歪的语言标签（2026-12-09）。
 *
 * `hapi-block` 是合同写法；`json` 和不带语言的围栏只要内容真能过合同也照
 * 渲染——经代理的 DeepSeek 系模型常把块包成 ```json。普通 JSON 示例缺
 * `v`/`type` 字段，解析失败，照旧显示代码。
 */
fun parseRichBlockFence(language: String?, code: String): RichBlockParseResult.Success? {
    val lang = language?.trim()?.lowercase().orEmpty()
    if (lang.isNotEmpty() && lang != "hapi-block" && lang != "json") return null
    return parseRichBlock(code) as? RichBlockParseResult.Success
}

/**
 * Split assistant Markdown into ordinary Markdown sections and valid rich
 * sections. Invalid/oversized/unknown blocks stay in a Markdown section, so the
 * existing Markdown pipeline renders them as ordinary fenced code blocks.
 * A fence without a closing line stays Markdown too.
 */
/** Human-readable text for copy/share; strips raw hapi-block JSON and image markup. */
fun richBlockCopyText(text: String): String {
    val pieces = splitRichBlockMarkdown(text).map { part ->
        when (part) {
            is RichBlockDocumentPart.Markdown -> stripMarkdownImages(part.text)
            is RichBlockDocumentPart.Rich -> richBlockSummary(part.block).let { if (it.isEmpty()) "" else "$it\n" }
            is RichBlockDocumentPart.Ui -> openUiCopyText(part.source).let { if (it.isEmpty()) "" else "$it\n" }
        }
    }
    return normalizeCopySpacing(pieces.joinToString(""))
}

private fun richBlockSummary(block: RichBlock): String = when (block) {
    is RichBlock.Metric -> listOfNotNull(
        block.title,
        block.value,
        block.delta,
    ).joinToString(" · ")
    is RichBlock.Table -> buildString {
        block.title?.let { append(it).append('\n') }
        append(block.columns.joinToString(" | ") { it.label })
        block.rows.forEach { row ->
            append('\n')
            append(block.columns.joinToString(" | ") { row.cells[it.key].orEmpty() })
        }
    }
    is RichBlock.Callout -> listOfNotNull(block.title, block.body).joinToString("：")
    is RichBlock.Actions -> listOfNotNull(
        block.title,
        block.actions.joinToString(" / ") { it.label },
    ).joinToString("：")
    is RichBlock.Choice -> listOfNotNull(
        block.title,
        block.question,
        block.options.joinToString(" / ") { it.label },
    ).joinToString("：")
    is RichBlock.Confirm -> listOfNotNull(
        block.title,
        block.question,
        block.detail,
        (block.cancelLabel ?: "取消") + " / " + block.confirmLabel,
    ).joinToString("：")
    is RichBlock.Artifact -> listOfNotNull(
        block.title,
        block.summary,
        block.path,
    ).joinToString(" · ")
    is RichBlock.Chart -> buildString {
        append(block.title)
        block.data.forEach { point ->
            append('\n').append(point.x)
            block.series.forEach { series ->
                point.values[series.key]?.let { value ->
                    append(" · ").append(series.label).append(' ').append(formatChartNumber(value))
                    block.unit?.let { append(it) }
                }
            }
        }
    }
    is RichBlock.Metrics -> buildString {
        block.title?.let { append(it).append('\n') }
        block.items.forEach { item ->
            append(item.label).append("：").append(item.value)
            item.delta?.let { append("（").append(it).append("）") }
            append('\n')
        }
    }.trimEnd()
    is RichBlock.Progress -> buildString {
        block.title?.let { append(it).append("：") }
        append(block.percent?.let { "$it%" } ?: block.label.orEmpty())
        block.detail?.let { append(" · ").append(it) }
        if (block.steps.isNotEmpty()) {
            append('\n')
            append(block.steps.joinToString("\n") { "${it.status.name.lowercase()} ${it.label}" })
        }
    }
    is RichBlock.Timeline -> buildString {
        block.title?.let { append(it).append('\n') }
        block.items.forEach { item ->
            item.time?.let { append(it).append(' ') }
            append(item.title)
            item.body?.let { append("：").append(it) }
            append('\n')
        }
    }.trimEnd()
    is RichBlock.Ranking -> buildString {
        block.title?.let { append(it).append('\n') }
        block.items.forEachIndexed { index, item ->
            append(index + 1).append(". ").append(item.label).append(' ').append(item.value)
            block.unit?.let { append(it) }
            item.delta?.let { append("（").append(it).append("）") }
            append('\n')
        }
    }.trimEnd()
    is RichBlock.Citations -> buildString {
        block.title?.let { append(it).append('\n') }
        block.items.forEachIndexed { index, item ->
            append(index + 1).append(". ").append(item.title)
            item.url?.let { append(" ").append(it) }
            append('\n')
        }
    }.trimEnd()
    is RichBlock.Source -> listOfNotNull(block.title, block.text, block.url).joinToString("：")
    is RichBlock.Qr -> listOfNotNull(block.title, block.label, block.text).joinToString("：")
    is RichBlock.Link -> listOfNotNull(block.title, block.site, block.url).joinToString(" · ")
    is RichBlock.File -> listOfNotNull(block.title, block.fileName, block.description).joinToString(" · ")
    is RichBlock.Footnotes -> buildString {
        block.title?.let { append(it).append('\n') }
        block.items.forEachIndexed { index, item ->
            append(index + 1).append(". ").append(item.text)
            item.url?.let { append(" ").append(it) }
            append('\n')
        }
    }.trimEnd()
    is RichBlock.Gallery -> ""
    is RichBlock.Tags -> listOfNotNull(
        block.title,
        block.items.joinToString(" / ") { it.label },
    ).joinToString("：")
    is RichBlock.Details -> listOf(block.title, block.body).joinToString("：")
    is RichBlock.Comparison -> buildString {
        block.title?.let { append(it).append('\n') }
        append(block.columns.joinToString(" | "))
        block.rows.forEach { row ->
            append('\n').append(row.label).append(" | ").append(row.values.joinToString(" | "))
        }
    }
}

private fun formatChartNumber(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else "%.1f".format(value)

fun splitRichBlockMarkdown(text: String): List<RichBlockDocumentPart> {
    val lines = text.split('\n')
    val parts = mutableListOf<RichBlockDocumentPart>()
    val markdown = StringBuilder()
    var index = 0

    fun flushMarkdown() {
        if (markdown.isNotEmpty()) {
            parts += RichBlockDocumentPart.Markdown(markdown.toString())
            markdown.clear()
        }
    }

    fun appendLine(line: String, hasFollowingLine: Boolean) {
        markdown.append(line)
        if (hasFollowingLine) markdown.append('\n')
    }

    while (index < lines.size) {
        val line = lines[index]
        val opening = openingFence(line)
        if (opening != null) {
            var closing = index + 1
            while (closing < lines.size && !isClosingFence(lines[closing], opening)) closing++
            if (closing < lines.size) {
                val rawFence = lines.subList(index, closing + 1).joinToString("\n")
                if (opening.hapiBlock || opening.richCandidate) {
                    val body = lines.subList(index + 1, closing).joinToString("\n")
                    when (val parsed = parseRichBlock(body)) {
                        is RichBlockParseResult.Success -> {
                            flushMarkdown()
                            parts += RichBlockDocumentPart.Rich(
                                block = parsed.block,
                                raw = rawFence,
                            )
                            index = closing + 1
                            continue
                        }

                        is RichBlockParseResult.Failure -> Unit
                    }
                }
                if (opening.openUi) {
                    val body = lines.subList(index + 1, closing).joinToString("\n")
                    // Only take the fence when it yields a drawable tree; a broken
                    // program stays visible as a code block instead of a blank gap.
                    val preview = renderOpenUi(body)
                    if (preview.root != null) {
                        flushMarkdown()
                        parts += RichBlockDocumentPart.Ui(source = body, raw = rawFence)
                        index = closing + 1
                        continue
                    }
                }
                // Ordinary fences, and invalid hapi-block fences, stay Markdown.
                // Consuming the whole fence also prevents a nested hapi-block
                // line inside a normal code sample from being interpreted.
                appendLine(rawFence, hasFollowingLine = closing < lines.lastIndex)
                index = closing + 1
                continue
            }
        }
        appendLine(line, hasFollowingLine = index < lines.lastIndex)
        index++
    }
    flushMarkdown()
    return parts.ifEmpty { listOf(RichBlockDocumentPart.Markdown(text)) }
}

private data class Fence(
    val char: Char,
    val length: Int,
    val hapiBlock: Boolean,
    val openUi: Boolean,
    /**
     * `json` 或空语言围栏：经代理的模型常把合同块包在 ```json 里，甚至不写
     * 语言。内容真的过合同才转卡片；普通 JSON 示例解析失败，照旧显示代码。
     */
    val richCandidate: Boolean,
)

private val OPENING_FENCE = Regex("""^ {0,3}(`{3,}|~{3,})(.*)$""")
private val CLOSING_FENCE = Regex("""^ {0,3}(`{3,}|~{3,})[ \t]*$""")

private const val IMAGE_MARKER = '\u0000'
private val IMAGE_GAP = Regex("[ \\t]*\u0000(?:[ \\t]*\u0000)*[ \\t]*")
private val IMAGE_REFERENCE_DEFINITION = Regex("""^ {0,3}\[([^\]]+)\]:""")
private val HTML_IMAGE_OPEN = Regex("""^<img(?=[\s/>])""", RegexOption.IGNORE_CASE)
private val CJK_CHAR = Regex("[\\u3400-\\u9fff\\u3040-\\u30ff\\uac00-\\ud7af]")
private val CLOSING_PUNCTUATION = Regex("""^[，。；：！？、,.;:!?)\]}>》」』】]""")
private val OPENING_PUNCTUATION = Regex("""[（(\[【《「『<]$""")
private val IMAGE_ONLY_PREFIX = Regex("""^\s*(?:>\s*)*(?:(?:[-*+]|\d+[.)])\s*)?$""")
private val WHITESPACE_RUN = Regex("""\s+""")

private data class ParsedMarkdownImage(val end: Int, val referenceLabel: String? = null)

private data class StrippedLine(
    val text: String,
    val referenceLabels: List<String>,
    val changed: Boolean,
)

private data class ImageScanEntry(
    val text: String,
    val imageOnly: Boolean,
    val referenceDefinition: String?,
)

private fun normalizeReferenceLabel(label: String): String =
    label.trim().replace(WHITESPACE_RUN, " ").lowercase()

private fun parseParenthesizedEnd(line: String, openParen: Int): Int {
    var cursor = openParen + 1
    var parens = 1
    var quote: Char? = null
    while (cursor < line.length) {
        val char = line[cursor]
        if (char == '\\') {
            cursor += 2
            continue
        }
        if (quote != null) {
            if (char == quote) quote = null
        } else if (char == '"' || char == '\'') {
            quote = char
        } else if (char == '(') {
            parens += 1
        } else if (char == ')') {
            parens -= 1
            if (parens == 0) return cursor + 1
        }
        cursor += 1
    }
    return -1
}

private fun findClosingBackticks(line: String, from: Int, runLength: Int): Int {
    var index = from
    while (index < line.length) {
        if (line[index] != '`') {
            index += 1
            continue
        }
        var length = 1
        while (line.getOrNull(index + length) == '`') length += 1
        if (length == runLength) return index
        index += length
    }
    return -1
}

private fun parseMarkdownImageAt(line: String, start: Int): ParsedMarkdownImage? {
    // line[start] == '!' && line[start + 1] == '['
    var index = start + 2
    var depth = 1
    while (index < line.length) {
        val char = line[index]
        if (char == '\\') {
            index += 2
            continue
        }
        if (char == '[') depth += 1
        if (char == ']') {
            depth -= 1
            if (depth == 0) break
        }
        index += 1
    }
    if (depth != 0) return null
    val alt = line.substring(start + 2, index)
    val next = line.getOrNull(index + 1)
    if (next == '(') {
        val end = parseParenthesizedEnd(line, index + 1)
        return if (end == -1) null else ParsedMarkdownImage(end)
    }
    if (next == '[') {
        var cursor = index + 2
        while (cursor < line.length) {
            val char = line[cursor]
            if (char == '\\') {
                cursor += 2
                continue
            }
            if (char == ']') {
                val reference = line.substring(index + 2, cursor).trim()
                return ParsedMarkdownImage(cursor + 1, reference.ifEmpty { alt })
            }
            cursor += 1
        }
        return null
    }
    return null
}

private fun findHtmlTagEnd(line: String, start: Int): Int {
    var index = start + 1
    var quote: Char? = null
    while (index < line.length) {
        val char = line[index]
        if (quote != null) {
            if (char == quote) quote = null
        } else if (char == '"' || char == '\'') {
            quote = char
        } else if (char == '>') {
            return index + 1
        }
        index += 1
    }
    return -1
}

private fun tidyImageMarkers(line: String): String {
    val tidied = IMAGE_GAP.replace(line) { match ->
        val range = match.range
        val before = line.getOrNull(range.first - 1)
        val after = line.getOrNull(range.last + 1)
        if (before == null || after == null || before.isWhitespace() || after.isWhitespace()) {
            ""
        } else if (CLOSING_PUNCTUATION.containsMatchIn(after.toString()) ||
            OPENING_PUNCTUATION.containsMatchIn(before.toString())
        ) {
            ""
        } else if (CJK_CHAR.containsMatchIn(before.toString()) && CJK_CHAR.containsMatchIn(after.toString())) {
            ""
        } else {
            " "
        }
    }
    return tidied.trimEnd()
}

private fun stripImagesFromLine(line: String): StrippedLine {
    val referenceLabels = mutableListOf<String>()
    val output = StringBuilder()
    var changed = false
    var index = 0
    while (index < line.length) {
        val char = line[index]
        if (char == '\\' && index + 1 < line.length) {
            output.append(line[index]).append(line[index + 1])
            index += 2
            continue
        }
        if (char == '`') {
            var runLength = 1
            while (line.getOrNull(index + runLength) == '`') runLength += 1
            val closing = findClosingBackticks(line, index + runLength, runLength)
            if (closing == -1) {
                output.append(line.substring(index, index + runLength))
                index += runLength
            } else {
                output.append(line.substring(index, closing + runLength))
                index = closing + runLength
            }
            continue
        }
        // Linked image: [![alt](src)](href) or [![alt][ref]][link]
        if (char == '[' && line.getOrNull(index + 1) == '!' && line.getOrNull(index + 2) == '[') {
            val image = parseMarkdownImageAt(line, index + 1)
            if (image != null && line.getOrNull(image.end) == ']') {
                val after = image.end + 1
                var linkEnd = -1
                if (line.getOrNull(after) == '(') {
                    val end = parseParenthesizedEnd(line, after)
                    if (end != -1) linkEnd = end
                } else if (line.getOrNull(after) == '[') {
                    var cursor = after + 1
                    while (cursor < line.length) {
                        val linkChar = line[cursor]
                        if (linkChar == '\\') {
                            cursor += 2
                            continue
                        }
                        if (linkChar == ']') {
                            linkEnd = cursor + 1
                            break
                        }
                        cursor += 1
                    }
                }
                if (linkEnd != -1) {
                    changed = true
                    image.referenceLabel?.let { referenceLabels += it }
                    output.append(IMAGE_MARKER)
                    index = linkEnd
                    continue
                }
            }
        }
        if (char == '!' && line.getOrNull(index + 1) == '[') {
            val image = parseMarkdownImageAt(line, index)
            if (image != null) {
                changed = true
                image.referenceLabel?.let { referenceLabels += it }
                output.append(IMAGE_MARKER)
                index = image.end
                continue
            }
        }
        if (char == '<' && HTML_IMAGE_OPEN.containsMatchIn(line.substring(index))) {
            val end = findHtmlTagEnd(line, index)
            if (end != -1) {
                changed = true
                output.append(IMAGE_MARKER)
                index = end
                continue
            }
        }
        output.append(char)
        index += 1
    }
    if (!changed) return StrippedLine(line, referenceLabels, false)
    return StrippedLine(tidyImageMarkers(output.toString()), referenceLabels, true)
}

/**
 * Drop Markdown image syntax and HTML `<img>` tags from copy text, while
 * leaving fenced code blocks and inline code spans untouched.
 */
private fun stripMarkdownImages(text: String): String {
    val entries = mutableListOf<ImageScanEntry>()
    val imageReferenceLabels = mutableSetOf<String>()
    var fence: Fence? = null
    for (rawLine in text.split('\n')) {
        val line = rawLine.trimEnd('\r')
        if (fence != null) {
            entries += ImageScanEntry(line, false, null)
            if (isClosingFence(line, fence)) fence = null
            continue
        }
        val opening = openingFence(line)
        if (opening != null) {
            fence = opening
            entries += ImageScanEntry(line, false, null)
            continue
        }
        val stripped = stripImagesFromLine(line)
        for (label in stripped.referenceLabels) {
            val normalized = normalizeReferenceLabel(label)
            if (normalized.isNotEmpty()) imageReferenceLabels += normalized
        }
        val definition = IMAGE_REFERENCE_DEFINITION.find(stripped.text)?.groupValues?.get(1)
        entries += ImageScanEntry(
            text = stripped.text,
            imageOnly = stripped.changed && IMAGE_ONLY_PREFIX.matches(stripped.text),
            referenceDefinition = definition,
        )
    }
    val kept = mutableListOf<String>()
    for (entry in entries) {
        if (entry.imageOnly) continue
        if (entry.referenceDefinition != null &&
            normalizeReferenceLabel(entry.referenceDefinition) in imageReferenceLabels
        ) {
            continue
        }
        kept += entry.text
    }
    return kept.joinToString("\n")
}

/** Collapse blank-line runs outside code fences and trim outer blank lines. */
private fun normalizeCopySpacing(text: String): String {
    val output = mutableListOf<String>()
    var fence: Fence? = null
    for (rawLine in text.split('\n')) {
        val line = rawLine.trimEnd('\r')
        if (fence != null) {
            output += line
            if (isClosingFence(line, fence)) fence = null
            continue
        }
        val opening = openingFence(line)
        if (opening != null) {
            fence = opening
            output += line
            continue
        }
        if (line.trim().isEmpty()) {
            if (output.isEmpty() || output.last().trim().isEmpty()) continue
            output += ""
            continue
        }
        output += line
    }
    return output.joinToString("\n").trim()
}

private fun openingFence(line: String): Fence? {
    val match = OPENING_FENCE.matchEntire(line.trimEnd('\r')) ?: return null
    val run = match.groupValues[1]
    val info = match.groupValues[2].trim()
    val language = info.substringBefore(' ').substringBefore('\t').lowercase()
    return Fence(
        char = run.first(),
        length = run.length,
        hapiBlock = language == "hapi-block",
        openUi = language == "openui",
        richCandidate = language.isEmpty() || language == "json",
    )
}

private fun isClosingFence(line: String, opening: Fence): Boolean {
    val match = CLOSING_FENCE.matchEntire(line.trimEnd('\r')) ?: return false
    val run = match.groupValues[1]
    return run.first() == opening.char && run.length >= opening.length
}

private fun parseObject(root: JsonObject): RichBlock {
    val version = root["v"] as? JsonPrimitive
        ?: fail("missing v")
    if (version.isString || version.content.toDoubleOrNull() != RICH_BLOCK_VERSION.toDouble()) {
        fail("unsupported version")
    }
    val type = root.requiredString("type", max = RICH_BLOCK_MAX_ID)
    return when (type) {
        "metric" -> parseMetric(root)
        "metrics" -> parseMetrics(root)
        "progress" -> parseProgress(root)
        "timeline" -> parseTimeline(root)
        "ranking" -> parseRanking(root)
        "table" -> parseTable(root)
        "callout" -> parseCallout(root)
        "actions" -> parseActions(root)
        "choice" -> parseChoice(root)
        "confirm" -> parseConfirm(root)
        "citations" -> parseCitations(root)
        "qr" -> parseQr(root)
        "link" -> parseLink(root)
        "file" -> parseFile(root)
        "source" -> parseSource(root)
        "footnotes" -> parseFootnotes(root)
        "gallery" -> parseGallery(root)
        "tags" -> parseTags(root)
        "details" -> parseDetails(root)
        "comparison" -> parseComparison(root)
        "chart" -> parseChart(root)
        "artifact" -> parseArtifact(root)
        else -> fail("unknown type $type")
    }
}

private fun parseMetric(root: JsonObject): RichBlock.Metric {
    root.rejectUnknown(setOf("v", "type", "title", "value", "delta", "tone"))
    return RichBlock.Metric(
        title = root.optionalText("title"),
        value = root.requiredString("value", max = RICH_BLOCK_MAX_TEXT),
        delta = root.optionalText("delta"),
        tone = root.optionalTone("tone"),
    )
}

private fun parseMetrics(root: JsonObject): RichBlock.Metrics {
    root.rejectUnknown(setOf("v", "type", "title", "items"))
    val elements = root["items"] as? JsonArray ?: fail("items must be an array")
    if (elements.size !in 1..RICH_BLOCK_MAX_METRIC_ITEMS) fail("items out of range")
    val items = elements.map { element ->
        val item = element as? JsonObject ?: fail("metric item must be an object")
        item.rejectUnknown(setOf("label", "value", "delta", "tone", "spark"))
        val sparkElements = (item["spark"] as? JsonArray)
        if (sparkElements != null && sparkElements.size !in 2..12) fail("spark out of range")
        val spark = sparkElements?.map { value ->
            val primitive = value as? JsonPrimitive ?: fail("spark value must be a number")
            if (primitive.isString) fail("spark value must be a number")
            primitive.content.toDoubleOrNull() ?: fail("spark value must be a number")
        }
        RichBlockMetricItem(
            label = item.requiredString("label", max = 120),
            value = item.requiredString("value", max = RICH_BLOCK_MAX_TEXT),
            delta = item.optionalText("delta"),
            tone = item.optionalTone("tone"),
            spark = spark,
        )
    }
    return RichBlock.Metrics(title = root.optionalText("title"), items = items)
}

private fun parseProgress(root: JsonObject): RichBlock.Progress {
    root.rejectUnknown(setOf("v", "type", "title", "percent", "label", "detail", "steps"))
    val percent = root.optionalNumber("percent", 0.0, 100.0)
    val stepElements = (root["steps"] as? JsonArray).orEmpty()
    if (stepElements.size > 8) fail("steps out of range")
    val steps = stepElements.map { element ->
        val step = element as? JsonObject ?: fail("step must be an object")
        step.rejectUnknown(setOf("label", "status"))
        RichBlockProgressStep(
            label = step.requiredString("label", max = 200),
            status = when (step.requiredString("status", max = RICH_BLOCK_MAX_ID)) {
                "pending" -> RichBlockProgressStatus.PENDING
                "active" -> RichBlockProgressStatus.ACTIVE
                "done" -> RichBlockProgressStatus.DONE
                "error" -> RichBlockProgressStatus.ERROR
                else -> fail("status must be pending, active, done or error")
            },
        )
    }
    if (percent == null && steps.isEmpty()) fail("progress needs percent or steps")
    return RichBlock.Progress(
        title = root.optionalText("title"),
        percent = percent,
        label = root.optionalText("label"),
        detail = root.optionalText("detail"),
        steps = steps,
    )
}

private fun parseTimeline(root: JsonObject): RichBlock.Timeline {
    root.rejectUnknown(setOf("v", "type", "title", "items"))
    val elements = root["items"] as? JsonArray ?: fail("items must be an array")
    if (elements.size !in 1..RICH_BLOCK_MAX_TIMELINE_ITEMS) fail("items out of range")
    val items = elements.map { element ->
        val item = element as? JsonObject ?: fail("timeline item must be an object")
        item.rejectUnknown(setOf("time", "title", "body", "tone"))
        RichBlockTimelineItem(
            time = item.optionalText("time", max = 80),
            title = item.requiredString("title", max = 200),
            body = item.optionalText("body"),
            tone = item.optionalTone("tone"),
        )
    }
    return RichBlock.Timeline(title = root.optionalText("title"), items = items)
}

private fun parseRanking(root: JsonObject): RichBlock.Ranking {
    root.rejectUnknown(setOf("v", "type", "title", "items", "unit"))
    val elements = root["items"] as? JsonArray ?: fail("items must be an array")
    if (elements.size !in 1..RICH_BLOCK_MAX_RANKING_ITEMS) fail("items out of range")
    val items = elements.map { element ->
        val item = element as? JsonObject ?: fail("ranking item must be an object")
        item.rejectUnknown(setOf("label", "value", "delta", "tone"))
        RichBlockRankingItem(
            label = item.requiredString("label", max = 200),
            value = item.requiredString("value", max = RICH_BLOCK_MAX_TEXT),
            delta = item.optionalText("delta"),
            tone = item.optionalTone("tone"),
        )
    }
    return RichBlock.Ranking(
        title = root.optionalText("title"),
        items = items,
        unit = root.optionalText("unit", max = 20),
    )
}

private fun parseCitations(root: JsonObject): RichBlock.Citations {
    root.rejectUnknown(setOf("v", "type", "title", "items"))
    val elements = root["items"] as? JsonArray ?: fail("items must be an array")
    if (elements.size !in 1..RICH_BLOCK_MAX_CITATIONS) fail("items out of range")
    val items = elements.map { element ->
        val item = element as? JsonObject ?: fail("citation must be an object")
        item.rejectUnknown(setOf("title", "url", "snippet"))
        val url = item.optionalText("url", max = 2048)
        if (url != null && !url.startsWith("https://")) fail("citation url must be https")
        RichBlockCitation(
            title = item.requiredString("title", max = 200),
            url = url,
            snippet = item.optionalText("snippet"),
        )
    }
    return RichBlock.Citations(title = root.optionalText("title"), items = items)
}

private fun parseQr(root: JsonObject): RichBlock.Qr {
    root.rejectUnknown(setOf("v", "type", "title", "text", "label"))
    return RichBlock.Qr(
        title = root.optionalText("title"),
        text = root.requiredString("text", max = 2000),
        label = root.optionalText("label", max = 200),
    )
}

/** Hub download cards ride Loopback/LAN/Tailscale over http; public links stay https. */
private val privateHttpHost = Regex(
    "^(localhost|127(?:\\.\\d{1,3}){3}|10(?:\\.\\d{1,3}){3}|192\\.168(?:\\.\\d{1,3}){2}|172\\.(?:1[6-9]|2\\d|3[01])(?:\\.\\d{1,3}){2}|100\\.(?:6[4-9]|[7-9]\\d|1[01]\\d|12[0-7])(?:\\.\\d{1,3}){2})$",
    RegexOption.IGNORE_CASE,
)

private fun isAllowedLinkUrl(url: String): Boolean {
    if (url.startsWith("https://")) return true
    if (!url.startsWith("http://")) return false
    val authority = url.removePrefix("http://").substringBefore('/').substringBefore('?').substringBefore('#')
    val host = authority.substringBeforeLast(':', authority)
    return privateHttpHost.matches(host)
}

private fun parseLink(root: JsonObject): RichBlock.Link {
    root.rejectUnknown(setOf("v", "type", "title", "url", "description", "site"))
    val url = root.requiredString("url", max = 2048)
    if (!isAllowedLinkUrl(url)) fail("link url must be https or a private http address")
    return RichBlock.Link(
        title = root.requiredString("title", max = 200),
        url = url,
        description = root.optionalText("description"),
        site = root.optionalText("site", max = 80),
    )
}

private fun parseFile(root: JsonObject): RichBlock.File {
    root.rejectUnknown(setOf("v", "type", "title", "url", "fileName", "size", "description"))
    val url = root.requiredString("url", max = 2048)
    if (!isAllowedLinkUrl(url)) fail("file url must be https or a private http address")
    return RichBlock.File(
        title = root.optionalText("title", max = 200),
        url = url,
        fileName = root.requiredString("fileName", max = 200),
        size = root.optionalNumber("size", min = 0.0, max = 1.0e15)?.toLong(),
        description = root.optionalText("description"),
    )
}

private fun parseSource(root: JsonObject): RichBlock.Source {
    root.rejectUnknown(setOf("v", "type", "title", "text", "url"))
    val url = root.optionalText("url", max = 2048)
    if (url != null && !url.startsWith("https://")) fail("source url must be https")
    return RichBlock.Source(
        title = root.optionalText("title"),
        text = root.requiredString("text", max = RICH_BLOCK_MAX_TEXT),
        url = url,
    )
}

private fun parseFootnotes(root: JsonObject): RichBlock.Footnotes {
    root.rejectUnknown(setOf("v", "type", "title", "items"))
    val elements = root["items"] as? JsonArray ?: fail("items must be an array")
    if (elements.size !in 1..RICH_BLOCK_MAX_FOOTNOTES) fail("items out of range")
    val items = elements.map { element ->
        val item = element as? JsonObject ?: fail("footnote must be an object")
        item.rejectUnknown(setOf("text", "url"))
        val url = item.optionalText("url", max = 2048)
        if (url != null && !url.startsWith("https://")) fail("footnote url must be https")
        RichBlockFootnote(
            text = item.requiredString("text", max = RICH_BLOCK_MAX_TEXT),
            url = url,
        )
    }
    return RichBlock.Footnotes(title = root.optionalText("title"), items = items)
}

private fun parseGallery(root: JsonObject): RichBlock.Gallery {
    root.rejectUnknown(setOf("v", "type", "title", "items"))
    val elements = root["items"] as? JsonArray ?: fail("items must be an array")
    if (elements.size !in 1..RICH_BLOCK_MAX_GALLERY_ITEMS) fail("items out of range")
    val items = elements.map { element ->
        val item = element as? JsonObject ?: fail("gallery item must be an object")
        item.rejectUnknown(setOf("url", "alt", "caption"))
        val url = item.requiredString("url", max = 2048)
        if (!GALLERY_URL.matches(url)) fail("gallery image must be https or a bitmap data URL")
        RichBlockGalleryItem(
            url = url,
            alt = item.optionalText("alt", max = 200),
            caption = item.optionalText("caption"),
        )
    }
    return RichBlock.Gallery(title = root.optionalText("title"), items = items)
}

private fun parseTags(root: JsonObject): RichBlock.Tags {
    root.rejectUnknown(setOf("v", "type", "title", "items"))
    val elements = root["items"] as? JsonArray ?: fail("items must be an array")
    if (elements.size !in 1..RICH_BLOCK_MAX_TAGS) fail("items out of range")
    val items = elements.map { element ->
        val item = element as? JsonObject ?: fail("tag must be an object")
        item.rejectUnknown(setOf("label", "tone"))
        RichBlockTagItem(
            label = item.requiredString("label", max = 40),
            tone = item.optionalTone("tone"),
        )
    }
    return RichBlock.Tags(title = root.optionalText("title"), items = items)
}

private fun parseDetails(root: JsonObject): RichBlock.Details {
    root.rejectUnknown(setOf("v", "type", "title", "body"))
    return RichBlock.Details(
        title = root.requiredString("title", max = 200),
        body = root.requiredString("body", max = 2000),
    )
}

private fun parseComparison(root: JsonObject): RichBlock.Comparison {
    root.rejectUnknown(setOf("v", "type", "title", "columns", "rows"))
    val columnElements = root["columns"] as? JsonArray ?: fail("columns must be an array")
    if (columnElements.size !in 2..3) fail("columns out of range")
    val columns = columnElements.map { element ->
        val value = (element as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            ?: fail("column must be a string")
        if (value.isEmpty() || value.length > 80) fail("column is invalid")
        value
    }
    val rowElements = root["rows"] as? JsonArray ?: fail("rows must be an array")
    if (rowElements.size !in 1..RICH_BLOCK_MAX_COMPARISON_ROWS) fail("rows out of range")
    val rows = rowElements.map { element ->
        val row = element as? JsonObject ?: fail("comparison row must be an object")
        row.rejectUnknown(setOf("label", "values"))
        val valueElements = row["values"] as? JsonArray ?: fail("row values must be an array")
        if (valueElements.size != columns.size) fail("row values must match column count")
        RichBlockComparisonRow(
            label = row.requiredString("label", max = 200),
            values = valueElements.map { value ->
                val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
                    ?: fail("comparison value must be a string")
                if (text.length > RICH_BLOCK_MAX_TEXT) fail("comparison value is too long")
                text
            },
        )
    }
    return RichBlock.Comparison(
        title = root.optionalText("title"),
        columns = columns,
        rows = rows,
    )
}

private val GALLERY_URL = Regex(
    "(?is)^(https://.+|data:image/(png|jpe?g|gif|webp|avif);base64,[a-z0-9+/=\\s]+)$",
)

private fun parseTable(root: JsonObject): RichBlock.Table {
    root.rejectUnknown(setOf("v", "type", "title", "columns", "headers", "rows", "sortable", "filterable"))
    val columnElements = root["columns"] as? JsonArray
    val headerElements = root["headers"] as? JsonArray
    val columns = when {
        columnElements != null -> {
            if (columnElements.size !in 1..RICH_BLOCK_MAX_COLUMNS) fail("columns out of range")
            columnElements.map { element ->
                val column = element as? JsonObject ?: fail("column must be an object")
                column.rejectUnknown(setOf("key", "label", "align"))
                RichBlockColumn(
                    key = column.requiredString("key", max = RICH_BLOCK_MAX_ID),
                    label = column.requiredString("label", max = RICH_BLOCK_MAX_TEXT),
                    align = column.optionalAlign("align"),
                )
            }
        }
        // Legacy agent shape (2026-12-05): "headers": ["A","B"] with array rows.
        // Normalise it instead of dropping the whole table to a code block.
        headerElements != null -> {
            if (headerElements.size !in 1..RICH_BLOCK_MAX_COLUMNS) fail("columns out of range")
            headerElements.mapIndexed { index, element ->
                val label = element.stringValue()?.trim()
                    ?: fail("header must be a string")
                if (label.isEmpty() || label.length > RICH_BLOCK_MAX_TEXT) fail("header is invalid")
                RichBlockColumn(key = "c$index", label = label, align = RichBlockAlign.LEFT)
            }
        }
        else -> fail("columns must be an array")
    }
    val rowElements = root["rows"] as? JsonArray ?: fail("rows must be an array")
    if (rowElements.size > RICH_BLOCK_MAX_ROWS) fail("rows out of range")
    val columnKeys = columns.map { it.key }.toSet()
    val rows = rowElements.mapIndexed { rowIndex, element ->
        when (element) {
            is JsonObject -> {
                val unknown = element.keys - columnKeys
                if (unknown.isNotEmpty()) fail("row $rowIndex has undeclared key ${unknown.first()}")
                val cells = columns.associate { column ->
                    column.key to rowCell(element[column.key], rowIndex, column.key)
                }
                RichBlockRow(cells)
            }
            is JsonArray -> {
                if (columnElements != null) fail("row $rowIndex must be an object")
                if (element.size > columns.size) fail("row $rowIndex has too many cells")
                val cells = columns.mapIndexed { index, column ->
                    column.key to rowCell(element.getOrNull(index), rowIndex, column.key)
                }.toMap()
                RichBlockRow(cells)
            }
            else -> fail("row $rowIndex must be an object")
        }
    }
    return RichBlock.Table(
        title = root.optionalText("title"),
        columns = columns,
        rows = rows,
        sortable = root.optionalBoolean("sortable"),
        filterable = root.optionalBoolean("filterable"),
    )
}

private fun parseCallout(root: JsonObject): RichBlock.Callout {
    root.rejectUnknown(setOf("v", "type", "title", "tone", "body"))
    return RichBlock.Callout(
        title = root.optionalText("title"),
        tone = root.requiredTone("tone"),
        body = root.requiredString("body", max = RICH_BLOCK_MAX_TEXT),
    )
}

private fun parseActions(root: JsonObject): RichBlock.Actions {
    root.rejectUnknown(setOf("v", "type", "title", "actions", "items"))
    // Legacy agent shape (2026-12-05): "items" with {label, prompt} and no id.
    val actionElements = (root["actions"] ?: root["items"]) as? JsonArray
        ?: fail("actions must be an array")
    if (actionElements.size !in 1..RICH_BLOCK_MAX_ACTIONS) fail("actions out of range")
    val actions = actionElements.mapIndexed { index, element ->
        val action = element as? JsonObject ?: fail("action must be an object")
        action.rejectUnknown(setOf("id", "label", "message", "prompt", "style"))
        val message = (action["message"] ?: action["prompt"])?.stringValue()?.trim()
            ?: fail("message must be a string")
        if (message.isEmpty() || message.length > RICH_BLOCK_MAX_TEXT) fail("message is invalid")
        RichBlockAction(
            id = action.optionalText("id", max = RICH_BLOCK_MAX_ID) ?: "action-${index + 1}",
            label = action.requiredString("label", max = RICH_BLOCK_MAX_ID),
            message = message,
            style = action.optionalActionStyle("style"),
        )
    }
    return RichBlock.Actions(title = root.optionalText("title"), actions = actions)
}

private fun parseChoice(root: JsonObject): RichBlock.Choice {
    root.rejectUnknown(setOf("v", "type", "title", "question", "options", "freeText", "freeTextLabel"))
    val elements = root["options"] as? JsonArray ?: fail("options must be an array")
    if (elements.size !in 2..RICH_BLOCK_MAX_CHOICE_OPTIONS) fail("options out of range")
    val ids = HashSet<String>()
    val options = elements.mapIndexed { index, element ->
        val option = element as? JsonObject ?: fail("option must be an object")
        option.rejectUnknown(setOf("id", "label", "message", "description", "style"))
        val id = option.optionalText("id", max = RICH_BLOCK_MAX_ID) ?: "option-${index + 1}"
        if (!ids.add(id)) fail("duplicate option id")
        val label = option.requiredString("label", max = RICH_BLOCK_MAX_ID)
        RichBlockChoiceOption(
            id = id,
            label = label,
            message = option.optionalText("message") ?: label,
            description = option.optionalText("description", max = 200),
            style = option.optionalChoiceStyle("style"),
        )
    }
    return RichBlock.Choice(
        title = root.optionalText("title"),
        question = root.requiredString("question", max = RICH_BLOCK_MAX_TEXT),
        options = options,
        freeText = root.optionalBoolean("freeText"),
        freeTextLabel = root.optionalText("freeTextLabel", max = RICH_BLOCK_MAX_ID),
    )
}

private fun parseConfirm(root: JsonObject): RichBlock.Confirm {
    root.rejectUnknown(
        setOf(
            "v", "type", "title", "question", "detail",
            "confirmLabel", "confirmMessage", "cancelLabel", "cancelMessage", "danger",
        ),
    )
    val danger = if (root.containsKey("danger")) root.optionalBoolean("danger") else true
    return RichBlock.Confirm(
        title = root.optionalText("title"),
        question = root.requiredString("question", max = RICH_BLOCK_MAX_TEXT),
        detail = root.optionalText("detail"),
        confirmLabel = root.requiredString("confirmLabel", max = RICH_BLOCK_MAX_ID),
        confirmMessage = root.requiredString("confirmMessage", max = RICH_BLOCK_MAX_TEXT),
        cancelLabel = root.optionalText("cancelLabel", max = RICH_BLOCK_MAX_ID),
        cancelMessage = root.optionalText("cancelMessage"),
        danger = danger,
    )
}

private fun JsonObject.optionalChoiceStyle(key: String): RichBlockActionStyle {
    val element = this[key] ?: return RichBlockActionStyle.DEFAULT
    return when (element.stringValue() ?: fail("$key must be a string")) {
        "default" -> RichBlockActionStyle.DEFAULT
        "primary" -> RichBlockActionStyle.PRIMARY
        else -> fail("$key must be default or primary")
    }
}

private fun parseChart(root: JsonObject): RichBlock.Chart {
    root.rejectUnknown(
        setOf(
            "v", "type", "title", "chartType", "xKey", "series", "data", "unit",
            "compact", "min", "max", "annotations",
        ),
    )
    val chartType = when (root.requiredString("chartType", max = RICH_BLOCK_MAX_ID)) {
        "bar" -> RichBlockChartType.BAR
        "line" -> RichBlockChartType.LINE
        "pie" -> RichBlockChartType.PIE
        "donut" -> RichBlockChartType.DONUT
        "area" -> RichBlockChartType.AREA
        "stackedBar" -> RichBlockChartType.STACKED_BAR
        "scatter" -> RichBlockChartType.SCATTER
        "heatmap" -> RichBlockChartType.HEATMAP
        "gauge" -> RichBlockChartType.GAUGE
        else -> fail("chartType is not supported")
    }
    val xKey = root.requiredString("xKey", max = RICH_BLOCK_MAX_ID)
    val seriesElements = root["series"] as? JsonArray ?: fail("series must be an array")
    if (seriesElements.size !in 1..RICH_BLOCK_MAX_CHART_SERIES) fail("series out of range")
    val series = seriesElements.map { element ->
        val item = element as? JsonObject ?: fail("series item must be an object")
        item.rejectUnknown(setOf("key", "label", "tone"))
        RichBlockChartSeries(
            key = item.requiredString("key", max = RICH_BLOCK_MAX_ID),
            label = item.requiredString("label", max = RICH_BLOCK_MAX_TEXT),
            tone = item.optionalChartTone("tone"),
        )
    }
    val seriesKeys = series.map { it.key }
    if (seriesKeys.toSet().size != seriesKeys.size) fail("series keys must be unique")
    if (xKey in seriesKeys) fail("xKey must not be a series key")
    if ((chartType == RichBlockChartType.PIE || chartType == RichBlockChartType.DONUT) && series.size != 1) {
        fail("pie and donut need exactly one series")
    }
    val needsNonNegative = chartType == RichBlockChartType.PIE ||
        chartType == RichBlockChartType.DONUT ||
        chartType == RichBlockChartType.STACKED_BAR

    val dataElements = root["data"] as? JsonArray ?: fail("data must be an array")
    if (dataElements.size !in 1..RICH_BLOCK_MAX_CHART_POINTS) fail("data out of range")
    val allowed = setOf(xKey) + seriesKeys
    val data = dataElements.mapIndexed { index, element ->
        val row = element as? JsonObject ?: fail("data $index must be an object")
        val unknown = row.keys - allowed
        if (unknown.isNotEmpty()) fail("data $index has undeclared key ${unknown.first()}")
        val xElement = row[xKey] ?: fail("data $index is missing $xKey")
        val x = xElement.chartXValue() ?: fail("data $index $xKey must be a string or number")
        if (chartType == RichBlockChartType.SCATTER) {
            val primitive = xElement as? JsonPrimitive
            if (primitive == null || primitive.isString) fail("scatter x values must be numeric")
        }
        val values = series.associate { item ->
            item.key to row[item.key].chartNumber(index, item.key)
        }
        if (needsNonNegative && values.values.any { it != null && it < 0 }) {
            fail("$chartType chart values must be non-negative")
        }
        RichBlockChartPoint(x = x, values = values)
    }
    val unit = root.optionalText("unit", max = 20)
    val compact = (root["compact"] as? JsonPrimitive)
        ?.takeIf { !it.isString }
        ?.content
        ?.toBooleanStrictOrNull()
        ?: false
    val min = root.optionalNumber("min", -1e12, 1e12)
    val max = root.optionalNumber("max", -1e12, 1e12)
    if (min != null && max != null && min >= max) fail("min must be less than max")
    val annotationElements = (root["annotations"] as? JsonArray).orEmpty()
    if (annotationElements.size > 6) fail("annotations out of range")
    val annotations = annotationElements.map { element ->
        val item = element as? JsonObject ?: fail("annotation must be an object")
        item.rejectUnknown(setOf("x", "label"))
        RichBlockChartAnnotation(
            x = item.requiredString("x", max = 80),
            label = item.requiredString("label", max = 120),
        )
    }
    return RichBlock.Chart(
        title = root.requiredString("title", max = RICH_BLOCK_MAX_TEXT),
        chartType = chartType,
        xKey = xKey,
        series = series,
        data = data,
        unit = unit,
        compact = compact,
        min = min,
        max = max,
        annotations = annotations,
    )
}

private fun JsonElement.chartXValue(): String? = when (this) {
    is JsonPrimitive -> if (isString) content.trim() else content
    else -> null
}?.takeIf { it.isNotEmpty() }

private fun JsonElement?.chartNumber(rowIndex: Int, key: String): Double? = when (this) {
    null, JsonNull -> null
    is JsonPrimitive -> {
        if (isString) fail("data $rowIndex $key must be numeric or null")
        content.toDoubleOrNull() ?: fail("data $rowIndex $key must be numeric or null")
    }
    else -> fail("data $rowIndex $key must be numeric or null")
}

private fun JsonObject.optionalChartTone(key: String): RichBlockChartTone {
    val element = this[key] ?: return RichBlockChartTone.PRIMARY
    return when (element.stringValue() ?: fail("$key must be a string")) {
        "primary" -> RichBlockChartTone.PRIMARY
        "danger" -> RichBlockChartTone.DANGER
        "neutral" -> RichBlockChartTone.NEUTRAL
        else -> fail("$key must be primary, danger or neutral")
    }
}


// Keep in sync with shared/src/richBlock.ts ARTIFACT_BINARY_EXTENSIONS.
private val BINARY_ARTIFACT_EXTENSIONS = setOf(
    // images
    "png", "jpg", "jpeg", "gif", "webp", "avif", "bmp", "ico", "heic", "heif",
    "tif", "tiff", "svg",
    // documents, archives, packages
    "pdf", "zip", "apk", "aab", "7z", "rar", "tar", "gz", "tgz", "bz2", "xz",
    "jar", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp",
    "epub", "mobi", "azw3",
    // audio and video
    "mp4", "m4v", "mov", "webm", "mkv", "avi", "flv", "wmv", "mpg", "mpeg",
    "mp3", "wav", "m4a", "aac", "flac", "ogg", "opus", "wma",
    // executables and disk images
    "exe", "dll", "so", "dylib", "bin", "iso", "dmg", "pkg", "deb", "rpm", "msi",
)

private fun hasBinaryArtifactExtension(path: String): Boolean {
    val name = path.replace('\\', '/').substringAfterLast('/')
    val dot = name.lastIndexOf('.')
    if (dot < 0 || dot == name.length - 1) return false
    return name.substring(dot + 1).lowercase() in BINARY_ARTIFACT_EXTENSIONS
}

private fun parseArtifact(root: JsonObject): RichBlock.Artifact {
    root.rejectUnknown(setOf("v", "type", "title", "kind", "summary", "path"))
    val kind = when (root.requiredString("kind", max = RICH_BLOCK_MAX_ID)) {
        "markdown" -> RichBlockArtifactKind.MARKDOWN
        "text" -> RichBlockArtifactKind.TEXT
        "html" -> RichBlockArtifactKind.HTML
        else -> fail("kind must be markdown, text or html")
    }
    val path = root.requiredString("path", max = RICH_BLOCK_MAX_PATH)
    if (path.contains('\u0000')) fail("path contains a NUL byte")
    if (hasBinaryArtifactExtension(path)) {
        fail("artifact is only for markdown/text/html reports; use display_image/gallery for images, file or send_file for downloads")
    }
    return RichBlock.Artifact(
        title = root.requiredString("title", max = RICH_BLOCK_MAX_TEXT),
        kind = kind,
        summary = root.optionalText("summary"),
        path = path,
    )
}

private fun JsonObject.rejectUnknown(allowed: Set<String>) {
    val unknown = keys - allowed
    if (unknown.isNotEmpty()) fail("unknown field ${unknown.first()}")
}

private fun JsonObject.requiredString(key: String, max: Int): String {
    val element = this[key] ?: fail("missing $key")
    val value = element.stringValue() ?: fail("$key must be a string")
    val trimmed = value.trim()
    if (trimmed.isEmpty()) fail("$key must not be empty")
    if (trimmed.length > max) fail("$key is too long")
    return trimmed
}

private fun JsonObject.optionalText(key: String): String? = optionalText(key, RICH_BLOCK_MAX_TEXT)

private fun JsonObject.optionalNumber(key: String, min: Double, max: Double): Double? {
    val element = this[key] ?: return null
    val primitive = element as? JsonPrimitive ?: fail("$key must be a number")
    if (primitive.isString) fail("$key must be a number")
    val value = primitive.content.toDoubleOrNull() ?: fail("$key must be a number")
    if (value < min || value > max) fail("$key is out of range")
    return value
}

private fun JsonObject.optionalBoolean(key: String): Boolean {
    val element = this[key] ?: return false
    val primitive = element as? JsonPrimitive ?: fail("$key must be a boolean")
    if (primitive.isString) fail("$key must be a boolean")
    return primitive.content.toBooleanStrictOrNull() ?: fail("$key must be a boolean")
}

private fun JsonObject.optionalText(key: String, max: Int): String? {
    val element = this[key] ?: return null
    val value = element.stringValue() ?: fail("$key must be a string")
    val trimmed = value.trim()
    if (trimmed.length > max) fail("$key is too long")
    return trimmed.takeIf { it.isNotEmpty() }
}

private fun JsonObject.requiredTone(key: String): RichBlockTone =
    this[key]?.stringValue()?.toTone() ?: fail("$key must be a valid tone")

private fun JsonObject.optionalTone(key: String): RichBlockTone? {
    val element = this[key] ?: return null
    return element.stringValue()?.toTone() ?: fail("$key must be a valid tone")
}

private fun JsonObject.optionalAlign(key: String): RichBlockAlign {
    val element = this[key] ?: return RichBlockAlign.LEFT
    return when (element.stringValue() ?: fail("$key must be a string")) {
        "left" -> RichBlockAlign.LEFT
        "center" -> RichBlockAlign.CENTER
        "right" -> RichBlockAlign.RIGHT
        else -> fail("$key must be left, center or right")
    }
}

private fun JsonObject.optionalActionStyle(key: String): RichBlockActionStyle {
    val element = this[key] ?: return RichBlockActionStyle.DEFAULT
    return when (element.stringValue() ?: fail("$key must be a string")) {
        "default" -> RichBlockActionStyle.DEFAULT
        "primary" -> RichBlockActionStyle.PRIMARY
        "danger" -> RichBlockActionStyle.DANGER
        else -> fail("$key must be default, primary or danger")
    }
}

private fun JsonElement.stringValue(): String? = (this as? JsonPrimitive)
    ?.takeIf { it.isString }
    ?.content

private fun String.toTone(): RichBlockTone? = when (this) {
    "neutral" -> RichBlockTone.NEUTRAL
    "positive" -> RichBlockTone.POSITIVE
    "negative" -> RichBlockTone.NEGATIVE
    "info" -> RichBlockTone.INFO
    "warning" -> RichBlockTone.WARNING
    "danger" -> RichBlockTone.DANGER
    "success" -> RichBlockTone.SUCCESS
    // Legacy agent guesses (2026-12-05): "primary" is a chart-series tone that
    // keeps showing up on callouts. Map it instead of dropping the whole block.
    "primary", "accent" -> RichBlockTone.INFO
    "default" -> RichBlockTone.NEUTRAL
    else -> null
}

private fun rowCell(value: JsonElement?, rowIndex: Int, key: String): String = when (value) {
    null, JsonNull -> ""
    is JsonPrimitive -> value.content
    else -> fail("row $rowIndex cell $key must be a scalar or null")
}

private class RichBlockInvalid(message: String) : IllegalArgumentException(message)

private fun fail(message: String): Nothing = throw RichBlockInvalid(message)
