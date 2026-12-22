package app.hapi.companion.feature.settings

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.feature.files.formatFileSize
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.HapiPrimaryButton
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiCardLift
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.spacing
import app.hapi.companion.ui.components.HapiAlertDialog
import app.hapi.companion.ui.components.HapiTextButton
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 手机本地占用的清点与清理（2026-12-09）。
 *
 * 只碰应用自建目录，全部可再生或用户自己的副本：
 * - `cacheDir/`：聊天图片、附件、临时导出（跳过 `uploads/`，可能有正在发送的附件）
 * - `filesDir/hubs/<hub>/chat-history/`：每会话的消息索引（打开会话时重建）
 * - `filesDir/diagnostics/`：诊断日志
 * - `filesDir/downloaded-media/`：自动下载的媒体副本（用户数据，逐文件删除）
 * - `filesDir/shared-files/`：共享文件卡（hapi-block `file`）的本地副本（用户数据，逐文件删除）
 *
 * 绝不动 `filesDir/hubs/` 里的会话列表快照、DataStore 设置和配对凭据。
 */
class LocalStorageCleanup internal constructor(
    private val cacheRoot: File,
    private val filesRoot: File,
) {
    constructor(context: Context) : this(context.cacheDir, context.filesDir)

    data class DownloadedFile(
        /** 绝对路径做键：不同 hub 下可能有同一个 imageId。 */
        val key: String,
        val name: String,
        val bytes: Long,
        val file: File,
    )

    data class Usage(
        val cacheBytes: Long,
        val downloadsCount: Int,
        val downloadsBytes: Long,
        val historyCount: Int,
        val historyBytes: Long,
        val diagnosticsBytes: Long,
    ) {
        val totalBytes: Long
            get() = cacheBytes + downloadsBytes + historyBytes + diagnosticsBytes
    }

    /** 自动下载的媒体与共享文件卡副本；两个根目录都归「已下载的文件」统计和清理。 */
    private val downloadsRoots: List<File>
        get() = listOf(
            File(filesRoot, "downloaded-media"),
            File(filesRoot, "shared-files"),
        )
    private val hubsRoot: File get() = File(filesRoot, "hubs")
    private val diagnosticsRoot: File get() = File(filesRoot, "diagnostics")

    suspend fun usage(): Usage = withContext(Dispatchers.IO) {
        val downloads = downloadedFiles()
        val history = historyFiles()
        Usage(
            cacheBytes = cacheTargets().sumOf { sizeOf(it) },
            downloadsCount = downloads.size,
            downloadsBytes = downloads.sumOf { it.bytes },
            historyCount = history.size,
            historyBytes = history.sumOf { it.length() },
            diagnosticsBytes = sizeOf(diagnosticsRoot),
        )
    }

    /** 已下载的每一份文件（按下载时间倒序），给勾选列表用。 */
    suspend fun downloadedFiles(): List<DownloadedFile> = withContext(Dispatchers.IO) {
        downloadsRoots.asSequence()
            .filter { it.isDirectory }
            .flatMap { root ->
                root.walkTopDown()
                    .filter { it.isFile && !it.name.startsWith(".") }
                    .map { file ->
                        DownloadedFile(
                            key = file.absolutePath,
                            name = file.name,
                            bytes = file.length(),
                            file = file,
                        )
                    }
            }
            .sortedByDescending { it.file.lastModified() }
            .toList()
    }

    /** 清缓存；返回腾出的字节数。 */
    suspend fun clearCache(): Long = withContext(Dispatchers.IO) {
        val before = cacheTargets().sumOf { sizeOf(it) }
        cacheTargets().forEach { runCatching { it.deleteRecursively() } }
        before - cacheTargets().sumOf { sizeOf(it) }
    }

    /** 删掉勾选的下载副本；返回 (文件数, 字节数)。 */
    suspend fun deleteDownloaded(selected: Collection<DownloadedFile>): Pair<Int, Long> =
        withContext(Dispatchers.IO) {
            var bytes = 0L
            var count = 0
            selected.forEach { entry ->
                if (runCatching { entry.file.delete() }.getOrDefault(false)) {
                    count += 1
                    bytes += entry.bytes
                }
                entry.file.parentFile?.let { parent ->
                    if (parent.listFiles()?.isEmpty() == true) runCatching { parent.delete() }
                }
            }
            count to bytes
        }

    /** 清掉所有会话的本地索引（含已归档会话留下的）；返回文件数。 */
    suspend fun clearHistoryIndex(): Int = withContext(Dispatchers.IO) {
        val files = historyFiles()
        files.forEach { runCatching { it.delete() } }
        files.size
    }

    suspend fun clearDiagnostics(): Int = withContext(Dispatchers.IO) {
        val files = diagnosticsRoot.walkTopDown().filter { it.isFile }.toList()
        files.forEach { runCatching { it.delete() } }
        files.size
    }

    private fun historyFiles(): List<File> {
        val hubDirs = hubsRoot.listFiles().orEmpty().filter { it.isDirectory }
        return hubDirs.flatMap { hub ->
            File(hub, "chat-history").listFiles().orEmpty()
                .filter { it.isFile && it.name.endsWith(".chat-history.tsv") }
        }
    }

    /** cacheDir 下可清的项；上传中转目录不动。 */
    private fun cacheTargets(): List<File> =
        cacheRoot.listFiles().orEmpty().filter { it.name != "uploads" }

    private fun sizeOf(root: File): Long =
        root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

private enum class LocalCategory(val labelRes: Int) {
    CACHE(R.string.settings_local_storage_cache),
    HISTORY(R.string.settings_local_storage_history),
    DIAGNOSTICS(R.string.settings_local_storage_diagnostics),
    DOWNLOADS(R.string.settings_local_media_title),
}

/**
 * 「手机本地」卡：勾选要清理的类别，下载文件可以逐个勾选保留。
 *
 * 每一步都先给你看清单再动手：类别、文件、合计都在按钮上方；确认对话框
 * 再说一遍将要删什么。清理后卡片自己刷新，SQLite 卡不受影响。
 */
@Composable
internal fun LocalStorageCard(
    cleanup: LocalStorageCleanup,
    modifier: Modifier = Modifier,
    onNotice: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshKey by remember { mutableStateOf(0) }
    var confirmOpen by remember { mutableStateOf(false) }
    var filesExpanded by remember { mutableStateOf(false) }

    val usage by produceState<LocalStorageCleanup.Usage?>(null, cleanup, refreshKey) {
        value = runCatching { cleanup.usage() }.getOrNull()
    }
    val files by produceState<List<LocalStorageCleanup.DownloadedFile>>(
        emptyList(),
        cleanup,
        refreshKey,
    ) {
        value = runCatching { cleanup.downloadedFiles() }.getOrDefault(emptyList())
    }

    var selectedCategories by remember {
        mutableStateOf(LocalCategory.entries.toSet())
    }
    var selectedFiles by remember { mutableStateOf<Set<String>?>(null) }
    /** 下载文件的类型筛选；null = 全部。 */
    var typeFilter by remember { mutableStateOf<DownloadedCategory?>(null) }
    // 文件扫描回来后默认全选；之后以用户勾选为准。
    LaunchedEffect(files) {
        if (selectedFiles == null && files.isNotEmpty()) selectedFiles = files.map { it.key }.toSet()
    }
    val checkedFiles = selectedFiles ?: emptySet()

    fun toggleCategory(category: LocalCategory) {
        selectedCategories = if (category in selectedCategories) {
            selectedCategories - category
        } else {
            selectedCategories + category
        }
    }

    fun toggleFile(key: String) {
        selectedFiles = if (key in checkedFiles) checkedFiles - key else checkedFiles + key
    }

    fun selectedBytes(): Long {
        val current = usage ?: return 0L
        var bytes = 0L
        if (LocalCategory.CACHE in selectedCategories) bytes += current.cacheBytes
        if (LocalCategory.HISTORY in selectedCategories) bytes += current.historyBytes
        if (LocalCategory.DIAGNOSTICS in selectedCategories) bytes += current.diagnosticsBytes
        if (LocalCategory.DOWNLOADS in selectedCategories) {
            bytes += files.filter { it.key in checkedFiles }.sumOf { it.bytes }
        }
        return bytes
    }

    val selectedItemCount = selectedCategories.size +
        if (LocalCategory.DOWNLOADS in selectedCategories) checkedFiles.size else 0

    fun runCleanup() {
        scope.launch {
            var freed = 0L
            if (LocalCategory.CACHE in selectedCategories) {
                freed += runCatching { cleanup.clearCache() }.getOrDefault(0L)
            }
            if (LocalCategory.HISTORY in selectedCategories) {
                runCatching { cleanup.clearHistoryIndex() }
            }
            if (LocalCategory.DIAGNOSTICS in selectedCategories) {
                runCatching { cleanup.clearDiagnostics() }
            }
            if (LocalCategory.DOWNLOADS in selectedCategories) {
                val chosen = files.filter { it.key in checkedFiles }
                val (_, bytes) = runCatching { cleanup.deleteDownloaded(chosen) }
                    .getOrDefault(0 to 0L)
                freed += bytes
            }
            val msg = context.getString(R.string.settings_local_storage_cleared_size, formatFileSize(freed) ?: "0 B")
            if (onNotice != null) {
                onNotice(msg)
            } else {
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
            selectedFiles = null
            selectedCategories = LocalCategory.entries.toSet()
            refreshKey += 1
        }
    }

    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow
    PlainSurface(
        shape = MaterialTheme.shapes.medium,
        color = cardColor,
        modifier = modifier.fillMaxWidth().hapiCardLift(cardColor, MaterialTheme.radii.card),
    ) {
        Column(
            modifier = Modifier.padding(MaterialTheme.spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
        ) {
            Text(
                text = stringResource(R.string.settings_local_storage_card_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(R.string.settings_local_storage_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val current = usage
            Text(
                text = stringResource(
                    R.string.settings_local_storage_size_line,
                    current?.let { formatFileSize(it.totalBytes) ?: "—" }
                        ?: stringResource(R.string.settings_local_storage_scanning),
                ),
                style = MaterialTheme.typography.titleLarge,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            LocalCategoryRow(
                label = stringResource(LocalCategory.CACHE.labelRes),
                detail = current?.let { formatFileSize(it.cacheBytes) ?: "—" }
                    ?: stringResource(R.string.settings_local_storage_scanning),
                checked = LocalCategory.CACHE in selectedCategories,
                onToggle = { toggleCategory(LocalCategory.CACHE) },
            )
            LocalCategoryRow(
                label = stringResource(LocalCategory.HISTORY.labelRes),
                detail = stringResource(
                    R.string.settings_local_storage_history_detail,
                    current?.historyCount ?: 0,
                    current?.let { formatFileSize(it.historyBytes) ?: "—" } ?: "—",
                ),
                checked = LocalCategory.HISTORY in selectedCategories,
                onToggle = { toggleCategory(LocalCategory.HISTORY) },
            )
            LocalCategoryRow(
                label = stringResource(LocalCategory.DIAGNOSTICS.labelRes),
                detail = current?.let { formatFileSize(it.diagnosticsBytes) ?: "—" }
                    ?: stringResource(R.string.settings_local_storage_scanning),
                checked = LocalCategory.DIAGNOSTICS in selectedCategories,
                onToggle = { toggleCategory(LocalCategory.DIAGNOSTICS) },
            )

            LocalCategoryRow(
                label = stringResource(LocalCategory.DOWNLOADS.labelRes),
                detail = stringResource(
                    R.string.settings_local_storage_downloads_detail,
                    files.size,
                    formatFileSize(files.sumOf { it.bytes }) ?: "—",
                ),
                checked = LocalCategory.DOWNLOADS in selectedCategories,
                onToggle = { toggleCategory(LocalCategory.DOWNLOADS) },
            )
            if (files.isNotEmpty()) {
                HapiTextButton(
                    onClick = { filesExpanded = !filesExpanded },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (filesExpanded) R.string.settings_local_storage_files_collapse
                            else R.string.settings_local_storage_files_expand,
                            files.size,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (filesExpanded && files.isNotEmpty()) {
                // 类型筛选（2026-12-09，曹大人要的）：图片/视频/音频/文档/其他分开看、
                // 分开清；筛选只影响列表与「全选」，已勾选的其他类型不受影响。
                val presentTypes = DownloadedCategory.entries.filter { category ->
                    files.any { categoryOf(it.name) == category }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
                ) {
                    app.hapi.companion.ui.components.HapiFilterChip(
                        selected = typeFilter == null,
                        onClick = { typeFilter = null },
                        label = { Text(stringResource(R.string.settings_local_storage_filter_all)) },
                    )
                    presentTypes.forEach { category ->
                        val count = files.count { categoryOf(it.name) == category }
                        app.hapi.companion.ui.components.HapiFilterChip(
                            selected = typeFilter == category,
                            onClick = {
                                typeFilter = if (typeFilter == category) null else category
                            },
                            label = {
                                Text(
                                    stringResource(category.labelRes) + " " + count,
                                )
                            },
                        )
                    }
                }
                val filteredFiles = files.filter {
                    typeFilter == null || categoryOf(it.name) == typeFilter
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
                ) {
                    HapiTextButton(onClick = {
                        selectedFiles = checkedFiles + filteredFiles.map { it.key }
                    }) {
                        Text(stringResource(R.string.settings_local_storage_select_all))
                    }
                    HapiTextButton(onClick = {
                        selectedFiles = checkedFiles - filteredFiles.map { it.key }.toSet()
                    }) {
                        Text(stringResource(R.string.settings_local_storage_select_none))
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = stringResource(R.string.settings_local_storage_files_selected, checkedFiles.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                filteredFiles.forEach { file ->
                    FileRow(
                        name = file.name,
                        size = formatFileSize(file.bytes) ?: "—",
                        checked = file.key in checkedFiles &&
                            LocalCategory.DOWNLOADS in selectedCategories,
                        onToggle = {
                            if (LocalCategory.DOWNLOADS !in selectedCategories) {
                                selectedCategories = selectedCategories + LocalCategory.DOWNLOADS
                            }
                            toggleFile(file.key)
                        },
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = if (selectedItemCount == 0) {
                    stringResource(R.string.settings_local_storage_nothing_selected)
                } else {
                    stringResource(
                        R.string.settings_local_storage_summary,
                        selectedItemCount,
                        formatFileSize(selectedBytes()) ?: "0 B",
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HapiPrimaryButton(
                text = stringResource(R.string.settings_local_storage_clear_selected),
                onClick = { confirmOpen = true },
                enabled = selectedItemCount > 0,
                containerColor = MaterialTheme.hapi.progress,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.align(Alignment.End),
            )
        }
    }

    if (confirmOpen) {
        HapiAlertDialog(
            onDismissRequest = { confirmOpen = false },
            title = { Text(stringResource(R.string.settings_local_storage_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.settings_local_storage_confirm_body,
                        selectedCategories.size,
                        if (LocalCategory.DOWNLOADS in selectedCategories) checkedFiles.size else 0,
                    ),
                )
            },
            confirmButton = {
                HapiTextButton(onClick = {
                    confirmOpen = false
                    runCleanup()
                }) {
                    Text(stringResource(R.string.settings_local_storage_clear_selected))
                }
            },
            dismissButton = {
                HapiTextButton(onClick = { confirmOpen = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun LocalCategoryRow(
    label: String,
    detail: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = { onToggle() },
            )
            .padding(vertical = MaterialTheme.spacing.xs)
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        app.hapi.companion.ui.components.HapiCheckbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(MaterialTheme.spacing.md))
        Column(Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FileRow(
    name: String,
    size: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = { onToggle() },
            )
            .padding(start = MaterialTheme.spacing.xxxl, top = 2.dp, bottom = 2.dp)
            .height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        app.hapi.companion.ui.components.HapiCheckbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(MaterialTheme.spacing.md))
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(MaterialTheme.spacing.md))
        Text(
            text = size,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
