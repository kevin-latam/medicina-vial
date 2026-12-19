# GH-600 Domain 6: Implement Guardrails & Accountability Guide

Reference: [GH-600 Public Study Guide gist §7](https://gist.github.com/defconradio/e4941d7577cbd1e2a1b0ccf346515f74)

This guide covers **Domain 6** for `medicina-vial`: what stops an agent from doing something
unacceptable, and what proves afterwards who did what. Domain 5 made parallel work safe to *merge*;
Domain 6 makes it safe to *run*.

---

## 1. Core Philosophy: Layers, Not Walls

Each layer answers exactly one question:

| Layer | Question | Artifact here |
|---|---|---|
| Instructions | How should the agent behave? | `.github/copilot-instructions.md`, path-scoped `*.instructions.md` |
| Tool lists | What can it touch at all? | `tools:` frontmatter in `.github/agents/*.agent.md` |
| Hooks | Can this one action be intercepted? | `.github/hooks/*.json` + `EvaluatePreToolUseUseCase` |
| Workflows | Did the change pass validation? | `ci.yml`, `deploy-vercel.yml`, `quality-gate.yml`, `codeql.yml`, `orchestration.yml` |
| Rulesets | May it reach `master`? | `docs/ruleset.json` (`build`, `build-and-test-wasm`, `quality-gate / quality-gate`, `ios-compile`, admin/maintain/write bypass) |
| Audit logs | Who did what, when? | PR timeline, workflow logs, audit-log events |

**Policy vs guidance:** instructions *guide*, tool lists *limit*, hooks *intercept*, workflows
*validate*, rulesets *enforce*, audit logs *record*. "Be careful" is guidance — not a control.

---

## 2. Control Families

| Type | Purpose | Examples here |
|---|---|---|
| **Preventive** | Stop the action | ruleset + required reviews, Vercel `production` environment required reviewers, least-privilege tools, `preToolUse` push guardrail, MCP allowlist |
| **Detective** | Notice it happened | detekt, CodeQL, secret scanning, dependency review, postToolUse observer, audit logs |
| **Corrective** | Undo / recover | revert PR, rotate secret, unassign/reassign agent, re-run session |

Executable selection table:

```kotlin
SelectGuardrailControlUseCase()("prevent direct merge")     // PREVENTIVE — ruleset
SelectGuardrailControlUseCase()("detect hardcoded secret")  // DETECTIVE — secret scanning
SelectGuardrailControlUseCase()("compromise unknown")       // null → ask a human
```

An unknown scenario returns `null` on purpose — "there is no control for this" must never be guessed
at.

---

## 3. GitHub as the Control Plane

- Issues define work · branches isolate · PRs review · checks validate.
- **Ruleset:** `docs/ruleset.json` requires `build`, `build-and-test-wasm` (the Vercel Wasm app
  gate in `deploy-vercel.yml`), `quality-gate / quality-gate`, and `ios-compile` (the Kotlin/Native
  Apple-target compile), 1 approving review, stale
  dismissal, last-push approval, review-thread resolution, and grants bypass to the **admin,
  maintain, and write** repository roles (`RepositoryRole` ids `5`, `2`, `4` — i.e. admins and
  collaborators).
- **Vercel Wasm production deploy:** `deploy-vercel.yml` deploys preview builds on non-`master`
  pushes and gates `deploy-production` behind the `production` GitHub Environment (required
  reviewers).
- **Workflow approval:** when Copilot pushes workflow changes, the run waits for **"Approve and run
  workflows"**. That pause is a control working, not a broken build.
- **Audit-log events** answer "who deleted that artifact?" → `artifact.destroy`.

---

## 4. Hooks: Interception, Not Enforcement

```text
.github/hooks/pre-tool-policy.json            # config (preToolUse + postToolUse, matchers, timeouts)
.github/hooks/scripts/pre-tool-policy.sh      # → scripts/pre_tool_policy.py (decision JSON)
.github/hooks/scripts/post-tool-observe.sh    # → audit line
```

### The preToolUse contract

```json
{"permissionDecision": "deny", "permissionDecisionReason": "Open a pull request instead."}
```

`allow` runs the tool; `deny` blocks it (reason required); `ask` is CLI-only and **never emitted**
here, because a cloud agent treats `ask` as `deny`. (Hooks fail open: an error or empty output lets
the tool run — the ruleset is what actually enforces policy.)

### The four correctness rules

1. **Matchers are anchored regexes.** `"bash|powershell"` matches exactly those; `bash2` never
   matches. An invalid regex never matches (`matchesMatcher` catches `IllegalArgumentException`).
2. **Linux in the cloud.** Cloud hooks run in `/workspace`; a `powershell`-only entry never executes.
3. **Fail open, on purpose.** Scripts always `exit 0`; a broken guardrail must not break the agent.
4. **Match the tool names.** `view`=read, `grep`/`glob`=search, `edit`/`create`=edit, `bash`=execute,
   `task`=agent (`capabilityForToolName`).

### What the KMP guardrail does

```text
preToolUse on bash|powershell
├─ git push → master/main (incl. HEAD:refs/heads/master) → DENY "open a PR"
├─ git push with no refspec (target unprovable)           → DENY "push explicitly"
├─ git push to a feature branch                           → allow ("ruleset still gates master")
└─ anything else / a non-shell tool                        → allow
postToolUse on edit|create|bash
└─ audit line → $GITHUB_STEP_SUMMARY (CI) or temp/agent-audit.log (local, gitignored)
```

The policy lives in **Kotlin** (`EvaluatePreToolUseUseCase`, unit-tested); the Python script is the
thin hook seam and must stay in sync with it. A drift between them is a bug.

```bash
echo '{"toolName":"bash","toolArgs":{"command":"git push origin master"}}' \
  | bash .github/hooks/scripts/pre-tool-policy.sh
```

---

## 5. Stalled Agent Recovery (Corrective)

| Situation | Action |
|---|---|
| PR exists, no progress | **View session** |
| No response to PR comment | Comment `@copilot` |
| Cannot trigger response | Confirm write access |
| Issue-assigned work stuck | Unassign, then reassign Copilot |
| Stuck replying | Repeat the comment |
| Workflows not running | **Approve and run workflows** |

Full ladder (evidence reading + hard **never** list) in
[`.github/skills/stalled-agent-recovery/SKILL.md`](../.github/skills/stalled-agent-recovery/SKILL.md).

---

## 6. The Executable Slice (Kotlin, pure domain)

| Concern | Model / use case |
|---|---|
| Decisions, control types | `HookDecision`, `ControlType`, `HookEvent` |
| Matcher + tool semantics | `matchesMatcher`, `capabilityForToolName` |
| Push parsing | `ExtractGitPushUseCase` |
| Push guardrail | `EvaluatePreToolUseUseCase` |
| Control selection | `SelectGuardrailControlUseCase`, `GUARDRAIL_CONTROL_SELECTION` |
| Tests | `shared/src/commonTest/kotlin/lat/medicina/shared/GuardrailTest.kt` (12 tests) |

---

## 7. Repository Implementation Map

```text
medicina-vial/
├── .github/
│   ├── hooks/
│   │   ├── pre-tool-policy.json               # v1 config
│   │   └── scripts/{pre-tool-policy,post-tool-observe}.sh
│   ├── instructions/guardrails-accountability.instructions.md
│   ├── skills/stalled-agent-recovery/SKILL.md
│   └── workflows/orchestration.yml            # includes the hook & handoff self-test job
├── docs/
│   ├── plans/gh-600-domain-6-plan.md
│   ├── GH-600-Domain-6-Guardrails-Accountability-Guide.md   # this guide
│   ├── ruleset.json                           # enforcing layer (build, build-and-test-wasm, quality-gate, ios-compile)
│   └── ruleset.md                             # control inventory + platform checklist
└── shared/src/
    ├── commonMain/kotlin/lat/medicina/shared/domain/model/GuardrailModels.kt
    ├── commonMain/kotlin/lat/medicina/shared/domain/usecase/{ExtractGitPush,EvaluatePreToolUse,SelectGuardrailControl}UseCase.kt
    └── commonTest/kotlin/lat/medicina/shared/GuardrailTest.kt
```

---

## 8. What Cannot Live in This Repository

| Control | Where it actually lives |
|---|---|
| Secret scanning + push protection | Settings → Code security |
| Environment required reviewers (`production` Vercel Wasm deploy) | Settings → Environments |
| Audit-log events (`artifact.destroy`, `git.push`) | Org/enterprise audit log |
| `Approve and run workflows` | Repository Actions settings |
| MCP registry / egress allowlist | Org policy / firewall |

Documented with a verification checklist in `docs/ruleset.md`.

---

## 9. Validation

```bash
./gradlew :shared:jvmTest --offline      # GuardrailTest (12 tests)
./gradlew :shared:detekt --offline       # zero findings
bash -n .github/hooks/scripts/pre-tool-policy.sh
echo '{"toolName":"bash","toolArgs":{"command":"git push origin master"}}' \
  | bash .github/hooks/scripts/pre-tool-policy.sh   # deny
python3 -c "import json; json.load(open('.github/hooks/pre-tool-policy.json'))"
```

**Domain 6 traps:** guidance is not control · hooks fail open, rulesets enforce · `ask` is `deny` for
cloud agents · matcher regexes are anchored · powershell-only hooks don't run in the cloud ·
"Approve and run workflows" is accountability, not a broken build · a waiting check means the workflow
never reported it — fix the workflow, not the ruleset · never bypass, never disable to go green.
