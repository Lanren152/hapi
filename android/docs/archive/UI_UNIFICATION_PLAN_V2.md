# HAPI Android 全维度视觉与交互统一施工计划（V2）

日期：2026-12-15
工作区：`C:/hapi-pub`（Android 模块：`C:/hapi-pub/android`）
源码基准路径（下文简写为 `src/`）：`android/app/src/main/kotlin/app/hapi/companion/`
测试基准路径：`android/app/src/test/kotlin/app/hapi/companion/`
长期唯一规范：`android/HAPI_UI_CONSTITUTION.md`

> 生命周期说明：本文档为一次性施工任务单。Batch A、Batch B、Batch C 全部验收通过并同步更新 `HAPI_UI_CONSTITUTION.md` 后，请将本文件移入 `android/docs/archive/` 归档。

---

## 一、 执行约束（硬性纪律）

1. 严格按 Batch A -> Batch B -> Batch C 顺序执行，每个 Batch 改完必须先跑通对应验证命令，再进入下一批。
2. 禁止修改网络协议与后端接口；涉及 ViewModel 的改动仅限防空窗闪断与归档计数保底，不得改变业务数据语义。
3. 替换任何原生组件或容器时，必须完整保留原有的 `testTag`、读屏 `semantics`（`clearAndSetSemantics` / `contentDescription` / `role`）、点击回调、禁用态与返回键处理。
4. 若某条编译、单测或装机命令未执行或超时，必须在汇报中明确标注“未验证”，禁止含糊表述。

---

## 二、 Batch A：P0 状态稳定性、页面骨架与模糊采样收口

目标：修复真机录屏已实锤的 2 处状态瞬断 Bug，消除会话内子页与顶层页的骨架分裂，补齐 6 个页面的悬浮顶栏采样源与穿透滚动。

### A.1 修复长会话进场二次闪空跳变
- 涉及文件：`src/feature/chat/ChatViewModel.kt`、`src/feature/chat/ChatTranscript.kt`
- 现状问题：热进长会话时首帧命中 `ChatUiSnapshotCache` 展示旧快照，随后 `viewModel.start()` 触发 `messageWindows.open(sessionId).activate()` 异步拉取最新尾部；窗口重整期间会短暂吐出少量旧行组成的中间态，绕过 `ChatTranscript.kt:552` 仅判 `rawRows.isEmpty()` 的 `stickyRows` 兜底，导致画面先显示正文、0.3 秒后清空大半屏并闪出加载更早消息、再跳回最新尾部。
- 改造要求：
  - 在 `ChatViewModel.kt`（约第 830-845 行）或 `ChatTranscript.kt`（约第 545-560 行）增加尾部同步期防缩窗保护：当 `state.isSyncingTail` 或 `state.requiresLatestReset` 为真且上一帧已有非空 `stickyRows` 时，如果新 `rawRows` 明显缩水或处于重置过渡态，继续持有 `stickyRows` 直到同步落地再一次性提交新列表。
  - 若 `state.requiresLatestReset` 为真且尚未完成首次落底，保持 `ChatSkeleton` 占位，不提前暴露旧历史。

### A.2 修复返回首页后「已归档」胶囊凭空收缩消失
- 涉及文件：`src/feature/sessions/SessionListScreen.kt`（约第 389、478-479、1035-1052 行）、`src/feature/sessions/SessionListViewModel.kt`（约第 1254 行）
- 现状问题：从聊天页或设置页返回首页时，`DisposableEffect` 重新触发 `viewModel.start()` 或列表刷新，`archivedTotalCount` 或 `hideArchived` 出现短暂抖动，驱动 `AnimatedVisibility(visible = archivedShown)` 自动水平收缩退场。
- 改造要求：
  - 在 `SessionListViewModel.kt` 或 `SessionListScreen.kt` 核查返回首页瞬间的 `archivedTotalCount` 与 `chatDisplay.value.hideArchived` 初始化时序：在 `hasLoaded == false` 或 `isRefreshing == true` 期间，若上一次已确认存在归档计数（> 0），禁止因空快照或过渡态把 `archivedCountNow` 瞬间归零。
  - 确保 `chatDisplay`（`DataStore` 流）收集初始值与持久化默认值口径一致，避免首帧 `false -> true` 或 `true -> false` 抖动。

