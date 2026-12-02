package app.hapi.companion.feature.chat.composer

import app.hapi.protocol.wire.SlashCommand

/**
 * Pure logic behind the composer's `/` autocomplete (B-M3ce): trigger
 * detection, source merging, and filtering. The UI dropdown lives in
 * `ChatComposer`; `ChatViewModel` drives these over the session's
 * `metadata.slashCommands` + the `GET /slash-commands` RPC result.
 *
 * The skills `$` trigger is deferred (needs the `GET /skills` source and the
 * web's `$`-mention insert semantics) — `/` only for now.
 */
object SlashCommands {
    /**
     * 内置命令的中文说明。命令名保留英文便于输入，说明跟随界面语言；
     * 自定义命令没有映射时回退到命令自带的 description。
     */
    private val ZH_DESCRIPTIONS = mapOf(
        "clear" to "清空当前对话上下文",
        "compact" to "压缩对话，保留摘要",
        "cost" to "查看本次会话用量",
        "model" to "切换模型",
        "help" to "查看可用命令",
        "tools" to "查看可用工具",
        "mcp" to "查看 MCP 服务状态",
        "permissions" to "查看和修改权限",
        "status" to "查看当前状态",
        "doctor" to "诊断运行环境",
        "init" to "初始化项目说明文件",
        "memory" to "编辑记忆",
        "agents" to "管理子代理",
        "review" to "代码审查",
        "loop" to "定时重复执行",
        "export" to "导出对话",
        "login" to "登录账号",
        "logout" to "退出登录",
        "config" to "打开配置",
        "vim" to "切换 Vim 编辑模式",
        "terminal-setup" to "配置终端快捷键",
        "resume" to "恢复之前的会话",
        "bug" to "报告问题",
        "release-notes" to "查看版本说明",
        "privacy-settings" to "隐私设置",
    )

    /** 下拉里显示的一行说明；中文界面优先中文映射。 */
    fun localizedDescription(command: SlashCommand, chineseUi: Boolean): String? {
        if (chineseUi) {
            ZH_DESCRIPTIONS[command.name.lowercase()]?.let { return it }
        }
        command.description?.takeIf { it.isNotBlank() }?.let { return it }
        if (!chineseUi) return null
        return when (command.source) {
            "project" -> "项目命令"
            "user" -> "用户命令"
            "plugin" -> "插件命令"
            "session" -> "会话命令"
            else -> null
        }
    }

    /**
     * The active slash query: non-null while the composer text is a single
     * `/`-led token at the start of input (`/`, `/co`, `/foo:bar`) — any
     * whitespace closes the menu. Returns the text after `/` (may be empty).
     */
    fun queryOf(text: String): String? {
        if (!text.startsWith("/")) return null
        val token = text.substring(1)
        if (token.any { it.isWhitespace() }) return null
        return token
    }

    /**
     * Merge the session's bare `metadata.slashCommands` names with the
     * RPC-discovered list (which carries descriptions/sources), deduped
     * case-insensitively. Later entries win and take the later position (web
     * `mergeSlashCommands` semantics), so RPC data overrides bare names.
     */
    fun merge(metadataNames: List<String>?, fetched: List<SlashCommand>?): List<SlashCommand> {
        val combined = ArrayList<SlashCommand>()
        metadataNames?.forEach { raw ->
            val name = raw.trim().removePrefix("/")
            if (name.isNotEmpty()) combined += SlashCommand(name = name, source = "session")
        }
        fetched?.let(combined::addAll)
        val byName = LinkedHashMap<String, SlashCommand>()
        for (command in combined) {
            val key = command.name.lowercase()
            byName.remove(key)
            byName[key] = command
        }
        return byName.values.toList()
    }

    /**
     * Case-insensitive filter, ranked exact → prefix → contains, stable
     * within a rank. (The web adds a levenshtein tail; B-M3ce keeps the
     * simple list.) An empty [query] returns everything.
     */
    fun filter(commands: List<SlashCommand>, query: String): List<SlashCommand> {
        if (query.isEmpty()) return commands
        val term = query.lowercase()
        return commands
            .mapNotNull { command ->
                val name = command.name.lowercase()
                val rank = when {
                    name == term -> 0
                    name.startsWith(term) -> 1
                    name.contains(term) -> 2
                    else -> return@mapNotNull null
                }
                command to rank
            }
            .sortedBy { it.second }
            .map { it.first }
    }
}
