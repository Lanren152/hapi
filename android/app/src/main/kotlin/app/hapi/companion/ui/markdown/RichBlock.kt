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
const val RICH_BLOCK_MAX_BYTES: Int = 16 * 1024
const val RICH_BLOCK_MAX_TEXT: Int = 500
const val RICH_BLOCK_MAX_ROWS: Int = 50
const val RICH_BLOCK_MAX_COLUMNS: Int = 8
const val RICH_BLOCK_MAX_ACTIONS: Int = 4
const val RICH_BLOCK_MAX_ID: Int = 80
const val RICH_BLOCK_MAX_PATH: Int = 1024
const val RICH_BLOCK_MAX_CHART_POINTS: Int = 12
const val RICH_BLOCK_MAX_CHART_SERIES: Int = 4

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
    ) : RichBlock
}

enum class RichBlockChartType {
    BAR,
    LINE,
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
 * Split assistant Markdown into ordinary Markdown sections and valid rich
 * sections. Invalid/oversized/unknown blocks stay in a Markdown section, so the
 * existing Markdown pipeline renders them as ordinary fenced code blocks.
 * A fence without a closing line stays Markdown too.
 */
/** Human-readable text for copy/share; strips raw hapi-block JSON. */
fun richBlockCopyText(text: String): String =
    splitRichBlockMarkdown(text).joinToString("") { part ->
        when (part) {
            is RichBlockDocumentPart.Markdown -> part.text
            is RichBlockDocumentPart.Rich -> richBlockSummary(part.block)
        }
    }.trimEnd()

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
                if (opening.hapiBlock) {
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

private data class Fence(val char: Char, val length: Int, val hapiBlock: Boolean)

private val OPENING_FENCE = Regex("""^ {0,3}(`{3,}|~{3,})(.*)$""")
private val CLOSING_FENCE = Regex("""^ {0,3}(`{3,}|~{3,})[ \t]*$""")

private fun openingFence(line: String): Fence? {
    val match = OPENING_FENCE.matchEntire(line.trimEnd('\r')) ?: return null
    val run = match.groupValues[1]
    val info = match.groupValues[2].trim()
    return Fence(
        char = run.first(),
        length = run.length,
        hapiBlock = info.equals("hapi-block", ignoreCase = true),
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
        "table" -> parseTable(root)
        "callout" -> parseCallout(root)
        "actions" -> parseActions(root)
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

private fun parseTable(root: JsonObject): RichBlock.Table {
    root.rejectUnknown(setOf("v", "type", "title", "columns", "rows"))
    val columnElements = root["columns"] as? JsonArray ?: fail("columns must be an array")
    if (columnElements.size !in 1..RICH_BLOCK_MAX_COLUMNS) fail("columns out of range")
    val columns = columnElements.map { element ->
        val column = element as? JsonObject ?: fail("column must be an object")
        column.rejectUnknown(setOf("key", "label", "align"))
        RichBlockColumn(
            key = column.requiredString("key", max = RICH_BLOCK_MAX_ID),
            label = column.requiredString("label", max = RICH_BLOCK_MAX_TEXT),
            align = column.optionalAlign("align"),
        )
    }
    val rowElements = root["rows"] as? JsonArray ?: fail("rows must be an array")
    if (rowElements.size > RICH_BLOCK_MAX_ROWS) fail("rows out of range")
    val columnKeys = columns.map { it.key }.toSet()
    val rows = rowElements.mapIndexed { rowIndex, element ->
        val row = element as? JsonObject ?: fail("row $rowIndex must be an object")
        val unknown = row.keys - columnKeys
        if (unknown.isNotEmpty()) fail("row $rowIndex has undeclared key ${unknown.first()}")
        val cells = columns.associate { column ->
            column.key to rowCell(row[column.key], rowIndex, column.key)
        }
        RichBlockRow(cells)
    }
    return RichBlock.Table(title = root.optionalText("title"), columns = columns, rows = rows)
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
    root.rejectUnknown(setOf("v", "type", "title", "actions"))
    val actionElements = root["actions"] as? JsonArray ?: fail("actions must be an array")
    if (actionElements.size !in 1..RICH_BLOCK_MAX_ACTIONS) fail("actions out of range")
    val actions = actionElements.map { element ->
        val action = element as? JsonObject ?: fail("action must be an object")
        action.rejectUnknown(setOf("id", "label", "message", "style"))
        RichBlockAction(
            id = action.requiredString("id", max = RICH_BLOCK_MAX_ID),
            label = action.requiredString("label", max = RICH_BLOCK_MAX_ID),
            message = action.requiredString("message", max = RICH_BLOCK_MAX_TEXT),
            style = action.optionalActionStyle("style"),
        )
    }
    return RichBlock.Actions(title = root.optionalText("title"), actions = actions)
}

private fun parseChart(root: JsonObject): RichBlock.Chart {
    root.rejectUnknown(setOf("v", "type", "title", "chartType", "xKey", "series", "data", "unit"))
    val chartType = when (root.requiredString("chartType", max = RICH_BLOCK_MAX_ID)) {
        "bar" -> RichBlockChartType.BAR
        "line" -> RichBlockChartType.LINE
        else -> fail("chartType must be bar or line")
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

    val dataElements = root["data"] as? JsonArray ?: fail("data must be an array")
    if (dataElements.size !in 1..RICH_BLOCK_MAX_CHART_POINTS) fail("data out of range")
    val allowed = setOf(xKey) + seriesKeys
    val data = dataElements.mapIndexed { index, element ->
        val row = element as? JsonObject ?: fail("data $index must be an object")
        val unknown = row.keys - allowed
        if (unknown.isNotEmpty()) fail("data $index has undeclared key ${unknown.first()}")
        val xElement = row[xKey] ?: fail("data $index is missing $xKey")
        val x = xElement.chartXValue() ?: fail("data $index $xKey must be a string or number")
        val values = series.associate { item ->
            item.key to row[item.key].chartNumber(index, item.key)
        }
        RichBlockChartPoint(x = x, values = values)
    }
    val unit = root.optionalText("unit", max = 20)
    return RichBlock.Chart(
        title = root.requiredString("title", max = RICH_BLOCK_MAX_TEXT),
        chartType = chartType,
        xKey = xKey,
        series = series,
        data = data,
        unit = unit,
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
    else -> null
}

private fun rowCell(value: JsonElement?, rowIndex: Int, key: String): String = when (value) {
    null, JsonNull -> ""
    is JsonPrimitive -> value.content
    else -> fail("row $rowIndex cell $key must be a scalar or null")
}

private class RichBlockInvalid(message: String) : IllegalArgumentException(message)

private fun fail(message: String): Nothing = throw RichBlockInvalid(message)
