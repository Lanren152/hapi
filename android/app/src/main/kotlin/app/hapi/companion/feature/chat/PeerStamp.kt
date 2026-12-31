package app.hapi.companion.feature.chat

import app.hapi.protocol.chat.UserTextBlock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 跨会话消息的发送方标签（2026-12-01）。
 *
 * Hub 把 `ping_peer` 的发送方写在 `content.meta.peer`。UUID 是身份，
 * 名字只是发送时的快照；会话改名后客户端可以按 UUID 换成当前标题。
 * 旧消息没有这个字段，照旧按普通用户气泡渲染。
 */
internal data class PeerStamp(
    val sessionId: String,
    val name: String? = null,
    val machineId: String? = null,
    val workspace: String? = null,
) {
    val displayName: String
        get() = name?.trim()?.takeIf { it.isNotEmpty() } ?: sessionId.take(8)

    /** 卡片副标题：机器和项目目录，能看出是哪个窗口。 */
    val contextLabel: String?
        get() {
            val folder = workspace
                ?.trim()
                ?.trimEnd('/', '\\')
                ?.substringAfterLast('/')
                ?.substringAfterLast('\\')
                ?.takeIf { it.isNotEmpty() }
            val machine = machineId?.trim()?.takeIf { it.isNotEmpty() }
            return listOfNotNull(machine, folder).joinToString(" · ").takeIf { it.isNotEmpty() }
        }
}

internal fun parsePeerStamp(meta: JsonElement?): PeerStamp? {
    val metaObject = meta as? JsonObject ?: return null
    val peer = metaObject["peer"] as? JsonObject ?: return null
    val sessionId = peer.string("sessionId")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return PeerStamp(
        sessionId = sessionId,
        name = peer.string("name"),
        machineId = peer.string("machineId"),
        workspace = peer.string("workspace"),
    )
}

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

/**
 * 无附件的同级窗口消息可以收进消息册，和前后子会话回执连成同一本。
 * 带附件的消息保持整宽卡片，附件不藏进翻页。
 */
internal fun UserTextBlock.isDeckablePeerMessage(): Boolean =
    attachments.isNullOrEmpty() && parsePeerStamp(meta) != null
