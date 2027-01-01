# Android-first fork highlights

This page describes what this fork adds on top of upstream HAPI, with the Android
companion as the primary surface. It focuses on Claude sessions, computer status,
child sessions and conversation passing. Upstream capabilities are called out
where they already exist.

## At a glance

| Area | This fork |
|---|---|
| Claude session | Context meter, compaction summaries, model/effort/permission controls, token usage |
| Computer status | CPU and memory bars; session running/background/permission/unread state |
| Child sessions | Hierarchy, counts, unread, archived children, parent jump, routine workspaces; consecutive final receipts and attachment-free peer messages fold into a swipeable receipt deck |
| Conversation passing | Local/remote handoff, queue/steer, automatic steer of child receipts into an active steerable parent turn, draft preservation, parent/child context |
| Media and attachments | Up to 300 MiB Android attachments when Hub `HAPI_MAX_UPLOAD_BYTES` matches (100 MiB default), streaming >8 MiB, background prefetch, offline media and shared-file cache; copy text omits images and galleries |
| Phone UX | Four palette families, daylight-aware sky and liquid glass, reduced motion, TalkBack semantics, 48 dp targets, process timeline, receipt deck, image page badges, schedules, notification controls |

GPU status is not implemented. The machine health card reports CPU and memory
only. A machine without a discrete GPU is therefore not a missing-data case.

## 1. Claude-focused work

### Context usage in the chat status line

The chat status line shows the current context size and, when the model or
server reports a context window, a percentage. The denominator prefers the
server-reported `contextWindow`; it falls back to the model/flavor estimate only
when the server does not provide one. If neither is known, the UI shows token
counts without a misleading percentage.

The same line shows:

- online / offline
- permission required
- thinking/running
- background task count
- a status entry when a run goal, todo, subagent or background terminal exists

### Compaction summaries

Claude compaction is rendered as a structured `compact-summary`, not as a raw
event. The Android protocol layer carries:

- `compactionId`
- `tokensBefore`
- `tokensAfter`
- `estimatedTokensAfter`

Events from the same compaction are merged by `compactionId`, so boundary,
summary and token metrics become one card instead of duplicate or contradictory
cards. Empty summaries and missing metrics are tolerated.

### Model, effort and permission controls

The Android client exposes Claude model presets, launch effort and the Claude
permission catalog. Permission modes are normalized per agent:

- Claude: `default`, `acceptEdits`, `auto`, `bypassPermissions`, `plan`
- A remembered Codex `yolo` is mapped to Claude's `bypassPermissions`
- Sending the raw `yolo` string to Claude is rejected by the SDK and makes the
  child exit before its webhook; the 0.30.7-local.276 build fixes this mapping

### Usage and cache visibility

The owner-only usage screen groups token usage by day, agent and model. It shows
input, output, cache read, cache creation and cache hit rate, plus request and
session counts. This is useful for Claude because cache reads often dominate the
bill even when visible output is small.

### Claude session control

This fork keeps the upstream local/remote handoff and adds the phone-side
workflow around it:

- start and resume Claude sessions from the phone
- approve or deny tool requests remotely
- queue messages and steer an active turn where the agent supports it
- keep drafts and window state when switching between local and remote
- show connection loss and recovery without clearing the current conversation
- track read state with `readThroughRevision` so reconnects do not replay or lose
  unread boundaries

## 2. Computer status

The session list shows a per-machine health card:

- CPU percentage
- memory percentage
- warning color at 75% and error color at 90%
- one semantic node for screen readers

Session rows add the work state that matters on a phone:

- running / idle
- background task count
- pending permission
- unread count
- child session count
- archived count

The hub still executes on the user's machine. The phone reports machine state;
it does not move the workload to the phone.

## 3. Child sessions

Child sessions are first-class in the Android list:

- children are grouped under `metadata.parentSessionId`
- the parent row shows the direct child count and unread count
- archived children stay available in an expandable archive section
- a child chat can open its parent window from the overflow menu
- routine task details can open the hidden automatic work window and list all
  direct child tasks, including archived ones

Opening a parent or routine window never wakes it or sends a message. It is
navigation only.

In the parent transcript, two or more consecutive terminal child receipts
(complete / ended) and attachment-free peer-window messages merge into one
swipeable receipt deck: stacked page edges on the left, a large `x / N` folio
on the right, and a sheet listing every page. Waiting-for-approval notices,
unknown notice formats and messages with attachments stay as full-width cards.
Steered receipts still merge across hidden process blocks inside the active
turn.

## 4. Conversation passing

Conversation passing happens at three levels:

1. **Local ↔ remote handoff** — the same Claude conversation continues in the
   terminal or on the phone without starting a new session.
2. **Parent ↔ child** — the child keeps its own transcript; the parent link and
   routine context stay visible. The child can jump back to the parent window.
3. **Phone composer** — drafts, queued messages and steer actions survive
   navigation and reconnect. A resumed session seeds the new window and moves
   the draft instead of dropping it.

