# 上游同步手册（本 fork）

目标：吸收 tiann/hapi 上游的功能改进，同时保住本 fork 的富表达、安卓端、会话调度、agy 主导等改动。

## 为什么不整包 merge

2026-12-04 实测：把上游 `origin/main`（0.37.1，2026-12-03，领先 291 个提交）并入 `integrate/upstream-fixes-2026-12-03`：

- 冲突文件 227 个；热点：`hub/src/store`（21）、`shared/src`（10）、`hub/src/sync`（9）、`cli/src/agent`、`android`、`web`。
- 数据库迁移链正面冲突：本 fork `SCHEMA_VERSION = 49`，上游独立演进到 36；两边的 `migrateFromV*` 编号和语义不同，整包合并会把迁移顺序搅乱，有损坏生产库的风险。
- 冲突全部保留本 fork 后，CLI 仍有 410 个类型错误（对 11-29 版本实测），来自上游文件引用上游版协议（sessionFactory、opencode、apiMachine、shared index 等）。继续硬修的工作量约等于重写 hub 核心。

结论：整包合并不可取。走逐特性移植。

## 推荐流程（agy ACP 移植就是样板）

1. 选一个上游提交或一组内聚提交，先在独立 worktree/分支上做：
   ```bash
   git worktree add C:/hapi-port -b port/<feature> integrate/upstream-fixes-2026-12-03
   ```
2. 只搬这个特性需要的文件；不要顺手升级共享协议。
3. 适配本地类型和权限模式（上游常比本 fork 新，例如权限模式、shared 协议字段）。
4. 类型检查 + 目标测试 + 受影响区域回归，全绿再合回集成分支：
   ```bash
   cd cli && bun run typecheck
   bun x vitest run src/<feature>
   ```
5. 构建单文件 exe（跳过 tunwg 下载）：
   ```bash
   bun run build:web
   (cd hub && bun run generate:embedded-web-assets)
   (cd cli && bun run build:exe:allinone)
   ```
6. 部署前备份 hapi.db，重启 hub/runner，验证迁移版本和手机连接。

## 预检上游冲突

合并前先看冲突面，不动工作区：

```bash
bash scripts/upstream-merge-check.sh origin/main
```

脚本用 `git merge-tree` 输出冲突文件清单，按目录聚合。

## 分区策略

- `android/`、`web/`：本 fork 自有，整树保留，不吸收上游同名目录（上游安卓是另一条产品线）。
- `hub/src/store/`、`hub/src/sync/`、`shared/src/`：核心协议与数据库，按特性小步改，禁止整包替换。
- `cli/src/agent/`、`cli/src/claude/`、`cli/src/codex/`：与 shared 强耦合，同样按特性。
- `docs/`、`website/`、`e2e/`：冲突少，可整目录吸收。
- 外观/排版类改动：默认不吸收，避免与现有设计规范冲突。

## 已知待吸收清单

见 `~/.claude/projects/C--Users---/memory/project_hapi_upstream_backlog.md`（0.34.2→0.36.5 逐条状态）。每搬完一条，在该文件更新状态并补测试。
