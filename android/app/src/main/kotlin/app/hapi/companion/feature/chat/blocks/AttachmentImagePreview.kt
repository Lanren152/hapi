package app.hapi.companion.feature.chat.blocks

import android.graphics.drawable.ColorDrawable
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import app.hapi.companion.R
import app.hapi.companion.feature.chat.LocalChatMedia
import app.hapi.companion.feature.chat.attachments.AttachmentPolicy
import app.hapi.companion.ui.components.HapiDownloadIcon
import app.hapi.companion.ui.components.HapiFullscreenOverlay
import app.hapi.companion.ui.theme.Motion
import coil.ImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 统一的图片附件预览项：
 * - 发送前（输入栏暂存）：直接传 [bytes]（[ComposerAttachmentUi.previewBytes]）；
 * - 发送后（用户气泡缩略图）：传 [dataUrl]（`ChatAttachment.previewUrl`），后台解出字节。
 */
data class PreviewableImage(
    val id: String,
    val fileName: String,
    val bytes: ByteArray? = null,
    val dataUrl: String? = null,
)

private const val IMAGE_PREVIEW_DISMISS_DRAG_DP = 120f

/**
 * 附件图片全屏预览浮层（2026-12-20）：复用 [HapiFullscreenOverlay] 与 [ZoomableImage]，
 * 支持左右翻页、双指缩放、双击放大、单击关闭、未放大时下滑关闭与保存到相册。
 */
@Composable
fun AttachmentImagePreviewDialog(
    items: List<PreviewableImage>,
    startIndex: Int,
    onDismiss: () -> Unit,
) {
    if (items.isEmpty()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = LocalChatSnackbar.current
    val sharedLoader = LocalChatMedia.current.imageLoader
    val imageLoader = remember(sharedLoader, context) {
        sharedLoader ?: ImageLoader(context)
    }
    val pagerState = rememberPagerState(initialPage = startIndex.coerceIn(0, items.lastIndex)) {
        items.size
    }
    LaunchedEffect(items.size) {
        if (items.isNotEmpty() && pagerState.currentPage > items.lastIndex) {
            pagerState.scrollToPage(items.lastIndex)
        }
    }
    val safePage = pagerState.currentPage.coerceIn(0, items.lastIndex)
    val currentItem = items[safePage]
    var zoomed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val dragOffsetY = remember { Animatable(0f) }
    val dismissThresholdPx = with(LocalDensity.current) { IMAGE_PREVIEW_DISMISS_DRAG_DP.dp.toPx() }
    val latestZoomed by rememberUpdatedState(zoomed)
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val savedText = stringResource(R.string.image_saved)
    val failedText = stringResource(R.string.image_save_failed)

    fun saveItem(item: PreviewableImage) {
        if (saving) return
        saving = true
        scope.launch {
            val data = item.bytes ?: withContext(Dispatchers.Default) {
                item.dataUrl?.let(AttachmentPolicy::bytesFromDataUrl)
            }
            val ok = data != null && saveImageToGallery(context, imageLoader, data, item.fileName)
            saving = false
            snackbar?.showSnackbar(if (ok) savedText else failedText)
        }
    }

    HapiFullscreenOverlay(
        onDismissRequest = onDismiss,
        dimAmount = 1f,
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        val dialogView = LocalView.current
        DisposableEffect(dialogWindow, dialogView) {
            dialogWindow?.setBackgroundDrawable(ColorDrawable(android.graphics.Color.BLACK))
            dialogWindow?.let { WindowCompat.getInsetsController(it, dialogView) }?.apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
            onDispose { }
        }

        val dragProgress = (dragOffsetY.value / dismissThresholdPx).coerceIn(0f, 1f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .graphicsLayer {
                    translationY = dragOffsetY.value
                    val s = 1f - dragProgress * 0.08f
                    scaleX = s
                    scaleY = s
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (!latestZoomed && dragOffsetY.value > dismissThresholdPx) {
                                latestOnDismiss()
                            } else {
                                scope.launch { dragOffsetY.animateTo(0f, Motion.Springs.snappy()) }
                            }
                        },
                        onDragCancel = {
                            scope.launch { dragOffsetY.animateTo(0f, Motion.Springs.snappy()) }
                        },
                        onVerticalDrag = { _, dragAmount ->
                            if (!latestZoomed) {
                                val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                                scope.launch { dragOffsetY.snapTo(next) }
                            }
                        },
                    )
                }
                .testTag("attachment-image-preview-dialog"),
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !zoomed,
                key = { index -> items.getOrNull(index)?.id ?: "missing-attachment-image-$index" },
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val item = items.getOrNull(page) ?: return@HorizontalPager
                val model by produceState<ByteArray?>(initialValue = item.bytes, item.id, item.dataUrl) {
                    value = item.bytes ?: withContext(Dispatchers.Default) {
                        item.dataUrl?.let(AttachmentPolicy::bytesFromDataUrl)
                    }
                }
                ZoomableImage(
                    model = model,
                    imageLoader = imageLoader,
                    contentDescription = item.fileName,
                    onZoomChanged = { zoomed = it },
                    onTap = {
                        if (!latestZoomed) latestOnDismiss()
                    },
                    onLongPress = { saveItem(item) },
                )
            }

            // 顶栏：左侧关闭 + 页码/文件名，右侧保存按钮。
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.72f),
                                Color.Transparent,
                            ),
                        ),
                    )
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("attachment-image-preview-close"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close_stroke),
                        contentDescription = stringResource(R.string.media_close),
                        tint = Color.White.copy(alpha = 0.94f),
                    )
                }
                val title = if (items.size > 1) {
                    "${safePage + 1} / ${items.size} · ${currentItem.fileName}"
                } else {
                    currentItem.fileName
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White.copy(alpha = 0.94f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                )
                IconButton(
                    onClick = { saveItem(currentItem) },
                    modifier = Modifier.testTag("attachment-image-preview-save"),
                ) {
                    Icon(
                        imageVector = HapiDownloadIcon,
                        contentDescription = stringResource(R.string.image_save_to_device),
                        tint = Color.White.copy(alpha = 0.86f),
                    )
                }
            }

            if (items.size > 1) {
                Text(
                    text = stringResource(R.string.image_viewer_hint),
                    color = Color.White.copy(alpha = 0.65f),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 18.dp),
                )
            }
        }
    }
}
