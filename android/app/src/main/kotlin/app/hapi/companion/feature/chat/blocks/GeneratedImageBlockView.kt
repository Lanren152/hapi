package app.hapi.companion.feature.chat.blocks

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import app.hapi.companion.ui.components.HapiDropdownMenu
import app.hapi.companion.ui.components.rememberHapiMenuAnchor
import app.hapi.companion.ui.components.HapiMenuIcon
import app.hapi.companion.ui.components.hapiMediaFrame
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.R
import app.hapi.companion.feature.chat.ChatMedia
import app.hapi.companion.feature.chat.LocalChatMedia
import app.hapi.companion.feature.files.SharedFileFetch
import app.hapi.companion.feature.files.mimeTypeFor
import app.hapi.companion.feature.chat.composer.ImageGlyph
import app.hapi.companion.feature.chat.modelOf
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiCardLift
import app.hapi.protocol.chat.GeneratedImageBlock
import coil.ImageLoader
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
import coil.request.SuccessResult
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 会话里一张 agent 生成的图片；查看器用它左右翻页（微信式）。 */
internal data class ChatImageEntry(val imageId: String, val fileName: String)

/** 本会话所有生成图片，按出现顺序——由 ChatTranscript 提供。 */
internal val LocalChatImageGallery = staticCompositionLocalOf<List<ChatImageEntry>> { emptyList() }

/**
 * 打开图片查看器（按 imageId）——**状态不在行里**，由 ChatTranscript 持有。
 *
 * 病根（2026-10-18 曹大人）：查看器开关原来记在 `GeneratedImageBlockView` 自己的
 * `remember` 里，也就是记在 LazyColumn 的**某一行**上。新回复一来，转录滚到底，
 * 那一行离开组合 → 状态没了 → 图片自动消失，人被拽到新消息上。
 * 开关提到列表外，行被回收也不影响。
 */
internal val LocalImageGalleryOpener = staticCompositionLocalOf<((String) -> Unit)?> { null }

/**
 * Hub-generated image (`/api/sessions/:id/generated-images/:imageId`), loaded
 * through the per-hub authed Coil loader ([LocalChatMedia]). 加载中有转圈提示，
 * 失败有明确文案；点开进全屏查看器：**左右翻页（微信式）**、双指缩放、
 * 双击放大、长按保存。
 */
