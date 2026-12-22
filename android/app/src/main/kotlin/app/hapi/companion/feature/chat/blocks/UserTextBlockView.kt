package app.hapi.companion.feature.chat.blocks

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import kotlinx.serialization.json.contentOrNull
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.R
import app.hapi.companion.di.LocalMessageTextScale
import app.hapi.companion.feature.chat.LocalChatInteractions
import app.hapi.companion.feature.chat.MessageFrame
import app.hapi.companion.feature.chat.PeerStamp
import app.hapi.companion.feature.chat.parsePeerStamp
import app.hapi.companion.feature.chat.rememberMessageTimestamp
import app.hapi.companion.feature.chat.splitParagraphs
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.companion.ui.components.HapiStatusPill
import app.hapi.companion.ui.components.HapiTone
import app.hapi.companion.ui.components.HAPI_PRESS_SCALE_LARGE
import app.hapi.companion.ui.components.hapiPressScale
import app.hapi.companion.ui.theme.HapiTypography
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.ui.theme.hapiLightGlassCard
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.feature.chat.attachments.PreviewImage
import app.hapi.companion.feature.chat.attachments.rememberPreviewImage
import app.hapi.protocol.chat.ChatAttachment
import app.hapi.protocol.chat.UserTextBlock
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription

/**
 * Operator prompt: right-aligned bubble (whitespace preserved — prompts are
 * not rendered as markdown, matching the web user bubble), attachments as
 * image thumbnails (decoded from the wire `previewUrl` data URL — both
 * Android- and web-sent messages carry one, and optimistic rows do too, so
 * thumbnails appear instantly on send) or filename chips, and a failed-send
 * tap-to-retry hint (B-M3f upgrades the former chips-only rendering).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun UserTextBlockView(
    block: UserTextBlock,
    modifier: Modifier = Modifier,
    /** 尾部「⋯」：打开这条消息的操作菜单（引用 / 从这条分叉）。 */
    onMore: (() -> Unit)? = null,
) {
    // 编排通知（2026-11-05）：父会话收到的子会话完成/等待授权消息，角色也是
    // user，但**不是我说的话**。混进右侧气泡会让人以为自己发过，所以单独
    // 渲染成一条系统提示。
    if (block.meta.isOrchestratorNote()) {
        OrchestratorNote(block.id, block.text, block.createdAt)
        return
    }
    // 同级窗口发来的消息（2026-12-01）：别混进“我说的话”的右侧气泡。
    val peerStamp = remember(block.meta) { parsePeerStamp(block.meta) }
    if (peerStamp != null) {
        PeerMessageCard(block = block, peer = peerStamp)
        return
    }
    // spawn_peer 的 Parent 头：从正文里摘出来单独渲染，正文只留 remit。
    val parentStamp = remember(block.text) { app.hapi.companion.feature.chat.parseParentStamp(block.text) }
    val displayText = remember(block.text) { app.hapi.companion.feature.chat.stripParentStamp(block.text) }
    val interactions = LocalChatInteractions.current
    val textScale = LocalMessageTextScale.current.coerceIn(0.8f, 1.4f)

    // V2 §P2.3：刚发出的消息 140ms 淡入 + 0.97→1。只给乐观行（localId != null）
    // 且第一次出现时播——滚动回来、重进会话都不重播（id 记账见文件末尾）。
    val freshSend = remember(block.id) {
        block.localId != null && AppearedUserMessages.mark(block.id)
    }
    val appear = remember(block.id) { Animatable(if (freshSend) 0f else 1f) }
    LaunchedEffect(block.id) {
        if (freshSend) {
            appear.animateTo(1f, tween(140, easing = Motion.Effects))
        }
    }
    MessageFrame(
        text = displayText,
        isUser = true,
        createdAt = block.createdAt,
        modifier = modifier.graphicsLayer {
            val p = appear.value
            alpha = p
            val scale = 0.97f + 0.03f * p
            scaleX = scale
            scaleY = scale
        },
        probeId = block.id,
        onMore = onMore,
    ) {
        parentStamp?.let { stamp ->
            val open = app.hapi.companion.di.LocalSessionLinkOpener.current
            ParentChip(
                stamp = stamp,
                onClick = open?.let { navigate -> { navigate(stamp.sessionId) } },
            )
        }
        // 附件放在文字**上方、横排**（2026-11-04）：原来一张图一行、竖着排，
        // 四张图就吃掉半屏。横排小图一行最多四张，多了换行。
        block.attachments?.takeIf { it.isNotEmpty() }?.let { attachments ->
            var previewImageId by remember(block.id) { mutableStateOf<String?>(null) }
            val previewableImages = remember(attachments) {
                attachments
                    .filter { it.mimeType.startsWith("image/") && it.previewUrl != null }
                    .map {
                        PreviewableImage(
                            id = it.id,
                            fileName = it.filename,
                            dataUrl = it.previewUrl,
                        )
                    }
            }
            androidx.compose.foundation.layout.FlowRow(
                modifier = Modifier.padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                maxItemsInEachRow = 4,
            ) {
                attachments.forEach { attachment ->
                    val canPreview = attachment.mimeType.startsWith("image/") && attachment.previewUrl != null
                    AttachmentView(
                        attachment = attachment,
                        onImageClick = if (canPreview) {
                            { previewImageId = attachment.id }
                        } else {
                            null
                        },
                    )
                }
            }
            previewImageId?.let { activeId ->
                val startIndex = previewableImages.indexOfFirst { it.id == activeId }
                if (startIndex >= 0) {
                    AttachmentImagePreviewDialog(
                        items = previewableImages,
                        startIndex = startIndex,
                        onDismiss = { previewImageId = null },
                    )
                } else {
                    previewImageId = null
                }
            }
        }
        // 每段一个焦点：展开后按空行切段逐段渲染，保留读屏逐段探索契约；
        // 超过 5 行的长消息默认收起（不设开关），点「展开更多」平滑撑开，尾部复制始终复制原文。
        if (displayText.isNotBlank()) {
            UserMessageBody(
                blockId = block.id,
                paragraphs = splitParagraphs(displayText),
                textScale = textScale,
            )
        }
        if (block.status == "failed") {
            val retryLocalId = block.localId
            val retryModifier = if (interactions != null && retryLocalId != null) {
                Modifier.clickable { interactions.retryFailedMessage(retryLocalId) }
            } else {
                Modifier
            }
            Text(
                text = stringResource(
                    if (interactions != null && retryLocalId != null) {
                        R.string.chat_not_delivered_retry
                    } else {
                        R.string.chat_not_delivered
                    },
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = retryModifier.padding(top = 2.dp, end = 4.dp),
            )
        }
    }
}

private const val USER_COLLAPSED_LINES = 5

/**
 * 用户消息正文：超过 5 行默认收起，提供「展开更多 / 收起」平滑伸缩；
 * 展开态按空行切段，一段一个读屏焦点（a11y 契约）。
 */
@Composable
private fun UserMessageBody(
    blockId: String,
    paragraphs: List<String>,
    textScale: Float,
) {
    val bodyStyle = HapiTypography.body.copy(
        fontSize = HapiTypography.body.fontSize * textScale,
        lineHeight = HapiTypography.body.lineHeight * textScale,
    )
    val collapsedText = remember(paragraphs) { paragraphs.joinToString("\n\n") }
    var expanded by rememberSaveable(blockId) { mutableStateOf(false) }
    var overflows by remember(blockId, collapsedText, textScale) { mutableStateOf(false) }
    val showToggle = overflows || expanded
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = Motion.Springs.smooth<Float>(),
        label = "user-msg-collapse-chevron",
    )
    val toggleInteraction = remember { MutableInteractionSource() }
    val actionLabel = stringResource(
        if (expanded) R.string.chat_user_collapse else R.string.chat_user_expand_more,
    )
    val stateLabel = stringResource(
        if (expanded) R.string.detail_section_expanded else R.string.detail_section_collapsed,
    )

    Column(
        modifier = Modifier.animateContentSize(Motion.Springs.smooth()),
    ) {
        if (expanded) {
            Paragraphs(paragraphs, bodyStyle)
        } else {
            Text(
                text = collapsedText,
                style = bodyStyle,
                maxLines = USER_COLLAPSED_LINES,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { layoutResult ->
                    if (layoutResult.hasVisualOverflow && !overflows) {
                        overflows = true
                    }
                },
            )
        }
        AnimatedVisibility(
            visible = showToggle,
            enter = fadeIn(tween(Motion.Quick)),
            exit = fadeOut(tween(Motion.Micro)),
        ) {
            val tint = LocalContentColor.current.copy(alpha = 0.78f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(
                        interactionSource = toggleInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = { expanded = !expanded },
                    )
                    .hapiPressScale(toggleInteraction, pressedScale = HAPI_PRESS_SCALE_LARGE)
                    .clearAndSetSemantics {
                        contentDescription = actionLabel
                        stateDescription = stateLabel
                        role = Role.Button
                        onClick(label = actionLabel) {
                            expanded = !expanded
                            true
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                AnimatedContent(
                    targetState = expanded,
                    transitionSpec = {
                        fadeIn(tween(Motion.Quick)) togetherWith fadeOut(tween(Motion.Micro))
                    },
                    label = "user-msg-toggle-label",
                ) { isExpanded ->
                    Text(
                        text = stringResource(
                            if (isExpanded) R.string.chat_user_collapse else R.string.chat_user_expand_more,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = tint,
                    )
                }
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(16.dp)
                        .rotate(chevronRotation),
                )
            }
        }
    }
}

@Composable
private fun Paragraphs(paragraphs: List<String>, style: androidx.compose.ui.text.TextStyle) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        paragraphs.forEach { paragraph ->
            Text(text = paragraph, style = style)
        }
    }
}

