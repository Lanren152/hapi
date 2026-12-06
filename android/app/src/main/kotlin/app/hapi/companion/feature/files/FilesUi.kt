package app.hapi.companion.feature.files

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import app.hapi.protocol.git.GitFileChange
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong

// Shared bits of the files feature UI: metadata formatting (web
// `file-metadata.ts`), status-badge palette, and the folder glyph the chat
// top bar and Browse tab share (the material core icon set has no folder).

/** `1.2 KB` / `640 B`; null when size is unknown (web `formatFileSize`). */
internal fun formatFileSize(bytes: Long?): String? {
    if (bytes == null || bytes < 0) return null
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = -1
    while (value >= 1024 && unit < units.size - 1) {
        value /= 1024
        unit += 1
    }
    val formatted = if (value >= 10) {
        value.roundToLong().toString()
    } else {
        String.format(Locale.US, "%.1f", value).removeSuffix(".0")
    }
    return "$formatted ${units[unit]}"
}

/** `12/31/2026, 10:03 · 1.2 KB`-style joined metadata line (web `formatFileMetadata`). */
internal fun formatFileMetadata(size: Long?, modified: Long?): String? {
    val time = modified?.let {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))
    }
    val parts = listOfNotNull(time, formatFileSize(size))
    return parts.joinToString(" · ").ifEmpty { null }
}

/** Single status letter of the Changes list (web `StatusBadge`). */
internal fun statusLetter(status: GitFileChange): String = when (status) {
    GitFileChange.ADDED -> "A"
    GitFileChange.DELETED -> "D"
    GitFileChange.RENAMED -> "R"
    GitFileChange.UNTRACKED -> "?"
    GitFileChange.CONFLICTED -> "U"
    GitFileChange.MODIFIED -> "M"
}

/**
 * Badge tint per status —— 统一到 [HapiStatus] 一套语义（2026-10-09 收敛，
 * 不再单独维护 GitHub Primer 的亮/暗两套）：新增=绿、删除/冲突=红、重命名=橙、
 * 未跟踪=灰、修改=蓝。这些色在两个主题下都够亮，无需分档。
 */
internal fun statusColor(status: GitFileChange, semantic: app.hapi.companion.ui.theme.HapiSemantic): Color = when (status) {
    GitFileChange.ADDED -> semantic.success
    GitFileChange.DELETED, GitFileChange.CONFLICTED -> semantic.danger
    GitFileChange.RENAMED -> semantic.attention
    GitFileChange.UNTRACKED -> semantic.idle
    GitFileChange.MODIFIED -> semantic.running
}

private fun strokeIcon(name: String, pathData: String, strokeWidth: Float = 1.8f): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        addPath(
            pathData = addPathNodes(pathData),
            fill = null,
            // Any opaque stroke works: Icon() recolors via ColorFilter tint.
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }.build()

/** Folder outline (the web `FolderIcon` path). */
internal val FolderGlyph: ImageVector by lazy {
    strokeIcon("HapiFolder", "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z", 1.6f)
}

/** Git branch glyph for the Changes header (the web `GitBranchIcon` paths). */
internal val GitBranchGlyph: ImageVector by lazy {
    strokeIcon(
        "HapiGitBranch",
        "M6 3 L6 15 M6 15 a3 3 0 1 0 0.0001 0 M18 3 a3 3 0 1 0 0.0001 0 M18 9 a9 9 0 0 1 -9 9",
        2f,
    )
}

/** Download glyph for Browse rows (the web `DownloadIcon` paths). */
internal val DownloadGlyph: ImageVector by lazy {
    strokeIcon(
        "HapiDownload",
        "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4 M7 10l5 5 5-5 M12 15V3",
        2f,
    )
}

/** Sort glyph (the web `SortIcon` paths: decreasing lines + arrow). */
internal val SortGlyph: ImageVector by lazy {
    strokeIcon(
        "HapiSort",
        "M3 6h13 M3 12h9 M3 18h5 M17 15l3 3 3-3 M20 18V6",
        2f,
    )
}
