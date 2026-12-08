# HAPI 手机端效率独立审计报告（openui v0.2 上线后）

> 2026-12-08 的只读审计快照，用于回溯当时的判断；结论不随代码更新。当前行为以 `android/DESIGN.md`、`README.md` 和代码为准。

- **日期**：2026-12-08
- **范围**：`android/`、`hub/`、`shared/`、`android/DESIGN.md`（基于 HEAD `87dd06ea` 及 `d5d595b5`、`a6b138b5`）
- **定位**：只读代码审计，独立判断，供开发会话复审与拍砖
- **交付口径**：区分 `[事实]`（代码与行号证据）、`[推断]`（基于调用链与交互步数推导）、`[建议]`，关键判断均附 `证伪条件`

---

## 总判断

- **[推断｜高置信]** 单靠界面精修或继续往 OpenUI 堆组件，手机端操作效率天花板在 **10%–20%**。当前主要耗时来自架构断点：操作者一天在手机上高频做「并发管 3–10 个会话、建新窗、切窗口、批审批」，客户端却按「单会话表单 + 进出二级页 + 离开即销毁详情」组织交互。
- **[建议]** 打通 **4 处结构断点** 并修掉顺手挖出的 **4 个现网缺陷**，多会话操盘（新建、切换、审批、监控）的操作步数和等待时间可稳定压缩 **5×–20×**；再叠加上「全局 SSE 喂窗预取 + 批量审批队列」，并发子窗口场景能接近量级跃迁。
- **证伪条件**：若实际使用中有 90% 以上时间都在「单会话长对话、极少建新窗且全程开 yolo 无审批」，P0 中「审批收件箱」与「跨会话速切」收益会明显缩水，第一优先级会转向「先写后建」与「语音/附件零阻塞发送」。

---

## 一、手机端现状：8 个高频动作的真实摩擦与代码证据

| 动作 | 现行步数 | 硬等待 / 盲区 | 核心结构瓶颈 |
|---|---|---|---|
| 开窗口发首条 | 5–9 步 | 3–4 次串行 RTT + 300ms 过渡 | 表单前置、无首条输入框、Hub 显式拒绝 `spawn` 带 `message`、每次重测 availability 与两次 `pathsExist` |
| 翻会话切换 | 3–5 步/次 | 300ms 骨架锁 + 冷拉 detail/tail | Chat 内无跨会话速切器；离开即 `releaseDetail` 退订 SSE；全局 SSE 丢弃 `message-received` |
| 找会话 / 筛选 | 3–6 步 | 搜索 350ms 防抖且离页清空 | 现役排序器丢掉 `pendingRequestsCount` 优先；无「待审批」筛选；高频筛选埋在 `⋮ -> 筛选` 4 步深 |
| 等回复监控 | 盲等 / 退回首页 | 前台零跨会话提醒；预拉 20 条即弃 | `LocalNotifyService` 在 `appGraph.foreground=true` 时直接 `return`；点状态栏不滚到审批卡 |
| 切模型 / 强度 / 模式 | 4–6 步 | 开抽屉才拉模型列表、无跨会话缓存 | 输入栏入口写死「模型与权限」看不到当前值；抽屉默认 3 项全折叠；选完模型不自动收抽屉 |
| 传文件 / 发图 | 4–6 步 | 上传中硬禁发送；分享超 15s 卡死 | 非活跃会话上传前不自动唤醒直接失败；离页丢草稿；引用工作区文件需 `⋮ -> 会话文件 -> 长按` 5+ 步 |
| 收通知与处置 | 通知盲审 -> 进页 | 60s 内连续审批静默吞通知 | `NotifyDedup` 按 `type:sessionId` 去重漏掉同会话第二条审批；摘要缺参数预览；本地预览漏清 `openui` 源码 |
| 审审批（含子窗口） | 4–6 步 × N | 看完整输入后要返回再点允许 | 无全局审批箱 / 批量接口；`ToolReader` 非 `process` 工具不画底部审批栏；子会话授权通知无按钮无直达 |

### 逐项代码证据