/**
 * One bubble attachment: image mimes with a decodable `previewUrl` render a
 * thumbnail (web `MessageAttachments` split); everything else — plus decode
 * failures — falls back to the filename chip.
 */
@Composable
private fun AttachmentView(
    attachment: ChatAttachment,
    onImageClick: (() -> Unit)? = null,
) {
    val isImage = attachment.mimeType.startsWith("image/")
    if (!isImage || attachment.previewUrl == null) {
        AttachmentChip(attachment)
        return
    }
    val preview by rememberPreviewImage(attachment.previewUrl)
    when (val state = preview) {
        is PreviewImage.Ready -> Image(
            bitmap = state.bitmap,
            contentDescription = attachment.filename,
            contentScale = ContentScale.Crop,
            alignment = Alignment.CenterEnd,
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(MaterialTheme.radii.small))
                .then(if (onImageClick != null) Modifier.clickable(onClick = onImageClick) else Modifier),
        )
        // Sized placeholder while decoding keeps the bubble from jumping.
        PreviewImage.Loading -> PlainSurface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.4f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(MaterialTheme.radii.small),
        ) {
            Spacer(modifier = Modifier.size(72.dp))
        }
        PreviewImage.Unavailable -> AttachmentChip(attachment)
    }
}

@Composable
private fun AttachmentChip(attachment: ChatAttachment) {
    PlainSurface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(MaterialTheme.radii.small),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (attachment.mimeType.startsWith("image/")) {
                    app.hapi.companion.feature.chat.composer.ImageGlyph
                } else {
                    app.hapi.companion.feature.chat.composer.AttachGlyph
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = attachment.filename,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun UserTextBlockPreview() {
    HapiTheme {
        PlainSurface(
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RectangleShape,
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            UserTextBlockView(
                UserTextBlock(
                    id = "u1",
                    localId = null,
                    createdAt = 0,
                    invokedAt = null,
                    text = "Fix the failing pagination test and explain the root cause",
                    attachments = null,
                    status = null,
                    originalText = null,
                    meta = null,
                ),
            )
            UserTextBlockView(
                UserTextBlock(
                    id = "u2",
                    localId = null,
                    createdAt = 0,
                    invokedAt = null,
                    text = "Here is the screenshot",
                    attachments = listOf(
                        ChatAttachment(
                            id = "a1",
                            filename = "screenshot.png",
                            mimeType = "image/png",
                            size = 1024.0,
                            path = "/uploads/screenshot.png",
                        ),
                    ),
                    status = "failed",
                    originalText = null,
                    meta = null,
                ),
            )
            }
        }
    }
}

/** `meta.sentFrom == "orchestrator"` 判定；meta 是原始 wire JSON。 */
private fun kotlinx.serialization.json.JsonElement?.isOrchestratorNote(): Boolean {
    val obj = this as? kotlinx.serialization.json.JsonObject ?: return false
    val value = obj["sentFrom"] as? kotlinx.serialization.json.JsonPrimitive ?: return false
    return value.contentOrNull == "orchestrator"
}

/**
 * 同级窗口消息卡（2026-12-01；2026-12-15 统一轻玻璃卡面与按压反馈）。
 *
 * 左边是来源窗口标签，点标签回到发送方会话；正文仍按段落保留读屏焦点。
 */
@Composable
private fun PeerMessageCard(
    block: UserTextBlock,
    peer: PeerStamp,
) {
    val open = app.hapi.companion.di.LocalSessionLinkOpener.current
    val nameResolver = app.hapi.companion.di.LocalSessionNameResolver.current
    val displayName = nameResolver?.invoke(peer.sessionId)?.takeIf { it.isNotBlank() }
        ?: peer.displayName
    val openLabel = stringResource(R.string.chat_peer_open)
    val fromLabel = stringResource(R.string.chat_peer_message_from, displayName)
    val timestamp = rememberMessageTimestamp(block.createdAt)
    val textScale = LocalMessageTextScale.current.coerceIn(0.8f, 1.4f)
    val cardShape = RoundedCornerShape(MaterialTheme.radii.block)
    val isGlass = MaterialTheme.hapi.glassSurface != null
    val headerInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val headerSemantics = if (open == null) {
        Modifier
    } else {
        Modifier.clearAndSetSemantics {
            contentDescription = listOfNotNull(
                openLabel,
                displayName,
                peer.contextLabel,
            ).joinToString(" · ")
            role = Role.Button
            onClick {
                open(peer.sessionId)
                true
            }
        }
    }

    PlainSurface(
        color = if (isGlass) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = cardShape,
        border = if (isGlass) null else app.hapi.companion.ui.theme.hapiCardBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .then(
                if (isGlass) {
                    Modifier.hapiLightGlassCard(shape = cardShape)
                } else {
                    Modifier
                },
            ),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (open != null) {
                            Modifier
                                .clickable(
                                    interactionSource = headerInteraction,
                                    indication = null,
                                    role = Role.Button,
                                ) { open(peer.sessionId) }
                                .hapiPressScale(
                                    interactionSource = headerInteraction,
                                    pressedScale = HAPI_PRESS_SCALE_LARGE,
                                    glowShape = cardShape,
                                )
                        } else {
                            Modifier
                        },
                    )
                    .then(headerSemantics)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.hapi.hint,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = fromLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    peer.contextLabel?.let { context ->
                        Text(
                            text = context,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.hapi.hint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    text = timestamp,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                )
            }
            Column(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) {
                block.attachments?.takeIf { it.isNotEmpty() }?.let { attachments ->
                    androidx.compose.foundation.layout.FlowRow(
                        modifier = Modifier.padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.Start),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        maxItemsInEachRow = 4,
                    ) {
                        attachments.forEach { AttachmentView(it) }
                    }
                }
                if (block.text.isNotBlank()) {
                    UserMessageBody(
                        blockId = block.id,
                        paragraphs = splitParagraphs(block.text),
                        textScale = textScale,
                    )
                }
            }
        }
    }
}

