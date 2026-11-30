package app.hapi.protocol.wire

import kotlinx.serialization.Serializable

/**
 * 服务端已读状态（2026-11-06，随 hub 0.34 上线）。
 *
 * 以前「已读」只存在本机，手机和网页各记各的：网页读过的会话，手机上还是
 * 未读。现在以服务端版本为准：
 * - `readRevision`：已经读到哪个内容版本；
 * - `manualUnread`：手动标回未读；
 * - `version`：服务端 CAS 版本，写的时候要带预期值。
 */
@Serializable
data class SessionReadState(
    val readRevision: Long = 0,
    val manualUnread: Boolean = false,
    val version: Long = 0,
) {
    companion object {
        /** 取版本更新的一方，已读进度取两者最大值。 */
        fun merge(current: SessionReadState?, incoming: SessionReadState?): SessionReadState? {
            if (incoming == null) return current
            if (current == null) return incoming
            val newest = if (incoming.version > current.version) incoming else current
            return newest.copy(readRevision = maxOf(current.readRevision, incoming.readRevision))
        }
    }
}

@Serializable
data class SessionReadStateRequest(
    /** `"read"` 或 `"unread"`。 */
    val type: String,
    val readRevision: Long? = null,
    val expectedVersion: Long,
)

@Serializable
data class SessionReadStateResponse(
    val readState: SessionReadState,
    val contentRevision: Long = 0,
)
