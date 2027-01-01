# HAPI 伴侣 App：功能全清单与素材需求

日期：2026-12-31（更新到 `0.30.7-local.1068`）
用途：交给反重力（agy）据此准备截图、落地页/商店文案与介绍视频脚本。
范围：Android 伴侣 App（`C:\hapi-pub\android`），以本地构建 `0.30.7-local.1068` 为准。

---

## 0. 先读：给反重力的任务边界

1. 只宣传本文件第 3 节列出的功能。第 4 节列的是上游有、本地这版没有的功能，不能出现在截图、文案、视频里。
2. 每个画面都要能对上一个功能编号（F01…）。找不到编号的画面不要做。
3. 所有数字（额度、token、费用、存储）必须来自真实运行，能复算；演示数据可以换名字，不能换数字口径。
4. 截图与录屏统一用「书斋 · 深色」（设置 → 外观 → 书斋，深色），字号默认，状态栏时间与电量无关紧要，但通知栏不要出现真实通知。
5. 打码清单：Hub 域名/IP、访问 token、电脑用户名与绝对路径、真实会话标题与消息、真实人名。用 Demo 会话替换。
6. 视觉规范看 `C:\hapi-pub\android\DESIGN.md`；颜色语义：蓝=数据/度量，绿=动作/成功，红=危险，禁用琥珀色与紫色。

---

## 1. 版本事实（宣传前必须知道）

| 项目 | 值 |
|---|---|
| 上游仓库 | `github.com/tiann/hapi`（origin） |
| 上游最新 | `dc411fd8` Release 0.37.2，2026-12-04（tag v0.37.2） |
| 本地分支 | `release/0.30.7-local` |
| 本地与上游关系 | 本地分支累计 2056 个提交（2026-12-31 检查）；与 upstream 的领先/落后差异以实际 fetch 后统计为准 |
| 本地 CLI/Hub | `cli/package.json` 0.34.2；线上 hub 为 `hapi-96.exe`（0.34.2 + 本地补丁，2026-12-30 部署回执自动插入） |
| Android 版本名 | `0.30.7-local.1068`（versionCode 1001068） |
| 依赖关系 | 手机 App 只是遥控器；真正干活的 CLI 跑在电脑上，Hub 负责会话、SSE、文件与调度 |

结论：本地是「0.34 基线 + 自有增强」，谈不上全面更新。截图会呈现本地这套界面，与上游 0.37 的视觉改版不同；文案不要引用上游 README 的截图。

---

## 2. 一句话定位

**把电脑上的 AI 编程会话装进口袋：随时看进度、随时批权限、随时接管。**

面向人群：在电脑上跑 Claude Code / Codex 等 CLI 的人，离开键盘后仍要盯长任务、批权限、看产出。

---

## 3. 功能全清单（本地这版真实可演示）

> 证据列给出实现位置，反重力可自行核对；截图以真机为准。

### A. 接入与连接

| ID | 功能 | 用户看到什么 | 证据 |
|---|---|---|---|
| F01 | Hub 配对：扫码 | 扫电脑端二维码，一次配对 | `feature/pairing/QrScanScreen.kt` |
| F02 | 相册里的二维码也能配 | 从相册选图识码 | `feature/pairing/PairingScreen.kt` |
| F03 | 手动配对 | 填 Hub 地址 + token，适合远程 | `feature/pairing/ManualEntryScreen.kt` |
| F04 | 配对深链 | `hapicompanion://bind?...` 点开即配对 | `AndroidManifest.xml` |
| F05 | 多 Hub 管理 | 切换、退出、再配一个 Hub | `home` 菜单、`hubRegistry` |
| F06 | 断线重连与连接横幅 | 顶部提示、自动重连、失败重试 | `feature/shared/ConnectionBanner.kt` |
| F07 | Hub 健康与协议版本 | 设置里看 Hub 可达性、协议版本不匹配时的升级提示 | `SettingsScreen.kt` |
| F08 | Runner 版本偏差提示 | 电脑端 runner 过旧时顶部横幅 | `feature/home/RunnerSkewBanner.kt` |
| F112 | 自动选线路 | 同一 Hub 的 LAN / Tailscale / VPS 线路自动测速切换，失败自动降级；生成/发送、下载/上传、后台时速度切换让路；手动选过暂停，设置里重新打开；设置 › 通用 › 线路状态可自检（当前线路、各线延迟、上次切换、立即检测） | `RouteSelector.kt`、`core/data/route/*`、`TransferRegistry.kt`、`SettingsScreen.kt` |

