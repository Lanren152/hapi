# HAPI Android 视觉与交互宪法（唯一真相源）

版本：v0.30.7-local（V4.5+ 底座版） | 适用范围：`android/app/src/main/kotlin/app/hapi/companion/`
自动化门禁：`android/app/src/test/kotlin/app/hapi/companion/ui/UiArchitectureTest.kt`（随 `:app:testDebugUnitTest` 执行）

> 结构说明：第一章沉淀为可复用到其他软件与设计系统的**通用视觉与交互底座**；第二章记录 **HAPI 专属特例**；第三章为当前仓库的 **13 条自动化门禁**。

---

## 一、 跨项目通用视觉与交互底座

### 1. 页面骨架与穿透铁律
- **悬浮顶栏骨架**：所有顶层页与二级详情页统一使用 `HapiOverlayScaffold(floatingTopBar = true)` + `HapiFloatingTopBar`。
- **滚动穿透铁律**：滚动容器必须占满全屏并穿透悬浮顶栏（以及顶栏下方悬浮的液态玻璃页签/工具条），通过列表 `contentPadding` 让出顶部安全区与悬浮控件高度；**禁止外层 `Column` 用 `Modifier.padding(top = ...)` 一刀硬切**，导致内容滚不到玻璃背后。
- **页面透底铁律**：业务页根容器与列表分组头严禁铺不透明 `MaterialTheme.colorScheme.background` 盖死根层天光画布；每个页面有且仅有唯一一个 `.hapiPageHazeSource()`，且悬浮玻璃控件须置于 `hapiPageHazeSource()` 容器之外（兄弟叠层），避免自模糊。
- **120Hz 渐变遮罩**：悬浮顶栏遮罩按实际 `barHeight + 28.dp` 动态铺纯垂直渐变（深色顶边 `0.92` → 胶囊带 `0.72` → 羽化至 `0`），零全宽离屏模糊以守住 120Hz 帧率。

### 2. 材质与光影分层（4 档隔离）
- **Level 0 根层天光画布**：仅由根主题 `HapiTheme` 挂载唯一一张动态背景画布（`HapiBackdrop()`）。深浅模式独立天色表，正文与背景对比度不低于 `4.5:1`。
- **Level 1 内容卡面**：普通卡片、设置分组、列表分组卡与消息气泡走 `PlainSurface` + `hapiCardColor` / `hapiCardBorder` / `hapiCardLift`；需要轻玻璃质感的卡面统一走 `Modifier.hapiLightGlassCard`（复用 `rememberLitRim` 随主光源计算受光边薄雾、背光边内阴影、0.5dp 受光沿口与细微颗粒）。**严禁接 Haze 实时模糊与 AGSL 折射**。
- **Level 2 悬浮交互玻璃**：仅限顶栏胶囊、分段页签槽（`PillTabs`）、输入条、底部状态/操作胶囊等悬浮交互件。统一走 `HapiGlassBackdrop` / `Modifier.hapiLiquidGlass`，常驻模糊半径上限 `12.dp`，受光沿口跟随主光源。
- **Level 3 模态与全屏浮层**：底部面板、对话框、下拉菜单统一经 `HapiOverlayHost` 同窗口渲染；全屏沉浸查看器统一走 `HapiFullscreenOverlay`。
- **全屏浮层内的二次确认**：`HapiFullscreenOverlay` 是独立 Dialog 窗口，它内部的确认卡或选择面板必须画在同一个全屏 Dialog 里（同层 `Box` + `AnimatedVisibility` 遮罩与卡片，如 `ShareTargetPicker`），禁止调用主窗口 `HapiOverlayHost` 上的 `HapiAlertDialog` / `HapiModalBottomSheet`，否则会被全屏 Dialog 盖住。确认打开时背景内容 `clearAndSetSemantics {}`、焦点移到确认卡，返回键先收确认再关全屏层。

### 3. 配色、色彩插值与排版规范
- **零硬编码色值**：业务代码严禁硬编码 `Color(0x...)`，图表多系列色板与待定占位色统一取自主题语义令牌。
- **色彩插值铁律**：所有 `animateColorAsState` / 颜色过渡严禁与 `Color.Transparent`（透明黑 `0x00000000`）插值；浅色模式下白/浅色与透明黑插值会在中段发灰产生残影。未选中或隐去态必须使用**同色零透明度**（`targetColor.copy(alpha = 0f)`）。
- **字阶与等宽数字**：字阶与字重统一取自 `MaterialTheme.typography.*` 与 `HapiTypography.*`；动态跳动数字（百分比、延迟、用量、时间戳）与路径代码统一使用等宽字体 `HapiTypography.mono` / `HapiTypography.monoLabel()`。

### 4. 动效语言与 120Hz 性能边界
- **跨页层级（Push / Pop）**：顶层 `NavHost` + `NavTransitions.kt`（`Motion.PageEasing`，300ms 进 / 240ms 退，下层退让 22% 并压暗 10%，上层由 `HapiOverlayScaffold` 铺同源底板与左缘 16dp 柔影）。底板上板须首帧同步零延迟；推入结束后驻留 `80ms` 随后 `90ms` 淡出，玻璃模糊与折射落位后 `160ms` 渐入；转场状态通过 `derivedStateOf` 同步绑定 `AnimatedVisibilityScope.transition` 真实帧状态，严禁 `produceState` 异步延迟或墙钟 `delay(340L)`。
- **同页切换（In-Page Switch）**：一二级切换与 Tab 切换统一走 `HapiTabContent` 或 `Crossfade`（轻位移交叉淡化，严禁铺纯色或根层画布底板）。
- **原位浮层（Overlay）**：全部收进 `HapiOverlayHost` 与 `HapiFullscreenOverlay`（入场 0.92–0.94 缩放至 1.0，退场 150ms 收尾）。
- **控件微交互（Micro）**：
  - 按压反馈统一关闭 M3 默认灰水波（`indication = null`），接入 `hapiPressScale`（0.97 缩放 + 8% 覆膜，大块行使用 `HAPI_PRESS_SCALE_LARGE`）。
  - 开关/滑块/FAB 走 `Motion.Springs.snappy()`；容器尺寸渐变、双胶囊让位、折叠展开统一使用 `Motion.Springs.smooth()`。
  - **折叠箭头语法统一**：全站折叠箭头固定单张下箭头图标，以 `animateFloatAsState` 做 180° 弹簧旋转，禁止用 `if` 硬切上下两张图标或字符箭头。
  - **条件区块显隐**：搜索条、提示横幅、底部操作栏、详情展开区统一使用 `AnimatedVisibility`（`Motion.bannerEnter` / `Motion.bannerExit` 或垂直滑入淡入），禁止裸 `if` 一帧硬弹。
- **三条光学铁律**：亮度恒定律（挂起折射不改罩色亮度，开启 Haze 时禁止底层重复叠 `background(fill)`）、底板唯一律（业务层零 `HapiBackdrop()`）、就绪放行律（预估底栏初始高度防二次跳底，超过 `250ms` 未落底才显骨架）。
- **120Hz 绘制与计算边界**：帧率预算 `8.33ms`；高频绘制（天光、受光沿口、矢量微动效）须通过 `drawWithCache` 或缓存对象避免每帧重建画笔与路径；滚动期禁写坐标状态触发重组；长文本与 Markdown 分片等重计算须移出主线程首帧。

### 5. 控件形态与反馈体系
- **页签形态收口**：全站分段页签统一使用 `PillTabs`（第二档液态玻璃轨道，纸张家族退回实色轨道），禁止各业务页自造非标 TabBar。
- **业务层禁用原生 M3 交互/选择控件与容器**，统一映射如下：
  - 开关 / 滑块 / 悬浮球 → `HapiSwitch`、`HapiSwitchRow`、`HapiSlider`、`HapiNewFab`
  - 选择控件（Level 1，零模糊零折射） → `HapiCheckbox`、`HapiRadioButton`（单 Canvas 零重组绘制）、`HapiFilterChip`、`HapiAssistChip`（32dp 视觉胶囊 + 48dp 触控热区，接入 `hapiPressScale`）
  - 按钮 / 表面卡片 → `HapiPrimaryButton`、`HapiSecondaryButton`、`HapiTextButton`、`PlainSurface`
  - 弹窗 / 菜单 / 查看器 / 提示条 → `HapiModalBottomSheet`、`HapiAlertDialog`、`HapiDropdownMenu`（配 `rememberHapiMenuAnchor()`）、`HapiFullscreenOverlay`、`HapiSnackbarHost`
- **页内反馈收口**：操作反馈统一走液态玻璃 `HapiSnackbarHost`，禁止业务页新增系统灰框 `Toast.makeText`。

### 6. 状态稳定性与无障碍底线
- **防空窗与防缩窗闪断**：异步刷新或窗口重置期间持有已有非空快照（如 `stickyRows`、`stickyArchivedCount`），直到新数据完整落地再切换。
- **无障碍与防误触**：可点击行与胶囊最小触控高度 `48.dp`；整行合并读屏语义（`clearAndSetSemantics`）；长按快捷菜单松手默认保留防高危误触。

---

## 二、 HAPI 专属视觉与业务特例

1. **顶中共享原点展开/收起（`thread ↔ turns`）**：聊天页点击顶部居中吉祥物进入二级过程总览页（`turns`）时，允许在 `NavTransitions.kt` 中使用以顶栏居中吉祥物为变换原点（`TransformOrigin(0.5f, 0.08f)`）的 GPU 合成等比缩放 + 轻位移 + 淡入展开动画（进场 `Motion.Page` 300ms / 收起 `Motion.Standard` 240ms，遵循 `LocalAmbientMotion` 与系统减弱动效），配合二级页 64dp 吉祥物舞台平滑放大落位；二级至三级及工具详情下钻（`turns → turn/{turnId} → tool/{id}`）仍保持标准横推转场。
2. **聊天页底栏镜像遮罩与吉祥物柔光**：聊天页底栏镜像铺底部羽化渐变，顶部吉祥物背后叠加无边框径向柔光防正文透字；配对流程页（`PairingScreen`、`QrScanScreen`、`ManualEntryScreen`）根容器保持 `Color.Transparent` 透出根层天光。
3. **调试入口边界**：调试工具仅限 `BuildConfig.DEBUG` 下挂载于「设置 → 关于」底部，正式外观项与天光控制归入「设置 → 外观」。
4. **叠卡与回执册页码**（2026-12-30）：图片堆叠与子会话回执册都按时间从旧到新排列，最新一张为 `N / N`；多图正面卡右上角用 `HapiPageFractionBadge` 小徽标，回执册右侧用 `HapiPageFractionFolio` 大号分子 + 小号分母，统一等宽数字 `tabular()`。单张图片不显示徽标，徽标不进读屏语义树（张数由外层统一播报）；连续两条以上终态回执或无附件同级窗口消息才合成回执册，等待授权、未知格式与带附件消息保持整宽卡片。

---

## 三、 自动化架构门禁清单（`UiArchitectureTest.kt`，共 13 条红线）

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