1. **开窗口发首条（5–9 步 + 3–4 次串行 RTT）**
   - `[事实]` 首页点 `+` FAB（`android/app/src/main/kotlin/app/hapi/companion/feature/sessions/SessionListScreen.kt:958-989`）或桌面长按快捷方式 `hapicompanion://new`（`android/app/src/main/res/xml/shortcuts.xml:6-17`、`android/app/src/main/kotlin/app/hapi/companion/MainActivity.kt:261`），均先推入独立全屏表单页 `NewSessionScreen`。
   - `[事实]` 每次进入重新测 `gateway.agentAvailability(machineId)`（`android/app/src/main/kotlin/app/hapi/companion/feature/newsession/NewSessionViewModel.kt:668-703`），结果返回前 `canCreate` 硬阻塞（`NewSessionViewModel.kt:152`）；点「创建」时还要先串行跑 `gateway.pathsExist`（`NewSessionViewModel.kt:482`），通过后才发 `gateway.spawn`（`NewSessionViewModel.kt:504`）。
   - `[事实]` 新建表单无首条消息输入框；Hub `POST /api/machines/:id/spawn` 显式禁止传 `message`/`prompt`/`text`，直接返回 `400 spawn_remit_not_supported`（`hub/src/web/routes/machines.ts:24-36, 132-138`）。建完再切进空白聊天页，等转场落稳（`android/app/src/main/kotlin/app/hapi/companion/Navigation.kt:674-684`），再点输入栏写/说第一句。

2. **翻会话切换（每次 3–5 步 + 冷重载）**
   - `[事实]` 聊天页顶栏只有返回、历史检索和 `⋮`（仅子会话带跳父会话入口），没有跨会话速切或下一条未读/待审批直达（`android/app/src/main/kotlin/app/hapi/companion/feature/chat/ChatScreen.kt:658-708, 965-974`）。
   - `[事实]` 离开聊天即执行 `sessionStore.releaseDetail(sessionId)`（`android/app/src/main/kotlin/app/hapi/companion/feature/chat/ChatViewModel.kt:1090`）并退订会话 SSE；本地窗口磁盘快照 LRU 上限只有 10 个会话（`android/core/data/src/main/kotlin/app/hapi/data/store/WindowSnapshots.kt:87`）。每次重新点进都要走 `syncTail()` 与冷加载 detail（`ChatViewModel.kt:1025`）。
   - `[事实｜架构浪费]` Hub 的全局 `all=true` SSE 流已经向手机端下发了所有会话的 `message-received`（`hub/src/sse/sseManager.ts:344-346`），但 `StoreSyncTargets` 在全局通道上刻意忽略消息正文、只做队列标记（`android/core/data/src/main/kotlin/app/hapi/data/store/StoreSyncTargets.kt:26-28, 84-90`）。网络流量已经耗掉，缓存却没有积攒下来。

3. **找会话 / 筛选（3–6 步，含现网缺陷 #1）**
   - `[事实｜现网缺陷 #1：排序回归]` 旧的 `SessionSummaryComparator` 会把有待审请求的活跃会话排在最前（`android/core/protocol/src/main/kotlin/app/hapi/protocol/wire/SessionSorting.kt:34-36`），但现役列表调用 `sortSessionSummaries` → `sessionSummaryComparator(order)`（`SessionListViewModel.kt:1146`、`SessionSorting.kt:106-114`），把 `pendingRequestsCount` 整段漏掉了，只剩「置顶 > 活跃 > 时间」。卡在授权里的会话会沉在较晚活跃会话下面。
   - `[事实]` 筛选面板里没有「待审批」筛选项；高频的「仅未读 / 仅活跃」需要点 `⋮`（`HomeScreen.kt:271-298`）→「筛选」→ 切开关/下拉（`SessionFilterSheet.kt:151-265`）→「完成」，固定 4 步。内容搜索最少 2 字 + 350ms 防抖，且离开列表即清空（`SessionListViewModel.kt:461-466, 584-595`）。

4. **等回复监控（前台盲区 + 后台重复拉网）**
   - `[事实]` `LocalNotifyService` 只要 `appGraph.foreground == true` 就直接 `return`（`android/app/src/main/kotlin/app/hapi/companion/feature/notify/LocalNotifyService.kt:238`）。用户在 A 会话停留时，B 会话或子会话完成、等待授权，App 内没有任何轻量浮条提示。
   - `[事实]` 后台收到 `ready` 事件时，`fetchLatestReplyPreview` 已走 HTTP 拉回最新 20 条消息（`LocalNotifyService.kt:600-613`），压出 140 字摘要后把这 20 条整页丢掉，既未写入 `MessageWindowStores` 也不落快照；用户点通知回 App 还要重新拉取。
   - `[事实]` 聊天页状态条只有 `canOpenRunStatus` 时可点击（`android/app/src/main/kotlin/app/hapi/companion/feature/chat/ChatStatusLine.kt:152-164`），显示「等待授权」时点击不会滚到对应审批卡。

