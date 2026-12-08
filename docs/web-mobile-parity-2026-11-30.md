# Web / Android 用户可见功能对齐审计（2026-11-30）

> 2026-11-30 的只读审计快照，结论不随代码更新。当前的网页端/安卓差异见 `docs/guide/native-apps.md`。

## 证据摘要

本轮只读核对 `web/src` 与 `android/app/src/main/kotlin/app/hapi/companion`，重点覆盖手机端本轮交付的 10 项能力。

- **P0：未发现。**
- **P1：4 项。** 100MB 流式上传、媒体后台预取与下载进度、自动工作窗口/子任务追溯、设置中的通知与编排安全控制。
- **P2：2 项。** 子窗口直接跳母窗口、主题背景流动开关。
- **已对齐：3 项。** 裸 URL/单 URL 代码块链接、长按菜单无障碍目标、编排完成通知折叠。
- **不适配：1 项。** Android Compose 光标拖拽保护。

| # | 能力 | 网页判定 | 优先级 | 一句话结论 |
|---|---|---|---|---|
| 1 | 100MB 流式上传 | 部分 | P1 | 100MB 上限对齐；网页仍整份 `FileReader → base64 → JSON`，没有流式请求和真实字节进度。 |
| 2 | 媒体后台预取与下载进度 | 部分 | P1 | 网页能渲染/下载媒体；没有 Android 式后台预取、自动下载开关和百分比进度。 |
| 3 | 裸 URL / 单 URL 代码块链接 | 已对齐 | — | 普通文本自动链接与整块单 URL 链接卡都有实现和回归测试。 |
| 4 | 光标拖拽保护 | 不适配 | — | Android 保护的是 Compose `TextFieldValue` 的拖动选区；网页使用原生 `contentEditable`，没有同一缺陷路径。 |
| 5 | 长按菜单无障碍 | 已对齐 | — | 网页用可见键盘可聚焦按钮和 `aria-haspopup` 提供同等入口； steer 也有独立可访问按钮。 |
| 6 | 自动工作窗口 / 子任务追溯 | 部分 | P1 | 通用父子会话树已有；自动化任务页、routine workspace 解析和运行子任务清单缺失。 |
| 7 | 子窗口跳母窗口 | 部分 | P2 | 列表能显示「由谁派发」；聊天页菜单没有「打开母窗口」动作。 |
| 8 | 编排完成通知折叠 | 已对齐 | — | 完成/结束默认折叠，等待授权/未知格式展开；两端语义和状态描述都有。 |
| 9 | 主题 | 部分 | P2 | 明暗/系统模式对齐，网页配色更丰富；Android 的背景流动开关在网页没有对应项。 |
| 10 | 设置 | 部分 | P1 | 通用设置页较齐；通知分类/隐私/后台总开关与编排权限/调度开关缺失。 |

## 可执行 backlog

> 状态口径：P1/P2 均为**未完成**。任何「已支持」描述必须在对应验收标准通过后再改，不能把本表当成完成清单。

