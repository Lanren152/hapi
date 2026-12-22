package app.hapi.companion.feature.files

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.components.HapiSnackbarHost
import app.hapi.companion.ui.components.HapiTabContent
import androidx.compose.ui.unit.sp
import app.hapi.companion.R
import app.hapi.companion.feature.shared.ConnectionBanner
import app.hapi.companion.feature.shared.InlineLoading
import app.hapi.companion.feature.shared.rememberConnectionNotice
import app.hapi.companion.feature.shared.pageTitleFocus
import app.hapi.companion.feature.shared.rememberPageTitleFocus
import app.hapi.companion.ui.components.EmptyView
import app.hapi.companion.ui.components.HapiListGroupHeader
import app.hapi.companion.ui.components.PillTabs
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.hapiTopBarColors
import app.hapi.companion.ui.theme.spacing
import app.hapi.companion.ui.components.HapiOverlayScaffold
import app.hapi.companion.ui.components.hapiPageHazeSource
import app.hapi.companion.ui.components.HapiFloatingTopBar
import app.hapi.companion.ui.components.HapiSearchField
import app.hapi.companion.ui.components.hapiOverlayTopBarColors
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.companion.ui.components.HapiDropdownMenu
import app.hapi.companion.ui.components.HapiMenuItem
import app.hapi.companion.ui.components.rememberHapiMenuAnchor
import app.hapi.protocol.git.GitFileStatus
import app.hapi.protocol.wire.FileSearchItem
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import kotlinx.coroutines.launch

