# Repository Instructions for Medicina Vial

This repository is a production-ready Kotlin Multiplatform (KMP) scaffold with Clean Architecture + MVVM.

## Architecture & Code Standards
- **Multiplatform Structure:**
  - `shared/`: Cross-platform core & shared Compose Multiplatform UI (`App.kt`, `MainViewController.kt`) with Clean Architecture layers:
    - `domain/`: Pure Kotlin business logic (entities, use cases, repository interfaces). No UI, DI, or platform framework dependencies.
    - `data/`: Network clients (Ktor 3.6.2 — CIO on Android/JVM, Darwin on iOS, JS on Wasm), persistence (`datastore-preferences-core`), DTOs, and repository implementations.
    - `presentation/`: MVVM state holders (`ViewModel` via JetBrains Lifecycle, `StateFlow<UiState>`), type-safe `@Serializable` navigation (`presentation/navigation/`), theme (`presentation/ui/theme/`), and screens (`presentation/ui/`).
    - `di/`: Dependency injection modules using Koin 4.0.0 (`KoinModule.kt`, `AppModule.kt`, `NetworkModule.kt`, `platformModule`), with `viewModelOf(...)` and `koinViewModel()`.
  - `composeApp/`: Wasm (Web) Compose Multiplatform executable launcher (`wasmJsMain/kotlin/main.kt`).
  - `androidApp/`: Android application launcher (`AndroidApp.kt`, `MainActivity.kt`), R8/ProGuard config, and lint enforcement.
  - `iosApp/`: SwiftUI host wrapping `Shared.xcframework`.
  - `desktopApp/`: Optional Desktop JVM runner.
  - `serverApp/`: Optional backend service.
- **Tech Stack & Toolchain:**
  - Kotlin 2.3.21, Java JDK 21 (Toolchain enforced), Gradle wrapper.
  - KSP plugin staged in root `build.gradle.kts` (`apply false`); when adding KSP processors, wire them per supported target (`kspAndroid`, `kspJvm`, `kspIos*`).
  - Logging via Napier (`initLogger(isDebug = BuildConfig.DEBUG)` on Android; zero-arg `initLogger()` for Swift/Wasm).
  - Resources via Compose Multiplatform Resources (`Res`).

## Agent Guardrails & Security Policies
- **Protected Secrets & Sensitive Files:**
  - Never commit signing keys, keystores (`*.jks`, `*.keystore`), `signing.properties`, `local.properties`, or `*.scp` scripts.
  - All credentials must be passed via environment variables or secret managers, never hardcoded.
- **Platform Portability:**
  - Never introduce Android-only (`android.*`) or JVM-only APIs into `shared/src/commonMain/`. Use `expect`/`actual` declarations when platform-specific APIs are required.
- **Pre-PR Local Verification:**
  - Run `./gradlew :shared:assemble :shared:jvmTest` to validate shared logic before proposing changes.
  - For UI or target changes, validate the affected target (e.g., `./gradlew :androidApp:assembleDebug` or `./gradlew :composeApp:wasmJsBrowserDistribution`).

## SDLC & Pull Request Workflow (GH-600 Domain 1)
- **Branching Policy:** Always work on a feature/fix branch (`feat/*`, `fix/*`). Direct pushes to `master` are strictly prohibited.
- **Durable Plans:** For architectural changes or multi-step tasks, create a plan artifact under `docs/plans/<feature>-plan.md` before implementation.
- **PR Submission:** Always open a Pull Request using `.github/pull_request_template.md`. Explicitly document multiplatform risks, breaking changes, and test evidence. Merges to `master` require CI check passage and human review.
