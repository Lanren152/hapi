# HAPI Android Agent 吉祥物与三层过程交互设计方案（V4）

版本基线：v0.30.7-local  
关联规范：`android/HAPI_UI_CONSTITUTION.md`、`android/docs/APPEARANCE_AND_SKY_V3_PLAN.md`  
涉及模块：`ui/components/AgentMascot.kt`（新增）、`ui/components/HapiFloatingTopBar.kt`、`feature/chat/ChatHost.kt`、`feature/chat/ChatScreen.kt`、`feature/chat/ChatTranscript.kt`、`feature/chat/AgentTurnGroupView.kt`、`feature/chat/ChatStatusLine.kt`、`feature/chat/ProcessTimelineScreens.kt`（新增）

---

## 一、 核心结论与设计目标

1. 对话流与执行日志彻底分层：聊天主界面（一级）只保留用户消息、Agent 正式回复、图片、富卡片与必须用户响应的审批/提问卡；所有思考过程、工具调用和终端输出收拢进顶栏吉祥物入口，按「本会话过程总览（二级）→ 单轮步骤详情（三级）→ 单次工具/Diff 检查器」逐级展开。
2. 吉祥物画风定为「圆角柔光微像素」：16×16 网格、微圆角像素块配柔和环境光晕，纯 Compose `Canvas` 绘制，零位图与重型动图开销，适配 120Hz 刷新率与琉璃液态玻璃质感。
3. 顶栏采用方案 A「居中双态舞台」：将原顶栏右侧「聊天记录」按钮收进右上角 `SessionOverflowMenu` 首位，顶栏左右仅保留「返回」与「更多」两颗圆形玻璃球，中央留出宽阔舞台放置居中吉祥物与下方双态玻璃胶囊（待机显示会话标题，运行中无缝切换为实时进度）。
4. 编程 Agent 安全底线：等待权限审批与 Agent 提问必须穿透回一级聊天界面底部与顶栏琥珀高亮，确保用户在聊天主屏即可一键批准、拒绝或作答，无需钻进二级页。

---

## 二、 吉祥物视觉系统（圆角柔光微像素）

### 1. 基础绘制规范（`ui/components/AgentMascot.kt`）

- 网格与材质：统一采用 `16 × 16` 逻辑像素网格。每个亮起像素绘制为带 `0.28 × cellSize` 圆角的圆角矩形（消除 8-bit 锯齿硬边），整体背后叠加一层径向柔光（半径 `1.35x`，峰值透明度深色 `0.24f` / 浅色 `0.14f`），融入琉璃天幕与星空背景。
- 尺寸档位：
  - 顶栏锚点态：`32.dp`（居中悬浮，不套外框，直接站在琉璃天幕前）。
  - 二级页舞台态：`64.dp`（居中展示，配合 Agent 名称与实时状态副标题）。
- 性能与无障碍：动画时钟复用共享帧节拍或 `rememberInfiniteTransition`；读屏模式下小人本身标记为纯装饰（`clearAndSetSemantics {}`），语义统一合并在整块可点击的顶栏锚点胶囊上。

### 2. 10 种 Agent 形象分层方案

与 `AgentFlavorIcon.kt` 现有 10 种 Agent 完全对齐，避免切换会话时画风割裂：

| 分层 | Agent | 专属形象与主色 |
| --- | --- | --- |
| 主力专属（4 套独立点阵） | `claude` | 珊瑚橙像素小精灵（`#E07A5F`），圆润短耳与大眼，致敬 Clawd 形象 |
| 主力专属 | `codex` | 翠绿终端小机器人（`#46B87A`），方形屏幕脸带两粒发光像素眼 |
| 主力专属 | `gemini` | 蓝紫渐变四芒星小精灵（`#5B9BFF` → `#9C6BFF`），中心带微光星核 |
| 主力专属 | `agy`（Antigravity） | 青银浮空小宇航员（`#64C5D6`），带微幅上下失重悬浮 |
| 通用素模（6 套品牌着色） | `cursor`、`grok`、`kimi`、`opencode`、`pi`、`copilot` | 共用极简像素小助手底模，按各家品牌主色与深浅模式自动着色 |

