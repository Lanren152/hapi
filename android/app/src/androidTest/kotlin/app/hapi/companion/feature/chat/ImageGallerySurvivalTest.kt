package app.hapi.companion.feature.chat

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.companion.feature.chat.blocks.GeneratedImageBlockView
import app.hapi.companion.feature.settings.ChatDisplaySettings
import app.hapi.companion.ui.markdown.LocalMarkdownRenderCache
import app.hapi.companion.ui.markdown.MarkdownRenderCache
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.data.store.ChatHistoryPagingState
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.GeneratedImageBlock
import app.hapi.protocol.chat.UserTextBlock
import app.hapi.protocol.chat.VisibleChatBlock
import coil.ImageLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 图片查看器的**存活**（2026-10-18 曹大人实测：看图时来了新回复，图片自动消失、
 * 人被拽到新消息上）。
 *
 * 病根：查看器开关原来记在 `GeneratedImageBlockView` 自己的 `remember` 里，
 * 也就是记在 LazyColumn 的**某一行**上。新回复一来转录滚到底，那一行离开组合，
 * 开关跟着没了。修法是把开关提到列表外（`LocalImageGalleryOpener`）。
 *
 * 这个用例模拟的就是那个场景：开着图 → 追加一批新消息 → 滚到底（原图那行被
 * 回收）→ 查看器必须还在。把开关挪回行里，这条会红。
 */
class ImageGallerySurvivalTest {
    @get:Rule val compose = createComposeRule()

    private val state = mutableStateOf(chatState(listOf(imageBlock(), userMsg("u-1"))))
    private lateinit var list: LazyListState
    private lateinit var scope: CoroutineScope
    private val markdown = MarkdownRenderCache()

    private fun imageBlock() = GeneratedImageBlock(
        id = "img-1", localId = null, createdAt = 1_000L, invokedAt = null,
        imageId = "img-1", fileName = FILE_NAME, mimeType = "image/png",
        source = null, meta = null,
    )

    private fun userMsg(id: String) = UserTextBlock(
        id = id, localId = null, createdAt = 0L, invokedAt = null, text = "u $id",
        attachments = null, status = null, originalText = null, meta = null,
    )

    private fun agentMsg(id: String) = AgentTextBlock(
        id = id, localId = null, createdAt = 0L, invokedAt = null,
        text = "a $id", meta = null,
    )

    private fun chatState(blocks: List<VisibleChatBlock>) = ChatUiState(
        sessionId = "gallery-test",
        header = ChatHeaderUi("Gallery test", active = false, thinking = false, subtitle = null),
        flavor = null, basePath = null, blocks = blocks, permissionOverrides = emptyMap(),
        hasMore = false, isLoadingOlder = false, isSyncingTail = false, isInitialLoading = false,
        loadFailed = false, warning = null, tailRevision = 0,
    )

    @Test fun viewerStaysOpenWhenANewReplyArrives() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val loader = ImageLoader.Builder(context).build()
        val media = ChatMedia(
            imageLoader = loader,
            generatedImageUrl = { id -> "http://127.0.0.1:1/$id.png" },
        )
        val content: @Composable () -> Unit = {
            val savedScreens = rememberSaveableStateHolder()
            savedScreens.SaveableStateProvider(state.value.sessionId) {
                list = rememberLazyListState()
                scope = rememberCoroutineScope()
                HapiTheme {
                    CompositionLocalProvider(
                        LocalMarkdownRenderCache provides markdown,
                        LocalChatDisplay provides ChatDisplaySettings(),
                        LocalChatMedia provides media,
                    ) {
                        ChatTranscript(
                            state = state.value,
                            paging = ChatHistoryPagingState(),
                            jumpToken = 0L,
                            jumpingLatest = false,
                            onViewport = { _, _, _ -> },
                            onLayout = { _, _ -> },
                            onRetryHistory = {},
                            listState = list,
                        )
                    }
                }
            }
        }
        compose.setContent(content)
        compose.waitForIdle()

        // 点开图片 → 查看器（顶栏的「1 / 1」是它的标志）。
        compose.onNodeWithTag("chat-image-img-1").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("1 / 1").assertExists()

        // 一批新回复到达，并把转录滚到底——原图那一行会被 LazyColumn 回收。
        compose.runOnIdle {
            state.value = chatState(
                listOf(imageBlock(), userMsg("u-1")) + (2..120).flatMap { listOf(userMsg("u-$it"), agentMsg("a-$it")) },
            )
        }
        compose.waitForIdle()
        compose.runOnIdle { scope.launch { list.scrollToItem(state.value.blocks.size) } }
        compose.waitForIdle()

        compose.onNodeWithText("1 / 1").assertExists()
        // 原图那行确实已经滚出视口——否则这条断言什么都没证明。
        assertTrue("图片行应当已被回收，测试才有意义", list.firstVisibleItemIndex > 2)
    }

    private companion object {
        const val FILE_NAME = "chart.png"
    }
}