### B. 会话总览

| ID | 功能 | 用户看到什么 | 证据 |
|---|---|---|---|
| F09 | 会话列表 + 机器健康 | 每台电脑 CPU/内存、在线状态 | `SessionListScreen.kt`、`machine_health_*` |
| F10 | 子会话树 | 父会话下折叠/展开子会话，显示派发关系 | `SessionTreePrefs.kt`、`session_row_spawned_by` |
| F11 | 置顶 / 会话保护 | 长按菜单；保护会话不被清理 | `sessions_action_protect` |
| F12 | 未读与状态徽标 | 需审批、需输入、运行中、未读数 | `sessions_badge_*` |
| F13 | 排序与筛选 | 按机器、Agent、状态（活跃/归档/未读）、日期区间 | `SessionFilterSheet.kt` |
| F14 | 搜索 | 标题/元数据搜索 + 会话内容全文搜索 | `sessions_search_*` |
| F15 | 时间分组 | 今天/昨天/本周/更早，可关 | `sessions_section_*`、`settings_session_time_groups` |
| F16 | 重命名 / 复制引用 | 长按菜单 | `sessions_action_rename`、`action_copy_reference` |
| F17 | 归档与归档区 | 归档会话独立分区，显示总数；已归档行不再出现归档按钮 | 本轮修复 |
| F18 | 删除（含级联） | 删单个/删父子链，运行中会拦 | `SessionOpsDialogs.kt` |
| F19 | 按天龄清理 | 手动触发，只清已归档、无子会话、无任务与例程的旧会话，保护/置顶自动排除 | `sessions_cleanup_*` |
| F20 | 批量操作 | 多选归档/删除，带进度与失败清单 | `sessions_batch_*` |
| F21 | 后台任务进度 | 会话行显示 job 剩余时间与心跳 | `sessions_job_left` |
| F22 | 分享内容到会话 | 系统分享文本/文件 → 选会话或新建会话；发送确认卡在选会话全屏页内展开（附件数 + 可补充文字），返回键先收确认卡；确认后进入会话导入并自动发送 | `ShareTargetPicker.kt`、`ShareTargetPickerUiTest.kt`、`ChatScreen.kt` |

### C. 新建会话

| ID | 功能 | 用户看到什么 | 证据 |
|---|---|---|---|
| F23 | 选机器 | 多台电脑任选 | `NewSessionScreen.kt` |
| F24 | 目录浏览与最近路径 | 远端目录树、隐藏文件开关、选当前目录 | `RemoteDirectoryBrowserSheet.kt` |
| F25 | 会话类型 | 普通 / git worktree | `new_session_type_*` |
| F26 | Agent 选择 | Claude、Codex、Antigravity(agy)、Cursor、Copilot、Gemini、Grok、Kimi、OpenCode、Pi | `AgentFlavorIcon.kt` |
| F27 | 模型与思考强度 | Claude 模型与 effort；Codex 推理强度与 fast 档；agy 模型/思考等级 | `NewSessionForm.kt` |
| F28 | 权限模式 | 托管模式 / 各 CLI 的权限档 / YOLO（全部放行） | `new_session_permission_*` |
| F29 | 目录不存在时创建 | 二次确认后建目录再开会话 | `session_error_directory_missing_confirm` |

### D. 聊天与输入

