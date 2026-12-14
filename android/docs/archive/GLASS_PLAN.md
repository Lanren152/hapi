# 液态玻璃管线方案（2026-12-14）

给外部模型审阅用。所有结论都能在代码里核对，行号对应当前工作区。

---

## 落地结果（2026-12-14 夜，1004 → 1010）

- **P0 诊断包（1004–1006）**：AGSL 外层通道实测可用。打开「反转」探针时整块胶囊翻白，
  说明 `graphicsLayer { renderEffect }` 拿到的是 Haze 画完的图层。优先路径成立。
- **抓到一个真 bug**：状态栏遮罩的渐变写成「从 0dp 的 0.96 一路收到 statusBar+16dp 的 0」，
  时钟那一带只剩五成，所以正文读得出来。改成「状态栏整段实心、只留 16dp 过渡」后，
  同一位置最亮像素 126 → 23。
- **P1（1007–1010）**：`HapiGlassRefraction` 落地。三个高频面（顶栏标题胶囊、底部状态胶囊、
  输入条）接真折射；第一版把效果裹在容器上，**标题跟着一起糊**——真机截图直接否掉。
  改成「底板一层、内容一层」：`HapiGlassBackdrop` 铺满父容器压在最下面，文字图标照常组合。
- 罩色：深色收到 62%（顶栏 55%→34%），浅色留 78%。1009 那版太实，玻璃读成实心药丸。
- 性能：连滚 8 次，现代口径 janky frames 0（0.00%），50 分位 13ms / 90 分位 17ms。

---

## 第二轮：光源统一（2026-12-14 深夜，未上真机）

曹大人真机截图指出：弹层和长按菜单的光是死的，和会转的胶囊割裂。

- **根因**：光有两套。`drawGlassEdgeLight` 的薄雾写死「顶亮底暗」，菜单沿口用
  `rimBrush()` 也是写死的；只有 `rememberLitRim` 的描边跟着天光。
- **光源统一**：薄雾与内阴影改成沿受光方向铺（迎光边一道窄雾、背光边一圈阴影），
  并乘 `light.intensity`；菜单沿口接 `rememberLitRim`；下拉菜单（Popup）补 `hapiLitRim`。
  三件反光现在共用一份 `LocalHapiLight`。
- **光位改屏幕坐标**：`positionOnScreen()` + `screenWidthDp`。Popup 的 root 原点是
  弹窗自己，之前和主窗口光位相减会指错方向。
- **弹层并进新管线**：`hapiGlassSurface` 删除，底部弹层与预览路径改用 `HapiGlassBackdrop`，
  接真折射（透镜带 14dp、模糊 48dp、罩色倍率 0.88 保住正文对比度）。
- **遮罩**：深 26%→18%，浅 32%→24%。遮罩太重时背后没有光可透。
- 编译通过；单测 691 跑完 18 红，与改动前同一组（调色板/日轨/DataStore）。
- **待真机确认**：凌晨光源位于屏幕下方，弹层顶沿这类「远离光源的一边」会收暗，
  这是跟光后的物理结果；若读起来太闷，给方向向量的 `uy` 加下限即可。

---

## 一、现在的真实状态

三套机制同时在跑，能出"液态玻璃"的那一套是关着的。

1. `app/src/main/kotlin/app/hapi/companion/ui/theme/HapiLiquidLens.kt:132`
   `HAPI_LENS_HOST_ENABLED = false`。整窗 AGSL 折射链在当前构建里是死代码，
   所有 `hapiLensRegion` 登记都是空转。

2. 三个玻璃面（`HapiThemeStyle.kt` 的 `hapiLiquidGlass:508`、
   `hapiGlassSurface:420`、`hapiMenuGlassSurface:223`）传给 Haze 的
   `backgroundColor` 都是 `fill.compositeOver(background)`，**完全不透明**。
   玻璃中间没有透光余量；采样源一旦失效就退化成一块实心板。底部胶囊的
   "死黑一片"就是这条。

3. 顶栏胶囊深色把 fill 抬到 0.55（`HapiFloatingTopBar.kt:138`），浅色 0.68。
   有真模糊时这个浓度是冗余的；没有模糊时就是"一半透的塑料片"，背后白字
   笔画完整穿透。

4. 采样源接线本身是对的：`ChatTranscript.kt:955` 把 LazyColumn 登记成
   `pageHaze` 的源，底部三件玻璃在 `HapiOverlayScaffold` 的 content 里组合，
   `LocalHapiPageHazeState` 拿得到非空值。Haze 还是没产生模糊，说明故障在
   Haze 内部，不在调用点。上一次修（`84c7b2ce`）改的就是这条接线，改完
   现象没变，与此一致。

结论：**不要再在 Haze 上调参。**

---

## 二、为什么整窗折射这条路要废掉

`HapiLiquidLens` 的做法是给整个 View 挂一个 `RenderEffect`，输入是这一帧
已经合成完的画面。它弯的是"画完之后的结果"，玻璃自己的填充、自己的文字
也在这个结果里。

后果就是真机截图上那条被折弯的字：玻璃不该弯自己的内容。真实玻璃的位移
发生在**背后**那一层，玻璃上的字永远是直的。

这是物理模型的错误，调半径、调带宽都救不回来。

