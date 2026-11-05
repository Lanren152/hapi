package app.hapi.companion.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.hapi.companion.R
import app.hapi.companion.feature.chat.blocks.fileTypeStyle
import app.hapi.companion.ui.components.A11yCacheRepair
import app.hapi.companion.ui.components.PillTabs
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.theme.HapiTypography
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiTopBarColors
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.GeneratedImageBlock
import app.hapi.protocol.chat.UserTextBlock
import app.hapi.protocol.chat.VisibleChatBlock
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 一条搜索命中：定位用的 block id + 展示用的摘录。 */
internal data class ChatSearchHit(
    val blockId: String,
    val isUser: Boolean,
    val excerpt: String,
    val createdAt: Long,
)

/** 某一天的入口：点进去跳到那天第一条消息。 */
internal data class ChatDateHit(
    val dayKey: String,
    val label: String,
    val blockId: String,
    val count: Int,
)

/** 会话里的一份文件（图片/视频/音频/文档都算）。 */
internal data class ChatFileHit(
    val blockId: String,
    /** 本地副本按 imageId 存，与 blockId 未必相同。 */
    val imageId: String,
    val fileName: String,
    val mimeType: String,
    val createdAt: Long,
)

/** 查找聊天记录的入口（2026-10-18，参考微信；「我的消息」是默认那档）。 */
private enum class SearchMode(val labelRes: Int) {
    Mine(R.string.chat_search_mode_mine),
    Date(R.string.chat_search_mode_date),
    File(R.string.chat_search_mode_file),
}

/** 顶栏那档的三个入口。关键词搜索是另一条路（⋯ 菜单 → 搜索）。 */
private val HISTORY_MODES = listOf(SearchMode.Mine, SearchMode.Date, SearchMode.File)

