# Plan: Supabase Debt Invoice Persistence

## Goal
Persist generated debt invoices for authenticated users in Supabase with per-user RLS.

## Scope
- Add a versioned Postgres migration for the `public.invoices` table.
- Add invoice domain/repository contracts and Supabase DTO implementation.
- Add an invoice presentation state holder and Koin bindings.
- Save a generated invoice once, only for authenticated sessions.
- Preserve guest checkout behavior and prevent duplicate inserts.

## Database
- Invoice fields: country, base per-capita amount, JSONB line items, total, 40-year monthly installment, timestamps.
- `user_id` defaults to `auth.uid()`.
- Enable RLS for authenticated insert/select operations owned by `auth.uid()`.
- Keep SQL migrations outside browser/KMP application code.

## Validation
- `./gradlew :shared:jvmTest`
- `./gradlew :shared:compileKotlinWasmJs`
- `./gradlew :composeApp:wasmJsBrowserDevelopmentDistribution`
