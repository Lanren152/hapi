package app.hapi.companion.feature.sessions

/**
 * 会话在一行上**唯一**的状态（2026-11-03）。
 *
 * 之前右侧状态列只有「需要授权」「未读」两档，外加一枚跟时间并排的转圈，
 * 三者可以同时出现：正在回复的会话照样亮着「未读」，用户分不清它是在跑、
 * 还是跑完了没看。这里收敛成互斥的四档，按**用户下一步能做什么**排序，
 * 一次只显示一个。
 *
 * | 状态 | 条件 | 用户该做什么 |
 * |---|---|---|
 * | [NeedsAction] | 有审批或提问等着 | 点进去处理 |
 * | [Working] | 引擎正在回复 | 等，或进去看 |
 * | [Unread] | 有新内容没看 | 点进去看 |
 * | [Idle] | 看过了，没有待办 | 不用管 |
 *
 * **「离线」不在这一列**。它是另一条轴：说的是连不上，不是内容状态。
 * 由整行淡化 + 副标题末尾的「离线」表达，和上面四档可以同时成立。
 *
 * 判断顺序就是优先级：有审批时哪怕还在跑，也先说要你处理；跑着的时候
 * 不报未读，等它停下来再变成未读（`updatedAt` 会继续往前走，`lastSeen`
 * 没跟上就是未读）。
 */
internal enum class SessionStatus {
    NeedsAction,
    Working,
    Unread,
    Idle,
}

internal fun SessionRowUi.status(): SessionStatus = when {
    summary.pendingRequestsCount > 0 -> SessionStatus.NeedsAction
    summary.active && summary.thinking -> SessionStatus.Working
    unread -> SessionStatus.Unread
    else -> SessionStatus.Idle
}