/**
 * 查找聊天记录（2026-10-18 曹大人定稿版式）：顶栏入口开三档
 * 「我的消息 / 日期 / 文件」，点一行跳到那条消息。
 *
 * 「我的消息」是默认那档——自己发过的每一条都是锚点，这是最常用的找法。
 * 关键词搜索走另一条路（⋯ 菜单 → 搜索），[searchOnly] 为真时只显示搜索框。
 *
 * 面板本身不注册任何全局手势，命中的每一行是一个标准可点行。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatSearchSheet(
    blocks: List<VisibleChatBlock>,
    onJump: (blockId: String) -> Unit,
    onDismiss: () -> Unit,
    /** true = 只做关键词搜索（⋯ 菜单里的「搜索」）；false = 聊天记录三档（顶栏入口）。 */
    searchOnly: Boolean = false,
    /** 文件那档显示大小用；null = 测试/预览，只显示类型与日期。 */
    media: ChatMedia? = null,
    /** 正在把历史翻到底（面板打开时）。列表这时只有最近一段，得说一声。 */
    indexing: Boolean = false,
    /** 本地索引：有它就先渲染它，不用等窗口把历史翻出来。 */
    historyIndex: ChatHistoryIndex? = null,
    /** 打开时停在哪一档（预览用；正式入口一律默认「我的消息」）。 */
    initialMode: String = SearchMode.Mine.name,
) {
    var mode by rememberSaveable { mutableStateOf(initialMode) }
    var query by rememberSaveable { mutableStateOf("") }
    val activeMode = if (searchOnly) {
        SearchMode.Mine
    } else {
        HISTORY_MODES.firstOrNull { it.name == mode } ?: SearchMode.Mine
    }
    val hits = remember(blocks, query) {
        // blockId 去重：LazyColumn 的 key 必须唯一，重复 id 会直接闪退（见 distinctById）。
        searchChatBlocks(blocks, query).distinctById { it.blockId }
    }
    // 有本地索引就用索引（打开即有）；没有就从当前窗口里现抽。
    val records = remember(blocks, historyIndex) {
        historyIndex?.records?.takeIf { it.isNotEmpty() } ?: buildHistoryRecords(blocks)
    }
    val mine = remember(records) { chatUserMessagesFromRecords(records).distinctById { it.blockId } }
    val files = remember(records) { chatFileListFromRecords(records).distinctById { it.blockId } }
    // 页头那行数据：多少条、跨多少天、多少个文件。打开就知道这里有没有要找的。
    val dayCount = remember(records) {
        records.mapNotNullTo(HashSet()) { record ->
            record.createdAt.takeIf { it > 0 }?.let { dayKeyOf(it) }
        }.size
    }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(searchOnly) {
        if (searchOnly) runCatching { focusRequester.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        A11yCacheRepair()
        // 走 App 的统一框架：Scaffold + CenterAlignedTopAppBar + TabRow，
        // 与「会话文件」「设置」那些页长得一样（2026-10-18 曹大人：之前那版
        // 顶着一排 FilterChip、没有标题栏，跟全 App 不是一个风格）。
        PlainSurface(
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxSize(),
        ) {
            Scaffold(
                modifier = Modifier.fillMaxSize().systemBarsPadding(),
                containerColor = MaterialTheme.colorScheme.background,
                // 系统栏由外层吃掉，Scaffold 不要再补一遍。
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    CenterAlignedTopAppBar(
            colors = hapiTopBarColors(),
                        navigationIcon = {
                            IconButton(onClick = onDismiss) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.settings_back),
                                )
                            }
                        },
                        title = {
                            Text(
                                stringResource(
                                    if (searchOnly) R.string.chat_search
                                    else R.string.chat_history_find,
                                ),
                            )
                        },
                    )
                },
            ) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    if (searchOnly) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text(stringResource(R.string.chat_search_hint)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .focusRequester(focusRequester),
                        )
                    } else {
                        HistorySummary(
                            // 分开取复数：英文 1 是 day / message / file，中文只有一档。
                            text = listOf(
                                pluralStringResource(
                                    R.plurals.chat_history_summary_messages, mine.size, mine.size,
                                ),
                                pluralStringResource(
                                    R.plurals.chat_history_summary_days, dayCount, dayCount,
                                ),
                                pluralStringResource(
                                    R.plurals.chat_history_summary_files, files.size, files.size,
                                ),
                            ).joinToString(" · "),
                            indexing = indexing,
                        )
                        PillTabs(
                            labels = HISTORY_MODES.map { stringResource(it.labelRes) },
                            selectedIndex = HISTORY_MODES.indexOf(activeMode),
                            onSelect = { mode = HISTORY_MODES[it].name },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }

                if (searchOnly) {
                    when {
                        query.isBlank() -> EmptyHint(
                            icon = Icons.Default.Search,
                            title = stringResource(R.string.chat_search),
                            message = stringResource(R.string.chat_search_prompt),
                        )
                        hits.isEmpty() -> EmptyHint(
                            icon = Icons.Default.Search,
                            title = stringResource(R.string.chat_search),
                            message = stringResource(R.string.chat_search_no_results),
                        )
                        else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(hits, key = { "k:" + it.blockId }) { hit ->
                                ChatSearchHitRow(hit) { onJump(hit.blockId) }
                            }
                        }
                    }
                } else {
                    when (activeMode) {
                        // 「我的消息」：自己发过的每一条都是一个锚点，点哪条跳哪条。
                        // 摘要**只占一行**——一屏能扫过更多条，认出是哪次提问就够了。
                        SearchMode.Mine -> if (mine.isEmpty()) {
                            EmptyHint(
                                icon = Icons.Default.Person,
                                title = stringResource(R.string.chat_search_mode_mine),
                                message = stringResource(R.string.chat_search_mine_empty),
                            )
                        } else {
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                items(mine, key = { "m:" + it.blockId }) { hit ->
                                    ChatUserMessageRow(hit) { onJump(hit.blockId) }
                                }
                            }
                        }

                        SearchMode.Date -> ChatHistoryCalendar(
                            records = records,
                            onJump = onJump,
                            modifier = Modifier.fillMaxSize(),
                        )

                        // 文件：按微信那样**按月分组**，每行是「类型色块 + 文件名 + 大小 · 类型」
                        // 加右侧日期。点一下跳到这条文件在对话里的位置。
                        SearchMode.File -> if (files.isEmpty()) {
                            EmptyHint(
                                icon = Icons.Default.List,
                                title = stringResource(R.string.chat_search_mode_file),
                                message = stringResource(R.string.chat_search_file_empty),
                            )
                        } else {
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                filesByMonth(files).forEach { (monthLabel, group) ->
                                    item(key = "fm:" + monthLabel) {
                                        SectionHeader(monthLabel)
                                    }
                                    items(group, key = { "f:" + it.blockId }) { file ->
                                        ChatFileRow(file, media) { onJump(file.blockId) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

/**
 * 页头那行数据（2026-11-03，照 dsh-Go 的页头）：多少条、跨多少天、多少个
 * 文件。打开就知道这里有没有要找的东西，不用先翻两屏。
 *
 * 「正在读取全部记录」挂在同一行的末尾，不再单独占一行——多一行会把列表
 * 整体往下推，索引结束时又弹回去，那一下最烦人。
 */
@Composable
private fun HistorySummary(text: String, indexing: Boolean) {
    val indexingLabel = stringResource(R.string.chat_history_indexing)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.hapi.hint,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (indexing) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(12.dp)
                    .semantics { contentDescription = indexingLabel }
                    .testTag("chat-history-indexing"),
                strokeWidth = 1.5.dp,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/**
 * 空态：圆底图形 + 标题 + 一句说明，和设置、文件页的空态同一套形状
 * （2026-11-03，照 dsh-Go 的 EmptyView）。之前是一行 13sp 灰字，看着像
 * 报错提示，不像「这里暂时没东西」。
 */
@Composable
private fun EmptyHint(icon: ImageVector, title: String, message: String) {
    app.hapi.companion.ui.components.EmptyView(icon = icon, title = title, message = message)
}

/** 分组标题：12 号 600 字距 0.8 的三级色，靠 24 的间距分组，不画分隔条。 */
@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = HapiTypography.eyebrow,
        color = MaterialTheme.hapi.hint,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 6.dp),
    )
}

@Composable
private fun ChatSearchHitRow(hit: ChatSearchHit, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(
                    if (hit.isUser) R.string.chat_search_role_user else R.string.chat_search_role_agent,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            if (hit.createdAt > 0) {
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = formatClock(System.currentTimeMillis(), hit.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                )
            }
        }
        Text(
            text = hit.excerpt,
            style = HapiTypography.body,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 「我的消息」的一行：**摘要只占一行**，右边一个时刻。超了打省略号。
 * 一屏能扫过更多条，认出是哪次提问就够；要看全文点进去。
 */
@Composable
private fun ChatUserMessageRow(hit: ChatSearchHit, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = hit.excerpt,
            style = HapiTypography.body,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (hit.createdAt > 0) {
            Spacer(modifier = Modifier.size(12.dp))
            Text(
                text = formatClock(System.currentTimeMillis(), hit.createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapi.hint,
            )
        }
    }
}

/**
 * 文件那一行（2026-10-18 照微信的样子）：左边**类型色块**，中间文件名 +
 * 「大小 · 类型」，右边日期。点一下跳到这条文件在对话里的位置。
 */
@Composable
private fun ChatFileRow(hit: ChatFileHit, media: ChatMedia?, onClick: () -> Unit) {
    val style = fileTypeStyle(hit.fileName, hit.mimeType)
    // 大小优先取本地副本（下过就有），没下过才去问 hub；问不到就不显示。
    val sizeText by produceState<String?>(null, hit.blockId) {
        val local = media?.mediaStore?.fileFor(imageIdOf(hit))
        value = local?.length()?.let { app.hapi.companion.feature.files.formatFileSize(it) }
            ?: media?.fetchSize?.invoke(imageIdOf(hit))
                ?.let { app.hapi.companion.feature.files.formatFileSize(it) }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(style.color, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = style.badge,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
            )
        }
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = hit.fileName,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(style.label, sizeText).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapi.hint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Spacer(Modifier.size(12.dp))
        Text(
            text = formatMonthDay(hit.createdAt),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.hapi.hint,
        )
    }
}

/** 「9月22日」——微信文件列表右侧那串。 */
internal fun formatMonthDay(atMs: Long): String =
    SimpleDateFormat("M月d日", Locale.getDefault()).format(Date(atMs))

/** 文件按「yyyy年M月」分堆，堆内新的在上，堆之间也按时间倒序。 */
internal fun filesByMonth(files: List<ChatFileHit>): List<Pair<String, List<ChatFileHit>>> =
    files.groupBy { monthLabelOf(it.createdAt) }
        .map { (label, group) -> label to group.sortedByDescending { it.createdAt } }
        .sortedByDescending { (_, group) -> group.first().createdAt }

private fun monthLabelOf(atMs: Long): String =
    SimpleDateFormat("yyyy 年 M 月", Locale.getDefault()).format(Date(atMs))

/** 文件块的 imageId 与 blockId 未必相同，本地副本按 imageId 存。 */
private fun imageIdOf(hit: ChatFileHit): String = hit.imageId

/** 在会话块里找包含关键词的正文（Agent 文本 / 用户消息）。 */
internal fun searchChatBlocks(
    blocks: List<VisibleChatBlock>,
    query: String,
    limit: Int = 200,
): List<ChatSearchHit> {
    val needle = query.trim()
    if (needle.isEmpty()) return emptyList()
    val hits = mutableListOf<ChatSearchHit>()
    blocks.forEach { block ->
        val text: String
        val isUser: Boolean
        val createdAt: Long
        when (block) {
            is AgentTextBlock -> {
                text = block.text; isUser = false; createdAt = block.createdAt
            }
            is UserTextBlock -> {
                text = block.text; isUser = true; createdAt = block.createdAt
            }
            else -> return@forEach
        }
        val index = text.indexOf(needle, ignoreCase = true)
        if (index < 0) return@forEach
        hits += ChatSearchHit(
            blockId = block.stableId,
            isUser = isUser,
            excerpt = excerptAround(text, index, needle.length),
            createdAt = createdAt,
        )
        if (hits.size >= limit) return hits
    }
    return hits
}

/** 块的时间戳：[VisibleChatBlock] 接口上没有统一字段，两个实现各自提供。 */
private val VisibleChatBlock.timestamp: Long
    get() = when (this) {
        is app.hapi.protocol.chat.ChatBlock -> createdAt
        is app.hapi.protocol.chat.ToolGroupBlock -> createdAt
    }

/**
 * 按天把会话归堆，每堆记下**第一条消息**的 block id（跳过去那天就从头看起）。
 * 同一天里的时间序按 createdAt，跨天按天倒序（最近的在上面）。
 */
internal fun chatDateIndex(
    blocks: List<VisibleChatBlock>,
    nowMs: Long = System.currentTimeMillis(),
): List<ChatDateHit> {
    val withTime = blocks.map { it to it.timestamp }.filter { (_, at) -> at > 0 }.sortedBy { it.second }
    if (withTime.isEmpty()) return emptyList()
    val byDay = LinkedHashMap<String, MutableList<VisibleChatBlock>>()
    withTime.forEach { (block, at) ->
        byDay.getOrPut(dayKeyOf(at)) { mutableListOf() }.add(block)
    }
    return byDay.entries.map { (dayKey, list) ->
        ChatDateHit(
            dayKey = dayKey,
            label = dayLabel(dayKey, list.first().timestamp, nowMs),
            blockId = list.first().stableId,
            count = list.size,
        )
    }.sortedByDescending { it.dayKey }
}

/** 索引记录 → 「我的消息」列表（打开即有，不等窗口）。 */
internal fun chatUserMessagesFromRecords(records: List<ChatHistoryRecord>): List<ChatSearchHit> =
    records.filter { it.isUser }
        .sortedByDescending { it.createdAt }
        .map { ChatSearchHit(it.blockId, isUser = true, excerpt = it.text, createdAt = it.createdAt) }

/** 索引记录 → 文件列表。 */
internal fun chatFileListFromRecords(records: List<ChatHistoryRecord>): List<ChatFileHit> =
    records.filter { !it.isUser && it.fileName.isNotBlank() }
        .sortedByDescending { it.createdAt }
        .map { ChatFileHit(it.blockId, it.imageId, it.fileName, it.mimeType, it.createdAt) }

/** 索引记录 → 按天分堆（日历用）。 */
internal fun chatDateIndexFromRecords(
    records: List<ChatHistoryRecord>,
    nowMs: Long = System.currentTimeMillis(),
): List<ChatDateHit> {
    val withTime = records.filter { it.createdAt > 0 }.sortedBy { it.createdAt }
    if (withTime.isEmpty()) return emptyList()
    val byDay = LinkedHashMap<String, MutableList<ChatHistoryRecord>>()
    withTime.forEach { byDay.getOrPut(dayKeyOf(it.createdAt)) { mutableListOf() }.add(it) }
    return byDay.entries.map { (dayKey, list) ->
        ChatDateHit(
            dayKey = dayKey,
            label = dayLabel(dayKey, list.first().createdAt, nowMs),
            blockId = list.first().blockId,
            count = list.size,
        )
    }.sortedByDescending { it.dayKey }
}

/**
 * 「我的消息」：自己发过的每一条，**最近的在上面**，每条都是一个跳转锚点。
 *
 * 摘录取第一条非空行（多行提示词的第一行最好认），长了下刀。
 */
internal fun chatUserMessages(blocks: List<VisibleChatBlock>, limit: Int = 500): List<ChatSearchHit> =
    blocks.filterIsInstance<UserTextBlock>()
        .sortedByDescending { it.createdAt }
        .take(limit)
        .map { block ->
            ChatSearchHit(
                blockId = block.stableId,
                isUser = true,
                excerpt = firstLineExcerpt(block.text),
                createdAt = block.createdAt,
            )
        }

private const val FIRST_LINE_LIMIT = 90

private fun firstLineExcerpt(text: String): String {
    val line = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    if (line.isEmpty()) return text.trim().take(FIRST_LINE_LIMIT)
    return if (line.length > FIRST_LINE_LIMIT) line.take(FIRST_LINE_LIMIT) + "…" else line
}

/** 会话里所有发过的文件（生成媒体：图片/视频/音频/文档）。 */
internal fun chatFileList(blocks: List<VisibleChatBlock>): List<ChatFileHit> =
    blocks.filterIsInstance<GeneratedImageBlock>()
        .sortedByDescending { it.createdAt }
        .map {
            ChatFileHit(
                blockId = it.stableId,
                imageId = it.imageId,
                fileName = it.fileName,
                mimeType = it.mimeType.orEmpty(),
                createdAt = it.createdAt,
            )
        }

internal fun dayLabel(dayKey: String, atMs: Long, nowMs: Long): String {
    val now = Calendar.getInstance().apply { timeInMillis = nowMs }
    val at = Calendar.getInstance().apply { timeInMillis = atMs }
    val sameDay = at.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
        at.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
    if (sameDay) return "今天"
    val yesterday = Calendar.getInstance().apply {
        timeInMillis = nowMs
        add(Calendar.DAY_OF_YEAR, -1)
    }
    val isYesterday = at.get(Calendar.YEAR) == yesterday.get(Calendar.YEAR) &&
        at.get(Calendar.DAY_OF_YEAR) == yesterday.get(Calendar.DAY_OF_YEAR)
    if (isYesterday) return "昨天"
    return if (at.get(Calendar.YEAR) == now.get(Calendar.YEAR)) {
        SimpleDateFormat("M月d日", Locale.getDefault()).format(Date(atMs))
    } else {
        SimpleDateFormat("yyyy年M月d日", Locale.getDefault()).format(Date(atMs))
    }
}

private const val EXCERPT_BEFORE = 36
private const val EXCERPT_AFTER = 60

private fun excerptAround(text: String, index: Int, length: Int): String {
    val start = (index - EXCERPT_BEFORE).coerceAtLeast(0)
    val end = (index + length + EXCERPT_AFTER).coerceAtMost(text.length)
    val slice = text.substring(start, end).replace('\n', ' ').trim()
    return buildString {
        if (start > 0) append("…")
        append(slice)
        if (end < text.length) append("…")
    }
}