| 优先级 | 能力 | 现状 | 最小补齐方向 | 验收标准 | 建议负责窗口 |
|---|---|---|---|---|---|
| P0 | 无 | 未发现数据丢失、硬阻断或安全边界失效。 | — | — | — |
| P1 | 100MB 流式上传 | 网页有 100MB 上限；上传仍为 `FileReader → base64 → JSON`，进度只有 0/50 两个阶段值。 | 接入流式或分片上传；不支持请求流的浏览器保留 base64 降级并提示；进度改为真实字节。 | 100MB 文件在目标浏览器上传成功；峰值内存不随文件大小线性翻倍；进度随已发送字节变化；取消/失败可重试；相关单测通过。 | Hub 后端（协议）+ 网页前端 |
| P1 | 媒体后台预取与下载进度 | 网页仅当前组件挂载时取 blob；没有后台预取、自动下载开关和百分比进度。 | 增加最近会话媒体预取队列，使用 Cache API/IndexedDB 持久化；从 `response.body` 累计进度；设置页加自动下载与缓存清理。 | Agent ready 后最近会话媒体在后台预取；重新打开或断网时可读缓存；下载中显示百分比或不确定进度；关闭自动下载后不再发起新预取；缓存清理可用；相关单测通过。 | 网页前端 + Android 媒体验收 |
| P1 | 自动工作窗口 / 子任务追溯 | 通用父子会话树已有；自动化任务页、routine workspace 解析与运行子任务清单缺失。 | 增加自动化任务列表/详情路由与 API client；详情页解析 routine workspace，复用并扩展会话树展示运行子任务。 | 网页可列出自动化任务并打开详情；按 `routineScheduleId` 找到自动工作窗口；子任务含归档记录、活跃计数排除归档；可打开运行窗口；无 routine 标记时回退 target/run；相关单测通过。 | Hub 后端 + 网页前端 |
| P1 | 通知与编排设置 | 网页只有浏览器推送权限；没有通知分类/隐私/后台总开关，也没有编排权限与 dispatcher 入口。 | 设置增加 Notifications 页与 Orchestration 页，复用 Hub settings API；老 Hub 不支持时隐藏入口。 | Notifications 至少包含 permission/input、ready、后台总开关、回复预览；Orchestration 可读改权限策略与 dispatcher；失败有明确提示；权限与可见性有测试。 | 网页前端 + Hub 后端 |
| P2 | 子窗口跳母窗口 | 列表显示父名；子聊天页菜单没有「打开母窗口」。 | 在 `SessionActionMenu` 增加父窗口动作，读取 `metadata.parentSessionId`。 | 子会话菜单显示「打开母窗口」；父名缺失时显示 id 前缀；点击导航到父会话；根会话不显示；读屏标签正确；相关单测通过。 | 网页前端 |
| P2 | 主题背景流动 | 网页明暗/配色更丰富；没有 Android 的背景流动开关与效果。 | 在 Display 设置增加背景流动开关及同等效果。 | 开关持久化；关闭后停止漂移；系统减少动态效果时自动降级；键盘与读屏可达；相关单测通过。 | 设计审计 + 网页前端 |

「网页前端」是负责角色建议；若当前没有独立窗口，开工前需复用或新开，避免与「App 界面」窗口同时改同一批文件。

## 判定口径

- **已对齐**：用户可见结果和可达入口都存在，允许实现方式不同。
- **部分**：核心结果存在，但本轮交付中的关键子能力缺失。
- **缺失**：在 `web/src` 找不到对应路由、组件或 API 调用链。
- **不适配**：能力绑定某一平台机制，网页没有相同缺陷路径，不强行要求同构。
- **P0**：数据丢失、硬阻断、安全边界失效。
- **P1**：主流程可靠性或重要工作流缺口。
- **P2**：导航、视觉、控制项完整度。

本轮为静态代码核实，没有启动网页、操作手机或读取运行时数据。行号对应当前共享工作树。

---

## 1. 100MB 流式上传

**判定：部分｜P1**

### Android 证据

- 上限 100MB，超过 8MB 的源文件走流式路径：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/attachments/AttachmentPolicy.kt:24-27`
- 大文件先复制到 cache，上传时直接读文件：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/attachments/AttachmentPreparer.kt:55-56`
- `sourceFile` 与临时大文件调用 `uploadFileStreaming`；只有小字节包走 base64：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/attachments/ComposerAttachments.kt:261-285`
- 流式请求体只保留约 12KB 缓冲：`android/core/data/src/main/kotlin/app/hapi/data/api/HapiApi.kt:874-888`

### Web 证据

- 100MB 上限存在：`web/src/lib/attachmentAdapter.ts:10-12`
- 超限拒绝逻辑存在：`web/src/lib/attachmentAdapter.ts:97-107`
- 上传前仍执行整份 `fileToBase64`：`web/src/lib/attachmentAdapter.ts:127-145`
- `FileReader.readAsDataURL` 一次读完整个文件：`web/src/lib/attachmentAdapter.ts:227-248`
- 请求体是完整 `JSON.stringify({ filename, content, mimeType })`：`web/src/api/client.ts:656-660`
- 进度只有 0 与 50 两个阶段值：`web/src/lib/attachmentAdapter.ts:83-91`、`web/src/lib/attachmentAdapter.ts:135-143`

### 用户可见差距

网页能接受 100MB 文件，峰值内存会同时容纳 File、Data URL 与 base64 String，JSON 序列化还会再复制一层。大文件在低内存手机浏览器上更容易卡死或失败。上传期间只有「上传中」状态，没有真实字节进度。

### 最小补齐方向

1. 网页接入流式上传协议；请求流不受支持的浏览器保留 base64 降级，并明确提示大文件风险。
2. 真实进度来自已发送字节或服务端确认；停止使用 0→50 的模拟进度。
3. 复用现有 100MB 上限和失败重试，不另起一套限制。

### 证伪条件

若 Hub 已提供网页可直接调用的分片/流式上传端点，且网页有未检索到的调用链，则本项可从 P1 降为接线问题。

---

## 2. 媒体后台预取与下载进度

**判定：部分｜P1**

### Android 证据

- Agent ready 与 15 分钟周期任务触发预取：`android/app/src/main/kotlin/app/hapi/companion/feature/files/MediaPrefetchWorker.kt:38-45`
- 扫描最近会话并下载生成媒体：`android/app/src/main/kotlin/app/hapi/companion/feature/files/MediaPrefetchWorker.kt:61-120`
- 自动下载开关控制 Worker 调度：`android/app/src/main/kotlin/app/hapi/companion/di/AppGraph.kt:285-287`
- 下载直接写 `.part`，完整后 rename；百分比由 Content-Length 计算：`android/app/src/main/kotlin/app/hapi/companion/feature/files/DownloadedMediaStore.kt:121-149`、`android/app/src/main/kotlin/app/hapi/companion/feature/files/DownloadedMediaStore.kt:177-220`
- 卡片订阅同一下载进度并显示确定/不确定进度条：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/blocks/GeneratedMediaViews.kt:114-142`、`android/app/src/main/kotlin/app/hapi/companion/feature/chat/blocks/GeneratedMediaViews.kt:1112-1134`
- 设置页有自动下载开关和本地媒体管理：`android/app/src/main/kotlin/app/hapi/companion/feature/settings/SettingsScreen.kt:600-613`

