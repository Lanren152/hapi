package app.hapi.companion.feature.scratchlist

import app.hapi.companion.ui.components.HapiSnackbarHost
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import app.hapi.companion.ui.components.HapiModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.content.Context
import app.hapi.companion.R
import app.hapi.companion.feature.sessions.localizedRelativeAge
import app.hapi.companion.ui.components.A11yCacheRepair
import app.hapi.companion.ui.components.ChoiceRow
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiTopBarColors
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.spacing
import app.hapi.companion.ui.components.HapiOverlayScaffold
import app.hapi.companion.ui.components.HapiFloatingTopBar
import app.hapi.companion.ui.components.hapiOverlayTopBarColors
import app.hapi.protocol.wire.ScratchlistAttachment
import app.hapi.protocol.wire.ScratchlistEntry
import coil.ImageLoader
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

/**
 * Hub-scoped media plumbing for scratchlist attachments: the authed Coil
 * loader plus the attachment URL builder (both from `HubGraph`). Null loader
 * (previews, tests) degrades thumbnails to filename chips.
 */
data class ScratchlistMedia(
    val imageLoader: ImageLoader?,
    val attachmentUrl: (attachmentId: String) -> String?,
)

private fun isImageMime(mimeType: String): Boolean = mimeType.startsWith("image/")

