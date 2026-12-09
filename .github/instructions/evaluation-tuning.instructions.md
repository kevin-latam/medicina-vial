---
applyTo: "{.github/actions/evaluate/**,.github/workflows/**,shared/src/commonMain/kotlin/lat/medicina/shared/domain/model/EvaluationModels.kt,shared/src/commonMain/kotlin/lat/medicina/shared/domain/usecase/DiagnoseRootCauseUseCase.kt,shared/src/commonMain/kotlin/lat/medicina/shared/domain/usecase/EvaluateRunUseCase.kt,shared/src/commonMain/kotlin/lat/medicina/shared/domain/usecase/RecordEvaluationUseCase.kt,shared/src/commonMain/kotlin/lat/medicina/shared/domain/repository/EvaluationRecordRepository.kt,shared/src/commonMain/kotlin/lat/medicina/shared/data/repository/InMemoryEvaluationRecordRepository.kt,shared/src/commonTest/kotlin/lat/medicina/shared/EvaluationTest.kt,docs/**}"
---
# Evaluation & Tuning Guidelines (GH-600 Domain 4)

- **Evaluate on evidence, not opinion:** a quality claim must cite a signal — tests, lint/typecheck,
  code scanning, secret scanning, dependency review, workflow logs, artifacts, session logs, PR
  review, or audit logs. If there is no signal, there is no evaluation.
- **Capture evidence durably:** put results in a workflow artifact, job summary, PR comment, or the
  keyed `EvaluationRecord`. Never leave the only copy of a result in chat or session memory.
- **Fail loudly on missing evidence:** an expected artifact/report that is absent is a failure, not a
  pass. Prefer `if-no-files-found: error` and an explicit non-zero exit.
- **Tune in precedence order:** prompt/task → instructions → tool scope → setup/environment →
  workflow → repo state → memory/state → model choice **last**. Reach for the model only after the
  cheaper levers are ruled out; encode this with `TuningLever(order)`.
- **One fix per lever:** de-duplicate recommendations by `TuningLever` so a report never repeats the
  same advice and the highest-leverage fix sorts first.
- **Never suppress a scanner to go green:** fix the code, keep the check required, and only dismiss
  an alert after validating it as a false positive.
- **Least privilege in the gate:** workflows are `permissions: contents: read` unless a scan needs
  `security-events: write`; never store secrets in the report, artifact, or summary.
- **Portability:** keep the domain slice pure Kotlin (no Android/Ktor/Compose/JVM-only APIs) and keep
  the reusable action/workflow tool-agnostic — callers pass their own commands.

## Reusing this scaffold in another repository

Copy these three pieces; they assume no language or tool:

1. `.github/actions/evaluate/action.yml` — the tool-agnostic gate (runs caller-supplied commands,
   writes `evaluation/report.md` to the job summary and an artifact).
2. `.github/workflows/quality-gate.yml` — the reusable caller entry point.
3. The domain slice (`EvaluationModels.kt`, the three use cases, the repository port/impl, and
   `EvaluationTest.kt`) if the project is Kotlin; otherwise port the model to the local language.

Then wire it up:

```yaml
jobs:
  quality-gate:
    uses: ./.github/workflows/quality-gate.yml
    with:
      medicina_lint: ./gradlew ktlintCheck detekt
      medicina_scan: ./gradlew dependencyCheckAnalyze
      medicina_fail_on_error: true
      medicina_setup_java: true
```
