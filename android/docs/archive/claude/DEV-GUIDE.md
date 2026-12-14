# HAPI 安卓端开发指南：组件与页面地图

> 建立于 2026-11-29，按当时的 `app/src/main/kotlin/app/hapi/companion/` 代码整理。
> 视觉数值、配色、动效规则以 `DESIGN.md` 为唯一真源；构建、协议、国际化、发布见 `README.md`。
> 本文只回答三件事：**有哪些组件、每个页面干什么、新东西该往哪放。**

---

## 0. 文档分工

| 文档 | 管什么 | 什么时候改 |
|---|---|---|
| `DESIGN.md` | 视觉规范：色板、主题家族、圆角、动效 token、禁止事项、验收 | 改颜色 / 间距 / 动效 / 版式 |
| `README.md` | 构建、配对、推送、模块、国际化、发布签名 | 改构建链路 / 协议 / 文案 key 规则 |
| `DEV-GUIDE.md`（本文） | 组件目录、页面地图、导航结构、改动检查清单 | 新增组件 / 新增页面 / 调整页面职责 |

`DESIGN.md §7 代码入口` 是「哪条规则落在哪个文件」的索引；本文是「哪个组件/页面在哪个文件」的索引。两份表互相补充，不重复。

---

## 1. 全局约定（摘要）

完整规则见 `DESIGN.md §1`、`§4`、`§4.4`。

- **触点**：可点元素不小于 48dp；视觉可以 36dp，靠外框补足触点（`PillTabs.itemTouchHeight` 就是这样做的）。
- **按钮**：主 / 次 / 文字三种角色，高度 48 / 48 / 48，圆角 12。
- **间距**：一律取 `MaterialTheme.spacing.*`（2026-11-29 新增），档位 xxs=2、xs=4、sm=6、md=8、lg=10、xl=12、xxl=16、xxxl=20、section=24、huge=32、hero=48。只用于 padding / spacedBy；宽高、图标、描边不属于间距。
- **颜色**：只从 `MaterialTheme.colorScheme` 或 `MaterialTheme.hapi` 取；业务代码不许写 `Color(0x...)`（文件类型色除外，走 `FileTypeColors`）。
- **圆角**：取 `MaterialTheme.radii.*`（small 10 / block 12 / card 20 / bubble 16 / tail 4 / field 20 / sheet 28）。
- **一屏一个实心主色元素。**
- **顶栏**：右侧直接动作最多两个，且必须包含「更多」；第三个起收进 ⋯ 菜单。标题保持几何居中（见 DESIGN §4.6）。
- **输入框光标**：普通触摸拖动不得移动光标/选区；点击、输入、粘贴正常。保护常驻且不消费事件，TalkBack 无障碍选择动作照常通过；主输入框与放大编辑共用 `CursorDragGuard`（见 DESIGN §4.7）。
- **读屏**：一行内容尽量收成一个语义节点（`clearAndSetSemantics` + `contentDescription`），可点节点必须自带标签；纯装饰（圆点、图标、对勾）不进语义树。
- **动效开关**：所有动画都要响应系统「减弱动效」；关掉时直接跳到终态。

---

## 2. 组件目录（`ui/components/`）

### 2.1 按钮与操作

| 组件 | 作用 | 关键约定 | 文件 |
|---|---|---|---|
| `HapiPrimaryButton` | 实心主按钮 | 48 高，一屏最多一个 | `HapiButtons.kt` |
| `HapiSecondaryButton` | 描边次按钮 | 48 高 | `HapiButtons.kt` |
| `HapiTextButton` | 无底文字按钮 | 48 高，弱化入口 / 弹层第三选择 | `HapiButtons.kt` |
| `HapiNewFab` | 新建入口悬浮球 | 圆形 56dp 或胶囊；单语义节点；浅色白球 / 深色面色 + 细边 | `HapiNewFab.kt` |
| `HapiBottomActionBar` | 底部操作条 | 默认让出导航栏 inset，页面自己处理过可关 | `HapiBottomActionBar.kt` |
| `Modifier.hapiPressScale` | 按压缩放 | 按下 90ms 到 0.96，松手轻弹簧回 1；关动效即静止 | `HapiPress.kt` |

