package app.hapi.companion.feature.files

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import app.hapi.companion.ui.components.HapiSearchField
import app.hapi.companion.ui.components.hapiOverlayTopBarColors
import app.hapi.protocol.git.GitFileStatus
import app.hapi.protocol.wire.FileSearchItem
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role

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
    var tab by rememberSaveable { mutableIntStateOf(0) }

    HapiOverlayScaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
            colors = hapiTopBarColors(),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.files_back))
                    }
                },
                title = {
                    Text(
                        stringResource(R.string.files_title),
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
            Crossfade(
                targetState = tab,
                animationSpec = tween(Motion.Quick),
                label = "files-tab",
            ) { selected ->
                when (selected) {
                    0 -> ChangesTab(changes, viewModel::refreshChanges, onOpenFile)
                    1 -> BrowseTab(
                        browse,
                        onToggleDirectory = viewModel::toggleDirectory,
                        onToggleHidden = viewModel::setShowHidden,
                        onOpenFile = { path -> onOpenFile(path, null) },
                        onRetry = viewModel::refreshBrowse,
                    )
                    else -> SearchTab(
                        search,
                        onQueryChange = viewModel::setSearchQuery,
                        onOpenFile = { path -> onOpenFile(path, null) },
                        onRetry = viewModel::refreshSearch,
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------ Changes tab --

@Composable
private fun ChangesTab(
    state: ChangesUiState,
    onRetry: () -> Unit,
    onOpenFile: (path: String, staged: Boolean?) -> Unit,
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
                                GitFileRow(file) { onOpenFile(file.fullPath, true) }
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
                                GitFileRow(file) { onOpenFile(file.fullPath, false) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GitFileRow(file: GitFileStatus, onClick: () -> Unit) {
    val colors = MaterialTheme.hapi

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.fileName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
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
                .clickable { onToggleHidden(!state.showHidden) }
                .heightIn(min = 48.dp)
                .padding(horizontal = MaterialTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = state.showHidden, onCheckedChange = onToggleHidden)
            Text(stringResource(R.string.files_show_hidden), fontSize = 13.sp, color = colors.hint)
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
                        fadeInSpec = Motion.enter(Motion.Quick),
                        placementSpec = Motion.spec(Motion.Short),
                        fadeOutSpec = Motion.exit(Motion.Quick),
                    ),
                ) {
                    when (row) {
                        is BrowseRow.Dir -> DirectoryRow(row, onToggleDirectory)
                        is BrowseRow.File -> FileRow(row, onOpenFile)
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
                            TextButton(onClick = onRetry) {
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

@Composable
private fun FileRow(row: BrowseRow.File, onOpenFile: (String) -> Unit) {
    val spoken = listOfNotNull(row.name, formatFileMetadata(row.size, row.modified))
        .joinToString("，")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenFile(row.path) }
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick {
                    onOpenFile(row.path)
                    true
                }
            }
            // Files align with sibling directory names (chevron width offset).
            .heightIn(min = 48.dp)
            .padding(
                start = rowIndent(row.depth) + 30.dp,
                end = MaterialTheme.spacing.xxl,
                top = MaterialTheme.spacing.md,
                bottom = MaterialTheme.spacing.md,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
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
}

// ------------------------------------------------------------- Search tab --

@Composable
private fun SearchTab(
    state: SearchUiState,
    onQueryChange: (String) -> Unit,
    onOpenFile: (path: String) -> Unit,
    onRetry: () -> Unit,
) {
    val colors = MaterialTheme.hapi

    Column(modifier = Modifier.fillMaxSize()) {
        HapiSearchField(
            value = state.query,
            onValueChange = onQueryChange,
            label = stringResource(R.string.components_search_files_label),
            placeholder = stringResource(R.string.files_search_placeholder),
            modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl, vertical = MaterialTheme.spacing.md),
        )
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
                    SearchResultRow(item) { onOpenFile(item.fullPath) }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(item: FileSearchItem, onClick: () -> Unit) {
    val spoken = listOfNotNull(item.fullPath, formatFileMetadata(item.size, item.modified))
        .joinToString("，")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick {
                    onClick()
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
        TextButton(onClick = onRetry) {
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
