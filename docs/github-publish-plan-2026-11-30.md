# HAPI GitHub 安全推送方案（2026-11-30）

> 本文记录 2026-11-30 的只读盘点和执行方案。方案编写阶段没有 commit、push、修改 remote、修改 CI、添加 secret、连接生产数据库或重启 Hub；本地发布准备在独立 worktree 执行。
>
> 盘点时间：2026-11-30 11:41（UTC+8）。工作区由多个会话共享，执行前必须重新盘点。

## Top 建议

1. **使用个人 fork + 官方 upstream。** 当前 `origin` 已指向官方仓库 `tiann/hapi`，没有个人 fork 远端。先建 fork，再把官方仓库保留为 `upstream`，个人 fork 作为 `origin`。
2. **首次只推功能分支，不推 `main`，不推 `v*` 标签。** 当前分支落后官方主线 198 个提交，直接推主线会触发 Pages、GHCR、自动合并等流程；推 `v*` 标签会触发 npm 发布和 Homebrew 更新。
3. **源码和发布包分轨。** APK、AAB、EXE、审计截图、日志、数据库、本地配置全部留在本地或发布渠道。HAPI APK 已发用户，继续走 Release 或现有外部下载入口，禁止混进源码提交。
4. **先修 46 个文件的行尾空白。** 当前 `git diff --check` 报告 22,987 处错误，其中 45 个文件是 CRLF，仓库 HEAD 使用 LF。只规范化本次要提交的文件。
5. **内部运维文档默认不公开。** `docs/local-operations.md`、公网入口方案、Android 交接单包含内网/Tailscale/VPS 地址和本机路径。保留本地版，或彻底脱敏后再提交公开版。
6. **保留 AGPL-3.0 和字体 OFL。** 发布修改版时保留原许可证、作者信息、修改日期和源码入口；JetBrains Mono 字体必须连同 `OFL.txt` 一起提交。
7. **验证通过后再授权推送。** 至少完成类型检查、全量测试、Android 单测/构建/lint、fixtures 漂移检查、文档构建、暂存区 secrets 复核和 push dry-run。

**证伪条件：** 如果曹大人明确要把 HAPI 做成完全独立产品、放弃 upstream PR 和自动同步，则独立仓库更合适；否则 fork + upstream 的维护成本最低。

---

## 1. 仓库盘点事实

### 1.1 Git、分支和远端

| 项目 | 观察结果 |
|---|---|
| 仓库根目录 | `<repo-root>` |
| 当前分支 | `sync/upstream-0.34.2` |
| 当前 HEAD | `e224d527304b4dc7b53bb94cc02ba88b9d8f5e6c` |
| HEAD 描述 | `v0.34.2-9-ge224d527-dirty` |
| 当前分支跟踪 | 无上游跟踪 |
| `origin` fetch | `https://github.com/tiann/hapi.git` |
| `origin` push | `https://github.com/tiann/hapi.git` |
| `upstream` 远端 | 不存在 |
| 本地 `main` | `172c1267`，相对 `origin/main` ahead 2、behind 434 |
| 当前分支相对 `origin/main` | ahead 9、behind 198 |
| 共同祖先 | `6712e19d`，即 `v0.34.2` |
| `origin/main` 描述 | `v0.36.5-30-g201042a6` |
| 本地标签 | `local-0.30.7-android-ui`、`local-0.30.7-ui`，以及 upstream 的 `v*` 标签 |
| GitHub CLI | 当前环境没有 `gh`，因此没有验证 GitHub 登录身份和写权限 |
| Git 作者 | 当前配置使用曹大人姓名和 QQ 邮箱；提交推送后作者邮箱会公开 |

**结论：** 当前远端配置支持把 `tiann/hapi` 当 upstream 使用。当前没有个人 fork 远端，也没有独立仓库远端。`origin` 的写权限未验证，不能把“URL 可配置”当成“有权限推官方仓库”。

