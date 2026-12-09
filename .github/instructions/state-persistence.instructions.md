---
applyTo: "{shared/src/commonMain/kotlin/lat/medicina/shared/domain/**,shared/src/commonMain/kotlin/lat/medicina/shared/data/**,.github/workflows/**,docs/**}"
---
# Session State & Memory Persistence Guidelines (GH-600 Domain 3)

- **Never store secrets in memory or state:** no tokens, keys, passwords, or PII in session state,
  checkpoints, prompts, instructions, workflow artifacts, or comments. Memory is not secret storage.
- **Separate memory kinds:** short-term context (current prompt), Copilot Memory (reusable facts and
  preferences), session state (resumable execution), and external durable state (PRs, issues,
  artifacts, logs, databases) are distinct. Do not use one to do another's job.
- **Repository facts are branch-scoped:** always verify remembered conventions against the current
  branch/ref; stale memory can silently encode the wrong convention.
- **Resume needs a stable `sessionId`:** persistence is keyed by session id. Do not generate a new id
  for a resumed run, or the previous state becomes unreachable.
- **Verify before you trust:** on resume, compare the captured branch, commit SHA, and memory revision
  against the current world (see `DetectContextDriftUseCase`) and re-read files when drift is reported.
- **Prefer durable, auditable handoffs:** when humans or other agents need continuity, put the handoff
  in a PR description, issue comment, workflow artifact, or job summary — not in hidden session context.
- **Domain purity:** keep everything under `domain/` pure Kotlin (no Android, Ktor, Compose, or
  JVM-only APIs). Put platform-backed persistence behind a `domain/repository` interface.
- **Compose & Android UI state tiers:** keep app state layered to match the same durability rules:
  - Ephemeral UI state: `remember` / `rememberSaveable` inside Composables.
  - Screen/feature state: `ViewModel` (`StateFlow<UiState>` + `Channel`-backed one-off events).
  - Durable device state: `datastore-preferences-core` (Android/iOS/JVM) behind a `domain/repository`
    port; for `wasmJsMain`, adapt browser `localStorage`/`sessionStorage` behind the same port when
    moving beyond in-memory repositories.
- **Testing:** any new state/usecase logic must ship with unit tests under
  `shared/src/commonTest/` and stay deterministic (no wall-clock or random dependence).
