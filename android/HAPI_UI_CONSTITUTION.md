# HAPI Android 视觉与交互宪法（唯一真相源）

版本：v0.30.7-local | 适用范围：`android/app/src/main/kotlin/app/hapi/companion/`
自动化门禁：`android/app/src/test/kotlin/app/hapi/companion/ui/UiArchitectureTest.kt`（随 `:app:testDebugUnitTest` 执行）

---

## 一、 6 大统一维度规范

### 1. 页面骨架与安全区
- 所有顶层页与会话内详情子页（含 `ChatHost` 工具详情）统一使用 `HapiOverlayScaffold(floatingTopBar = true)` + `HapiFloatingTopBar`。
- 滚动容器必须穿透悬浮顶栏（列表通过 `contentPadding` 让出顶栏高度，禁止外层 `Modifier.padding` 硬切）；每个页面有且仅有唯一一个 `.hapiPageHazeSource()`。
- 悬浮顶栏遮罩按实际 `barHeight + 28.dp` 动态铺纯垂直渐变（深色顶边 0.92 → 胶囊带 0.72 → 羽化至 0，零全宽离屏模糊以稳住 120Hz 帧率）；聊天页底栏镜像铺底部羽化渐变，顶部吉祥物背后叠加无边框径向柔光防正文透字。
- 配对流程页（`PairingScreen`、`QrScanScreen`、`ManualEntryScreen`）根容器保持 `Color.Transparent`，透出根层天光画布。

### 2. 材质与光影分层（4 档隔离）
- **Level 0 根层天光画布**：仅由 `HapiTheme` 挂载唯一一张 `HapiBackdrop()`。深浅模式独立天色表，文字与背景对比度不低于 4.5:1。
- **Level 1 内容卡面**：普通卡片、设置分组、聊天气泡、列表项走 `PlainSurface`、`hapiCardColor`、`hapiCardBorder`、`hapiCardLift`；会话行、递话卡与子会话通知等需要轻玻璃质感的卡面走 `Modifier.hapiLightGlassCard`（复用 `rememberLitRim` 随 `LocalHapiLight` 计算受光边薄雾、背光边内阴影、0.5dp 受光沿口与颗粒）。**严禁接 Haze 实时模糊与 AGSL 折射**。
- **Level 2 悬浮交互玻璃**：仅限顶栏胶囊、输入条、底部状态胶囊、归档恢复胶囊（`InactiveSessionBar`）与首页归档胶囊。统一走 `HapiGlassBackdrop` / `Modifier.hapiLiquidGlass`，常驻模糊半径上限 `12.dp`，受光沿口跟随 `LocalHapiLight`。
- **Level 3 模态与全屏浮层**：底部面板、对话框、下拉菜单统一经 `HapiOverlayHost` 同窗口渲染；全屏沉浸查看器统一走 `HapiFullscreenOverlay`。

### 3. 配色与排版规范
- 业务代码严禁硬编码 `Color(0x...)`，图表多系列色板与待定占位色统一取自 `MaterialTheme.hapi.chartSeries` / `statusPendingPlaceholder`。
- 字阶与字重统一取自 `MaterialTheme.typography.*` 与 `HapiTypography.*`；动态跳动数字（百分比、延迟、用量、时间戳）与路径代码统一使用等宽字体 `HapiTypography.mono` / `HapiTypography.monoLabel()`。

### 4. 动效语言与转场（4 类角色 + 3 条光学铁律）
- **跨页层级（Push / Pop）**：顶层 `NavHost` + `NavTransitions.kt`（`Motion.PageEasing`，300ms 进 / 240ms 退，下层退让 22% 并压暗 10%，上层由 `HapiOverlayScaffold` 统一铺同源底板与左缘 16dp 柔影）。底板上板须首帧同步零延迟（`showVeil` 为真直接短路输出 `1f`，退场页按 `!isCurrentPage && isPop` 立即锁死至销毁）；推入结束后底板额外驻留 `80ms` 确保底层旧页销毁，随后以 `90ms`（`Motion.Micro`）平滑淡出，玻璃模糊与折射落位后以 `160ms`（`Motion.Quick`）渐入；返回（Pop）阶段外层不再施加墙钟窗口挂起首页玻璃，转场状态通过 `derivedStateOf` 同步绑定 `AnimatedVisibilityScope.transition` 真实帧状态，严禁使用 `produceState` 异步延迟或墙钟 `delay(340L)`。
- **顶中共享原点展开/收起（`thread ↔ turns` 容器展开）**：聊天页点击顶部居中吉祥物进入二级过程总览页（`turns`）时，允许在 `NavTransitions.kt` 中使用以顶栏居中吉祥物为变换原点（`TransformOrigin(0.5f, 0.08f)`）的 GPU 合成等比缩放 + 轻位移 + 淡入展开动画（进场 `Motion.Page` 300ms / 收起 `Motion.Standard` 240ms，遵循 `LocalAmbientMotion` 与系统减弱动效），并配合二级页 64dp 吉祥物舞台的平滑放大落位；二级至三级及工具详情下钻（`turns → turn/{turnId} → tool/{id}`）仍保持标准横推转场。
- **同页切换（In-Page Switch）**：设置一二级切换、Tab 切换统一走 `HapiTabContent` 或 `Crossfade`（轻位移交叉淡化，严禁铺纯色或 `HapiBackdrop()` 底板）。
- **原位浮层（Overlay）**：全部收进 `HapiOverlayHost`（`HapiModalBottomSheet` / `HapiAlertDialog` / `HapiDropdownMenu`）与 `HapiFullscreenOverlay`（入场 0.92–0.94 缩放至 1.0，退场 150ms 收尾）。
- **控件微交互（Micro）**：按压统一 0.97 缩放 + 8% 覆膜（`hapiPressScale`），开关/滑块/FAB 走 `Motion.Springs.snappy()`，容器尺寸渐变统一使用 `Motion.Springs.smooth()`。
- **三条光学铁律**：亮度恒定律（挂起折射不改罩色亮度，开启 Haze 时禁止底层重复叠 `background(fill)` 造成深色双层罩色跳变）、底板唯一律（业务层零 `HapiBackdrop()`）、就绪放行律（聊天页预估底栏初始高度防二次跳底，落底后走 180ms 微上浮 12dp + 淡入；仅超过 `250ms` 未落底才显骨架）。