### 2.2 页签与菜单

| 组件 | 作用 | 关键约定 | 文件 |
|---|---|---|---|
| `PillTabs` | 胶囊页签 | 轨道 48，选中实心 `surface` + `onSurface`；颜色过渡 `Motion.Short`，**没有滑块位移动画** | `PillTabs.kt` |
| `HapiSegmentedControl` | 分段控件（2–4 项） | 复用 `PillTabs` 实现，视觉完全一致；超过 4 项改用列表 | `HapiSegmentedControl.kt` |
| `HapiDropdownMenu` | 下拉菜单 | 淡出 + 缩小，退场短于页面横推 300ms | `AnimatedDropdownMenu.kt` |
| `HapiMenuIcon` | 菜单触发图标 | 展开时旋转 90° 换叉；减弱动效直接切 | `AnimatedDropdownMenu.kt` |

### 2.3 列表与分组

| 组件 | 作用 | 关键约定 | 文件 |
|---|---|---|---|
| `HapiListGroupHeader` | 列表分组头 | 13sp/600、`onSurfaceVariant`、顶部渐变遮罩 | `HapiListGroupHeader.kt` |
| `HapiSectionHeader` | 区块标题 | 只管标题，容器由页面决定 | `HapiSectionHeader.kt` |
| `HapiStatusPill` | 状态 / 计数胶囊 | 最宽 156dp；99 显示 99+，读屏读原文；0 时隐藏 | `HapiStatusPill.kt` |
| `StatusDot` | 状态圆点 | 纯装饰，不注册手势、不进语义树 | `StatusDot.kt` |
| `EmptyView` | 空态 | 只允许一个按钮，说明最多两行，居中不铺满 | `EmptyView.kt` |
| `CollapsibleDetailSection` | 可折叠详情 | 折叠只影响视觉；导轨不进语义树；逐项错峰 | `CollapsibleDetailSection.kt` |

### 2.4 浮层与弹层

| 组件 | 作用 | 关键约定 | 文件 |
|---|---|---|---|
| `HapiOverlayHost` | 根层浮层宿主 | 同一窗口画 scrim 与浮层；负责焦点、返回键、IME、安全区；页面缩放 0.96 | `HapiOverlayHost.kt` |
| `HapiModalBottomSheet` | 统一底部浮层 | 注册到 Host；支持 `opaque` 与 `originBounds` 形变；无 Host 时回退 M3 | `HapiModalBottomSheet.kt` |
| `SheetActionGroup` | 卡面动作按钮 | 1 个满宽、2 个横排（左次要右主要）、3 个以上竖排；视觉与聊天按钮一致（DESIGN §4.8） | `SheetActions.kt` |
| `HapiOverlayScaffold` | 顶 / 底渐变遮罩 | 滚动内容从遮罩下穿过；经典主题羽化为 0 | `HapiOverlayScaffold.kt` |
| `HapiSnackbarHost` | 统一 Snackbar | 中性浮层底 + 银白细边，不用 M3 反色底 | `HapiSnackbarHost.kt` |
| `PlainSurface` | 无手势无语义的纸面容器 | 焦点交给内容，自身不截焦点 | `PlainSurface.kt` |
| `CacheDrawScope.softShadow` | 软阴影 | `drawWithCache` 内使用；深色不投影 | `SoftShadow.kt` |

### 2.5 输入与选择

