# HAPI 安卓转场卡顿、首帧白屏与列表跳帧修复规范（v0.30.7-local.1017+）

日期：2026-12-14
目标基线：`C:/hapi-pub`（分支 `release/0.30.7-local`，提交 `f8e7a12b` 之后工作区）
验收设备：Android 12（API 31–32 降级路径）+ Android 16+（API 33+ AGSL/Haze 主路径）

---

## 0. 问题总览与根因定位

1. **聊天页转场信号被内层 `NavHost` 截断**：`ChatHost.kt:192-208` 用内层 `"thread"` 的 `chatSettled`（恒为 `true`）覆写了外层 `LocalPageTransitionSettled`；同时 `HapiOverlayScaffold.kt:149-152` 读取内层 `LocalViewModelStoreOwner.current`，导致 `isCurrentPage` 恒为 `false`。结果聊天页转场底板、`TopBarCapsule` 玻璃挂起（20dp Haze + 7dp AGSL）、底部状态胶囊宽度 `snap` 全部静默失效，进场全程透字，顶栏就位瞬间把下层列表顶部两行横向切碎。
2. **外层转场首帧滞后 1 帧**：`Navigation.kt:1079-1091` 的 `PageTransitionProvider` 在 `LaunchedEffect` 中才将 `settled` 置为 `false`，转场第 1 帧组合时全局仍为 `true`。
3. **返回转场视差方向写反且底板层级错位**：`NavTransitions.kt:48-58` 中返回时上层退场聊天页只向右退 22% 屏宽，下层目标列表页从 `-100%` 滑入；同时 `HapiOverlayScaffold.kt:152-164` 仅让 `isCurrentPage`（下层列表页）铺底板，无法遮挡处于 z-index 上层的透明聊天页，导致聊天正文直接叠在列表文字上撞字，并在 22% 处硬切消失。
4. **进聊天页 200ms–400ms 白屏后单帧硬弹**：`MessageWindowStores.kt:47-48` 的 `peek` 为 `suspend` 函数，且内存未缓存最近算好的 `ChatUiState`，重进会话时 `ChatViewModel` 必须从空态异步开窗重建；同时 `ChatTranscript.kt:564, 949, 961` 的 `tailSettled` 先将列表隐藏为 `alpha = 0f` 盖骨架，等二次测量滚底后单帧硬切到 `1f`。
5. **首页列表轻滑跳帧**：`SessionListScreen.kt:590, 994, 1692, 2580, 2761` 在滚动期间每帧通过双 `onGloballyPositioned` 写入 `mutableStateMapOf` 与 `mutableStateOf` 触发无效重组；`HapiBackdrop.kt:328` 的 `LocalHapiLight` 使用 `staticCompositionLocalOf`，整分钟更新触发整树重组。

---

## 1. 详细修改清单（共 5 组，10 个文件）

### 1.1 打通 `ChatHost` 与 `HapiOverlayScaffold` 的转场信号（解决进场透字、顶部拉花、状态胶囊闪白）

1. **`Navigation.kt`（第 1079–1095 行）**
   - 将 `var settled by remember { mutableStateOf(true) }` 改为：
     `var settled by remember(entry?.id, window.startedAt) { mutableStateOf(window.startedAt == 0L) }`
   - 确保转场第 1 帧组合时 `LocalPageTransitionSettled` 立即为 `false`。
   - 新增 `LocalOwnNavEntryId`（或继续保留 `LocalCurrentNavEntryId` 并由 `HapiOverlayScaffold.kt` 补充 `LocalHostNavEntryId`），在顶层 `NavHost` 的每个 `composable` 出口处提供该顶层路由的 `entry.id`，避免被子 `NavHost` 的 `LocalViewModelStoreOwner` 覆盖。

2. **`feature/chat/ChatHost.kt`（第 192–209 行）**
   - 合并外层与内层转场状态，禁止直接覆盖：
     ```kotlin
     val outerSettled = LocalPageTransitionSettled.current
     CompositionLocalProvider(LocalPageTransitionSettled provides (outerSettled && chatSettled)) { ... }
     ```

3. **`ui/components/HapiOverlayScaffold.kt`（第 64、149–165 行）**
   - 区分“外层路由当前页”与“内层子路由”。在 `HapiOverlayScaffold` 中优先读取外层顶层路由提供的 `LocalHostNavEntryId`（无则回退 `LocalViewModelStoreOwner.current as? NavBackStackEntry`），确保 `ChatScreen` 内的 `isCurrentPage` 在聊天页为当前目的地的整个生命周期内准确为 `true`。

### 1.2 修正返回转场方向与上层页遮挡（解决返回撞字与 22% 处硬消失）

1. **`ui/navigation/NavTransitions.kt`（第 48–58 行）**
   - 修正 `hapiPopEnter` 与 `hapiPopExit` 的视差方向：
     - `hapiPopEnter`（下层列表页归位）：`initialOffsetX = { -(it * PAGE_PARALLAX_RETREAT).toInt() }`，时长 `Motion.Standard`（240ms），缓动 `Motion.Effects`。
     - `hapiPopExit`（上层聊天页退场）：`targetOffsetX = { it }`，时长 `Motion.Standard`（240ms），缓动 `Motion.Effects`。
   - 同步将 `Navigation.kt:1135` 返回窗口 `baseMs` 从 `220L` 调整为 `260L`（覆盖 240ms + 1 帧余量）。