### 3. 四种动态状态机

状态来源于当前会话的 `ChatUiState`（`header.thinking`、`pendingApprovals`、当前运行中工具类型）：

| 状态 | 触发条件 | 吉祥物微动画 | 顶栏下方胶囊文案示例 |
| --- | --- | --- | --- |
| `Idle`（待机） | 未运行且无待审批 | 平静站立，每 4–6 秒眨眼一次，1.5dp 极微呼吸起伏 | `会话标题 ▾` |
| `Thinking`（思考） | `thinking == true` 且当前无活跃工具 | 身体微倾低头沉思，头顶浮现 2 粒交替明灭的柔和微光像素 | `思考中 ▾` / `整理思路中 ▾` |
| `Working`（调用工具） | `thinking == true` 且存在运行中工具 | 手部像素小幅律动（读文件显放大镜、改代码/跑命令显扳手或敲击火花） | `正在读取 ChatScreen.kt ▾` / `运行终端命令 ▾` |
| `NeedsAttention`（待审批/提问） | 存在未处理的权限请求或待回答问题 | 双臂轻举，背后光晕转为 `MaterialTheme.hapiSemantic.attention` 琥珀脉冲 | `等你批准 Terminal ▾` / `有 1 个问题等你回答 ▾` |

---

## 三、 一级界面改造：聊天主屏与方案 A 顶栏

### 1. 方案 A 顶栏布局（`ChatScreen.kt`、`HapiFloatingTopBar.kt`）

- 左侧：保留圆形玻璃「返回」按钮（`48.dp` 触控热区）。
- 右侧：移除单独的「聊天记录」`IconButton`，仅保留圆形玻璃「更多 `⋯`」按钮；将「查找聊天记录」（`chat_history_find`）移入 `SessionOverflowMenu` 列表首位，保证高频可及。
- 中央双态舞台：
  - 垂直居中叠放「32dp 吉祥物」+「4dp 间距」+「双态玻璃胶囊（高 28–30dp，整体与小人合并为一个 `>= 48.dp` 的整块可点击区）」。
  - 胶囊内使用 `AnimatedContent`（`fadeIn(Motion.Quick)` + `fadeOut(Motion.Micro)`）在「会话标题」与「实时状态文案」之间平滑切换，右侧带极简下箭头 `▾` 提示可点开。
  - 若当前处于断线重连态（`reconnecting == true`），胶囊优先显示重连提示并允许点击重试。
  - 滚动列表 `contentPadding.top` 随新顶栏实测高度自动让出（由 `HapiOverlayScaffold` 的 `onSizeChanged` 驱动），聊天正文继续从顶栏与吉祥物后方平滑穿过。

### 2. 聊天转录区（`ChatTranscript.kt`）纯净度收口

- 取消内联过程折叠行：不再把 `ProcessFoldRow`、`ThinkingHeaderEntry`、`AgentReasoningBlock`、普通已完成工具行与终端输出插进一级聊天流。
- 取消右下角浮动「收起思考 / 收起过程」胶囊（`thinkingCollapseFold`、`processCollapseFold` 相关几何计算一并退役），右下角只保留干净的「回到底部」玻璃胶囊。
- 保留必须在一级界面呈现的内容：
  - 用户消息（维持超过 5 行默认收起 + 展开更多）。
  - Agent 正式正文、图片堆叠卡、文件卡、富文本卡片（`RichBlock` / `OpenUi`）。
  - 进行中且需用户交互的节点：等待审批的工具卡、提问卡、计划提案卡（`planProposal`），确保审批与提问在一级页直接完成。
  - 正在生成首字前的等待态：当 Agent 正在思考或调用工具且本轮正文尚未吐出时，在列表底部留一枚克制的三点呼吸气泡（对齐现有 `RunningDots`），告知用户回复即将到来。
- 可选单轮直达微痕（轻量兜底）：在每个包含过程步骤的 Agent 回复尾行（「复制 · ⋯ · 时间」左侧），保留一枚极淡的文字按钮（如 `过程 · 12 步`），点按可直接跳进该轮对应的三级详情页，兼顾翻阅历史旧轮时的直达效率。

