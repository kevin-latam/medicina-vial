---
name: stalled-agent-recovery
description: Recovers stalled Copilot sessions, PRs, Vercel Wasm builds, and Gradle workflows on medicina-vial through documented corrective controls — never by bypassing checks.
---
# Stalled Agent Recovery (GH-600 Domain 6)

Use this playbook when an agent, PR, or workflow stops making progress. Every step is a **corrective
control**; the ladder stops before anything that would bypass a review or check.

## 1. Identify the stall

| Symptom | First move |
|---|---|
| PR exists but no progress | **View session** on the PR |
| Copilot not responding to a PR comment | Comment `@copilot` on an open PR assigned to Copilot |
| User cannot trigger a response | Confirm the actor has write access |
| Issue-assigned work stuck | Unassign the issue, then reassign Copilot |
| Stuck replying to a comment | Repeat the comment |
| Workflows not running after a Copilot push | **Approve and run workflows** |

## 2. Read the evidence first

- PR timeline: commits, check runs, review threads.
- Workflow run: **annotations first**. `Invalid workflow file` means the run died *before* starting
  (a startup failure, commonly a reusable-workflow permission mismatch), not that checks are missing.
- Gradle logs: `--offline` failures, daemon/`-Xmx` limits, `:shared:detekt` findings, or Wasm Chrome
  test failures (`build-and-test-wasm` in `deploy-vercel.yml`).
- Session/CLI logs (`~/.copilot/session-state/`, `~/.copilot/logs/`).
- "Expected — Waiting for status to be reported" means the required check was never created: fix the
  workflow that should report it (`build`, `build-and-test-wasm`, `quality-gate / quality-gate`, or `ios-compile`),
  not the ruleset.

## 3. Escalate correctly

1. Nudge in place (`@copilot`, repeat the comment).
2. Restart the session, resuming the same session id so context is not lost (Domain 3).
3. Reassign the issue to a fresh run with an explicit, bounded prompt.
4. Narrow autonomy: fewer tools (`tools:` frontmatter), path-scoped instructions.
5. Human takes over through the normal PR flow.

## 4. Never

- Force-merge, or add a non-admin entry to `bypass_actors` in `docs/ruleset.json`.
- Disable, skip, or rename a required check to clear a block.
- Add a detekt baseline entry to silence a real finding.
- Resolve a blocking review thread without the fix, or leave a suspected credential (including
  `VERCEL_TOKEN` or Supabase keys) un-rotated.

## 5. Record it

Comment on the PR what stalled, which corrective control was used, and the outcome. The PR timeline is
the accountability artifact.
