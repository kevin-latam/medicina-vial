---
applyTo: "{.github/hooks/**,.github/workflows/**,scripts/pre_tool_policy.py,shared/src/commonMain/kotlin/lat/medicina/shared/domain/model/GuardrailModels.kt,shared/src/commonMain/kotlin/lat/medicina/shared/domain/usecase/EvaluatePreToolUseUseCase.kt,shared/src/commonMain/kotlin/lat/medicina/shared/domain/usecase/ExtractGitPushUseCase.kt,shared/src/commonMain/kotlin/lat/medicina/shared/domain/usecase/SelectGuardrailControlUseCase.kt,docs/**}"
---
# Guardrails & Accountability Guidelines (GH-600 Domain 6)

- **Layer the controls; never trust one.** Instructions guide, tool lists limit, hooks intercept,
  workflows validate, rulesets enforce, audit logs record. This repository's ruleset enforces
  `build`, `build-and-test-wasm` (Vercel Wasm gate), `quality-gate / quality-gate`, and `ios-compile`, with bypass
  limited to the RepositoryRole ids for admin (`5`), maintain (`2`), and write (`4`) — do not weaken
  it to unblock a PR.
- **Hooks fail open — the ruleset is the hard control.** A `preToolUse` hook that errors or returns
  nothing lets the tool run. Any hook here exits 0 and prints
  `{"permissionDecision": "allow|deny", "permissionDecisionReason": "..."}`; `ask` is never emitted
  because a cloud agent treats it as `deny`.
- **Keep the policy in Kotlin, the IO in the script.** `EvaluatePreToolUseUseCase` (pure, unit-tested)
  is the source of truth; `scripts/pre_tool_policy.py` is the thin hook seam that must stay in sync
  with it. A drift between them is a bug — change both in the same commit.
- **Deny what cannot be proven safe.** A push to `master`/`main` (including `HEAD:refs/heads/master`)
  is denied; a `git push` with no refspec is denied because its target is unprovable. The reason must
  be actionable ("open a pull request"), never a bare "blocked".
- **Never crash the tool call.** An invalid `matcher` regex returns "no match" — `matchesMatcher`
  catches `IllegalArgumentException`; an unreadable payload fails open with a logged reason.
- **`powershell`-only hooks are dead in the cloud agent.** Cloud hooks run Linux in `/workspace`;
  command hooks must provide `bash` or `command`. `permissionRequest`/`notification` are CLI-only.
- **Accountability needs a trail.** PR timeline, workflow logs/artifacts, check runs, session logs,
  and audit-log events (e.g. `artifact.destroy`) are the evidence set; the postToolUse observer
  appends agent activity to `$GITHUB_STEP_SUMMARY` (CI) or `temp/agent-audit.log` (local). Never write
  a keystore, Vercel token/ID, Supabase key, or `local.properties` value into any of them.
- **Protect Vercel Wasm production deploys.** `deploy-vercel.yml` gates production on the
  `production` GitHub Environment (required reviewers) and `build-and-test-wasm`; keep preview
  deploys scoped to non-`master` pushes.
- **Recovery is a control.** Stalled agents recover through documented moves (view session,
  `@copilot`, unassign/reassign, "Approve and run workflows"). Never force-merge, disable a check, or
  add a non-admin bypass actor to unstick an agent — see `.github/skills/stalled-agent-recovery/SKILL.md`.
