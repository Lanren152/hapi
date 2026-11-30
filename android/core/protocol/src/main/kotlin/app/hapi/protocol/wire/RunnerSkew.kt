package app.hapi.protocol.wire

/**
 * Runner 能力代差检测（2026-11-06，吸收上游 #2205 的内核）。
 *
 * hub 依赖一组机器级 RPC 能力。老 runner 不声明这些能力时，新建会话、切换
 * 等操作会静默失败——用户只看到「点了没反应」。这里按能力清单判断，缺就
 * 在列表上方给一条提示，把「软件坏了」变成「电脑那端该升级了」。
 */
object RunnerSkew {

    /** `RPC_METHODS.AgentAvailability`。 */
    const val CAPABILITY_AGENT_AVAILABILITY = "agent-availability"

    /** `RPC_METHODS.CursorChatStoreStatus`。 */
    const val CAPABILITY_CURSOR_CHAT_STORE_STATUS = "cursor-chat-store-status"

    /** 每个在线 runner 都必须声明的能力；顺序稳定，便于提示文案复现。 */
    val REQUIRED_MACHINE_CAPABILITIES: List<String> =
        listOf(CAPABILITY_AGENT_AVAILABILITY, CAPABILITY_CURSOR_CHAT_STORE_STATUS)

    /** 缺失的必需能力；null/空列表（老 runner 从未上报）视为全部缺失。 */
    fun missingRequiredCapabilities(advertised: List<String>?): List<String> {
        val set = advertised?.toSet() ?: emptySet()
        return REQUIRED_MACHINE_CAPABILITIES.filter { it !in set }
    }

    fun isMachineCapabilitySkewed(advertised: List<String>?): Boolean =
        missingRequiredCapabilities(advertised).isNotEmpty()
}
