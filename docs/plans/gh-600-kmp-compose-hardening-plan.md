# Agent Plan: GH-600 Domains 1–4 KMP, Android & Compose Hardening (`medicina-vial`)

**Branch:** `feat/mvvm-kmp-refactor`
**Reference:** `kevin-latam/Medicina Vial@32c55faac01cfc14cc75578fcc4a233a27e1e1df`
**Goal:** Close remaining GH-600 Domains 1–4 gaps across Android, Compose Multiplatform, and KMP targets (JVM, Android, iOS, Wasm) so CI evidence, static analysis, agent guardrails, and state persistence match production KMP + Compose best practices while preserving `medicina-vial`'s Vercel Wasm deployment (`deploy-vercel.yml`).

---

## Scope & Autonomy Level
- **Autonomy Level:** Medium (CI workflow hardening, Detekt + Compose lint rules, agent/instruction scope updates, and documentation/persistence parity; no breaking changes to existing domain, Supabase, or UI behavior).
- **Inputs:**
  - Current `feat/mvvm-kmp-refactor` state with MVVM KMP refactor applied.
  - `.github/copilot-instructions.md` and `.github/instructions/*.instructions.md`.
- **Target Outputs:**
  - Updated CI & setup workflows (`.github/workflows/ci.yml`, `.github/workflows/copilot-setup-steps.yml`), preserving `.github/workflows/deploy-vercel.yml`.
  - Updated agent & instruction configs (`.github/agents/`, `.github/instructions/`, `.github/mcp.json`).
  - Compose-aware Detekt rules & multi-module Detekt coverage (`gradle/libs.versions.toml`, `shared/build.gradle.kts`, `androidApp/build.gradle.kts`, `composeApp/build.gradle.kts`).
  - Documented Compose/Android UI state tiers (`docs/GH-600-Domain-3-Memory-State-Guide.md`, `.github/instructions/state-persistence.instructions.md`).
  - Compose `Modifier` hygiene on `App(modifier: Modifier = Modifier)`.

## Boundaries
- **Touched:** `.github/**`, `config/detekt/**`, `docs/**`, `gradle/libs.versions.toml`, `shared/build.gradle.kts`, `androidApp/build.gradle.kts`, `composeApp/build.gradle.kts`, and any Kotlin files requiring fixes for newly enabled Compose/Android lint rules.
- **Forbidden:** Secrets, keystores (`*.jks`, `*.keystore`), `signing.properties`, `local.properties`, `*.scp`, direct pushes to `master`.
- **Preserved:** Pure-Kotlin `shared/src/commonMain/kotlin/lat/medicina/shared/domain/` isolation, tool-agnostic `.github/actions/evaluate/action.yml` and `.github/workflows/quality-gate.yml`, Vercel preview/production deployment (`.github/workflows/deploy-vercel.yml`), and `Shared.xcframework` compatibility.

---

## Phased Implementation Plan

### Phase 1: Domain 1 & Domain 4 — CI Signal & Evidence Hardening
1. **Fix test evidence upload ordering and fail-loudly policy (`.github/workflows/ci.yml`):**
   - Move `Upload test evidence` to run **after** `Run Tests (Wasm)` so JVM, Android, and Wasm test reports are all captured in the `test-reports` artifact.
   - Change `if-no-files-found: ignore` → `if-no-files-found: error` to align with `evaluation-tuning.instructions.md` ("Fail loudly on missing evidence").
2. **Add Android Lint & Android unit tests to CI (`.github/workflows/ci.yml`):**
   - Run `./gradlew :androidApp:lintDebug :androidApp:testDebugUnitTest` in the `build` job so `lint { abortOnError = true }` in `androidApp/build.gradle.kts` is enforced on every PR.
3. **Add iOS compilation check (`.github/workflows/ci.yml`):**
   - Add an `ios-compile` job running `./gradlew :shared:compileKotlinIosArm64 :shared:compileKotlinIosSimulatorArm64`.
     *Delivered on `ubuntu-latest` on every PR (see `docs/ruleset.md`); Kotlin/Native cross-compiles the
     Apple targets from Linux, so the original `macos-latest` + `push`-only design was unnecessary.*
