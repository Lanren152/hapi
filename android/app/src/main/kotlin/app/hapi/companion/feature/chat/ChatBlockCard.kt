package app.hapi.companion.feature.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import app.hapi.companion.feature.chat.blocks.AgentEventBlockView
import app.hapi.companion.feature.chat.blocks.AgentReasoningBlockView
import app.hapi.companion.feature.chat.blocks.AgentTextBlockView
import app.hapi.companion.feature.chat.blocks.CliOutputBlockView
import app.hapi.companion.feature.chat.blocks.CodexReviewBlockView
import app.hapi.companion.feature.chat.blocks.GeneratedImageBlockView
import app.hapi.companion.feature.chat.blocks.ToolCallBlockView
import app.hapi.companion.feature.chat.blocks.ToolGroupBlockView
import app.hapi.companion.feature.chat.blocks.UserTextBlockView
import app.hapi.protocol.chat.AgentEventBlock
import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.ChatBlock
import app.hapi.protocol.chat.CliOutputBlock
import app.hapi.protocol.chat.CodexReviewBlock
import app.hapi.protocol.chat.GeneratedImageBlock
import app.hapi.protocol.chat.ToolCallBlock
import app.hapi.protocol.chat.ToolGroupBlock
import app.hapi.protocol.chat.UserTextBlock
import app.hapi.protocol.chat.VisibleChatBlock
import coil.ImageLoader

/**
 * Hub-scoped media plumbing for chat blocks: the authed Coil loader plus the
 * generated-image URL builder (both from `HubGraph`). Null loader (previews,
 * tests) degrades to a filename placeholder.
 */
data class ChatMedia(
    val imageLoader: ImageLoader?,
    val generatedImageUrl: (imageId: String) -> String?,
    /**
     * Markdown 正文内联图片（第三方 URL）专用：**不带 hub JWT** 的 loader。
     * 复用 [imageLoader] 会把 hub 令牌发给外部站点。
     */
    val markdownImageLoader: ImageLoader? = null,
    /** agent 发来的非图片媒体：下载原始字节（鉴权）。null = 预览/测试环境。 */
    val fetchBytes: (suspend (imageId: String) -> ByteArray?)? = null,
    /** 带进度的下载（大文件用）；null ⇒ 退回 [fetchBytes]。 */
    val fetchBytesProgress: (suspend (imageId: String, onProgress: (Long, Long) -> Unit) -> ByteArray?)? = null,
    /** 视频流式播放的鉴权请求头（VideoView 用）。 */
    val streamHeaders: (suspend () -> Map<String, String>)? = null,
    /** 生成媒体的字节数（卡片副行显示大小）；null = 不去查。 */
    val fetchSize: (suspend (imageId: String) -> Long?)? = null,
    /** 本地副本存取（自动下载 / 离线打开）。null = 预览/测试环境。 */
    val mediaStore: app.hapi.companion.feature.files.DownloadedMediaStore? = null,
    /**
     * 共享文件卡（hapi-block `file`）的本地副本库（2026-12-10）。自动下载、
     * 离线打开、保存到系统下载都从这里取；null = 退回旧的一次性下载。
     */
    val sharedFiles: app.hapi.companion.feature.files.SharedFileStore? = null,
    /**
     * 流式写出生成媒体的原始字节（视频/音频保存、分享用，几十 MB 不进内存）。
     * 成功返回 true；取消协程即中断。null ⇒ 退回 [fetchBytes]。
     */
    val streamBytes: (suspend (
        imageId: String,
        sink: java.io.OutputStream,
        onProgress: (Long, Long) -> Unit,
    ) -> Boolean)? = null,
)

val LocalChatMedia = staticCompositionLocalOf { ChatMedia(imageLoader = null, generatedImageUrl = { null }) }

/**
 * 查看器/播放器/卡片用的模型：**本地副本优先**，没有才走网络 URL。
 * 电脑断联时本地这份是唯一还能打开的。
 */
fun ChatMedia.modelOf(imageId: String, fileName: String): Any? {
    mediaStore?.fileFor(imageId)?.let { return it }
    return generatedImageUrl(imageId)
}

/** Stable LazyColumn key. */
val VisibleChatBlock.stableId: String
    get() = when (this) {
        is ChatBlock -> id
        is ToolGroupBlock -> id
    }

/** LazyColumn contentType (recycling bucket). */
val VisibleChatBlock.contentKind: String
    get() = when (this) {
        is ChatBlock -> kind
        is ToolGroupBlock -> kind
    }

/**
 * LazyColumn 的 key 必须唯一，**重复 id 会让 Compose 直接抛异常闪退**
 * （"Key ... was already used"）。线数据确实会重复：重放、窗口合并、子代理
 * 侧链的重复投递都可能让同一个 id 出现两次——列表 key 用它就会在进入那个
 * 页面时崩（用户侧表现为「点工具调用有几率闪退」）。
 * 这里按 id 去重，保留第一次出现（后到的重复投递内容相同）。
 */
internal fun <T> List<T>.distinctById(id: (T) -> String): List<T> =
    if (size <= 1) this else distinctBy(id)

/**
 * One thread entry: dispatches a reduced [VisibleChatBlock] to its card —
 * the Compose analogue of the web's block-kind → component mapping
 * (`HappyThread` user/assistant/system messages + `ToolCard`/`ToolGroupCard`).
 * Also used recursively for tool-call children (sidechains).
 */
@Composable
fun ChatBlockCard(
    block: VisibleChatBlock,
    basePath: String?,
    modifier: Modifier = Modifier,
    processSteps: Int? = null,
    agentSummary: AgentReplySummary? = null,
    onOpenAgentSummary: (() -> Unit)? = null,
    /**
     * Rendered inside an agent's outer bubble (or a tool card): summaries sit
     * flat on the parent surface instead of stacking another card on top.
     */
    flat: Boolean = false,
    /** 尾部「⋯」（用户消息：引用 / 从这条分叉）。null = 不显示。 */
    onMore: (() -> Unit)? = null,
) {
    val render: @Composable (Modifier) -> Unit = { contentModifier ->
        when (block) {
            is UserTextBlock -> UserTextBlockView(block, contentModifier, onMore = onMore)
            is AgentTextBlock -> AgentTextBlockView(
                block,
                contentModifier,
                chrome = if (flat) MessageChrome.INNER else MessageChrome.BUBBLE,
                showActions = !flat && agentSummary == null,
            )
            is AgentReasoningBlock -> AgentReasoningBlockView(block, contentModifier)
            is AgentEventBlock -> AgentEventBlockView(block, contentModifier)
            is CliOutputBlock -> CliOutputBlockView(block, contentModifier)
            is GeneratedImageBlock -> GeneratedImageBlockView(block, contentModifier)
            is CodexReviewBlock -> CodexReviewBlockView(block, contentModifier)
            is ToolCallBlock -> ToolCallBlockView(block, basePath, contentModifier, processSteps, flat)
            is ToolGroupBlock -> ToolGroupBlockView(block, basePath, contentModifier, flat)
        }
    }
    val showSummary = !flat && agentSummary != null && onOpenAgentSummary != null
    if (showSummary) {
        Column(modifier = modifier.fillMaxWidth()) {
            render(Modifier)
            AgentReplySummaryRow(agentSummary!!, onOpenAgentSummary!!)
        }
    } else {
        render(modifier)
    }
}
