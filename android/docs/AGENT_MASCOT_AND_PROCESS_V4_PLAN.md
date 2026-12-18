# HAPI Android Agent 吉祥物与三层过程交互设计方案（V4 定稿）

版本基线：v0.30.7-local  
关联规范：`android/HAPI_UI_CONSTITUTION.md`、`android/docs/APPEARANCE_AND_SKY_V3_PLAN.md`  
涉及模块：`ui/components/AgentMascot.kt`（新增）、`ui/components/HapiFloatingTopBar.kt`、`ui/components/HapiOverlayScaffold.kt`、`feature/chat/TurnProcessProjection.kt`（新增）、`feature/chat/ProcessTimelineScreens.kt`（新增）、`feature/chat/ChatHost.kt`、`feature/chat/ChatScreen.kt`、`feature/chat/ChatTranscript.kt`、`feature/chat/AgentTurnGroupView.kt`、`feature/chat/MessageFrame.kt`、`feature/chat/ChatViewModel.kt`、`feature/chat/composer/ChatComposer.kt`、`feature/sessions/SessionListScreen.kt`

---

## 一、 核心结论与设计目标

1. 对话流与执行日志彻底分层：聊天主界面（一级）只保留用户消息、Agent 正式回复、图片堆叠卡、文件与富卡片、以及必须用户响应的审批/提问/计划卡；所有思考过程、普通工具调用与终端输出收拢进顶栏吉祥物入口，按「本会话过程总览（二级 `turns`）→ 单轮步骤详情（三级 `turn/{turnId}`）→ 单次工具/Diff 检查器（`tool/{id}` / `process/{id}`）」逐级展开。
2. 吉祥物采用「16×16 圆角柔光微像素」+ 5 态弹性形变状态机：纯 Compose `Canvas` 绘制，30fps 零重组绘制时钟，零位图与重型动图开销，适配 120Hz 刷新率与琉璃液态玻璃质感。
3. 顶栏采用方案 A「居中双态舞台」+ 入场 2 秒标题护窗：
   - 顶栏左右仅保留「返回」与「更多 `⋯`」两颗 48dp 圆形玻璃球，「查找聊天记录」（`chat_history_find`）迁入 `SessionOverflowMenu` 首位。
   - 中央通过 `HapiFloatingTopBar` 新增的无外框 `centerContent` 插槽渲染「32dp 悬浮吉祥物（带在线/离线角标点）」+ 4dp 间距 +「双态玻璃胶囊（高 28–30dp，合并 `>= 48.dp` 触控区与读屏语义）」。
   - 每次从外部进入会话后的前 2 秒内，无论当前是否处于运行/思考/工具/待审批态，顶栏胶囊强制显示会话标题，方便用户确认点对了会话；2 秒后若仍在活跃态再平滑交叉淡化为实时状态文案；前 2 秒内吉祥物本身的动画与琥珀脉冲仍实时展示。
4. 聊天底栏与首页列表同步减噪：
   - 聊天页移除输入框上方独立的悬浮 `ChatStatusLine` 栏；在线/离线状态收进顶栏吉祥物右下角微型圆点（绿=在线，灰=离线）；在输入栏底行「模型与权限」右侧并入紧凑上下文余量条（`上下文 XX%`），清晰区分于额度徽标，点按弹出状态/上下文/额度明细面板。
   - 首页 `SessionListScreen.kt` 在视觉上隐藏冗余的 Agent 名称文字（左侧 Logo 已足够辨识，TalkBack `contentDescription` 保留完整名称），并将父会话冗长的子会话状态文字收拢为右侧展开箭头旁的紧凑数字徽标 + 状态/未读点（完整子会话信息保留在读屏描述中）。

---

## 二、 吉祥物视觉系统（5 态形变微像素，`ui/components/AgentMascot.kt`）

### 1. 基础绘制与性能规范

