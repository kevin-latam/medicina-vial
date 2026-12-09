# Contributing to medicina-vial

Quick guide to the branch/PR flow and the **local checks to run before opening a PR**, so CI
runs (and your review) aren't wasted on an avoidable failure.

## Branching & PR rules

- Always work on a feature/fix branch (`feat/*`, `fix/*`). **Never push directly to `master`.**
- For architectural or multi-step work, write a plan first: `docs/plans/<feature>-plan.md`.
- Open PRs with `.github/pull_request_template.md` and fill in the **Validation Evidence** section
  with the exact commands you ran and their results.

## Pre-PR checklist (run these, in order)

```bash
# 1. Shared module builds and JVM + Android unit tests pass (required)
./gradlew :shared:assemble :shared:jvmTest :shared:testDebugUnitTest

# 2. Quality gate: detekt + Compose rules must pass (fails only on findings not in the baseline)
./gradlew :shared:detekt :androidApp:detekt :composeApp:detekt

# 3. Touched a UI, DI, serialization, or target? Validate the affected targets too
./gradlew :androidApp:assembleDebug :androidApp:lintDebug
./gradlew :androidApp:assembleRelease   # validates R8/ProGuard rules
./gradlew :composeApp:wasmJsBrowserDistribution

# 4. Touched workflows/config? Sanity-check the YAML/JSON parses
python3 -c "import yaml,glob; [yaml.safe_load(open(f)) for f in glob.glob('.github/workflows/*.yml')+['.github/actions/evaluate/action.yml','.github/dependabot.yml']]"
python3 -c "import json; json.load(open('docs/ruleset.json'))"
```

## Architecture & MVVM conventions

- **Clean Architecture:** Keep `shared/src/commonMain/.../domain/` pure Kotlin (no Android, Ktor, Compose, Koin, or JVM-only imports). Guard shared in-memory state with `kotlinx.coroutines.sync.Mutex`.
- **ViewModels & DI:** Extend `androidx.lifecycle.ViewModel` (JetBrains Lifecycle) using `viewModelScope`, register with `viewModelOf(...)` in `AppModule.kt`, inject in Compose via `koinViewModel()`, and collect flows with `collectAsStateWithLifecycle()`.
- **Navigation:** Use `@Serializable` type-safe routes under `presentation/navigation/` (`AppDestination`).
- **Logging & Networking:** Gate debug logging via `initLogger(isDebug = BuildConfig.DEBUG)` on Android (zero-arg `initLogger()` on iOS/Wasm). Never log unredacted `Authorization` or `apikey` headers.
- **Tests:** Add unit tests under `shared/src/commonTest/` (using `Dispatchers.setMain` / `resetMain` for ViewModel tests).

## Required checks (CI must be green before merge)

| Check | Workflow |
|---|---|
| `build` | `ci.yml` |
| `build-and-test-wasm` | `deploy-vercel.yml` |
| `quality-gate / quality-gate` | `ci.yml` → `quality-gate.yml` |

The quality gate runs detekt with the recorded baseline: **existing findings are known and
suppressed; any new finding fails the check.** Never edit `config/detekt/detekt-baseline.xml` to
silence a real issue — fix the code. Baseline regeneration (`./gradlew :shared:detektBaseline`) is
only for deliberate cleanup PRs where the baseline gets *smaller*.

## Things that are not allowed in a PR

- Secrets, keystores, `local.properties`, `signing.properties`, `*.scp` files.
- Android-only (`android.*`) or JVM-only APIs in `shared/src/commonMain/` (use `expect`/`actual`).
- Growth of the detekt baseline without an explicit cleanup rationale in the PR description.