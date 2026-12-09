# Agent Plan: GH-600 Domain 3 Memory, State & Execution Setup

## Goal
Implement GH-600 Domain 3 ("Manage Memory, State, and Execution") in `medicina-vial` so the
repository demonstrates continuity: what an agent knows now, what persists, what can be resumed,
and how stale context is detected — with GitHub-native, auditable boundaries.

## Scope & Autonomy Level
- **Autonomy Level:** Medium (new configuration, workflow, docs, and a bounded pure-Kotlin domain
  slice with unit tests; no changes to existing app behavior or public contracts).
- **Inputs:** GH-600 Domain 3 requirements from the public study guide and `gh-600/README.md`,
  the Domain 1–2 pattern already merged in this repository.
- **Outputs:**
  - `docs/GH-600-Domain-3-Memory-State-Guide.md` — domain reference guide.
  - `docs/plans/gh-600-domain-3-plan.md` — this durable plan artifact.
  - `.github/instructions/state-persistence.instructions.md` — path-scoped state/persistence rules.
  - `.github/workflows/durable-state.yml` — cross-job handoff artifact + job summary (least privilege).
  - `.github/skills/session-state-recovery/SKILL.md` — reusable session/log recovery playbook.
  - `docs/examples/sdk-session-persistence.md` — TypeScript/Python resume examples.
  - `shared/` — `SessionState` model, `SessionStateRepository` port, `RecordSessionCheckpointUseCase`,
    `DetectContextDriftUseCase`, `InMemorySessionStateRepository`, Koin bindings, and unit tests.

## Boundaries
- **Touched:** the files above; `.github/instructions/`, `.github/skills/`, `.github/workflows/`,
  `docs/`, `shared/src/commonMain/.../domain|data|di`, `shared/src/commonTest`, `README.md`.
- **Forbidden:** `.github/copilot-instructions.md` (Domain 1 contract), existing app behavior,
  existing public interfaces/DTOs, `local.properties`, `*.scp`, credentials, keystores.
- **Platform portability:** all new `shared/` code is pure Kotlin in `commonMain`/`commonTest`
  (no `android.*`, Ktor, Compose, or JVM-only APIs).

## Steps
1. **Branch Isolation:** create `feat/domain-3-memory-state-and-execution` from `origin/master`.
2. **Durable State Demo (Kotlin):** add the session-state model, repository port, checkpoint recorder,
   context-drift detector, in-memory repository, Koin bindings, and `commonTest` unit tests.
3. **Path-Scoped Instructions:** add `state-persistence.instructions.md` targeting the persistence code.
4. **Durable Handoff Workflow:** add `durable-state.yml` that computes state, uploads an artifact,
   and writes a job summary so downstream jobs/agents resume from an artifact instead of chat memory.
5. **Session Recovery Skill:** add `session-state-recovery/SKILL.md` covering `~/.copilot/` layout,
   `events.jsonl`, resume detection, and context-drift recovery.
6. **Guide + SDK Examples:** author the Domain 3 guide and the TS/Python resume examples.
7. **README:** mark Domain 3 implemented with links and tick the roadmap item.
8. **Validation:** `./gradlew :shared:assemble :shared:jvmTest`; validate workflow YAML and JSON.
9. **Publish:** open a PR using `.github/pull_request_template.md`.

## Validation Criteria
- `./gradlew :shared:assemble :shared:jvmTest` succeeds; new `SessionStateTest` cases pass.
- `shared/src/commonMain/**` contains no Android/Ktor/Compose imports.
- Workflow YAML parses and uses least-privilege `permissions: contents: read` and `cancel-in-progress`.
- Working tree contains only Domain 3 artifacts; no secrets or `*.scp` files are staged.
