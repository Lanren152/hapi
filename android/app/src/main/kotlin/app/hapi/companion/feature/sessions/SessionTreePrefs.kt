package app.hapi.companion.feature.sessions

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 会话树的展开/收起记忆（2026-11-11）。
 *
 * 之前这两份状态用 `rememberSaveable` 存在界面里，冷启动就丢——用户手动收起
 * 一个正在跑的组，第二天进 App 它又自己展开了。这里按 hub 存进 DataStore：
 *
 * - `collapsed`：用户明确收起的组；
 * - `expanded`：用户明确展开的组（压过「有动静自动展开」的默认规则）。
 *
 * 两份互相排斥：写入一份时把 id 从另一份删掉。
 */
class SessionTreePrefs(private val dataStore: DataStore<Preferences>) {

    fun collapsed(hubKey: String): Flow<Set<String>> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { it[collapsedKey(hubKey)].orEmpty() }
        .distinctUntilChanged()

    fun expanded(hubKey: String): Flow<Set<String>> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { it[expandedKey(hubKey)].orEmpty() }
        .distinctUntilChanged()

    suspend fun setCollapsed(hubKey: String, sessionId: String, collapsed: Boolean) {
        val collapsedKey = collapsedKey(hubKey)
        val expandedKey = expandedKey(hubKey)
        dataStore.edit { prefs ->
            val collapsedIds = prefs[collapsedKey].orEmpty()
            val expandedIds = prefs[expandedKey].orEmpty()
            if (collapsed) {
                prefs[collapsedKey] = collapsedIds + sessionId
                prefs[expandedKey] = expandedIds - sessionId
            } else {
                prefs[collapsedKey] = collapsedIds - sessionId
                prefs[expandedKey] = expandedIds + sessionId
            }
        }
    }

    private fun collapsedKey(hubKey: String) = stringSetPreferencesKey("session_tree_collapsed_$hubKey")

    private fun expandedKey(hubKey: String) = stringSetPreferencesKey("session_tree_expanded_$hubKey")
}