**证伪条件：** 如果 GitHub 仓库设置明确显示曹大人对 `tiann/hapi` 有写权限，并且用户明确授权直接维护官方仓库，才可以重新评估直推方案；默认仍走个人 fork。

### 1.2 工作树规模

盘点快照共 786 个变更路径：

- 248 个已跟踪文件有未暂存修改。
- 2 个字体文件已暂存。
- 536 个未跟踪文件。
- 未跟踪文件总体积约 **1,230.97 MiB**。
- 已跟踪未暂存差异约 **+39,780 / -19,483 行**。

按顶层目录统计：

| 目录 | 变更路径数 |
|---|---:|
| `android/` | 522 |
| `hub/` | 102 |
| `cli/` | 56 |
| 根目录 | 54 |
| `shared/` | 15 |
| `web/` | 15 |
| `docs/` | 9 |
| `.workbuddy/` | 11 |
| `website/` | 2 |

已暂存内容只有两个 JetBrains Mono 字体：

- `android/app/src/main/res/font/jetbrains_mono_bold.ttf`：210,988 bytes。
- `android/app/src/main/res/font/jetbrains_mono_regular.ttf`：208,576 bytes。
- 对应 `android/app/src/main/assets/fonts/OFL.txt` 尚未跟踪，必须和字体一起提交。

### 1.3 大文件、APK 和构建产物

| 类别 | 数量/体积 | 当前状态 |
|---|---:|---|
| 根目录 APK | 10 个，199,953,479 bytes（约 190.69 MiB） | 未跟踪，现有 `.gitignore` 未覆盖 |
| `cli/dist-new` EXE | 2 个，358,541,824 bytes（约 341.93 MiB） | 未跟踪，现有 `.gitignore` 未覆盖 |
| `.workbuddy` Bun EXE + ZIP | 2 个，125,904,494 bytes（约 120.07 MiB） | 未跟踪，本地工具缓存 |
| Android 审计截图和媒体 | 数百个文件，包含 PNG、XML、MP3、MP4、dump | 未跟踪，应保留本地 |
| Android build 输出 | `android/app/build`、`android/build` 等 | 已被忽略 |
| CLI 正式构建输出 | `cli/dist-exe` | 已被忽略 |
| Web 构建输出 | `web/dist` | 已被忽略 |
| 依赖目录 | 各 workspace 的 `node_modules` | 已被忽略 |

根目录 APK 包括 `hapi-0.30.7-local.*.apk`、`hapi-0.30.7-diag-release.apk` 和 `tmp246.apk`。`android/app/build/outputs` 下还有 debug、release、androidTest APK，这些构建产物同样不能进入源码历史。

### 1.4 历史大对象

对本地所有可达引用做了对象盘点：

- 可达对象记录约 40,013 条。
- blob 记录约 17,981 条。
- blob 总体积约 557,617,801 bytes。
- 最大对象是 `cli/tools/archives/ripgrep-x64-win32.tar.gz`，约 11.98 MB。
- 历史中没有发现 APK、AAB、IPA、keystore、JKS、SQLite 或 `.db` 路径。
- 唯一敏感文件名候选是已跟踪的 `android/app/google-services.json.example`，属于占位示例。

现有 `cli/tools/archives/` 下的工具包是 upstream 构建输入，单个约 4.5–12 MB，可以继续跟踪，不需要为本轮改动迁移 LFS。

### 1.5 行尾空白

`git diff --check` 当前退出码为 2：

- 46 个文件被点名。
- 共 22,987 处行尾空白/EOF 错误。
- 45 个文件工作树使用 CRLF，HEAD 使用 LF。
- 另一个文件 `SessionSorting.kt` 在 EOF 多了一个空行。
- 这些文件没有实际行尾空格，错误主要来自 CRLF。

仓库没有 `.gitattributes`，`core.autocrlf=false`。本次只规范化已修改且准备提交的文件，避免全仓换行重写。

### 1.6 敏感信息和本地配置

