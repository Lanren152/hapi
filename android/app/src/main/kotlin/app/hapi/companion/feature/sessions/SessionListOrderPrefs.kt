package app.hapi.companion.feature.sessions

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import app.hapi.protocol.wire.SessionListOrder
import app.hapi.protocol.wire.SessionListSort
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * 会话列表的排序方式（2026-11-22，上游 35898c09）。
 *
 * 只有「排序方式 + 活跃优先」持久化到 `hapi_prefs`；Show / 仅未读 / 机器 /
 * 日期这些过滤条件都是临时视图状态，离开列表页就复位。默认值以缺省键表达
 * （和 web 的 localStorage 一样），以后改默认值能落到从未手动选过的用户。
 */
interface SessionListOrderStore {
    val order: Flow<SessionListOrder>
    suspend fun setSort(sort: SessionListSort)
    suspend fun setActiveFirst(enabled: Boolean)
}

/** 不持久化：测试、预览，以及需要固定顺序的入口（分享选择器用 Base）。 */
class InMemorySessionListOrderStore(initial: SessionListOrder = SessionListOrder.Default) : SessionListOrderStore {
    private val state = MutableStateFlow(initial)
    override val order: Flow<SessionListOrder> = state
    override suspend fun setSort(sort: SessionListSort) = state.update { it.copy(sort = sort) }
    override suspend fun setActiveFirst(enabled: Boolean) = state.update { it.copy(activeFirst = enabled) }
}

/**
 * 进程级 `hapi_prefs` DataStore；读失败退回默认顺序。
 *
 * 键按 hub 隔离（2026-11-22 复查）：本地可以同时配多个 hub，上游安卓当时是
 * 单 hub + 应用级存储；复用到本机必须跟 [SessionTreePrefs] 一样带 hubKey，
 * 否则家里/公司的列表排序会互相串。
 */
class SessionListOrderPrefs(
    private val dataStore: DataStore<Preferences>,
    /** 列表页所属 hub；和 `SessionTreePrefs` 用同一个 key 口径。 */
    hubKey: String,
) : SessionListOrderStore {

    private val sortKey = stringPreferencesKey("$SORT_KEY_PREFIX$hubKey")
    private val activeFirstKey = booleanPreferencesKey("$ACTIVE_FIRST_KEY_PREFIX$hubKey")

    override val order: Flow<SessionListOrder> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs ->
            SessionListOrder(
                sort = SessionListSort.fromStorageKey(prefs[sortKey]),
                activeFirst = prefs[activeFirstKey] ?: SessionListOrder.Default.activeFirst,
            )
        }
        .distinctUntilChanged()

    override suspend fun setSort(sort: SessionListSort) {
        dataStore.edit {
            if (sort == SessionListOrder.Default.sort) it.remove(sortKey) else it[sortKey] = sort.storageKey
        }
    }

    override suspend fun setActiveFirst(enabled: Boolean) {
        dataStore.edit {
            if (enabled == SessionListOrder.Default.activeFirst) it.remove(activeFirstKey) else it[activeFirstKey] = enabled
        }
    }

    companion object {
        const val SORT_KEY_PREFIX: String = "session_list_sort_"
        const val ACTIVE_FIRST_KEY_PREFIX: String = "session_list_active_first_"
    }
}