- 网格与材质：`16 × 16` 逻辑像素网格，单格微圆角 `0.28 × cellSize`，背后叠加径向柔光（半径 `1.35x`，深色 `0.24f` / 浅色 `0.14f`）。
- 尺寸档位：顶栏锚点态 `32.dp`（无外框，右下角可带 `7.dp` 在线/离线圆点）；二级页舞台态 `64.dp`。
- 零重组时钟：复用 `ChatStatusLine` 的 30fps 绘制期时钟模式（`withFrameMillis` 限频 33ms，仅在 `Canvas` 绘制阶段读取，零顶栏重组），尊重 `LocalAmbientMotion.current`、系统 `ValueAnimator.areAnimatorsEnabled()` 以及 `LocalPageTransitionSettled.current`（转场期暂停）。
- 品牌形象分层：4 套主力专属点阵（`claude`、`codex`、`gemini`、`agy`）+ 6 套通用品牌着色素模（`cursor`、`grok`、`kimi`、`opencode`、`pi`、`copilot`）+ `null`/未知 flavor 中性默认小助手，配色统一收纳在组件品牌色表中，避免散落在 `feature/` 业务代码。

### 2. 五态形变状态机与防抖规则

| 状态 | 触发条件 | 视觉形态与动效 |
| --- | --- | --- |
| `Idle`（待机） | 未运行、无待审批、未处完成脉冲 | 本体形象，0.96–1.02 轻呼吸缩放，每 4–6 秒眨眼一次；顶栏态右下角展示在线绿点/离线灰点 |
| `Thinking`（思考） | `thinking == true` 且无活跃工具 | 弹性形变为 16×16 像素思考气泡，内置 3 粒循环亮暗的波浪像素点 |
| `Working(ToolKind)`（调用工具） | `thinking == true` 且存在运行中工具 | `Read/Search` 切放大镜左右扫视；`Edit/Write/Command/Other` 切扳手摆动敲击 |
| `NeedsAttention`（最高优先级） | 存在待审批权限请求或待回答问题 | 立刻打断防抖切回本体举手或琥珀叹号，背景光晕转为 `MaterialTheme.hapiSemantic.attention` 琥珀脉冲 |
| `Done`（一次性完成脉冲） | 由活跃态（Thinking/Working）切回 Idle | 播放约 0.8s 像素对勾/弹性欢呼（`1.0 → 0.75 → 1.06 → 1.0`），随后平滑回落 `Idle` |

- 最小驻留防抖：`Thinking` / `Working` 状态切换保留 650ms 最小驻留窗，防止高频短工具调用导致顶栏乱闪；`NeedsAttention` 拥有最高优先级，绕过驻留窗立即切换。
- 形变缩放曲线：状态切换采用弹性缩放 `1.0 → 0.75 → 1.06 → 1.0`（在 `Canvas` 绘制矩阵内完成，不触发布局重排）。

---

## 三、 架构冲突收口与关键交互契约

### 1. 数据聚合管道（`ChatViewModel.kt` + `TurnProcessProjection.kt`）

- 解决 `TranscriptProjection` 裁剪冲突：`ChatUiState.blocks` 经过 `TranscriptProjection.project(...)` 裁剪后，`ToolGroupBlock.tools` 为空列表、`ToolCallBlock.children` 为空列表。因此 `TurnProcessProjection` 改为在 `ChatViewModel.buildUiState` 的 `pipelineDispatcher` 后台线程里，直接基于未裁剪的 `visibleBlocks`（`List<VisibleChatBlock>`）计算，生成 `turns: List<TurnProcessSummary>` 与 `mascotState: ChatMascotUiState` 一并随 `ChatUiState` 输出。
- 三级详情展开：`ProcessTimelineScreens.kt` 展示单轮步骤时，若步骤为 `ToolGroupBlock` 或点击进入单条工具/子代理，直接通过 `viewModel.inspection`（`group(id)` / `tool(id)`）获取完整未裁剪数据，并复用 `ChatHost` 既有 `tool/{id}`、`process/{id}`、`group/{id}` 路由。
- 窗口截断诚实提示：当 `state.hasMore == true` 时，二级页统计文案明确显示「已加载 N 轮」（而不是误导性的「共 N 轮」）。

### 2. 顶栏骨架与无障碍（`HapiFloatingTopBar.kt`、`HapiOverlayScaffold.kt`、`ChatScreen.kt`）

