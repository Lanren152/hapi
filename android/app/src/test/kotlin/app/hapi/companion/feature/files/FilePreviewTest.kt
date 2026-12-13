package app.hapi.companion.feature.files

import java.io.File
import java.nio.charset.Charset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilePreviewTest {
    @Test
    fun classifies_document_types_for_in_app_preview() {
        assertEquals(FilePreviewKind.Markdown, previewKindFor("notes.md", ""))
        assertEquals(FilePreviewKind.Text, previewKindFor("notes.txt", "text/plain"))
        assertEquals(FilePreviewKind.Code, previewKindFor("Main.kt", "text/plain"))
        assertEquals(FilePreviewKind.Pdf, previewKindFor("report.pdf", "application/pdf"))
        assertEquals(FilePreviewKind.Image, previewKindFor("photo.png", "image/png"))
        assertEquals(FilePreviewKind.Html, previewKindFor("page.html", "text/html"))
        assertEquals(FilePreviewKind.Unsupported, previewKindFor("report.docx", ""))
        assertEquals(FilePreviewKind.Unsupported, previewKindFor("book.xlsx", ""))
        assertTrue(canPreviewFile("notes.md", ""))
        assertFalse(canPreviewFile("report.docx", ""))
    }

    @Test
    fun reads_utf8_and_gbk_text() {
        val utf8 = tempFile("hello 世界".toByteArray(Charsets.UTF_8))
        assertEquals("hello 世界", readTextPreview(utf8).text)
        utf8.delete()

        val gbk = tempFile("中文 GBK".toByteArray(Charset.forName("GBK")))
        assertEquals("中文 GBK", readTextPreview(gbk).text)
        gbk.delete()
    }

    @Test
    fun marks_binary_and_truncated_content() {
        val binary = tempFile(byteArrayOf(0x41, 0x00, 0x42))
        assertTrue(readTextPreview(binary).binary)
        binary.delete()

        val large = tempFile(ByteArray(32) { 'a'.code.toByte() })
        val preview = readTextPreview(large, maxBytes = 16)
        assertTrue(preview.truncated)
        assertEquals(16, preview.text.length)
        large.delete()
    }

    private fun tempFile(bytes: ByteArray): File =
        File.createTempFile("hapi-preview-test-", ".txt").apply { writeBytes(bytes) }
}
