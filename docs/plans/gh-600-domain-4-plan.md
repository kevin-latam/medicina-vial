# Agent Plan: GH-600 Domain 4 Evaluation, Error Analysis & Tuning Setup

## Goal
Implement GH-600 Domain 4 ("Evaluation, Error Analysis, and Tuning") in `medicina-vial` as a **reusable
scaffold**: evidence-based quality evaluation with a deterministic root-cause table and a documented
tuning precedence, plus a tool-agnostic CI quality gate that can be dropped into any other project.

## Scope & Autonomy Level
- **Autonomy Level:** Medium (new workflows, a composite action, docs, and a bounded pure-Kotlin
  domain slice with unit tests; no changes to existing app behavior or public contracts).
- **Inputs:** GH-600 Domain 4 requirements from the public study guide and the Domain 1–3 pattern
  already merged in this repository.
- **Outputs:**
  - `docs/GH-600-Domain-4-Evaluation-Guide.md` — domain reference guide with reuse notes.
  - `docs/plans/gh-600-domain-4-plan.md` — this durable plan artifact.
  - `.github/actions/evaluate/action.yml` — tool-agnostic composite quality gate.
  - `.github/workflows/quality-gate.yml` — reusable (`workflow_call`) entry point.
  - `.github/workflows/codeql.yml`, `.github/dependabot.yml` — code-scanning + dependency-review signals.
  - `.github/workflows/ci.yml` — wires the gate and uploads test evidence.
  - `.github/instructions/evaluation-tuning.instructions.md` — path-scoped evaluation/tuning rules.
  - `.github/skills/root-cause-triage/SKILL.md` — reusable triage playbook.
  - `shared/` — `EvaluationSignal`, `TuningLever`, `FailureSignature`, `RootCause`, `EvaluationReport`,
    `EvaluationRecord`; `DiagnoseRootCauseUseCase`, `EvaluateRunUseCase`, `RecordEvaluationUseCase`;
    `EvaluationRecordRepository` port + `InMemoryEvaluationRecordRepository`; Koin bindings; unit tests.

## Boundaries
- **Touched:** the files above; `.github/actions/`, `.github/workflows/`, `.github/instructions/`,
  `.github/skills/`, `docs/`, `shared/src/commonMain/.../domain|data|di`, `shared/src/commonTest`,
  `README.md`.
- **Forbidden:** `.github/copilot-instructions.md` (Domain 1 contract), existing app behavior,
  existing public interfaces/DTOs, `local.properties`, `*.scp`, credentials, keystores.
- **Platform portability:** all new `shared/` code is pure Kotlin in `commonMain`/`commonTest`
  (no `android.*`, Ktor, Compose, or JVM-only APIs).

## Steps
1. **Branch Isolation:** create `feat/gh-600-domain-4-evaluation-tuning` from `origin/master`.
2. **Evaluation Domain Slice (Kotlin):** add the evidence model, root-cause table, evaluation and
   recording use cases, repository port/impl, Koin bindings, and `commonTest` unit tests.
3. **Reusable Quality Gate:** add the tool-agnostic composite action plus the `workflow_call`
   workflow, and wire it into `ci.yml` alongside a test-evidence artifact upload.
4. **Native Scans:** add `codeql.yml` (Kotlin analyzed via autobuild) and `dependabot.yml`.
5. **Path-Scoped Instructions:** add `evaluation-tuning.instructions.md` covering the triage/tuning
   rules and the reuse recipe for other repositories.
6. **Triage Skill:** add `root-cause-triage/SKILL.md`.
7. **Guide + README:** author the Domain 4 guide (with portability notes) and mark Domain 4
   implemented with evidence links; tick the roadmap item.
8. **Validation:** `./gradlew :shared:assemble :shared:jvmTest`; validate workflow/action YAML and
   `docs/ruleset.json`.
9. **Publish:** open a PR using `.github/pull_request_template.md`.

## Validation Criteria
- `./gradlew :shared:assemble :shared:jvmTest` succeeds; new `EvaluationTest` cases pass.
- `shared/src/commonMain/**` contains no Android/Ktor/Compose imports.
- All new workflow/action YAML parses; the gate uses least-privilege `permissions: contents: read`
  and `cancel-in-progress`.
- The dependent workflows still parse after editing `ci.yml`.
- Working tree contains only Domain 4 artifacts; no secrets or `*.scp` files are staged.
