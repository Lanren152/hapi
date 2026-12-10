package app.hapi.companion.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import app.hapi.data.route.HubRouteStorage
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first

/**
 * [HubRouteStorage] backed by the app's Preferences DataStore (same file as
 * the hub roster), one opaque JSON snapshot under a single key. A corrupt
 * snapshot degrades to "no groups, auto on" — the prober rebuilds membership
 * from token checks.
 */
class DataStoreHubRouteStorage(
    private val dataStore: DataStore<Preferences>,
) : HubRouteStorage {

    override suspend fun read(): String? =
        dataStore.data
            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
            .first()[KEY]

    override suspend fun write(value: String) {
        dataStore.edit { preferences -> preferences[KEY] = value }
    }

    companion object {
        val KEY: Preferences.Key<String> = stringPreferencesKey("hub_route_groups")
    }
}