现有 `.gitignore` 已覆盖：

- `node_modules`、`dist`、`dist-exe`、Android `build`、`.gradle`、`.kotlin`。
- `.env`、`.env.*`、日志。
- `*.keystore`、`*.jks`。
- `android/local.properties`。
- 真实 `android/app/google-services.json`。

现有规则漏掉：

- 根目录 `*.apk`、`*.aab`。
- `cli/dist-new/`。
- `.workbuddy/`。
- `android/audit-*/`。
- 根目录和 `android/` 下的审计截图、XML dump、JSON dump。

本地敏感/运维内容：

- `android/local.properties` 存在，仅包含 `sdk.dir`，已被忽略。
- `.claude/` 当前只看到本地 worktrees，已被忽略。
- `hub/logs/` 存在，已被忽略。
- `docs/local-operations.md` 包含内网、Tailscale、VPS 地址和本机路径。
- `docs/hapi-public-access-plan.md` 包含公网入口、VPS 拓扑、Tailscale 地址、本机配置路径和 token 占位说明。
- `docs/android-handoff-2026-11-30.md` 包含局域网地址、公网入口、发布状态和本机路径。
- `docs/web-mobile-parity-2026-11-30.md` 未发现上述敏感模式，可作为公开技术文档候选。
- `android/DEV-GUIDE.md` 未发现敏感模式，可作为公开开发文档候选。

对当前已跟踪和未跟踪文本文件做了模式扫描，共扫描 3,565 个文本文件。初扫得到 37 个模式命中，脱敏复核后均为测试桩、占位符、变量名、示例 URL 或 `task-*` 通知标签误报；没有确认真实凭据。被忽略的本地文本/配置另行扫描 11 个文件，没有模式命中。

**限制：** 本轮没有运行 gitleaks，也没有验证 GitHub 端的 secret scanning。正式推送前仍需对暂存区做一次专门扫描。

**证伪条件：** 如果 gitleaks、GitHub secret scanning 或人工复核发现真实 token/私钥，立即停止推送，并按密钥泄露流程处置；换密钥需要先得到曹大人授权。

### 1.7 LICENSE 和第三方许可

- 根目录 `LICENSE` 是 GNU AGPL v3 全文，当前没有修改。
- `cli/package.json`、`web/package.json`、`website/package.json` 声明 `AGPL-3.0-only`。
- `SECURITY.md` 指向 upstream 的安全公告入口。
- JetBrains Mono 字体使用 SIL Open Font License 1.1，`OFL.txt` 已存在但尚未跟踪。
- README 保留了 HAPI 对 Happy 的署名和来源说明。

发布修改版时需要保留 AGPL 许可、原作者信息、修改日期和对应源码入口。字体必须保留版权声明和 OFL 全文。

---

## 2. 仓库策略

### 2.1 推荐：fork + upstream

适用目标：

- 持续吸收 `tiann/hapi` 的上游更新。
- 保留公开 forks/PR 能力。
- 在个人空间保存 Android、Hub、CLI、Web 的本地改动。
- 避免误推官方仓库。

执行时的远端布局：

| 远端 | 用途 |
|---|---|
| `origin` | 曹大人的个人 fork |
| `upstream` | `https://github.com/tiann/hapi.git` |

当前 `origin` 是官方仓库，所以执行阶段需要先重命名，再添加个人 fork。该动作本轮不执行。

### 2.2 独立仓库

适用目标：

- HAPI 本地版本作为独立产品长期发展。
- 不再依赖 upstream PR、issue 和自动同步。
- 愿意自行承担后续合并和升级成本。

独立仓库需要新建 GitHub 仓库和新远端。可以从审核通过的源码提交用 `git archive` 导出干净快照，再在新仓库初始化；这样可以不带本地提交邮箱历史，但会失去 upstream 历史关联。AGPL、版权、修改声明和源码义务仍然保留。

**当前远端实际支持情况：** 现有配置没有独立仓库远端。选择独立仓库时，不要在当前工作树里直接 `git init` 或覆盖现有 `.git`。