| 组件 | 作用 | 关键约定 | 文件 |
|---|---|---|---|
| `HapiSwitchRow` | 设置/筛选开关行 | 单行 56 / 带说明 72；48dp 触点；读屏单节点；拇指白色（DESIGN §4） | `HapiSwitchRow.kt` |
| `HapiSearchField` | 搜索框 | ≥48dp；放大镜不进语义树；清除是独立按钮 | `HapiSearchField.kt` |
| `ChoiceRow` | 微信式选择行 | 选中右侧绿勾，读屏报选中态 | `ChoicePickers.kt` |
| `SegmentedChoice` | 分段选择 | 选中浅绿底深绿字，未选中描边 | `ChoicePickers.kt` |
| `ChoiceSheet` | 底部选择面板 | 标题 + 选项行，点一条即生效 | `ChoicePickers.kt` |
| `HapiTimePickerDialog` | 时间选择 | M3 表盘 + 键盘输入，24 小时制 | `HapiDateTimePickers.kt` |
| `HapiWeekdayPicker` | 星期多选 | 7 个 40dp 圆、48dp 触点 | `HapiDateTimePickers.kt` |
| `HapiMonthDayPicker` | 每月日期 | 1–31 七列，日格尺寸对齐 M3 | `HapiDateTimePickers.kt` |
| `HapiCalendarDay` | 日历日格 | 整格一个读屏节点，默认 64dp 高 | `HapiCalendarDay.kt` |

### 2.6 内容展示

| 组件 | 作用 | 关键约定 | 文件 |
|---|---|---|---|
| `DiffView` | diff 视图 | 双行号栏、横向滚动、超行数就地展开 | `DiffView.kt` |
| `FullTextAction` | 复制 / 分享全文 | 文本小走剪贴板，大文本走内容 URI；复制态机 | `FullTextAction.kt` |
| `AgentFlavorIcon` | Agent 标识 | 颜色对齐 Web；未知 flavor 用 Un 徽标 | `AgentFlavorIcon.kt` |
| `FileTypeColors` | 文件类型色 | 唯一允许写死类别色的地方 | `FileTypeColors.kt` |
| `CompletionChime` | 回合完成 / 发送提示音 | 系统音色，不打包音频；可在设置关闭 | `CompletionChime.kt` |

### 2.7 无障碍与诊断

| 组件 | 作用 | 关键约定 | 文件 |
|---|---|---|---|
| `A11yCacheRepair` | 重建读屏缓存 | 浮层打开内容齐后补一次；无读屏时直接返回 | `A11yCacheRepair.kt` |
| `notifyA11ySubtreeChanged` | 通知语义子树变化 | 同上，调用方不用判断读屏是否开启 | `A11yCacheRepair.kt` |
| `TapProbe` | 触摸命中诊断 | 只观察不消费；开关关闭零开销；不进读屏树 | `TapProbe.kt` |
| `PrivacyPolicyLink` | 隐私政策链接 | 设置页复用 | `PrivacyPolicyLink.kt` |

---

## 3. 动效 token（`ui/theme/Motion.kt`）

时长单位毫秒。业务代码只引用 token，不写字面量。

| token | 值 | 典型用途 |
|---|---|---|
| `Micro` | 90 | 菜单退场、按压反馈 |
| `Quick` | 160 | 小元素淡入、页签颜色 |
| `Short` | 200 | 局部切换 |
| `Standard` | 240 | 通用过渡 |
| `Collapse` / `Medium` | 280 | 折叠、中等位移 |
| `Page` | 300 | 页面横推 |
| `SheetIn` | 340 | 浮层进场 |
| `SheetOut` | 240 | 浮层退场 |
| `Breath` | 2400 | 呼吸 / 背景 |

缓动：`Easing`（FastOutSlowIn）、`Enter`（LinearOutSlowIn）、`Exit`（FastOutLinearIn）、`SpatialEnter` / `SpatialExit`（页面横推）、`Effects`（透明度类）。

弹簧：`Motion.Springs.Press`（按压回弹）、`Odometer`（数字滚动）、`Settle`（手势松手吸附）。业务不再自写 `dampingRatio` / `stiffness`。