/**
 * Per-session scratchlist workbench (B-M4d): notes/drafts parked until the
 * operator promotes them. Entry cards (text preview, age, attachment thumbs)
 * open an edit sheet; the FAB drafts a new note; "To composer" inserts an
 * entry's text into the chat composer (wired by Navigation to the chat
 * ViewModel below this route).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScratchlistScreen(
    viewModel: ScratchlistViewModel,
    media: ScratchlistMedia,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** null ⇒ the affordance is hidden (no chat composer below this route). */
    onSendToComposer: ((ScratchlistEntry) -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsState()
    val editorState by viewModel.editor.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var viewerAttachment by remember { mutableStateOf<ScratchlistAttachment?>(null) }
    var actionsEntryId by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<ScratchlistEntry?>(null) }

    DisposableEffect(viewModel) {
        viewModel.start()
        onDispose { viewModel.stop() }
    }

    val context = LocalContext.current
    val view = LocalView.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(viewModel, context, view) {
        viewModel.events.collect { event ->
            when (event) {
                is ScratchlistEvent.Notice ->
                    snackbarHostState.showSnackbar(scratchlistNoticeText(context, event.notice))
                ScratchlistEvent.Deleted ->
                    view.announceForAccessibility(context.getString(R.string.scratchlist_deleted))
            }
        }
    }

    // 行操作的结果直接播报（走 View，与 ChatScreen 的完成提示同一做法）；
    // snackbar 只负责屏幕上的可见反馈。
    fun announce(text: String) {
        view.announceForAccessibility(text)
    }

    fun moveEntry(entry: ScratchlistEntry, up: Boolean) {
        if (viewModel.moveEntry(entry.entryId, up)) {
            announce(context.getString(if (up) R.string.scratchlist_moved_up else R.string.scratchlist_moved_down))
        }
    }

    fun copyEntry(entry: ScratchlistEntry) {
        if (entry.text.isBlank()) {
            announce(context.getString(R.string.scratchlist_copy_empty_hint))
            return
        }
        if (runCatching { clipboard.setText(AnnotatedString(entry.text)) }.isFailure) {
            announce(context.getString(R.string.scratchlist_copy_failed))
            return
        }
        announce(context.getString(R.string.scratchlist_copied))
        scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.scratchlist_copied)) }
    }

    HapiOverlayScaffold(
        modifier = modifier.fillMaxSize(),
        floatingTopBar = true,
        topBar = {
            HapiFloatingTopBar(
                title = "",
                navigation = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.scratchlist_back))
                    }
                },
                titleContent = {
                    Column {
                        Text(
                            stringResource(R.string.scratchlist_title),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            text = when {
                                !state.isLoading && state.entries.isEmpty() ->
                                    stringResource(R.string.scratchlist_count_none)
                                state.entries.size == 1 -> stringResource(R.string.scratchlist_count_one)
                                else -> stringResource(R.string.scratchlist_count_many, state.entries.size)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        },
        snackbarHost = { HapiSnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(onClick = { viewModel.openEditor(null) }) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.scratchlist_new_note))
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
        ) {
            if (state.uploadsInFlight.isNotEmpty()) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.hapi.progress,
                )
            }
            when {
                state.isLoading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
                state.loadFailed -> LoadFailed(onRetry = viewModel::retry)
                state.entries.isEmpty() -> EmptyScratchlist()
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
                ) {
                    itemsIndexed(state.entries, key = { _, entry -> entry.entryId }) { index, entry ->
                        val canMoveUp = index > 0
                        val canMoveDown = index < state.entries.lastIndex
                        ScratchlistEntryCard(
                            entry = entry,
                            media = media,
                            modifier = Modifier.animateItem(
                                fadeInSpec = app.hapi.companion.ui.theme.Motion.spec(app.hapi.companion.ui.theme.Motion.Short),
                                placementSpec = app.hapi.companion.ui.theme.Motion.spec(app.hapi.companion.ui.theme.Motion.Short),
                                fadeOutSpec = app.hapi.companion.ui.theme.Motion.spec(app.hapi.companion.ui.theme.Motion.Quick),
                            ),
                            onOpen = { viewModel.openEditor(entry) },
                            onSendToComposer = onSendToComposer?.let { send -> { send(entry) } },
                            onOpenAttachment = { viewerAttachment = it },
                            onOpenActions = { actionsEntryId = entry.entryId },
                            // 读屏用户不经过弹层也能直接触发四个动作；
                            // 首/末条仍保留上移/下移，但只播报边界，不假装移动。
                            rowActions = listOf(
                                CustomAccessibilityAction(stringResource(R.string.scratchlist_action_move_up)) {
                                    if (canMoveUp) {
                                        moveEntry(entry, up = true)
                                    } else {
                                        announce(context.getString(R.string.scratchlist_already_first))
                                    }
                                    true
                                },
                                CustomAccessibilityAction(stringResource(R.string.scratchlist_action_move_down)) {
                                    if (canMoveDown) {
                                        moveEntry(entry, up = false)
                                    } else {
                                        announce(context.getString(R.string.scratchlist_already_last))
                                    }
                                    true
                                },
                                CustomAccessibilityAction(stringResource(R.string.scratchlist_action_copy)) {
                                    copyEntry(entry)
                                    true
                                },
                                CustomAccessibilityAction(stringResource(R.string.scratchlist_delete)) {
                                    pendingDelete = entry
                                    true
                                },
                            ),
                        )
                    }
                }
            }
        }
    }

    // 弹层只记 entryId，正文从当前列表取：条目在别处被编辑/删除时不会显示旧内容。
    val actionEntry = actionsEntryId?.let { id -> state.entries.firstOrNull { it.entryId == id } }
    if (actionEntry != null) {
        val actionIndex = state.entries.indexOfFirst { it.entryId == actionEntry.entryId }
        ScratchlistEntryActionsSheet(
            entry = actionEntry,
            canMoveUp = actionIndex > 0,
            canMoveDown = actionIndex < state.entries.lastIndex,
            onDismiss = { actionsEntryId = null },
            onMoveUp = { moveEntry(actionEntry, up = true) },
            onMoveDown = { moveEntry(actionEntry, up = false) },
            onCopy = { copyEntry(actionEntry) },
            onDelete = { pendingDelete = actionEntry },
        )
    }

    pendingDelete?.let { entry ->
        DeleteEntryDialog(
            onDismiss = { pendingDelete = null },
            onConfirm = {
                pendingDelete = null
                viewModel.deleteEntry(entry.entryId)
            },
        )
    }

    editorState?.let { editor ->
        ScratchlistEditorSheet(
            editor = editor,
            media = media,
            onDismiss = viewModel::dismissEditor,
            onTextChange = viewModel::setEditorText,
            onSave = viewModel::saveEditor,
            onDelete = editor.entryId?.let { id -> { viewModel.deleteEntry(id) } },
            onAddAttachment = viewModel::addAttachment,
            onRemoveAttachment = viewModel::removeAttachment,
            onOpenAttachment = { viewerAttachment = it },
        )
    }

    viewerAttachment?.let { attachment ->
        AttachmentViewerDialog(
            attachment = attachment,
            media = media,
            onDismiss = { viewerAttachment = null },
        )
    }
}

