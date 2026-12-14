# HAPI 可视化输出与文件投递

> 2026-12-05 整理。给接新 agent flavor（Antigravity、Codex 及其他 ACP/CLI 后端）的参考。
> 目标是：让 agent 产出的图片、视频、表格、图表、产物文件在手机和网页端都能“像东西”，
> 而不是一串路径或一坨文本。

---

## 0. 总览：三条通道，一条兜底

| 通道 | agent 调什么 | 用户看到什么 | 数据怎么走 |
|---|---|---|---|
| 内联媒体 | `display_image` / `display_video` / `display_media` | 图片、视频播放器、音频播放器、下载卡片 | 字节留在 CLI 内存，客户端凭 id 拉取 |
| 结构化块 | `render_block`，或直接写 ` ```hapi-block ` 围栏 | 表格、图表、指标卡、时间线、对比、引用等 | 消息里只走 JSON 文本 |
| 生成式界面 | 直接写 ` ```openui ` 围栏 | 组件内联在正文里，形态由客户端按数据挑、用户当场切；整条交付物才套一层 `Panel` | 消息里只走程序文本 |
| 产物文件 | `artifact` 块 + 真实存在的文件 | 可点开的文件卡片 | 文件在会话工作区，块里只写路径 |
| 兜底（超过内联上限） | 不发工具，改用本机文件分享 | 一条下载链接 | CLI 把文件挂到常驻分享服务 |

原则：**内容形状决定用哪条通道**，不要反过来让工具迁就内容。

---

## 1. 内联媒体通道

### 1.1 工具与参数

```
display_image(path: string, title?: string)   // 图片
display_video(path: string, title?: string)   // mp4 / webm
display_media(path: string, title?: string)   // 音频、PDF、其他任意文件
```

- `path` 必须是**绝对路径**，指向本机真实文件。
- `title` 是展示名，缺省用文件名。
- 这三个工具是**给人看的**，不是读图工具：它们不会把内容喂回模型。

### 1.2 大小与类型

- 单文件上限按类型：图片 `25 MiB`，音频/视频 `64 MiB`；超了直接报错。
- MIME 由字节内容嗅探，不信任扩展名；嗅探不出合法类型就拒绝。
- 图片、视频、音频走内联；其他文件（PDF、压缩包、APK）走**下载卡片**，仍然是同一个工具。

### 1.3 内部链路（接新 flavor 时必须对齐的部分）

```
agent 调工具
  → 读文件字节（按类型上限：图片 25 MiB，音频/视频 64 MiB）
  → registerGeneratedImage({ id, path, mimeType, bytes })
       · 进程内存 Map，按 id 存字节，超预算时驱逐最旧的
  → client.sendAgentMessage({ type: 'generated-image', imageId, fileName, mimeType })
  → hub 收到消息，客户端渲染时请求
       GET /api/sessions/:id/generated-images/:imageId
  → hub 通过 RPC 向 CLI 要字节（readGeneratedImage），base64 回传
  → 响应带 ETag（= imageId）与强缓存；重进会话不重复拉取
```

要点：

- **消息里只走 id，不走 base64**。字节不进 transcript，否则历史会膨胀。
- id 是不可变内容指纹，可以放心强缓存。
- CLI 进程重启后内存缓存丢失，旧图片会 404；这是已知取舍。
- 图片进入 tool result 的路径（Claude 特有）：`Read` 一个图片文件、截图类 MCP 工具返回的
  base64 `image` 块，会被 `ClaudeToolResultImages` 自动注册成 `generated-image`，并把
  base64 从镜像日志里删掉。其他 flavor 想做到同样效果，要在自己的 tool-result 处理里接这一步。

### 1.4 超过内联上限：走 send_file

工具描述里已经写死这条（`FILE_SHARE_SIZE_NOTE`）：

> Images larger than 25 MiB or audio/video larger than 64 MiB cannot be displayed inline. Call send_file with the
> absolute path instead: it posts a download card and the hub streams the file
> from disk at any size.

`send_file` 调 hub 的 `POST /cli/shared-files`：硬链接（跨盘复制）进
`HAPI_SHARED_FILES_DIR`、发 7 天令牌，然后把一张 `file` 卡片（hapi-block）直接发进会话。链接指向 hub
自身的 `/api/shared-files/<token>/<name>`，手机走 Tailscale 直连，Range 流式读取。

远程直链文件（例如 GitHub release 的 APK/ZIP/PDF）没有本地路径，用 `render_block` 的 `file` 卡（`url`/`fileName`/`size`）；网页用 `link` 卡。不要裸贴 URL。

兜底（send_file 不可用时）：

```bash
node "D:/rain/dev/file-share/share.js" "<绝对路径>"
# stdout 输出 Tailscale hub 链接，stderr 给 VPS 隧道兜底
```

---

## 2. 结构化块通道（hapi-block/v1）

### 2.1 协议形态

