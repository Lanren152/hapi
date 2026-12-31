package app.hapi.companion.feature.chat.blocks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hapi.companion.R
import app.hapi.companion.di.LocalOrchestrationSettingsOpener
import app.hapi.companion.di.LocalSessionLinkOpener
import app.hapi.companion.di.LocalSessionNameResolver
import app.hapi.companion.feature.chat.PeerStamp
import app.hapi.companion.feature.chat.parsePeerStamp
import app.hapi.companion.feature.chat.rememberMessageTimestamp
import app.hapi.companion.feature.chat.stableId
import app.hapi.companion.ui.components.A11yCacheRepair
import app.hapi.companion.ui.components.HAPI_PRESS_SCALE_LARGE
import app.hapi.companion.ui.components.HapiModalBottomSheet
import app.hapi.companion.ui.components.HapiPageFractionFolio
import app.hapi.companion.ui.components.HapiStatusPill
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.companion.ui.components.HapiTone
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.hapiPressScale
import app.hapi.companion.ui.components.rememberHapiSheetState
import app.hapi.companion.ui.theme.HapiTypography
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.companion.ui.theme.hapiLightGlassCard
import app.hapi.companion.ui.theme.radii
import app.hapi.protocol.chat.UserTextBlock
import kotlinx.coroutines.launch

private val DeckEdgeStep = 4.dp
private val DeckEdgeInset = 3.dp
private val DeckFolioWidth = 64.dp
private const val DeckMaxEdges = 3
private val DeckWhitespace = Regex("\\s+")

private sealed interface DeckPage {
    val blockId: String
    val text: String
    val createdAt: Long

    data class Receipt(
        override val blockId: String,
        override val text: String,
        override val createdAt: Long,
        val notice: OrchestratorNotice,
    ) : DeckPage

    data class Peer(
        override val blockId: String,
        override val text: String,
        override val createdAt: Long,
        val peer: PeerStamp,
    ) : DeckPage
}

private data class DeckPageMeta(
    val title: String,
    val statusText: String?,
    val statusTone: HapiTone,
    val contextLabel: String?,
    val timestamp: String,
    val statusDetail: String?,
    val summary: String?,
)

@Composable
private fun deckPageMeta(page: DeckPage): DeckPageMeta {
    val nameResolver = LocalSessionNameResolver.current
    val timestamp = rememberMessageTimestamp(page.createdAt)
    return when (page) {
        is DeckPage.Receipt -> {
            val childId = page.notice.childId
            val fallbackName = stringResource(R.string.chat_orchestrator_note)
            val resolvedName = childId?.let { nameResolver?.invoke(it) }?.takeIf { it.isNotBlank() }
                ?: page.notice.childName
                ?: childId
                ?: fallbackName
            val statusText = stringResource(
                when (page.notice.kind) {
                    OrchestratorNoticeKind.COMPLETE -> R.string.chat_orchestrator_status_complete
                    else -> R.string.chat_orchestrator_status_ended
                },
            )
            DeckPageMeta(
                title = resolvedName,
                statusText = statusText,
                statusTone = if (page.notice.kind == OrchestratorNoticeKind.COMPLETE) {
                    HapiTone.Success
                } else {
                    HapiTone.Neutral
                },
                contextLabel = null,
                timestamp = timestamp,
                statusDetail = page.notice.statusDetail,
                summary = page.notice.summaryBody ?: page.notice.summaryPreview,
            )
        }
        is DeckPage.Peer -> {
            val peer = page.peer
            val resolvedName = nameResolver?.invoke(peer.sessionId)?.takeIf { it.isNotBlank() }
                ?: peer.displayName
            DeckPageMeta(
                title = stringResource(R.string.chat_peer_message_from, resolvedName),
                statusText = null,
                statusTone = HapiTone.Neutral,
                contextLabel = peer.contextLabel,
                timestamp = timestamp,
                statusDetail = null,
                summary = page.text.replace(DeckWhitespace, " ").trim().ifEmpty { null },
            )
        }
    }
}

/**
 * 窗口消息册（2026-12-30，曹大人定稿；同日补齐同级窗口消息）。
 *
 * 连续出现的「已完成 / 已结束」子会话回执和无附件的同级窗口消息收成一册：
 * 默认展开最新一张，左侧露出后面几页的窄书页边，右侧是放大的书页页码；左右滑动
 * 翻页，点页码看全部消息，右上箭头可把整册折成一条 48dp 窄条。等待授权、
 * 未知通知和带附件消息不在这里合并。
 */
@Composable
internal fun OrchestratorNoticeDeck(
    blocks: List<UserTextBlock>,
    modifier: Modifier = Modifier,
) {
    val pages = remember(blocks) {
        blocks.mapNotNull { block ->
            if (block.isDeckableOrchestratorNotice()) {
                DeckPage.Receipt(
                    blockId = block.id,
                    text = block.text,
                    createdAt = block.createdAt,
                    notice = parseOrchestratorNotice(block.text),
                )
            } else {
                parsePeerStamp(block.meta)?.let { peer ->
                    DeckPage.Peer(
                        blockId = block.id,
                        text = block.text,
                        createdAt = block.createdAt,
                        peer = peer,
                    )
                }
            }
        }
    }
    val count = pages.size
    if (count == 0) return
    val openSession = LocalSessionLinkOpener.current
    val openSettings = LocalOrchestrationSettingsOpener.current
    val deckKey = blocks.first().stableId
    var collapsed by rememberSaveable(deckKey) { mutableStateOf(false) }
    var showAll by rememberSaveable(deckKey) { mutableStateOf(false) }
    var expandedPageId by remember(deckKey) { mutableStateOf<String?>(null) }
    val pagerState = rememberPagerState(initialPage = count - 1) { count }
    var followTail by remember(deckKey) { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) followTail = pagerState.currentPage == pagerState.pageCount - 1
        }
    }
    LaunchedEffect(count) {
        if (pagerState.currentPage > pages.lastIndex) {
            pagerState.scrollToPage(pages.lastIndex)
        } else if (followTail && pagerState.currentPage != pages.lastIndex) {
            pagerState.scrollToPage(pages.lastIndex)
        }
    }
    LaunchedEffect(pagerState.currentPage) {
        expandedPageId = null
    }

    val currentIndex = pagerState.currentPage.coerceIn(0, pages.lastIndex)
    val currentPage = pages[currentIndex]
    val goToPage: (Int) -> Unit = { target ->
        if (target in 0 until count) {
            expandedPageId = null
            followTail = target == pages.lastIndex
            scope.launch {
                pagerState.animateScrollToPage(target)
            }
        }
    }
    val selectPage: (Int) -> Unit = { target ->
        val safe = target.coerceIn(0, pages.lastIndex)
        showAll = false
        collapsed = false
        expandedPageId = null
        followTail = safe == pages.lastIndex
        scope.launch { pagerState.scrollToPage(safe) }
    }

    val edgeCount = (count - 1).coerceAtMost(DeckMaxEdges)
    val cardShape = RoundedCornerShape(MaterialTheme.radii.block)
    val isGlass = MaterialTheme.hapi.glassSurface != null

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .animateContentSize(Motion.Springs.smooth()),
    ) {
        Box(Modifier.fillMaxWidth()) {
            NoticePageEdges(
                edgeCount = edgeCount,
                cardShape = cardShape,
                isGlass = isGlass,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = DeckEdgeStep * edgeCount.toFloat()),
            ) {
                if (collapsed) {
                    val meta = deckPageMeta(currentPage)
                    DeckCollapsedStrip(
                        pageNumber = currentIndex + 1,
                        pageCount = count,
                        meta = meta,
                        cardShape = cardShape,
                        isGlass = isGlass,
                        onExpand = { collapsed = false },
                    )
                } else {
                    HorizontalPager(
                        state = pagerState,
                        key = { index -> pages.getOrNull(index)?.blockId ?: "deck-missing-$index" },
                        modifier = Modifier.fillMaxWidth(),
                    ) { page ->
                        val item = pages.getOrNull(page) ?: return@HorizontalPager
                        val meta = deckPageMeta(item)
                        val openPageAction: (() -> Unit)? = when (item) {
                            is DeckPage.Receipt -> {
                                val childId = item.notice.childId
                                if (childId != null && openSession != null) {
                                    { openSession(childId) }
                                } else {
                                    null
                                }
                            }
                            is DeckPage.Peer -> {
                                if (openSession != null) {
                                    { openSession(item.peer.sessionId) }
                                } else {
                                    null
                                }
                            }
                        }
                        DeckExpandedPage(
                            page = item,
                            pageNumber = page.coerceAtMost(count - 1) + 1,
                            pageCount = count,
                            meta = meta,
                            rawExpanded = expandedPageId == item.blockId,
                            openAction = openPageAction,
                            openSettings = if (item is DeckPage.Receipt) openSettings else null,
                            onToggleRaw = {
                                expandedPageId = if (expandedPageId == item.blockId) null else item.blockId
                            },
                            onCollapseDeck = {
                                expandedPageId = null
                                collapsed = true
                            },
                            onOpenAll = { showAll = true },
                            onPrevious = if (page > 0) {
                                { goToPage(page - 1) }
                            } else {
                                null
                            },
                            onNext = if (page < pages.lastIndex) {
                                { goToPage(page + 1) }
                            } else {
                                null
                            },
                            cardShape = cardShape,
                            isGlass = isGlass,
                        )
                    }
                }
            }
        }
    }

    if (showAll) {
        OrchestratorDeckSheet(
            pages = pages,
            currentIndex = currentIndex,
            onSelect = selectPage,
            onDismiss = { showAll = false },
        )
    }
}

