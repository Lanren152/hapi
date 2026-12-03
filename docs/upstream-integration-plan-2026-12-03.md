# Upstream fix integration plan (2026-12-03)

Branch: `integrate/upstream-fixes-2026-12-03` (based on `local/publish-2026-11-30`).

Goal: pick the upstream fixes that change daily stability, not merge all 198
commits. Each batch is verified and committed separately so it can be reverted
alone.

## Dry-run results

| Commit | Topic | Cherry-pick result |
|---|---|---|
| `0eeb4be2` | CLI binary split / JSC collect | clean |
| `d254ce1e` | stop retaining tool-call input | 2 file conflicts |
| `225d686e` | KaTeX font cache bound | 2 file conflicts |
| `4c2c7cac` | idle scanner/watcher backoff | 2 conflicts, `agy` files deleted here |
| `6ac0b3ae` | lazy-load UI and launchers | 4 file conflicts |
| `201042a6` | keep Claude alive on compact/clear | 4 conflicts, large |
| `926eac70` | stable HAPI session id | 15 conflicts, touches hub migrations |
| `939f6e58` | Cursor post-tool continue | 2 conflicts |
| `451ef3fc` | ACP tool-call ids | 12 conflicts |

## Progress (2026-12-03)

Done on this branch:

- A `0eeb4be2` binary split: clean cherry-pick.
- B `d254ce1e` tool-call input memory: ported; the upstream test block that
  calls `denyPendingForSteer` was dropped because that method is not merged.
- B `225d686e` KaTeX cache: ported by hand; this branch predates the upstream
  static-cache refactor.
- C `4c2c7cac` scanner/watcher backoff: applied; the `agy` files stay deleted
  in this fork; one Windows-only rename-over test is skipped on Windows.
- D `201042a6` compact/clear keep-alive: ported by hand onto this branch's
  `claudeRemote`/launcher. The rewind-only pieces (`onInputSubmitted`,
  `onConversationReset`, `unshiftBatch`, `hapi_compact_turn`) are left out
  because those features are not merged here; the launcher restores batches
  with its existing per-item unshift. Upstream's correlated compact tests were
  adapted to this branch's SDK message shapes.

Deferred with reasons:

- `6ac0b3ae` lazy-load: depends on the `RemoteLauncherBase` refactor and is not
  a clean port.
- `926eac70` stable session id: 15 conflicts plus hub schema migrations.

## Batches

### A — clean merge (done)

- `0eeb4be2` binary split.

### B — manual, low risk

- `d254ce1e` tool-call input memory.
- `225d686e` KaTeX cache.

### C — manual, medium risk

- `4c2c7cac` scanner/watcher backoff, excluding `agy` (deleted in this fork).
- `6ac0b3ae` lazy-load UI launchers.

### D — manual, high risk (done)

- `201042a6` compact/clear keep-alive. Ported by hand onto the older
  `claudeRemote`; see Progress for the parts that were intentionally left out.

### Deferred

- `926eac70` stable session id: 15 conflicts and hub schema migrations; needs a
  separate design review.
- `939f6e58` Cursor and `451ef3fc` ACP: only relevant if those backends are used.
- Web read-state fixes: only if the web client is maintained.

## Verification per batch

```
cd cli && bun run typecheck && bun x vitest run <touched tests>
```

After all batches: build the CLI executable, restart the runner, verify:

- `/compact` and `/clear` keep the session alive.
- A long session does not grow memory with every tool call.
- Tool cards settle into completed state.

## Rollback

Each batch is one commit on the integration branch. Revert the batch commit, or
drop the branch entirely; `local/publish-2026-11-30` stays untouched until the
integration branch passes verification.
