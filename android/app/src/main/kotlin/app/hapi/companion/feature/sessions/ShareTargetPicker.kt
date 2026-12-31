package app.hapi.companion.feature.sessions

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.components.A11yCacheRepair
import app.hapi.companion.ui.components.HapiFullscreenOverlay
import app.hapi.companion.ui.components.HapiPrimaryButton
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.companion.ui.theme.radii

/**
 * 系统分享的「选择会话」页（2026-10-25，照微信那套）：
 * 搜索 + 会话列表 + 底部「发送给：X」+ 取消/发送。
 *
 * 之前那版是在会话列表顶上挂一条横幅，分享过来的东西不知道往哪放，
 * 也不像微信。这里换成独立的一页，选中谁、发给谁都写在明面上。
 */
@Composable
internal fun ShareTargetPicker(
    rows: List<SessionRowUi>,
    /** 分享进来的文字（预填进「说点什么」）。 */
    sharedText: String?,
    /** 分享进来的文件个数（弹窗里显示一行附件提示）。 */
    sharedFileCount: Int,
    /** 选好会话、确认文字之后发送。 */
    onSend: (sessionId: String, text: String?) -> Unit,
    /** 新建一个会话再发（走现有的建会话表单）。 */
    onNewSession: (text: String?) -> Unit,
    onCancel: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmOpen by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf(sharedText.orEmpty()) }
    val visible = rows.filter { row ->
        query.isBlank() || row.title.contains(query, ignoreCase = true) ||
            (row.subtitle?.contains(query, ignoreCase = true) == true)
    }
    val selectedRow = rows.firstOrNull { it.id == selected }
    val confirmTitle = selectedRow?.let {
        stringResource(R.string.sessions_share_send_to, it.title)
    } ?: stringResource(R.string.sessions_share_new_session)
    val confirmFocus = remember { FocusRequester() }
    LaunchedEffect(confirmOpen) {
        if (!confirmOpen) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        runCatching { confirmFocus.requestFocus() }
    }
    val submitShare: () -> Unit = {
        confirmOpen = false
        val text = draft.takeIf { it.isNotBlank() }
        val target = selected
        if (target != null) onSend(target, text) else onNewSession(text)
    }

    HapiFullscreenOverlay(
        onDismissRequest = {
            if (confirmOpen) confirmOpen = false else onCancel()
        },
    ) {
        A11yCacheRepair()
        Box(Modifier.fillMaxSize()) {
        PlainSurface(
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxSize()
                .then(if (confirmOpen) Modifier.clearAndSetSemantics {} else Modifier),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 8.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onCancel) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close_stroke),
                            contentDescription = stringResource(R.string.sessions_share_cancel),
                        )
                    }
                    Text(
                        text = stringResource(R.string.sessions_share_pick_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.sessions_share_search)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
                HorizontalDivider(modifier = Modifier.padding(top = 8.dp))

                // 新建一个会话再发（WeChat 的「新建对话」）。
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            draft = sharedText.orEmpty()
                            selected = null
                            confirmOpen = true
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("share-new-session"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.sessions_share_new_session),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                HorizontalDivider(color = MaterialTheme.hapi.divider)

                if (visible.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.sessions_share_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.hapi.hint,
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(visible, key = { it.id }) { row ->
                            ShareTargetRow(
                                row = row,
                                selected = row.id == selected,
                                onClick = {
                                    selected = row.id
                                    draft = sharedText.orEmpty()
                                    confirmOpen = true
                                },
                            )
                            HorizontalDivider(color = MaterialTheme.hapi.divider)
                        }
                    }
                }

                // 底栏：选好之后才亮「发送」。
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = selectedRow?.let {
                            stringResource(R.string.sessions_share_send_to, it.title)
                        } ?: stringResource(R.string.sessions_share_pick_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.hapi.hint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    HapiTextButton(onClick = onCancel) {
                        Text(stringResource(R.string.sessions_share_cancel))
                    }
                    HapiPrimaryButton(
                        text = stringResource(R.string.sessions_share_next),
                        onClick = { if (selected != null) confirmOpen = true },
                        enabled = selected != null,
                    )
                }
            }
        }

        // 确认弹层必须画在同一个全屏 Dialog 窗口里：HapiAlertDialog 挂在
        // HapiOverlayHost，会落到后面的 Activity 窗口，被全屏选择页盖住，
        // 表现为「点发送没反应、返回时弹窗闪一下」。
        AnimatedVisibility(
            visible = confirmOpen,
            enter = fadeIn(tween(Motion.Quick, easing = Motion.Effects)) +
                scaleIn(
                    initialScale = 0.92f,
                    animationSpec = tween(Motion.Quick, easing = Motion.Effects),
                ),
            exit = fadeOut(tween(Motion.Micro, easing = Motion.Effects)) +
                scaleOut(
                    targetScale = 0.94f,
                    animationSpec = tween(Motion.Micro, easing = Motion.Effects),
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            MaterialTheme.colorScheme.scrim.copy(
                                alpha = if (MaterialTheme.hapi.isDark) 0.26f else 0.32f,
                            ),
                        )
                        .pointerInput(Unit) {
                            detectTapGestures { confirmOpen = false }
                        },
                )
                PlainSurface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(MaterialTheme.radii.card),
                    border = hapiCardBorder(),
                    modifier = Modifier
                        .padding(horizontal = 28.dp, vertical = 24.dp)
                        .widthIn(max = 460.dp)
                        .fillMaxWidth()
                        .focusRequester(confirmFocus)
                        .focusable(),
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Text(
                            text = confirmTitle,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (sharedFileCount > 0) {
                            Text(
                                text = stringResource(R.string.sessions_share_files, sharedFileCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.hapi.hint,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        OutlinedTextField(
                            value = draft,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                                .testTag("share-message"),
                            onValueChange = { draft = it },
                            placeholder = { Text(stringResource(R.string.sessions_share_message_hint)) },
                            minLines = 2,
                            maxLines = 4,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HapiTextButton(onClick = { confirmOpen = false }) {
                                Text(stringResource(R.string.sessions_share_cancel))
                            }
                            HapiTextButton(
                                modifier = Modifier.testTag("share-send"),
                                onClick = submitShare,
                            ) {
                                Text(stringResource(R.string.sessions_share_send))
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun ShareTargetRow(row: SessionRowUi, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("share-row-" + row.id)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            row.subtitle?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.hapi.hint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            // 勾 + 加粗，不铺整行底色（2026-11-06）：浅色 10% 主色条读起来像荧光笔。
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = stringResource(R.string.sessions_share_selected),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
