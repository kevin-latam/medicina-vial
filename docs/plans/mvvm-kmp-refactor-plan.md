# MVVM KMP App Refactor Plan (`medicina-vial`)

**Branch:** `feat/mvvm-kmp-refactor`
**Reference:** `kevin-latam/Medicina Vial@014c0cfa3142302097a2c5bb98199be340a390d9`
**Goal:** Align `medicina-vial` with the modern MVVM, Clean Architecture, and Gradle best practices established in the `Medicina Vial` refactor—removing dead scaffold screens and unused dependencies, migrating ViewModels to JetBrains Lifecycle `ViewModel` + `koinViewModel()`, upgrading navigation to type-safe `@Serializable` routes, hardening Android release/lint configuration, and wiring Ktor logging & thread-safe in-memory repositories—while preserving Supabase Auth/Invoices, browser history integration, and all KMP targets (Android, JVM, iOS, Wasm).

## Scope & Phases

### Phase 1: Version Catalog, Gradle & Android Hardening
- Clean `gradle/libs.versions.toml`:
  - Remove unused Android-only Hilt entries (`hilt`, `androidxHilt`, `hilt-android`, `hilt-compiler`, `androidx-hilt-*`, `plugins.hilt`).
  - Remove dead aliases (`navigationCompose`, `ktorClientJava`, `androidx-runtime-livedata`, `lifecycleViewModel`, `coilCompose`, `coilGif`).
  - Upgrade Coil 2 → Coil 3 KMP (`io.coil-kt.coil3:coil-compose`, `io.coil-kt.coil3:coil-network-ktor3`) or prune if unused.
  - Replace Google `androidx.lifecycle:lifecycle-viewmodel` with JetBrains multiplatform Lifecycle (`org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose`, `org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose`, version `2.9.0`).
  - Align Kotlin 2.3.21 sibling versions: `kotlinxCoroutines` (`1.10.2`), `kotlinxSerializationJson` (`1.8.1`), `kotlinxDatetime` (`0.6.2`).
  - Replace `androidx-datastore-preferences` with KMP `androidx-datastore-preferences-core`.
- Register `alias(libs.plugins.ksp) apply false` in root `build.gradle.kts`.
- Remove deprecated JetBrains Compose dev Maven repository (`maven.pkg.jetbrains.space/public/p/compose/dev`) from `settings.gradle.kts`.
- Enable `org.gradle.configuration-cache=true` in `gradle.properties`.
- Update `shared/build.gradle.kts`:
  - Add `ktor-client-logging`, `koin-compose`, `koin-compose-viewmodel`, `jetbrains-lifecycle-viewmodel-compose`, and `jetbrains-lifecycle-runtime-compose` to `commonMain`.
  - Remove unused `compose.materialIconsExtended` from `commonMain` to reduce APK/Wasm bundle size.
  - Switch `androidMain`, `iosMain`, and `jvmMain` to `androidx-datastore-preferences-core` and remove duplicated `androidx-lifecycle-viewmodel`.
  - Keep `ktor-client-cio` on `androidMain` (documenting AGP 8.10.1 / compileSdk incompatibility with `ktor-client-okhttp:3.6.2`).
- Update `composeApp/build.gradle.kts` to capture `val projectDirPath = project.projectDir.path` and use `static(projectDirPath)` for Gradle configuration-cache compatibility.
- Harden `androidApp/build.gradle.kts`:
  - Enable `buildConfig = true` for debug-gated logging.
  - Enable `isMinifyEnabled = true` and `isShrinkResources = true` for `release` with `androidApp/proguard-rules.pro` (Kotlinx Serialization rules for `lat.medicina.shared.**`, Ktor, and Koin).
  - Enforce `lint { abortOnError = true }`.

### Phase 2: Dead Scaffold Cleanup
- Delete the 3 unused scaffold screens:
  - `shared/src/commonMain/kotlin/lat/medicina/shared/screens/ScreenA.kt`
  - `shared/src/commonMain/kotlin/lat/medicina/shared/screens/ScreenB.kt`
  - `shared/src/commonMain/kotlin/lat/medicina/shared/screens/ScreenC.kt`
- Delete stray empty `shared/src/main/kotlin/lat/medicina/shared/App.kt`.
- Delete unused scaffold `Greeting.kt` and `GreetingTest.kt`.
- Remove unused `sealed class Screen` and `Icons.Default.*` imports from `shared/src/commonMain/kotlin/lat/medicina/shared/presentation/navigation/Screen.kt`.
- Clean unused `shared_greeting` from `shared/src/commonMain/composeResources/values/strings.xml`.
- Prune stale entries from `config/detekt/detekt-baseline.xml`.

### Phase 3: MVVM Lifecycle ViewModels & Type-Safe Navigation
- Migrate `DebtQuizViewModel`, `AuthViewModel`, and `InvoiceReceiptViewModel` to extend `androidx.lifecycle.ViewModel` using `viewModelScope` (removing manual `SupervisorJob` + `clear()`).
- Update `shared/src/commonMain/kotlin/lat/medicina/shared/di/AppModule.kt` to register ViewModels with `viewModel { ... }` / `viewModelOf(...)`.
- Upgrade `AppDestination` in `presentation/navigation/Screen.kt` to `@Serializable sealed interface AppDestination` (`Home`, `Quiz`, `Invoice(val invoiceId: String)` with `browserPath()` helper for browser history integration).
- Update `shared/src/commonMain/kotlin/lat/medicina/shared/App.kt`:
  - Wrap content in `KoinContext`.
  - Resolve ViewModels via `koinViewModel()` (removing `KoinPlatform.getKoin().get()` and manual `DisposableEffect` cleanup).
  - Switch `collectAsState()` to `collectAsStateWithLifecycle()`.
  - Migrate `NavHost` / `composable<AppDestination.*>` / `popUpTo<...>` / `hasRoute(...)` to type-safe routes.
- Update `DebtQuizViewModelTest.kt` and `KoinModuleTest.kt` for Lifecycle `ViewModel` (`Dispatchers.setMain` / `resetMain`, verifying Koin ViewModel resolution).

### Phase 4: Logging, Networking, Concurrency & Docs
- Gate `DebugAntilog()` behind `initLogger(isDebug: Boolean)` in `KoinModule.kt` (keeping zero-arg `initLogger()` overload for Wasm/iOS) and pass `BuildConfig.DEBUG` from `AndroidApp.kt` (also guarding `androidLogger()`).
- Update `NetworkModule.kt`: remove `prettyPrint = true` on network `Json`, extract `HTTP_TIMEOUT_MILLIS`, and wire Ktor `Logging` to Napier with `Authorization` and `apikey` header sanitization.
- Guard `InMemoryEvaluationRecordRepository` and `InMemorySessionStateRepository` with `kotlinx.coroutines.sync.Mutex`.
- Align `.github/copilot-instructions.md` to reflect the updated module structure, Kotlin 2.3.21 / Ktor 3.6.2, JetBrains Lifecycle MVVM, and `AppModule.kt`.

## Verification Checklist
- [x] `./gradlew :shared:assemble :shared:jvmTest :shared:testDebugUnitTest :shared:detekt`
- [x] `./gradlew :androidApp:assembleDebug :androidApp:assembleRelease :androidApp:lintDebug`
- [x] `./gradlew :composeApp:wasmJsBrowserDistribution`
- [ ] `./gradlew :shared:wasmJsBrowserTest` (runs in CI with headless Chrome)


