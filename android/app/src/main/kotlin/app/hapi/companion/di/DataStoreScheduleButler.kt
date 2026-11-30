package app.hapi.companion.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** 例程管家会话 id 的 DataStore（按 hub 作用域，见 [ScheduleButlerStore]）。 */
internal val Context.scheduleButlerDataStore: DataStore<Preferences> by preferencesDataStore(name = "schedule_butler")

/**
 * 「例程管家」固定窗口（2026-11-24）。
 *
 * 每个 hub 记一个会话 id；换 hub 不串。id 对应一个普通 HAPI 会话，
 * 日程页的对话修改/对话创建都转给它，避免用户每台设备各建一个管家。
 */
class ScheduleButlerStore(
    private val dataStore: DataStore<Preferences>,
    private val hubKey: String,
    scope: CoroutineScope,
) {
    private val key: Preferences.Key<String> = stringPreferencesKey("butler:$hubKey")

    val sessionId: StateFlow<String?> = dataStore.data
        .map { prefs -> prefs[key]?.takeIf { it.isNotBlank() } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    suspend fun set(sessionId: String) {
        dataStore.edit { prefs -> prefs[key] = sessionId }
    }

    suspend fun clear() {
        dataStore.edit { prefs -> prefs.remove(key) }
    }
}
