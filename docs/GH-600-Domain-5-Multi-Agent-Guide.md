# GH-600 Domain 5: Orchestrate Multi-Agent Coordination Guide

Reference: [GH-600 Public Study Guide gist §6](https://gist.github.com/defconradio/e4941d7577cbd1e2a1b0ccf346515f74)

This guide covers **Domain 5** for `medicina-vial`: how several agents work on one task without stepping
on each other, and how their combined output is audited. Domain 1 planned, Domain 2 equipped,
Domain 3 persisted, Domain 4 measured — Domain 5 is what keeps parallel work from turning into a
merge fight.

---

## 1. Core Philosophy: Parallel, Disjoint, Auditable

Multi-agent coordination is a **cost**, not a feature:

1. **Split only genuinely parallel work.** A sequential Gradle pipeline (compile → test → assemble)
   is one job with ordered steps, not three agents.
2. **One writer per path.** Ownership is disjoint before work starts; overlap is a design bug.
3. **Hand off through artifacts.** A result that exists only in chat cannot be reviewed or replayed.

---

## 2. When to Split — and When Not To

| Split when | Stay single-agent when |
|---|---|
| Work divides cleanly by area | The task is inherently sequential |
| Roles differ in expertise or tools | Two roles must edit the same files |
| Outputs merge and review independently | The handoff format is unclear |
| Coordination is cheaper than serial work | Integration cost dominates |

| Pattern | Shape | Use |
|---|---|---|
| Coordinator/worker | one planner + bounded workers | planning separable from execution |
| Reviewer/verifier | one implements, another checks | independent verification required |
| Pipeline | plan → implement → review | strictly ordered stages |
| Matrix | one job, many roles (`matrix.role`) | **this repository** |

---

## 3. Disjoint Ownership

| Role | Owned paths | Tools |
|---|---|---|
| `reviewer` | `shared/src/commonMain`, `shared/src/commonTest` | `read`, `search` |
| `auditor` | `.github`, `docs` | `read`, `search` |
| `verifier` | `androidApp`, `composeApp`, `gradle`, `config` | `read`, `search`, `edit`, `execute` |
| `consolidate` | _(none)_ | `read` |

This is executable, not aspirational — `DetectOwnershipConflictsUseCase` reports every path claimed by
more than one role and must return an empty list:

```kotlin
DetectOwnershipConflictsUseCase()()   // [] — no two roles share a path
```

A new role is only added once it has a genuinely separate area.

---

## 4. Ordering, Handoff, and Consolidation

```mermaid
flowchart LR
  T[task] --> M{{matrix: reviewer, auditor, verifier}}
  M -->|handoff/reviewer.json| A1[handoff-reviewer]
  M -->|handoff/auditor.json| A2[handoff-auditor]
  M -->|handoff/verifier.json| A3[handoff-verifier]
  A1 --> C[consolidate - needs: specialist, self-test]
  A2 --> C
  A3 --> C
  C --> R[orchestration/report.md + job summary]
```

- **Parallelism:** `strategy.matrix` with `fail-fast: false`, so one blocked role does not cancel the
  evidence the others produced.
- **Ordering:** `needs: [specialist, self-test]`; consolidation declares no matrix, so it runs once.
- **Handoff:** each specialist writes `handoff/<role>.json` and uploads it
  (`if-no-files-found: error`).
- **Consolidation:** `scripts/consolidate_handoffs.py` merges the artifacts into
  `orchestration/report.md`.

`consolidate` runs with `if: always()` on purpose: **a missing handoff must fail loudly**, so a
specialist that died before uploading is reported as `missing` rather than skipped.

---

## 5. Conflict Prevention and Overlap Control

Several agents pushing to one PR branch each trigger a run. Two controls:

**Latest result is enough — cancel stale runs:**

```yaml
concurrency:
  group: ${{ github.workflow }}-${{ github.head_ref || github.run_id }}
  cancel-in-progress: true
```

**Every run must happen — queue instead:** `concurrency: {group: <name>, queue: max}`. Never combine
`queue: max` with `cancel-in-progress: true`. `PlanOrchestrationUseCase` encodes the grouping rule
(`<workflow>-<headRef>`, falling back to the workflow name on dispatch).

---

## 6. The Executable Slice (Kotlin, pure domain)

| Concern | Model / use case |
|---|---|
| Roles, tools, owned paths | `AgentRole` (drives the table above) |
| Conflict prevention | `DetectOwnershipConflictsUseCase`, `pathsOverlap` |
| Orchestration graph | `PlanOrchestrationUseCase` → `OrchestrationPlan` |
| Durable handoff | `Handoff`, `HandoffRepository`, `InMemoryHandoffRepository` |
| Consolidation | `ConsolidateHandoffsUseCase` → `ConsolidationResult` |
| Tests | `shared/src/commonTest/kotlin/lat/medicina/shared/CoordinationTest.kt` (10 tests) |

Everything under `shared/src/commonMain/kotlin/lat/medicina/shared/domain/` stays pure Kotlin (no
Android/Ktor/Compose), as `kmp-architecture.instructions.md` requires; the only IO is the CI
consolidation script.

```kotlin
val plan = PlanOrchestrationUseCase()(task = "review PR #42")
plan.specialists.forEach { check(it.needs.isEmpty()) }      // parallel
check(plan.consolidation.needs == AgentRole.entries)        // waits for all

val result = ConsolidateHandoffsUseCase()(task = "t", handoffs = recorded)
result.ok          // false when a role never reported
result.missing     // the roles that produced no handoff
```

---

## 7. Repository Implementation Map

```text
medicina-vial/
├── .github/
│   ├── agents/
│   │   ├── kmp-reviewer.agent.md               # reviewer (read, search) + HANDOFF_STATUS
│   │   ├── kmp-auditor.agent.md                # auditor (read, search)
│   │   ├── kmp-implementer.agent.md            # verifier (read, search, edit, execute)
│   │   └── coordination-orchestrator.agent.md  # orchestrator (read, search, agent)
│   ├── instructions/
│   │   └── multi-agent-coordination.instructions.md
│   ├── skills/multi-agent-handoff/SKILL.md
│   └── workflows/orchestration.yml             # matrix + needs + artifact handoff
├── docs/plans/gh-600-domain-5-plan.md
├── scripts/consolidate_handoffs.py             # IO seam (no Kotlin IO required)
└── shared/src/
    ├── commonMain/kotlin/lat/medicina/shared/domain/model/CoordinationModels.kt
    ├── commonMain/kotlin/lat/medicina/shared/domain/{usecase,repository}/…
    ├── commonMain/kotlin/lat/medicina/shared/data/repository/InMemoryHandoffRepository.kt
    └── commonTest/kotlin/lat/medicina/shared/CoordinationTest.kt
```

---

## 8. Validation

```bash
./gradlew :shared:jvmTest --offline      # includes CoordinationTest (10 tests)
./gradlew :shared:detekt --offline       # zero findings (fail_on_error)
python3 scripts/consolidate_handoffs.py --dir handoff --out /tmp/report.md   # exit 1 when incomplete
python3 -c "import yaml; yaml.safe_load(open('.github/workflows/orchestration.yml'))"
```

**Domain 5 traps:** multi-agent is not automatically better · `needs` orders, artifacts carry ·
`matrix.role` selects the specialist input, not a new workflow · `cancel-in-progress: true` is for
"latest matters" · never combine `queue: max` with `cancel-in-progress` · no handoff = failure, not a
pass.