// ------------------------------------------------------------------- card --

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ScratchlistEntryCard(
    entry: ScratchlistEntry,
    media: ScratchlistMedia,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onSendToComposer: (() -> Unit)?,
    onOpenAttachment: (ScratchlistAttachment) -> Unit,
    onOpenActions: () -> Unit,
    rowActions: List<CustomAccessibilityAction>,
) {
    // 卡片材质跟全 App 一套（2026-11-06）：radii.card + 0.5dp 细线，不用阴影抬升。
    val shape = RoundedCornerShape(MaterialTheme.radii.card)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = shape,
        border = hapiCardBorder(),
        modifier = modifier
            .fillMaxWidth()
            // 先裁圆角再挂点击，长按水波纹才不会露出方角。
            .clip(shape)
            .combinedClickable(onClick = onOpen, onLongClick = onOpenActions)
            // 合并正文让整行一次读完；自定义操作挂在行节点上，
            // 行内的「⋯」和「复制到输入框」仍是独立的可聚焦按钮。
            .semantics(mergeDescendants = true) {
                role = Role.Button
                customActions = rowActions
            },
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = MaterialTheme.spacing.lg)) {
            if (entry.attachments.isNotEmpty()) {
                AttachmentStrip(
                    attachments = entry.attachments,
                    media = media,
                    thumbSize = 64.dp,
                    onOpenAttachment = onOpenAttachment,
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
            if (entry.text.isNotBlank()) {
                Text(
                    text = entry.text,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    text = stringResource(R.string.scratchlist_attachment_only),
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.hapi.hint,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = localizedRelativeAge(entry.updatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                )
                Spacer(modifier = Modifier.weight(1f))
                if (onSendToComposer != null) {
                    TextButton(onClick = onSendToComposer) {
                        Text(stringResource(R.string.scratchlist_to_composer), style = MaterialTheme.typography.labelMedium)
                    }
                }
                IconButton(
                    onClick = onOpenActions,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_horiz),
                        contentDescription = stringResource(R.string.scratchlist_actions),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------ row actions --

/**
 * 行操作弹层：固定四行。首/末条只把上移/下移置灰不隐藏，弹层高度和
 * 手指落点不会因行位置变化；复制对纯附件条目同理，置灰并说明原因。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScratchlistEntryActionsSheet(
    entry: ScratchlistEntry,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onDismiss: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    HapiModalBottomSheet(onDismissRequest = onDismiss) {
        A11yCacheRepair()
        Column(Modifier.fillMaxWidth().padding(bottom = MaterialTheme.spacing.section)) {
            Text(
                text = if (entry.text.isBlank()) {
                    stringResource(R.string.scratchlist_attachment_only)
                } else {
                    entry.text
                },
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxxl, vertical = MaterialTheme.spacing.md),
            )
            ChoiceRow(
                label = stringResource(R.string.scratchlist_action_move_up),
                selected = false,
                enabled = canMoveUp,
                description = stringResource(R.string.scratchlist_move_hint),
                onClick = {
                    onDismiss()
                    onMoveUp()
                },
            )
            ChoiceRow(
                label = stringResource(R.string.scratchlist_action_move_down),
                selected = false,
                enabled = canMoveDown,
                description = stringResource(R.string.scratchlist_move_hint),
                onClick = {
                    onDismiss()
                    onMoveDown()
                },
            )
            ChoiceRow(
                label = stringResource(R.string.scratchlist_action_copy),
                selected = false,
                enabled = entry.text.isNotBlank(),
                description = stringResource(
                    if (entry.text.isNotBlank()) {
                        R.string.scratchlist_copy_hint
                    } else {
                        R.string.scratchlist_copy_empty_hint
                    },
                ),
                onClick = {
                    onDismiss()
                    onCopy()
                },
            )
            ChoiceRow(
                label = stringResource(R.string.scratchlist_delete),
                selected = false,
                onClick = {
                    onDismiss()
                    onDelete()
                },
            )
        }
    }
}

/** 删除前确认；破坏性动作只在文字上用 error 色，底仍是普通对话框。 */
@Composable
private fun DeleteEntryDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.scratchlist_delete_confirm_title)) },
        text = { Text(stringResource(R.string.scratchlist_delete_confirm_body)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.scratchlist_delete),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.scratchlist_cancel)) }
        },
    )
}

// ------------------------------------------------------------ attachments --

/**
 * Horizontal thumbnails: images render through the authed Coil loader, other
 * mime types (pdf/text) and loader-less previews degrade to filename chips.
 */
