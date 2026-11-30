package app.hapi.companion.feature.sessions

/**
 * 会话在一行上**唯一**的状态（2026-11-03）。
 *
 * 之前右侧状态列只有「需要授权」「未读」两档，外加一枚跟时间并排的转圈，
 * 三者可以同时出现：正在回复的会话照样亮着「未读」，用户分不清它是在跑、
 * 还是跑完了没看。这里收敛成互斥的状态档，按**用户下一步能做什么**排序，
 * 一次只显示一个。
 *
 * | 状态 | 条件 | 用户该做什么 |
 * |---|---|---|
 * | [NeedsAction] | 有审批或提问等着 | 点进去处理 |
 * | [Working] | 引擎正在回复，或 hub 检测到还有未闭合的工具调用 | 等，或进去看 |
 * | [WaitingBackground] | 引擎没在回复，但后台任务还在跑 | 等 |
 * | [Unread] | 有新内容没看 | 点进去看 |
 * | [Stopped] | 会话已停止 / 已归档（未连接） | 需要时重开 |
 * | [Idle] | 连着，看过了，没有待办 | 不用管 |
 *
 * **「离线」仍是另一条轴**，由整行淡化 + 副标题末尾的「离线」表达；
 * [Stopped] 的电源标只是把同一条信息在右侧状态列补一个可扫视的图标
 * （2026-11-22 吸收上游 35898c09 的 power mark，按本地状态列收口）。
 *
 * 判断顺序就是优先级：有审批时哪怕还在跑，也先说要你处理；跑着的时候
 * 不报未读，等它停下来再变成未读（`updatedAt` 会继续往前走，`lastSeen`
 * 没跟上就是未读）。
 */
internal enum class SessionStatus {
    NeedsAction,
    Working,

    /**
     * 引擎没在回复，但还有后台任务在跑（2026-11-05 吸收上游 #2100）。
     * `active=true`、`thinking=false`、`backgroundTaskCount>0` 就是这一档：
     * 它不是空闲，也不是有新内容没看。
     */
    WaitingBackground,
    Unread,

    /**
     * 已停止 / 已归档（2026-11-22，上游 35898c09 的 presence stopped）。
     * 连接断了或生命周期结束；右侧状态列给一枚电源标。
     */
    Stopped,
    Idle,
}

internal fun SessionRowUi.status(): SessionStatus = when {
    summary.pendingRequestsCount > 0 -> SessionStatus.NeedsAction
    summary.active && summary.thinking -> SessionStatus.Working
    // 自主回合：thinking 已落回 false，但 hub 的扫描还看到未闭合的工具调用
    // （work-scoped liveness, 上游 a9e4d445）。优先级在后台任务之前。
    summary.derivedToolWork -> SessionStatus.Working
    summary.active && summary.backgroundTaskCount > 0 -> SessionStatus.WaitingBackground
    unread -> SessionStatus.Unread
    !summary.active -> SessionStatus.Stopped
    else -> SessionStatus.Idle
}
