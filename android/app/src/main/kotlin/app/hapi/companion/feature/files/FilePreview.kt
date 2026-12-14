package app.hapi.companion.feature.files

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.hapi.companion.R
import app.hapi.companion.feature.chat.blocks.fileExtension
import app.hapi.companion.feature.chat.blocks.isPreviewableText
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.markdown.CodeBlock
import app.hapi.companion.ui.markdown.Markdown
import app.hapi.companion.ui.theme.hapi
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 文件卡里能直接看的类型；其余交给系统应用。 */
enum class FilePreviewKind { Text, Markdown, Code, Html, Pdf, Image, Unsupported }

private const val DEFAULT_TEXT_PREVIEW_BYTES = 2 * 1024 * 1024
private const val CODE_PREVIEW_BYTES = 512 * 1024
private const val HTML_PREVIEW_BYTES = 16 * 1024 * 1024
private const val MAX_IMAGE_EDGE = 2048

private val IMAGE_EXTENSIONS = setOf(
    "apng", "avif", "bmp", "gif", "heic", "heif", "ico", "jpeg", "jpg",
    "png", "tif", "tiff", "webp",
)

private val CODE_EXTENSIONS = setOf(
    "c", "cpp", "css", "go", "h", "ini", "java", "js", "json", "kt", "log",
    "properties", "py", "rs", "sh", "sql", "toml", "ts", "xml", "yaml", "yml",
)

fun previewKindFor(fileName: String, mime: String): FilePreviewKind {
    val ext = fileExtension(fileName)
    val lowerMime = mime.lowercase()
    return when {
        ext == "pdf" || lowerMime == "application/pdf" -> FilePreviewKind.Pdf
        ext == "md" || ext == "mdx" || lowerMime == "text/markdown" -> FilePreviewKind.Markdown
        ext == "html" || ext == "htm" || lowerMime == "text/html" -> FilePreviewKind.Html
        // SVG 不是位图，BitmapFactory 解不了，按源码看更有用。
        ext == "svg" || lowerMime == "image/svg+xml" -> FilePreviewKind.Code
        lowerMime.startsWith("image/") || ext in IMAGE_EXTENSIONS -> FilePreviewKind.Image
        isPreviewableText(fileName, mime) ->
            if (ext in CODE_EXTENSIONS) FilePreviewKind.Code else FilePreviewKind.Text
        else -> FilePreviewKind.Unsupported
    }
}

fun canPreviewFile(fileName: String, mime: String): Boolean =
    previewKindFor(fileName, mime) != FilePreviewKind.Unsupported

/** 读出来的文本预览；binary 为真时页面只显示“无法预览”。 */
data class TextPreview(
    val text: String,
    val truncated: Boolean,
    val binary: Boolean = false,
)

/**
 * 文本预览最多读 [maxBytes]；按 BOM → UTF-8 → GBK 的顺序解码。
 * 截断时容忍末尾被切开的 UTF-8/GBK 多字节字符。
 */
internal fun readTextPreview(
    file: File,
    maxBytes: Int = DEFAULT_TEXT_PREVIEW_BYTES,
): TextPreview {
    val length = file.length()
    val truncated = length > maxBytes
    val bytes = file.inputStream().use { input ->
        val size = minOf(length, maxBytes.toLong()).toInt().coerceAtLeast(0)
        val buffer = ByteArray(size)
        var read = 0
        while (read < size) {
            val n = input.read(buffer, read, size - read)
            if (n < 0) break
            read += n
        }
        buffer.copyOf(read)
    }
    return decodeTextPreview(bytes, truncated)
}

private fun decodeTextPreview(bytes: ByteArray, truncated: Boolean): TextPreview {
    if (bytes.isEmpty()) return TextPreview("", truncated)

    if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
        return TextPreview(String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE), truncated)
    }
    if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
        return TextPreview(String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE), truncated)
    }

    val offset = if (
        bytes.size >= 3 &&
        bytes[0] == 0xEF.toByte() &&
        bytes[1] == 0xBB.toByte() &&
        bytes[2] == 0xBF.toByte()
    ) {
        3
    } else {
        0
    }
    val body = if (offset > 0) bytes.copyOfRange(offset, bytes.size) else bytes
    if (looksBinary(body)) return TextPreview("", truncated, binary = true)

    decodeStrict(body, Charsets.UTF_8)?.let { return TextPreview(it, truncated) }

    // 截断点落在多字节字符中间时，末尾 1-3 个字节解不出来；去掉再试。
    if (truncated) {
        for (drop in 1..3) {
            if (body.size <= drop) break
            decodeStrict(body.copyOfRange(0, body.size - drop), Charsets.UTF_8)?.let {
                return TextPreview(it, truncated = true)
            }
        }
    }

    val gbk = runCatching { Charset.forName("GBK") }.getOrNull()
    if (gbk != null) {
        decodeStrict(body, gbk)?.let { return TextPreview(it, truncated) }
        if (truncated && body.size > 1) {
            decodeStrict(body.copyOfRange(0, body.size - 1), gbk)?.let {
                return TextPreview(it, truncated = true)
            }
        }
    }

    return TextPreview(String(body, Charsets.UTF_8), truncated)
}