@Composable
fun GeneratedImageBlockView(block: GeneratedImageBlock, modifier: Modifier = Modifier) {
    val media = LocalChatMedia.current
    val gallery = LocalChatImageGallery.current
    val openGallery = LocalImageGalleryOpener.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val url = remember(block.imageId) { media.generatedImageUrl(block.imageId) }
    // 兜底：外面没挂 opener（预览/测试）时，自己在行内开查看器。
    var fallbackViewerOpen by remember { mutableStateOf(false) }

    if (media.imageLoader == null || url == null) {
        Row(
            modifier = modifier.padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = ImageGlyph,
                contentDescription = null,
                tint = MaterialTheme.hapi.hint,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = block.fileName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.hapi.hint,
            )
        }
        return
    }

    // 按 mimeType 分流（2026-10-10）：图片走原查看器；视频/音频/其他文件各走
    // 自己的卡片视图——CLI 的 display_video / display_media 都投递到这条通道。
    val mime = block.mimeType.orEmpty()
    when {
        mime.startsWith("video/") -> {
            VideoBlockView(block = block, url = url, media = media, modifier = modifier)
            return
        }
        mime.startsWith("audio/") -> {
            AudioBlockView(block = block, url = url, media = media, modifier = modifier)
            return
        }
        mime.isNotEmpty() && !mime.startsWith("image/") -> {
            FileBlockView(block = block, url = url, media = media, modifier = modifier)
            return
        }
    }

    // 图片分支保留完整下载状态；视频/音频/文件仍由各自卡片订阅，避免重复请求。
    val localState = rememberLocalMedia(block, media)
    val localFile = localState.file
    val interaction = remember { MutableInteractionSource() }
    Column(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            // 竖图按自身比例收紧外框（2026-12-13）：整行铺满时，竖图两侧各让出
            // 一大片空白，玻璃边贴着空白走。比例读到之前照旧铺满，读到后只对
            // 竖图收窄；横向和方形图不受影响。
            // 收窄后居中（2026-12-13 曹大人）：靠左时右边剩一大片空，像没排满的
            // 版面；居中左右留白相等，读起来是「一张照片」。扇形图组的主卡本来
            // 就居中，单图和它对齐。
            var ratio by remember(block.imageId) { mutableFloatStateOf(0f) }
            val narrow = ratio in 0.05f..SINGLE_IMAGE_PORTRAIT_RATIO
            val sizeModifier = if (narrow) {
                Modifier
                    .widthIn(max = maxWidth * SINGLE_IMAGE_PORTRAIT_MAX)
                    .heightIn(max = 360.dp)
                    .aspectRatio(ratio)
                    .align(Alignment.Center)
            } else {
                Modifier.fillMaxWidth().heightIn(max = 360.dp)
            }
            SubcomposeAsyncImage(
                model = localFile ?: url,
                imageLoader = media.imageLoader,
                contentDescription = block.fileName,
                contentScale = ContentScale.Fit,
                modifier = sizeModifier
                    .testTag("chat-image-" + block.imageId)
                    // 玻璃只包边：外沿把图从页底分出来，图本体不糊（I-77）。
                    .hapiMediaFrame(
                        shape = RoundedCornerShape(MaterialTheme.radii.block),
                        interactionSource = interaction,
                    )
                    .clickable(
                        interactionSource = interaction,
                        indication = LocalIndication.current,
                    ) {
                        if (openGallery != null) {
                            openGallery(block.imageId)
                        } else {
                            fallbackViewerOpen = true
                        }
                    },
                loading = { ImageLoadingPlaceholder() },
                error = { ImageLoadFailedPlaceholder() },
                success = { state ->
                    val isz = state.painter.intrinsicSize
                    if (isz.width.isFinite() && isz.height.isFinite() &&
                        isz.width > 0f && isz.height > 0f
                    ) {
                        val real = isz.width / isz.height
                        LaunchedEffect(real) {
                            if (abs(real - ratio) > 0.001f) ratio = real
                        }
                    }
                    SubcomposeAsyncImageContent()
                },
            )
        }
        if (localState.downloading && localFile == null) {
            MediaDownloadProgress(percent = localState.percent)
        }
    }

    if (fallbackViewerOpen) {
        val entries = gallery.ifEmpty { listOf(ChatImageEntry(block.imageId, block.fileName)) }
        val start = entries.indexOfFirst { it.imageId == block.imageId }.coerceAtLeast(0)
        ImageGalleryDialog(
            entries = entries,
            startIndex = start,
            imageLoader = media.imageLoader,
            modelOf = { entry -> media.modelOf(entry.imageId, entry.fileName) },
            onDismiss = { fallbackViewerOpen = false },
            onShare = { entry -> scope.launch { shareChatImage(context, media, entry) } },
        )
    }
}

/** 照片卡最大高度；行高统一靠它。 */
private val FanMaxHeight = 196.dp

/** 单张竖图最多占内容宽度的比例；横向、方形图仍铺满（2026-12-13）。 */
private const val SINGLE_IMAGE_PORTRAIT_MAX = 0.62f

/** 宽/高低于这个值算竖图。 */
private const val SINGLE_IMAGE_PORTRAIT_RATIO = 0.94f

/** 单张卡片最多占容器宽度的比例。 */
private const val FanCardWidthFraction = 0.46f

/** 左右两张邻居照片露出的宽度。 */
private val PeekVisible = 7.dp

/** 邻居照片往后退：压暗 6%、缩 3%，主卡才立得出来（2026-12-13）。 */
private const val PeekDim = 0.94f
private const val PeekScale = 0.97f

/** 缩小后补回的露出宽度：退后的卡片仍露同样一条边，不然像被吃掉了。 */
private val PeekRecede = 2.dp

