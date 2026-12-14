package app.hapi.companion.feature.directorybrowser

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import app.hapi.companion.ui.components.HapiModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.components.A11yCacheRepair
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.companion.ui.components.HapiMenuItem
import app.hapi.companion.ui.components.HapiPrimaryButton
import app.hapi.companion.ui.components.HapiSwitch

/** Reusable presentation for [RemoteDirectoryBrowserController]. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RemoteDirectoryBrowserSheet(
    state: RemoteDirectoryBrowserState,
    onDismiss: () -> Unit,
    /** 标题；null 用「选择目录」（新会话流程）。 */
    title: String? = null,
    /** 浏览产出的场景隐藏「选择当前目录」按钮。 */
    showConfirm: Boolean = true,
    onNavigate: (String) -> Unit,
    onNavigateEntry: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onIncludeHiddenChange: (Boolean) -> Unit,
    onSelect: (String) -> Unit,
) {
    HapiModalBottomSheet(onDismissRequest = onDismiss) {
        A11yCacheRepair()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title ?: stringResource(R.string.directory_browser_choose_directory), style = MaterialTheme.typography.titleMedium)
            if (state.roots.size > 1) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.roots.forEach { root ->
                        FilterChip(
                            selected = RemoteDirectoryPath.isWithinRoot(state.path, root),
                            onClick = { onNavigate(root) },
                            label = { Text(root, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                state.breadcrumbs.forEach { breadcrumb ->
                    HapiTextButton(onClick = { onNavigate(breadcrumb.path) }) {
                        Text(breadcrumb.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onNavigateUp, enabled = state.canGoUp && !state.loading) {
                    Icon(
                        Icons.Default.KeyboardArrowUp,
                        contentDescription = stringResource(R.string.directory_browser_up),
                    )
                }
                IconButton(onClick = onRefresh, enabled = !state.loading) {
                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.directory_browser_refresh))
                }
                Text(
                    state.path,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(
                    modifier = Modifier
                        .toggleable(
                            value = state.includeHidden,
                            enabled = !state.loading,
                            role = Role.Switch,
                            onValueChange = onIncludeHiddenChange,
                        )
                        .heightIn(min = 48.dp)
                        .padding(start = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.directory_browser_show_hidden),
                        style = MaterialTheme.typography.labelSmall,
                    )
                    HapiSwitch(
                        checked = state.includeHidden,
                        onCheckedChange = null,
                        enabled = !state.loading,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                }
            }
            when {
                state.loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                state.error != null -> Text(
                    state.error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
                state.entries.isEmpty() -> Text(
                    stringResource(R.string.directory_browser_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    state.entries.forEachIndexed { index, entry ->
                        if (index > 0) HorizontalDivider()
                        HapiMenuItem(
                            text = { Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            onClick = { onNavigateEntry(entry.name) },
                        )
                    }
                }
            }
            if (showConfirm) {
                HapiPrimaryButton(
                    text = stringResource(R.string.directory_browser_select_current),
                    onClick = { onSelect(state.path) },
                    enabled = !state.loading && state.error == null,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
