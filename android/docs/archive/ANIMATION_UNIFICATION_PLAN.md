# HAPI Android 全仓动画语言统一与架构门禁施工计划

日期：2026-12-14
工作区：`C:/hapi-pub`（Android 模块：`C:/hapi-pub/android`）
源码基准路径（下文简写为 `src/`）：`android/app/src/main/kotlin/app/hapi/companion/`
测试基准路径：`android/app/src/test/kotlin/app/hapi/companion/`

---

## 一、 统一动画语言规范（唯一真相源）

全 App 所有界面动效只允许归入以下 4 个角色，不设第五种例外。

| 角色 | 适用场景 | 空间运动规则 | 光学与玻璃规则 |
| :--- | :--- | :--- | :--- |
| 1. 跨页层级（Push / Pop） | 顶层路由跳转（首页进聊天、首页进设置、设置进用量与存储等） | 统一顶层 `NavHost` + `NavTransitions.kt`。快起长缓停 `Motion.PageEasing`，300ms 进 / 240ms 退；下层退让 22% 并压暗 14%；上层左缘 16dp 柔影 + 0.5dp 分界线 | 上层由 `HapiOverlayScaffold` 统一铺同源底板；转场期间挂起模糊和折射，罩色明度恒定 |
| 2. 同页切换（In-Page Switch） | 设置一二级切换、Tab 页签切换、骨架切正文、空态切列表 | 共用同一张根层天光背景与固定顶栏。统一使用 `HapiTabContent` 或 `Crossfade`，轻位移加交叉淡化（旧内容 100ms-150ms 快退，新内容 180ms-240ms 淡入） | 严禁铺任何纯色或 `HapiBackdrop()` 底板，严禁覆写外层 `LocalPageTransitionSettled` |
| 3. 原位浮层（Overlay） | 底部 Sheet、下拉菜单、会话长按菜单、确认弹窗、全屏查看器 | 全部收进 `HapiOverlayHost`（`HapiModalBottomSheet` / `HapiAlertDialog` / `HapiDropdownMenu`）与 `HapiFullscreenOverlay`。入场 0.92-0.94 缩放至 1.0，遮罩二次曲线起手，退场 150ms 收尾 | 玻璃模糊、沿口与压暗跟随同一条 `progress` 进度线性变化 |
| 4. 控件微交互（Micro） | 按钮按压、开关、滑块、状态栏水波、勾选 | 零布局重组，只动缩放、透明度与 Canvas 绘制相位。按压 0.97 缩放 + 8% 覆膜，开关和滑块走 `Motion.Springs.snappy()` | 不接 Haze 与 AGSL，守住 120fps 帧率线 |

### 三条光学铁律

1. 亮度恒定律：挂起或恢复 Haze / AGSL 时，只允许改变背后模糊清晰度，严禁改变胶囊本身的罩色透明度与亮度（`HapiThemeStyle.kt` 已按 `if (refract)` 统一，禁止回退）。
2. 底板唯一律：跨页转场底板只允许由 `HapiOverlayScaffold` 统一铺设，业务页禁止私画 `HapiBackdrop()` 或纯色转场遮罩；同页切换一律不铺底板。
3. 就绪放行律：带复杂列表和滚动锚点的页面（尤其是聊天页），在最终视口位置落定前只允许展示占位骨架，禁止把未落位的旧上下文暴露给用户。

---

## 二、 执行约束（给执行模型的硬性规则）

1. 严格按 Batch 1 -> Batch 2 -> Batch 3 顺序执行，每个 Batch 改完必须先跑通编译验证，再进入下一个 Batch。
2. 禁止修改 ViewModel 业务逻辑、网络协议或数据层模型，只做动画容器、转场信号、浮层收口与无障碍语义保持。
3. 替换原生组件时，必须保留原有的 `testTag`、读屏 `semantics`、点击回调、禁用态与返回键处理。
4. 每次修改后若某项命令未执行或超时，必须在汇报中明确标注“未验证”，禁止含糊表述。

---

## 三、 Batch 1：P0 体感止血与顶层路由全收口

目标：消除设置页切页闪黑、消除长会话首帧闪老上下文再跳底、修复时间滑块显式高度与深色可见度、把调试入口挪出外观页、补齐全部顶层路由转场同步。

