# AGP 9 Migration Plan

Status: **not started** — tracked here because the upgrade cannot land as an automated version bump.

## Why Dependabot cannot do this

Dependabot opens a one-line bump of `agp` in `gradle/libs.versions.toml` from `8.10.1` to `9.5.3`.
That PR fails to build:

```
* What went wrong:
An exception occurred applying plugin request [id: 'com.android.application', version: '9.5.3']
> Failed to apply plugin 'com.android.internal.version-check'.
   > Minimum supported Gradle version is 9.6.0. Current version is 8.14.2.
```

AGP 9.5.3 hard-fails below Gradle 9.6.0, so the bump is not reviewable in isolation. The
`ignore` rule in `.github/dependabot.yml` keeps Dependabot from re-raising it (and burning CI on
a permanently red PR) while this plan tracks the real work.

## Dependabot PR digest

As of 2026-12-15 the open Dependabot PRs are all gated by this same chain:

| PR | Bump | Required checks | Why it cannot land yet |
|---|---|---|---|
| #20 | `gradle-wrapper` 8.14.2 → 9.9.4 | ✅ all green | None — this is the **first** link of the chain and is mergeable once reviewed. |
| #19 | `gradle-minor-patch` group (18 updates) | ❌ `build`, `build-and-test-wasm`, `analyze` | **Closed.** Pulls Compose 1.13.0 / navigation 2.10.0 / core-ktx 1.19.0 (AGP >= 9.1), plus the CMP 1.13 Wasm break below. Archived as tag `archive/dependabot-gradle-minor-patch-gated`. |
| #24 | AGP 8.10.1-compatible subset of #19 | ⏳ running | `kotlinx-coroutines 1.11.0`, `kotlinx-serialization-json 1.11.0`, `compose-rules-detekt 0.7.0` — the bumps that stay inside both ceilings. |
| #25 | 22 Dependabot `ignore` rules | ⏳ running | Stops Dependabot from re-raising the gated updates. |

The upstream Compose and AndroidX artifacts (Compose 1.13, Material3 1.5, navigation 2.10,
core-ktx 1.19, lifecycle 2.11) all now declare `androidGradlePluginVersion >= 9.1`, so
**AGP 9 is a prerequisite for the routine Compose/AndroidX bumps, not just for the AGP bump
itself.**

## Second, independent ceiling: the Kotlin compiler ABI limit

The AGP chain above is not the only thing that can break a dependency bump. The Kotlin
**2.3.21** compiler can consume libraries published with ABI version **2.3.0 or lower**. A
library built with a newer Kotlin compiler ships metadata/klib marked ABI `2.4.x`, which the
current compiler refuses to read. This fails differently per target:

| Target | Symptom |
|---|---|
| iOS / Native | `w: KLIB resolver: Skipping '.../kotlinx-serialization-json-iosarm64/1.13.0/...'` followed by `The current Kotlin compiler can consume libraries having ABI version <= '2.3.0'.` and `> Task :shared:compileKotlinIosArm64 FAILED` |
| JVM / Android | `e: ... Module was compiled with an incompatible version of Kotlin. The binary version of its metadata is 2.4.0, expected version is 2.1.0.` |
| Wasm | `Cannot access class 'kotlin.Unit'` / `Missing stdlib class` |

Artifacts currently blocked by this ceiling:

| Artifact | Last compatible | First incompatible | Reason |
|---|---|---|---|
| `org.jetbrains.kotlinx:kotlinx-serialization-json` | `1.11.0` (ABI 2.3.x) | `1.12.0`+ (ABI 2.4.0) | klib metadata version |
| `org.jetbrains.kotlinx:kotlinx-coroutines-core` | `1.11.0` (stdlib 2.2.20) | — | still inside the ceiling |
| `io.insert-koin:koin-core` | `4.2.2` (stdlib 2.3.20) | — | still inside the ceiling |
| `io.nlopez.compose.rules:detekt` | `0.4.28` (stdlib 2.2.0) | `0.7.0` (stdlib 2.4.0) | plugin-only, but pulls stdlib 2.4.0 |

Note that `1.13.0` of `kotlinx-serialization-json` is **not** usable on this toolchain even
though nothing about it is AGP-related. The `ignore` rules in `.github/dependabot.yml` cover
this family separately from the AGP family.

## The dependency chain

AGP 9 is a coordinated toolchain migration, not a version string:

```
AGP 9.5.3
  → Gradle >= 9.6.0          (gradle/wrapper/gradle-wrapper.properties)
  → Kotlin 2.5.x             (hard floor for AGP 9 / Gradle 9.6)
  → Compose Multiplatform 1.13.x
  → compileSdk / targetSdk >= 37   (CMP 1.13 pulls Jetpack Compose 1.13)
  → :shared uses the Android-KMP library plugin instead of androidTarget + AGP application
```

Each link is required by the one before it; none can be skipped independently.

## Current baseline on `master`

| Item | Current value | Target |
|---|---|---|
| `agp` | `8.10.1` | `9.5.3` |
| Gradle wrapper | `8.14.2` | `9.6.0` |
| `kotlin` | `2.3.21` | `2.5.0` |
| `composeMultiplatform` | `1.8.0` | `1.13.0` |
| `compileSdk` / `targetSdk` | `35` | `37` |

## Dependabot `ignore` rules

`.github/dependabot.yml` carries 22 `ignore` rules that keep Dependabot from re-raising
updates that cannot build on the current toolchain. They are split across the two ceilings
described above:

**AGP / compileSdk ceiling** — artifacts whose AAR metadata declares
`minAndroidGradlePluginVersion >= 9.1.0` and/or `minCompileSdk >= 37`:

| Dependency | Ignored from |
|---|---|
| `com.android.application`, `com.android.library` | `9.x` |
| `org.jetbrains.compose` | `>=1.12.0` |
| `androidx.compose:compose-bom` | `>=2026.08.00` |
| `androidx.navigation:navigation-compose`, `org.jetbrains.androidx.navigation:navigation-compose` | `>=2.10.0` |
| `androidx.lifecycle:lifecycle-runtime-compose`, `androidx.lifecycle:lifecycle-viewmodel-compose`, `org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose`, `org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose` | `>=2.11.0` |
| `androidx.core:core`, `androidx.core:core-ktx` | `>=1.19.0` |
| `androidx.activity:activity`, `androidx.activity:activity-compose`, `androidx.activity:activity-ktx` | `>=1.13.0` |
| `androidx.datastore:datastore-preferences-core` | `>=1.3.0` |

**Kotlin compiler ABI ceiling** — artifacts published with ABI 2.4.x:

| Dependency | Ignored from |
|---|---|
| `org.jetbrains.kotlin.android`, `org.jetbrains.kotlin.multiplatform`, `org.jetbrains.kotlin.plugin.compose`, `org.jetbrains.kotlin.plugin.serialization` | `>=2.5.0` |
| `io.nlopez.compose.rules:detekt` | `>=0.7.0` |
| `org.jetbrains.kotlinx:kotlinx-serialization-json` | `>=1.12.0` |

Each floor is the **last compatible** version rather than an arbitrary cutoff, so Dependabot
keeps proposing safe bumps and only skips what cannot compile. The rules are removed as part
of the AGP 9 / Kotlin 2.5 migration.

## Known knock-on effects

1. **`compileSdk` 37** — the SDK 37 platform must be installed in CI and on developer machines.
   Until then the build cannot resolve the platform.
2. **`ktor-client-okhttp` stays on CIO** — `shared/build.gradle.kts` documents that
   `ktor-client-okhttp:3.6.2` pulls `okhttp-android:5.5.1`, which requires `compileSdk 37+`,
   unsupported by AGP 8.10.1. This constraint lifts as part of this migration.
3. **`iosX64` target** — Compose Multiplatform 1.13 no longer publishes `iosX64` artifacts, so
   the `iosX64()` entry in `shared/build.gradle.kts` must be dropped. This is a **CMP 1.13**
   requirement, not an AGP 9 one. `iosArm64` (devices) and `iosSimulatorArm64` (Apple Silicon
   simulator) still cover the supported Apple platforms.
4. **Wasm test target needs an executable** — CMP 1.13 fails
   `:shared:checkComposeUiTestConfigurationForWasmJs`:
   `Compose UI tests for the 'wasmJs' target are not bundled with webpack: no executable binary is
   declared ... Add binaries.executable() to the 'wasmJs' target (CMP-4906)`. The `wasmJs { }`
   block in `shared/build.gradle.kts` must declare an executable binary.

## Scope

Build configuration and toolchain only. No `commonMain` domain or presentation code changes —
the KMP business logic is unaffected by the migration.

## Exit criteria

- `./gradlew :shared:assemble :shared:jvmTest` green.
- `./gradlew :androidApp:assembleDebug` green.
- `./gradlew :composeApp:wasmJsBrowserDistribution` green.
- `:shared:compileKotlinIosSimulatorArm64` green on macOS CI.
- The `ignore` rule in `.github/dependabot.yml` is removed once AGP 9 is on `master`.
