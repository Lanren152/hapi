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
| Child sessions | Hierarchy, counts, unread, archived children, parent jump, routine workspaces |
| Conversation passing | Local/remote handoff, queue/steer, draft preservation, parent/child context |
| Media and attachments | 100 MiB attachments, streaming upload, background media prefetch, offline cache |
| Phone UX | Themes, reduced motion, TalkBack semantics, 48 dp targets, schedules, notification controls |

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

## 5. Other Android additions

- 300 MiB ordinary attachments; sources above 8 MiB stream instead of being held
  in memory.
- Background media prefetch on agent-ready and a 15-minute reconciliation pass.
- Shared download progress with determinate and indeterminate states.
- Process and thinking lines fold into one row after the last reasoning/tool
  block; chatter and generated photos keep their order. Consecutive photos
  stack into one WeChat-style card — current photo centred with its own aspect
  ratio (clamped 3:4–4:3), neighbours peeking 7 dp as straight edges, swipe to
  page, tap for the full-screen viewer at that photo.
- The status-bar permission entry opens an Allow/Deny sheet backed by
  `agentState.requests`, so pending requests stay actionable when their card
  is not rendered in the chat (agy/MCP requests, window trimming).
- Bare file paths and inline code stay plain text (a linked span turns the
  whole block into one TalkBack stop); only explicit markdown links open the
  file viewer.
- Relative and custom schedule times, routine detail screens and direct child
  task lists.
- Notification categories, background Allow/Deny/Reply, encrypted relay or
  direct FCM.
- Material 3 themes, light/dark/system mode, background motion and reduced
  motion support.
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