消息仍然是 Markdown。渲染时识别 ` ```hapi-block ` 围栏里的 JSON，校验通过就画成组件，
不通过就**原样降级成普通代码块**（不会丢内容）。

```json
{"v": 1, "type": "table", "title": "可选标题",
 "columns": [{"key": "k", "label": "列名"}],
 "rows": [{"k": "值"}]}
```

- `v` 必须是 `1`；schema 是 `strict()`，多一个字段整块拒绝。
- 单块最大 32 KiB；行 ≤ 50；列 ≤ 8；图表点 ≤ 12；图表系列 ≤ 4。

### 2.2 优先用工具，不要手写 JSON

`render_block(block: string)` 工具接收一个 block 对象（不必自己拼围栏）：

- 服务端先 `parseRichBlock` 校验，失败返回可读错误，让模型改字段重发；
- 通过后包装成围栏文本，作为一条普通消息发出，客户端路径与手写完全一致。

手写围栏仍被支持（模型没拿到工具时），但工具化能提前拦住字段错误。

### 2.3 形状 → 类型

| 内容 | 类型 |
|---|---|
| 一个关键数字 | `metric` |
| 3 个以上并列数字 | `metrics`（可带 `spark` 迷你趋势） |
| 数值随时间/类别变化 | `chart`（bar / line / pie / donut / area / stackedBar / scatter / heatmap / gauge） |
| 有序阶段、事件 | `timeline` |
| 有进度的流程 | `progress` |
| 排名 | `ranking` |
| 2–3 列方案对照 | `comparison` |
| 多列表格字段 | `table`（可 `sortable` / `filterable`） |
| 一条结论或警告 | `callout` |
| 下一步动作 | `actions` |
| 来源、引用 | `citations` / `source` / `footnotes` |
| 二维码 | `qr` |
| 网页 / 文章 / 仓库主页 | `link` |
| 直链下载文件（APK/ZIP/PDF/图片） | `file` |
| 若干张图 | `gallery` |
| 长附录 | `details` |
| 产物文件 | `artifact` |

裸 URL 不进正文。网页用 `link`，直链文件用 `file`，本地文件用 `send_file`；链接或文件是回复主角时必须出卡。

### 2.4 不该进块的东西

- 真正的代码、命令行、日志、diff：保持代码块。
- 散文式罗列、模块说明：用 Markdown，不要为了“结构化”而拆成块。
- 不要用块伪造工具事件。

### 2.5 提示词怎么注入

`cli/src/modules/common/richBlockInstruction.ts` 导出 `withRichBlockInstruction(prompt)`，
把一段“先选形状再写内容”的策略拼到 system prompt 末尾；`HAPI_RICH_BLOCKS=0` 可整体关掉。
Claude、Codex、grok、opencode 都接了这一步。**新 flavor 只要在 system prompt 里调一次即可**，
不要复制这段文字到各后端。

### 2.6 数学与图

- 公式：` ```math ` 或 ` ```latex ` 围栏。
- 流程图/结构图：` ```mermaid ` 围栏。

---

## 3. 产物文件

`artifact` 块只引用**会话工作区里真实存在的文件**：

```json
{"v":1,"type":"artifact","path":"docs/report.html","kind":"html","title":"报告"}
```

- `kind`：`markdown` / `text` / `html`。
- artifact 只收文本报告：图片、视频、音频、PDF、APK、压缩包一律拒绝；图片走 `display_image`/`gallery`，媒体走 `display_video`/`display_media`，下载走 `file`，本地文件走 `send_file`。`render_block` 会校验扩展名并嗅探文件头，PNG 改后缀也拦得住。
- HTML 在应用内按浏览器方式渲染：JavaScript、网络资源、iframe、表单、外部样式都生效；只关掉本机文件访问和 JavaScript 桥。相对路径资源拿不到（手机只收到这一个文件），要么内联，要么用绝对 URL。模型输出的 HTML 属于可执行内容，只打开可信报告。
- 先写文件，再发块；块本身不携带内容。
- 需要让用户直接拿到文件本体（APK、压缩包、大图）时，走第 1 节的 `display_media` 或分享链接。

---

## 4. 各 flavor 当前接线

| 能力 | Claude | Codex | Antigravity |
|---|---|---|---|
| MCP 桥 | HTTP MCP server，工具白名单 + `allowedTools` 自动放行 | 同一个 server，经 `hapi mcp` stdio 桥转发（含 `render_block`），逐工具给 `approval_mode` | 同一个 server，经 `hapi mcp` stdio 桥转发（含 `render_block`） |
| `display_image` / `display_video` / `display_media` | 有，allowedTools 自动放行 | 有，`approval_mode: prompt` | 有（仅 `AGY_LEAD_HAPI_MCP_TOOLS` 暴露，不自动放行） |
| `render_block` | 有 | 有（stdio 桥已补转发，`approval_mode: approve`） | 有（安全自动放行，受 `HAPI_RICH_BLOCKS` 控制） |
| rich block 提示词 | 注入 | 注入 | 注入（`withRichBlockInstruction` + `DISPLAY_*_PROMPT_AGY`） |
| tool result 图片自动可视化 | 有 | 无 | 支持 ACP 图片块（`AcpMessageHandler` 调 `registerGeneratedImageFromAcpBlock`） |

结论：Claude 的“什么都像东西”，靠的是 **工具全开放 + 提示词注入 + tool-result 自动提取** 三件事
同时成立；Codex 缺最后一环；Antigravity 现已补齐 `display_*`、`render_block`、系统提示词注入与 `happyMcpStdioBridge` 转发（待重新编译发布可执行文件后在新会话生效）。

---

## 5. 接新 flavor 的 checklist

1. **工具集**：把 `display_image`、`display_video`、`display_media`、`render_block` 加进该 flavor
   的启用名单（`startHappyServer` 的 `enabledTools`，或 `buildHapiMcpBridge` 的 `enabledTools`）。
   agy 需要同时扩 `AGY_SAFE_HAPI_MCP_TOOLS` 和 `AGY_LEAD_HAPI_MCP_TOOLS`。
2. **权限**：按模型可信度给 `approval_mode`。读本机任意文件属于敏感动作，Codex 用 `prompt`；
   agy 的 ACP 权限面要确认 `display_*` 会走审批，否则等于默认放开读盘。
3. **提示词**：system prompt 里调 `withRichBlockInstruction`；如果该 flavor 的工具名带前缀
   （`mcp__hapi__display_image`），在工具描述里写明它自己认得的名字，别照抄 Claude 的描述。
4. **tool-result 图片**：如果该 flavor 的工具结果里会出现 base64 图片，接一次
   `registerGeneratedImage`，并记得把 base64 从镜像日志里删掉。
5. **验证**：
   - 放一张 <25 MiB 的图，确认手机端出现图片而不是路径；
   - 放一个 40 MiB 的包，确认走分享链接而不是工具报错；
   - 发一个 `table` 块，确认渲染成表格；再故意写错一个字段，确认降级为代码块而不是报错刷屏。

---

## 6. 生成式界面（openui）

数据类回答走这条，比 hapi-block 省事：模型只交数据和意图，客户端定形态。

```openui
$agents = ["Claude", "Codex"]
cmp = Compare($agents, [["Token", "41M", "12M"], ["耗时(h)", "6.5", "3.2"]], "本周用量")
note = Note("Claude 单位时间产出更高，Codex 更省 token。", "结论")
root = Panel([cmp, note], "Agent 对比")
```

- 一张卡一层表面：`Panel` 给框、标题和动作条，里面的数据组件裸渲染，标题、分隔线、间距负责分组。不要 `Panel` 套 `Panel`。
- 15 个组件：容器 `Panel / Section / Row`，原子 `Text / Badge / Note / Button`，数据 `Compare / Trend / Rank / Breakdown / Kpi / Table / Timeline / Progress`。
- 每个数据组件自带 `view`；不写就按数据形状出，用户点卡片右上「版式」当场换，切换只换渲染、不重新请求模型。
- 组件是抽出来的结构，不是套在正文外的壳：一句话本来要列一串相关数字，就把那句换成对应组件（前后对比用 `Compare` + `view: "delta"`、进度用 `Progress`、时间用 `Trend`、构成用 `Breakdown`、排名用 `Rank`、明细用 `Table`；没有关系的数字才用 `Kpi`），正文继续说怎么做的、为什么。组件已经说过的数字，正文不再重复。
- 只有整条回复就是一份要留存、导出或转发的交付物时，才用一个 `Panel` 包起来：短标题、可选一句 lead（≤40 字）、组件、`需要你：…`。Panel 里不写解释段落，解释放在组件周围的正文里。
- 没有结构、没有数据就干脆不出 openui 块，普通 Markdown 才是对的；别把散文装扮成卡片。
- 画了 `Panel` 就过闸门：`render_ui` 出卡前跑 `auditConclusionCard`，lead 不在首位、超 6 句 / 220 字、卡里出现路径或 URL、缺 `需要你：` 行，直接拒收并回一句改法。组件渲染成功后，工具回执会明说“别再复述这些数字”。
- 解析失败退回代码块；单个节点失败只坏那一块，兄弟节点照常渲染。
- 各 flavor 的提示词由 `shared/src/openuiPrompt.ts` 生成，组件表在测试里和注册表对齐，加组件不会漏写文档。
- 字段契约见 [guide/openui.md](./guide/openui.md)。

## 7. 常见坑

- **字节进消息体**：把 base64 塞进消息会让 transcript 和历史拉取暴涨，客户端也会卡。
- **id 复用**：`generated-image` 的 id 必须唯一；复用会被 ETag 缓存成旧图。
- **块里放代码**：渲染器不执行内容，但用户读起来会误以为是可复制代码。
- **块过大**：32 KiB 上限，超了整块降级。大表格改用 `details` 或拆多块。
- **路径写相对路径**：`display_*` 只认绝对路径；`artifact` 认会话工作区相对路径。
- **工具名硬编码**：Claude 是 `mcp__hapi__display_image`，Codex 是 `functions.hapi__display_image`，
  其它后端可能是裸名。提示词里只说“display_image 这个工具”，让后端自己映射。