### 2.3 远端配置命令（仅方案，未执行）

```bash
# 先由曹大人在 GitHub 创建个人 fork
git remote rename origin upstream
git remote add origin <PERSONAL_FORK_URL>
git fetch origin
git fetch upstream
git remote -v
```

如果曹大人选择保留 `origin=官方仓库`，也可以改成添加 `fork` 远端；默认推荐上表的惯例布局。

---

## 3. 分支与提交分组

### 3.1 分支

当前分支基于 `v0.34.2`，包含 9 个本地提交，落后官方主线 198 个提交。首次发布先保留这条历史，避免 rebase 或 reset。

建议执行阶段从当前 HEAD 新建：

```bash
git switch -c local/publish-2026-11-30
```

首次只推这个功能分支。后续同步使用 merge，不使用 rebase：

```bash
git fetch upstream
git merge upstream/main
```

如果以后要向上游提 PR，再从最新 `upstream/main` 新建干净分支，按功能 cherry-pick 或重新整理提交。当前 9 个本地提交中包含 baseline 和 merge，直接当 upstream PR 会形成超大改动。

**证伪条件：** 如果曹大人要求首个版本必须基于最新 upstream，则先保存当前工作树补丁和源码备份，再在独立分支重放改动；不要在当前脏工作树上直接 merge/rebase。

### 3.2 提交分组

| 顺序 | 建议提交 | 范围 | 说明 |
|---:|---|---|---|
| 1 | `chore(android): bundle JetBrains Mono fonts` | 两个已暂存 TTF + `OFL.txt` | 字体和许可必须同提交 |
| 2 | `chore: ignore local release and audit artifacts` | `.gitignore` | 只加规则，不提交被忽略产物 |
| 3 | `feat(android): refine chat, sessions and themes` | Android UI、资源、相关测试、`DESIGN.md`、`README.md` | 提交前移除本地运维文档引用 |
| 4 | `feat(android): add schedules, notifications and media workflows` | schedule/notify/files 源码和测试、`DEV-GUIDE.md` | 审计截图和 dump 不进入提交 |
| 5 | `feat(hub): add schedule and session-job engines` | Hub store、migration、sync、routes、测试 | 数据库 migration 代码可提交；本轮不连接或修改生产 DB |
| 6 | `feat(cli): expose schedule and session-job commands` | CLI commands、modules、runner、测试 | 与 Hub API 保持同一功能边界 |
| 7 | `feat(shared,web): align orchestration contracts and notices` | shared schemas/types/tests、Web 源码/tests | 共享契约和依赖它的 Hub/CLI 改动应保持可构建；必要时合并为原子提交 |
| 8 | `chore(deps): update ws, katex and test tooling` | `package.json`、`bun.lock`、`web/package.json`、`website/package.json`、`website/bun.lock` | 复核 website 移除 vitest 是否有意 |
| 9 | `docs: publish public guides and audit` | `docs/guide/*`、`docs/web-mobile-parity-2026-11-30.md`、本方案 | 本地运维文档和交接单不进入公开提交 |

当前 Web 会话树相关功能已经在 HEAD 的提交中；未暂存的 Web 改动主要是 orchestrator notice 和附件/契约配套，不要重复提交同一功能。

### 3.3 暂存方式

禁止使用 `git add .` 或 `git add -A`。按路径组暂存，并在每组提交前检查暂存区。

