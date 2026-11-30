package app.hapi.companion.feature.settings

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.platform.app.InstrumentationRegistry
import app.hapi.companion.R
import app.hapi.companion.feature.files.DownloadedMediaStore
import app.hapi.companion.ui.theme.HapiTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 通知设置页（2026-11-03，2026-11-25 分类定稿）：一级入口能进去，六个
 * 分类开关和两条锁屏隐私都在。
 *
 * 这条顺带钉住「入口真的接上了」——`SettingsPage` 枚举、一级入口行和页面
 * 分支是三处独立代码，少一处这一页就打不开。
 */
class SettingsNotificationsPageTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun label(id: Int) = context.getString(id)

    @Test
    fun opensAndShowsEveryToggle() {
        val prefs = PreferenceDataStoreFactory.create { File(tmp.root, "notify.preferences_pb") }
        val themePrefs = ThemePrefs(prefs)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        val viewModel = SettingsViewModel(
            themePrefs = themePrefs,
            chatDisplayPrefs = ChatDisplayPrefs(prefs),
            languagePrefs = LanguagePrefs(prefs),
            notificationPrefs = NotificationPrefs(prefs),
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
                    mediaStore = DownloadedMediaStore(tmp.newFolder()),
                    onClearMedia = { 0 },
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("settings-page-notifications").performClick()
        compose.waitForIdle()

        listOf(
            R.string.settings_notify_permission,
            R.string.settings_notify_input,
            R.string.settings_notify_ready,
            R.string.settings_notify_schedule,
            R.string.settings_notify_schedule_failures,
            R.string.settings_notify_schedule_digest,
            R.string.settings_notify_lock_privacy,
            R.string.settings_notify_reply_preview,
        ).forEach { id ->
            compose.onNodeWithText(label(id)).assertExists()
        }
    }
}
