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

## Batches

### A — clean merge (done)

- `0eeb4be2` binary split.

### B — manual, low risk

- `d254ce1e` tool-call input memory.
- `225d686e` KaTeX cache.

### C — manual, medium risk

- `4c2c7cac` scanner/watcher backoff, excluding `agy` (deleted in this fork).
- `6ac0b3ae` lazy-load UI launchers.

### D — manual, high risk

- `201042a6` compact/clear keep-alive. Large diff against an older
  `claudeRemote`; port the logic by hand if cherry-pick stays messy.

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