### 1.1 修复设置页切页闪黑并挪动调试入口
- 文件：`src/feature/settings/SettingsScreen.kt`
- 改动 A（约第 260-330 行，二级页切换）：
  - 删除 `showSubpageMask` 相关的纯色 `sheetBg` 背景与左缘 16dp 阴影/0.5dp 竖线绘制代码。
  - 将 `pageTransition.AnimatedContent` 的 `transitionSpec` 改为无底板的同页轻位移交叉淡化（直接复用 `HapiTabContent` 风格或改为：进二级页 `fadeIn(tween(Motion.Standard, easing = Motion.Effects)) + slideInHorizontally(tween(Motion.Standard, easing = Motion.Effects)) { shiftPx }` 配合 `fadeOut(tween(Motion.Quick, easing = Motion.Effects)) + slideOutHorizontally(tween(Motion.Quick, easing = Motion.Effects)) { -shiftPx }`，返回时方向取反，`shiftPx = 12.dp.roundToPx()`）。
  - 确认不覆写外层 `LocalPageTransitionSettled`，不调用 `HapiBackdrop()`。
  - 若后续 Batch 3 门禁禁止 `feature/` 下直接写 `slideInHorizontally`，此处应直接调用 `HapiTabContent`（传入 `indexOf = { if (it == SettingsPage.Main) 0 else 1 }`），彻底消除业务层手写位移。
- 改动 B（约第 466-473 行，调试入口挪位）：
  - 将 `if (BuildConfig.DEBUG)` 包裹的 `DebugDayHourSection(...)` 和 `GlassProbeSection()` 从 `SettingsPage.Appearance` 底部剪切，粘贴到 `SettingsPage.About` 底部（`SettingsBlock` 之后），保持 `BuildConfig.DEBUG` 门控不变。

### 1.2 消除长会话进场先闪老上下文再猛跳到底
- 文件：`src/feature/chat/ChatTranscript.kt`
- 改动（约第 566-575 行）：
  - 将 `tailSettled` 的初始状态统一改回 `mutableStateOf(false)`（或仅在 `!readingState.followsTail` 翻历史模式时为 `true`），取消热进会话时的首帧抢跑放行。
  - 确保在尾部校正 `LaunchedEffect` 确认 `!tail.canScrollForward && tail.lastHeight != null` 或 `scrollToItem(tail.lastIndex, Int.MAX_VALUE)` 真正完成后，才将 `tailSettled` 置为 `true` 并淡出横条纹 `ChatSkeleton`。
  - 保留原有的 1200ms 保险丝协程，防止极端异常下永久白屏。

### 1.3 修复滑块高度与深色轨道可见度
- 文件：`src/ui/components/HapiSlider.kt`
- 改动（约第 74-86 行）：
  - 将 `Canvas` 修饰符中的 `.heightIn(min = 36.dp)` 改为显式 `.height(40.dp)`（同时在 `import` 中补充 `height`，避免父容器无界约束下高度塌陷）。
  - 将深色模式下的 `inactiveTrackColor` 透明度从 `0.18f` 提升至 `0.28f`（浅色保持 `0.14f`），确保 4dp 轨道在深墨绿背景上清晰可见。

### 1.4 补齐剩余 9 个顶层路由的转场同步并收口 CHAT 路由
- 文件：`src/Navigation.kt`
- 改动：
  - 给以下 9 个 `composable(...)` 路由补齐 `WithNavTransitionState(entry.id) { ... }` 包裹：
    1. `Routes.SCHEDULE`（约第 411 行）
    2. `Routes.ROUTINE_CHAT`（约第 462 行）
    3. `Routes.FILES`（约第 817 行）
    4. `Routes.FILE_VIEWER`（约第 878 行）
    5. `Routes.SCRATCHLIST`（约第 931 行）
    6. `Routes.NEW_SESSION`（约第 973 行）
    7. `Routes.PAIRING_LANDING`（约第 1015 行）
    8. `Routes.PAIRING_SCAN`（约第 1044 行）
    9. `Routes.PAIRING_MANUAL`（约第 1058 行）
  - 检查 `Routes.CHAT`（约第 643、714-719 行）：若当前仍是手动内联 `chatTransitionSettled`，改为复用 `WithNavTransitionState(entry.id)`，同时保留原有的 `LocalHostNavEntryId provides entry.id` 与聊天页共享参数。

### Batch 1 验证命令
在 `C:/hapi-pub/android` 下执行：
```bash
gradlew :app:compileDebugKotlin
gradlew :app:assembleDebug
```
若已连真机（`33b94c99`），可选覆盖装机：
```bash
adb -s 33b94c99 install -r -d C:/hapi-pub/android/app/build/outputs/apk/debug/app-debug.apk
```

---

## 四、 Batch 2：全仓浮层与页内切换统一收口

