@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package app.hapi.companion.feature.files

import app.hapi.companion.feature.settings.ChatDisplaySettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class MediaPrefetchWorkPolicyTest {
    @Test fun doesNotCancelWorkBeforeTheFirstPersistedSetting() = runTest {
        val settings = MutableSharedFlow<ChatDisplaySettings>()
        val actions = mutableListOf<String>()
        val collector = launch {
            syncAutoDownloadWork(
                settings = settings,
                schedule = { actions += "schedule" },
                cancel = { actions += "cancel" },
            )
        }
        runCurrent()

        assertTrue(actions.isEmpty(), "冷启动占位状态不能取消已有预取任务")
        settings.emit(ChatDisplaySettings(autoDownloadFiles = true))
        runCurrent()
        assertEquals(listOf("schedule"), actions)

        settings.emit(ChatDisplaySettings(autoDownloadFiles = false))
        runCurrent()
        assertEquals(listOf("schedule", "cancel"), actions)
        collector.cancel()
    }
}
