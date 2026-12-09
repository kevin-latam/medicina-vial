---
name: multi-agent-handoff
description: Plans multi-agent coordination on medicina-vial with disjoint ownership and durable handoffs, then consolidates the results into one verdict.
---
# Multi-Agent Handoff (GH-600 Domain 5)

Use this playbook when a task could be split across several agents, when agents on one branch
conflict, or when you must prove how parallel work was combined.

## 1. Decide: split or stay single-agent?

Split only when **all** hold: the work divides cleanly by area, each area has a distinct owner, roles
differ in expertise or tools, and outputs merge and review independently.

Do **not** split an inherently sequential Gradle pipeline (compile → test → assemble), work where two
roles must edit the same file, or anything whose handoff is unclear. One bounded job beats a fake
pipeline.

## 2. Assign disjoint ownership

| Role | Owned paths | Tools |
|---|---|---|
| `reviewer` | `shared/src/commonMain`, `shared/src/commonTest` | `read`, `search` |
| `auditor` | `.github`, `docs` | `read`, `search` |
| `verifier` | `androidApp`, `composeApp`, `gradle`, `config` | `read`, `search`, `edit`, `execute` |
| `consolidate` | _(none — waits on `needs`)_ | `read` |

`DetectOwnershipConflictsUseCase` must report no conflicts for this split; if you add a role, give it
a genuinely separate area.

## 3. Choose the pattern

| Pattern | Use |
|---|---|
| Coordinator/worker | planning is separable from execution |
| Reviewer/verifier | independent verification is required |
| Pipeline | strictly ordered stages (usually one job, not several agents) |
| Matrix | same job, many roles — what `.github/workflows/orchestration.yml` uses |

## 4. Hand off through artifacts

1. Each specialist writes `handoff/<role>.json` and appends it to `$GITHUB_STEP_SUMMARY`.
2. `actions/upload-artifact` publishes it with `if-no-files-found: error`.
3. `consolidate` downloads every handoff (`pattern: handoff-*`, `merge-multiple: true`).
4. `python3 scripts/consolidate_handoffs.py --dir handoff --out orchestration/report.md` merges them
   and exits non-zero on any missing or blocked handoff.

Weak handoff: *"the first agent told the second agent in chat."*

## 5. Prevent conflicts

- Separate branches for non-coordinated work; disjoint ownership within one branch.
- `needs` for ordering, artifacts for state, `concurrency` for overlap.
- Required checks and review before merge (`docs/ruleset.json`).
- Never let two agents revert each other: one path, one writer.

## 6. Same-PR-branch overlap

```yaml
concurrency:
  group: ${{ github.workflow }}-${{ github.head_ref || github.run_id }}
  cancel-in-progress: true
```

Use when only the newest result matters; use `queue: max` when every run must happen — never both.

## 7. Verify

```bash
./gradlew :shared:jvmTest        # includes CoordinationTest
python3 scripts/consolidate_handoffs.py --dir handoff --out /tmp/r.md   # exit 1 when incomplete
```

Paste the exact commands and results into `.github/pull_request_template.md`.