### Web 证据

- 图片自动取 blob；视频、音频、普通文件等用户点击：`web/src/components/AssistantChat/messages/ToolMessage.tsx:82-83`
- 取完整 blob 后创建 Object URL：`web/src/components/AssistantChat/messages/ToolMessage.tsx:94-139`
- 下载中只有 `animate-pulse` 占位：`web/src/components/AssistantChat/messages/ToolMessage.tsx:195-205`
- API 只返回完整 `res.blob()`，没有 `response.body` 读取或进度回调：`web/src/api/client.ts:608-634`
- HTTP cache 只避免重复请求；Service Worker 没有生成媒体预取路由：`web/src/sw.ts:33-96`

### 用户可见差距

- 没有「Agent 完成后再打开聊天也能直接看」的后台预取。
- 没有自动下载开关；图片固定自动取，其他媒体固定等点击。
- 大媒体下载时只有骨架屏，没有百分比或已下载字节。

### 最小补齐方向

1. 网页增加「最近会话媒体预取」队列，使用 Cache API 或 IndexedDB 持久化 blob。
2. 下载进度从 `response.body.getReader()` 累计；有 Content-Length 时显示百分比，没有时显示不确定进度。
3. 设置页增加自动下载开关与缓存清理入口。WorkManager 本身不适配网页，预取结果可以对齐。

### 证伪条件

若网页已有 Service Worker/IndexedDB 媒体缓存和进度读取实现，则本项应升级为「已对齐」。当前全量检索 `MediaPrefetchWorker|WorkManager|requestStreaming` 在 `web/src` 为 0 命中。

---

## 3. 裸 URL / 单 URL 代码块链接

**判定：已对齐｜—**

### Android 证据

- 裸 URL 词法切分与尾部标点处理：`android/app/src/main/kotlin/app/hapi/companion/ui/markdown/BareUrlLinkify.kt:9-37`
- 整个代码块只有一个 URL 时转链接卡：`android/app/src/main/kotlin/app/hapi/companion/ui/markdown/BareUrlLinkify.kt:40-47`
- 代码块链接卡渲染：`android/app/src/main/kotlin/app/hapi/companion/ui/markdown/Markdown.kt:396-423`
- 普通文本节点插入裸 URL 链接：`android/app/src/main/kotlin/app/hapi/companion/ui/markdown/Markdown.kt:1095-1126`

### Web 证据

- Markdown 插件包含 GFM/autolink：`web/src/components/assistant-ui/markdown-text.tsx:65-93`
- 单行 HTTP(S) URL 判定：`web/src/components/assistant-ui/markdown-text.tsx:398-409`
- Mermaid 单 URL 与普通 Pre 单 URL 都转链接：`web/src/components/assistant-ui/markdown-text.tsx:411-415`、`web/src/components/assistant-ui/markdown-text.tsx:466-470`
- 回归覆盖单 URL、多行 URL、混合文本：`web/src/components/assistant-ui/markdown-text-codeblock.test.tsx:84-131`