| ID | 功能 | 用户看到什么 | 证据 |
|---|---|---|---|
| F30 | 流式对话 | 实时增量、工具卡、完成后落定 | `ChatScreen.kt` |
| F31 | 附件 | 相册/拍照/文件，单文件上限 300 MiB，上传进度与重试；PNG/APNG 原字节上传（不转 JPEG、保透明），大照片才按 2048px/JPEG 85 压缩 | `AttachmentPickerSheet.kt`、`AttachmentPolicy.kt` |
| F32 | 语音输入 | 录音后交给 Hub 转写再发送；不可用时按钮隐藏并说明 | `MediaRecorderDictation.kt` |
| F33 | 斜杠命令 | `/compact`、`/model`、`/cost` 等，带中文说明，含项目/用户/插件命令 | `SlashCommands.kt` |
| F34 | 会话提及 | `@` 提另一个会话/子会话 | `SessionMentions.kt` |
| F35 | 排队与插话 | 运行中先排队，或「发送并插入当前回合」立即插话：提交后主动调用 steer RPC 并短暂重试，已插入的消息标「↳ 已插入当前回合」；等待下一次工具调用期间显示「正在插入当前回合，等待下一次工具调用…」进度，不再误报重试；真正未确认的行显示「尚未确认是否送达」与「重新发送」，聊天页打开时自动只读轮询核对；父会话运行且可插入时，子会话回执也自动插入，失败保留排队 | `QueuedMessagesBar.kt`、`ChatViewModel.kt`、`UserTextBlockView.kt`、`core/protocol/window/*`、`hub/src/sync/syncEngine.ts` |
| F36 | 定时发送 | 10 分钟/30 分钟/1 小时/今晚/明天/自定义 | `ScheduleSendSheet.kt` |
| F37 | 草稿保护 | 切换会话草稿不丢，回来自动恢复 | `chat_notice_draft_parked` |
| F38 | 全屏编辑 | 长文进全屏编辑器 | `ExpandedComposerDialog.kt` |
| F39 | 中断与重发 | 停止生成、重试、未送达重发 | `chat_composer_abort`、`not_delivered_retry` |

### E. 会话配置

| ID | 功能 | 用户看到什么 | 证据 |
|---|---|---|---|
| F40 | 模型 / 思考强度 | 会话内即时切换 | `SessionConfigSheet.kt` |
| F41 | 权限模式 | 会话内切换，YOLO 有明确提示 | 同上 |
| F42 | 供应商额度 | 5 小时 / 本周 / 本月三条窗口，蓝条=剩余额度，绿条=距重置，带倒计时；手动刷新 | `feature/shared/QuotaWindowFormat.kt` |
| F43 | 输入框额度摘要 | 会话配置入口行显示当前 5 小时窗口的剩余额度，点开看完整三条 | `chat_config_entry`、`SessionConfigSheet.kt` |

### F. 消息内容与渲染

| ID | 功能 | 用户看到什么 | 证据 |
|---|---|---|---|
| F44 | Markdown | 标题、列表、表格、引用、代码块高亮、复制、行号；裸文件路径与行内代码保持纯文本（蓝色链接会让读屏整块停一站），只有显式 markdown 链接可点开 | `ui/markdown/*` |
| F45 | 公式与 Mermaid | 数学公式、流程图/时序图渲染 | `MathMermaidView.kt` |
| F46 | 图片 | 内联图片、点击放大；连续生成的图片叠成微信式叠放卡：当前这张居中、邻居各露 7dp 直边、左右滑翻页、点开全屏从当前这张起翻；两张以上时正面图右上角显示 `x / N` 页码 | `GeneratedImageBlockView.kt`、`HapiPageFraction.kt`、`Markdown.kt`、`media_*` |
| F47 | 生成媒体 | 生成的图/视频/音频内联预览、播放、下载、分享；音频卡与卡内播放键同一状态，多张卡同一时刻只放一条（起播第二张自动暂停第一张），读屏播报播放/暂停/加载中 | `GeneratedMediaViews.kt` |
| F48 | 富卡片（rich block） | metrics / 图表 / 表格 / 对比 / 时间线 / 排名 / 行动按钮 / 引用 / 二维码 / 产物卡；一次性 choice / confirm 卡发送后锁定，并按聊天历史保持已发送状态（滚出屏幕、切会话、重进都不再可点） | `RichBlockView.kt`、`RichBlock.kt`、`shared/src/richBlock.ts` |
| F49 | 文件下载卡 | 大文件生成 https 链接卡；卡片出现即自动下载到本地副本（默认仅 Wi-Fi），退聊天页/换线路不中断，换线路失败自动重试新线路；整行点按打开，图标保存到系统下载（从本地副本复制）或分享 | `cli` send_file + `/api/shared-files`、`SharedFileStore.kt` |
| F50 | Artifact HTML | 沙箱内预览 HTML 产物，脚本/外链默认关闭 | `HtmlSandbox.kt` |
| F51 | 工具卡 | 工具调用分组、状态（运行/完成/失败）、输入输出折叠、diff 展示 | `ToolCallBlockView.kt`、`DiffView.kt` |
| F52 | Codex 审查卡 | review findings 列表，显示文件与行号区间 | `CodexReviewBlockView.kt` |
| F53 | 推理折叠 | 思考段可展开/收起，按设置默认 | `AgentReplyDetails.kt` |
| F54 | 阅读排版 | Agent 回复直接铺在页面上（无气泡），用户消息仍是气泡；富卡浅底细框、表格透明细框 | `AgentTurnGroupView.kt`、`RichBlockView.kt` |
| F55 | 复制 / 引用 / 分享文本 | 长按选字、复制段落、引用到输入框、系统分享；复制文本剥离 Markdown/HTML 图片、gallery 卡与 hapi-block 原文，保留代码块与行内代码 | `ChatInteractions.kt`、`ResponseFooters.kt`、`RichBlock.kt`、`web/src/lib/rich-block.ts` |
| F56 | 导出完整内容 | 长回复分段加载、导出全文 | `chat_export_full_content` |