组件级时长：`CountUp` 360、`CountPopRise` 110、`CountPopFall` 150、`ShimmerRise/Fall` 350、`RowExit` 700、`HoldToDelete` 900、`DeleteComplete` 320、`LoadingSlow` 1200、`LoadingFinish` 120、`LoadingFade` 180。

统一配方：横幅展开用 `Motion.bannerEnter`，收起用 `Motion.bannerExit`；不要在页面里另拼 expand/fade 组合。

页面转场统一在 `ui/navigation/NavTransitions.kt`，不要在单个页面里自造横推。同屏状态切换（页签、分段）用 `AnimatedContent` + `Motion.enter/exit`，时长不超过 `Short`。

---

## 4. 页面地图（`feature/`）

路由常量在 `Navigation.kt` 的 `Routes` 对象；下面按路由列出。

| 路由 | 页面 | 职责 | 关键交互 | 文件 |
|---|---|---|---|---|
| `home` | 会话列表 | Hub 机器状态、会话树、归档入口、筛选、新建 | 长按行出快捷菜单（S-12）；`⋯` 菜单进筛选 / 日程 / 设置 | `feature/home/HomeScreen.kt`、`feature/sessions/SessionListScreen.kt` |
| `chat/{sessionId}` | 对话 | 消息流、审批、提问、工具卡、媒体、输入条 | 长按消息菜单、搜索、配置、定时发送、附件、语音；子窗口 ⋮ 可跳回隐藏母窗口 | `feature/chat/ChatScreen.kt`、`ChatHost.kt` |
| `chat/{sessionId}/files` | 会话文件 | Changes / Browse / Search 三态 | 目录懒展开、隐藏文件开关、ripgrep 搜索 | `feature/files/FilesScreen.kt` |
| `chat/{sessionId}/file` | 文件查看 | 单文件 / diff 查看、另存 | 下载、跳行、diff 切换 | `feature/files/FileViewerScreen.kt` |
| `chat/{sessionId}/scratchlist` | 草稿夹 | 会话级附件与草稿 | 附件缩略图、复制 | `feature/scratchlist/ScratchlistScreen.kt` |
| `newSession` | 新建会话 | 机器 → 目录 → Agent / 选项 → 启动 | 目录浏览、权限模式、强度 | `feature/newsession/NewSessionScreen.kt` |
| `schedule` | 自动化任务 | 两个页签：时间（日程时间轴）/ 任务（例程配置列表） | 页签、日期条、分组卡、批量、收纳、右滑；详情可打开隐藏自动工作窗口并展开全部直接子任务 | `feature/schedule/ScheduleScreen.kt` |
| `routine_chat/{scheduleId}` | 例程对话 | 顶部固定例程上下文卡 + 与目标会话持续对话 | 查看配置、表单编辑、立即运行 | `Navigation.kt`（ROUTINE_CHAT 分支） |
| `settings` | 设置 | 一级入口 → 二级开关列表 | 外观 / 通知 / 会话 / 编排 / 新会话默认值 / 文件 / 下载 / 语言 / 洞察 / 关于 | `feature/settings/SettingsScreen.kt` |
| `settings/usage` | 用量 | Token 用量图表 | 范围分段、按 Agent / 模型列表 | `feature/settings/UsageScreen.kt` |
| `settings/storage` | 存储 | SQLite 体积仪表盘 | 环形图、刷新 | `feature/settings/StorageScreen.kt` |
| `pairing` 及 `pairing/landing`、`/scan`、`/manual` | 配对 | 扫码 / 手动填 Hub 地址与令牌 | 相机权限、深链确认卡 | `feature/pairing/*` |

### 4.1 页面附带的常用浮层