/**
 * Session files browser (`chat/{sessionId}/files`), the Android take on web
 * `files.tsx`: **Changes** (branch header + staged/unstaged sections with
 * status letters and ±counts), **Browse** (lazily expanded directory tree,
 * dirs-first sort, hidden-file toggle), **Search** (debounced ripgrep query).
 * Rows open the file viewer — Changes rows carry their staged side so the
 * viewer opens on the right diff.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    viewModel: FilesViewModel,
    onBack: () -> Unit,
    onOpenFile: (path: String, staged: Boolean?) -> Unit,
    modifier: Modifier = Modifier,
    /** 全局 SSE 离线状态（S-25）；默认空流供预览/测试。 */
    offline: kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.emptyFlow(),
    /** 会话工作区根目录（`metadata.path`），给「复制绝对路径」用。 */
    workspacePath: String? = null,
    /** 把文件引用塞进下面的聊天输入框；没有聊天页时为 null，菜单项隐藏。 */
    onAddFileToComposer: ((path: String) -> Unit)? = null,
) {
    DisposableEffect(viewModel) {
        viewModel.start()
        onDispose { }
    }

    val changes by viewModel.changes.collectAsState()
    val browse by viewModel.browse.collectAsState()
    val search by viewModel.search.collectAsState()
    val isOffline by offline.collectAsState(initial = false)
    val connectionNotice = rememberConnectionNotice(isOffline)
    val titleFocus = rememberPageTitleFocus()
    val sort by viewModel.sort.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }

    // 长按菜单同时只开一个；用「分区 + 路径」做身份，暂存/未暂存两侧同名文件互不牵连。
    var menuRow by remember { mutableStateOf<String?>(null) }
    val menuActions = FileMenuActions(
        menuRow = menuRow,
        workspacePath = workspacePath,
        onOpenMenu = { menuRow = it },
        onDismissMenu = { menuRow = null },
        onAddToComposer = onAddFileToComposer,
    )

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var downloadingPath by remember { mutableStateOf<String?>(null) }
    val downloadFile: (path: String, fileName: String) -> Unit = { path, fileName ->
        if (downloadingPath == null) {
            downloadingPath = path
            scope.launch {
                val response = viewModel.readFileForDownload(path)
                // 没有正文（二进制或读取失败）不落空文件，直接报失败。
                val content = response?.content
                val saved = content != null && saveToDownloads(context, fileName, mimeTypeFor(fileName)) { out ->
                    writeBase64(content, out, response?.size) { _, _ -> }
                    true
                }
                downloadingPath = null
                snackbarHostState.showSnackbar(
                    context.getString(
                        if (saved) R.string.files_download_saved else R.string.files_download_failed,
                    ),
                )
            }
        }
    }

    HapiOverlayScaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { HapiSnackbarHost(snackbarHostState) },
        floatingTopBar = true,
        topBar = {
            HapiFloatingTopBar(
                title = "",
                navigation = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back_stroke), contentDescription = stringResource(R.string.files_back))
                    }
                },
                titleContent = {
                    Text(
                        stringResource(R.string.files_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier
                            .pageTitleFocus(titleFocus)
                            .semantics { heading() },
                    )
                },
                actions = {
                    IconButton(
                        onClick = {
                            when (tab) {
                                0 -> viewModel.refreshChanges()
                                1 -> viewModel.refreshBrowse()
                                else -> viewModel.refreshSearch()
                            }
                        },
                    ) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.files_refresh),
                            tint = MaterialTheme.hapi.progress,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .hapiPageHazeSource()
                .padding(top = padding.calculateTopPadding()),
        ) {
            ConnectionBanner(notice = connectionNotice)
            PillTabs(
                labels = listOf(
                    stringResource(R.string.files_tab_changes),
                    stringResource(R.string.files_tab_browse),
                    stringResource(R.string.files_tab_search),
                ),
                selectedIndex = tab,
                onSelect = { tab = it },
                modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.md),
            )
            HapiTabContent(
                targetState = tab,
                indexOf = { it },
                label = "files-tab",
            ) { selected ->
                when (selected) {
                    0 -> ChangesTab(changes, viewModel::refreshChanges, onOpenFile, menuActions)
                    1 -> BrowseTab(
                        browse,
                        sort = sort,
                        onSetSort = viewModel::setSort,
                        downloadingPath = downloadingPath,
                        onDownloadFile = downloadFile,
                        menuActions = menuActions,
                        onToggleDirectory = viewModel::toggleDirectory,
                        onToggleHidden = viewModel::setShowHidden,
                        onOpenFile = { path -> onOpenFile(path, null) },
                        onRetry = viewModel::refreshBrowse,
                    )
                    else -> SearchTab(
                        search,
                        sort = sort,
                        onSetSort = viewModel::setSort,
                        menuActions = menuActions,
                        onQueryChange = viewModel::setSearchQuery,
                        onOpenFile = { path -> onOpenFile(path, null) },
                        onRetry = viewModel::refreshSearch,
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------- file-action menu --

/** 长按菜单跨标签共用的接线（web `FileActionMenu` 的安卓版）。 */
private data class FileMenuActions(
    /** 打开菜单的行身份（见 [menuRowId]）；null = 全关。 */
    val menuRow: String?,
    val workspacePath: String?,
    val onOpenMenu: (String) -> Unit,
    val onDismissMenu: () -> Unit,
    val onAddToComposer: ((path: String) -> Unit)?,
)

/** 同一文件可能同时出现在暂存/未暂存两段，身份带上分区才只展开按下的那一行。 */
private fun menuRowId(path: String, section: String): String = "$section\u0000$path"

private const val SECTION_STAGED = "staged"
private const val SECTION_UNSTAGED = "unstaged"
private const val SECTION_BROWSE = "browse"
private const val SECTION_SEARCH = "search"

/** 行内长按菜单：复制相对/绝对路径，有聊天页时再加「添加到对话框」。 */
@Composable
private fun FileActionsMenu(
    actions: FileMenuActions,
    rowId: String,
    path: String,
    anchor: androidx.compose.ui.geometry.Rect? = null,
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current

    fun copy(value: String) {
        clipboard.setText(AnnotatedString(value))
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        actions.onDismissMenu()
    }

    HapiDropdownMenu(
        expanded = actions.menuRow == rowId,
        onDismissRequest = actions.onDismissMenu,
        anchor = anchor,
    ) {
        Text(
            text = stringResource(R.string.files_menu_title),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            color = MaterialTheme.hapi.hint,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        HapiMenuItem(
            text = { Text(stringResource(R.string.files_menu_copy_path)) },
            onClick = { copy(path) },
        )
        HapiMenuItem(
            text = { Text(stringResource(R.string.files_menu_copy_absolute_path)) },
            onClick = { copy(FilePaths.resolveAbsoluteFilePath(actions.workspacePath, path)) },
        )
        actions.onAddToComposer?.let { addToComposer ->
            HapiMenuItem(
                text = { Text(stringResource(R.string.files_menu_add_to_composer)) },
                onClick = {
                    actions.onDismissMenu()
                    addToComposer(path)
                },
            )
        }
    }
}

// --------------------------------------------------------------- sort menu --

/** 浏览/搜索共用的排序菜单：先选字段，再选该字段下的方向。 */
@Composable
private fun DirectorySortMenuButton(sort: DirectorySort, onChange: (DirectorySort) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val sortAnchor = rememberHapiMenuAnchor()
    Box(sortAnchor.modifier) {
        IconButton(onClick = { expanded = true }) {
            Icon(SortGlyph, contentDescription = stringResource(R.string.files_sort))
        }
        HapiDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            anchor = sortAnchor.bounds,
        ) {
            Text(
                text = stringResource(R.string.files_sort_by),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.hapi.hint,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
            DirectorySortField.entries.forEach { field ->
                HapiMenuItem(
                    text = { Text(stringResource(sortFieldLabelRes(field))) },
                    onClick = {
                        onChange(sort.copy(field = field))
                        expanded = false
                    },
                    trailingIcon = {
                        if (sort.field == field) Icon(Icons.Filled.Check, contentDescription = null)
                    },
                )
            }
            DirectorySortDirection.entries.forEach { direction ->
                HapiMenuItem(
                    text = { Text(stringResource(sortDirectionLabelRes(sort.field, direction))) },
                    onClick = {
                        onChange(sort.copy(direction = direction))
                        expanded = false
                    },
                    trailingIcon = {
                        if (sort.direction == direction) Icon(Icons.Filled.Check, contentDescription = null)
                    },
                )
            }
        }
    }
}

private fun sortFieldLabelRes(field: DirectorySortField): Int = when (field) {
    DirectorySortField.NAME -> R.string.files_sort_name
    DirectorySortField.MODIFIED -> R.string.files_sort_modified
    DirectorySortField.SIZE -> R.string.files_sort_size
}

private fun sortDirectionLabelRes(field: DirectorySortField, direction: DirectorySortDirection): Int =
    when (field) {
        DirectorySortField.NAME ->
            if (direction == DirectorySortDirection.ASC) R.string.files_sort_name_asc else R.string.files_sort_name_desc
        DirectorySortField.MODIFIED ->
            if (direction == DirectorySortDirection.ASC) R.string.files_sort_oldest else R.string.files_sort_newest
        DirectorySortField.SIZE ->
            if (direction == DirectorySortDirection.ASC) R.string.files_sort_smallest else R.string.files_sort_largest
    }

// ------------------------------------------------------------ Changes tab --

@Composable
private fun ChangesTab(
    state: ChangesUiState,
    onRetry: () -> Unit,
    onOpenFile: (path: String, staged: Boolean?) -> Unit,
    menuActions: FileMenuActions,
) {
    val colors = MaterialTheme.hapi

    Column(modifier = Modifier.fillMaxSize()) {
        state.error?.let { ErrorBanner(onRetry) }

        val initialLoading = state.loading && state.status == null
        InlineLoading(
            loading = initialLoading,
            label = stringResource(R.string.components_loading_connecting),
            slowLabel = stringResource(R.string.components_loading_directory_slow),
        )
        when {
            state.status == null -> if (!initialLoading) {
                CenteredHint(stringResource(R.string.files_git_unavailable))
            }

            else -> {
                val status = state.status

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                ) {
                    Icon(
                        GitBranchGlyph,
                        contentDescription = null,
                        tint = colors.hint,
                        modifier = Modifier.size(16.dp),
                    )
                    Column {
                        Text(
                            text = status.branch ?: stringResource(R.string.files_detached_head),
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = stringResource(
                                R.string.files_staged_unstaged,
                                status.totalStaged,
                                status.totalUnstaged,
                            ),
                            fontSize = 12.sp,
                            color = colors.hint,
                        )
                    }
                }

                if (status.stagedFiles.isEmpty() && status.unstagedFiles.isEmpty()) {
                    CenteredHint(stringResource(R.string.files_no_changes))
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (status.stagedFiles.isNotEmpty()) {
                            item(key = "staged-header") {
                                HapiListGroupHeader(
                                    stringResource(R.string.files_staged_header, status.stagedFiles.size),
                                    topPadding = 6.dp,
                                    bottomPadding = 6.dp,
                                )
                            }
                            items(
                                status.stagedFiles.size,
                                key = { "staged-${status.stagedFiles[it].fullPath}-$it" },
                            ) { index ->
                                val file = status.stagedFiles[index]
                                GitFileRow(file, SECTION_STAGED, menuActions) { onOpenFile(file.fullPath, true) }
                            }
                        }
                        if (status.unstagedFiles.isNotEmpty()) {
                            item(key = "unstaged-header") {
                                HapiListGroupHeader(
                                    stringResource(R.string.files_unstaged_header, status.unstagedFiles.size),
                                    topPadding = 6.dp,
                                    bottomPadding = 6.dp,
                                )
                            }
                            items(
                                status.unstagedFiles.size,
                                key = { "unstaged-${status.unstagedFiles[it].fullPath}-$it" },
                            ) { index ->
                                val file = status.unstagedFiles[index]
                                GitFileRow(file, SECTION_UNSTAGED, menuActions) { onOpenFile(file.fullPath, false) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GitFileRow(
    file: GitFileStatus,
    section: String,
    menuActions: FileMenuActions,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.hapi
    val rowId = menuRowId(file.fullPath, section)
    val rowAnchor = rememberHapiMenuAnchor()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(rowAnchor.modifier)
            .combinedClickable(
                onClick = onClick,
                onLongClick = { menuActions.onOpenMenu(rowId) },
            )
            .heightIn(min = 48.dp)
            .padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.fileName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = file.oldPath?.let { "$it → ${file.fullPath}" }
                ?: file.filePath.ifEmpty { stringResource(R.string.files_project_root) }
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = colors.hint,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        }
        if (file.linesAdded > 0 || file.linesRemoved > 0) {
            Text(
                text = buildString {
                    if (file.linesAdded > 0) append("+${file.linesAdded}")
                    if (file.linesAdded > 0 && file.linesRemoved > 0) append(' ')
                    if (file.linesRemoved > 0) append("-${file.linesRemoved}")
                },
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = colors.hint,
            )
        }
        StatusBadge(file)
        FileActionsMenu(menuActions, rowId, file.fullPath, anchor = rowAnchor.bounds)
    }
}

@Composable
private fun StatusBadge(file: GitFileStatus) {
    val color = statusColor(file.status, MaterialTheme.hapiSemantic)
    Text(
        text = statusLetter(file.status),
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        color = color,
        modifier = Modifier
            .border(1.dp, color, RoundedCornerShape(MaterialTheme.radii.bubbleTail))
            .padding(horizontal = MaterialTheme.spacing.sm, vertical = MaterialTheme.spacing.xxs),
    )
}

// ------------------------------------------------------------- Browse tab --

@Composable
private fun BrowseTab(
    state: BrowseUiState,
    sort: DirectorySort,
    onSetSort: (DirectorySort) -> Unit,
    downloadingPath: String?,
    onDownloadFile: (path: String, fileName: String) -> Unit,
    menuActions: FileMenuActions,
    onToggleDirectory: (String) -> Unit,
    onToggleHidden: (Boolean) -> Unit,
    onOpenFile: (path: String) -> Unit,
    onRetry: () -> Unit,
) {
    val colors = MaterialTheme.hapi

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = MaterialTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onToggleHidden(!state.showHidden) }
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                app.hapi.companion.ui.components.HapiCheckbox(checked = state.showHidden, onCheckedChange = onToggleHidden)
                Text(stringResource(R.string.files_show_hidden), fontSize = 13.sp, color = colors.hint)
            }
            DirectorySortMenuButton(sort, onSetSort)
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            // 展开目录时子行推入、下方行连续让位（2026-11-10）：原来整表一帧重排。
            items(
                count = state.rows.size,
                key = { index -> browseRowKey(state.rows[index]) },
            ) { index ->
                val row = state.rows[index]
                Box(
                    modifier = Modifier.animateItem(
                        fadeInSpec = Motion.effects(Motion.Quick),
                        placementSpec = Motion.Springs.smooth<IntOffset>(),
                        fadeOutSpec = Motion.effects(Motion.Quick),
                    ),
                ) {
                    when (row) {
                        is BrowseRow.Dir -> DirectoryRow(row, onToggleDirectory)
                        is BrowseRow.File -> FileRow(
                            row = row,
                            downloadingPath = downloadingPath,
                            onOpenFile = onOpenFile,
                            onDownloadFile = onDownloadFile,
                            menuActions = menuActions,
                        )
                        is BrowseRow.Loading -> Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(
                                    start = rowIndent(row.depth) + 16.dp,
                                    end = 16.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        }
                        is BrowseRow.Error -> Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(
                                    start = rowIndent(row.depth) + 16.dp,
                                    top = 4.dp,
                                    bottom = 4.dp,
                                    end = 8.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.runtime_files_error),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f),
                            )
                            HapiTextButton(onClick = onRetry) {
                                Text(
                                    stringResource(R.string.runtime_retry),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun rowIndent(depth: Int) = (depth * 16).dp

/** 稳定身份：展开/收起目录时靠它让既有行保持原位、只让新行进出。 */
private fun browseRowKey(row: BrowseRow): String = when (row) {
    is BrowseRow.Dir -> "dir:${row.path}"
    is BrowseRow.File -> "file:${row.path}"
    is BrowseRow.Loading -> "loading:${row.parentPath}:${row.depth}"
    is BrowseRow.Error -> "error:${row.parentPath}:${row.depth}"
}

@Composable
private fun DirectoryRow(row: BrowseRow.Dir, onToggle: (String) -> Unit) {
    val spoken = stringResource(
        if (row.expanded) R.string.files_dir_expanded_desc else R.string.files_dir_collapsed_desc,
        row.name,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle(row.path) }
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick {
                    onToggle(row.path)
                    true
                }
            }
            .heightIn(min = 48.dp)
            .padding(
                start = rowIndent(row.depth) + MaterialTheme.spacing.md,
                end = MaterialTheme.spacing.xxl,
                top = MaterialTheme.spacing.md,
                bottom = MaterialTheme.spacing.md,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xs),
    ) {
        Icon(
            if (row.expanded) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.hapi.hint,
            modifier = Modifier.size(18.dp),
        )
        Icon(
            FolderGlyph,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = row.name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    row: BrowseRow.File,
    downloadingPath: String?,
    onOpenFile: (String) -> Unit,
    onDownloadFile: (path: String, fileName: String) -> Unit,
    menuActions: FileMenuActions,
) {
    val spoken = listOfNotNull(row.name, formatFileMetadata(row.size, row.modified))
        .joinToString("，")
    val rowId = menuRowId(row.path, SECTION_BROWSE)
    val rowAnchor = rememberHapiMenuAnchor()
    val isDownloading = downloadingPath == row.path
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(rowAnchor.modifier)
            // 文件行前面留出目录箭头宽度，名字与同级目录对齐。
            .padding(start = rowIndent(row.depth) + 30.dp, end = MaterialTheme.spacing.xs)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 点击/长按区只包住名字列：下载按钮要保留独立语义，不能被整行清空吃掉。
        Box(
            modifier = Modifier
                .weight(1f)
                .combinedClickable(
                    onClick = { onOpenFile(row.path) },
                    onLongClick = { menuActions.onOpenMenu(rowId) },
                )
                .clearAndSetSemantics {
                    contentDescription = spoken
                    role = Role.Button
                    onClick {
                        onOpenFile(row.path)
                        true
                    }
                    onLongClick {
                        menuActions.onOpenMenu(rowId)
                        true
                    }
                }
                .padding(vertical = MaterialTheme.spacing.md),
            contentAlignment = Alignment.CenterStart,
        ) {
            Column {
                Text(
                    text = row.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                formatFileMetadata(row.size, row.modified)?.let {
                    Text(text = it, fontSize = 11.sp, color = MaterialTheme.hapi.hint)
                }
            }
        }
        if (isDownloading) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 1.5.dp,
                color = MaterialTheme.hapi.hint,
            )
        } else {
            IconButton(onClick = { onDownloadFile(row.path, row.name) }) {
                Icon(
                    DownloadGlyph,
                    contentDescription = stringResource(R.string.files_download_named, row.name),
                    tint = MaterialTheme.hapi.hint,
                )
            }
        }
        FileActionsMenu(menuActions, rowId, row.path, anchor = rowAnchor.bounds)
    }
}

// ------------------------------------------------------------- Search tab --

@Composable
private fun SearchTab(
    state: SearchUiState,
    sort: DirectorySort,
    onSetSort: (DirectorySort) -> Unit,
    menuActions: FileMenuActions,
    onQueryChange: (String) -> Unit,
    onOpenFile: (path: String) -> Unit,
    onRetry: () -> Unit,
) {
    val colors = MaterialTheme.hapi

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HapiSearchField(
                value = state.query,
                onValueChange = onQueryChange,
                label = stringResource(R.string.components_search_files_label),
                placeholder = stringResource(R.string.files_search_placeholder),
                modifier = Modifier.weight(1f),
            )
            // 有查询词才显示排序，和 web 一样避免空态多一个无用按钮。
            if (state.query.isNotBlank()) {
                Box(modifier = Modifier.width(48.dp)) {
                    DirectorySortMenuButton(sort, onSetSort)
                }
            }
        }
        InlineLoading(
            loading = state.loading,
            label = stringResource(
                if (state.searched) R.string.components_loading_reading
                else R.string.components_loading_connecting,
            ),
            slowLabel = stringResource(
                if (state.searched) R.string.components_loading_search_slow
                else R.string.components_loading_directory_slow,
            ),
        )

        when {
            state.query.isBlank() -> CenteredHint(stringResource(R.string.files_search_hint))
            state.error != null -> ErrorBanner(onRetry)
            state.searched && state.results.isEmpty() -> CenteredHint(stringResource(R.string.files_search_no_match))
            else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(state.results, key = { it.fullPath }) { item ->
                    SearchResultRow(item, menuActions) { onOpenFile(item.fullPath) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchResultRow(
    item: FileSearchItem,
    menuActions: FileMenuActions,
    onClick: () -> Unit,
) {
    val spoken = listOfNotNull(item.fullPath, formatFileMetadata(item.size, item.modified))
        .joinToString("，")
    val rowId = menuRowId(item.fullPath, SECTION_SEARCH)
    val rowAnchor = rememberHapiMenuAnchor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(rowAnchor.modifier)
            .combinedClickable(
                onClick = onClick,
                onLongClick = { menuActions.onOpenMenu(rowId) },
            )
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick {
                    onClick()
                    true
                }
                onLongClick {
                    menuActions.onOpenMenu(rowId)
                    true
                }
            }
            .heightIn(min = 48.dp)
            .padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.fullPath,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            formatFileMetadata(item.size, item.modified)?.let {
                Text(text = it, fontSize = 11.sp, color = MaterialTheme.hapi.hint)
            }
        }
        FileActionsMenu(menuActions, rowId, item.fullPath, anchor = rowAnchor.bounds)
    }
}

// ------------------------------------------------------------------ misc --

@Composable
private fun ErrorBanner(onRetry: () -> Unit) {
    // T-03：只显示用户能执行的提示与重试，原始命令/错误码留在日志里。
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(start = MaterialTheme.spacing.xxl, end = MaterialTheme.spacing.xs, top = MaterialTheme.spacing.xs, bottom = MaterialTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.runtime_files_error),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = MaterialTheme.spacing.md),
        )
        HapiTextButton(onClick = onRetry) {
            Text(
                stringResource(R.string.runtime_retry),
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

@Composable
private fun CenteredHint(text: String) {
    EmptyView(
        icon = Icons.Filled.Info,
        title = text,
        modifier = Modifier.fillMaxWidth(),
    )
}