```bash
# 第 1 组：字体（两个字体已在暂存区）
git add -- android/app/src/main/assets/fonts/OFL.txt
git diff --cached --name-status
git commit -m "chore(android): bundle JetBrains Mono fonts"

# 第 2 组：忽略规则
git add -- .gitignore
git commit -m "chore: ignore local release and audit artifacts"

# 第 3–4 组：Android 源码和公开文档
git add -- android/app/src android/core/data/src android/core/protocol/src
git add -- android/DESIGN.md android/README.md android/DEV-GUIDE.md

# 第 5–7 组：Hub / CLI / Shared / Web
git add -- hub/src
git add -- cli/src
git add -- shared/src web/src

# 第 8 组：依赖和锁文件
git add -- package.json bun.lock cli/package.json web/package.json
git add -- website/package.json website/bun.lock

# 第 9 组：公开文档
git add -- docs/guide
git add -- docs/web-mobile-parity-2026-11-30.md
git add -- docs/github-publish-plan-2026-11-30.md
```

每个功能组提交前都要运行：

```bash
git diff --cached --name-status
git diff --cached --stat
git diff --cached --check
```

---

## 4. 明确不推送清单

### 4.1 密钥和凭据

- `.env`、`.env.*`、`.env*.local`。
- `CLI_API_TOKEN`、JWT secret、访问 token、provider API key。
- Firebase 真实 `google-services.json`。
- keystore、JKS、P12、PFX、PEM 私钥。
- Android 签名密码、key alias、上传密钥。
- npm token、Homebrew token、OpenAI key、Telegram bot token、APNs/FCM 凭据。
- GitHub token、SSH 私钥。

### 4.2 本地配置和内部文档

- `.claude/settings.local.json`、`.claude/worktrees/`。
- `.workbuddy/`。
- `.vnext/`。
- `android/local.properties`。
- `docs/local-operations.md`。
- `docs/hapi-public-access-plan.md`。
- `docs/android-handoff-2026-11-30.md`。
- `AGENTS.md` 中指向本地运维文档的新增链接。
- `android/README.md`、`android/DEV-GUIDE.md` 中指向未公开本地运维文档的链接。

这些文件可以保留在本地。若必须公开，先删除真实地址、主机名、Tailscale/VPS 拓扑、本机用户名和路径、token 值，并用通用示例替换。

### 4.3 数据和日志

- SQLite、`.db`、`.sqlite`、session store、消息数据库。
- `hub/logs/`。
- 通知 dump、SSE dump、`notify_dump.txt`。
- `sched_snap.json`、`check.json`、`design-profile.json` 等审计快照。
- 用户上传、下载测试文件、聊天附件、设备日志。

### 4.4 构建和发布产物

- 所有 APK、AAB、IPA。
- 所有 EXE、ZIP、JAR、编译产物。
- `cli/dist-new/`、`cli/dist-exe/`。
- `android/**/build/`、`web/dist/`、`docs/.vitepress/cache/`。
- `node_modules/`、coverage、test-results、playwright-report。
- `.gradle/`、`.kotlin/`、DerivedData、xcresult。

### 4.5 审计物料

- 根目录 `*.png`、`*.xml` 审计 dump。
- `android/*.png`、`android/*.xml`、`android/*.json` 审计文件。
- `android/audit-*/`。
- 数百张真机截图、录屏素材、测试媒体。

少量经过筛选、确实用于公开文档的截图可以提交到 `docs/assets/`；当前审计目录整体不提交。

---

## 5. 大文件与 Release 产物

| 产物 | 推荐位置 | 说明 |
|---|---|---|
| Android 签名 APK/AAB | GitHub Release 或现有外部下载入口 | 附版本号、versionCode、源码 commit、SHA-256；已经发用户的包继续沿用原渠道 |
| Android debug/diagnostic APK | 本地或私有 artifact | 明确标注非正式签名版，禁止当正式 release 分发 |
| CLI 各平台可执行文件 | 现有 `release.yml` 的 GitHub Release 流程 | 当前工作流会打包并上传；不要提交 `cli/dist-new` 或 `cli/dist-exe` |
| Bun EXE/ZIP | 本地工具缓存 | 可从官方来源重新获取，禁止提交 |
| 审计截图和媒体 | 本地或外部 artifact 存储 | 不进入 Git 历史；公开文档只选少量必要图片 |
| 字体 TTF | 源码仓库 | 体积小，属于应用资源；连同 OFL 提交 |
| `cli/tools/archives/` 现有工具包 | 保持源码仓库现状 | 属于上游构建输入，单个小于 12 MB |