---

## 三、目标管线

**一层采样，每面三次渲染。**

### 3.1 采样层（每帧一次）

根层持有一个 `GraphicsLayer`，在页面根 `drawWithContent` 里录一次：

```kotlin
val backdrop = rememberGraphicsLayer()
Modifier.drawWithContent {
    backdrop.record { this@drawWithContent.drawContent() }
    drawLayer(backdrop)
}
```

通过 `LocalBackdropLayer` 下发给所有玻璃面。全页只录一次，N 块玻璃共用。

### 3.2 每块玻璃（三次链式 RenderEffect）

每块玻璃的绘制节点里，把采样层按自己的窗口坐标平移后重放，被裁切到自己的
矩形；节点外挂一条链：

```
RenderEffect.createChainEffect(
    水平模糊（7 tap 高斯近似）,
    垂直模糊（7 tap）
) 再 chain 一层「折射 + 罩色 + 沿口」AGSL
```

三次都在 GPU 上跑，都是小面积节点（胶囊 300×150dp 量级）。
两段式模糊是可分离高斯，比单 pass 13 点积近似质量高一个档、成本还低。

折射那一段做完四件事：

- 圆角 SDF 求到边距离 `d`，`t = smoothstep(0, edge, -d)`；
- 采样坐标沿法线外推：`uv = coord + n * edge * 0.9 * (1-t)^3`；
- 红蓝各偏 `0.12 * bend`，做出色散；
- 沿口高光 `pow(saturate(dot(n, lightDir)), 3) * 0.18`。

`lightDir` 从 `LocalHapiLight`（已有的 24 小时主光源）转成 uniform 传进去，
沿口受光方向、色散强度、罩色微调跟着时辰走。天光系统和玻璃从此是一套。

### 3.3 边界处理（必须写进实现，否则边上一圈会糊成毛边）

模糊要采玻璃矩形之外的像素。节点用 `Modifier.layout` 向四周扩
`pad = blurRadius * 2 + edge`，shader 在圆角矩形之外原样输出 `content`
（即重放的采样层，等于背景本身），矩形之内才替换。

代价说清楚：扩出去的那一圈画的是"上一帧的背景录屏"。快速滚动时这一圈会
有一帧的错位。把 pad 控制在 24dp 内、并在这圈用 `smoothstep` 淡入，肉眼
看不出来；这是所有真玻璃实现的通行做法。

---

## 四、落地顺序

**P0 诊断构建（1 次，不改视觉）**
每块玻璃输出四个值到一屏调试浮层：`hazeState 是否为空`、`state.source 是否为空`、
`fill.alpha`、`effect 节点尺寸`。一屏截图就能判定 Haze 是没录到层，还是不透明底
盖住了模糊。这一步的作用是：不让"第三次硬赌"发生。

**P1 换管线**
按第三节实现，先接三个高频面：顶栏三颗胶囊、底部状态胶囊、输入条。
菜单继续走已有的 `HapiMenuFrost`（PixelCopy 快照 + RenderNode 模糊，验证过能用）。
列表卡片这一轮不接，性能红线在 `MATERIAL_PLAN.md:31`。

**P2 不透明度重定标**
有了真模糊之后：
- `backgroundColor` 一律 `Color.Transparent`，罩色只走 `tints`；
- 深色 fill 0.55 → 0.38，浅色 0.68 → 0.52；
- 状态栏那条通栏遮罩 0.92/16dp → 0.80/8dp（胶囊自己糊住了，不需要这么重）；
- 沿口 1dp，迎光面混 30% 天光色，背光面 0.06。

**P3 光联动**
`LocalHapiLight` 的 `(x, y, color, intensity)` 进 shader uniform，沿口与色散
随光源绕行。

**P4 清理**
新管线在小米 14 Ultra 验过之后，删掉 `HapiLiquidLens` 的整窗通道和 Haze 的
调用点，全仓只剩一套玻璃实现。

---

## 五、验收与证伪

- **模糊**：把一条白字消息滚到顶栏胶囊、状态胶囊、输入条正后方截图。胶囊内
  必须认不出笔画，只剩柔和色块。**能读出字形即失败。**
- **折射**：同一张截图，胶囊边缘 2–3px 内背后的色块要有可见弯折，中心完全
  平涂即失败；边缘能看出红蓝色边。
- **性能**：连续快速滚动 10 秒，掉帧不超过 1%。掉帧超标就把模糊降为单 pass。
- **降级**：备用机 API 31 没有 AGSL，退回「半透底 + 顶沿薄雾 + 静态沿口」。
  不许崩、不许透明穿透。
- **一致性**：顶栏、状态胶囊、输入条、菜单四处，同一亮度、同一沿口宽度、
  同一罩色。任何一处看起来像另一种材料，即失败。

---

## 六、已知限制

- 真折射只在 API 33+ 跑。备用机（API 31）只能验布局、验不崩，验不了折射。
- 这一轮改完，液态玻璃的效果验收只能在小米 14 Ultra 上做。
- 底部那四条布局要求（拆掉通栏底板、正文穿到屏幕底、底部留白、胶囊可读性）
  已经落在 `e00de0a8`，这一轮不重做；其中"可读性"依赖的正是本文的模糊管线。
