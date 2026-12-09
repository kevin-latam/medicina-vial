# Agent Plan: GH-600 Domain 5 — Multi-Agent Coordination (medicina-vial)

## Goal

Implement GH-600 Domain 5 in `kevin-latam/medicina-vial` (matching `kevin-latam/Medicina Vial` commit
`c6bd00e` while preserving `medicina-vial`'s Vercel Wasm setup) so the repository demonstrates how
several agents work on one task without stepping on each other, and how their combined output is
consolidated into one auditable verdict.

## Scope & Autonomy Level

- **Autonomy Level:** Medium–High (new workflow, agent, skill, instructions, docs, and a pure Kotlin
  domain slice with tests; no UI change; required check contexts in `docs/ruleset.json` preserved).
- **Inputs:** GH-600 Domain 5 requirements (study guide §6); `kevin-latam/Medicina Vial` commit
  `c6bd00e`; the Domain 3/4 repository/usecase/Koin conventions already in `medicina-vial`.
- **Outputs:**
  - `shared/src/commonMain/kotlin/lat/medicina/shared/domain/model/CoordinationModels.kt`
  - `shared/src/commonMain/kotlin/lat/medicina/shared/domain/usecase/{DetectOwnershipConflicts,PlanOrchestration,ConsolidateHandoffs}UseCase.kt`
  - `shared/src/commonMain/kotlin/lat/medicina/shared/domain/repository/HandoffRepository.kt` +
    `.../data/repository/InMemoryHandoffRepository.kt`
  - Koin registrations in `shared/src/commonMain/kotlin/lat/medicina/shared/di/AppModule.kt`
  - `shared/src/commonTest/kotlin/lat/medicina/shared/CoordinationTest.kt`
  - `.github/workflows/orchestration.yml`, `.github/agents/coordination-orchestrator.agent.md`
  - `.github/instructions/multi-agent-coordination.instructions.md`,
    `.github/skills/multi-agent-handoff/SKILL.md`
  - `scripts/consolidate_handoffs.py` (IO seam)
  - `docs/GH-600-Domain-5-Multi-Agent-Guide.md`, this plan, README Domain 5 row/roadmap

## Boundaries

- **Touched:** the files above.
- **Forbidden:** any UI, `gradle/libs.versions.toml` dependency changes (the slice needs nothing new),
  weakening required check contexts (`build`, `build-and-test-wasm`, `quality-gate / quality-gate`),
  and any credential, Vercel token, keystore, `local.properties`, or `*.scp` content in any artifact.
- **Portability:** every new `domain/` file is pure Kotlin — no Android, Ktor, Compose, or JVM-only
  APIs — so the slice compiles for JVM, Android, iOS, and Wasm and satisfies
  `kmp-architecture.instructions.md`.

## Steps

1. **Branch isolation:** `feat/gh-600-domain-5-6-coordination-guardrails` from `origin/master`.
2. **Domain models:** `AgentRole` (name, description, tools, owned paths), `OwnershipConflict`,
   `OrchestrationPlan`, `Handoff`, `ConsolidationResult`, `pathsOverlap`.
3. **Use cases:** ownership-conflict detection, orchestration planning (parallel specialists +
   `needs`-style consolidation + concurrency group), deterministic consolidation.
4. **Repository port + impl + Koin:** `HandoffRepository` / `InMemoryHandoffRepository`, registered in
   `AppModule.kt`.
5. **Tests:** `CoordinationTest.kt` (disjoint ownership, least-privilege tools, parallel plan,
   concurrency group, consolidation pass/missing/blocked/deterministic, repository latest-per-role).
6. **Workflow:** `orchestration.yml` — matrix `[reviewer, auditor, verifier]`, `fail-fast: false`,
   per-role handoff artifact (`if-no-files-found: error`), `consolidate` with `needs: [specialist,
   self-test]` + `if: always()`; `permissions: contents: read`; `cancel-in-progress: true`.
7. **Docs:** Domain 5 guide, this plan, README row/roadmap.
8. **Validation:** `:shared:jvmTest` and `:shared:detekt`; YAML parses; the Python consolidator exits
   1 on missing evidence and 0 when complete.
9. **Publish:** open a PR using `.github/pull_request_template.md`.

## Validation Criteria

- `./gradlew :shared:jvmTest` passes (`CoordinationTest` = 10 tests).
- `./gradlew :shared:detekt` reports zero new findings (`fail_on_error: true`).
- `DetectOwnershipConflictsUseCase()()` returns an empty list for the default roles.
- `python3 scripts/consolidate_handoffs.py --dir <tmp>` exits 1 with one handoff missing and 0 when all
  three pass.
- `.github/workflows/orchestration.yml` parses; `consolidate.needs` = `[specialist, self-test]`;
  `cancel-in-progress: true`.
- No UI or dependency changes; no secrets staged.
