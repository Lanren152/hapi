package app.hapi.companion.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.hapi.companion.feature.schedule.ScheduleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** 日程页筛选偏好（范围三档）按 hub 持久化。 */
internal val Context.scheduleListPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "schedule_list_prefs")

class ScheduleListPrefs(
    private val dataStore: DataStore<Preferences>,
    private val hubKey: String,
    scope: CoroutineScope,
) {
    private val key: Preferences.Key<String> = stringPreferencesKey("scope:$hubKey")
    private val backgroundKey: Preferences.Key<Boolean> =
        booleanPreferencesKey("show_background_services:$hubKey")

    val scope: StateFlow<ScheduleScope> = dataStore.data
        .map { prefs ->
            when (prefs[key]) {
                ScheduleScope.PAUSED.name -> ScheduleScope.PAUSED
                else -> ScheduleScope.ACTIVE
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, ScheduleScope.ACTIVE)

    /** 显示后台服务（206）：默认关，按 hub 持久化。 */
    val showBackgroundServices: StateFlow<Boolean> = dataStore.data
        .map { prefs -> prefs[backgroundKey] ?: false }
        .stateIn(scope, SharingStarted.Eagerly, false)

    suspend fun setScope(value: ScheduleScope) {
        dataStore.edit { prefs -> prefs[key] = value.name }
    }

    suspend fun setShowBackgroundServices(value: Boolean) {
        dataStore.edit { prefs -> prefs[backgroundKey] = value }
    }
}