/**
 * 一组连续生成的图片，照微信多图消息的样子摆（2026-12-09 曹大人定稿）。
 *
 * - 当前这张立在中间；前后两张各贴着它露出一条边，不旋转——微信正常状态
 *   就是这样，滑动时的倾斜只是它的动效，不照搬。
 * - 卡上不挂页码、计数角标，跟微信一致；张数由读屏描述播报。
 * - 横向滑动翻页，默认停在新的一张；手动翻走后不再自动跟新图。
 * - 单击整堆打开全屏查看器（整场会话的图，从这里这张开始左右翻）。
 */
@Composable
internal fun ImageStackView(images: List<GeneratedImageBlock>, modifier: Modifier = Modifier) {
    if (images.isEmpty()) return
    val count = images.size
    val media = LocalChatMedia.current
    val gallery = LocalChatImageGallery.current
    val openGallery = LocalImageGalleryOpener.current
    val scope = rememberCoroutineScope()
    var fallbackBlock by remember { mutableStateOf<GeneratedImageBlock?>(null) }
    val pagerState = rememberPagerState(initialPage = images.lastIndex) { count }
    // 跟着最新一张走；用户自己翻到别处就停跟，翻回最后一张再恢复。
    var followTail by remember(images.first().imageId) { mutableStateOf(true) }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) followTail = pagerState.currentPage == pagerState.pageCount - 1
        }
    }
    LaunchedEffect(count) {
        if (pagerState.currentPage > images.lastIndex) {
            // 转录重组时这一堆可能变短；页码先夹回去，别让翻页器拿着旧下标。
            pagerState.scrollToPage(images.lastIndex)
        } else if (followTail && pagerState.currentPage != images.lastIndex) {
            pagerState.scrollToPage(images.lastIndex)
        }
    }
    val currentPage = pagerState.currentPage.coerceIn(0, images.lastIndex)
    val nextLabel = stringResource(R.string.chat_image_stack_action_next)
    val prevLabel = stringResource(R.string.chat_image_stack_action_previous)

    // 当前这张的实际尺寸：左右邻居照它的尺寸贴边，不自己算比例。
    var frontSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current

    // 点击和读屏语义放在翻页页内，不放在外层：外层挂 clickable 会把
    // 横向拖动吃掉，翻页就滑不动了（2026-12-09 模拟器实测）。
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(FanMaxHeight)
            .clipToBounds()
            .testTag("chat-image-stack"),
    ) {
        val cardMaxWidth = maxWidth * FanCardWidthFraction
        // 左右邻居：和当前这张一样大，只各露出一条边，纯装饰、不进读屏。
        val frontWidthDp = with(density) { frontSize.width.toDp() }
        val frontHeightDp = with(density) { frontSize.height.toDp() }
        if (frontSize.width > 0 && frontSize.height > 0) {
            if (currentPage > 0) {
                PeekCard(
                    image = images[currentPage - 1],
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(frontWidthDp, frontHeightDp)
                        // 退后一格：压暗 + 缩小，露出的边补回缩放吃掉的宽度。
                        .graphicsLayer {
                            translationX = -(PeekVisible + PeekRecede).toPx()
                            alpha = PeekDim
                            scaleX = PeekScale
                            scaleY = PeekScale
                        },
                )
            }
            if (currentPage < images.lastIndex) {
                PeekCard(
                    image = images[currentPage + 1],
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(frontWidthDp, frontHeightDp)
                        .graphicsLayer {
                            translationX = (PeekVisible + PeekRecede).toPx()
                            alpha = PeekDim
                            scaleX = PeekScale
                            scaleY = PeekScale
                        },
                )
            }
        }
        HorizontalPager(
            state = pagerState,
            key = { index -> images.getOrNull(index)?.imageId ?: "stack-missing-$index" },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val pageImage = images.getOrNull(page)
            if (pageImage == null) return@HorizontalPager
            val pageDescription = stringResource(
                R.string.chat_image_stack_page_description,
                page.coerceAtMost(count - 1) + 1,
                count,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable {
                        val target = pageImage
                        if (openGallery != null) openGallery(target.imageId) else fallbackBlock = target
                    }
                    .semantics {
                        contentDescription = pageDescription
                        customActions = listOf(
                            CustomAccessibilityAction(nextLabel) {
                                if (pagerState.currentPage < images.lastIndex) {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                                }
                                true
                            },
                            CustomAccessibilityAction(prevLabel) {
                                if (pagerState.currentPage > 0) {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                }
                                true
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                FanImageCard(
                    image = pageImage,
                    maxWidth = cardMaxWidth,
                    modifier = if (page == pagerState.currentPage) {
                        Modifier.onSizeChanged { frontSize = it }
                    } else {
                        Modifier
                    },
                )
            }
        }
    }

    val imageLoader = media.imageLoader
    if (fallbackBlock != null && imageLoader != null) {
        val block = fallbackBlock!!
        val entries = gallery.ifEmpty { listOf(ChatImageEntry(block.imageId, block.fileName)) }
        val start = entries.indexOfFirst { it.imageId == block.imageId }.coerceAtLeast(0)
        ImageGalleryDialog(
            entries = entries,
            startIndex = start,
            imageLoader = imageLoader,
            modelOf = { entry -> media.modelOf(entry.imageId, entry.fileName) },
            onDismiss = { fallbackBlock = null },
        )
    }
}

/**
 * 扇形里的一张照片：按原比例、cover 裁切（裁掉的是显示层，点开看全图），
 * 圆角 6dp，尺寸受 [maxWidth] 和 [FanMaxHeight] 约束。读屏由外层整堆统一播报。
 */
@Composable
private fun FanImageCard(
    image: GeneratedImageBlock,
    maxWidth: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    val media = LocalChatMedia.current
    val url = remember(image.imageId) { media.generatedImageUrl(image.imageId) }
    if (media.imageLoader == null || url == null) return
    val localState = rememberLocalMedia(image, media)
    // 先按 3:4 占位，画出来知道真实比例后再校正一次。
    var ratio by remember(image.imageId) { mutableFloatStateOf(3f / 4f) }
    SubcomposeAsyncImage(
        model = localState.file ?: url,
        imageLoader = media.imageLoader,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .widthIn(max = maxWidth)
            .heightIn(max = FanMaxHeight)
            .aspectRatio(ratio)
            // 主卡离地：一圈轻接触影，前后两张退后才能分出前后（浅色才画）。
            .hapiCardLift(
                fill = MaterialTheme.colorScheme.surfaceContainerHighest,
                radius = 6.dp,
                topLight = false,
            )
            .hapiMediaFrame(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clearAndSetSemantics {},
        loading = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            }
        },
        error = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.image_load_failed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(8.dp),
                )
            }
        },
        success = { state ->
            val isz = state.painter.intrinsicSize
            if (isz.width.isFinite() && isz.height.isFinite() && isz.width > 0f && isz.height > 0f) {
                // 微信的图片卡是 3:4 到 4:3 之间的窗口：长截图裁成 3:4，
                // 超宽图裁成 4:3，点开才看全图。
                val real = (isz.width / isz.height).coerceIn(3f / 4f, 4f / 3f)
                LaunchedEffect(real) {
                    if (abs(real - ratio) > 0.001f) ratio = real
                }
            }
            SubcomposeAsyncImageContent()
        },
    )
}

