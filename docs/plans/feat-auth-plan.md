# Agent Plan: Supabase Authentication for KMP

## Goal

Add Email, Google, and GitHub authentication to `medicina.lat` without exposing private credentials or weakening the existing Clean Architecture/MVVM structure.

## Scope

- `shared/commonMain`: auth domain models, repository contract, UI state/ViewModel, login UI.
- `shared/wasmJsMain`: browser OAuth callback and local storage/session handling.
- `shared/androidMain`, `shared/jvmMain`, `shared/iosMain`: platform-safe defaults or stubs until native auth flows are implemented.
- Supabase public project URL and publishable/anon key only.
- No database credential, JWT secret, service-role key, or PostgreSQL password in source or Git.

## Implementation

1. Add `AuthUser`, `AuthSession`, `AuthProvider`, and `AuthRepository` abstractions to `domain`.
2. Add a Ktor-based `SupabaseAuthRepository` to `data`, using public build-time configuration.
3. Add a ViewModel exposing authenticated, loading, signed-out, and error states.
4. Add a login screen for Email/password, Google, and GitHub.
5. Handle Wasm OAuth callbacks and persist access/refresh state safely.
6. Register auth dependencies in Koin.
7. Add unit tests for auth state transitions and repository request construction.

## Configuration

Use Gradle project properties/environment variables:

- `SUPABASE_URL`
- `SUPABASE_PUBLISHABLE_KEY`

Neither Supabase secret/service-role keys nor PostgreSQL credentials belong in the app bundle.

## Validation

- `:shared:compileKotlinWasmJs`
- `:composeApp:wasmJsBrowserDevelopmentDistribution`
- `:shared:jvmTest`
- Manual Email, Google, GitHub, callback, refresh, and sign-out tests on local/Vercel origins.