### 结论

普通裸链接与单 URL 代码块两种用户入口都已对齐。网页额外覆盖 mermaid-fenced URL。

---

## 4. 光标拖拽保护

**判定：不适配｜—**

### Android 证据

- 规则：拖动且文本未变时拒绝 selection：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/composer/CursorDragGuard.kt:16-30`
- 只观察 Initial 手势，不消费事件；TalkBack 无障碍动作照常通过：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/composer/CursorDragGuard.kt:33-67`
- 主输入框接入：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/composer/ChatComposer.kt:280`、`android/app/src/main/kotlin/app/hapi/companion/feature/chat/composer/ChatComposer.kt:318-328`
- 展开编辑器接入：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/composer/ExpandedComposerDialog.kt:66`、`android/app/src/main/kotlin/app/hapi/companion/feature/chat/composer/ExpandedComposerDialog.kt:104-116`

### Web 证据

- 富文本输入使用原生 `contentEditable`：`web/src/components/AssistantChat/RichComposerInput.tsx:1182-1201`
- 普通输入使用原生 `setSelectionRange`：`web/src/components/AssistantChat/HappyComposer.tsx:956-963`

### 结论

Android 处理的是 Compose `TextFieldValue` 在指针拖动时反复回写 selection 的特定问题。网页把选区交给浏览器原生控件，当前没有同构缺陷路径。若未来网页自建选区覆盖层，再按相同规则补保护。

---

## 5. 长按菜单无障碍

**判定：已对齐｜—**

### Android 证据

- 发送按钮长按「发送并引导」，TalkBack 通过 `CustomAccessibilityAction` 进入同一动作：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/composer/ChatComposer.kt:594-626`、`android/app/src/main/kotlin/app/hapi/companion/feature/chat/composer/ChatComposer.kt:985-995`
- 消息长按菜单提供可见「⋯」等效入口：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/MessageActionSheet.kt:54-58`
- 菜单项合并为一个可聚焦 Button，并带动作标签：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/MessageActionSheet.kt:72-90`
- 行长按不合并正文语义：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/ChatTranscript.kt:341-350`

### Web 证据

- 消息操作是原生按钮，带 `aria-label`：`web/src/components/AssistantChat/messages/MessageActionButton.tsx:11-27`
- 更多操作使用 `aria-haspopup="dialog"` 与 `aria-expanded`：`web/src/components/AssistantChat/messages/MessageActions.tsx:167-180`
- 触摸端回归保证操作行不是 hover-only：`web/src/components/AssistantChat/messages/MessageActions.test.tsx:160-184`
- steer 有独立可访问按钮：`web/src/components/AssistantChat/QueuedMessagesBar.tsx:692-693`
- 通用长按 hook 保留 Enter/Space 激活，并保留辅助技术产生的原生 click：`web/src/hooks/useLongPress.ts:229-235`、`web/src/hooks/useLongPress.ts:270-281`

### 结论

无障碍目标已对齐：所有动作都有可见、可聚焦、可读屏的入口。网页不依赖长按；发送默认入队后，可在队列行直接 steer。交互形态不同，可达性没有缺口。

---

## 6. 自动工作窗口 / 子任务追溯

**判定：部分｜P1**

### Android 证据

- 按 `routineWorkspace + routineScheduleId` 找自动工作窗口：`android/app/src/main/kotlin/app/hapi/companion/feature/schedule/ScheduleDetailLogic.kt:51-61`
- 直接子任务保留归档记录，按更新时间倒序：`android/app/src/main/kotlin/app/hapi/companion/feature/schedule/ScheduleDetailLogic.kt:63-71`
- 后台任务数只数未归档，列表仍保留归档：`android/app/src/main/kotlin/app/hapi/companion/feature/schedule/ScheduleDetailLogic.kt:73-79`
- 详情页解析并展示自动工作窗口：`android/app/src/main/kotlin/app/hapi/companion/feature/schedule/ScheduleScreen.kt:4804-4806`、`android/app/src/main/kotlin/app/hapi/companion/feature/schedule/ScheduleScreen.kt:5015-5019`
- 工作窗口卡与子任务行：`android/app/src/main/kotlin/app/hapi/companion/feature/schedule/ScheduleScreen.kt:6215-6257`