### G. 交互与控制

| ID | 功能 | 用户看到什么 | 证据 |
|---|---|---|---|
| F57 | 工具授权 | 允许 / 拒绝 / 本会话允许 / 允许全部编辑；状态回执；聊天里没有审批卡时，状态条打开审批面板直接批 | `PermissionActionViews.kt`、`PendingApprovalsSheet.kt` |
| F58 | 选择题工具 | 单选/多选/其他/补充说明，逐题作答 | `QuestionDetailsView.kt` |
| F59 | 计划卡 | 实施 / 继续 两个动作 | `CodexPlanActions.kt` |
| F60 | 运行状态面板 | 目标、任务、子代理、后台终端、token 用量 | `ChatRunStatusSheet.kt` |
| F61 | 上下文用量 | 输入框右侧小条 + 剩余百分比，点开看缓存/已用/剩余 | `ChatStatusLine.kt` |
| F62 | 会话内搜索 | 关键词、只看我的、按日期；跳到消息 | `ChatSearchSheet.kt` |
| F63 | 历史日历 | 按天浏览历史消息，显示每天条数 | `ChatHistoryCalendar.kt` |
| F64 | 从消息处分叉 | 在任意历史点开新会话，原会话保留 | `ChatViewModel.forkSession` |
| F65 | 消息分页 | 长消息分段读、上一段/下一段、查看全文 | `PagedTextContent.kt` |

### H. 文件

| ID | 功能 | 用户看到什么 | 证据 |
|---|---|---|---|
| F66 | Changes | 已暂存/未暂存 diff，逐文件展开 | `FilesScreen.kt` |
| F67 | Browse | 目录树、隐藏文件、展开/收起 | `FilesViewModel.kt` |
| F68 | Search | ripgrep 全文搜索，命中定位 | 同上 |
| F69 | 文件查看器 | diff / 源码 / 预览三态，行号、引用行高亮 | `FileViewerScreen.kt` |
| F70 | 预览类型 | 图片、PDF、HTML artifact、文本；二进制给说明 | `PdfPreview.kt`、`HtmlSandbox.kt` |
| F71 | 复制路径 / 下载 / 保存 | 查看器内复制完整路径、下载进度、保存到下载目录 | `files_viewer_copy_path`、`files_download` |

### I. 草稿纸（Scratchlist）

| ID | 功能 | 用户看到什么 | 证据 |
|---|---|---|---|
| F72 | 随手记 | 每个会话一块草稿纸，文字 + 图片/附件 | `ScratchlistScreen.kt` |
| F73 | 排序与复制 | 上移/下移、复制内容 | `scratchlist_action_move_*` |
| F74 | 发到输入框 | 一条或全部塞进聊天输入框 | `scratchlist_to_composer` |

### J. 例程与日程

