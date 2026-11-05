package app.hapi.companion.feature.settings

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import app.hapi.companion.feature.files.DownloadedMediaStore
import app.hapi.companion.ui.theme.HapiTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 设置 → 文件与下载 → 点「本地副本」那一行进浏览页。
 *
 * **这条是从一次闪退里长出来的**（2026-10-18 曹大人：点「查看已下载的文件」App 直接崩）：
 * 浏览页是 `LazyColumn`，当时被塞在设置页那个 `verticalScroll` 的 Column 里，
 * 无限高约束一量就抛 `IllegalStateException`。所以这里真的去点、真的去渲染那一页，
 * 而不是只测页面本身——把浏览页挪回滚动容器里，这条立刻红。
 */
class SettingsDownloadsNavigationTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()

    private fun prefs(file: File): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(produceFile = { file })

    @Test fun tappingTheUsageRowOpensTheDownloadedFilesPage() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val store = DownloadedMediaStore(tmp.newFolder())
        runBlocking { store.ensureCached("img-1", "chart.png", fetch = { ByteArray(16) }) }

        val viewModel = SettingsViewModel(
            themePrefs = ThemePrefs(prefs(File(tmp.root, "theme.preferences_pb"))),
            chatDisplayPrefs = ChatDisplayPrefs(prefs(File(tmp.root, "chat.preferences_pb"))),
            languagePrefs = LanguagePrefs(prefs(File(tmp.root, "lang.preferences_pb"))),
            notificationPrefs = NotificationPrefs(prefs(File(tmp.root, "notify.preferences_pb"))),
            hubUrl = "http://127.0.0.1:1",
            currentJwt = { null },
            fetchHealth = { error("not used") },
            scope = scope,
        )

        compose.setContent {
            HapiTheme {
                SettingsScreen(
                    viewModel = viewModel,
                    onOpenUsage = {},
                    onOpenStorage = {},
                    onBack = {},
                    mediaStore = store,
                    onClearMedia = { 0 },
                )
            }
        }
        compose.waitForIdle()

        // 一级 → 文件与下载
        compose.onNodeWithTag("settings-page-files").performClick()
        compose.waitForIdle()

        // 点「本地副本」那一行 → 进浏览页（合并之后不再有单独的一条）
        compose.onNodeWithTag("settings-local-media").performClick()
        compose.waitForIdle()

        // 页面真的渲染出来了：文件名在，而且没有抛异常。
        compose.onNodeWithText("chart.png").assertExists()
    }
}