### LFS 使用边界

- APK/AAB/EXE 的发布分发优先使用 Release 或外部下载，不使用 LFS。
- LFS 适合必须版本化的大型源素材、数据集、二进制输入。
- LFS 会增加克隆带宽和存储配额，不能替代 Release 下载通道。

### 发布闸门

- 不推送 `v*` 标签，直到 npm 发布和 Homebrew 更新得到明确授权。
- 不手动触发 Android official build，除非签名密钥、Firebase 配置和发布渠道都已确认。
- 对外发布 APK、Release 或下载链接前再次确认；发布动作会长期公开。

---

## 6. CI、权限和 secret 建议

### 6.1 当前工作流

| 工作流 | 触发 | 风险点 |
|---|---|---|
| `test.yml` | 所有 push / PR | 类型检查、全量测试、E2E、集成、Windows 测试 |
| `android.yml` | `main` push 或相关 PR | Android 单测、debug APK、lint、模拟器测试 |
| `fixtures.yml` | `main` push 或相关 PR | 重新生成 fixtures 并拒绝漂移 |
| `ios.yml` | `main` push 或相关 PR | iOS 构建和测试 |
| `webapp.yml` | `main` push 且涉及 Web | 部署 GitHub Pages，写入 `app.hapi.run` CNAME |
| `push-relay-image.yml` | `main` push 且涉及 relay/根配置 | 发布 GHCR 镜像 |
| `release.yml` | `v*` tag push | npm Trusted Publishing、GitHub Release、Homebrew token |
| `android-release.yml` | 手动，且 `github.ref == main` | Firebase 配置和 Android 签名密钥 |
| auto-merge / bot workflows | review、issue、comment、schedule | 使用 token 或 provider key，可能自动合并或调用外部模型 |

### 6.2 首次推送策略

- 只推 `local/publish-2026-11-30` 功能分支。
- 不推 `main`，避免 Pages、GHCR 和 main-only 构建流程。
- 不推任何 `v*` 标签。
- 不向 fork 复制 Android 签名密钥、Firebase 配置、npm/Homebrew/OpenAI token。
- 公开 fork 前审查 `pull_request_target` 工作流，确保它们不会在不可信 PR 上下文中泄露 secret。

### 6.3 权限建议

- 测试类工作流使用 `contents: read`。
- `pages: write` 只给 Pages 部署工作流。
- `packages: write` 只给 relay 镜像发布工作流。
- `contents: write` 和 `id-token: write` 只给正式 release 工作流。
- 正式发布 secret 放入 GitHub Environment，并配置审批人。
- 分支保护要求必需检查通过、禁止 force push、要求 review。
- 启用 GitHub secret scanning 和 push protection。
- fork 的 PR 默认不提供 secrets；需要发布权限的任务只在受控主线执行。

### 6.4 当前 CI 引用的 secret/variable 名称

本轮只读取名称，没有读取值：

- Android：`ANDROID_GOOGLE_SERVICES_JSON`、`HAPI_UPLOAD_KEYSTORE_BASE64`、`HAPI_UPLOAD_KEYSTORE_PASSWORD`、`HAPI_UPLOAD_KEY_ALIAS`、`HAPI_UPLOAD_KEY_PASSWORD`、`ANDROID_FIREBASE_PROJECT_ID`。
- Release：`HOMEBREW_TAP_TOKEN`、`GITHUB_TOKEN`。
- Auto merge：`AUTO_MERGE_TOKEN`、`AUTO_MERGE_APPROVER`、`AUTO_MERGE_REQUIRED_CHECKS`。
- Bot/AI 工作流：`OPENAI_API_KEY`、`OPENAI_BASE_URL`、`HAPI_BOT_LOGINS`、`OPENAI_MODEL`、`OPENAI_EFFORT`。
- GHCR：`GITHUB_TOKEN`。