| ID | 功能 | 用户看到什么 | 证据 |
|---|---|---|---|
| F75 | 两种类型 | 提醒 / Agent 例程 | `schedule_type_*` |
| F76 | 四种周期 | 每天、每周几、每月某天、固定间隔 | `ScheduleTimeLogic.kt` |
| F77 | 周历与日视图 | 本周时间轴、下一条、逾期 | `ScheduleScreen.kt` |
| F78 | 模板 | 日报、周报、跟踪、行情四套提示词模板 | `schedule_template_*` |
| F79 | 管家 | 跟管家对话创建/修改例程，自动落库 | `ScheduleButler.kt`、`RoutineChat.kt` |
| F80 | 触发器 | 定时、上游例程完成后、Windows 事件日志、文件变化（防抖/冷却） | `ScheduleEventTriggerLogic.kt`、`ScheduleFileTriggerLogic.kt` |
| F81 | 运行控制 | 立即运行、暂停/恢复、启用/停用、改期 | `schedule_run_*`、`retime*` |
| F82 | 运行历史与产出 | 每次运行的时长、退出码、输出文件与目录 | `detail_history_*`、`output_*` |
| F83 | 失败诊断 | 失败原因分类，一键带着诊断开会话 | `diagnose*`、`fail_*` |
| F84 | 通知策略 | 静默 / 仅失败 / 每次都通知 / 摘要 | `notify_mode_*` |
| F85 | 批量管理 | 多选启用/停用、忽略、恢复、撤销删除 | `schedule_batch_*` |
| F86 | Windows 计划任务镜像 | 电脑端任务在 App 里只读展示、可改期（下发到电脑） | `schedule_source_windows` |
| F87 | 别名与归档 | 给例程起别名、归档区、搜索、筛选 | `alias_*`、`archived_*` |

### K. 通知

| ID | 功能 | 用户看到什么 | 证据 |
|---|---|---|---|
| F88 | 推送通知 | FCM 离线推送；前台走本地通知 | `fcm/*`、`LocalNotifyService.kt` |
| F89 | 通知内操作 | 直接允许/拒绝权限、直接回复消息 | `NotificationActionReceiver.kt` |
| F90 | 通知分类 | 权限、待输入、完成、例程提醒/失败/摘要，可分别开关 | `settings_notify_*` |
| F91 | 锁屏隐私 | 锁屏只显示「有更新」，隐藏权限与回复内容 | `settings_notify_lock_privacy` |
| F92 | 点通知直达 | 打开对应会话 | `Navigation.kt` |

### L. 设置

| ID | 功能 | 用户看到什么 | 证据 |
|---|---|---|---|
| F93 | 外观 | 四套配色（石墨/书斋/天青/曜黑）、浅色/深色/跟随系统、动效开关、气泡样式 | `HapiPalettes.kt`、`ThemePrefs.kt` |
| F94 | 阅读与过程 | 过程折叠、只听正文、回复详情层级、全文入口、文字缩放四档 | `ChatDisplayPrefs.kt` |
| F95 | 显示与输入 | 表格预览、长消息折叠、键盘 Enter 发送、发送/完成提示音 | `SettingsScreen.kt` |
| F96 | 编排设置 | 子会话权限策略（跟随/放行）、调度器模式、运行中子会话入口 | `settings_orchestration_*` |
| F97 | 新会话默认值 | 默认 Agent/模型/思考强度/权限 | `settings_new_session_*` |
| F98 | 本地媒体 | 查看占用、条数、一键清理 | `DownloadedFilesPage.kt` |
| F99 | 语言 | 跟随系统 / 中文 / English / Русский | `values-*` |
| F100 | 关于与诊断 | App 版本、协议版本、Hub 健康、导出诊断包 | `settings_export_diagnostics` |

### M. 用量与存储

| ID | 功能 | 用户看到什么 | 证据 |
|---|---|---|---|
| F101 | 供应商额度 | 按 provider 返回的窗口（5 小时 / 本周 / 本月等），双条 + 倒计时 + 手动刷新 | `UsageScreen.kt`、`QuotaWindowFormat.kt` |
| F102 | 用量统计 | 总 token、非缓存、输入/输出、缓存命中率、请求数、估算花费；按天柱状图；按 Agent / 模型排行 | `UsageBarChart.kt`、`UsageMath.kt` |
| F103 | 存储空间 | hub SQLite 环形图；「这台手机」按缓存/本地索引/诊断日志/下载文件逐项勾选清理 | `StorageScreen.kt`、`LocalStoragePage.kt` |

### N. 多会话与编排

