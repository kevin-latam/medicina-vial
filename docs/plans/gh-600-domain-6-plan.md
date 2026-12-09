# Agent Plan: GH-600 Domain 6 — Guardrails & Accountability (medicina-vial)

## Goal

Implement GH-600 Domain 6 in `kevin-latam/medicina-vial` (matching `kevin-latam/Medicina Vial` commit
`c6bd00e` while preserving `medicina-vial`'s Vercel Wasm deployment and `build-and-test-wasm` required
check) so the repository demonstrates the full control stack — preventive hooks, a detective audit
trail, a corrective recovery ladder — plus the pure-Kotlin policy the hooks call into, and an
inventory of the platform-side controls a repository cannot commit.

## Scope & Autonomy Level

- **Autonomy Level:** Medium–High (new hooks, instructions, skill, docs, collaborator `bypass_actors`
  alignment, and a pure Kotlin domain slice with tests; no UI change; all 3 required check contexts
  preserved).
- **Inputs:** GH-600 Domain 6 requirements (study guide §7); `kevin-latam/Medicina Vial` commit
  `c6bd00e`; `medicina-vial`'s `deploy-vercel.yml` Wasm workflow and `docs/ruleset.json`.
- **Outputs:**
  - `shared/src/commonMain/kotlin/lat/medicina/shared/domain/model/GuardrailModels.kt`
  - `shared/src/commonMain/kotlin/lat/medicina/shared/domain/usecase/{ExtractGitPush,EvaluatePreToolUse,SelectGuardrailControl}UseCase.kt`
  - Koin registrations in `shared/src/commonMain/kotlin/lat/medicina/shared/di/AppModule.kt`,
    `shared/src/commonTest/kotlin/lat/medicina/shared/GuardrailTest.kt`
  - `.github/hooks/pre-tool-policy.json` + `scripts/{pre-tool-policy,post-tool-observe}.sh`
  - `scripts/pre_tool_policy.py` (hook IO seam, mirrors the Kotlin policy)
  - `.github/instructions/guardrails-accountability.instructions.md`,
    `.github/skills/stalled-agent-recovery/SKILL.md`, `.github/agents/kmp-auditor.agent.md`
  - `docs/GH-600-Domain-6-Guardrails-Accountability-Guide.md`, `docs/ruleset.json` (collaborator
    bypass actors — admin `5`, maintain `2`, write `4` — while keeping `build-and-test-wasm`), `docs/ruleset.md`,
    this plan
  - `README.md` Domain 6 row ⬜ → ✅
  - A hook/handoff **self-test** job in `.github/workflows/orchestration.yml` so the guardrail is
    exercised in CI, not just documented.

## Boundaries

- **Touched:** the files above.
- **Forbidden:** UI, `gradle/libs.versions.toml` dependency changes, removing any required check
  context (`build`, `build-and-test-wasm`, `quality-gate / quality-gate`), or adding any non-admin
  entry to `bypass_actors` in `docs/ruleset.json`.
- **Secrets:** no token, `VERCEL_TOKEN`, Vercel org/project ID, Supabase key, keystore,
  `signing.properties`, `local.properties`, or `*.scp` content in any hook, report, artifact, or job
  summary.
- **Cloud-agent correctness:** hooks provide `bash`/`command` (never `powershell`-only) and always
  `exit 0` so a broken guardrail fails open rather than breaking the agent.

## Steps

1. **Branch isolation:** same branch as Domain 5, off `origin/master`.
2. **Domain models:** `ControlType`, `HookDecision` (no `ASK`), `HookEvent`, CLI-only events,
   `capabilityForToolName`, `matchesMatcher` (anchored, never throws), `GitPush`, and the
   `GUARDRAIL_CONTROL_SELECTION` table.
3. **Use cases:** `ExtractGitPushUseCase`, `EvaluatePreToolUseUseCase` (deny protected ref / deny
   unprovable refspec / allow feature branch / fail open / never `ask`), `SelectGuardrailControlUseCase`
   (case-insensitive, `null` for unknown).
4. **Hooks:** `pre-tool-policy.json` (`matcher: bash|powershell`, 30 s timeouts) + the two executable
   scripts + the Python policy seam.
5. **Tests:** `GuardrailTest.kt` (anchored matcher, invalid matcher, tool mapping, push extraction,
   protected-ref deny, unprovable deny, feature allow, non-shell ignore, blank fail-open, control
   selection coverage incl. `null`, three families).
6. **CI self-test:** a `self-test` job in `orchestration.yml` asserting deny/allow/fail-open and that
   consolidation fails on missing evidence.
7. **Docs & ruleset:** Domain 6 guide, `docs/ruleset.json` (preserve `build`, `build-and-test-wasm`,
   `quality-gate / quality-gate`; align collaborator `bypass_actors`: admin `5`, maintain `2`, write `4`), `docs/ruleset.md` control
   inventory + platform checklist (including Vercel `production` environment), this plan, README row.
8. **Validation:** `:shared:jvmTest` and `:shared:detekt`; `bash -n`; hook JSON parses; hook pipeline
   demos produce the documented decisions.
9. **Publish:** open a PR using `.github/pull_request_template.md`.

## Validation Criteria

- `./gradlew :shared:jvmTest` passes (`GuardrailTest` = 12 tests).
- `./gradlew :shared:detekt` reports zero new findings.
- `bash -n` passes for both hook scripts; both are committed executable (`100755`).
- Hook pipeline: `git push origin master` → `deny`; bare `git push` → `deny`; `git push -u origin
  feat/x` → `allow`; `./gradlew …` → `allow`; non-shell tool → `allow`; garbage payload → allow with
  exit 0.
- `.github/hooks/pre-tool-policy.json` and `docs/ruleset.json` parse with `json.load`; every workflow
  parses with `yaml.safe_load`.
- `temp/agent-audit.log` stays gitignored; no UI or dependency change; no secrets staged.