5. **切模型 / 思考强度 / 权限模式（4–6 步，盲点入口）**
   - `[事实]` 输入栏上的配置按钮固定写「模型与权限」（`ChatScreen.kt:501`），不显示当前模型、强度和权限档位，且会话非活跃时直接消失。
   - `[事实]` `SessionConfigSheet` 每次打开默认 `openSection = SECTION_NONE`，三栏手风琴全折叠（`SessionConfigSheet.kt:113, 141`），而且打开面板才现拉 `loadModelOptions()`（`SessionConfigSheet.kt:91`、`ChatViewModel.kt:2621`）。单切模型需 4 步，Cursor 变体或同时切强度需 5–6 步。

6. **传文件 / 发图（4–6 步 + 非活跃会话陷阱）**
   - `[事实]` 附件上传过程中点发送会被 `attachments.hasUnsettled()` 拦截拒绝（`ChatViewModel.kt:1639-1641`），用户必须干等到上传完再补点一次发送。
   - `[事实]` `ComposerAttachments` 在非活跃会话选附件前不会自动唤醒会话，直接上传报错（`ComposerAttachments.kt:65-95`）；退出聊天页未发出的草稿附件会直接清空。
   - `[事实]` 从系统分享进 App 需过目标选择器 + 确认弹窗，进页后再等最多 15 秒上传自动发送，超时即弹出提示中止（`MainActivity.kt:270-283`、`ChatScreen.kt:219-271`）。把工作区现有文件引用到输入框需 `⋮ -> 会话文件 -> 切目录 -> 长按 -> 添加到对话框`，5 步以上（`FilesScreen.kt:288-318`）。

7. **收通知与处置（含现网缺陷 #2a / #2b / #2c）**
   - `[事实｜现网缺陷 #2a：60 秒内连续审批静默丢失]` 本地权限通知只在 `old.pendingRequestsCount == 0 && summary.pendingRequestsCount > 0` 时触发（`LocalNotifyService.kt:245`），且 `NotifyDedup` 的去重键是 `"${type.wire}:$sessionId"` 而未包含 `requestId`，窗口 60 秒（`LocalNotifyService.kt:634-648`）。同一会话批掉工具 1 后，60 秒内紧接着弹出的工具 2 审批会被静默吞掉。
   - `[事实｜现网缺陷 #2b：通知栏盲批]` `SessionSummary.pendingRequests` 协议投影丢掉了 `request.arguments`（`shared/src/sessionSummary.ts:42-50, 170-177`），本地通知只能显示「请求批准：Bash」，看不到命令原文，用户不敢在通知栏直接点允许。
   - `[事实｜现网缺陷 #2c：OpenUI 源码直出通知栏]` `87dd06ea` 在 Hub 端用 `shared/src/preview.ts` 压平了预览，但漏改了 Android 本地的 `stripMarkdown()`（`LocalNotifyService.kt:616-627`）。该方法只去掉了三反引号首行，导致 `openui` / `hapi-block` 原始源码仍会进入 140 字通知预览。

8. **审审批与子窗口回执（4–6 步 × N，含现网缺陷 #3）**
   - `[事实]` Hub 只暴露单条审批端点 `POST /api/sessions/:id/permissions/:requestId/approve|deny`（`hub/src/web/routes/permissions.ts:33-113`），没有跨会话/同会话批量接口。
   - `[事实｜现网缺陷 #3：看完整输入后无法当场审批]` 点进 `ToolReader` 查看工具完整参数后，底部审批操作栏包在 `if (process && !inspected.stale && permission?.status == "pending")` 条件里（`android/app/src/main/kotlin/app/hapi/companion/feature/chat/ChatHost.kt:431-434`）。所有普通工具（`Bash`、`Edit`、`Write` 等，`process == false`）看完详情只能点返回退回消息流才能点允许。
   - `[事实]` 子会话等待授权时，Hub 往母窗口发送 `[子会话等待授权]` 纯文本消息（`hub/src/sync/orchestration.ts:93-101`）；客户端的 `OrchestratorFullNote`（`UserTextBlockView.kt:507-514, 595-646`）没有内联「允许 / 拒绝」按钮，也没有「跳转到该子会话」按钮，只给了「调度设置」。并发跑 5 个子窗口时，清审批会演变成 25–35 步重复进出页面。