| ID | 功能 | 用户看到什么 | 证据 |
|---|---|---|---|
| F104 | 子会话 | 会话来派生子会话，列表里成树展示，可折叠 | `SessionListScreen.kt` |
| F105 | 父子凭证 | 子会话首条消息显示「父会话」chip，可跳转 | `ParentStamp.kt`、`PeerStamp.kt` |
| F106 | 派发模式 | 设置里开调度器模式与权限策略 | `settings_orchestration_dispatcher` |
| F113 | 回执册 / 消息册 | 连续两条以上子会话终态回执与无附件同级窗口消息合成一本可左右滑动的书页册：左侧书页叠层、右侧大号 `x / N` 页码，点页码开全部清单；单条、等待授权、未知格式与带附件消息保持原卡；插入当前回合的回执仍按册显示 | `OrchestratorNoticeDeck.kt`、`HapiPageFraction.kt`、`ChatTranscript.kt`、`OrchestratorNoticeParser.kt`、`PeerStamp.kt` |

### O. 无障碍与隐私

| ID | 功能 | 用户看到什么 | 证据 |
|---|---|---|---|
| F107 | 读屏 | 动态内容按语义节点播报，快捷操作播报结果 | `ui/components/A11yCacheRepair.kt` |
| F108 | 字号与触控 | 文字缩放四档；按钮视觉 30–36dp、命中区 44dp 以上 | `HapiTypography.kt` |
| F109 | 隐私 | 锁屏隐藏、owner-only 面板（非 owner 403 解释） | `SettingsViewModel.kt` |

### P. 系统集成

| ID | 功能 | 用户看到什么 | 证据 |
|---|---|---|---|
| F110 | 系统分享入口 | 别的 App 分享文本/图片/文件给 HAPI | `AndroidManifest.xml`、`ShareIntake.kt` |
| F111 | 文件保存 | 大文件从本地副本复制到系统下载目录，不再重新下载 | `DownloadsSink.kt`、`SharedFileFetch.saveLocalToDownloads` |

总计 113 项。演示时至少覆盖：F09/F10、F30/F31、F48、F57、F66/F69、F75/F77/F79、F88/F89、F101/F102、F93/F94、F22/F35/F55/F113、F01。

---

## 4. 上游有、本地这版没有（不要出现在素材里）

按 upstream `v0.34.2..0.37.2` 的 Android 提交整理：

| 功能 | 上游提交 |
|---|---|
| Passkey 登录、跨端 passkey 共享与 Hub 自动发现 | 0.36.0–0.36.4 |
| 日语界面 | 0.36.5 |
| 会话级输入翻译开关与翻译气泡 | 0.36.6–0.36.7 |
| 首页项目文件夹折叠 | 0.36.7 |
| 每设备推送偏好与 hubId 路由（本地只有 App 内的通知分类开关） | 0.37.1 |
| 分享一问一答为一个回合图片（本地只有文本分享） | 0.37.x |
| 新会话按每个 flavor 的模型变体选择（本地只有 Claude/Codex/agy 的模型与思考强度） | 0.37.x |
| 技能自动补全 `$` | 0.37.x |
| 文件页增强：目录排序、加入输入框、列表直接下载 | 0.37.x |
| Cursor 模型变体选择与内联模型错误恢复 | 0.37.x |
| 会话历史 fork + rewind | 0.37.x（本地只有 fork） |
| owner 的 Hub 设置开关（网页 Settings→General 对齐） | 0.37.x |
| 0.35 整套视觉改版：聊天输入框、工具卡、工具检查器、Markdown 节奏、中性表面 | 0.35.x |

另外本地与上游界面已经分叉：本地保留旧版聊天/工具卡外观，截图只能代表本地版。

---

## 5. 本地独有、可以作为差异点讲的功能

- 供应商额度：会话配置与用量页双条展示，蓝条=剩余额度、绿条=距重置、带倒计时，可手动刷新。
- 富卡片体系（metrics/图表/表格/时间线/对比/产物卡）在手机端完整渲染。
- 自动选线路：同一 Hub 的局域网 / Tailscale / VPS 三条线路按实测延迟自动挑最快，失败自动降级，读屏播报切换结果。
- 阅读排版：Agent 正文直接铺在页面上，富卡浅底细框，长报告可以当文档读。
- 例程中心：管家对话建例程、Windows 事件日志/文件变化触发器、失败诊断一键开会话。
- 通知内直接审批与回复。
- 多 Agent 覆盖：Claude、Codex、agy、Cursor、Copilot、Gemini、Grok、Kimi、OpenCode、Pi。
- 文件页：Changes / Browse / Search + diff 查看 + 图片/PDF/HTML 预览。
- 归档语义修正：已归档会话不再出现归档按钮；运行中归档失败给出可执行提示。
- 删除会话时可选清理电脑端本地 transcript。
- 大文件分享下载卡（自建 Hub 的 https 链接，断点续传）。