### Web 证据

- 通用父子树、父名、活跃子任务数已实现：`web/src/lib/sessionTree.ts:3-20`、`web/src/lib/sessionTree.ts:74-108`
- 列表显示「由谁派发」与正在派发数量：`web/src/components/SessionList.tsx:1317-1328`
- 路由树只有 sessions、settings、share，没有 automation/schedule 路由：`web/src/router.tsx:1427-1453`
- `web/src` 全量检索 `routineWorkspace|routineScheduleId|routineChildTasks|ScheduleAutoWorkspaceCard|/api/schedules|listSchedules`：0 命中。

### 用户可见差距

通用子会话树可用。自动化任务专属链路缺失：网页没有任务详情、自动工作窗口卡、运行子任务清单，也无法从任务追溯到归档子任务。

### 最小补齐方向

1. 增加自动化任务列表/详情路由与 API client。
2. 详情页复用 `sessionTree`，但增加 routine workspace 解析和运行窗口入口。
3. 子任务列表保留归档记录；活跃数单独计算。

### 证伪条件

若网页在 `web/src` 之外动态注册 automation 路由，或 Hub 返回的数据已把 routine workspace 内嵌为普通会话树，则「缺失」应降级为「入口缺失」。

---

## 7. 子窗口跳母窗口

**判定：部分｜P2**

### Android 证据

- 聊天头从 detail/summary 解析直接母窗口与父名：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/ChatViewModel.kt:2843-2869`
- 溢出菜单提供「打开母窗口」：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/ChatScreen.kt:818-821`、`android/app/src/main/kotlin/app/hapi/companion/feature/chat/ChatScreen.kt:863-870`

### Web 证据

- 列表只有父名文本：`web/src/components/SessionList.tsx:1317-1328`
- 聊天头元数据没有 parent 字段：`web/src/components/SessionHeader.tsx:166-240`
- 聊天头操作菜单没有 parent 导航参数：`web/src/components/SessionHeader.tsx:544-565`

### 用户可见差距

网页用户能看到父子关系；从子聊天页回到母窗口需要返回列表再找父行。Android 多了一条直接跳转。

### 最小补齐方向

在 `SessionActionMenu` 增加「打开母窗口」，读取 `session.metadata.parentSessionId`；父会话不在当前列表时显示 id 前缀并仍允许跳转。

---

## 8. 编排完成通知折叠

**判定：已对齐｜—**

### Android 证据

- 完成/结束默认折叠；等待授权/未知格式全文展开：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/blocks/UserTextBlockView.kt:371-380`
- 折叠头带摘要预览、展开状态与读屏状态描述：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/blocks/UserTextBlockView.kt:381-446`
- 展开正文带动效：`android/app/src/main/kotlin/app/hapi/companion/feature/chat/blocks/UserTextBlockView.kt:448-454`

### Web 证据

- 同一默认展开规则：`web/src/components/AssistantChat/messages/OrchestratorNotice.tsx:18-20`
- `aria-expanded` / `aria-controls` 与摘要预览：`web/src/components/AssistantChat/messages/OrchestratorNotice.tsx:29-53`
- 展开区保留完整文本：`web/src/components/AssistantChat/messages/OrchestratorNotice.tsx:54-62`

### 结论

聊天内编排完成通知卡已对齐。操作系统推送是另一条能力：网页 Service Worker 目前只调用单次 `showNotification`，见 `web/src/sw.ts:116-137`；本项不把推送分组算入聊天卡折叠。

---

## 9. 主题

**判定：部分｜P2**

### Android 证据

- SYSTEM/LIGHT/DARK；旧 OLED 值迁移到 DARK：`android/app/src/main/kotlin/app/hapi/companion/feature/settings/ThemePrefs.kt:16-31`
- 4 个配色家族与背景流动开关：`android/app/src/main/kotlin/app/hapi/companion/feature/settings/ThemePrefs.kt:34-39`
- 设置页呈现配色、明暗与背景流动：`android/app/src/main/kotlin/app/hapi/companion/feature/settings/SettingsScreen.kt:294-325`

### Web 证据

- SYSTEM/DARK/OLED/LIGHT：`web/src/hooks/useTheme.ts:5-60`
- 系统模式解析与主题应用：`web/src/hooks/useTheme.ts:63-78`、`web/src/hooks/useTheme.ts:103-107`
- 17 个配色预设：`web/src/hooks/useColorTheme.ts:5-22`
- 配色选择器：`web/src/routes/settings/display.tsx:25-60`
- 自定义颜色入口：`web/src/routes/settings/display.tsx:107-125`

