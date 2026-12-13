package app.hapi.companion.feature.files

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.components.softShadowTwoLayer
import app.hapi.companion.ui.theme.hapi
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class PdfPages(
    val pages: List<ImageBitmap>,
    val total: Int,
    val error: String? = null,
)

/** 文件已经在本地时直接用文件描述符渲染，避免大 PDF 再整份读进内存。 */
@Composable
fun PdfPreview(file: File, fileName: String, modifier: Modifier = Modifier) {
    val result by produceState<PdfPages?>(null, file) {
        value = withContext(Dispatchers.IO) {
            runCatching { renderPdf(file) }.getOrElse {
                PdfPages(pages = emptyList(), total = 0, error = it.message)
            }
        }
    }
    PdfPagesContent(result, fileName, modifier)
}

/** 工作区文件走的是字节接口；落一份临时文件后复用同一个渲染器。 */
@Composable
fun PdfPreview(bytes: ByteArray, fileName: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val result by produceState<PdfPages?>(null, bytes) {
        value = withContext(Dispatchers.IO) {
            val file = runCatching {
                File.createTempFile("hapi-pdf-", ".pdf", context.cacheDir)
            }.getOrNull()
            if (file == null) {
                PdfPages(pages = emptyList(), total = 0, error = "temp file")
            } else {
                try {
                    file.writeBytes(bytes)
                    renderPdf(file)
                } catch (error: Exception) {
                    PdfPages(pages = emptyList(), total = 0, error = error.message)
                } finally {
                    runCatching { file.delete() }
                }
            }
        }
    }
    PdfPagesContent(result, fileName, modifier)
}

@Composable
private fun PdfPagesContent(pages: PdfPages?, fileName: String, modifier: Modifier) {
    when {
        pages == null -> Text(
            text = stringResource(R.string.files_pdf_loading),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.hapi.hint,
            modifier = modifier.padding(16.dp),
        )
        pages.error != null -> Text(
            text = stringResource(R.string.files_pdf_failed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.hapi.hint,
            modifier = modifier.padding(16.dp),
        )
        else -> LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.files_pdf_title, fileName, pages.total),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                )
            }
            itemsIndexed(pages.pages) { index, bitmap ->
                // 白纸页压在页面底上（I-90）：浅色给一张纸该有的落影和细沿；
                // 深色不投影——黑影压在深青玉底上看不见，还会让长文档滚动掉帧，
                // 边界交给 0.5dp 细沿。纸面不铺玻璃，内容优先。
                val pageFill = MaterialTheme.colorScheme.surfaceContainerLowest
                val pageShape = RoundedCornerShape(3.dp)
                val pageShadow = if (MaterialTheme.hapi.isDark) {
                    Modifier
                } else {
                    Modifier.drawWithCache {
                        softShadowTwoLayer(
                            fill = pageFill,
                            cornerRadius = 3.dp,
                            contactAlpha = 0.09f,
                            ambientAlpha = 0.07f,
                        )
                    }
                }
                Image(
                    bitmap = bitmap,
                    contentDescription = stringResource(
                        R.string.files_pdf_page,
                        index + 1,
                        pages.total,
                    ),
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(pageShadow)
                        .clip(pageShape)
                        .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, pageShape),
                )
            }
            if (pages.total > pages.pages.size) {
                item {
                    Text(
                        text = stringResource(R.string.files_pdf_limited, pages.pages.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.hapi.hint,
                    )
                }
            }
        }
    }
}

private fun renderPdf(file: File): PdfPages {
    var pfd: ParcelFileDescriptor? = null
    var renderer: PdfRenderer? = null
    return try {
        pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        renderer = PdfRenderer(pfd)
        val total = renderer.pageCount
        val count = total.coerceAtMost(10)
        val pages = (0 until count).map { index ->
            renderer.openPage(index).use { page ->
                val targetWidth = 1080
                val targetHeight = (page.height * (targetWidth.toFloat() / page.width)).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap.asImageBitmap()
            }
        }
        PdfPages(pages = pages, total = total)
    } catch (error: Exception) {
        PdfPages(pages = emptyList(), total = 0, error = error.message)
    } finally {
        runCatching { renderer?.close() }
        runCatching { pfd?.close() }
    }
}