/**
 * 子会话通知（2026-12-15）：
 * - COMPLETE / ENDED：确定性结构化回执卡（子窗口名 + 状态胶囊 + 耗时 + 摘要 + 去子会话按钮，可展开原文）；
 * - WAITING_APPROVAL：始终展开的受信任原生审批提示卡（含 tool/requestId 提示与原生「去子会话处理」按钮）；
 * - UNKNOWN：保留整宽原文卡兜底。
 */
@Composable
private fun OrchestratorNote(noteId: String, text: String, createdAt: Long = 0L) {
    val notice = remember(text) { parseOrchestratorNotice(text) }
    if (notice.kind == OrchestratorNoticeKind.UNKNOWN ||
        notice.kind == OrchestratorNoticeKind.WAITING_APPROVAL
    ) {
        OrchestratorFullNote(text = text, notice = notice, createdAt = createdAt)
        return
    }
    var rawExpanded by rememberSaveable(noteId) { mutableStateOf(false) }
    val expandedLabel = stringResource(R.string.detail_section_expanded)
    val collapsedLabel = stringResource(R.string.detail_section_collapsed)
    val openSettings = app.hapi.companion.di.LocalOrchestrationSettingsOpener.current
    val openSession = app.hapi.companion.di.LocalSessionLinkOpener.current
    val nameResolver = app.hapi.companion.di.LocalSessionNameResolver.current
    val childId = notice.childId
    val resolvedName = childId?.let { nameResolver?.invoke(it) }?.takeIf { it.isNotBlank() }
        ?: notice.childName
        ?: childId
        ?: ""
    val statusText = when (notice.kind) {
        OrchestratorNoticeKind.COMPLETE -> stringResource(R.string.chat_orchestrator_status_complete)
        else -> stringResource(R.string.chat_orchestrator_status_ended)
    }
    val statusTone = when (notice.kind) {
        OrchestratorNoticeKind.COMPLETE -> HapiTone.Success
        else -> HapiTone.Neutral
    }
    val timestamp = rememberMessageTimestamp(createdAt)
    val cardShape = RoundedCornerShape(MaterialTheme.radii.block)
    val toggleShape = RoundedCornerShape(MaterialTheme.radii.small)
    val isGlass = MaterialTheme.hapi.glassSurface != null
    val headerInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val toggleInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val spoken = listOfNotNull(
        resolvedName,
        statusText,
        notice.statusDetail,
        notice.summaryBody ?: notice.summaryPreview,
    ).joinToString(" · ")

    PlainSurface(
        color = if (isGlass) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = cardShape,
        border = if (isGlass) null else app.hapi.companion.ui.theme.hapiCardBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .then(
                if (isGlass) {
                    Modifier.hapiLightGlassCard(shape = cardShape)
                } else {
                    Modifier
                },
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(Motion.Springs.smooth()),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .then(
                        if (childId != null && openSession != null) {
                            Modifier
                                .clickable(
                                    interactionSource = headerInteraction,
                                    indication = null,
                                    role = Role.Button,
                                ) { openSession(childId) }
                                .hapiPressScale(
                                    interactionSource = headerInteraction,
                                    pressedScale = HAPI_PRESS_SCALE_LARGE,
                                    glowShape = cardShape,
                                )
                        } else {
                            Modifier
                        },
                    )
                    .clearAndSetSemantics {
                        contentDescription = spoken
                        if (childId != null && openSession != null) {
                            role = Role.Button
                            onClick {
                                openSession(childId)
                                true
                            }
                        }
                    }
                    .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = resolvedName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        HapiStatusPill(
                            text = statusText,
                            tone = statusTone,
                        )
                        notice.statusDetail?.let { detail ->
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.hapi.hint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (timestamp.isNotEmpty()) {
                        Text(
                            text = timestamp,
                            style = HapiTypography.monoLabel(),
                            color = MaterialTheme.hapi.hint,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(toggleShape)
                        .clickable(
                            interactionSource = toggleInteraction,
                            indication = null,
                            role = Role.Button,
                        ) { rawExpanded = !rawExpanded }
                        .hapiPressScale(
                            interactionSource = toggleInteraction,
                            glowShape = toggleShape,
                        )
                        .clearAndSetSemantics {
                            contentDescription = if (rawExpanded) expandedLabel else collapsedLabel
                            role = Role.Button
                            stateDescription = if (rawExpanded) expandedLabel else collapsedLabel
                            onClick {
                                rawExpanded = !rawExpanded
                                true
                            }
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (rawExpanded) {
                            Icons.Filled.KeyboardArrowUp
                        } else {
                            Icons.Filled.KeyboardArrowDown
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            (notice.summaryBody ?: notice.summaryPreview)?.let { summary ->
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (rawExpanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
                )
            }

            if (childId != null && openSession != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    HapiTextButton(
                        onClick = { openSession(childId) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.chat_orchestrator_open_child))
                    }
                    if (rawExpanded && openSettings != null) {
                        HapiTextButton(
                            onClick = openSettings,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.settings_orchestration_link))
                        }
                    }
                }
            }

            if (rawExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.hapi.hint,
                    )
                    if ((childId == null || openSession == null) && openSettings != null) {
                        HapiTextButton(
                            onClick = openSettings,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.settings_orchestration_link))
                        }
                    }
                }
            }
        }
    }
}