| 浮层 | 入口 | 文件 |
|---|---|---|
| 会话筛选 | 首页 `⋯` → 筛选 | `feature/sessions/SessionFilterSheet.kt` |
| 会话多选 | 首页 `⋯` → 选择会话 | `feature/sessions/SessionListScreen.kt`（`SelectionActionBar` / `SessionSelectionState`） |
| 归档批量清理 | 归档列表右上「批量清理」 | 同上（`ArchivedCleanupSheet`） |
| 删除 / 重命名 / 退出登录确认 | 长按菜单、首页 hub 菜单 | `feature/sessions/SessionOpsDialogs.kt`、`feature/home/HomeScreen.kt` |
| 消息操作 | 长按消息 / 尾行 `⋯` | `feature/chat/MessageActionSheet.kt` |
| 聊天搜索 | 聊天顶栏搜索 | `feature/chat/ChatSearchSheet.kt` |
| 会话配置 | 聊天顶栏 / 详情 | `feature/chat/SessionConfigSheet.kt` |
| 运行状态 | 聊天状态条 | `feature/chat/ChatRunStatusSheet.kt` |
| 附件选择 | 输入条 `+` | `feature/chat/attachments/AttachmentPickerSheet.kt` |
| 定时发送 | 输入条 | `feature/chat/composer/ScheduleSendSheet.kt` |
| 长输入展开 | 输入条 | `feature/chat/composer/ExpandedComposerDialog.kt` |
| 远端目录浏览 | 新建会话 / 设置 | `feature/directorybrowser/RemoteDirectoryBrowserSheet.kt` |

### 4.2 现状备注

- 会话列表、聊天、文件页的进出场统一走 `NavTransitions`。
- 页内页签分两种：通用页签用 `PillTabs`（颜色有 `Motion.Short` 过渡）；**自动化任务页用的是自绘 `ScheduleTopTabs`，页签切换和页面内容替换都没有过渡**（`ScheduleScreen.kt:4631`，内容按 `if (tabIndex == TAB_ROUTINES)` 直接换）。这是当前实现事实，不是规范。

---

## 5. 页面壳与导航

- `Navigation.kt`：`NavHost` + `Routes`；所有页面跳转集中在这里，页面本身只收 lambda。
- 每页外壳：`HapiOverlayScaffold`（顶 / 底渐变遮罩）+ `HapiOverlayHost`（根层浮层）。
- 浮层不用 `Dialog` / `ModalBottomSheet` 直出，统一走 `HapiModalBottomSheet`，保证同一窗口内缩放、焦点与返回键行为一致。
- 例外：会话行长按菜单为了把读屏焦点锁在菜单里，使用独立 `Dialog` 窗口（`SessionListScreen.kt` 的 `SessionPressMenuOverlay`）；菜单项用 `clearAndSetSemantics` 把标签和点击动作放在同一节点。

---

## 6. 新增东西时的检查清单

**新增组件**

1. 先查本文表格与 `ui/components/`，有近似实现就复用或扩展，不另起一套。
2. 颜色 / 圆角 / 动效只取 token；需要新 token 时先改 `DESIGN.md`。
3. 48dp 触点、读屏单节点、减弱动效三个都要过。
4. 放进 `ui/components/`，在本文 §2 补一行。

**新增页面**

1. 路由加到 `Routes` 与 `Navigation.kt`，页面只暴露 lambda。
2. 外壳用 `HapiOverlayScaffold`，浮层用 `HapiModalBottomSheet`。
3. 文案三语同 key：`values/`、`values-zh-rCN/`、`values-ru/`。
4. 深浅色、四套主题家族各走一遍（`DESIGN.md §8`）。
5. 在本文 §4 补一行。

---

## 7. 维护规则

- 本文跟着代码走：新增或改名组件 / 页面时同一次提交里更新对应表格。
- 数值冲突时以 `DESIGN.md` 为准，本文不复述具体色值。
- 表格里的「现状备注」只写可验证的事实，不写计划。