4. **Expand quality-gate lint command (`.github/workflows/ci.yml`):**
   - Update `medicina_lint` to `./gradlew :shared:detekt :androidApp:detekt :composeApp:detekt --no-daemon --max-workers=2`.

### Phase 2: Domain 4 — Compose Static Analysis & Multi-Module Detekt Coverage
1. **Add Compose Detekt ruleset (`io.nlopez.compose.rules:detekt:0.4.22`):**
   - Register `composeRules = "0.4.22"` and `compose-rules-detekt` in `gradle/libs.versions.toml`.
   - Wire `detektPlugins(libs.compose.rules.detekt)` in `shared/build.gradle.kts`, `androidApp/build.gradle.kts`, and `composeApp/build.gradle.kts`.
2. **Expand Detekt coverage beyond `shared/` main sources:**
   - Add `src/commonTest/kotlin` to `shared/build.gradle.kts` detekt `source`.
   - Apply `alias(libs.plugins.detekt)` and configure `detekt { ... }` in `androidApp/build.gradle.kts` (`src/main/java`) and `composeApp/build.gradle.kts` (`src/wasmJsMain/kotlin`).
3. **Compose hygiene in `App.kt`:**
   - Accept `modifier: Modifier = Modifier` on `App(...)` and forward it to `AppContent(...)` / `Scaffold(modifier = modifier, ...)`.
   - Fix any legitimate findings surfaced by `compose-rules:detekt` across `shared`, `androidApp`, and `composeApp`.

### Phase 3: Domain 2 — Agent, Instruction & Tool Least-Privilege Alignment
1. **Expand architecture & reviewer scope to `androidApp/**`:**
   - Update `.github/instructions/kmp-architecture.instructions.md` frontmatter to `applyTo: "{shared/**,composeApp/**,androidApp/**}"` and add Compose `Modifier`/`rememberUpdatedState` and `androidApp/` host guidelines.
   - Update `.github/agents/kmp-reviewer.agent.md` to also inspect `androidApp/` (Compose host, Koin Android wiring, ProGuard/lint config).
2. **Align `kmp-implementer` verification command (`.github/agents/kmp-implementer.agent.md`):**
   - Include `./gradlew :shared:assemble :shared:jvmTest :shared:detekt :androidApp:detekt :composeApp:detekt` and target-specific checks (`:androidApp:assembleDebug :androidApp:lintDebug`, `:composeApp:wasmJsBrowserDistribution`).
3. **Tighten MCP tool scope (`.github/mcp.json`):**
   - Replace `"tools": ["*"]` with an explicit least-privilege allowlist of read-only GitHub MCP tools.
4. **Improve agent environment warming (`.github/workflows/copilot-setup-steps.yml`):**
   - Warm both `:shared:dependencies` and `:androidApp:dependencies`.

### Phase 4: Domain 3 — Compose UI State Tiers Documentation
1. **Document Compose/Android UI state tiers:**
   - Update `.github/instructions/state-persistence.instructions.md` and `docs/GH-600-Domain-3-Memory-State-Guide.md` with the three-tier Compose/KMP app state hierarchy (`remember`/`rememberSaveable`, `ViewModel` `StateFlow`, `datastore-preferences-core` / browser storage behind `domain/repository`).

---

## Validation Criteria
- [x] `./gradlew :shared:assemble :shared:jvmTest :shared:testDebugUnitTest :shared:detekt :androidApp:detekt :composeApp:detekt`
- [x] `./gradlew :androidApp:assembleDebug :androidApp:lintDebug :androidApp:testDebugUnitTest`
- [x] `./gradlew :composeApp:wasmJsBrowserDistribution`
- [x] YAML/JSON syntax validation across `.github/workflows/*.yml`, `.github/actions/evaluate/action.yml`, `.github/dependabot.yml`, `.github/mcp.json`, and `docs/ruleset.json`


