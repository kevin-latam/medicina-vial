# Guardrail Control Inventory & Platform Checklist (GH-600 Domain 6)

The enforcing layer lives partly in this repository ([`ruleset.json`](./ruleset.json)) and partly in
GitHub settings. This file is the inventory: what each control does, where it lives, and how to verify
it.

---

## 1. In-repository controls (committed, verifiable)

| Control | File | Type | Status |
|---|---|---|---|
| Required checks `build` + `build-and-test-wasm` (Vercel Wasm) + `quality-gate / quality-gate` + `ios-compile` | [`ruleset.json`](./ruleset.json) | preventive | ✅ applied to `master` |
| 1 approving review, stale dismissal, last-push approval, thread resolution | [`ruleset.json`](./ruleset.json) | preventive | ✅ applied |
| Bypass granted to Repository **admin** (`actor_id: 5`), **maintain** (`2`), **write** (`4`) roles | [`ruleset.json`](./ruleset.json) | preventive | ✅ applied |
| Deletion / non-fast-forward protection | [`ruleset.json`](./ruleset.json) | preventive | ✅ applied |
| Repo-wide agent instructions + secrets policy | [`../.github/copilot-instructions.md`](../.github/copilot-instructions.md) | guidance | ✅ |
| KMP architecture instructions (pure `domain/`) | [`../.github/instructions/kmp-architecture.instructions.md`](../.github/instructions/kmp-architecture.instructions.md) | guidance | ✅ |
| Least-privilege agent tools | [`../.github/agents/`](../.github/agents/) | preventive | ✅ (`read`/`search` reviewers; `execute` verifier only) |
| `preToolUse` push guardrail | [`../.github/hooks/pre-tool-policy.json`](../.github/hooks/pre-tool-policy.json) | preventive | ✅ deny protected-ref / unprovable refspec |
| `postToolUse` activity audit line | same config + `post-tool-observe.sh` | detective | ✅ CI summary / `temp/agent-audit.log` |
| detekt with `fail_on_error` | [`../.github/workflows/ci.yml`](../.github/workflows/ci.yml) → `quality-gate` | detective | ✅ required check |
| Vercel Wasm build, test & gated production deploy | [`../.github/workflows/deploy-vercel.yml`](../.github/workflows/deploy-vercel.yml) | preventive + detective | ✅ `build-and-test-wasm` required; `production` environment gates prod deploy |
| CodeQL | [`../.github/workflows/codeql.yml`](../.github/workflows/codeql.yml) | detective | ✅ advisory (triage, don't suppress) |
| Dependency review (Dependabot) | [`../.github/dependabot.yml`](../.github/dependabot.yml) | detective | ✅ |
| Coordination conflict prevention | [`../.github/workflows/orchestration.yml`](../.github/workflows/orchestration.yml) | preventive | ✅ disjoint ownership + concurrency |
| Guardrail self-test in CI | same workflow (`self-test` job) | detective | ✅ denies/allows/fails-open asserted |

**Policy engine (executable Kotlin):** `shared/src/commonMain/kotlin/lat/medicina/shared/domain/usecase/EvaluatePreToolUseUseCase.kt`,
`ExtractGitPushUseCase.kt`, `SelectGuardrailControlUseCase.kt`; tests in `.../commonTest/kotlin/lat/medicina/shared/GuardrailTest.kt`.

---

## 2. Platform-side controls (settings — verify, don't simulate)

| Control | Where | Verify by | Type |
|---|---|---|---|
| Secret scanning + **push protection** | Settings → Code security | push a canary token on a throwaway branch; GitHub blocks it | detective + preventive |
| Dependency graph / Dependabot alerts | Settings → Code security | alert appears on a known-vulnerable dep | detective |
| **Environment required reviewers** (`production` Vercel Wasm deploy) | Settings → Environments → `production` | `deploy-production` in `deploy-vercel.yml` pauses awaiting approval | preventive |
| `Approve and run workflows` | Settings → Actions → General | new workflow waits for approval after a Copilot push | preventive (accountability) |
| Read-only default `GITHUB_TOKEN` | same page | default is "Read repository contents" | preventive |
| Audit log: `artifact.destroy`, `git.push` | Org → Settings → Audit log | event query returns the actor | detective |
| MCP server registry / egress allowlist | Org Copilot policy / firewall | only allow-listed servers reachable | preventive |

### Verification one-liners (admin token required)

```bash
curl -sS -H "Authorization: Bearer $GH_TOKEN" -H "Accept: application/vnd.github+json" \
  https://api.github.com/repos/kevin-latam/medicina-vial/rulesets | python3 -m json.tool

curl -sS -H "Authorization: Bearer $GH_TOKEN" -H "Accept: application/vnd.github+json" \
  https://api.github.com/repos/kevin-latam/medicina-vial \
  | python3 -c "import json,sys; r=json.load(sys.stdin); s=r['security_and_analysis']; print('push_protection:', s['secret_scanning_push_protection']['status'])"
```

---

## 3. Known trap: a required check that never reports

A status sitting in "Expected — waiting for status to be reported" means **the workflow died before it
started**, not that the ruleset is wrong. A common cause is a reusable workflow requesting more
permissions than its caller grants (the caller then fails at startup). Fix the reporting workflow;
never edit or weaken the ruleset to clear the block.

---

## 4. What must never happen

- Bypass for a role below write (read/triage), or the `write`/`maintain`/`admin` bypass entries in `bypass_actors` replaced by agent/bot apps, or a required context (`build`, `build-and-test-wasm`, `quality-gate / quality-gate`, `ios-compile`) removed to unblock a PR.
- A scanner (detekt, CodeQL) disabled or baseline-suppressed to go green.
- A keystore, `VERCEL_TOKEN`, Vercel org/project ID, Supabase secret, `local.properties` value, or
  `*.scp` content written into any hook, report, artifact, or job summary.
- A blocked review thread resolved without the fix, or a force-merge to "keep moving".
