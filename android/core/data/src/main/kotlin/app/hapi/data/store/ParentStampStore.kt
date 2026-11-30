package app.hapi.data.store

import android.content.Context

/**
 * Parent 头的本机缓存（2026-11-06）。
 *
 * 上游 `spawn_peer` 只把父会话写进子会话的首条消息，不写
 * `metadata.parentSessionId`；列表接口又不返回消息正文，所以列表无法直接
 * 推断父子关系。打开过一次子会话后，把「子 → 父」记在本机，列表就能按树
 * 排。只读推断：永不写回服务端，服务端字段存在时以服务端为准。
 */
class ParentStampStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("hapi_parent_stamps", Context.MODE_PRIVATE)

    private fun key(hubKey: String, childId: String) = "$hubKey|$childId"

    fun remember(hubKey: String, childId: String, parentId: String) {
        if (hubKey.isBlank() || childId.isBlank() || parentId.isBlank()) return
        prefs.edit().putString(key(hubKey, childId), parentId).apply()
    }

    fun parentsFor(hubKey: String): Map<String, String> {
        if (hubKey.isBlank()) return emptyMap()
        val prefix = "$hubKey|"
        return prefs.all.entries.mapNotNull { (k, v) ->
            if (k.startsWith(prefix) && v is String && v.isNotBlank()) {
                k.removePrefix(prefix) to v
            } else {
                null
            }
        }.toMap()
    }
}