@Composable
private fun BoxScope.NoticePageEdges(
    edgeCount: Int,
    cardShape: RoundedCornerShape,
    isGlass: Boolean,
) {
    if (edgeCount <= 0) return
    val baseColor = MaterialTheme.colorScheme.surfaceContainerLow
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    Box(Modifier.matchParentSize().clearAndSetSemantics {}) {
        for (depth in edgeCount downTo 1) {
            val start = DeckEdgeStep * (edgeCount - depth).toFloat()
            val inset = DeckEdgeInset * depth.toFloat()
            val alpha = if (isGlass) (0.74f - depth * 0.12f).coerceAtLeast(0.38f) else 1f
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .padding(start = start, top = inset, bottom = inset)
                    .background(baseColor.copy(alpha = alpha), cardShape)
                    .border(
                        BorderStroke(0.5.dp, borderColor.copy(alpha = if (isGlass) 0.62f else 0.9f)),
                        cardShape,
                    ),
            )
        }
    }
}

@Composable
private fun DeckExpandedPage(
    page: DeckPage,
    pageNumber: Int,
    pageCount: Int,
    meta: DeckPageMeta,
    rawExpanded: Boolean,
    openAction: (() -> Unit)?,
    openSettings: (() -> Unit)?,
    onToggleRaw: () -> Unit,
    onCollapseDeck: () -> Unit,
    onOpenAll: () -> Unit,
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
    cardShape: RoundedCornerShape,
    isGlass: Boolean,
) {
    val isPeer = page is DeckPage.Peer
    val colors = MaterialTheme.colorScheme
    val headerInteraction = remember { MutableInteractionSource() }
    val collapseInteraction = remember { MutableInteractionSource() }
    val folioInteraction = remember { MutableInteractionSource() }
    val collapseRotation by animateFloatAsState(
        targetValue = 180f,
        animationSpec = Motion.Springs.smooth(),
        label = "notice-deck-collapse-arrow",
    )
    val pageLabel = stringResource(R.string.chat_orchestrator_deck_a11y_page, pageNumber, pageCount)
    val headerSpoken = listOfNotNull(
        pageLabel,
        meta.title,
        meta.statusText,
        meta.statusDetail,
        meta.contextLabel,
        meta.timestamp.takeIf { it.isNotEmpty() },
    ).joinToString(" · ")
    val allLabel = stringResource(R.string.chat_orchestrator_deck_show_all, pageNumber, pageCount)
    val collapseLabel = stringResource(R.string.chat_orchestrator_deck_collapse)
    val expandedLabel = stringResource(R.string.detail_section_expanded)
    val previousLabel = stringResource(R.string.chat_orchestrator_deck_action_previous)
    val nextLabel = stringResource(R.string.chat_orchestrator_deck_action_next)
    val openActionLabel = stringResource(
        if (isPeer) R.string.chat_peer_open else R.string.chat_orchestrator_open_child,
    )
    val rawToggleLabel = stringResource(
        if (rawExpanded) R.string.chat_orchestrator_deck_raw_collapse
        else R.string.chat_orchestrator_deck_raw_expand,
    )
    val smallShape = RoundedCornerShape(MaterialTheme.radii.small)

    PlainSurface(
        color = if (isGlass) Color.Transparent else colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        shape = cardShape,
        border = if (isGlass) null else hapiCardBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isGlass) {
                    Modifier.hapiLightGlassCard(shape = cardShape)
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val x = size.width - DeckFolioWidth.toPx()
                    drawLine(
                        color = colors.outlineVariant.copy(alpha = 0.7f),
                        start = Offset(x, 8.dp.toPx()),
                        end = Offset(x, size.height - 8.dp.toPx()),
                        strokeWidth = 0.5.dp.toPx(),
                    )
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .then(
                                if (openAction != null) {
                                    Modifier
                                        .clickable(
                                            interactionSource = headerInteraction,
                                            indication = null,
                                            role = Role.Button,
                                            onClick = openAction,
                                        )
                                        .hapiPressScale(
                                            interactionSource = headerInteraction,
                                            pressedScale = HAPI_PRESS_SCALE_LARGE,
                                            glowShape = smallShape,
                                        )
                                } else {
                                    Modifier
                                },
                            )
                            .clearAndSetSemantics {
                                contentDescription = headerSpoken
                                if (openAction != null) {
                                    role = Role.Button
                                    onClick {
                                        openAction.invoke()
                                        true
                                    }
                                }
                                customActions = buildList {
                                    if (onPrevious != null) {
                                        add(
                                            CustomAccessibilityAction(previousLabel) {
                                                onPrevious.invoke()
                                                true
                                            },
                                        )
                                    }
                                    if (onNext != null) {
                                        add(
                                            CustomAccessibilityAction(nextLabel) {
                                                onNext.invoke()
                                                true
                                            },
                                        )
                                    }
                                }
                            },
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (isPeer) {
                                Icon(
                                    imageVector = Icons.Filled.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.hapi.hint,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                            Text(
                                text = meta.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            meta.statusText?.let { status ->
                                HapiStatusPill(
                                    text = status,
                                    tone = meta.statusTone,
                                )
                            }
                            meta.statusDetail?.let { detail ->
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.hapi.hint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        val secondaryLine = if (isPeer) {
                            listOfNotNull(
                                meta.contextLabel,
                                meta.timestamp.takeIf { it.isNotEmpty() },
                            ).joinToString(" · ")
                        } else {
                            meta.timestamp
                        }
                        if (secondaryLine.isNotEmpty()) {
                            Text(
                                text = secondaryLine,
                                style = if (isPeer) MaterialTheme.typography.labelSmall else HapiTypography.monoLabel(),
                                color = MaterialTheme.hapi.hint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clickable(
                                interactionSource = collapseInteraction,
                                indication = null,
                                role = Role.Button,
                                onClick = onCollapseDeck,
                            )
                            .hapiPressScale(
                                interactionSource = collapseInteraction,
                                glowShape = smallShape,
                            )
                            .clearAndSetSemantics {
                                contentDescription = collapseLabel
                                role = Role.Button
                                stateDescription = expandedLabel
                                onClick {
                                    onCollapseDeck()
                                    true
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier
                                .size(24.dp)
                                .graphicsLayer { rotationZ = collapseRotation },
                        )
                    }
                }

                val summary = meta.summary
                if (summary != null) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        minLines = if (rawExpanded) 1 else 2,
                        maxLines = if (rawExpanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp, bottom = 2.dp),
                    )
                } else {
                    Spacer(Modifier.height(if (rawExpanded) 0.dp else 36.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (openAction != null) {
                        HapiTextButton(
                            onClick = openAction,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(openActionLabel)
                        }
                    }
                    HapiTextButton(
                        onClick = onToggleRaw,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(rawToggleLabel)
                    }
                }

                AnimatedVisibility(
                    visible = rawExpanded,
                    enter = Motion.bannerEnter,
                    exit = Motion.bannerExit,
                ) {
                    Column(Modifier.padding(bottom = 4.dp)) {
                        Text(
                            text = page.text,
                            style = if (isPeer) {
                                MaterialTheme.typography.bodyMedium
                            } else {
                                MaterialTheme.typography.bodySmall
                            },
                            color = if (isPeer) colors.onSurface else MaterialTheme.hapi.hint,
                        )
                        if (openSettings != null) {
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

            Box(
                modifier = Modifier
                    .width(DeckFolioWidth)
                    .heightIn(min = 96.dp)
                    .clickable(
                        interactionSource = folioInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onOpenAll,
                    )
                    .hapiPressScale(
                        interactionSource = folioInteraction,
                        pressedScale = HAPI_PRESS_SCALE_LARGE,
                        glowShape = smallShape,
                    )
                    .clearAndSetSemantics {
                        contentDescription = allLabel
                        role = Role.Button
                        onClick {
                            onOpenAll()
                            true
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                HapiPageFractionFolio(
                    current = pageNumber,
                    total = pageCount,
                )
            }
        }
    }
}

@Composable
private fun DeckCollapsedStrip(
    pageNumber: Int,
    pageCount: Int,
    meta: DeckPageMeta,
    cardShape: RoundedCornerShape,
    isGlass: Boolean,
    onExpand: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val collapsedLabel = stringResource(R.string.detail_section_collapsed)
    val kindLabel = meta.statusText ?: stringResource(R.string.chat_peer_message_kind)
    val label = stringResource(
        R.string.chat_orchestrator_deck_collapsed,
        pageCount,
        meta.title,
    )
    val spoken = stringResource(
        R.string.chat_orchestrator_deck_collapsed_a11y,
        pageCount,
        pageNumber,
        pageCount,
        meta.title,
        kindLabel,
    )
    PlainSurface(
        color = if (isGlass) Color.Transparent else colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        shape = cardShape,
        border = if (isGlass) null else hapiCardBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isGlass) {
                    Modifier.hapiLightGlassCard(shape = cardShape)
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClick = onExpand,
                )
                .hapiPressScale(
                    interactionSource = interaction,
                    pressedScale = HAPI_PRESS_SCALE_LARGE,
                    glowShape = cardShape,
                )
                .clearAndSetSemantics {
                    contentDescription = spoken
                    role = Role.Button
                    stateDescription = collapsedLabel
                    onClick {
                        onExpand()
                        true
                    }
                }
                .padding(start = 12.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.image_page_indicator, pageNumber, pageCount),
                style = with(HapiTypography) { mono(size = 18.sp, lineHeight = 22.sp).tabular() },
                color = colors.onSurface,
                maxLines = 1,
                softWrap = false,
            )
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun OrchestratorDeckSheet(
    pages: List<DeckPage>,
    currentIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val entries = remember(pages) { pages.withIndex().toList().asReversed() }
    HapiModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberHapiSheetState(skipPartiallyExpanded = true),
    ) {
        A11yCacheRepair()
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("header") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.chat_orchestrator_deck_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = stringResource(R.string.chat_orchestrator_deck_sheet_subtitle, pages.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.hapi.hint,
                    )
                }
            }
            items(entries, key = { it.value.blockId }) { entry ->
                DeckSheetRow(
                    page = entry.value,
                    pageNumber = entry.index + 1,
                    pageCount = pages.size,
                    isCurrent = entry.index == currentIndex,
                    onClick = { onSelect(entry.index) },
                )
            }
        }
    }
}

@Composable
private fun DeckSheetRow(
    page: DeckPage,
    pageNumber: Int,
    pageCount: Int,
    isCurrent: Boolean,
    onClick: () -> Unit,
) {
    val meta = deckPageMeta(page)
    val isPeer = page is DeckPage.Peer
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(MaterialTheme.radii.block)
    val currentLabel = stringResource(R.string.chat_orchestrator_deck_current_page)
    val spoken = listOfNotNull(
        stringResource(R.string.chat_orchestrator_deck_a11y_page, pageNumber, pageCount),
        meta.title,
        meta.statusText,
        meta.statusDetail,
        meta.contextLabel,
        meta.timestamp.takeIf { it.isNotEmpty() },
        meta.summary,
        currentLabel.takeIf { isCurrent },
    ).joinToString(" · ")
    PlainSurface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = shape,
        border = if (isCurrent) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        } else {
            hapiCardBorder()
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .hapiPressScale(
                interactionSource = interaction,
                pressedScale = HAPI_PRESS_SCALE_LARGE,
                glowShape = shape,
            )
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick {
                    onClick()
                    true
                }
            },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (isPeer) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = MaterialTheme.hapi.hint,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = meta.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                meta.statusText?.let { status ->
                    HapiStatusPill(text = status, tone = meta.statusTone)
                }
                Text(
                    text = stringResource(R.string.image_page_indicator, pageNumber, pageCount),
                    style = with(HapiTypography) { mono(size = 13.sp, lineHeight = 16.sp).tabular() },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            val secondaryLine = if (isPeer) {
                listOfNotNull(meta.contextLabel, meta.timestamp.takeIf { it.isNotEmpty() }).joinToString(" · ")
            } else {
                meta.timestamp
            }
            if (secondaryLine.isNotEmpty()) {
                Text(
                    text = secondaryLine,
                    style = if (isPeer) MaterialTheme.typography.labelSmall else HapiTypography.monoLabel(),
                    color = MaterialTheme.hapi.hint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            meta.summary?.let { summary ->
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