/** 左右的邻居照片：和当前这张同尺寸，cover 裁切，只露一条边。纯装饰，不进读屏。 */
@Composable
private fun PeekCard(image: GeneratedImageBlock, modifier: Modifier = Modifier) {
    val media = LocalChatMedia.current
    val url = remember(image.imageId) { media.generatedImageUrl(image.imageId) }
    if (media.imageLoader == null || url == null) return
    val localState = rememberLocalMedia(image, media)
    Box(
        modifier = modifier
            .hapiMediaFrame(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clearAndSetSemantics {},
    ) {
        SubcomposeAsyncImage(
            model = localState.file ?: url,
            imageLoader = media.imageLoader,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            loading = {},
            error = {},
        )
    }
}

/** 加载中：转圈 + 文案——别让人对着空白猜「是不是没发出来」。 */
@Composable
internal fun ImageLoadingPlaceholder(height: androidx.compose.ui.unit.Dp = 160.dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(MaterialTheme.radii.block))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.image_loading),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun ImageLoadFailedPlaceholder(height: androidx.compose.ui.unit.Dp = 120.dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(MaterialTheme.radii.block))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.image_load_failed),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

/**
 * 全屏查看器：**左右翻页**（微信式，顶栏显示「3 / 7」）、每页可缩放，
 * 长按或「更多」里保存到相册。缩放中暂停翻页，避免拖动图片时误翻页。
 *
 * 由 ChatTranscript 在**列表之外**持有（见 [LocalImageGalleryOpener]）：
 * 新消息把图片那一行滚出视口，查看器也不会被顺手关掉。
 */
