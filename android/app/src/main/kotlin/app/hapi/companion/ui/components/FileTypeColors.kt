package app.hapi.companion.ui.components

import androidx.compose.ui.graphics.Color

/**
 * 文件类型色板（2026-11-06 收口）。
 *
 * 之前聊天媒体卡和下载页各写一份：同一个 .docx 在聊天里是蓝，在下载页被
 * 归进「文档」红；表格、PPT、压缩包在下载页全被染成 PDF 红。色值本身是
 * 固定身份色（不随主题变），所以放在 ui/components 而不是 theme。
 *
 * 白字压在这些色上，亮度都要 ≥ 4.5:1。
 */
object FileTypeColors {
    val image = Color(0xFF2A6FB0)
    val video = Color(0xFF6D4AC4)
    val audio = Color(0xFF167A8B)
    val pdf = Color(0xFFC4362F)
    val sheet = Color(0xFF1F8A4C)
    val slides = Color(0xFFC05621)
    val archive = Color(0xFF8A6D3B)
    val doc = Color(0xFF2A6FB0)
    val text = Color(0xFF2A6FB0)
    val other = Color(0xFF6B7280)

    private val sheetExts = setOf("xls", "xlsx", "csv", "numbers")
    private val slideExts = setOf("ppt", "pptx", "key")
    private val archiveExts = setOf("zip", "rar", "7z", "tar", "gz")
    private val docExts = setOf("doc", "docx", "rtf", "pages")

    /** 扩展名 → 身份色；认不出来返回 null，由调用方按大类兜底。 */
    fun byExtension(ext: String): Color? = when (ext.lowercase()) {
        "pdf" -> pdf
        in sheetExts -> sheet
        in slideExts -> slides
        in archiveExts -> archive
        in docExts -> doc
        else -> null
    }
}