### 5. 控件与反馈体系
- 业务层禁用原生 M3 交互控件、选择控件与容器，统一映射如下：
  - 开关 / 滑块 / 悬浮球 → `HapiSwitch`、`HapiSwitchRow`、`HapiSlider`、`HapiNewFab`
  - 选择控件（Level 1，零模糊零折射） → `HapiCheckbox`、`HapiRadioButton`（单 Canvas 零重组绘制，走 `Motion.Springs.snappy()`）、`HapiFilterChip`、`HapiAssistChip`（32dp 视觉胶囊 + 48dp 触控热区，接入 `hapiPressScale`）
  - 按钮 / 表面卡片 → `HapiPrimaryButton`、`HapiSecondaryButton`、`HapiTextButton`、`PlainSurface`
  - 弹窗 / 菜单 / 查看器 / 提示条 → `HapiModalBottomSheet`、`HapiAlertDialog`、`HapiDropdownMenu`（配 `rememberHapiMenuAnchor()`）、`HapiFullscreenOverlay`、`HapiSnackbarHost`
- 页面内操作反馈优先走液态玻璃 `HapiSnackbarHost`，禁止新增系统灰框 `Toast.makeText`；调试工具仅限 `BuildConfig.DEBUG` 下挂载于「设置 → 关于」底部。

### 6. 状态与数据稳定性
- **防空窗与防缩窗闪断**：长会话尾部同步或窗口重置期间持有已有非空快照（`stickyRows`），直到新尾部完整落地再切换；列表重连/刷新未落定期间保留上一次有效归档计数（`stickyArchivedCount`），防止归档胶囊瞬灭。
- **无障碍与防误触**：120Hz 帧率预算 8.33ms（滚动期禁写坐标状态触发重组）；可点击行最小触控高度 `48.dp`；整行合并读屏语义（`clearAndSetSemantics`）；长按快捷菜单松手默认保留防高危误触。

---

## 二、 自动化架构门禁清单（`UiArchitectureTest.kt`，共 13 条红线）

1. `Navigation.kt` 所有顶层 `composable(` 路由必须包裹 `WithNavTransitionState(`。
2. `feature/` 禁止手写 `slideInHorizontally(` 与 `slideOutHorizontally(`。
3. `feature/` 禁止直调原生 `ModalBottomSheet(`、`AlertDialog(`、`DropdownMenu(`、`Dialog(`、`Popup(`。
4. `feature/` 禁止直接调用 `HapiBackdrop(`。
5. `feature/` 除 `ChatHost.kt` 子路由宿主外，禁止覆写 `LocalPageTransitionSettled provides`。
6. `feature/` 禁止直调原生交互控件 `Switch(`、`Slider(`、`Button(`、`OutlinedButton(`、`TextButton(`。
7. `feature/` 禁止直调原生 `Scaffold(`、`TopAppBar(`、`CenterAlignedTopAppBar(`（全仓零例外，统一用 `HapiOverlayScaffold` + `HapiFloatingTopBar`）。
8. `feature/` 禁止直接调用 `hazeEffect(`（模糊统一收口在 `ui/theme/` 与 `ui/components/`）。
9. `feature/` 禁止直调原生 `FloatingActionButton(` 与 `ExtendedFloatingActionButton(`（统一用 `HapiNewFab`）。
10. `feature/` 禁止直调原生 `Surface(` 与 `Card(` / `ElevatedCard(` / `OutlinedCard(`（统一用 `PlainSurface`）。
11. `feature/` 禁止传参 `blurRadius > 12.dp`，且 `ChatHost.kt` 禁止手写 `delay(340L)` 墙钟转场。
12. `feature/` 除无页面宿主上下文的底层兜底白名单外，禁止新增 `Toast.makeText(`（统一走 `HapiSnackbarHost`）。
13. `feature/` 禁止直调原生选择控件 `Checkbox(`、`RadioButton(`、`FilterChip(`、`AssistChip(`、`InputChip(`、`SuggestionChip(`（统一用 `HapiCheckbox`、`HapiRadioButton`、`HapiFilterChip`、`HapiAssistChip`）。