2. **`ui/components/HapiOverlayScaffold.kt`（第 162–165 行）**
   - 读取 `val isPop = LocalPageTransitionIsPop.current`。
   - 推入（`!isPop`）时由新页（`isCurrentPage`）铺不透明过渡底板；返回（`isPop`）时由位于 z-index 上层的退场页（`!isCurrentPage`）铺不透明过渡底板，下层归位页不铺：
     ```kotlin
     val showVeil = transitionRunning && if (isPop) !isCurrentPage else isCurrentPage
     val veilAlpha = if (showVeil) 1f else 0f
     ```

3. **`ui/navigation/SessionSharedTransition.kt`（第 54 行）**
   - 将残留的 `boundsTransform = { _, _ -> Motion.Springs.gentle() }` 改为 `tween(durationMillis = Motion.Page, easing = Motion.Effects)`，与页面转场时长对齐。

### 1.3 消灭进聊天页 200ms–400ms 白屏硬弹与状态胶囊突变

1. **`core/data/src/main/kotlin/app/hapi/data/store/MessageWindowStores.kt`（第 25、47–48 行）**
   - 将 `stores` 从 `HashMap` 改为 `java.util.concurrent.ConcurrentHashMap<String, MessageWindowStore>()`（写路径 `open`、`clear` 仍保留 `mutex` 锁保护）。
   - 新增非挂起方法：
     ```kotlin
     fun peekNow(sessionId: String): MessageWindowStore? = stores[sessionId]
     ```

2. **`di/HubGraph.kt` 与 `feature/chat/ChatViewModel.kt`（第 593、808–829、1008–1027、3235–3255 行）**
   - 在 `HubGraph` 中新增轻量级内存 LRU 快照缓存 `ChatUiSnapshotCache`（容量 4 条），缓存最近离开或刚渲染过的 `(ChatUiState, MarkdownRenderCache)`。
   - `ChatViewModel` 在每次产出有效非空 `ChatUiState` 时更新该缓存；构造 `ChatViewModel` 时：
     - `windowStore` 初始值直接使用 `MutableStateFlow(messageWindows.peekNow(sessionId))`。
     - `uiState` 的 `stateIn` 初始值优先读取 `ChatUiSnapshotCache.get(sessionId)`（命中即首帧自带完整消息、副标题、上下文百分比，跳过 `isInitialLoading = true`）；同步复用缓存的 `MarkdownRenderCache`。
     - 未命中缓存时调用 `initialState()`，并在 `initialState()` 中同步计算 `subtitle`（复用 `buildHeader` 从 `sessionStore` 与 `machineStore` 拼接 Flavor 与机器名），避免顶栏副标题首帧为空。
   - 在 `HomeScreen.kt` 点击会话行进入聊天前，在后台协程触发一次 `hubGraph.messageWindows.open(sessionId)` 预热冷会话快照，与 300ms 页面推入并行执行。

3. **`feature/chat/ChatTranscript.kt`（第 564、712–748、949、961 行）**
   - 当首帧 `rows.isNotEmpty()` 且 `readingState.followsTail` 为 `true` 时，首帧直接将 `tailSettled` 初始化为 `true`，并通过 `rememberLazyListState(initialFirstVisibleItemIndex = rows.size)` 预置在底部，跳过先透明布局在顶部再二次 `scrollToItem` 重测的空窗期。
   - 若因内容高度未定仍需等待落位校正，落位后的显示过渡改为 `animateFloatAsState(if (tailSettled) 1f else 0f, tween(Motion.Quick))`（仅在转场结束后启用），替代单帧硬跳。

4. **`feature/chat/ChatStatusLine.kt`（第 184–200 行）**
   - 锁死状态胶囊内层 `Row` 的最小高度（如 `heightIn(min = 32.dp)`），避免右侧 `ContextUsageButton` 首次挂载时撑高胶囊产生垂直跳动。

### 1.4 消除首页轻滑跳帧与整分钟全树重组

1. **`feature/sessions/SessionListScreen.kt`（第 590、994、1692、2580、2761 行）**
   - 将 `val rowBoundsById = remember { mutableStateMapOf<String, Rect>() }` 改为普通可变集合 `remember { HashMap<String, Rect>() }`，消除滚动时每帧写 SnapshotStateMap 引发的快照失效。
   - 在 `SessionRow` 内部，将 `var rowBounds by remember { mutableStateOf(Rect.Zero) }` 改为普通引用容器（如 `remember { BoundsHolder() }`），并删掉第 2761 行重复的 `onGloballyPositioned`，统一由外层 `sessionRowAnimation` 回调写入坐标。

2. **`ui/theme/HapiBackdrop.kt`（第 328 行）**
   - 将 `val LocalHapiLight = staticCompositionLocalOf { ... }` 改为 `compositionLocalOf { ... }`，确保每分钟昼夜光源位置更新时，仅重绘消费光源的玻璃沿口节点，不触发 `HapiTheme` 整棵页面树重组。

---

## 2. 验收标准（修改后自查与真机录屏核对）

1. **编译与单测**：执行 `./gradlew :app:compileDebugKotlin :core:data:testDebugUnitTest`，保证零编译错误、既有存储与管线单测全绿。
2. **进聊天页（Android 16+ 主路径）**：
   - 第 1 帧起不透出下层会话列表，顶栏胶囊与底部状态胶囊在位移期间挂起模糊与折射，列表顶部两行文字零横向切片拉花。
   - 重进已打开过的会话时，第 1 帧即显示副标题、上下文剩余百分比与末屏消息随页面滑入，无 200ms–400ms 白屏硬弹。
3. **返回会话列表**：
   - 聊天页带完整实底从左向右 100% 滑出屏幕，会话列表从左侧 22% 视差归位，全程无双层文字叠压撞字，无半路硬切消失。
4. **首页轻滑流畅度**：
   - 连续上下轻滑会话列表，无每秒或每分钟周期性跳帧卡顿。