@Composable
private fun AttachmentStrip(
    attachments: List<ScratchlistAttachment>,
    media: ScratchlistMedia,
    thumbSize: androidx.compose.ui.unit.Dp,
    onOpenAttachment: (ScratchlistAttachment) -> Unit,
    onRemoveAttachment: ((ScratchlistAttachment) -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
    ) {
        attachments.forEach { attachment ->
            AttachmentThumb(
                attachment = attachment,
                media = media,
                thumbSize = thumbSize,
                onOpen = { onOpenAttachment(attachment) },
                onRemove = onRemoveAttachment?.let { remove -> { remove(attachment) } },
            )
        }
    }
}

/** One thumbnail (image via Coil, otherwise a filename chip) with an optional ✕ badge. */
@Composable
private fun AttachmentThumb(
    attachment: ScratchlistAttachment,
    media: ScratchlistMedia,
    thumbSize: androidx.compose.ui.unit.Dp,
    onOpen: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    val url = media.attachmentUrl(attachment.id)
    Box {
        if (media.imageLoader != null && url != null && isImageMime(attachment.mimeType)) {
            AsyncImage(
                model = url,
                imageLoader = media.imageLoader,
                contentDescription = attachment.filename,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(thumbSize)
                    .clip(RoundedCornerShape(MaterialTheme.radii.small))
                    .clickable { onOpen() },
            )
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(MaterialTheme.radii.small),
                modifier = Modifier.size(thumbSize),
                onClick = onOpen,
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(MaterialTheme.spacing.xs)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = app.hapi.companion.feature.chat.composer.DocumentGlyph,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = attachment.filename,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (onRemove != null) {
            Surface(
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shape = CircleShape,
                onClick = onRemove,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(MaterialTheme.spacing.xxs)
                    .size(20.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(text = "✕", fontSize = 11.sp)
                }
            }
        }
    }
}

// ----------------------------------------------------------------- editor --

/**
 * Edit sheet: text field + attachment strip (photo picker, remove, spinner
 * while a file imports/uploads) + Delete for existing entries + Save.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScratchlistEditorSheet(
    editor: ScratchlistEditorState,
    media: ScratchlistMedia,
    onDismiss: () -> Unit,
    onTextChange: (String) -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)?,
    onAddAttachment: (android.net.Uri) -> Unit,
    onRemoveAttachment: (ScratchlistAttachment) -> Unit,
    onOpenAttachment: (ScratchlistAttachment) -> Unit,
) {
    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri -> uri?.let(onAddAttachment) }

    HapiModalBottomSheet(onDismissRequest = onDismiss) {
        // 弹窗稳定后补一次读屏缓存重建。见 A11yCacheRepair。
        A11yCacheRepair()
        Column(modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xxl)) {
            Text(
                text = stringResource(
                    if (editor.entryId == null) R.string.scratchlist_new_note else R.string.scratchlist_edit_note,
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = editor.text,
                onValueChange = onTextChange,
                placeholder = { Text(stringResource(R.string.scratchlist_placeholder)) },
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
            ) {
                editor.attachments.forEach { attachment ->
                    AttachmentThumb(
                        attachment = attachment,
                        media = media,
                        thumbSize = 72.dp,
                        onOpen = { onOpenAttachment(attachment) },
                        onRemove = { onRemoveAttachment(attachment) },
                    )
                }
                if (editor.isUploading) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(MaterialTheme.radii.small),
                        modifier = Modifier.size(72.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    }
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(MaterialTheme.radii.small),
                        onClick = {
                            pickImage.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.size(72.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.scratchlist_add_photo))
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.scratchlist_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.scratchlist_cancel)) }
                Spacer(modifier = Modifier.width(6.dp))
                Button(onClick = onSave, enabled = !editor.isUploading) {
                    Text(stringResource(R.string.scratchlist_save))
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

// ----------------------------------------------------------------- viewer --

/** Full-screen attachment viewer (the generated-image viewer pattern). */
@Composable
private fun AttachmentViewerDialog(
    attachment: ScratchlistAttachment,
    media: ScratchlistMedia,
    onDismiss: () -> Unit,
) {
    val url = media.attachmentUrl(attachment.id)
    if (media.imageLoader == null || url == null || !isImageMime(attachment.mimeType)) {
        onDismiss()
        return
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.92f))
                .clickable { onDismiss() },
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = url,
                imageLoader = media.imageLoader,
                contentDescription = attachment.filename,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(MaterialTheme.spacing.md),
            )
        }
    }
}

// ----------------------------------------------------------------- states --