### 用户可见差距

核心明暗模式已对齐，网页配色选择更丰富，还保留 OLED。Android 的「背景流动」控制在网页没有对应项；网页本身也没有这套背景灯位效果。

### 最小补齐方向

若要求视觉完全一致，在网页显示页增加背景流动开关与同等效果；否则记录为平台视觉差异即可。OLED 属于网页额外能力，不列为落后。

---

## 10. 设置

**判定：部分｜P1**

### Android 证据

- 设置页包含外观、动作、会话、新会话默认、文件、编排、语言、通知、洞察、关于：`android/app/src/main/kotlin/app/hapi/companion/feature/settings/SettingsScreen.kt:129-139`
- 编排权限策略与调度开关：`android/app/src/main/kotlin/app/hapi/companion/feature/settings/SettingsScreen.kt:447-495`
- 自动下载与本地媒体管理：`android/app/src/main/kotlin/app/hapi/companion/feature/settings/SettingsScreen.kt:600-613`
- 通知分类、系统渠道、后台总开关、锁屏隐私、回复预览：`android/app/src/main/kotlin/app/hapi/companion/feature/settings/SettingsScreen.kt:635-800`
- 通知偏好数据模型：`android/app/src/main/kotlin/app/hapi/companion/feature/settings/NotificationPrefs.kt:16-55`

### Web 证据

- 设置分类只有 general/display/chat/voice/machines/storage/usage/about：`web/src/routes/settings/categories.ts:1-10`
- 语言设置已对齐：`web/src/routes/settings/general.tsx:85-87`
- 网页推送在登录后自动请求权限并订阅：`web/src/App.tsx:285-312`
- `web/src` 全量检索 `orchestrationPermissionMode|orchestrationDispatcherMode`：0 命中。
- `web/src` 全量检索 `autoDownloadFiles|chat_auto_download_files|settings_auto_download_files`：0 命中。

### 用户可见差距

- 网页没有通知分类开关、回复预览控制、后台通知总开关。用户只能改浏览器系统权限。
- 网页没有编排权限策略和 dispatcher 开关，安全控制缺入口。
- 网页没有本地生成媒体缓存管理页；浏览器存储语义与 Android 本地文件不同。
- 语言、显示、聊天、机器、存储、用量、关于均已覆盖；语音页是网页额外能力。

### 最小补齐方向

1. 设置增加 Notifications 页：至少提供权限/输入请求、回复完成、后台总开关、回复预览。
2. 设置增加 Orchestration 页：复用 Hub settings API，暴露权限策略与 dispatcher。
3. 自动下载开关与媒体缓存清理放到 Display/Chat 或独立 Files 页。

---

## 优先级排序

### P1

1. **100MB 流式上传**：大文件可靠性直接影响手机浏览器可用性。
2. **媒体后台预取与下载进度**：影响离线/弱网打开、等待反馈和流量控制。
3. **自动工作窗口/子任务追溯**：自动化运行结果无法从网页完整追溯。
4. **通知与编排设置**：缺少安全与隐私控制入口。

### P2

1. **子窗口跳母窗口**：导航效率与编排场景连续性。
2. **主题背景流动**：视觉/氛围控制完整性。

### 无优先级

- 裸 URL/单 URL 代码块链接：已对齐。
- 长按菜单无障碍：已对齐。
- 编排完成通知折叠：已对齐。
- 光标拖拽保护：平台不适配。

## 缺失判定的检索式

以下检索均在 `web/src` 全量执行，结果为 0：

```text
routineWorkspace|routineScheduleId|routineChildTasks|ScheduleAutoWorkspaceCard|/api/schedules|listSchedules
orchestrationPermissionMode|orchestrationDispatcherMode
autoDownloadFiles|chat_auto_download_files|settings_auto_download_files
uploadFileStreaming|Base64JsonBody|/upload/stream
MediaPrefetchWorker|WorkManager|requestStreaming
```

## 总结

网页的核心聊天渲染、链接、消息操作无障碍和编排通知折叠已经跟上。主要落后集中在**大文件/大媒体的可靠传输与反馈**，以及**自动化与通知安全的设置入口**。这些差距都有明确代码证据，可直接转为后续网页实现清单。