**证伪条件：** 如果 fork 的首个目标就是正式发布主线，则必须先完成 Pages 域名、GHCR namespace、npm trusted publisher、Android 签名和 release 审批配置；未完成前仍只推功能分支。

---

## 7. 从当前工作树到可推送状态的最小步骤

### 步骤 0：重新盘点并备份

```bash
git status --short --branch --untracked-files=all
git remote -v
git branch -vv --all
git log --oneline --decorate --graph -20
git rev-list --left-right --count main...origin/main
git rev-list --left-right --count origin/main...HEAD
```

可选本地备份：

```bash
git bundle create ../hapi-pre-publish-2026-11-30.bundle --all
```

`git bundle` 只包含 Git 引用和历史，不包含未跟踪文件。本方案不删除任何未跟踪文件。

### 步骤 1：新建发布分支

```bash
git switch -c local/publish-2026-11-30
```

### 步骤 2：补忽略规则和本地排除

在 `.gitignore` 增加以下规则，并在提交前检查匹配范围：

```gitignore
# Local release packages
/*.apk
/*.aab

# Local tool downloads and workspace helpers
/.workbuddy/
/cli/dist-new/

# Local UI/device audit artifacts
/android/audit-*/
/android/*.png
/android/*.xml
/android/*.json
/*.png
/ui.xml
/v*.xml
/w*.xml
/m*.xml
/t*.xml
```

本地专属文档可写入 `.git/info/exclude`，该文件不会推送：

```gitignore
/docs/local-operations.md
/docs/hapi-public-access-plan.md
/docs/android-handoff-2026-11-30.md
```

如果这些文档要公开，先脱敏，再从本地排除列表中移除。不要为了让工作树“干净”而删除它们。

验证忽略规则：

```bash
git check-ignore -v hapi-0.30.7-local.274.apk
git check-ignore -v cli/dist-new/bun-windows-x64/hapi-49.exe
git check-ignore -v .workbuddy/tools/bun/bun.exe
git check-ignore -v android/audit-173/a11y_state.png
```

### 步骤 3：修复行尾空白

只处理 `git diff --check` 点名的文件：

```bash
python - <<'PY'
import re
import subprocess
from pathlib import Path

result = subprocess.run(
    ["git", "diff", "--check"],
    capture_output=True,
    text=True,
    encoding="utf-8",
    errors="replace",
)
files = sorted(set(re.findall(
    r"^(.+?):\d+: (?:trailing whitespace|space before tab in indent|new blank line at EOF)\.",
    result.stdout,
    re.MULTILINE,
)))
for name in files:
    path = Path(name)
    data = path.read_bytes().replace(b"\r\n", b"\n").replace(b"\r", b"\n")
    path.write_bytes(data.rstrip(b"\n") + b"\n")
print(f"normalized {len(files)} files")
PY

git diff --check
```

预期 `git diff --check` 退出码为 0。不要全仓批量转换未修改文件。

### 步骤 4：处理文档引用

- 保留本地运维文档，或另写脱敏公开版。
- 从准备提交的 `AGENTS.md`、`android/README.md`、`android/DEV-GUIDE.md` 中移除指向未公开文档的链接。
- `docs/web-mobile-parity-2026-11-30.md` 和 `android/DEV-GUIDE.md` 可以作为公开文档候选。
- 本方案可以作为公开流程文档。

### 步骤 5：生成 fixtures

共享协议或 Web 消息管线有改动，必须执行：

```bash
bun install --frozen-lockfile
bun run gen:fixtures
git status --short shared/fixtures
```

如果生成结果有变化，把生成文件纳入对应 Shared/Web 提交。`shared/fixtures/**` 是生成产物，禁止手改。

### 步骤 6：按组暂存和提交

使用第 3 节的路径组。每组提交前检查：

```bash
git diff --cached --name-status
git diff --cached --stat
git diff --cached --check
```