@Composable
private fun LoadFailed(onRetry: () -> Unit) {
    // 统一空态形状（2026-11-06 设计审查）：裸文字 → EmptyView，带图标、说明和一个动作。
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        app.hapi.companion.ui.components.EmptyView(
            icon = Icons.Filled.Warning,
            title = stringResource(R.string.scratchlist_load_failed),
            message = stringResource(R.string.scratchlist_check_connection),
            actionLabel = stringResource(R.string.scratchlist_retry),
            onAction = onRetry,
        )
    }
}

@Composable
private fun EmptyScratchlist() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        app.hapi.companion.ui.components.EmptyView(
            icon = Icons.Filled.Edit,
            title = stringResource(R.string.scratchlist_empty_title),
            message = stringResource(R.string.scratchlist_empty_hint),
        )
    }
}

// -------------------------------------------------------------- previews --

private val previewEntry = ScratchlistEntry(
    entryId = "e1",
    text = "Try the alternative pagination cursor approach — ask the agent to benchmark both before committing.",
    createdAt = 1_755_000_000_000,
    updatedAt = 1_755_003_600_000,
    attachments = listOf(
        ScratchlistAttachment(
            id = "a1",
            filename = "sketch.png",
            mimeType = "image/png",
            size = 120_000,
            path = "hapi-hub:scratchlist/a1",
        ),
    ),
)

@Preview(showBackground = true)
@Composable
private fun ScratchlistEntryCardPreview() {
    HapiTheme {
        Surface {
            Column(
                modifier = Modifier.padding(MaterialTheme.spacing.xl),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
            ) {
                ScratchlistEntryCard(
                    entry = previewEntry,
                    media = ScratchlistMedia(imageLoader = null) { null },
                    onOpen = {},
                    onSendToComposer = {},
                    onOpenAttachment = {},
                    onOpenActions = {},
                    rowActions = emptyList(),
                )
                ScratchlistEntryCard(
                    entry = previewEntry.copy(entryId = "e2", text = "", attachments = emptyList()),
                    media = ScratchlistMedia(imageLoader = null) { null },
                    onOpen = {},
                    onSendToComposer = null,
                    onOpenAttachment = {},
                    onOpenActions = {},
                    rowActions = emptyList(),
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun EmptyScratchlistPreview() {
    HapiTheme {
        Surface { EmptyScratchlist() }
    }
}

// ------------------------------------------------------------- notices --

/** Localize a [ScratchlistNotice] (B-M5a). */
internal fun scratchlistNoticeText(context: Context, notice: ScratchlistNotice): String = when (notice) {
    ScratchlistNotice.AtCapDeleteFirst -> context.getString(R.string.scratchlist_notice_full_delete_first)
    ScratchlistNotice.AtCap -> context.getString(R.string.scratchlist_notice_full)
    ScratchlistNotice.NeedsContent -> context.getString(R.string.scratchlist_notice_needs_content)
    ScratchlistNotice.SaveFailed -> context.getString(R.string.scratchlist_notice_save_failed)
    ScratchlistNotice.DeleteFailed -> context.getString(R.string.scratchlist_notice_delete_failed)
    ScratchlistNotice.MoveFailed -> context.getString(R.string.scratchlist_move_failed)
    ScratchlistNotice.AttachFailed -> context.getString(R.string.scratchlist_notice_attach_failed)
    ScratchlistNotice.RemoveAttachmentFailed ->
        context.getString(R.string.scratchlist_notice_remove_attachment_failed)
    ScratchlistNotice.UploadTooLarge -> context.getString(R.string.scratchlist_notice_too_large)
    ScratchlistNotice.UploadFailed -> context.getString(R.string.scratchlist_notice_upload_failed)
    is ScratchlistNotice.ImportRejected -> when (val reason = notice.reason) {
        ScratchlistImportRejection.Unreadable -> context.getString(R.string.scratchlist_reject_unreadable)
        ScratchlistImportRejection.ImageTooLarge -> context.getString(R.string.scratchlist_reject_image_too_large)
        is ScratchlistImportRejection.TooManyAttachments ->
            context.getString(R.string.scratchlist_reject_max_attachments, reason.max)
        ScratchlistImportRejection.FileTypeNotAllowed -> context.getString(R.string.scratchlist_reject_type)
        is ScratchlistImportRejection.FileTooLarge ->
            context.getString(R.string.scratchlist_reject_file_too_large, reason.maxMb)
        ScratchlistImportRejection.BudgetExhausted -> context.getString(R.string.scratchlist_reject_budget)
    }
}