/** 等待授权（受信任原生审批条）/ 未知格式保持整宽轻玻璃卡与全文，不套折叠样式。 */
@Composable
private fun OrchestratorFullNote(
    text: String,
    notice: OrchestratorNotice = remember(text) { parseOrchestratorNotice(text) },
    createdAt: Long = 0L,
) {
    val label = stringResource(R.string.chat_orchestrator_note)
    val openSettings = app.hapi.companion.di.LocalOrchestrationSettingsOpener.current
    val openSession = app.hapi.companion.di.LocalSessionLinkOpener.current
    val nameResolver = app.hapi.companion.di.LocalSessionNameResolver.current
    val isWaiting = notice.kind == OrchestratorNoticeKind.WAITING_APPROVAL
    val childId = notice.childId
    val resolvedName = childId?.let { nameResolver?.invoke(it) }?.takeIf { it.isNotBlank() }
        ?: notice.childName
    val timestamp = rememberMessageTimestamp(createdAt)
    val cardShape = RoundedCornerShape(MaterialTheme.radii.block)
    val isGlass = MaterialTheme.hapi.glassSurface != null

    PlainSurface(
        color = if (isGlass) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = cardShape,
        border = if (isGlass) null else app.hapi.companion.ui.theme.hapiCardBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .then(
                if (isGlass) {
                    Modifier.hapiLightGlassCard(shape = cardShape, focused = isWaiting)
                } else {
                    Modifier
                },
            ),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = if (isWaiting) MaterialTheme.hapiSemantic.attention else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = resolvedName ?: label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isWaiting) {
                    HapiStatusPill(
                        text = notice.toolName ?: stringResource(R.string.chat_orchestrator_status_waiting),
                        tone = HapiTone.Attention,
                    )
                }
                if (timestamp.isNotEmpty()) {
                    Text(
                        text = timestamp,
                        style = HapiTypography.monoLabel(),
                        color = MaterialTheme.hapi.hint,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            OrchestratorNoticeBody(
                text = text,
                openSettings = openSettings,
                childId = if (isWaiting) childId else null,
                onOpenChild = if (isWaiting) openSession else null,
            )
        }
    }
}