@Composable
internal fun ImageGalleryDialog(
    entries: List<ChatImageEntry>,
    startIndex: Int,
    imageLoader: ImageLoader,
    modelOf: (ChatImageEntry) -> Any?,
    onDismiss: () -> Unit,
    onShare: ((ChatImageEntry) -> Unit)? = null,
) {
    if (entries.isEmpty()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = startIndex.coerceIn(0, entries.lastIndex)) {
        entries.size
    }
    // 查看器开着时 Agent 又发一张图：entries 会重组。列表变短（历史窗口裁掉旧图）
    // 时，pager 的 currentPage 可能暂时超过 lastIndex；内容/ key 先做安全访问，
    // 这里再把页码夹回去，避免越界闪退。
    LaunchedEffect(entries.size) {
        if (entries.isNotEmpty() && pagerState.currentPage > entries.lastIndex) {
            pagerState.scrollToPage(entries.lastIndex)
        }
    }
    val safePage = if (entries.isEmpty()) 0 else pagerState.currentPage.coerceIn(0, entries.lastIndex)
    var zoomed by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val savedText = stringResource(R.string.image_saved)
    val failedText = stringResource(R.string.image_save_failed)

    fun save(entry: ChatImageEntry) {
        val model = modelOf(entry) ?: return
        if (saving) return
        saving = true
        scope.launch {
            val ok = saveImageToGallery(context, imageLoader, model, entry.fileName)
            saving = false
            Toast.makeText(context, if (ok) savedText else failedText, Toast.LENGTH_SHORT).show()
        }
    }

    // 进场：淡入 + 0.96→1 轻微放大（2026-10-09，纯 transform，零开销）。
    val appear = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(
            1f,
            app.hapi.companion.ui.theme.Motion.enter(app.hapi.companion.ui.theme.Motion.Short),
        )
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = appear.value
                    val scale = 0.96f + 0.04f * appear.value
                    scaleX = scale
                    scaleY = scale
                }
                .background(Color.Black.copy(alpha = 0.94f)),
        ) {
            HorizontalPager(
                state = pagerState,
                // 放大后先拖动图片，不再触发翻页；缩回 1× 恢复翻页。
                userScrollEnabled = !zoomed,
                key = { index -> entries.getOrNull(index)?.imageId ?: "missing-image-$index" },
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val entry = entries.getOrNull(page)
                if (entry != null) {
                    ZoomableImage(
                        model = modelOf(entry),
                        imageLoader = imageLoader,
                        contentDescription = entry.fileName,
                        onZoomChanged = { zoomed = it },
                        onLongPress = { save(entry) },
                    )
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        R.string.image_page_indicator,
                        safePage + 1,
                        entries.size,
                    ),
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 12.dp),
                )
                Spacer(Modifier.weight(1f))
                if (onShare != null) {
                    IconButton(
                        onClick = {
                            entries.getOrNull(pagerState.currentPage)?.let(onShare)
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = stringResource(R.string.image_share),
                            tint = Color.White,
                        )
                    }
                }
                val menuAnchor = rememberHapiMenuAnchor()
                Box(menuAnchor.modifier) {
                    IconButton(onClick = { menuOpen = true }) {
                        HapiMenuIcon(
                            expanded = menuOpen,
                            collapsedIcon = Icons.Default.MoreVert,
                            collapsedDescription = stringResource(R.string.image_more_actions),
                            expandedDescription = stringResource(R.string.image_more_actions),
                            tint = Color.White,
                        )
                    }
                    HapiDropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        anchor = menuAnchor.bounds,
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.image_save_to_device)) },
                            leadingIcon = { Icon(DownloadIcon, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                entries.getOrNull(pagerState.currentPage)?.let(::save)
                            },
                        )
                        if (onShare != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.image_share)) },
                                leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    entries.getOrNull(pagerState.currentPage)?.let(onShare)
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.image_close)) },
                            onClick = {
                                menuOpen = false
                                onDismiss()
                            },
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.image_viewer_hint),
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 20.dp),
            )
        }
    }
}

