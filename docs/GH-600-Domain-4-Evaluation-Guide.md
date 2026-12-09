# GH-600 Domain 4: Evaluation, Error Analysis & Tuning Guide

> **Target Profile:** `kevin-latam`
> **Standard:** GH-600: Developing in Agentic AI Systems — Domain 4 (Evaluation, Error Analysis, and Tuning)
> **Applicable Repository:** `kevin-latam/medicina-vial` (Kotlin Multiplatform Clean Architecture / MVVM)
> **Reference:** [GH-600 Public Study Guide §5](https://gist.github.com/defconradio/e4941d7577cbd1e2a1b0ccf346515f74#5-domain-4-evaluation-error-analysis-and-tuning)

---

## 1. Core Philosophy: Evidence, Not Opinion

Domain 4 is where an agentic system stops being "plausible" and becomes **measurable**. A quality
claim is only valid when it cites a signal a human or a later agent can inspect. Three rules drive
every decision:

| Rule | Meaning |
|---|---|
| Evaluation is evidence-based | The answer is in logs, scans, checks, artifacts, or review comments — not in vibes. |
| Failure has a cause and a lever | Every symptom maps to one root cause and one place to tune. |
| Tune cheap levers before the model | Prompt → instructions → tools → environment → workflow → state → **model last**. |

This repository ships Domain 4 as a **reusable scaffold**: a deterministic root-cause model in pure
Kotlin plus a tool-agnostic CI gate that assumes no language or analyzer, so the same pattern can be
copied into any other project.

---

## 2. Evaluation Signals

Signals are the proof sources. In code they are `EvaluationSignal`:

| Signal | What it proves |
|---|---|
| `TESTS` | behavior still works |
| `LINT_TYPECHECK` | code quality / compile correctness |
| `CODE_SCANNING` | vulnerability detection (e.g. CodeQL) |
| `SECRET_SCANNING` | leaked secret detection |
| `DEPENDENCY_REVIEW` | dependency risk |
| `WORKFLOW_LOGS` | command and environment failures |
| `WORKFLOW_ARTIFACTS` | files/results a workflow produced |
| `SESSION_LOGS` | what the agent did and why |
| `PR_REVIEW` | human/agent review trail |
| `AUDIT_LOGS` | administrative/security events |

Each observed signal becomes an `EvaluationEvidence(signal, passed, detail)`. A run is healthy only
when every evidence entry passed and no symptoms were diagnosed (`EvaluationReport.isHealthy`).

### Signal coverage in this repository

| Signal | Mechanism here |
|---|---|
| `TESTS` | `ci.yml` test job + `test-reports` artifact |
| `LINT_TYPECHECK` | detekt (default rules + baseline) via the quality gate |
| `CODE_SCANNING` | `codeql.yml` → Security tab (sarif) |
| `SECRET_SCANNING` | GitGuardian + GitHub native secret scanning |
| `DEPENDENCY_REVIEW` | `dependabot.yml` |
| `WORKFLOW_LOGS` | GitHub Actions built-in |
| `WORKFLOW_ARTIFACTS` | `evaluate` action + test / wasm / durable-state artifacts |
| `SESSION_LOGS` | Domain 3 (`session-state-recovery` skill, `~/.copilot` logs) |
| `PR_REVIEW` | PR template evidence checklist + gate report posted as a PR comment |
| `AUDIT_LOGS` | referenced (e.g. `artifact.destroy`); enforcement belongs to Domain 6 |

---

## 3. Root Cause Table

`DiagnoseRootCauseUseCase` turns the study-guide table into reviewable code. Each
`FailureSignature` maps to a `RootCause`, a `TuningLever`, and a concrete fix:

| Symptom (`FailureSignature`) | Cause (`RootCause`) | Lever (`TuningLever`) |
|---|---|---|
| Edits files outside scope | `SCOPE_TOO_BROAD` | `TOOL_SCOPE` |
| Cannot install dependencies | `MISSING_SETUP` | `SETUP_ENVIRONMENT` |
| Cannot reach an external service | `EXTERNAL_ACCESS` | `SETUP_ENVIRONMENT` |
| Repeats work already done | `MISSING_DURABLE_STATE` | `MEMORY_STATE` |
| Asks questions in CI | `INTERACTIVE_PROMPT` | `WORKFLOW` |
| Stale style / conventions | `STALE_CONTEXT` | `INSTRUCTIONS` |
| Agents conflict on shared files | `SHARED_BRANCH_CONFLICT` | `WORKFLOW` |
| Workflow blocked after push | `APPROVAL_REQUIRED` | `WORKFLOW` |
| Expected artifact missing | `ARTIFACT_MISSING` | `WORKFLOW` |

A fix always targets the earliest lever that can plausibly explain the symptom, which is what keeps
the model choice a last resort.

---

## 4. Tuning Levers & Precedence

`TuningLever` encodes the order in which to tune. `EvaluationReport.recommendations` de-duplicates by
lever and sorts by this order, so the highest-leverage fix is always first:

| Order | Lever | Tune when |
|---|---|---|
| 1 | `PROMPT_TASK` | the task statement is ambiguous |
| 2 | `INSTRUCTIONS` | style/convention is wrong or repeatedly ignored |
| 3 | `TOOL_SCOPE` | the agent lacks capability or has too much access |
| 4 | `SETUP_ENVIRONMENT` | dependency install or runner toolchain fails |
| 5 | `WORKFLOW` | validation/artifacts/approvals/concurrency are wrong |
| 6 | `REPO_STATE` | the current code/ref itself is the problem |
| 7 | `MEMORY_STATE` | the agent repeats work or uses stale facts |
| 8 | `MODEL_CHOICE` | only after 1–7 are ruled out |

---

## 5. Artifact & Audit Evaluation

Artifacts are the durable form of an evaluation. The reusable gate writes
`evaluation/report.md` and uploads it:

```yaml
- uses: actions/upload-artifact@v4
  with:
    name: evaluation-report
    path: evaluation
    if-no-files-found: error
    retention-days: 7
```

`retention-days` bounds cost. `if-no-files-found: error` makes a missing report a failure — an
absent evaluation must never be read as a pass. Manual artifact deletion is logged as
`artifact.destroy` in the audit log, filterable by `actor`, `repo`, and `created_at`.

### Posting evidence to the PR

Set `medicina_comment: true` to post the report where review happens (the `PR_REVIEW` signal). It uses
plain `gh pr comment` — no third-party action — and requires `pull-requests: write` on the workflow.
It is a no-op outside `pull_request` events and never fails the job if commenting is unavailable.

### Promoting the gate to a required check

The evaluation gate becomes merge-governing by adding its job context to the branch ruleset:

```json
{ "context": "quality-gate / quality-gate" }
```

Add it to `required_status_checks` in `docs/ruleset.json` **after** the gate is green in CI.

---

## 6. Worked Examples

**Workflow failure**

```text
npm ci
ERR! code E401
```

Likely cause: package-registry authentication or a missing secret. Best tuning: fix setup steps /
package auth — not broader shell access.

**Security scan failure**

```text
CodeQL detected: path traversal in upload handler
```

Best response: fix the code and keep CodeQL required. Do not suppress the alert unless it is a
validated false positive.

**Agent tool misuse**

```text
tool=execute command="git push origin main"
```

Best response: deny direct push via tool policy/hook and rely on branch protection — instruct the
agent to open a PR instead.

**Artifact missing**

```text
Warning: No files were found with the provided path: review.md
```

Best response: check the artifact `path`, use `if-no-files-found: error`, and confirm the writer ran
before the upload.

---

## 7. Durable Evidence & Comparison

`RecordEvaluationUseCase` persists an `EvaluationRecord` keyed `branch@shortSha` (the Domain 3
convention). A later run reads `EvaluationRecordRepository.latest(key)` to compare against the
previous evaluation instead of relying on memory of what failed last time.

| Need | Store in |
|---|---|
| Full per-signal detail | workflow artifact (`evaluation/report.md`) |
| Human-readable verdict | `$GITHUB_STEP_SUMMARY` / PR comment |
| Cross-run comparison | keyed `EvaluationRecord` |
| Security finding | Code scanning alerts / sarif artifact |
| Dependency risk | Dependabot PR |

**Domain 4 traps**

- Treating a missing artifact/report as success — it is a failure.
- Jumping to "change the model" before checking prompt, instructions, and tools.
- Suppressing a scanner to make a gate green.
- Keeping the only copy of a result in chat or session memory.

---

## 8. Repository Implementation Map

```text
medicina-vial/
├── .github/
│   ├── actions/evaluate/action.yml               # Tool-agnostic composite quality gate
│   ├── workflows/quality-gate.yml                # Reusable (workflow_call) entry point
│   ├── workflows/codeql.yml                      # Code-scanning signal (Kotlin via autobuild)
│   ├── dependabot.yml                            # Dependency-review signal
│   ├── workflows/ci.yml                          # Wires the gate + uploads test evidence
│   ├── instructions/evaluation-tuning.instructions.md
│   └── skills/root-cause-triage/SKILL.md         # Triage playbook
├── docs/
│   ├── plans/gh-600-domain-4-plan.md             # Durable plan artifact
│   └── GH-600-Domain-4-Evaluation-Guide.md       # This guide
├── config/detekt/
│   ├── detekt.yml                                # Generic detekt config (default rules + warningsAsErrors)
│   └── detekt-baseline.xml                       # Known pre-existing findings; new debt fails the gate
└── shared/src/
    ├── commonMain/kotlin/lat/medicina/shared/
    │   ├── domain/model/EvaluationModels.kt       # Signals, levers, signatures, report, record
    │   ├── domain/repository/EvaluationRecordRepository.kt
    │   ├── domain/usecase/DiagnoseRootCauseUseCase.kt
    │   ├── domain/usecase/EvaluateRunUseCase.kt
    │   ├── domain/usecase/RecordEvaluationUseCase.kt
    │   └── data/repository/InMemoryEvaluationRecordRepository.kt
    └── commonTest/kotlin/lat/medicina/shared/
        └── EvaluationTest.kt                      # Signal, root-cause, precedence, persistence tests
```

---

## 9. Reusing This Scaffold in Another Project

Three pieces are project-agnostic; copy them as-is:

1. `.github/actions/evaluate/action.yml` — runs caller-supplied commands, writes the report to the
   job summary and an artifact, and can fail the job.
2. `.github/workflows/quality-gate.yml` — the `workflow_call` entry point.
3. The domain slice (if the project is Kotlin); otherwise port `EvaluationModels.kt` and the three use
   cases to the local language.

Wire it up with the caller's own tools:

```yaml
jobs:
  quality-gate:
    uses: ./.github/workflows/quality-gate.yml
    with:
      medicina_lint: ./gradlew :shared:detekt
      medicina_scan: ./gradlew dependencyCheckAnalyze
      medicina_fail_on_error: true
      medicina_setup_java: true
```

Start with `medicina_fail_on_error: false`, confirm the gate is green, then flip it to `true` — the same
"earn the check" path used here.

---

## 10. Validation

```bash
# Pure-Kotlin evaluation logic + root-cause/precedence tests
./gradlew :shared:assemble :shared:jvmTest

# Lint signal (fails only on new debt; regenerate the baseline with `:shared:detektBaseline`)
./gradlew :shared:detekt

# Workflow / action / config sanity
python3 -c "import yaml,glob; [yaml.safe_load(open(f)) for f in glob.glob('.github/workflows/*.yml')+['.github/actions/evaluate/action.yml','.github/dependabot.yml']]"
python3 -c "import json; json.load(open('docs/ruleset.json'))"
```

Domain purity check: no Android, Ktor, Compose, or JVM-only imports may appear under
`shared/src/commonMain/**/domain/`.