目标：清理全仓 17 处绕开统一宿主的原生弹窗/菜单、1 处业务页手写页签横移、1 处业务页私自调用 `HapiBackdrop()`。

### 2.1 替换 2 处原生 `ModalBottomSheet` 为 `HapiModalBottomSheet`
1. `src/feature/sessions/SessionListScreen.kt`（约第 3946 行）：`ModalBottomSheet(onDismissRequest = onDismiss)` -> `HapiModalBottomSheet(onDismissRequest = onDismiss)`，清理未使用的 M3 `ModalBottomSheet` import。
2. `src/feature/chat/blocks/GeneratedMediaViews.kt`（约第 510 行）：`androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss)` -> `HapiModalBottomSheet(onDismissRequest = onDismiss)`。

### 2.2 替换 5 处原生 `DropdownMenu` 为 `HapiDropdownMenu`
每处均需在触发按钮容器上挂 `val anchor = rememberHapiMenuAnchor()` 并将 `anchor.bounds` 传入 `HapiDropdownMenu`，清理原生 `DropdownMenu` import：
1. `src/feature/sessions/SessionFilterSheet.kt`（约第 360 行）
2. `src/feature/schedule/ScheduleScreen.kt`（约第 4979 行）
3. `src/feature/schedule/ScheduleScreen.kt`（约第 7876 行）
4. `src/feature/files/FilesScreen.kt`（约第 297 行）
5. `src/feature/files/FilesScreen.kt`（约第 339 行）

### 2.3 替换 1 处业务页手写页签横移为 `HapiTabContent`
- 文件：`src/feature/schedule/ScheduleScreen.kt`（约第 1014-1035 行）
- 改动：用 `HapiTabContent` 替代手写的 `AnimatedContent` + `slideInHorizontally` / `slideOutHorizontally`，保留内部的 `rememberSaveableStateHolder()`，清理未使用的 `slideInHorizontally` / `slideOutHorizontally` import。

### 2.4 新增全屏沉浸浮层统一容器 `HapiFullscreenOverlay`
- 新建文件：`src/ui/components/HapiFullscreenOverlay.kt`
- 规格要求：
  - 签名示例：
    ```kotlin
    @Composable
    fun HapiFullscreenOverlay(
        onDismissRequest: () -> Unit,
        dismissOnBackPress: Boolean = true,
        dismissOnClickOutside: Boolean = false,
        dimAmount: Float = 0f,
        content: @Composable () -> Unit,
    )
    ```
  - 内部封装 `Dialog(onDismissRequest, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnBackPress = dismissOnBackPress, dismissOnClickOutside = dismissOnClickOutside))`，统一设置窗口 `setDimAmount(dimAmount)`，并给内容包裹统一的入场动画（0.94 -> 1.0 缩放 + `fadeIn(tween(Motion.Quick, easing = Motion.Effects))`，尊重 `ValueAnimator.areAnimatorsEnabled()`）。
  - 所有全屏沉浸查看器只允许调用 `HapiFullscreenOverlay`，禁止在 `feature/` 和 `ui/markdown/` 中直调原生 `Dialog(`。

### 2.5 收口 7 处全屏沉浸查看器原生 `Dialog`
全部替换为 `HapiFullscreenOverlay`，保留原有返回键、手势缩放、分享与保存功能，清理 `androidx.compose.ui.window.Dialog` import：
1. `src/ui/markdown/Markdown.kt`（约第 934 行）
2. `src/feature/scratchlist/ScratchlistScreen.kt`（约第 755 行）
3. `src/feature/files/FilePreview.kt`（约第 200 行）
4. `src/feature/chat/composer/ExpandedComposerDialog.kt`（约第 53 行）
5. `src/feature/chat/blocks/GeneratedImageBlockView.kt`（约第 626 行）
6. `src/feature/chat/blocks/GeneratedMediaViews.kt`（约第 662 行）
7. `src/feature/chat/blocks/RichBlockView.kt`（约第 470 行）

### 2.6 收口 3 处业务面板/菜单类原生 `Dialog` 并删除私画背景
1. `src/feature/sessions/ShareTargetPicker.kt`（约第 79 行）：替换为 `HapiFullscreenOverlay`。
2. `src/feature/chat/ChatSearchSheet.kt`（约第 194 行、第 206 行）：
   - 原生 `Dialog` 替换为 `HapiFullscreenOverlay`。
   - 删除第 206 行私自调用的 `app.hapi.companion.ui.theme.HapiBackdrop()`，改用半透深浅玻璃背景或 `MaterialTheme.colorScheme.background.copy(alpha = 0.96f)`，遵守底板唯一律。
