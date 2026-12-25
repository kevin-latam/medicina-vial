# Medicina Vial — KMP App & GH-600 Scaffold

[![CI](https://github.com/kevin-latam/medicina-vial/actions/workflows/ci.yml/badge.svg)](https://github.com/kevin-latam/medicina-vial/actions/workflows/ci.yml) [![build](https://github.com/kevin-latam/medicina-vial/actions/workflows/ci.yml/badge.svg?job=build)](https://github.com/kevin-latam/medicina-vial/actions/workflows/ci.yml?query=branch%3Amaster) [![ios-compile](https://github.com/kevin-latam/medicina-vial/actions/workflows/ci.yml/badge.svg?job=ios-compile)](https://github.com/kevin-latam/medicina-vial/actions/workflows/ci.yml?query=branch%3Amaster) [![quality-gate](https://github.com/kevin-latam/medicina-vial/actions/workflows/ci.yml/badge.svg?job=quality-gate)](https://github.com/kevin-latam/medicina-vial/actions/workflows/ci.yml?query=branch%3Amaster) [![CodeQL](https://github.com/kevin-latam/medicina-vial/actions/workflows/codeql.yml/badge.svg)](https://github.com/kevin-latam/medicina-vial/actions/workflows/codeql.yml)

**[Download Android APK (v0.1.0-alpha.4)](https://github.com/kevin-latam/medicina-vial/releases/download/v0.1.0-alpha.4/medicina-vial-release.apk)** · Android 7.0+ · [Release notes and SHA-256](CHANGELOG.md)

[Información](https://medicina.lat/about.html) · [Privacidad](https://medicina.lat/privacy.html) · [Términos](https://medicina.lat/terms.html)

A Kotlin Multiplatform MVVM scaffold implementing **medicina.lat** (including its Vercel-deployed Wasm web app) and all six domains of the **GH-600 Agentic AI Systems** study guide. Reference study guide: [GH-600 Public Study Guide gist](https://gist.github.com/defconradio/e4941d7577cbd1e2a1b0ccf346515f74).

## Vision triage (demo)

The questionnaire records observations, not a diagnosis or fitness-to-drive decision. It requires a response, not a passing score. It does not request camera access.

- **Color:** Three generated dot plates, one per palette, sampled from twelve. The encrypted local draft preserves plate IDs and choice order. These are not validated Ishihara plates.
- **Near reading:** Five rows of decreasing text size at arm's length. Screen dimensions and viewing distance are not calibrated, so this cannot measure distance vision or produce a Snellen fraction.
- **Radial pattern:** The user compares the lines with each eye and reports the less clear view. This is a single observation, not an astigmatism diagnosis.

Only the existing vision summaries go into the reservation, not the individual numbers or typed letters. For future work, [WHOeyes](https://www.who.int/teams/noncommunicable-diseases/sensory-functions-disability-and-rehabilitation/whoeyes) and [Peek Acuity](https://peekvision.org/resources/research/validating-our-vision-test/) illustrate directional E responses. [Peek's calibration guide](https://peekvision.org/solutions/peek-acuity/peek-acuity-calibration/) explains why device-reported density alone is insufficient.

## CI triggers

Android, JVM, Wasm, Agent Orchestration and Durable State Handoff run on
pull requests. To compile the iOS device and simulator targets, select the
branch under **Actions → CI → Run workflow** and check `run_ios`. This is
a Linux cross-compile, not a simulator test or a signed iOS build.

## GH-600 Domain Status

| Domain | Status | Repository evidence |
|---|---|---|
| **Domain 1: Prepare Agent Architecture and SDLC Processes** | Implemented | [Copilot instructions](.github/copilot-instructions.md), [KMP instructions](.github/instructions/kmp-architecture.instructions.md), [PR template](.github/pull_request_template.md), [CI workflow](.github/workflows/ci.yml), [Domain 1 guide](docs/GH-600-Domain-1-SDLC-Guide.md) |
| **Domain 2: Implement Tool Use and Environment Interaction** | Implemented | [Implementer agent](.github/agents/kmp-implementer.agent.md), [Reviewer agent](.github/agents/kmp-reviewer.agent.md), [Use-case skill](.github/skills/new-usecase/SKILL.md), [KMP debugging skill](.github/skills/kmp-gradle-debugging/SKILL.md), [Cloud setup](.github/workflows/copilot-setup-steps.yml), [Domain 2 guide](docs/GH-600-Domain-2-Tools-Environment-Guide.md), [Domain 2 plan](docs/plans/gh-600-domain-2-plan.md) |
| **Domain 3: Manage Memory, State, and Execution** | Implemented | [State instructions](.github/instructions/state-persistence.instructions.md), [Session recovery skill](.github/skills/session-state-recovery/SKILL.md), [Durable handoff workflow](.github/workflows/durable-state.yml), [Session state slice](shared/src/commonMain/kotlin/lat/medicina/shared/domain/model/SessionState.kt), [SDK examples](docs/examples/sdk-session-persistence.md), [Domain 3 guide](docs/GH-600-Domain-3-Memory-State-Guide.md), [Domain 3 plan](docs/plans/gh-600-domain-3-plan.md) |
| **Domain 4: Evaluation, Error Analysis, and Tuning** | Implemented | [Reusable quality gate](.github/workflows/quality-gate.yml), [evaluate action](.github/actions/evaluate/action.yml), [CodeQL](.github/workflows/codeql.yml), [Dependabot](.github/dependabot.yml), [Triage instructions](.github/instructions/evaluation-tuning.instructions.md), [Root-cause skill](.github/skills/root-cause-triage/SKILL.md), [Evaluation slice](shared/src/commonMain/kotlin/lat/medicina/shared/domain/model/EvaluationModels.kt), [Domain 4 guide](docs/GH-600-Domain-4-Evaluation-Guide.md), [Domain 4 plan](docs/plans/gh-600-domain-4-plan.md) |
| **Domain 5: Orchestrate Multi-Agent Coordination** | Implemented | [Orchestration workflow](.github/workflows/orchestration.yml), [Orchestrator agent](.github/agents/coordination-orchestrator.agent.md), [Coordination instructions](.github/instructions/multi-agent-coordination.instructions.md), [Handoff skill](.github/skills/multi-agent-handoff/SKILL.md), [Coordination slice](shared/src/commonMain/kotlin/lat/medicina/shared/domain/model/CoordinationModels.kt), [Consolidation seam](scripts/consolidate_handoffs.py), [Domain 5 guide](docs/GH-600-Domain-5-Multi-Agent-Guide.md), [Domain 5 plan](docs/plans/gh-600-domain-5-plan.md) |
| **Domain 6: Implement Guardrails and Accountability** | Implemented | [Hook policy](.github/hooks/pre-tool-policy.json), [Push guardrail](.github/hooks/scripts/pre-tool-policy.sh), [Activity observer](.github/hooks/scripts/post-tool-observe.sh), [Auditor agent](.github/agents/kmp-auditor.agent.md), [Guardrails instructions](.github/instructions/guardrails-accountability.instructions.md), [Recovery skill](.github/skills/stalled-agent-recovery/SKILL.md), [Guardrail slice](shared/src/commonMain/kotlin/lat/medicina/shared/domain/model/GuardrailModels.kt), [Ruleset](docs/ruleset.json), [Control inventory](docs/ruleset.md), [Domain 6 guide](docs/GH-600-Domain-6-Guardrails-Accountability-Guide.md), [Domain 6 plan](docs/plans/gh-600-domain-6-plan.md) |

### Domain 1–6 Todo / Roadmap

- [x] Repository-wide Copilot instructions
- [x] Path-specific KMP architecture instructions
- [x] Pull request template with risk and validation evidence
- [x] CI with concurrency controls and target builds
- [x] Custom implementer and reviewer agents
- [x] Reusable use-case prompt template
- [x] KMP Gradle debugging skill
- [x] Copilot cloud environment setup workflow
- [x] Memory/session handoff conventions, durable-state workflow, and resume/drift domain slice (Domain 3)
- [x] Add evaluation artifacts and root-cause run reports (Domain 4)
- [x] Multi-agent orchestration: disjoint-ownership matrix, `needs` consolidation, durable handoff artifacts, and the coordination Kotlin slice (Domain 5)
- [x] Repository hooks (`preToolUse` push guardrail + `postToolUse` observer), guardrail Kotlin slice, recovery skill, control inventory, and a CI hook self-test (Domain 6)

## KMP MVVM Features

*   **Architecture:** Clean Architecture + MVVM (Model-View-ViewModel)
*   **Dependency Injection:** [Koin](https://insert-koin.io/) (v4.0.0)
*   **Networking:** [Ktor](https://ktor.io/) (v3.0.1) with ContentNegotiation & Serialization
*   **Logging:** [Napier](https://github.com/AAkira/Napier) (v2.7.1)
*   **Resources:** [JetBrains Compose Multiplatform Resources](https://www.jetbrains.com/help/kotlin-multiplatform-dev/compose-multiplatform-resources.html) (Shared Strings, Images, Fonts)
*   **Persistence:** [AndroidX DataStore](https://developer.android.com/topic/libraries/architecture/datastore) (Preferences)
*   **Navigation:** [JetBrains Compose Navigation](https://www.jetbrains.com/help/kotlin-multiplatform-dev/compose-navigation.html)
*   **Targets:** Android, iOS, JVM (Desktop), Wasm (Web)

## Project Structure

The `shared` module is organized following Clean Architecture principles:

```text
shared/src/commonMain/kotlin/lat/medicina/shared/
├── di/                 # Dependency Injection (Koin Modules)
├── domain/             # Business Logic (Entities, Use Cases, Repository Interfaces)
├── data/               # Data Layer (API Implementations, DTOs, Repository Impls)
└── presentation/       # UI State Holders (ViewModels, StateFlow)

shared/src/commonMain/composeResources/
├── drawable/           # Shared Images (SVG/XML)
├── values/             # Shared Strings & Colors
```

## Tech Stack & Configuration

*   **Kotlin:** 2.1.20
*   **Java:** JDK 21 (Toolchain enforced)
*   **Build System:** Gradle + Version Catalog (`libs.versions.toml`) + Default KMP Hierarchy Template

### Libraries Included:
1.  **Koin:** Pre-configured `initKoin`, `platformModule`, and `networkModule` for cross-platform DI.
2.  **Ktor Client:** Configured with JSON serialization (`kotlinx.serialization`) and Timeouts.
3.  **Napier:** Initialized via `initLogger()` on Android, iOS, and Wasm for cross-platform logging.
4.  **Compose Resources:** Type-safe access to resources via `lat.medicina.shared.resources.Res`.

## How to Build

### 1. Build Shared Module
```bash
./gradlew :shared:build
```

### 2. Setup (Linux / Local Workstation)
- **Android Studio JDK:** `.idea/gradle.xml` and `.idea/misc.xml` are preconfigured to use `jbr-21` (JDK 21).
- **Local Network / Tor-routed Shells:** If `torsocks` is active in your shell, prefix local Gradle/server commands with `LD_PRELOAD=` or run `source torsocks off` for direct local IP access.
- **Chromium for Wasm Karma Tests:** Set `CHROME_BIN` so `wasmJsBrowserTest` can launch headless Chromium/Chrome:
```bash
export CHROME_BIN=$(which chromium || which chromium-browser || which google-chrome)
./gradlew kotlinUpgradeYarnLock --no-daemon && ./gradlew clean build --no-daemon
```
Or run only Wasm tests:
```bash
export CHROME_BIN=$(which chromium || which chromium-browser || which google-chrome)
./gradlew :shared:wasmJsBrowserTest
```
Or build without Wasm browser tasks:
```bash
./gradlew build -x wasmJsBrowserTest -x wasmJsBrowserDistribution
```

## Running the Apps

### 1. Run Android App
```bash
./gradlew :androidApp:installDebug
```
Tip: To connect an Android device/emulator to a local backend, forward ports with `adb reverse tcp:8081 tcp:8081`.

### 2. Generate Resources
If you add new images or strings, run this to regenerate the `Res` class:
```bash
./gradlew :shared:generateComposeResClass
```

### 3. Run Web App (Wasm)
Dev server with live reload & source debugging:
```bash
./gradlew :composeApp:wasmJsBrowserDevelopmentRun
```
Or build the distribution and serve locally with Cross-Origin Isolation headers (`COOP`/`COEP`) via `scripts/serve_wasm.py`:
```bash
# Development bundle
./gradlew :composeApp:wasmJsBrowserDevelopmentDistribution
python3 scripts/serve_wasm.py

# Production bundle
./gradlew :composeApp:wasmJsBrowserDistribution
python3 scripts/serve_wasm.py --prod
```

## Building and Running the iOS App

To build the iOS XCFramework and prepare all required files for Xcode (requires macOS):

1. Open a terminal at the project root.
2. Make the iOS build script executable (only needed once):
   ```bash
   chmod +x iosApp/kmp-ios-build.sh
   ```
3. Run the script to build the shared KMP XCFramework (`:shared:assembleSharedReleaseXCFramework`):
   ```bash
   ./iosApp/kmp-ios-build.sh
   ```
   This builds `Shared.xcframework` into `shared/build/XCFrameworks/release` and copies it to `iosApp/Frameworks/Shared.xcframework`.

4. Open your Xcode project in `iosApp/`, link `iosApp/Frameworks/Shared.xcframework`, and build/run.

## Usage Examples

### Dependency Injection (Koin)
```kotlin
// In your Repository
class MyRepository(private val client: HttpClient) { ... }

// In Koin Module
val appModule = module {
    single { MyRepository(get()) }
}
```

### Shared Resources
```kotlin
// In Compose UI
Image(painter = painterResource(Res.drawable.my_icon), contentDescription = null)
Text(text = stringResource(Res.string.welcome_message))
```

### Logging (Napier)
```kotlin
Napier.d("Network request started", tag = "NetworkLayer")
Napier.e("Error parsing JSON", throwable = error)
```

## License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.