---

## 二、100 倍的支点在哪，哪几处上限只有 10%

| 改造项 | 级别 | 效率变化 | 决定性机制 |
|---|---|---|---|
| 全局待办收件箱 + 批量/内联审批 + 修 60s 吞通知 | 结构性跳跃 (P0) | `N × 5 步 -> 1–2 步` + 消死锁 | 把逐个进聊天审批改造成按待处理队列集中清零，并把参数摘要带进 `SessionSummary` |
| 先写后建 / 一键快开（Compose-First） | 结构性跳跃 (P0) | `6–9 步 + 3 RTT -> 2 步` | 缓存机器 availability，复用目录省二次 `pathsExist`，输入完首条再一次性建窗并发送 |
| 全局 SSE 喂窗 + 详情热缓存 + 聊天内速切 | 结构性跳跃 (P0) | `3–5 步 + 500ms -> 1 步 + 0ms` | 复用 Hub 已推送的全局 `message-received` 与本地通知预拉的 20 条消息，消灭冷加载与退首页 |
| 默认动作前置（模型直显 / ToolReader 审批 / 子会话直批 / 队列发送） | 高杠杆改造 (P1) | 单动作 `4–6 步 -> 1–2 步` | 把高频决策放到视线落点，消除「看全量->返回->点按钮」和「传完再补点发送」的空转 |
| 首页需求态聚合栏（待处理 / 运行中 / 未读 / 全部） | 中高杠杆 (P1) | 4 步深筛选 -> 1 步直达 | 恢复 `pendingRequestsCount` 排序优先，把高频视图放到列表顶栏 |
| 动效曲线、玻璃模糊、间距微调、表单视觉美化 | `<=10%` 天花板 | 体感更顺，步数与 RTT 不变 | 页面跳转、串行等待、跨会话盲区一条都没少 |
| 给 OpenUI 加图表种类但交互仍全走 `@ToAssistant` | `<=10%` 天花板 | 纯读更丰富，操盘零提速 | 点一次按钮等一轮 LLM 往返，耗时秒级，无法承载确定性高频操作 |

### 5 个真支点落地要点

1. **P0-1 统一待办收件箱与安全批量审批**
   - 协议层给 `SessionSummary.pendingRequests` 增加受限长度的参数摘要（复用 Hub 现有压缩逻辑）；修 `SessionSorting.kt` 恢复待审会话优先；修 `LocalNotifyService.kt` 按 `requestId` 去重并压平 `openui`。
   - Hub 补 `POST /api/permissions/batch`；首页顶栏下方挂可折叠「待你拍板（N）」队列，列表卡片直接显示命令摘要与风险分桶；聊天页顶栏或浮层增加跨会话待审角标，在 A 窗也能 1 步处理 B 窗或子窗口请求。

2. **P0-2 先写后建（Compose-First）**
   - `MachineStore` 按机器缓存 `agentAvailability` 和可用模型目录并后台刷新，不再把进入页面卡死在等待探测上；最近用过的目录直接跳提交前的 `pathsExist`。
   - 点 `+` 先弹轻量输入面板（顶部 1 条精简摘要显示可点改的 `机器 · 目录 · Agent · 模型`，底下直接是输入框与按住说话），用户输入首句后点发送，客户端/Hub 一次性完成建窗并投递首条消息。完整 `NewSessionScreen` 保留给「更多选项」与长按 `+`。

3. **P0-3 零等待切换（全局 SSE 喂窗 + 热缓存 + 聊天内速切）**
   - 打通 `StoreSyncTargets`：把全局 SSE 已收到的 `message-received` 增量推进 `MessageWindowStores` 尾部；`LocalNotifyService.fetchLatestReplyPreview` 拉回的 20 条消息直接注入缓存；`SessionStore` 保留最近 5–8 个活跃/待审会话的 `SessionDetail` 内存 LRU（不再离开聊天即销毁），磁盘快照 LRU 从 10 扩到 30。
   - 聊天页顶栏增加轻量速切器，只列当前「待审批 / 刚完成 / 运行中」窗口，省去「退回首页 → 滚动找行 → 再点进」的往返。