### A.3 归档 / 不活跃会话恢复条升级为悬浮液态玻璃胶囊
- 涉及文件：`src/feature/chat/ChatScreen.kt`（约第 1123 行 `InactiveSessionBar`）
- 现状问题：`InactiveSessionBar` 目前是 `PlainSurface(color = Color.Transparent)`，灰字与「重新打开」按钮直接裸压在消息流上方，与下方 `ChatStatusLine`、`ChatComposer` 玻璃胶囊割裂。
- 改造要求：
  - 参照 `ChatStatusLine` 的玻璃胶囊规格，为 `InactiveSessionBar` 补齐水平外边距、`HapiGlassBackdrop`（`CircleShape` 或 `RoundedCornerShape(MaterialTheme.radii.card)`、`blurRadius = 12.dp`、`hazeState = LocalHapiPageHazeState.current`、`refract = true`），内容层保持最小 48dp 触控高度与清晰对比度。

### A.4 会话内部子页骨架升级并移除墙钟转场
- 涉及文件：`src/feature/chat/ChatHost.kt`（约第 205-235 行、第 295-320 行 `InspectionScaffold`）
- 现状问题：
  1. `InspectionScaffold`（工具详情、完整消息阅读器、工具组浏览器）直接调用原生 `Scaffold` 与 `CenterAlignedTopAppBar`，铺实底板且无悬浮玻璃顶栏。
  2. 子 `NavHost` 转场仍用 `delay((340L * scale).toLong())` 墙钟硬算 `chatSettled`，与顶层路由真实帧状态脱节。
- 改造要求：
  - 将 `InspectionScaffold` 重构为 `HapiOverlayScaffold(floatingTopBar = true)` + `HapiFloatingTopBar`，内容滚动容器挂载 `.hapiPageHazeSource()` 并用 `contentPadding` 穿透顶栏（含 `MessageReader` 的底栏与 `ToolGroupBrowser` / `ToolReader` 的 `LazyColumn`）。
  - 删除第 208-226 行手写的 `delay(340L * scale)` 墙钟逻辑；在子 `NavHost` 的 `composable(...)` 内直接绑定 `this.transition`（`transition.currentState == transition.targetState`）并与外层 `LocalPageTransitionSettled` 取交集，保持帧级同步。

### A.5 清理 `ChatScreen.kt` 外层冗余原生 `Scaffold`
- 涉及文件：`src/feature/chat/ChatScreen.kt`（约第 631-690 行）
- 现状问题：外层套了透明原生 `Scaffold` 仅用于承载 `HapiSnackbarHost`，内层又包了 `HapiOverlayScaffold`。
- 改造要求：删除外层原生 `Scaffold`，将 `HapiSnackbarHost(snackbarHostState, modifier = Modifier.padding(bottom = bottomClusterHeight))` 直接交给内层 `HapiOverlayScaffold(snackbarHost = ...)`，清理未使用的 `Scaffold` import。

### A.6 补齐 6 个悬浮顶栏页面的采样源与内容穿透滚动
- 涉及文件：
  1. `src/feature/schedule/ScheduleScreen.kt`（约第 988 行）
  2. `src/feature/scratchlist/ScratchlistScreen.kt`（约第 228 行）
  3. `src/feature/newsession/NewSessionScreen.kt`（约第 132 行）
  4. `src/feature/files/FilesScreen.kt`（约第 218 行）
  5. `src/feature/files/FileViewerScreen.kt`（约第 364 行）
  6. `src/feature/chat/AgentReplyDetails.kt`（约第 92 行）
  7. 附带：`src/feature/settings/SettingsScreen.kt`（约第 273 行 `DownloadedFilesPage`）与 `src/feature/settings/UsageScreen.kt`（约第 152 行）
- 改造要求：
  - 给前 6 个页面的主滚动容器挂载唯一 `.hapiPageHazeSource()`，让 `HapiFloatingTopBar` 获得真实背景模糊。
  - 将上述页面中把整页内容硬切下推的 `.padding(top = padding.calculateTopPadding())` 改为传递给列表 `contentPadding` 或滚动列顶部 `Spacer(Modifier.height(padding.calculateTopPadding()))`，确保滚动内容自然穿过悬浮顶栏背后（含静态页头如 Tab / 搜索栏的页面，保留 `staticHeader = true` 并在列表容器上挂采样源）。

### Batch A 验证命令
```bash
gradlew :app:compileDebugKotlin
```

---

## 三、 Batch B：材质、控件、反馈与排版清零

目标：清零全仓业务层原生 FAB、原生 Surface/Card、越界模糊传参、分裂的容器尺寸曲线与页面内系统灰框 Toast，统一配对页画布。