---

## 四、 二级界面设计：本会话过程总览（`turns` 路由）

触发方式：点击顶栏吉祥物或双态状态胶囊，打开本会话的过程总览页。

### 1. 页面骨架

- 托管在 `ChatHost.kt` 子 `NavHost` 中，新增路由 `"turns"`，统一使用 `HapiOverlayScaffold(floatingTopBar = true)` + `HapiFloatingTopBar`，严格遵守架构红线。
- 顶栏左上角为圆形玻璃关闭按钮 `×`（或返回键），顶部居中不放冗余标题，将视觉焦点留给下方的主舞台。

### 2. 顶部吉祥物主舞台

- 居中展示 `64.dp` 放大版 `AgentMascot`（与一级页同步实时状态动画）。
- 下方两行文字：主标题为当前 Agent 名称（如 `Claude`、`Codex`、`Gemini`，`titleMedium` 加粗），副标题为当前实时状态或汇总统计（如 `正在运行 · 已调用 14 个工具` 或 `共 8 轮 · 思考 12 次 · 工具 48 次`，`bodySmall` 次级色）。

### 3. 回合卡片列表（倒序排列）

- 最新一轮（或正在运行的当前轮）排在最顶部，方便用户点进来第一眼就看到最新进度，向下滑动查阅更早回合。
- 每张回合卡片使用 `PlainSurface` + `hapiLightGlassCard`（Level 1 轻玻璃，不接 Haze 与 AGSL），结构如下：
  - 首行：该轮用户提问摘要（单行截断，无提问时显示「第 N 轮执行」）+ 右侧状态徽章（运行中显三点呼吸，待审批显琥珀点，已完成显耗时或时间戳）。
  - 次行：等宽数字统计（`HapiTypography.monoLabel().tabular()`），如 `思考 3 · 工具 18 · 终端 2`。
  - 正在运行中的卡片底部额外附一行实时动态字幕（如 `正在执行：gradlew :app:testDebugUnitTest`），随 SSE 事件实时刷新。
- 点按任意回合卡片，推入三级「单轮步骤详情」页。

---

## 五、 三级界面设计：单轮步骤详情（`turn/{turnId}` 路由）

触发方式：从二级页点按某张回合卡片，或从一级聊天回复尾行的 `过程 · N 步` 直达。

### 1. 页面骨架与内容组织

- 新增 `ChatHost.kt` 子路由 `"turn/{turnId}"`，复用 `HapiOverlayScaffold(floatingTopBar = true)` + `HapiFloatingTopBar`，顶栏显示该轮标题摘要与返回键。
- 列表按真实时间先后顺序垂直铺开该轮全部步骤：
  - 思考段落：默认按摘要行展示（或短思考直接展开），点击平滑展开完整思考 Markdown（复用现有 `AgentReasoningBlockView` / `ReasoningBody` 与 `Motion.Springs.smooth()`）。
  - 工具调用行：复用现有 `ToolCallBlockView` / `ToolGroupBlockView`（保留已实现的 180° 旋转箭头与状态章动效）；点按具体某一条工具调用，直接复用现有 `ChatHost` 路由 `tool/{id}` 或 `process/{id}` 查看完整输入、输出与代码 Diff。
  - 终端输出块：复用 `CliOutputBlockView` 与折叠详情区块。
- 如果用户正在查看的是运行中的回合，列表底部实时追加新到达的思考与工具步骤，并在顶部保留当前运行态指示。

---

## 六、 动效规范与架构门禁对齐

1. 动效令牌（`Motion.kt`）：
   - 顶栏双态胶囊文案切换：`AnimatedContent` 配合 `fadeIn(tween(Motion.Quick))` 与 `fadeOut(tween(Motion.Micro))`。
   - 一级 ↔ 二级页面转场：走 `ChatHost` 既有子路由转场体系（或垂直轻柔上浮 + 淡入 `Motion.Springs.gentle()`），不引入墙钟 `delay(340L)`。
   - 吉祥物状态切换：动作帧与光晕色值采用 `animateColorAsState(Motion.effects(Motion.Standard))` 与 `Motion.Springs.smooth()` 平滑过渡，避免突然跳帧。