Routine chats also show a fixed routine context card above the message list, so
the schedule identity is not lost while scrolling.

Steering works end to end:

- Sending with「发送并插入当前回合」calls the hub `steer-queued-message` RPC
  right after the message is accepted, retrying briefly while the CLI registers
  the queued row. Success marks the live-only `steered` flag; a failure leaves
  the row queued and shows the steer error.
- Hub child notifications posted to a parent whose turn is active and steerable
  are steered into that turn automatically with the same RPC. Any failure keeps
  the durable queued row, so the notice is delivered normally when the turn
  ends.
- Android applies `messages-consumed (steered:true)` to the window store and
  keeps the flag across SSE echoes and refetches. Steered user messages and
  receipt decks stay inside the running turn, and the user message shows
  「↳ 已插入当前回合」.
- Steering can wait for the next tool boundary. During that `dispatching`
  window (`deliveryPending`, forwarded by `messages-indeterminate` and
  `queued-state`) the queued row shows「正在插入当前回合，等待下一次工具调用…」
  with a progress indicator and no resend action. Genuinely unconfirmed rows
  show「尚未确认是否送达」with「重新发送」and are checked by a bounded read-only
  `queued-state` poll while the chat screen is open; polling never sends.

## 5. Other Android additions

- Up to 300 MiB ordinary attachments on Android when the Hub's
  `HAPI_MAX_UPLOAD_BYTES` is raised to match (Hub default 100 MiB); sources
  above 8 MiB stream instead of being held in memory. PNG/APNG keep their
  original bytes; other images above 4 MiB are downscaled and JPEG-compressed.
- Background media prefetch on agent-ready and a 15-minute reconciliation pass.
  Shared file cards (`hapi-block` `file`) join the same offline library, and
  Settings › Storage counts and clears both media and shared-file copies
  alongside cache, per-session history index and diagnostics.
- Shared download progress with determinate and indeterminate states; transfers
  survive leaving the chat, backgrounding the app and route changes, retrying
  through the active route.
- The main chat timeline keeps prose, image stacks, rich/file cards and
  interactive cards. Reasoning, ordinary tools, tool groups and terminal
  output move to a session-wide process overview (level 2) and per-turn step
  detail (level 3), opened from the tail entry「过程 · N 步」. Live
  heartbeat/activity is shown separately from cumulative tool totals, and
  interaction cards pin below trailing prose.
- Consecutive generated photos stack into one WeChat-style card — current photo
  centred with its own aspect ratio (clamped 3:4–4:3), neighbours peeking 7 dp
  as straight edges, swipe to page, tap for the full-screen viewer at that
  photo. With two or more photos the front photo carries a compact `x / N`
  page badge in its top-right corner.
- Copying assistant text strips Markdown images (`![...]`, reference and linked
  images), HTML `<img>` tags and `gallery` cards; inline code and fenced code
  blocks stay verbatim. Android (`richBlockCopyText`) and web share the same
  behavior, including collapsed blank-line runs around removed images.
- Incoming system shares use a full-screen session picker. The send
  confirmation card renders inside that same overlay window (selected session,
  attachment count, optional text), Back closes the confirmation before the
  picker, and confirming opens the session, imports the content and sends it
  after uploads settle.
- 22 native `hapi-block` card types and 15 `openui` generative-UI components;
  file/link cards open in-app previews (HTML artifacts use a full WebView),
  and video playback continues when the list scrolls. One-shot `choice` /
  `confirm` cards lock after sending and derive that locked state from the
  next real user reply in transcript history, so an answered card stays
  disabled after list recycling, session switches or reopening the chat.
- The status-bar permission entry opens an Allow/Deny sheet backed by
  `agentState.requests`, so pending requests stay actionable when their card
  is not rendered in the chat (agy/MCP requests, window trimming).
- Bare file paths and inline code stay plain text (a linked span turns the
  whole block into one TalkBack stop); only explicit markdown links open the
  file viewer.
- Long user prompts over five lines collapse by default with an inline
  「展开更多 / 收起」 toggle; expanded paragraphs keep one focus per paragraph.
- Automatic route selection across LAN / Tailscale / VPS origins with shared
  snapshots, drafts and downloads; scheduled messages and routines; notification
  categories, background Allow/Deny/Reply, encrypted relay or direct FCM.
- Material 3 themes, four palette families, light/dark/system mode, daylight and
  sky backdrop, liquid glass, background motion and reduced-motion support.
- TalkBack labels, semantic grouping, 48 dp targets and explicit result
  announcements.

## What is upstream

Local/remote handoff, the hub/CLI protocol, native push, session files, terminal
access and the base Claude wrapper come from upstream HAPI. This fork invests in
the Android workflow around those capabilities and documents the differences
instead of claiming upstream work as new.

See the [known web gaps](./native-apps.md#known-web-gaps) for the
remaining gaps and the [connectivity guide](./connectivity-troubleshooting.md)
for network troubleshooting.