private fun decodeStrict(bytes: ByteArray, charset: Charset): String? = try {
    charset.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes))
        .toString()
} catch (_: CharacterCodingException) {
    null
}

private fun looksBinary(bytes: ByteArray): Boolean {
    val sample = minOf(bytes.size, 8192)
    if (sample == 0) return false
    var control = 0
    for (index in 0 until sample) {
        val value = bytes[index].toInt() and 0xFF
        if (value == 0) return true
        if (value < 32 && value != 9 && value != 10 && value != 13) control++
    }
    return control.toDouble() / sample > 0.1
}

/** 文件卡/消息卡片共用的应用内预览。 */
@Composable
fun FilePreviewDialog(
    file: File,
    fileName: String,
    mime: String,
    onDismiss: () -> Unit,
) {
    val kind = remember(fileName, mime) { previewKindFor(fileName, mime) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        PlainSurface(
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .systemBarsPadding()
                        .padding(start = 16.dp, end = 4.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = fileName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close_stroke),
                            contentDescription = stringResource(R.string.media_close),
                        )
                    }
                }
                when (kind) {
                    FilePreviewKind.Pdf -> PdfPreview(
                        file = file,
                        fileName = fileName,
                        modifier = Modifier.fillMaxSize(),
                    )
                    FilePreviewKind.Image -> ImagePreview(file, fileName)
                    FilePreviewKind.Markdown,
                    FilePreviewKind.Html,
                    FilePreviewKind.Text,
                    FilePreviewKind.Code,
                    -> TextualPreview(file, kind)
                    FilePreviewKind.Unsupported -> PreviewHint(
                        stringResource(R.string.file_preview_unsupported),
                    )
                }
            }
        }
    }
}

@Composable
private fun TextualPreview(file: File, kind: FilePreviewKind) {
    val maxBytes = when (kind) {
        FilePreviewKind.Code -> CODE_PREVIEW_BYTES
        FilePreviewKind.Html -> HTML_PREVIEW_BYTES
        else -> DEFAULT_TEXT_PREVIEW_BYTES
    }
    val preview by produceState<TextPreview?>(null, file, kind) {
        value = withContext(Dispatchers.IO) {
            runCatching { readTextPreview(file, maxBytes) }.getOrElse {
                TextPreview("", truncated = false, binary = true)
            }
        }
    }
    val result = preview ?: run {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    if (result.binary || result.text.isEmpty()) {
        PreviewHint(stringResource(R.string.file_preview_unsupported))
        return
    }

    Column(Modifier.fillMaxSize()) {
        if (result.truncated) {
            Text(
                text = stringResource(R.string.file_preview_truncated),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        when (kind) {
            FilePreviewKind.Markdown -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Markdown(text = result.text, modifier = Modifier.fillMaxWidth())
            }
            FilePreviewKind.Html -> HtmlArtifactView(
                html = result.text,
                modifier = Modifier.fillMaxSize(),
            )
            FilePreviewKind.Code -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                CodeBlock(
                    code = result.text,
                    language = fileExtension(file.name),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                SelectionContainer {
                    Text(
                        text = result.text,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun ImagePreview(file: File, fileName: String) {
    val bitmap by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { decodeSampledBitmap(file) }
    }
    val image = bitmap
    if (image == null) {
        PreviewHint(stringResource(R.string.file_preview_unsupported))
    } else {
        Image(
            bitmap = image,
            contentDescription = fileName,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
        )
    }
}

private fun decodeSampledBitmap(file: File): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (
        bounds.outWidth / sample > MAX_IMAGE_EDGE ||
        bounds.outHeight / sample > MAX_IMAGE_EDGE
    ) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(file.absolutePath, options)?.asImageBitmap()
}

@Composable
private fun PreviewHint(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            color = MaterialTheme.hapi.hint,
            textAlign = TextAlign.Center,
        )
    }
}
