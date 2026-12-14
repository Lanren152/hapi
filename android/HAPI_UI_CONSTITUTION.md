# HAPI Android 视觉与交互宪法（唯一真相源）

版本：v0.30.7-local | 适用范围：`android/app/src/main/kotlin/app/hapi/companion/`
自动化门禁：`android/app/src/test/kotlin/app/hapi/companion/ui/AnimationArchitectureTest.kt`（随 `:app:testDebugUnitTest` 执行）

---

## 一、 4 档材质与玻璃分层

1. **根层天光画布（Level 0）**：仅由 `HapiTheme` 挂载唯一一张 `HapiBackdrop()`。深浅模式独立天色表，禁止通过反向色温中和背景；文字与背景对比度不低于 4.5:1。
2. **内容卡面（Level 1）**：普通卡片、设置分组、聊天气泡、列表项一律使用 `PlainSurface`、`hapiCardColor`、`hapiCardBorder`、`hapiCardLift`。**严禁接 Haze 实时模糊与 AGSL 折射**。
3. **悬浮交互玻璃（Level 2）**：仅限顶栏胶囊（`HapiFloatingTopBar`）、输入条、底部状态胶囊。统一走 `HapiGlassBackdrop` / `Modifier.hapiLiquidGlass`，常驻模糊半径上限 `12.dp`，受光沿口跟随 `LocalHapiLight`。
4. **模态与全屏浮层（Level 3）**：底部面板、对话框、下拉菜单统一经 `HapiOverlayHost` 同窗口渲染；全屏沉浸查看器统一走 `HapiFullscreenOverlay`。

---

## 二、 4 类动效角色与 3 条光学铁律

### 动效角色（不设第五种例外）
- **跨页层级（Push / Pop）**：顶层 `NavHost` + `NavTransitions.kt`。快起长缓停 `Motion.PageEasing`，300ms 进 / 240ms 退；下层退让 22% 并压暗 14%；上层由 `HapiOverlayScaffold` 统一铺同源底板及左缘 16dp 柔影。
- **同页切换（In-Page Switch）**：设置一二级切换、Tab 切换、加载态切换统一使用 `HapiTabContent` 或 `Crossfade`。轻位移交叉淡化（旧内容 150ms 快退，新内容 240ms 淡入），**严禁铺纯色或 `HapiBackdrop()` 底板**。
- **原位浮层（Overlay）**：全部收进 `HapiOverlayHost`（`HapiModalBottomSheet` / `HapiAlertDialog` / `HapiDropdownMenu`）与 `HapiFullscreenOverlay`。入场 0.92–0.94 缩放至 1.0，退场 150ms 收尾。
- **控件微交互（Micro）**：按钮按压 0.97 缩放 + 8% 覆膜（`hapiPressScale`），开关（`HapiSwitch`）与滑块（`HapiSlider`）走 `Motion.Springs.snappy()`，零布局重组。

### 三条光学铁律
1. **亮度恒定律**：挂起或恢复 Haze / AGSL 时仅改变背后模糊清晰度，严禁改变胶囊本身的罩色透明度与亮度（`if (refract)` 统一系数）。
2. **底板唯一律**：跨页转场底板仅允许由 `HapiOverlayScaffold` 统一铺设，业务页禁止私画 `HapiBackdrop()` 或纯色遮罩。
3. **就绪放行律**：带复杂列表与滚动锚点的页面（如 `ChatTranscript`）在视口真正落底前保持占位骨架，禁止提前暴露未落位的旧上下文。

---

## 三、 页面骨架与控件规范

1. **页面骨架**：所有顶层业务页必须使用 `HapiOverlayScaffold`，内容区穿透悬浮顶栏（列表传 `contentPadding` 避让，禁止外层 `Modifier.padding` 硬切）；每页只登记唯一 `hapiPageHazeSource()`。
2. **标准组件映射（业务层禁调原生 M3）**：
   - 开关 / 滑块 → `HapiSwitch`、`HapiSwitchRow`、`HapiSlider`
   - 按钮 → `HapiPrimaryButton`、`HapiSecondaryButton`、`HapiTextButton`
   - 弹窗 / 菜单 / 查看器 → `HapiModalBottomSheet`、`HapiAlertDialog`、`HapiDropdownMenu`（配 `rememberHapiMenuAnchor()`）、`HapiFullscreenOverlay`
   - 分段 / 页签 → `PillTabs`、`HapiTabContent`
   - 诊断与调试入口 → 仅限 `BuildConfig.DEBUG` 下挂载于「设置 → 关于」底部。
3. **性能与无障碍红线**：
   - 120Hz 帧率预算 8.33ms：滚动期间禁止触发坐标测量写状态导致重组（坐标更新写非 State 容器并在绘制阶段读取）。
   - 动态跳动数字（百分比、延迟、用量、时间戳）使用等宽字体 `HapiTypography.mono`。
   - 可点击行最小触控高度 `48.dp`，整行合并读屏语义（`clearAndSetSemantics`），长按快捷菜单松手默认保留防高危误触。

---

## 四、 自动化架构门禁清单（8 条红线）

以下规则由 `AnimationArchitectureTest.kt` 自动扫描 `feature/` 源码强制执行：
1. `Navigation.kt` 所有顶层 `composable(` 路由必须包裹 `WithNavTransitionState(`。
2. `feature/` 禁止手写 `slideInHorizontally(` 与 `slideOutHorizontally(`。
3. `feature/` 禁止直调原生 `ModalBottomSheet(`、`AlertDialog(`、`DropdownMenu(`、`Dialog(`、`Popup(`。
4. `feature/` 禁止直接调用 `HapiBackdrop(`。
5. `feature/` 除 `ChatHost.kt` 子路由宿主外，禁止覆写 `LocalPageTransitionSettled provides`。
6. `feature/` 禁止直调原生交互控件 `Switch(`、`Slider(`、`Button(`、`OutlinedButton(`、`TextButton(`。
7. `feature/` 页面级禁止直调原生 `Scaffold(`、`TopAppBar(`、`CenterAlignedTopAppBar(`（仅允许 `ChatScreen` / `ChatHost` / `ChatSearchSheet` 既有内嵌宿主）。
8. `feature/` 禁止直接调用 `hazeEffect(`（模糊效果统一收口在 `ui/theme/` 与 `ui/components/`）。
