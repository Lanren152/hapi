package app.hapi.protocol.wire

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * CLI 「一轮回复结束」事件（hub `notificationHub` 的 READY 信号）。
 *
 * 消息内容有两种包法（`hub/src/notifications/eventParsing.ts` 同口径）：
 *  - 直接：`{"type":"event","data":{"type":"ready"}}`
 *  - 角色包裹：`{"role":"agent","content":{"type":"event","data":{"type":"ready"}}}`
 *
 * 为什么不用 `active`：hub 的 `active` 表示 CLI 进程还在（常驻 agent 回复完
 * 仍为 true），只有进程退出才是 false。真正的一轮结束标记是这条 ready 事件。
 */
fun isAgentReadyEvent(content: JsonElement): Boolean {
    val obj = content as? JsonObject ?: return false
    val envelope = if (obj.string("type") == "event") {
        obj
    } else {
        (obj["content"] as? JsonObject)?.takeIf { it.string("type") == "event" }
    } ?: return false
    val data = envelope["data"] as? JsonObject ?: return false
    return data.string("type") == "ready"
}

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull
