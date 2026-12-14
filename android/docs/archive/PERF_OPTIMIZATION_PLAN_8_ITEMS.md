# HAPI 安卓全量性能优化改造规范（8 项卡顿源根治）

日期：2026-12-14
适用仓库：`C:/hapi-pub`（分支 `release/0.30.7-local`）
验收设备：Android 12（API 31–32 降级路径）+ Android 16+（API 33+ AGSL/Haze 主路径）

---

## 一、 8 项卡顿因素总表与改法

| 编号 | 级别 | 卡顿现象 / 瓶颈点 | 涉及文件 | 根因 | 改造方案 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | P0 | 聊天滚动时用户气泡与文件卡逐帧重组 | `ui/theme/HapiThemeStyle.kt` | `rememberLitRim` 用 `mutableStateOf` 存屏幕坐标并在 `onGloballyPositioned` 里写入，滚动每帧触发整条消息项重组 | 坐标改存普通非 State 容器，受光方向、沿口渐变与薄雾计算全部下沉至 `drawWithContent` 绘制阶段，彻底脱离组合阶段 |
| 2 | P0 | 聊天打字、流式输出与转场起止触发全树重组 | `ui/components/HapiOverlayScaffold.kt`、`di/CompositionLocals.kt`、`feature/chat/blocks/GeneratedImageBlockView.kt`、`feature/chat/ChatScreen.kt`、`feature/chat/ChatTranscript.kt` | 转场状态、`LocalSessionNameResolver`、`LocalChatImageGallery`、`LocalImageGalleryOpener` 均使用 `staticCompositionLocalOf`，且多处传入每次重组新建的未稳定 Lambda | 高频变更 Local 全部改为 `compositionLocalOf`；所有传入 Lambda 用 `remember` / `rememberUpdatedState` 稳定引用 |
| 3 | P0 | 首页每秒一次机器健康推送引起全列表重算与重组 | `feature/sessions/SessionListViewModel.kt`、`feature/sessions/SessionListScreen.kt` | `machineStore.machines` 直接合入 `uiState`，每秒 CPU/内存心跳重跑 `buildUiState` 并触发 `SessionListScreen` 顶层重组 | 将 `machineHealthById` 拆为独立 `StateFlow`，`uiState` 内对 `machines` 剥离动态健康数值并 `distinctUntilChanged()`；仅 `MachineHealthCard` 内部局部收集健康流 |
| 4 | P1 | 输入条与状态胶囊伸缩时每帧重编译 AGSL 并叠加双层模糊 | `ui/theme/HapiGlassRefraction.kt`、`ui/theme/HapiThemeStyle.kt` | `GlassRefraction.effect` 尺寸变化时重复 `RuntimeShader(SHADER)` 编译，且在外层 Haze 模糊之上额外串联 4dp `createBlurEffect` | 每个 `GlassRefraction` 实例复用单个 `RuntimeShader`，尺寸/光源变化仅更新 Uniform；已有外层 Haze 模糊时移除多余的 4dp 链式二次模糊 |
| 5 | P1 | 同一滚动内容挂多套 `HazeState` 重复离屏采样 | `feature/chat/ChatScreen.kt`、`feature/chat/ChatTranscript.kt`、`ui/components/HapiOverlayHost.kt` | 转录区同时挂 `hapiPageHazeSource()` 和 `LocalChatComposerHaze`；`HapiOverlayHost` 在无浮层时仍常驻 `hazeSource` | 聊天输入条直接复用 `LocalHapiPageHazeState.current`，移除冗余 `composerHaze` 与 `LocalChatComposerHaze`；`HapiOverlayHost` 仅在有浮层/菜单/对话框在场时挂载 `hazeSource` |
| 6 | P1 | 外发光、浅色双层阴影每帧分配与重复模糊绘制 | `ui/theme/HapiThemeStyle.kt`、`ui/components/SoftShadow.kt` | `hapiActionGlow` 在 `drawBehind` 中每帧新建 `Paint`、`BlurMaskFilter` 和 `Outline`；浅色分组卡每帧绘两层模糊投影 | `hapiActionGlow` 改为 `drawWithCache` 缓存 `Paint` 与 `Outline`；`softShadowTwoLayer` 支持跳过 alpha 为 0 的阴影层，`hapiCardLift` 在分组列表卡上合并为单层轻阴影 |
| 7 | P2 | 安卓 12（API 31–32）玻璃降级路径每帧 `canvas.saveLayer` | `ui/theme/HapiGlassRefraction.kt`、`ui/theme/HapiThemeStyle.kt` | `api31Vibrancy()` 在绘制阶段每帧新建 `Paint` 并调用离屏 `canvas.saveLayer`，多颗胶囊叠加拖垮备用机帧率 | 移除 API 31–32 的 `saveLayer` 离屏合成，保留 Haze 模糊与原生罩色沿口 |
| 8 | P2 | 聊天快速甩动时 `BoxWithConstraints` 子组合与高频时间格式化 | `feature/chat/MessageFrame.kt` | 每条气泡套 `BoxWithConstraints` 触发 Subcomposition；`rememberMessageTimestamp` 每次重组读系统时钟并新建 `SimpleDateFormat` | 改用无子组合的 `Box` + `Modifier.fillMaxWidth(0.86f)` 实现同款 86% 最大宽度自适应包裹；按 `(locale, skeleton)` 缓存 `ThreadLocal<SimpleDateFormat>` |

---

## 二、 验收标准

1. **编译与单测**：在 `C:/hapi-pub/android` 执行 `./gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest :core:data:testDebugUnitTest`，保证零编译错误且单测全部通过。
2. **重组计数核查（Layout Inspector）**：
   - 聊天页滚动包含多条用户气泡与文件卡的对话，气泡与文件卡重组计数保持为 0。
   - 聊天输入框连续打字 10 个字符，`ChatTranscript` 列表行重组计数为 0。
   - 首页静止 5 秒等待 CPU/内存多次刷新，`SessionRows` 列表与 `SessionRow` 重组计数为 0，仅 `MachineHealthCard` 局部更新。
3. **流畅度对比（`adb shell dumpsys gfxinfo`）**：
   - 同机（Android 16+ 主力机与 Android 12 备用机）对比改造前后：首页轻滑 10 秒、聊天页快速甩动 10 秒、输入条多行换行伸缩，观察 Janky frames 占比与 p95/p99 帧耗时明显下降。
4. **视觉回归**：
   - 昼夜沿口受光方向、顶栏与输入条磨砂折射、浅色分组卡片阴影、用户气泡最大 86% 宽度及时间戳格式与改造前保持一致，无错位或样式丢失。

---

## 三、 追加改造项：设置页二级返回层叠修复与状态栏 V2 水态升级

| 编号 | 级别 | 问题 / 需求 | 涉及文件 | 改造方案 |
| :--- | :--- | :--- | :--- | :--- |
| 9 | P0 | 设置页从二级页返回一级页双层文字层叠、返回方向写反且拖尾过长 | `feature/settings/SettingsScreen.kt`、`Navigation.kt`、`feature/settings/StorageScreen.kt` | 将 `updateTransition(page)` 提至 `HapiOverlayScaffold` 之上并合并下发 `LocalPageTransitionSettled` 挂起顶栏模糊；改为 300ms 进 / 240ms 退定时轻视差并固定 `targetContentZIndex`；转场期间在上层二级页底部铺同源 `HapiBackdrop()` 底板；仅当前目标页挂载 `hapiPageHazeSource()`；为 `SETTINGS` / `SETTINGS_USAGE` / `SETTINGS_STORAGE` 补齐 `WithNavTransitionState`；`StorageScreen` 滚动区改为穿顶栏布局 |
| 10 | P1 | 会话状态栏 V2 水态五相升级（兼顾 120fps 与无障碍对比度） | `feature/chat/ChatStatusLine.kt` | 五相水意象：静水待命、3s 内部轻蓝波思考、2.6s 琥珀柔和正弦呼吸授权（取消高频双闪与外发光）、3.6s 贴底蓝波后台暗流、空心灰点冻结离线；30fps 限频时钟在 `drawBehind` 阶段消费实现零重组，页面转场与减弱动效期停播；右侧容量条改为与「剩 X%」同向填充，浅色文字加深保证 ≥4.5:1 对比度 |

### 追加项验收标准
1. 设置页点击任意二级页（外观、线路诊断、已下载等）再返回一级页，及从用量统计、存储空间返回设置页：全程无透明双层文字层叠、无半路硬消失、无顶栏切片拉花。
2. 会话状态栏五态切换：思考时胶囊内有柔和蓝波流动、无越界外发光；授权时为柔和琥珀呼吸而非高频闪烁；后台任务仅贴底轻微暗流；离线为空心灰点且无动画；右侧进度条长度与「剩 X%」同向，余量 ≤10% 变红；深浅模式文字均清晰可读。
