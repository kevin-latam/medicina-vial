---
name: root-cause-triage
description: Triages CI/agent failures using GH-600 Domain 4 signals, root-cause table, and tuning precedence, then records durable evidence.
---
# Root-Cause Triage (GH-600 Domain 4)

Use this playbook when a build, agent run, or workflow fails and you need the *cause*, the *lever* to
tune, and *evidence* you can point a reviewer at.

## 1. Gather signals first
Collect what actually proves the failure before theorizing:

- Tests → behavior still works.
- Lint / typecheck → compile correctness and code quality.
- Code scanning (CodeQL) / secret scanning → vulnerabilities and leaked secrets.
- Dependency review → dependency risk.
- Workflow logs → command and environment failures.
- Workflow artifacts → files/results the run produced.
- Session logs → what the agent did and why.
- PR review / audit logs → human and administrative trail.

## 2. Match the symptom to a cause
Use the Domain 4 root-cause table (implemented as `DiagnoseRootCauseUseCase` /
`FailureSignature`):

| Symptom | Cause | Lever | Fix |
|---|---|---|---|
| Edits wrong files | scope too broad | tool scope | narrow tools, add path instructions |
| Cannot install deps | missing setup | environment | fix setup steps / package auth |
| Cannot reach a service | external access | environment | check MCP config, secret, firewall |
| Repeats work | missing durable state | memory/state | persist an artifact or session state |
| Asks questions in CI | interactive prompt | workflow | run non-interactively (`--no-ask-user`) |
| Stale style | stale context | instructions | update instructions/memory, re-verify branch |
| Agents conflict | shared branch | workflow | disjoint ownership, concurrency control |
| Blocked after push | approval needed | workflow | "Approve and run workflows" |
| Artifact missing | wrong path/retention | workflow | fix path, use `if-no-files-found: error` |

## 3. Tune in precedence order
prompt/task → instructions → tool scope → setup/environment → workflow → repo state → memory/state →
**model choice last**. Stop at the first lever that explains the failure.

## 4. Record durable evidence
- Write the diagnosis to the job summary and upload the report artifact (see the `evaluate` action).
- Persist a keyed `EvaluationRecord` (`branch@shortSha`) so the next run can compare.
- Never suppress a scanner to make the gate green; fix the code or dismiss only validated false
  positives.

## 5. Verify the fix
Re-run the smallest command that covers the change, confirm the signal flips to passed, and note the
exact command + result in the PR using the repo's `.github/pull_request_template.md`.