- `HapiFloatingTopBar` 新增可选 `centerContent: (@Composable () -> Unit)? = null`（无外框居中区），玻璃胶囊底板由 `ui/components/HapiFloatingTopBar.kt` 内部辅助组件提供，严格遵守 `UiArchitectureTest`（`feature/` 零 `hazeEffect(`、零 `blurRadius > 12.dp`）。
- `HapiOverlayScaffold` 保持 `onSizeChanged` 实时驱动 `contentPadding.top`，并提供可选 `initialTopBarHeight: Dp`（默认 `64.dp`，聊天页传 `82.dp`），避免首帧预估高度跳变。
- 读屏语义：
  - 将原 `ChatTitle` 上的 `pageTitleFocus(titleFocus)` 与 `semantics { heading() }` 迁至新顶栏居中锚点。
  - 小人 `Canvas` 标记 `clearAndSetSemantics {}`，整块居中锚点（小人 + 胶囊）合并为一个 `>= 48.dp` 触控区，使用静态合并 `contentDescription` + `stateDescription` + `Role.Button`，**严禁**对高频变化的实时进度文案设置 `liveRegion`。
- 点击行为契约：
  - `reconnecting == true`：点胶囊重试连接（`viewModel::retry`）。
  - `NeedsAttention`（`pendingApprovals.isNotEmpty()`）：点顶栏胶囊直接打开 `PendingApprovalsSheet`，确保 agy/MCP 等无内联卡片的审批也能一键处理。
  - 其余状态：点顶栏吉祥物或胶囊进入二级 `turns` 过程总览页，原 `header.subtitle`（`Flavor · machine · path`）在二级页吉祥物主舞台下方完整展示。
- 2 秒标题护窗：`ChatHost` 按 `viewModel.sessionId` 持有 `titleGraceActive` 状态（进入新会话后持续 2000ms 为 `true`，子路由返回时不重置），传给纯函数 `resolveTopBarCapsuleLabel(...)` 决定胶囊文本。

### 3. 一级转录区收口与聊天记录跳转（`ChatTranscript.kt`、`AgentTurnGroupView.kt`、`MessageFrame.kt`）

- 一级流过滤：不再向 `LazyColumn` 插入 `ProcessFoldRow`、`ThinkingHeaderEntry`、`AgentReasoningBlock`、可折叠普通 `ToolCallBlock`、`ToolGroupBlock`、`CliOutputBlock`，同步退役右下角 `thinkingCollapseFold` 与 `processCollapseFold` 两颗收起胶囊（右下角仅留「回到底部」）。
- 保留在一级流的内容：用户消息、Agent 正式正文、图片与图片堆叠卡、文件与富卡片、不可折叠的交互卡（待审批工具、提问卡、`planProposal`、子代理卡）。过程之间的 `chatter` 过渡碎嘴子一并收进三级步骤详情，保证一级对话流干净连贯。
- 尾行直达微入口：每个含过程步骤的 Agent 回合在 `MessageActions` 行增加紧凑 `过程 · N 步` 按钮（满足 `heightIn(min = 48.dp)`，窄屏下采用紧凑间距与自适应排版，不挤压复制/更多/时间）。若某回合只有过程步骤、尚无正文，且当前正在运行，列表底部展示抽成 `internal` 的 `RunningDots` 呼吸等待行；已完成的纯过程回合保留 `过程 · N 步` 尾行避免回合凭空消失。
- 搜索跳转兜底：`ChatSearchSheet` 命中被隐藏的过程块时，`ChatScreen` 检查该 `blockId` 所属的 `turnId`，若不在一级可见行中，直接导航到对应 `turn/{turnId}` 详情页（并带轻量提示），避免 `pendingJumpId` 死等。
- 路由保活：点击吉祥物打开 `turns` 或 `turn/{turnId}` 时**不调用** `pauseReading()`，保留 `reading.followsTail`，从二三级页返回聊天流时继续自动滚底。`turn/{turnId}` 路径参数统一 `Uri.encode(turnId)`，目标回合缺失时展示友好兜底页。

