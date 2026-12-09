---
applyTo: "{.github/workflows/orchestration.yml,.github/agents/**,shared/src/commonMain/kotlin/lat/medicina/shared/domain/model/CoordinationModels.kt,shared/src/commonMain/kotlin/lat/medicina/shared/domain/usecase/DetectOwnershipConflictsUseCase.kt,shared/src/commonMain/kotlin/lat/medicina/shared/domain/usecase/PlanOrchestrationUseCase.kt,shared/src/commonMain/kotlin/lat/medicina/shared/domain/usecase/ConsolidateHandoffsUseCase.kt,shared/src/commonMain/kotlin/lat/medicina/shared/domain/repository/HandoffRepository.kt,shared/src/commonMain/kotlin/lat/medicina/shared/data/repository/InMemoryHandoffRepository.kt,scripts/consolidate_handoffs.py,docs/**}"
---
# Multi-Agent Coordination Guidelines (GH-600 Domain 5)

- **Split only genuine parallel work.** Parallelise when roles have different expertise, outputs merge
  cleanly, and coordination is cheaper than serial work. A sequential chain is one job with ordered
  steps, not three agents.
- **Ownership must be disjoint.** No two roles own the same path. The default split for this repo
  is: `reviewer` → `shared/src/commonMain`, `shared/src/commonTest`; `auditor` → `.github`, `docs`;
  `verifier` → `androidApp`, `composeApp`, `gradle`, `config`. `DetectOwnershipConflictsUseCase`
  must keep returning an empty list; a conflict means "give the role a different area", not "merge and
  hope".
- **Order with `needs`, never sleeps.** Specialists run in parallel with `fail-fast: false`;
  consolidation declares `needs: [specialist, self-test]` and runs exactly once.
- **Hand off through durable artifacts.** Files, `upload-artifact`/`download-artifact`, job summaries,
  and PR comments are the handoff. "The first agent told the second agent in chat" is not a handoff.
- **Missing evidence fails loudly.** A role with no handoff is a failure, not a pass — consolidation
  runs with `if: always()`, uploads with `if-no-files-found: error`, and
  `ConsolidateHandoffsUseCase` reports it in `missing`.
- **Keep the slice pure Kotlin.** Coordination models and use cases stay in `domain/` with no
  Android/Ktor/Compose imports (see `kmp-architecture.instructions.md`); the only IO is
  `scripts/consolidate_handoffs.py`, mirroring the wall the Domain 4 action draws.
- **Control overlap with `concurrency`.** Group by `${{ github.workflow }}-${{ github.head_ref ||
  github.run_id }}` with `cancel-in-progress: true` when only the newest run on a shared PR branch
  matters. Never combine with `queue: max`.
- **Least privilege per role.** Reviewers and auditors get `read` + `search`; only the verifier may
  `edit`/`execute`. No handoff artifact ever contains a token, key, or credential.