4. **P1-4 默认动作前置（消灭四处无谓折返）**
   - 输入栏入口直接显示当前 `Model · Effort · Mode`；`SessionConfigSheet` 记忆或默认展开常用区，增加高频预设。
   - 删掉 `ChatHost.kt:431` 多余的 `process &&`，让所有工具的完整输入页底部都能直接 Allow / Deny。
   - `OrchestratorFullNote` 对 `WAITING_APPROVAL` 增加「Allow / Deny」与「跳到子会话」。
   - `ChatViewModel.sendMessage()` 在附件上传中改为「入队待发」，最后一个附件 `Ready` 后自动发出；非活跃会话添加附件时自动先唤醒再传。

5. **P1-5 首页需求态一眼分桶**
   - 在列表顶栏下方增加 4 个轻量 scope 胶囊：`待处理 / 运行中 / 未读 / 全部`，替代藏在 `⋮ → 筛选` 4 步深里的切换。

- **证伪条件**：若真实操作数据（可用一星期录屏或埋点统计核对）表明你的手机端耗时 80% 落在「阅读长段分析输出」或「语音识别错字手改」，则支点 1–3 的相对权重应下调，投入应前移至「结论前置压缩卡」和「语音草稿就地纠错」。

---

## 三、与 OpenUI v0.2 的结合点：改卡片 vs 留原生

### 先看清现有 OpenUI v0.2 通道的边界与 3 个待修瑕疵

1. **`[事实]` 动作边界**：OpenUI v0.2 目前只支持 `@ToAssistant`（触发整轮模型文本回复）、`@OpenUrl` 和本地 `@Set/@Reset`（`shared/src/openui.ts:63-67`、`OpenUiView.kt:120-134`）。它既无确定性 RPC 动作协议，也无表单输入与双向锁定态。
2. **`[事实｜现网缺陷 #4a]` 内部深链未接通**：`OpenUiView.kt:123` 直接把 `@OpenUrl` 交给了系统的 `uriHandler.openUri`，未接入 `LocalSessionLinkOpener`，同时 `AndroidManifest.xml:95-111` 只声明了 `hapicompanion://bind` 与 `hapicompanion://new`，未声明 `hapi://`。若想让卡片按钮跳转到会话或文件，必须先补齐端内路由分派。
3. **`[事实｜现网缺陷 #4b/4c]` 两处规范违例**：`OpenUiView.kt:462, 537` 使用了原生 `DropdownMenu` 而未使用同窗 `HapiDropdownMenu`（`android/DESIGN.md:552` 记录原生 Popup 会卡 300–500ms）；`OpenUiView.kt:790, 797` 的 `ProgressRing` 硬编码 `Color(0x33FFFFFF)` 与 `Color(0xFF6FCF8E)`，浅色主题下背景弧近乎隐形且违反 `DESIGN.md` 第 5 节禁止硬编码十六进制色。

### 五类现有页面改造判定

| 目标页面 | 判定 | 改造方式 | 收益评估 |
|---|---|---|---|
| **用量（Usage + Storage）** | **强烈建议改卡片** | 保留顶部时间窗切换与实时额度刷新原生壳，指标、趋势、排行、占比体直接由端/Hub 确定性产出 OpenUI 程序；同步接 `/usage` 指令在聊天内直接出卡 | **高**：`UsageScreen.kt`（421 行）与 `StorageScreen.kt`（373 行）大量自绘图表可统一收口，4 步深菜单入口降到 1 步，且直接获得切版式与导图能力 |
| **子窗口回执（OrchestratorNote）** | **高优先混合改造** | `COMPLETE` 类完结汇报改结构化 OpenUI 卡片（结论、耗时、改动数、跳转链），保留纯文本给 LLM 上下文；`WAITING_APPROVAL` 保留受信任的原生操作条直挂「允许 / 拒绝 / 跳子会话」 | **高**：淘汰 `OrchestratorNoticeParser.kt` 脆弱正则，单次子窗口交接少 3–4 步 |
| **例程（ScheduleScreen）** | **只改结果与简报** | `RoutineResult`（`shared/src/routineResult.ts:33-45`）、每日早报、运行失败诊断改确定性 OpenUI 卡片，可直投聊天与导出 PNG；日历页、多选批量、左滑收纳、700+ 行表单全留原生 | **中高**：信息可读性与外发分享明显提效；避免把复杂交互表单硬塞进声明式语言导致体验倒退 |
| **文件（Files + FileViewer）** | **保留原生，仅增摘要卡** | 目录懒加载、ripgrep 搜索、代码高亮、逐行 diff、下载分享全部保留原生；只增加「Git 变更汇总卡」在聊天里用 OpenUI 呈报改动概览与跳转链 | **低–中**：OpenUI 缺乏虚拟化长列表与文件流下载能力，只适合做聚合视图 |
| **权限请求（Permission + ToolCall）** | **禁止交由 OpenUI 渲染** | 继续走原生确定性状态机；效率靠第 1/2 节的「摘要预览、ToolReader 补按钮、首页审批箱、批量端点」解决 | **负（若强改）**：OpenUI 缺安全域隔离与多选输入表单（`PermissionActionViews.kt:291-304`），且存在提示词注入风险 |