### 4. 聊天底栏精简与首页列表减噪

- 聊天底栏（`ChatScreen.kt`、`ChatComposer.kt`）：
  - 移除独立悬浮 `ChatStatusLine` 胶囊；将紧凑上下文余量控件（`上下文 XX%` + 细进度条，与 `5h XX%` 额度徽标视觉与文案明确区分）放入 `ChatComposer` 底行「模型与权限」右侧。
  - 点击上下文余量控件弹出统一的「上下文与运行状态」面板（整合上下文 token 明细、缓存读取、剩余容量，以及若存在 `runStatus` 时的目标/待办/后台任务入口与待审批快捷入口）。
  - 预估底栏初始高度由 `154.dp` 下调为 `104.dp`（移除 50dp 独立状态条高度），避免冷进跳底。
- 首页会话列表（`SessionListScreen.kt`）：
  - `sessionMetaParts` 增加 `includeFlavor: Boolean = true` 参数：`MetaLine` 视觉渲染传 `false`（隐藏冗余 Agent 名称，靠左侧 `AgentFlavorIcon` 辨识），TalkBack 整行 `spoken` 与 `SessionMetaPartsTest` 保持 `true`。
  - 父会话视觉行隐藏冗长的「N 个子会话 · 调度中 · M 未读」文字，改为在右侧展开箭头旁渲染紧凑数字徽标（子会话数）+ 状态/未读点（等待=琥珀，运行=运行绿，未读=主色）；完整子会话详情继续由 `spoken` 提供给 TalkBack。

---

## 四、 现有测试调整清单

| 测试文件 | 处理方式 |
| --- | --- |
| `ProcessThinkingFoldTest.kt` | 适配重构为一级流纯净度测试：验证思考/普通工具/终端/碎嘴子不进入一级转录流、纯过程回合与运行中三点占位、`processStepCount` 尾行计数 |
| `ProcessFoldPermissionTest.kt` | 适配：验证待审批权限卡、提问卡、子代理卡继续保留在一级流，普通已完成工具与已批准工具被收拢隐藏 |
| `ImageProcessPlacementTest.kt` | 适配：验证连续图片仍合并为堆叠卡，且隐藏过程块后图片与正文/审批卡的相对顺序不变 |
| `ProcessCollapseFollowTest.kt` | 退役删除（右下角「收起过程」浮动胶囊已随内联折叠移除） |
| `ThinkingCollapseFollowTest.kt` | 退役删除（右下角「收起思考」浮动胶囊已随内联折叠移除） |
| `TurnProcessProjectionTest.kt`（新增） | 覆盖未裁剪 `visibleBlocks` 回合聚合、倒序排列、工具组真实计数、5 态吉祥物情绪推导、`NeedsAttention` 优先级、2 秒标题护窗与重连优先逻辑 |
| `SessionMetaPartsTest.kt` | 补充 `includeFlavor = false` 视觉隐藏 Agent 名称、默认保留读屏名称的断言 |
| `UiArchitectureTest.kt` | 全量 13 条架构红线必须继续 100% 通过 |

---

## 五、 V4.5 视觉与动效精修增量

1. **顶底动态遮罩与吉祥物防透字光晕（`HapiOverlayScaffold.kt`、`ChatScreen.kt`）**：
   - `floatingTopBar = true` 的顶部纯垂直渐变由固定 `statusBarHeight + 36.dp` 改为随 `barHeight + 28.dp` 动态伸缩（深色 `0.92 → 0.84 → 0.72 → 0.30 → 0`，浅色 `0.94 → 0.86 → 0.72 → 0.32 → 0`），不引入全宽模糊以保 120Hz 帧率。
   - 顶部居中 `AgentMascot` 背后叠加无边框径向柔和背景光晕；底部浮动输入栏镜像铺 `bottomClusterHeight + 28.dp` 垂直羽化渐变，滚动正文在底栏下柔和融隐。