/**
 * 缩放/拖动的变换状态（2026-10-14 提出来，方便单测直接断言数值）。
 *
 * 三个量就是 `graphicsLayer` 的 transform；原点固定在**节点中心**，
 * 所以「以手指为锚点缩放」要靠位移补出来（见 [ZoomableImage] 的手势代码）。
 */
internal class ZoomTransformState {
    var scale by mutableFloatStateOf(1f)
    var offsetX by mutableFloatStateOf(0f)
    var offsetY by mutableFloatStateOf(0f)
}

/**
 * 把一次手势事件并进变换（纯函数，好拿精确数字断言）。
 *
 * [pan] 和 [centroid] 都是**局部坐标**——指针事件是按**未缩放**的节点坐标发过来的，
 * 这是两条行为的共同根源：
 *
 * 1. **位移要乘 scale**。放大 6× 时手指在屏幕上走 600px，事件里只有 100px；不乘回去
 *    就是「越放大越拖不动」（2026-10-14 曹大人实测）。
 * 2. **以手指中心为锚点缩放**。`graphicsLayer` 的变换原点固定在节点中心，所以要按
 *    「手指中心相对节点中心」的偏移乘倍数差补进位移，手指下那块内容才原地不动；
 *    不补就「只能从图片中心放大」（同一天实测的第二条）。[centroid] 传
 *    [Offset.Unspecified] 表示这一帧没有可用的中心（单指时由位移承担）。
 */
internal fun ZoomTransformState.applyGesture(
    zoomChange: Float,
    pan: Offset,
    centroid: Offset,
    width: Int,
    height: Int,
) {
    val previous = scale
    scale = (scale * zoomChange).coerceIn(1f, 6f)
    if (centroid != Offset.Unspecified) {
        val anchor = (centroid - Offset(width / 2f, height / 2f)) * (previous - scale)
        offsetX += anchor.x
        offsetY += anchor.y
    }
    offsetX += pan.x * scale
    offsetY += pan.y * scale
    val maxX = width * (scale - 1f) / 2f
    val maxY = height * (scale - 1f) / 2f
    offsetX = offsetX.coerceIn(-maxX, maxX)
    offsetY = offsetY.coerceIn(-maxY, maxY)
}

