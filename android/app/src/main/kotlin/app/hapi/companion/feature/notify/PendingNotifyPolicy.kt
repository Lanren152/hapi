package app.hapi.companion.feature.notify

import app.hapi.protocol.wire.SessionSummary

/**
 * 新旧两份 summary 相比，返回**这一批新出现**的待处理请求键；没有新请求返回 null。
 *
 * 优先按请求 id 比：summary 最多带 5 条，同会话连续两次审批都能分辨出来。
 * 旧实现只看 `pendingRequestsCount` 从 0 变正，批掉第一条后紧接着来的第二条
 * 审批（计数 1→2）会被静默吞掉——2026-12-08 审计发现的现网缺陷。
 *
 * 超过 5 条被截断时退回计数比较，键带上当前总数，保证同一批只提醒一次。
 */
internal fun newPendingRequestKey(old: SessionSummary, new: SessionSummary): String? {
    if (new.pendingRequestsCount <= 0) return null
    val seen = old.pendingRequests.mapTo(HashSet()) { it.id }
    new.pendingRequests.firstOrNull { it.id !in seen }?.let { return it.id }
    return if (new.pendingRequestsCount > old.pendingRequestsCount) {
        "count:${new.pendingRequestsCount}"
    } else {
        null
    }
}