2. **上滑折叠输入胶囊 + 同行圆形回底钮（`ChatScreen.kt`、`ChatComposer.kt`、`ChatTranscript.kt`）**：
   - 离开底部一屏以上且无草稿/附件/键盘/排队消息时，底栏平滑折叠为居中短玻璃胶囊（「输入消息…」）与同行右侧 48dp 圆形 `↓` 按钮（不再在输入条上方另悬一颗遮挡消息的回底条）；点胶囊展开完整输入框并自动聚焦，滚回底部自动还原。
3. **Gemini 风格运行中等待气泡（`AgentTurnGroupView.kt`）**：
   - 运行中无正文回合的底部等待行移除 `过程 · N 步` 文本，改为柔和助手底色圆角气泡内展示 3 颗 `7.5.dp` 大圆点自左向右依次放大提亮的波浪循环，整颗气泡保持可点击直达 `turn/{turnId}`；已完成回合尾行继续保留 `过程 · N 步`。
4. **顶中共享原点展开/收起转场（`HAPI_UI_CONSTITUTION.md`、`NavTransitions.kt`、`ChatHost.kt`、`ProcessTimelineScreens.kt`）**：
   - 宪法增补 `thread ↔ turns` 容器展开例外：以顶栏居中吉祥物（`TransformOrigin(0.5f, 0.08f)`）为原点做 GPU 合成缩放 + 微下移 + 淡入/收起，二级页 64dp 吉祥物入场同步平滑放大落位；严格遵循 `LocalAmbientMotion` 与系统减弱动效；`turns → turn/{turnId} → tool/{id}` 维持标准横推。
5. **分 Agent 专属 6 态微像素动画谱系（`AgentMascot.kt`）**：
   - 保持 30fps 绘制期时钟、650ms 驻留防抖与弹性形变曲线，为 3 位主力 Agent 分别定稿 6 态动作：
     - **Claude（暖珊瑚小精灵）**：待机挤压呼吸 + 不规则双击眨眼 + 偶发轻点脚；思考歪头 ±6° + 2 颗上升像素点汇入右上小气泡；读/搜放大镜左右扫视配眼球追踪；改/跑轻前倾 + 两拍扳手扭动 + 像素火花；待审批双臂快速挥两下后短停 + 琥珀叹号脉冲；完成下蹲蓄力 → 轻跳 → 软落回弹 + 珊瑚星芒。
     - **Gemini（蓝紫青四芒星）**：待机斜向渐变流动 + 呼吸缩放 + 四角交替微闪；思考慢旋 + 2 颗错相环绕闪烁小星；读/搜主星微缩居中 + 发光外环弧 + 外轨滑行放大镜；改/跑节拍脉冲 + 15° 步进旋转 + 角落扳手光点；待审批暖琥珀金脉冲 + 快速双抖 + 扩散柔光环波；完成加速 90° 旋转闪耀 + 星芒放射。
     - **Codex（深石板机身 + 薄荷绿 `>_` 终端脸）**：待机上下悬浮 + 闪烁 `_` 光标 + 偶发 `— —` 眨眼；思考屏内 3 颗滚波点 + 细水平扫描线；读/搜屏内快滚短代码条 + 右侧放大镜平扫；改/跑提示符急闪 + 角落扳手轻敲配 1px 后坐震动；待审批屏幕切琥珀 `!` 心跳脉冲 + 轻撞；完成屏内闪出薄荷 `✓` + 小跳 + 顶部薄荷圆点弹出。
6. **4 套主题全量精修（`HapiPalettes.kt`、多语言字符串、`HapiThemePaletteTest.kt`）**：
   - 保留 `琉璃`（`GRAPHITE`）星空与昼夜天光；将 `曜夜`（`OBSIDIAN`，保持存储键向后兼容）升级为 Gemini 风格极简中性 `素笺`（浅色 `#F8F9FA`/`#FFFFFF`，深色 `#131314`/`#1E1F20`，零颗粒零光斑，克制冷蓝紫主色）；精修 `书斋`（暖纸 `#F5EDE0`/胡桃 `#19140F`，柔和颗粒 `0.022/0.025`）与 `晴空`（轻盈雾蓝 `#EBF3FA`/`#0F1A24`，颗粒 `0.015`）。
