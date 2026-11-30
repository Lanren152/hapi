package app.hapi.companion.feature.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/** 会话路径开关（217）：默认关，DataStore 真读写与冷启动保留。 */
class ChatDisplayPrefsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun newScope(): CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @Test
    fun `session path is hidden by default`() = runTest {
        val scope = newScope()
        try {
            val prefs = ChatDisplayPrefs(
                PreferenceDataStoreFactory.create(scope = scope) {
                    File(tmp.root, "chat-display-default.preferences_pb")
                },
            )
            assertFalse(prefs.settings.first().showSessionPath)
        } finally {
            scope.coroutineContext[Job]?.cancelAndJoin()
        }
    }

    @Test
    fun `session path toggle round-trips and survives cold start`() = runTest {
        val file = File(tmp.root, "chat-display-path.preferences_pb")
        val firstScope = newScope()
        try {
            val prefs = ChatDisplayPrefs(PreferenceDataStoreFactory.create(scope = firstScope) { file })
            prefs.setShowSessionPath(true)
            assertTrue(prefs.settings.first().showSessionPath)
        } finally {
            firstScope.coroutineContext[Job]?.cancelAndJoin()
        }

        val secondScope = newScope()
        try {
            val prefs = ChatDisplayPrefs(PreferenceDataStoreFactory.create(scope = secondScope) { file })
            assertTrue(prefs.settings.first().showSessionPath)
        } finally {
            secondScope.coroutineContext[Job]?.cancelAndJoin()
        }
    }
}
