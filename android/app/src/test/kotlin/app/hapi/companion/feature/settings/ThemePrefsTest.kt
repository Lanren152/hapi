package app.hapi.companion.feature.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import app.hapi.companion.ui.theme.HapiPalette
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/**
 * Theme/language pref round-trips against a real temp-file Preferences
 * DataStore (pure JVM), including the cold-start reload path and unknown-value
 * degradation.
 */
class ThemePrefsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun newScope(): CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private fun storeFile(name: String): File = File(tmp.root, "$name.preferences_pb")

    @Test
    fun `theme settings round-trip and survive a cold start`() = runTest {
        val file = storeFile("theme")

        val firstScope = newScope()
        try {
            val prefs = ThemePrefs(PreferenceDataStoreFactory.create(scope = firstScope) { file })
            assertEquals(ThemeSettings(ThemeMode.SYSTEM), prefs.settings.first())

            prefs.setMode(ThemeMode.DARK)
            assertEquals(ThemeSettings(ThemeMode.DARK), prefs.settings.first())
        } finally {
            firstScope.coroutineContext[Job]?.cancelAndJoin()
        }

        // "Second process": a fresh DataStore over the same file.
        val secondScope = newScope()
        try {
            val prefs = ThemePrefs(PreferenceDataStoreFactory.create(scope = secondScope) { file })
            assertEquals(ThemeSettings(ThemeMode.DARK), prefs.settings.first())
        } finally {
            secondScope.coroutineContext[Job]?.cancelAndJoin()
        }
    }

    @Test
    fun `every theme mode round-trips through its storage key`() = runTest {
        val scope = newScope()
        try {
            for (mode in ThemeMode.entries) {
                // JVM 的 android.os.Build.SDK_INT=0，DataStore 走 File.renameTo；
                // Windows 不能覆盖已存在目标，每个 storage key 用独立文件。
                val modePrefs = ThemePrefs(
                    PreferenceDataStoreFactory.create(scope = scope) {
                        storeFile("mode-${mode.storageKey}")
                    },
                )
                modePrefs.setMode(mode)
                assertEquals(mode, modePrefs.settings.first().mode)
            }
        } finally {
            scope.coroutineContext[Job]?.cancelAndJoin()
        }
    }


    @Test
    fun `every palette round-trips through its storage key`() = runTest {
        val scope = newScope()
        try {
            for (palette in HapiPalette.entries) {
                val palettePrefs = ThemePrefs(
                    PreferenceDataStoreFactory.create(scope = scope) {
                        storeFile("palette-${palette.storageKey}")
                    },
                )
                palettePrefs.setPalette(palette)
                assertEquals(palette, palettePrefs.settings.first().palette)
            }
        } finally {
            scope.coroutineContext[Job]?.cancelAndJoin()
        }
    }

    @Test
    fun `legacy aurora palette migrates to graphite on cold start`() = runTest {
        val file = storeFile("aurora-legacy")
        val firstScope = newScope()
        try {
            // 模拟旧版本写下的 aurora 存储值；升级后必须落回石墨，不能报错。
            val dataStore = PreferenceDataStoreFactory.create(scope = firstScope) { file }
            dataStore.edit { it[ThemePrefs.PALETTE_KEY] = "aurora" }
        } finally {
            firstScope.coroutineContext[Job]?.cancelAndJoin()
        }

        val secondScope = newScope()
        try {
            val prefs = ThemePrefs(PreferenceDataStoreFactory.create(scope = secondScope) { file })
            assertEquals(HapiPalette.GRAPHITE, prefs.settings.first().palette)
        } finally {
            secondScope.coroutineContext[Job]?.cancelAndJoin()
        }
    }


    @Test
    fun `obsidian light and dark modes resolve from preferences`() = runTest {
        val scope = newScope()
        try {
            listOf(ThemeMode.LIGHT, ThemeMode.DARK).forEach { mode ->
                val dataStore = PreferenceDataStoreFactory.create(scope = scope) {
                    storeFile("obsidian-${mode.storageKey}")
                }
                dataStore.edit {
                    it[ThemePrefs.PALETTE_KEY] = HapiPalette.OBSIDIAN.storageKey
                    it[ThemePrefs.MODE_KEY] = mode.storageKey
                }
                assertEquals(
                    ThemeSettings(mode = mode, palette = HapiPalette.OBSIDIAN),
                    ThemePrefs(dataStore).settings.first(),
                )
            }
        } finally {
            scope.coroutineContext[Job]?.cancelAndJoin()
        }
    }


    @Test
    fun `unknown stored values degrade to defaults`() = runTest {
        val scope = newScope()
        try {
            val dataStore = PreferenceDataStoreFactory.create(scope = scope) { storeFile("junk") }
            dataStore.edit {
                it[ThemePrefs.MODE_KEY] = "amoled-ultra"
                it[LanguagePrefs.LANGUAGE_KEY] = "klingon"
            }
            assertEquals(ThemeMode.SYSTEM, ThemePrefs(dataStore).settings.first().mode)
            // Unknown language keys degrade to follow-system (B-M5a default).
            assertEquals(AppLanguage.SYSTEM, LanguagePrefs(dataStore).language.first())
        } finally {
            scope.coroutineContext[Job]?.cancelAndJoin()
        }
    }

    @Test
    fun `language choice round-trips and coexists with theme keys`() = runTest {
        val scope = newScope()
        try {
            val dataStore = PreferenceDataStoreFactory.create(scope = scope) { storeFile("lang") }
            val language = LanguagePrefs(dataStore)
            val theme = ThemePrefs(dataStore)

            // Nothing stored yet: follow-system is the B-M5a default.
            assertEquals(AppLanguage.SYSTEM, language.language.first())
            // 一次原子写入两个 key，避开 Windows JVM 下 File.renameTo 不能覆盖
            // 已有文件的问题；两个 Flow 仍从同一份真实 DataStore 文件读取。
            dataStore.edit {
                it[LanguagePrefs.LANGUAGE_KEY] = AppLanguage.SIMPLIFIED_CHINESE.storageKey
                it[ThemePrefs.MODE_KEY] = ThemeMode.DARK.storageKey
            }

            assertEquals(AppLanguage.SIMPLIFIED_CHINESE, language.language.first())
            assertEquals(ThemeMode.DARK, theme.settings.first().mode)
        } finally {
            scope.coroutineContext[Job]?.cancelAndJoin()
        }
    }
}