确认暂存区没有 `.apk`、`.aab`、`.exe`、`.zip`、`.db`、`.log`、`build/`、`dist-new/`、`.workbuddy/`、`audit-*/`。

### 步骤 7：运行验证

根目录：

```bash
bun install --frozen-lockfile
bun typecheck
bun run test
bun run test:cli:integration
```

Android：

```bash
cd android
./gradlew :core:protocol:test :core:data:testDebugUnitTest :app:testDebugUnitTest
./gradlew :app:assembleDebug :app:lintDebug
cd ..
```

文档和网站：

```bash
bun run --cwd docs docs:build
bun run --cwd website build
```

Secret 复核：

```bash
# 如果环境已有 gitleaks
gitleaks protect --staged --verbose

# 无论是否安装扫描器，都要人工检查暂存差异
git diff --cached
```

当前审计没有运行 gitleaks，也没有运行上述测试和构建。执行阶段必须取得真实输出；失败时先修复本轮改动，再继续。

### 步骤 8：推送前最终检查

```bash
git status --short --branch --untracked-files=all
git diff --check
git diff --cached --check
git diff --cached --name-status
git diff --cached --stat
git ls-files --others --exclude-standard
```

预期：

- 暂存区只包含审核过的源码、测试、锁文件和公开文档。
- 未跟踪列表只剩本地忽略项或明确保留的本地产物。
- 两个字体有对应 OFL。
- `LICENSE` 未被修改。
- 22,987 处行尾错误已清零。
- fixtures 无漂移。
- secrets 扫描无真实凭据。

### 步骤 9：配置 fork 远端并 dry-run

这一步会修改 remote 并发起网络认证，必须得到曹大人授权后执行：

```bash
git remote rename origin upstream
git remote add origin <PERSONAL_FORK_URL>
git fetch origin
git fetch upstream
git remote -v

git push --dry-run origin local/publish-2026-11-30
```

dry-run 通过后，实际推送仍需一次明确授权：

```bash
git push --set-upstream origin local/publish-2026-11-30
```

禁止 `--force`、禁止推 `main`、禁止推 `v*` 标签。

### 步骤 10：推送后核对

```bash
git ls-remote --heads origin local/publish-2026-11-30
git fetch origin local/publish-2026-11-30
git rev-parse HEAD
git rev-parse FETCH_HEAD
```

两个 commit SHA 必须一致。随后检查 GitHub Actions；失败时只修复当前分支，不改 CI、不加 secret、不推官方仓库。

---

## 8. 风险与证伪条件

| 判断 | 证伪条件 |
|---|---|
| fork + upstream 最适合当前目标 | 曹大人明确选择独立产品路线，并接受自行同步 upstream |
| 当前 `origin` 适合作为 upstream | GitHub 上确认该地址属于其他仓库，或用户另有长期维护仓库 |
| 首次推功能分支最安全 | 已完成 Pages、GHCR、release、自动合并和密钥配置，并明确授权推主线 |
| 当前未发现真实凭据 | gitleaks、GitHub scanning 或人工复核发现真实 token/私钥 |
| 当前改动可以发布 | 类型检查、测试、Android 构建/lint、fixtures 或文档构建失败 |
| 历史没有大包泄露 | 对实际要推的 ref 重新扫描发现 APK、数据库、密钥或超限文件 |
| 本地运维文档应保留私密 | 曹大人明确要求公开，并完成地址、路径、拓扑和凭据脱敏 |

## 最后：Top 建议

**先建个人 fork，保留官方仓库为 upstream；只推 `local/publish-2026-11-30` 功能分支。** 提交前先补忽略规则、修复 46 个文件行尾、隔离内部运维文档，再按 Android、Hub/CLI、Shared/Web、依赖、文档分组提交。APK 和 CLI 可执行文件走 Release 或外部下载，禁止进入 Git。测试、fixtures、文档构建、secret 扫描和 dry-run 全部通过后，再单独授权实际 push。