---

## 6. 图片素材清单

### 6.1 手机截图（交付 12 张，每张 1080×1920，PNG）

| # | 画面 | 必须出现的功能 ID | 数据准备 |
|---|---|---|---|
| S01 | 会话主页 | F09 F10 F11 F12 F15 | 两台机器、一个父会话带两个子会话、一个需审批徽标、一个置顶 |
| S02 | 聊天主界面（正常完成一轮） | F30 F44 F48 F61 | 一轮含代码块 + 一个 metrics 富卡 + 上下文条 |
| S03 | 工具授权卡 | F57 | 一个待批准的工具调用，允许/拒绝并排 |
| S04 | 选择题工具 | F58 | 两题单选，含「其他」 |
| S05 | 生成媒体 / 图片 | F46 F47 | 一张生成图 + 一段视频卡 |
| S06 | 文件 Changes diff | F66 F69 | 一个真实 git 改动，两个文件 |
| S07 | 文件预览（PDF 或 HTML artifact） | F70 | 一个 HTML 产物 |
| S08 | 例程中心周视图 | F75 F77 F80 | 三条例程：每天、每周、文件触发，其中一条失败并带诊断入口 |
| S09 | 系统通知 + 通知内操作 | F88 F89 F91 | 权限通知带「允许/拒绝」，回复通知带输入框 |
| S10 | 用量统计 | F101 F102 | 真实额度与 7 天数据（域名、路径打码） |
| S11 | 存储空间 | F103 | 真实 sqlite 数据 |
| S12 | 设置 / 外观 | F93 F94 F99 | 四套配色缩略、文字缩放、语言行 |

可选补充（文章用）：新会话表单（F23–F28）、配对扫码（F01）、草稿纸（F72）、启动器分享目标（F110）。

### 6.2 横版配图（文章/落地页，1600×900 或 1200×675）

| # | 内容 | 说明 |
|---|---|---|
| D01 | 链路图 | 手机 ↔ Hub ↔ 电脑上的 CLI/文件；标出推送、SSE、文件下载三条线 |
| D02 | 权限闭环图 | CLI 请求 → 通知 → 手机批准 → 会话继续 |
| D03 | 例程时间轴 | 定时/事件/文件三种触发汇到同一次运行 |
| D04 | 能力矩阵 | 10 个 Agent × 手机端能力（会话、审批、文件、例程） |

配图用 HTML/SVG 渲染，字体与 App 一致，蓝绿红语义同第 0 节；禁止用截图拼贴冒充界面。

### 6.3 商店/落地页规格

- 图标 512×512 PNG（现有启动图标，不重画）。
- Feature graphic 1024×500。
- 手机截图 8 张起，16:9 竖版；首图必须一眼看懂「手机遥控电脑上的 AI 会话」。
- 隐私政策链接与权限说明按渠道要求单列；截图里不得出现真实 token、域名、用户名。

---

## 7. 文案清单

### 7.1 一句话

把电脑上的 AI 编程会话装进口袋，随时看、随时批、随时接管。

### 7.2 50 字短描述

HAPI 伴侣是自托管 AI 编程助手的手机端：会话、审批、文件、例程、通知一站接管，电脑上的 Claude Code / Codex 不再离手就断。

### 7.3 200 字长描述

电脑上跑着 Claude Code、Codex 或其它 CLI，人一离开键盘，长任务就失去控制。HAPI 伴侣把 Hub 上的会话搬到手机：实时看输出和工具调用，权限请求直接在通知里批准或拒绝，文件改动当场看 diff，生成的图片、视频、报告就地预览。例程中心按天、按周、按事件定时跑任务，失败带诊断一键开会话。支持多台电脑、多个 Agent、多套外观，深色书斋配色适合长时间阅读。所有数据留在你自己的电脑与 Hub，不经过第三方云。

### 7.4 截图标题（每张 ≤12 字）