### B.1 替换 2 处原生 `FloatingActionButton` 为 `HapiNewFab`
- `src/feature/sessions/SessionListScreen.kt`（约第 1053 行）：首页右下角新建球改用 `HapiNewFab`（若需保留首页「主色实心球」视觉，可给 `HapiNewFab` 增加 `accent: Boolean = false` 参数，避免退回带不可关水波纹的原生 M3 `FloatingActionButton`），清理 `FloatingActionButton` import。
- `src/feature/scratchlist/ScratchlistScreen.kt`（约第 220 行）：草稿箱新建球改用 `HapiNewFab`，清理 `FloatingActionButton` import。

### B.2 替换 13 处业务层原生 `Surface` 与 `Card` 为 `PlainSurface`
- 原生 `Surface(`（8 处）：
  - `src/feature/scratchlist/ScratchlistScreen.kt`（第 363、591、616、693、703 行）
  - `src/feature/schedule/ScheduleScreen.kt`（第 3945 行）
  - `src/feature/chat/ModelErrorBanner.kt`（第 42 行）
  - `src/feature/chat/composer/ChatComposer.kt`（第 538 行）
- 原生 `Card(`（5 处）：
  - `src/feature/pairing/PairingScreen.kt`（第 137、160、184 行）
  - `src/feature/pairing/QrScanScreen.kt`（第 165、182 行）
- 配对三页画布透光（3 处）：
  - `src/feature/pairing/PairingScreen.kt:52`、`QrScanScreen.kt:142`、`ManualEntryScreen.kt:48`：将整页外层 `PlainSurface(color = MaterialTheme.colorScheme.surface)` 改为 `Color.Transparent`，让根层 `HapiBackdrop` 天光自然透出。

### B.3 统一模糊半径口径、容器缩放曲线与玻璃提示条动效
- 模糊半径口径对齐（5 处）：将 `SessionListScreen.kt:4098, 4176`、`ChatStatusLine.kt:242`、`ChatTranscript.kt:1159`、`QueuedMessagesBar.kt:126` 传入的 `blurRadius = 20.dp` 统一改为 `12.dp`，与宪法性能上限一致。
- 容器尺寸变化曲线统一（6 处）：将 `UsageScreen.kt:420`、`SessionListScreen.kt:4063`、`ChatStatusLine.kt:278`、`ChatComposer.kt:306`、`AgentTextBlockView.kt:132`、`CodexReviewBlockView.kt:69` 的 `animateContentSize(...)` 统一收口为 `Motion.Springs.smooth<IntSize>()`。
- 玻璃提示条动效增强（1 处）：`src/ui/components/HapiSnackbarHost.kt` 内部为单条提示内容补上入场轻微上浮（`8.dp -> 0.dp`）与透明度过渡（尊重 `ValueAnimator.areAnimatorsEnabled()`）。

### B.4 收口业务层系统 `Toast.makeText` 与图表硬编码色值
- 页面内可触达 `SnackbarHostState` 的 `Toast.makeText` 优先切到 `HapiSnackbarHost`（重点收口 `Navigation.kt:566, 573, 784, 791`、`LocalStoragePage.kt:260`、`ScheduleScreen.kt:729, 5051`、`ChatTranscript.kt:927, 930`、`GeneratedMediaViews.kt`、`GeneratedImageBlockView.kt`、`OpenUiView.kt`、`RichBlockView.kt`）；无页面宿主上下文的底层兜底（如 `MainActivity.kt:286`、`PrivacyPolicyLink.kt:22`、`ChatLinkHandler.kt:96`）允许保留并登记门禁白名单。
- 将 `src/feature/chat/blocks/OpenUiView.kt:1212` 与 `src/feature/chat/blocks/RichBlockView.kt:189-198` 的 9 处硬编码 `Color(0x...)` 收口至 `ui/theme/HapiColors.kt`（或 `HapiExtendedColors` 图表色板）。

### B.5 排版字号与等宽数字渐进对齐（低风险项）
- 将 `FilesScreen.kt`、`FileViewerScreen.kt`、`ScheduleScreen.kt`、`FilePreview.kt`、`SessionListScreen.kt:3055`、`ScratchlistScreen.kt:627` 中的硬编码 `fontSize = xx.sp` 替换为对应 `MaterialTheme.typography.*` 或 `HapiTypography.*` token；动态数字与代码标签统一走 `HapiTypography.mono` / `HapiTypography.monoLabel()`。
- 注：原生选择控件（`Checkbox` 13 处、`FilterChip` 10 处、`RadioButton` 3 处、`AssistChip` 1 处）列为 P1 后续演进项，待设计 `HapiChip` / `HapiCheckMark` 后单独收口，本批次不强行改动。