- **证伪条件**：若后续演进出 OpenUI v0.3，补齐「白名单登记的客户端确定性 `@Invoke` 协议」与受控表单原子组件，则例程的「立即运行 / 启用」和子会话跳转动作也可收归卡片；即便到了 v0.3，涉及权限放行的卡片仍须在安全域上和模型文本输出隔离。

---

## 四、风险与代价：会踩到哪些现有习惯或无障碍红线

1. **TalkBack 读屏焦点裂开（高风险）**
   - `[事实]` `SessionListScreen` 投入大量工程实现了「文字区 `clearAndSetSemantics` 一句话播完 + 折叠箭头独立节点」（`SessionListScreen.kt:2429, 2560-2585`、`android/DESIGN.md:656, 772, 809-810`）。
   - **约束**：绝不能直接在每条 `SessionRow` 上堆「允许 / 拒绝 / 切换」图标按钮，否则读屏焦点会暴增回每行 4–5 步，重演 11 月 10 日的读屏回归。快捷审批应独立收拢到列表顶部单独的收件箱区，或在行内只走语义 `customActions`。

2. **提示词注入仿冒系统审批（高危安全风险）**
   - `[事实]` `android/DESIGN.md:822`（§11.5）规定待处理卡边框使用专属 `hapiSemantic.attention` 表达「系统等你拍板」。
   - **约束**：绝不能让模型在对话正文里生成的 OpenUI 卡片使用同款警示边框，也不能让模型输出的按钮直连权限 RPC；审批卡只能由 Hub 鉴权后的 `agentState.requests` 驱动。

3. **批量审批误放高危命令（操作事故风险）**
   - **约束**：严禁做无差别的「全部允许」。批处理只能按工具安全边界分层：可支持勾选并批量放行同批次的只读或文档写入类工具，而 `Bash` 与 `INPUT_REQUEST`（提问/方案确认）必须保留命令预览并要求明确单点确认。

4. **列表自动顶升导致的「误触点错」（交互习惯破坏）**
   - **约束**：若后台每来一条消息或请求就立刻重排主列表，用户手指落下瞬间整行位错，极易点进错误会话。主列表需维持用户选定的 `SessionListOrder` 稳定（`android/DESIGN.md:585`）；待处理会话应当在列表顶部固定分栏展示，不动主列表行序。

5. **后台预取与热缓存的内存/电量代价**
   - `[事实]` 单会话保留上限达 6,000 条（最坏约 50MB 内存，`android/app/src/main/kotlin/app/hapi/companion/di/HubGraph.kt:146-155`），持久化只存最近 1,200 条。
   - **约束**：全局 SSE 喂窗和本地通知预取只能保留**尾部 30–50 条**保证首屏秒开，绝对不能在后台替多个会话保留 6,000 条完整历史；`SessionDetail` 内存 LRU 封顶 5–8 个。

6. **老手建窗习惯与 `DESIGN.md` 硬规矩**
   - **习惯兼容**：推进「先写后建」时，保留完整的 `NewSessionScreen`（worktree、多机、协作模式配置刚需），由短按/主流程进快开、顶部「更多选项」或长按 `+` 进完整表单。
   - **视觉底线**：任何新增速切条、收件箱、快开输入框，都要同时守住 `DESIGN.md` 四条硬规——每屏最多一个实心主 CTA（§1）、顶栏右侧连 `⋮` 最多 2 项（§4.6）、可点触控区 ≥ 48dp、所有新建文本输入挂上 `CursorDragGuard`（§4.7），并避免在 300ms 页面推入期内做重组合掉帧（§4.4）。

