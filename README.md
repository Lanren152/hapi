# HAPI — Android-first companion fork

[![Test](https://github.com/Lanren152/hapi/actions/workflows/test.yml/badge.svg?branch=release/0.30.7-local)](https://github.com/Lanren152/hapi/actions/workflows/test.yml)
[![License: AGPL-3.0-only](https://img.shields.io/badge/license-AGPL--3.0--only-blue.svg)](LICENSE)

This is a community fork of [HAPI](https://github.com/tiann/hapi) focused on the
native Android companion. HAPI remains a local-first control plane for coding
agents: the hub, CLI and agent sessions stay on your machine, while the phone is
the primary remote surface. Compared with upstream, this fork spends its effort
on the Android client: child-session orchestration, offline media, large
attachments, long-conversation ergonomics and accessibility.

> This fork is source-preview software. It is not an official HAPI release, and
> it does not publish an App Store or Google Play build.

## Download

- [Releases](https://github.com/Lanren152/hapi/releases) — local-signed sideload builds, not Play Store packages.

The APK keeps the same local signing certificate as the previous sideload builds,
so installing over an existing copy should preserve app data. Uninstall first if
Android reports a signature mismatch.

## 中文简介

这个分支把 Android 伴侣端作为主要产品面，重点补强手机上的会话编排、子窗口追溯、媒体离线、长会话交互和无障碍。Hub、CLI 和 Agent 仍然跑在用户自己的电脑上，数据不经过第三方账号服务器。

富表达渲染是这个分支和上游的主要差异之一：Agent 输出的结构化块（图表、表格、指标、时间线等 22 种）在 Android 端原生渲染，支持逐柱读屏、表格横滑与全屏预览、图例切换；聊天表面统一按阅读排版，Agent 回复直接铺在页面上，只有用户消息用气泡；非法块自动回退普通代码块；生成式界面（`openui`）再补一张按数据换形态的卡。聊天主时间线保留正文、图片与交互卡，思考、工具与终端收进会话级过程总览和单轮步骤详情（尾行「过程 · N 步」直达）；连续生成的图片叠成微信式的一张卡（当前这张居中、两侧露邻居边，左右滑翻页，点开看全图）；等待授权时状态条直接打开审批面板，逐条允许或拒绝。会话列表支持多选与按子树批量归档、清理。详见 [`docs/guide/rich-blocks.md`](docs/guide/rich-blocks.md) 与 [`docs/guide/openui.md`](docs/guide/openui.md)。

当前源码已经公开，默认分支为 `release/0.30.7-local`。这个分支保留上游 AGPL-3.0 许可证、作者署名和修改说明。

## What this fork adds

The Android client is not a thin remote control in this fork. It carries the
workflows that are awkward or missing in a browser:

- **Child-session orchestration** — routine workspaces, direct child-task
  counts, archived child tasks, and a “open parent window” action from a child
  chat. Parent links come from `metadata.parentSessionId`; opening a window
  never wakes or messages it.
- **Bulk session management** — multi-select from the home `⋯` menu with
  checkboxes; picking a parent takes its whole subtree, and the bottom bar
  archives or deletes the selection. Archived sessions have a cleanup sheet
  with an inactivity window, select-all and the same subtree rule.
- **Phone-sized attachment workflow** — Android accepts up to 300 MiB ordinary
  attachments when the Hub's `HAPI_MAX_UPLOAD_BYTES` is raised to match (Hub
  default 100 MiB); sources above 8 MiB stream, images are compressed before
  upload (PNG/APNG keep their original bytes), and failures surface without
  holding a whole file in memory.
- **Offline media** — WorkManager prefetch on agent-ready and a 15-minute
  reconciliation pass. Generated images, video, audio and documents share one
  download progress model with determinate and indeterminate states. File cards
  (`hapi-block` `file`) join the same library: the card downloads on sight
  (Wi-Fi only by default), the transfer is owned by the hub's route group so
  leaving the chat, backgrounding the app or switching routes does not cancel
  it, and a failed attempt retries through whichever route is active next.
  Saving copies the local file into system Downloads; Settings › Files lists
  everything with live progress, and Settings › Storage counts and clears both
  downloaded media and shared-file copies alongside cache, history index and
  diagnostics.
- **A chat surface built for the phone** — the main timeline keeps prose, image
  stacks, rich/file cards and interactive cards; reasoning, ordinary tools, tool
  groups and terminal output open from the tail「过程 · N 步」entry into a
  session-wide process overview and per-turn step detail, with live
  heartbeat/activity shown separately from cumulative tool totals. Interactive
  cards pin below trailing prose. Consecutive generated photos stack into one
  WeChat-style card (current photo centred, neighbours peeking 7 dp, swipe to
  page, tap for the full-screen viewer at that photo), and the status-bar
  permission entry opens an Allow/Deny sheet that stays usable when the approval
  card is off-screen.
- **Long-conversation ergonomics** — observer-only long-press handling,
  cursor-drag protection, bare-URL linkification, single-URL code-block cards,
  prose file paths and inline code stay plain text (a linked span turns the
  whole block into one TalkBack stop; only explicit markdown links open the
  file viewer), search, history navigation and scroll-position preservation.
- **Accessibility as a contract** — TalkBack labels, 48 dp hit targets, reduced
  motion support, semantic grouping, and explicit result announcements for
  quick actions.
- **Schedules and notifications** — relative time presets, custom send times,
  routine detail screens, notification categories, background actions, and
  encrypted relay or direct FCM delivery.
- **Automatic route selection** — one hub often answers on three routes (LAN,
  Tailscale, a VPS reverse proxy). The app groups origins only when the same
  access token authenticates them, probes `GET /health`, ranks by measured
  latency (direct LAN/overlay routes get a 150 ms tolerance), fails over on two
  consecutive misses and switches for speed only with sustained evidence. A
  manual pick pauses it; speed switches step aside while a reply is generating,
  while a download/upload is in flight, and in the background (a chat merely
  being open does not block). Settings › General › Route status shows the
  current route, per-route latency and the last switch, with a Check-now
  button. Snapshots, drafts and downloads are shared across a hub's routes —
  the group key stays the first-paired origin, so adding a route never moves
  local data.
- **Rich structured output** — 22 `hapi-block` types render natively instead of
  falling back to code blocks: content-sized tables with full-screen preview,
  charts with a Y axis and luminance-stepped series, per-bar TalkBack focus,
  legend toggles, and thin-bordered cards on a full-width reading layout
  (agent replies sit directly on the page; only your own messages use bubbles).
  Invalid blocks fall back to ordinary code blocks. See
  [`docs/guide/rich-blocks.md`](docs/guide/rich-blocks.md).
- **Generative UI** — agents can also answer with an `openui` program: one card,
  15 semantic components, and the client picks the shape from the data. On the
  phone the card's view menu redraws a comparison as a table, grouped bars or a
  delta list without asking the model again. See
  [`docs/guide/openui.md`](docs/guide/openui.md).
- **Provider quota where you type** — the 5-hour window of whatever plan the
  session is wired to sits next to the model entry; tapping it opens the full
  5-hour / weekly / monthly list. Official subscriptions (Claude, Codex,
  Antigravity) are read from the CLI login, third-party coding plans from their
  own quota endpoints, and any provider CC Switch can configure is read through
  its `usage_script`. Balance-style providers show money instead of a share.
- **Daily usage and estimated spend** — the hub prices its own token ledger
  with the local model price table (CC Switch's `model_pricing`, synced from
  models.dev), so the dashboard shows tokens per day plus what they cost.
  Re-pricing history is instant; the ledger is never rewritten.
- **Options instead of prose** — Claude and Codex are told to use the question
  tool with 2–4 concrete options when a request is ambiguous, matching the
  option cards Antigravity already produced.
- **A real Android design system** — Material 3, four palette families with
  light/dark/system modes, a daylight-aware sky backdrop and liquid-glass
  surfaces, shared spacing and motion tokens, reduced-motion support and 120 Hz
  draw budgets, documented in
  [`android/HAPI_UI_CONSTITUTION.md`](android/HAPI_UI_CONSTITUTION.md).

Known web/Android gaps are listed under
[`docs/guide/native-apps.md`](docs/guide/native-apps.md#known-web-gaps).

For the Claude-specific details, see
[`docs/guide/android-fork-highlights.md`](docs/guide/android-fork-highlights.md):
context usage and compaction cards, model/effort/permission controls, CPU/memory
status, child-session hierarchy and conversation passing.

## Screenshots

These are sanitized captures from this fork's Android client. They show the
theme system, settings map, 300 MiB attachment sheet, provider quota, the daily
usage dashboard and model/effort/permission controls. Private session names and
local paths are cropped out.

<table>
  <tr>
    <td align="center"><img src="docs/assets/android/theme.png" width="230" alt="Android theme settings"><br><sub>Theme system</sub></td>
    <td align="center"><img src="docs/assets/android/settings.png" width="230" alt="Android settings"><br><sub>Settings map</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/assets/android/attachments.png" width="420" alt="Android attachment sheet"><br><sub>300 MiB attachments and timed send</sub></td>
    <td align="center"><img src="docs/assets/android/model-permissions.png" width="420" alt="Android model and permission controls"><br><sub>Model, effort and permission controls</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/assets/android/usage-quota.png" width="230" alt="Android provider quota"><br><sub>Provider quota</sub></td>
    <td align="center"><img src="docs/assets/android/usage-spend.png" width="230" alt="Android daily tokens and estimated spend"><br><sub>Daily tokens and estimated spend</sub></td>
  </tr>
  <tr>
    <td align="center" colspan="2"><img src="docs/assets/android/composer-quota.png" width="420" alt="Quota next to the model entry"><br><sub>5-hour quota next to the model entry</sub></td>
  </tr>
</table>

## Verification

The `release/0.30.7-local` branch is checked by GitHub Actions; the badge above
links to the latest run, which is the release gate. Android sideload builds use
the `profile` variant: non-debuggable, R8 minification and resource shrinking
enabled, signed with the local debug key for installation.

Reproduce the main checks:

```bash
# From the repository root. Bun 1.4.4+ is required.
bun install --frozen-lockfile
bun typecheck
bun run test

# Android
cd android
./gradlew :core:protocol:test :core:data:testDebugUnitTest :app:testDebugUnitTest --no-configuration-cache --no-build-cache
./gradlew :app:clean :app:assembleProfile -PhapiVersionCode=1001054 -PhapiVersionName=0.30.7-local.1054 --no-configuration-cache --no-build-cache
```

Replace the Android example version with your own positive `1000000 + N`
version code and `0.30.7-local.N` version name. CLI/hub suites that exercise
live agents (cursor, opencode, kimi) need those CLIs installed; CI covers them.
The full E2E suite also runs in GitHub Actions. Local Android and desktop
results can differ by SDK, browser channel and OS; the CI run is the release
gate.

## Build and run

### Hub and CLI

```bash
npx @twsxtd/hapi hub --relay
npx @twsxtd/hapi
```

The hub prints a URL and pairing QR codes. `hapi server` remains an alias.

### Android

Distributable sideload builds use the `profile` variant: non-debuggable, R8
minification and resource shrinking enabled, signed with the local debug key.

```bash
cd android
./gradlew :app:clean :app:assembleProfile \
  -PhapiVersionCode=1001054 -PhapiVersionName=0.30.7-local.1054 \
  --no-configuration-cache --no-build-cache
```

The APK is written to `app/build/outputs/apk/profile/app-profile.apk`. Replace
the version flags with your own `1000000 + N` code and `0.30.7-local.N` name.
Pairing, notification setup, local-install commands and release signing are
documented in [`android/README.md`](android/README.md).

## Upstream features

- **Seamless handoff** — work locally, switch to remote, switch back without
  losing the conversation.
- **Shared Codex sessions** — terminal and phone can use the same session.
- **Native-first wrapper** — HAPI wraps the agent instead of replacing it.
- **AFK approvals** — approve or deny requests from the phone.
- **Multiple agents** — Claude Code, Codex, Cursor Agent, Grok Build, OpenCode,
  Kimi, Copilot, Antigravity, Pi and DeepSeek Harness.
- **Terminal anywhere** — run commands from the phone or web client, directly
  connected to the working machine.
- **Voice control** — native dictation, or the web voice assistant.
- **Workspace browser** — scoped file trees and session creation through
  `hapi runner start --workspace-root <path>`.

## Docs

- [Native apps (iOS / Android)](docs/guide/native-apps.md)
- [Android guide](android/README.md)
- [Web / PWA](docs/guide/pwa.md)
- [How it works](docs/guide/how-it-works.md)
- [Android fork highlights](docs/guide/android-fork-highlights.md)
- [Supported agents](docs/guide/agents.md)
- [Voice assistant](docs/guide/voice-assistant.md)
- [Why HAPI](docs/guide/why-hapi.md)
- [Self-hosted deployment](docs/guide/deployment.md)
- [Connectivity troubleshooting](docs/guide/connectivity-troubleshooting.md)
- [Known web / Android gaps](docs/guide/native-apps.md#known-web-gaps)
- [FAQ](docs/guide/faq.md)

## Upstream, credits and license

Upstream: [tiann/hapi](https://github.com/tiann/hapi).

HAPI means “哈皮”, a Chinese transliteration of
[Happy](https://github.com/slopus/happy). Credit to the original project and all
upstream contributors.

This fork is distributed under the GNU Affero General Public License v3.0 only.
See [`LICENSE`](LICENSE). The JetBrains Mono font is distributed under the SIL
Open Font License; see
[`android/app/src/main/assets/fonts/OFL.txt`](android/app/src/main/assets/fonts/OFL.txt).