3. `src/feature/sessions/SessionListScreen.kt`（约第 3728 行，长按快捷菜单 `SessionPressMenuOverlay`）：
   - 方案 A（优先）：替换为 `HapiFullscreenOverlay(onDismissRequest = onDismiss, dimAmount = 0f)`，保留现有的触点展开坐标、微模态压暗层、TalkBack 焦点锁定与防误触逻辑（长按松手保留菜单）。
   - 方案 B（进阶）：后续迁入 `HapiOverlayHost` 同窗口渲染以复用 Haze 真模糊。
   - 本批次按方案 A 即可立即满足业务层零原生 `Dialog` 门禁且风险最低。

### Batch 2 验证命令
在 `C:/hapi-pub/android` 下执行：
```bash
gradlew :app:compileDebugKotlin
```

---

## 五、 Batch 3：自动化架构门禁单测与文档收尾

目标：用单元测试锁死架构边界，防止后续开发或 Agent 回退破规矩。

### 3.1 新建源码静态扫描门禁单测
- 新建文件：`android/app/src/test/kotlin/app/hapi/companion/ui/AnimationArchitectureTest.kt`
- 实现 5 个 JUnit 测试用例（直接遍历 `src/main/kotlin/app/hapi/companion/` 文件，过滤单行 `//` 与块注释 `/* ... */` 后按正则扫描）：
  1. `allTopLevelRoutesUseWithNavTransitionState`：读取 `Navigation.kt`，扫描 `NavHost(...) { ... }` 内所有顶层 `composable(` 块，断言每个路由块内均包含 `WithNavTransitionState(`。
  2. `featureLayerForbidsManualHorizontalSlides`：扫描 `feature/` 下所有 `.kt` 文件，断言不包含 `slideInHorizontally(` 与 `slideOutHorizontally(`。
  3. `featureLayerForbidsRawMaterialPopupsAndDialogs`：扫描 `feature/` 下所有 `.kt` 文件，断言不包含原生 `ModalBottomSheet(`、`AlertDialog(`、`DropdownMenu(`、`Dialog(`、`Popup(`（注意用正则边界 `\b` 避开 `HapiModalBottomSheet(`、`HapiAlertDialog(`、`HapiDropdownMenu(`、`ShareTurnDialog(`、`ContextUsageDialog(` 等自定义前缀）。
  4. `featureLayerForbidsDirectHapiBackdrop`：扫描 `feature/` 下所有 `.kt` 文件，断言不包含 `HapiBackdrop(`。
  5. `featureLayerForbidsOverridingTransitionSettled`：扫描 `feature/` 下除 `ChatHost.kt` 外的所有 `.kt` 文件，断言不包含 `LocalPageTransitionSettled provides`。

### 3.2 同步更新动画资产清单文档
- 文件：`android/ANIMATION_INVENTORY.md`
- 改动：在文档顶部或对应章节补充本次定稿的「4 类动效角色 + 3 条光学铁律 + 5 条架构门禁规则」索引，标明 `AnimationArchitectureTest.kt` 为自动化校验入口。

### Batch 3 最终验证命令
在 `C:/hapi-pub/android` 下依次执行：
```bash
gradlew :app:testDebugUnitTest --tests *AnimationArchitectureTest*
gradlew :app:testDebugUnitTest
gradlew :app:assembleDebug
```
若已连真机（`33b94c99`），安装最终包：
```bash
adb -s 33b94c99 install -r -d C:/hapi-pub/android/app/build/outputs/apk/debug/app-debug.apk
```

---

## 六、 最终真机验收清单

1. 设置页一级切「外观」「聊天与输入」「会话列表」再返回：零闪白、零闪黑、零双页叠字；「外观」页底部不再显示调试时刻与玻璃诊断，两项已移至「关于」页最底部（仅 Debug 包可见），且时间滑块轨道清晰可拖。
2. 长会话冷进与热进（如「知音 APP 开发」「hapi app 开发」）：不再先闪出过往旧上下文再猛跳底部，统一由横条纹骨架平滑过渡到最新底部。
3. 对话页进出场与首页、设置页、日程页、文件页、草稿箱、新建会话互切：全部走同一套快起长缓停轻视差，顶底玻璃无亮暗跳变，末尾无提前撤底板透字。
4. 全仓下拉菜单、底部弹窗、全屏图片/文件查看器与会话长按菜单：动效节奏一致，无原生 M3 违和弹窗。
5. `AnimationArchitectureTest` 5 条门禁单测全部通过。