/** 原始通知全文 + 调度设置；正文保持普通段落语义，不再整墙 clearAndSetSemantics。 */
@Composable
private fun OrchestratorNoticeBody(
    text: String,
    openSettings: (() -> Unit)?,
    childId: String? = null,
    onOpenChild: ((String) -> Unit)? = null,
) {
    Column {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        // 子会话等待授权时，通知里只有一串文字，以前只能自己退回列表再找那个窗口。
        if (childId != null && onOpenChild != null) {
            HapiTextButton(
                onClick = { onOpenChild(childId) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.chat_orchestrator_open_child))
            }
        }
        openSettings?.let { open ->
            HapiTextButton(
                onClick = open,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.settings_orchestration_link))
            }
        }
    }
}


/**
 * 「父会话」chip（2026-11-06）。spawn_peer 在子会话首条消息里写一段
 * `## Parent` markdown；把它从正文摘出来做成可点的头，标题可改，跳转只认 UUID。
 */
@Composable
private fun ParentChip(
    stamp: app.hapi.companion.feature.chat.ParentStamp,
    onClick: (() -> Unit)?,
) {
    val title = stamp.title.ifBlank { stamp.sessionId.take(8) }
    val openLabel = stringResource(R.string.chat_parent_session)
    Row(
        modifier = Modifier
            .padding(bottom = 8.dp)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .clearAndSetSemantics {
                contentDescription = openLabel + " · " + title
                if (onClick != null) {
                    role = Role.Button
                    onClick {
                        onClick()
                        true
                    }
                }
            }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.Info,
            contentDescription = null,
            tint = MaterialTheme.hapi.hint,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = openLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.hapi.hint,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 「这条用户消息的入场动画已经播过」的进程内记账（V2 §P2.3）。
 *
 * 为什么需要记账：LazyColumn 滚出屏幕会销毁组合，滚回来重新组合——
 * 只看 localId 的话，每次滚回来都要再淡入一遍，长会话里非常吵。
 * 这里按 block id 记一次，LRU 上限 512 条，够覆盖一个会话里最近发送的消息，
 * 也不会无限增长；进程重启后重置，属可接受（重启后不会立刻重播历史）。
 */
private object AppearedUserMessages {
    private val ids: MutableSet<String> = java.util.Collections.newSetFromMap(
        object : java.util.LinkedHashMap<String, Boolean>(64, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, Boolean>?,
            ): Boolean = size > 512
        },
    )

    /** 第一次见到返回 true（该播动画），之后返回 false。 */
    fun mark(id: String): Boolean = ids.add(id)
}