/** 单张可缩放图片：双指缩放/拖动、双击放大缩小、长按保存。 */
@Composable
internal fun ZoomableImage(
    /** Coil 模型：本地 [java.io.File] 或网络 URL。 */
    model: Any?,
    imageLoader: ImageLoader,
    contentDescription: String,
    onZoomChanged: (Boolean) -> Unit,
    onLongPress: () -> Unit,
    transform: ZoomTransformState = remember { ZoomTransformState() },
) {
    var scale by transform::scale
    var offsetX by transform::offsetX
    var offsetY by transform::offsetY

    // 缩放状态上报给外层的翻页开关。
    //
    // **不能写 `LaunchedEffect(scale) { onZoomChanged(…) }`**：那会在**组合阶段**读
    // scale，而 LaunchedEffect 的键一变就要重组整个作用域 —— 于是每次缩放变化都把
    // ZoomableImage 重组一遍，连带里面的 `SubcomposeAsyncImage` 重新子组合、图片请求
    // 重算。捏合时这是**每帧一次**，就是「放大了之后非常慢、肉机肉的」
    // （2026-10-14 曹大人反馈）。
    // 换成 snapshotFlow：组合阶段一次都不读 scale，只在**布尔翻转**时回调一次。
    val reportZoom by rememberUpdatedState(onZoomChanged)
    LaunchedEffect(Unit) {
        snapshotFlow { scale > 1.05f }.distinctUntilChanged().collect { reportZoom(it) }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        SubcomposeAsyncImage(
            model = model,
            imageLoader = imageLoader,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp)
                // **必须用 lambda 版**：非 lambda 的 `graphicsLayer(scaleX = …)` 会在
                // **组合阶段**读取 scale/offset —— 每一次手势事件都触发一次重组，而
                // 里面包的是 `SubcomposeAsyncImage`（子组合 + 图片加载管线），等于每帧
                // 重跑一遍加载。表现就是「缩放后拖动非常慢、不跟手」（2026-10-13 曹大人实测）。
                // lambda 版把状态读取推迟到**绘制阶段**，重组一次都不发生——相册类应用
                // 处理手势变换的标准做法。
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offsetX
                    translationY = offsetY
                }
                // 手势仲裁（2026-10-08）：`Modifier.transformable` 会把**单指拖动**
                // 也吃掉，外层翻页器就再也收不到手势（实测翻不动页）。这里自己处理：
                // 1× 时单指放行给翻页、双指才缩放；放大后单指用来拖动图片。
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var zooming = false
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } >= 2) zooming = true
                            if (zooming || transform.scale > 1.01f) {
                                val zoomChange = event.calculateZoom()
                                val pan = event.calculatePan()
                                if (zoomChange != 1f || pan != Offset.Zero) {
                                    transform.applyGesture(
                                        zoomChange = zoomChange,
                                        pan = pan,
                                        centroid = event.calculateCentroid(useCurrent = true),
                                        width = size.width,
                                        height = size.height,
                                    )
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                            if (event.changes.none { it.pressed }) break
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.05f) {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                            } else {
                                scale = 2.5f
                            }
                        },
                        onLongPress = { onLongPress() },
                    )
                },
            loading = { ImageLoadingPlaceholder() },
            error = { ImageLoadFailedPlaceholder() },
        )
    }
}

/**
 * 分享聊天图片（2026-12-07）：本地副本优先；没有副本就拉一次字节落缓存，
 * 再交给系统分享面板。拉取失败静默返回，不打断查看。
 */
internal suspend fun shareChatImage(
    context: Context,
    media: ChatMedia,
    entry: ChatImageEntry,
) {
    val cached = media.mediaStore?.fileFor(entry.imageId)
    val file = cached ?: withContext(Dispatchers.IO) {
        val bytes = media.fetchBytes?.invoke(entry.imageId) ?: return@withContext null
        val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
        val name = entry.fileName.replace(Regex("[/\\\\]"), "_").ifBlank { "image.png" }
        File(dir, name).also { it.writeBytes(bytes) }
    } ?: return
    val mime = mimeTypeFor(file.name).ifBlank { "image/png" }
    SharedFileFetch.share(context, file, mime)
}

/**
 * 保存到系统相册：API 29+ 走 MediaStore（免权限）；更老的系统退到应用专属目录
 * （minSdk 26 不想为保存图片再要一个存储权限）。
 */
private suspend fun saveImageToGallery(
    context: Context,
    loader: ImageLoader,
    data: Any?,
    fileName: String,
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val request = ImageRequest.Builder(context).data(data).build()
        val drawable = (loader.execute(request) as? SuccessResult)?.drawable ?: return@runCatching false
        val bitmap = drawable.toBitmap()
        val name = fileName.ifBlank { "hapi-image.png" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/HAPI")
            }
            val uri = context.contentResolver
                .insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@runCatching false
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: return@runCatching false
            true
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "HAPI").apply { mkdirs() }
            File(dir, name).outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            true
        }
    }.getOrDefault(false)
}

/**
 * 「保存到本地」用的下载图标（Material 基础图标集里没有 Download，
 * 按 24dp 官方 file_download 路径自绘——与 CopyIcon 的处理一致）。
 */
private val DownloadIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Download",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).path(fill = SolidColor(Color.Black)) {
        moveTo(5f, 20f)
        horizontalLineTo(19f)
        verticalLineTo(18f)
        horizontalLineTo(5f)
        close()
        moveTo(19f, 9f)
        horizontalLineTo(15f)
        verticalLineTo(3f)
        horizontalLineTo(9f)
        verticalLineTo(9f)
        horizontalLineTo(5f)
        lineTo(12f, 16f)
        close()
    }.build()
}