| # | 标题 |
|---|---|
| S01 | 所有会话，一屏掌握 |
| S02 | 输出、代码、卡片都在 |
| S03 | 权限，在通知里批 |
| S04 | 选择题也能直接答 |
| S05 | 生成的图和视频直接看 |
| S06 | 改了哪些文件，一眼看清 |
| S07 | 产物就地预览 |
| S08 | 例程按你的节奏跑 |
| S09 | 离开电脑也不掉线 |
| S10 | 额度还剩多少，心里有数 |
| S11 | 数据占了多少，随时能清 |
| S12 | 四种配色，读多久都不累 |

### 7.5 文章结构（公众号/博客，2000–3000 字）

1. 痛点：长任务跑在电脑上，人一走就瞎。
2. 它是什么：一台远程遥控器，管会话、批权限、看文件、跑例程。
3. 六个场景（每个配一张截图）：盯长任务、批权限、看 diff、读报告、收例程结果、出门在外。
4. 自托管与隐私：数据在自家电脑，Hub 自己部署。
5. 上手三步：电脑装 Hub → 手机扫码配对 → 开会话。
6. 边界与限制：需要电脑在线；部分能力依赖 CLI 与 Hub 版本；Android 版当前为本地构建。
7. 结尾：适合谁，不适合谁。

### 7.6 禁用表述

- 不说「云端 AI」「内置大模型」：模型跑在用户电脑上。
- 不说「离线可用」：Hub 必须可达。
- 不说「支持全部 Agent」「无限并发」：按第 3 节列出的能力讲。
- 不引用上游 README 的截图与数字。
- 不写「永久免费」「最强」这类无法验证的话。
- 文案里不出现内网地址、token、真实人名。

---

## 8. 介绍视频（60 秒竖屏，1080×1920）

### 8.1 结构

| 时间 | 画面 | 屏幕文字 | 动作 |
|---|---|---|---|
| 0–4s | 电脑屏幕上 CLI 正在跑长任务，人离开 | 人走了，任务还在跑 | 实拍或录屏 |
| 4–8s | 手机通知弹出「权限请求」 | 它卡在等你批准 | 通知横幅 |
| 8–14s | 点通知进会话，批准权限 | 通知里直接批 | 录屏 F57 |
| 14–22s | 会话输出滚动，代码块、工具卡、富卡 | 输出、工具、卡片都看得懂 | 录屏 F30 F44 F48 |
| 22–30s | 文件 Changes diff，点进文件看行 | 改了哪一行，当场看 | 录屏 F66 F69 |
| 30–38s | 例程中心周视图，运行历史与产出 | 定时、事件、文件变化都能触发 | 录屏 F75 F77 F82 |
| 38–46s | 用量页额度双条 + 倒计时 | 额度与重置时间一目了然 | 录屏 F101 |
| 46–54s | 设置外观切换四套配色 | 长时间读也不累 | 录屏 F93 F94 |
| 54–60s | 品牌收尾：图标 + 一句话定位 | 把电脑上的 AI 会话装进口袋 | 静态 |

### 8.2 制作要求

- 录屏用真机 `screenrecord`（本机 screencap 不可用），逐帧抽图核对；不用模拟器截图冒充真机。
- 手机端文字 ≥48px；每屏只讲一件事；转场 200ms 以内，不要花哨动效。
- 配乐轻，旁白可选；如配旁白，按 `~/.claude/voice/语气档案.md` 的语气写口播稿，但产品文案保持克制。
- 所有数字与截图同源，视频里出现的额度/token 必须与截图能对上。

---

## 9. 验收标准

1. 每张图、每段视频镜头都能指回第 3 节的功能 ID；出现第 4 节功能即打回。
2. 数字可复算：额度、token、费用、存储从真实运行截图，允许替换会话名。
3. 打码检查：域名、IP、token、电脑用户名、绝对路径、真实人名、真实消息内容。
4. 颜色只用蓝/绿/红 + 灰阶；无琥珀、无紫色；对比度达 WCAG AA。
5. 文案不出现第 7.6 节禁用表述；标题不夸大。
6. 截图与视频同一套演示数据、同一套外观（书斋·深色）。

---

## 10. 待确认

- 投放渠道：应用商店 / 落地页 / 公众号文章，决定截图比例与文案长度。
- 是否展示真实额度数据（会暴露账号用量）还是用演示额度。
- 视频是否需要旁白与中英双语字幕。
- 是否等上游 0.35–0.37 的视觉与功能合并后再统一出图。