### Batch B 验证命令
```bash
gradlew :app:compileDebugKotlin
```

---

## 四、 Batch C：12 条架构门禁升级、宪法定稿与归档

目标：把 6 个维度的可机检红线全部锁进单元测试，反写最终定稿宪法，并归档本施工单。

### C.1 将门禁单测升级并重命名为 `UiArchitectureTest.kt`（12 条红线）
- 操作：将 `android/app/src/test/kotlin/app/hapi/companion/ui/AnimationArchitectureTest.kt` 重命名为 `UiArchitectureTest.kt`（同步改类名）。
- 保留原有 8 条红线，并做如下升级与扩编：
  - **收紧第 7 条（页面级原生 Scaffold）**：将 `ChatHost.kt`、`ChatScreen.kt` 移出白名单，仅保留 `ChatSearchSheet.kt`（或连同搜索页一并收口后清空全部白名单）。
  - **新增第 9 条**：`featureLayerForbidsRawMaterialFabs`，禁止 `feature/` 出现 `\b(FloatingActionButton|ExtendedFloatingActionButton)\s*\(`。
  - **新增第 10 条**：`featureLayerForbidsRawMaterialSurfacesAndCards`，禁止 `feature/` 出现 `(?<![A-Za-z0-9_])(Surface|Card|ElevatedCard|OutlinedCard)\s*\(`。
  - **新增第 11 条**：`featureLayerEnforcesGlassBlurBudgetAndNoWallClockTransitions`，禁止 `feature/` 出现 `blurRadius\s*=\s*(1[3-9]|[2-9]\d+)\.dp`，禁止 `ChatHost.kt` 出现 `delay\s*\(\s*\(?340L` 墙钟转场。
  - **新增第 12 条**：`featureLayerRestrictsSystemToasts`，扫描 `feature/` 中的 `Toast\.makeText\s*\(`，仅允许明确登记的底层无宿主白名单文件（`ChatLinkHandler.kt` 等），禁止新增业务页 Toast。

### C.2 反写定稿 `android/HAPI_UI_CONSTITUTION.md`（控制在 150 行以内）
- 按 6 个维度（页面骨架与安全区、材质与光影分层、配色与排版规范、动效语言与转场、控件与反馈体系、状态与数据稳定性）补齐最新定稿条款。
- 门禁索引更新为 `UiArchitectureTest.kt` 的全部 12 条红线。

### C.3 归档本施工计划
- 全部验证通过后，执行 `git mv android/UI_UNIFICATION_PLAN_V2.md android/docs/archive/UI_UNIFICATION_PLAN_V2.md`。

### Batch C 最终验证命令
```bash
gradlew :app:testDebugUnitTest --tests *UiArchitectureTest*
gradlew :app:testDebugUnitTest --tests *HapiDayLightTest* --tests *HapiPaletteContrastTest* --tests *HapiThemePaletteTest* --tests *HapiDarkBackdropTest*
gradlew :app:assembleDebug
```
若已连接真机（`33b94c99`）：
```bash
adb -s 33b94c99 install -r -d C:/hapi-pub/android/app/build/outputs/apk/debug/app-debug.apk
```

---

## 五、 最终真机验收清单

1. 长会话进入（如「视频剪辑 APP 制作」「知音 APP 开发」）：横条纹骨架平滑过渡至最新底部，无二次半屏闪空、无跳回旧上下文。
2. 从聊天页与设置页返回首页：右下角「已归档 · N 个」胶囊稳定常驻，不凭空收缩消失；右下角新建球按压无原生水波纹冲突。
3. 归档 / 不活跃会话底部的恢复提示条：呈现统一液态玻璃胶囊质感，与状态胶囊、输入条视觉一致。
4. 点开聊天内的工具详情、完整消息阅读器、工具组浏览器：顶部为悬浮液态玻璃顶栏，内容穿透滚动，无实底硬切边，进退场帧同步流畅。
5. 日程、草稿箱、新建会话、文件列表、文件查看器、回复详情 6 个页面：顶栏玻璃胶囊均具备真实背景模糊，滚动内容穿透顶栏。
6. `UiArchitectureTest` 12 条架构门禁单测全部绿灯通过。