---

## 附：建议执行顺序与待开发窗口复审的问题

### 建议三步落地顺序

1. **第一批（止血修缺陷，零架构返工）**
   - 修 `SessionSorting.kt:106-114` 恢复待审会话优先；
   - 修 `LocalNotifyService.kt:245, 616-648` 按 `requestId` 去重、接入 `preview` 压平、预拉 20 条写回缓存；
   - 修 `ChatHost.kt:431` 放开普通工具 `ToolReader` 底部审批栏；
   - 修 `OpenUiView.kt:123, 462, 537, 790-797` 与 `AndroidManifest.xml`（接通内链分派、换 `HapiDropdownMenu`、消掉 `ProgressRing` 硬编码十六进制色）。
2. **第二批（核心 10× 支点）**
   - `SessionSummary.pendingRequests` 带 120 字命令预览 + 首页待办收件箱 + 聊天内跨会话待审提示与速切 + 母窗口子会话直批 + 输入栏直接显示当前模型/强度 + 附件队列发送。
3. **第三批（入口降维与 OpenUI 迁移）**
   - Compose-First 快开入口 + 全局 SSE 喂窗热缓存 + 「用量/存储」「子会话完成回执」「例程结果/早报」迁入确定性 OpenUI 卡片。

### 交给开发会话复审的重点问题

1. **协议兼容性**：给 `SessionSummary.pendingRequests` 补 `argumentPreview` 与加 `POST /api/permissions/batch`，和当前上游同步节奏及协议版本号是否冲突？
2. **先写后建链路**：是直接在 Hub 放开一个手机端专用的安全建窗并发送入口（避免混用 `spawn_remit_not_supported` 拦截的 `spawn_peer` 语义），还是继续在客户端串起「先开空窗再投递」并配合乐观草稿 UI？
3. **跨会话与 TalkBack**：首页顶部收件箱方案 vs 行内 `customActions`，在真机 TalkBack 与当前「琉璃」整组玻璃卡样式下哪一种最稳妥？
4. **OpenUI 路由桥**：目前 `OpenUiView` 的 `@OpenUrl` 和 `AndroidManifest` 都没接通 `/sessions/<id>` 与 `hapi://file/...`，如果先做「用量/子会话/例程结果卡」，内链和原生动作桥打算按哪套标准协议接？

---

# 复审意见（开发窗口，2026-12-08，逐条对代码核过）

## 一、裁决表

| 事项 | 裁决 | 依据与改法 |
|---|---|---|
| SessionSorting 丢待审优先 | 驳回（改法） | 展示列表按用户自选 `SessionListOrder` 排（`SessionListViewModel.kt:1146`），store 旧比较器仍带待审优先（`SessionStore.kt:40,151`）。这是有意排序，不是回归；与本报告 §4.4「列表不得自动重排」自相矛盾。改法：顶部独立「待你拍板」区，不动主列表行序 |
| 60s 吞审批 | 采纳，但修法不完整 | 触发条件是计数 0→>0（`LocalNotifyService.kt:245`），1→2 根本不触发；dedup 键 `${type}:${sessionId}`（`:570,636-648`）。必须同时改触发（比对 `pendingRequests` 的 id 集合）和去重键（requestId），只改去重等于没修 |
| 通知漏压平 openui | 采纳 | Hub 端已压平，Android `stripMarkdown` 只删围栏首行（`:616-627`）。Kotlin 侧补 `plainPreviewText` 同构实现，ready 预览也要过 |
| 通知栏看不到命令原文 | 调整 | 给 `SessionSummary` 加 argumentPreview 是协议改动，牵连 web 与上游同步。改为：通知只报工具名，点通知进审批收件箱再拉 detail（现有 `GET /sessions/:id`） |
| ToolReader 普通工具无审批栏 | 采纳 | `ChatHost.kt:431` 的 `process &&` 拦掉了 Bash/Edit/Write，删掉即可 |
| OpenUI 色值 / 原生菜单 | 采纳 | `OpenUiView.kt:790,797` 硬编码色，`:462,537` 原生 `DropdownMenu`；换主题色与 `HapiDropdownMenu` + `rememberHapiMenuAnchor` |
| OpenUI 内链 / manifest 缺 hapi:// | 采纳一半 | `LocalSessionLinkOpener` 已存在且已注入（`ChatScreen.kt:643`），`@OpenUrl`（`:123`）应先分派给它；manifest 那条不成立，站内跳转不走 manifest，它只管外部冷启 |
| 批量审批端点 | 驳回（可省） | approve/deny 逐请求幂等（`permissions.ts:33,79`），客户端并发调用即可；hub 不动，只做 UI 与安全分层 |
| Hub 放开带 message 的 spawn | 驳回（hub 不动） | 400 是刻意契约，报错原文就写「spawn 后 POST /api/sessions/:id/messages」（`machines.ts:132-138`）。客户端做乐观流水线 |
| 全局 SSE 直接灌 MessageWindowStore | 调整 | 会和 session pipe 的 gap/dedupe 对账打架。独立尾部缓存（每会话 30-50 条，LRU 8），开窗先渲染再 syncTail 对账 |
| 审批收件箱 / 聊天内速切 | 采纳 | 真支点。收件箱放列表顶部独立区；速切器只列「待审 / 刚完成 / 运行中」 |
| 权限走 OpenUI | 采纳（禁止） | 注入风险与多选表单缺失都成立；审批卡只能由 `agentState.requests` 驱动 |
| 用量 / 例程 / 子会话回执改卡 | 采纳，后排 | `UsageScreen` 421 行、`StorageScreen` 373 行收益高，但排在审批与速切之后；卡片程序由端侧确定性生成 |
| 100 倍 | 拨正 | 报告自身分解是 5-20 倍。验收别用 100 倍；量级跃迁只能来自「不操作」：自动批审策略、例程托管、后台自动收口 |