2. 严守 `HAPI_UI_CONSTITUTION.md` 13 条红线：
   - 新增的二级与三级页面均使用 `HapiOverlayScaffold(floatingTopBar = true)` + `HapiFloatingTopBar`，内容列表挂唯一 `.hapiPageHazeSource()`。
   - 卡片统一走 `PlainSurface` + `hapiLightGlassCard`，禁止在列表卡片内接入 `hazeEffect`。
   - 按钮与选择控件统一使用 `HapiTextButton`、`HapiFilterChip`、`HapiSwitch` 等 HAPI 组件，确保 `UiArchitectureTest` 全部通过。

---

## 七、 数据聚合模型与文件改动清单

### 1. 纯 Kotlin 回合过程聚合器（便于单元测试）

新增 `feature/chat/TurnProcessProjection.kt`：
- 输入：`List<ChatBlock>` 与 `thinking: Boolean`。
- 输出：`List<TurnProcessSummary>`（按回合倒序），每条包含 `turnId`、`promptPreview`、`thinkingCount`、`toolCount`、`terminalCount`、`running`、`needsApproval`、`liveActivityLabel`、`steps: List<ChatBlock>`、`createdAt`。
- 同时提供纯函数 `resolveMascotMood(header, blocks)`，确定性计算当前吉祥物的 `AgentMascotMood`（`Idle` / `Thinking` / `Working(toolKind)` / `NeedsAttention`）与顶栏胶囊实时文案，全部覆盖 JVM 单元测试。

### 2. 涉及文件清单

| 文件 | 变更类型 | 职责 |
| --- | --- | --- |
| `ui/components/AgentMascot.kt` | 新增 | 16×16 圆角柔光微像素绘制引擎、4 主力专属点阵 + 6 通用着色素模、4 种状态动画 |
| `feature/chat/TurnProcessProjection.kt` | 新增 | 会话回合过程聚合、倒序摘要模型、吉祥物情绪与实时动作文案推导 |
| `feature/chat/ProcessTimelineScreens.kt` | 新增 | 二级「本会话过程总览」页与三级「单轮步骤详情」页 |
| `feature/chat/ChatScreen.kt` | 修改 | 顶栏切换为方案 A（居中吉祥物 + 双态胶囊），「聊天记录」迁入 `SessionOverflowMenu` 首位 |
| `feature/chat/ChatTranscript.kt` | 修改 | 一级转录区隐藏内联过程行与右下角收起胶囊，保留审批/提问穿透与回复尾行 `过程 · N 步` 微入口 |
| `feature/chat/ChatHost.kt` | 修改 | 注册 `turns` 与 `turn/{turnId}` 子路由，衔接现有 `tool/{id}` 与 `process/{id}` |
| `values*/strings.xml` | 修改 | 补齐中英俄三语过程总览、实时动作与尾行入口文案 |
| `test/.../TurnProcessProjectionTest.kt` | 新增 | 覆盖回合聚合、倒序排列、工具计数、情绪推导与审批穿透边界用例 |

---

## 八、 分阶段落地路线与验收标准

- 第一阶段（核心引擎与纯逻辑验证）：
  1. 实现 `AgentMascot.kt` 像素绘制组件与四态动画。
  2. 实现 `TurnProcessProjection.kt` 并补齐 `TurnProcessProjectionTest.kt` 单测。
- 第二阶段（方案 A 顶栏与二三级页面联调）：
  1. 改造 `ChatScreen.kt` 顶栏为居中吉祥物 + 双态胶囊，将聊天记录迁入更多菜单。
  2. 实现 `ProcessTimelineScreens.kt` 并在 `ChatHost.kt` 接入 `turns` 与 `turn/{turnId}` 路由。
- 第三阶段（一级流收口与真机验收）：
  1. 清理 `ChatTranscript.kt` 内联过程折叠行与双收起胶囊，保留审批穿透与尾行直达入口。
  2. 跑通 `UiArchitectureTest` 与全量聊天/主题单元测试，打包安装至备用机验收 120Hz 滚动流畅度、深浅模式光晕与全链路跳转。