## 二、报告没抓到的两处

1. **通知触发条件比去重键更致命**：见上表第二行。按原报告只换 dedup 键，第二条审批照样不响。
2. **`@OpenUrl` 的 manifest 论证是错的**：站内会话链接由 `LocalSessionLinkOpener` 处理，不需要 manifest 声明；只有外部冷启 `hapicompanion://` 才走 manifest。修法缩到一处分派。

## 三、修订后的三批（排期口径）

- **第一批（止血，今天）**：通知触发 + 去重键 + Kotlin 版 preview 压平；`ChatHost` 去掉 `process &&`；`OpenUiView` 色值、`HapiDropdownMenu`、`@OpenUrl` 分派。
- **第二批（核心支点）**：顶部「待你拍板」独立区 + 聊天内待审角标 / 速切 + 附件入队发送 + 输入栏显示当前模型与强度 + 子会话卡直批（原生按钮）。
- **第三批（入口降维）**：先写后建（客户端乐观流水线）+ 尾部缓存写穿 + 用量 / 存储 / 例程结果确定性卡片。

## 四、真机验收点

- 30 秒内连发两条审批：两条都要出通知；同一条请求不重复提醒。
- 带 openui 的回复：通知预览只出现「卡片「标题」」，不出源码。
- 审批收件箱 TalkBack：整块独立焦点，展开逐条读，列表行内不加按钮。
- 新输入框：挂 `CursorDragGuard`，键盘弹出不推页面；待审角标用 liveRegion 播报。
- 热缓存：8 会话 × 50 条以内，内存不涨；开窗先出缓存再对账。

## 五、2026-12-08 复核（「审批核一下，是不是都需要」）

实测数据（生产库快照 + 现场 API + runner 日志）：

- 会话 81 个，活跃 5 个，当前待审 0 个；近几天每天新建 3-19 个会话，12-08 单日消息 2000+。
- 子会话等待授权事件：12-05 的 runner 日志 6 次，今天全部日志 0 次。
- 手机建窗默认 `permissionMode=default`，编排权限 `inherit`。

据此重新排序：

- **做（证据充分、成本低）**：状态条「等待授权」可点，跳到末尾审批卡（原来是一行死标签）；子会话通知卡加「去子会话处理」。
- **已完成**：四个现网缺陷（第 8 节）。
- **暂不做（证据不足或代价过高）**：首页跨会话审批收件箱（当前待审 0、等待授权事件稀少）、聊天内速切、全局 SSE 喂窗热缓存、输入栏模型显示。
- **划掉**：先写后建。曹大人 2026-12-08 说明：每天新建 3-19 个会话里绝大多数是母窗口派生的子窗口，本人不参与建窗，手机端建窗不是瓶颈。
- 至此审计里可做的都做完了；剩余项等真实卡点再开。
