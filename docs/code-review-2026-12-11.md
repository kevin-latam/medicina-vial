# Deep Code Review: `kevin-latam/medicina-vial`

- **Reviewer:** `@defconradio`
- **Commit Reviewed:** `963bf5f` (`master` — *Merge pull request #12 from kevin-latam/feat/ui-changes*, 2026-12-10)
- **Scope:** Supabase Edge Function (`certificate-payment-intent`), SQL migrations & RLS policies, Kotlin Multiplatform `shared` data/domain/DI/platform auth layers, Android/iOS targets, tooling scripts, CI workflows, and repository hygiene.
- **Note:** Static inspection only (Gradle/iOS builds and Supabase runtime were not executed).

---

## Executive Summary

The repository shows solid foundational intent in several areas—PostgreSQL `FOR UPDATE SKIP LOCKED` serial allocation, a partial unique index limiting one `RESERVED` lock per user (`certificates_one_lock_per_user_uidx`), an append-only `certificate_audit_log` trigger, `security definer` functions with pinned `set search_path = public`, HTML escaping in transactional emails, and clean separation of `triage_submissions` from certificate inventory.

However, the repository is **not ready for production launch** in its current state due to **critical payment/authorization bypasses**, **RLS column-masking gaps**, **PII leakage on recycled rows and public verification**, **unencrypted/incomplete platform authentication (iOS is completely stubbed)**, and **significant repo bloat/scope mixing** (62 MB of committed iOS binary frameworks, dropped legacy invoice/debt-quiz code, and unrelated GH-600 agent study code wired into the production Koin module).

### Severity Breakdown

| Severity | Count | Key Themes |
| :--- | :---: | :--- |
| **Critical** | 3 | Simulated payment issuing real inventory, `authenticated` RPC setting `paid = true` unconditionally, root `SUPABASE_SERVICE_ROLE_KEY` fallback for HMAC signing |
| **High** | 6 | RLS bypass of `user_certificates_view`, plaintext `pickup_code` stored at rest, PII residue on lock release/reap, client-only triage enforcement, unmasked PII on expired/public `verify_certificate_pass`, unencrypted/stubbed mobile & implicit-flow Wasm auth |
| **Medium** | 7 | `confirm_certificate` ignoring `lock_expires_at`, idempotent Edge Function branch returning wrong grade & null pickup code, email-spam/status-reset via `onConflict` upsert, missing HTTP status checks in Ktor repo, raw error body leaks, missing `pass_token` index, global idempotency PK & unhandled integer cast |
| **Low / Hygiene** | 6 | 62 MB `Shared.xcframework` committed, dead DebtQuiz/Invoice + GH-600 code in production DI graph, `259` baselined Detekt findings, committed `__pycache__` & root screenshots, `verify_jwt: false` + unpinned GitHub Action tags, 20-day vs 30-day pickup window mismatch |

---

## Critical Findings

### C1. Payment Confirmation Edge Function Issues Real Certificates Without Payment Verification
- **Location:** `supabase/functions/certificate-payment-intent/index.ts:16, 152–170`
- **Issue:** The handler waits `SIMULATED_DELAY_MS = 5000` (`setTimeout`) and immediately invokes `admin.rpc("confirm_certificate", ...)`, promoting a real inventory serial from `RESERVED` to `ACTIVE_TEMP`, minting a signed `pass_token`, and emailing a pickup code—with zero payment processor verification.
- **Impact:** Any authenticated user can claim unlimited live temporary certificates for free.
- **Recommendation:**
  1. Split intent creation from confirmation. Create a real payment intent/preference via your processor (Stripe, MercadoPago, etc.) and return the checkout/client token.
  2. Move `confirm_certificate` invocation exclusively to a server-to-server webhook endpoint that verifies the provider's cryptographic signature and matches `amount`, `currency`, `payment_intent_id`, and `status === "succeeded"` against the database record.
  3. Never rely on a client-triggered sleep endpoint in production (guard any dev stub strictly behind an explicit non-production flag that fails closed when unset).

### C2. Direct `authenticated` RPC + Edge Function Unconditionally Mark Home-Exam Deliveries `paid = true`
- **Location:**
  - `supabase/migrations/20261209080000_service_pricing_bolivares.sql:32–127`
  - `supabase/functions/certificate-payment-intent/index.ts:211–277`
- **Issue:**
  - `public.request_home_exam_delivery(...)` is granted `EXECUTE` to `authenticated` (`L127`). Any logged-in certificate owner can call `/rest/v1/rpc/request_home_exam_delivery` directly, supply any fabricated `p_payment_reference`, and write `paid = true` completely bypassing the Edge Function and any payment gateway.
  - Inside the Edge Function, `handleHomeExamDelivery()` also skips payment verification, fabricates `dom_<uuid>`, and writes `paid: true`, `fee_usd: 15`, `status: "SCHEDULED_PENDING"`.
- **Impact:** Free home-exam scheduling and full bypass of future Edge Function payment controls.
- **Recommendation:**
  1. `REVOKE EXECUTE ON FUNCTION public.request_home_exam_delivery(...) FROM authenticated;` and restrict it to `service_role`.
  2. Insert new requests as `paid = false, status = 'PENDING_PAYMENT'` and transition to `paid = true, status = 'SCHEDULED_PENDING'` only from a verified payment webhook.
  3. Source both `fee_usd` and `fee_ves` from `service_pricing` rather than hardcoding `15` in both SQL (`L93`) and TypeScript (`L251`).

### C3. HMAC Signing Secrets Silently Fall Back to `SUPABASE_SERVICE_ROLE_KEY`
- **Location:** `supabase/functions/certificate-payment-intent/index.ts:72–73`
- **Code:**
  ```ts
  const pickupSecret = Deno.env.get("PICKUP_HMAC_SECRET") ?? serviceRoleKey ?? "";
  const passSecret = Deno.env.get("PASS_SIGNING_SECRET") ?? serviceRoleKey ?? "";
  ```
- **Issue:** If `PICKUP_HMAC_SECRET` or `PASS_SIGNING_SECRET` is omitted during deployment, the function silently reuses the root database service-role credential as an HMAC key for two separate purposes (`pickup_hash` and `pass_token`).
- **Impact:** Violates cryptographic key separation; rotating `SUPABASE_SERVICE_ROLE_KEY` during an incident immediately invalidates all active pickup hashes and QR verification tokens.
- **Recommendation:** Require `PICKUP_HMAC_SECRET` and `PASS_SIGNING_SECRET` explicitly (with minimum entropy check, e.g. `>= 32` bytes) and return HTTP `500` during startup/request validation if either is missing—never fall back to `SUPABASE_SERVICE_ROLE_KEY`.

---

## High-Severity Findings

### H1. Direct `SELECT` Policy on `public.certificates` Can Bypass `user_certificates_view` Column Masking
- **Location:** `supabase/migrations/20261209000000_create_certificates_and_triage.sql:60–91` and `20261209100000_pickup_code_and_grade_on_view.sql:9–36`
- **Issue:** `user_certificates_view` explicitly omits `serial_num` and `pickup_hash` and masks `pickup_code` after `PHYSICAL_CLAIMED`, **but** it uses `with (security_invoker = true)` paired with a broad row-level `SELECT` policy on `public.certificates` for `authenticated` (`L84–91`). No column-level `REVOKE SELECT` / `GRANT SELECT (col1, col2, ...)` restricts `public.certificates`.
- **Impact:** Depending on Supabase's default `authenticated` table grant on newly created tables in `public`, an authenticated buyer can query `/rest/v1/certificates?select=serial_num,pickup_hash,pickup_code` directly and retrieve fields explicitly hidden by the view.
- **Recommendation:** Explicitly `REVOKE SELECT ON public.certificates FROM authenticated;` and either:
  - Replace the view with a `SECURITY DEFINER` RPC (`get_my_certificates()`) scoped to `auth.uid()` returning only safe columns, **or**
  - Grant column-level `SELECT` strictly on the non-sensitive columns needed by the view (`cert_id`, `status`, `holder_full_name`, `holder_cedula`, `certificate_grade`, timestamps, `office_address`, `pickup_instructions`, `pass_token`).

### H2. Plaintext `pickup_code` Stored Alongside `pickup_hash` and Never Cleared on Claim
- **Location:** `supabase/migrations/20261209100000_pickup_code_and_grade_on_view.sql:5–6, 154` and `20261209000000_create_certificates_and_triage.sql:262–283`
- **Issue:** Migration `100000` persists the raw 6-character `pickup_code` in `public.certificates` so it survives client reloads, undermining the original `pickup_hash` design. Additionally, `claim_physical_certificate()` transitions status to `PHYSICAL_CLAIMED` without setting `pickup_code = null`.
- **Impact:** Any read leak/snapshot of `certificates` exposes every unclaimed physical pickup code directly; the code comment at `index.ts:207` (*"`pickup_code` is shown once on issuance"*) is now inaccurate.
- **Recommendation:** At minimum, null out `pickup_code` in `claim_physical_certificate()`, `release_certificate()`, and `reap_expired_locks()`, and consider encrypting `pickup_code` at rest with a dedicated envelope key (or displaying it only on issuance + transactional email as originally designed).

### H3. PII Residue Left Behind When `RESERVED` Certificates Return to `AVAILABLE`
- **Location:** `supabase/migrations/20261209000000_create_certificates_and_triage.sql:245–254` (`release_certificate`) and `297–305` (`reap_expired_locks`)
- **Issue:** Migrations `050000` and `100000` added `holder_full_name`, `holder_cedula`, `certificate_grade`, and `pickup_code` to `public.certificates`, but neither `release_certificate()` nor `reap_expired_locks()` clears those columns when recycling a row back to `AVAILABLE`.
- **Impact:** A prior applicant's full name and national ID (`cédula`) remain stored on unowned inventory rows and could bleed into admin exports or subsequent partial updates.
- **Recommendation:** Update both functions to also reset:
  ```sql
  holder_full_name = null,
  holder_cedula = null,
  certificate_grade = 3,
  pickup_code = null,
  pickup_hash = null,
  pass_token = null
  ```
  Also define a retention policy for `triage_submissions` rows linked to released/abandoned reservations so sensitive health answers are not retained indefinitely without issuance.

### H4. Medical Triage Rules & Input Validation Are Enforced Client-Side Only
- **Location:**
  - `shared/src/commonMain/kotlin/lat/medicina/shared/domain/usecase/ValidateTriageRulesUseCase.kt:1–20`
  - `supabase/migrations/20261209100000_pickup_code_and_grade_on_view.sql:38–128`
- **Issue:** `reserve_certificate()` accepts arbitrary `p_full_name`, `p_cedula`, `p_date_of_birth`, `p_biological_sex`, and `p_answers` without validating non-empty holder identity, `cédula` format, minimum/maximum age, or disqualifying medical answers on the server.
- **Impact:** Anyone calling the PostgREST RPC directly can completely bypass medical triage eligibility rules and mint a certificate with blank or bogus holder identity.
- **Recommendation:** Mirror core eligibility constraints (required trimmed name length, `cédula` regex, valid DOB/age bounds for the requested `certificate_grade`, disqualifying triage flags, and `answers_json` size cap) inside `reserve_certificate()`.

### H5. Public `verify_certificate_pass` Exposes Unmasked PII (Including on Expired/Invalid States) Without Rate Limiting
- **Location:** `supabase/migrations/20261209050000_holder_name_and_cedula.sql:130–196`
- **Issue:**
  - Granted to `anon`, `verify_certificate_pass(p_pass_token)` returns full `holder_full_name`, full `holder_cedula`, `issued_at_epoch_ms`, `entitlement_expires_at_epoch_ms`, and `office_address` even when `v_valid` is `false` (for example `EXPIRED`, `VOID`, or `RESERVED` if `pass_token` is populated).
  - The RPC checks only `where pass_token = trim(p_pass_token)` (string equality) rather than verifying the HMAC tag or enforcing rate limiting.
- **Impact:** Broad PII exposure of medical-certificate holders via leaked QR URLs or brute-force/log scraping, even long after expiration.
- **Recommendation:**
  - Return masked identity fields where regulations allow (e.g., masked `cédula` / initials), and suppress holder PII entirely when `status` is not in `('ACTIVE_TEMP', 'PHYSICAL_CLAIMED')` or is past a short grace window after expiration.
  - Validate token syntax before querying and route public verification through an edge layer with IP rate limiting.

### H6. Platform Authentication Gaps: Unencrypted Storage, Implicit OAuth Flow, No Server Logout, and Stubbed iOS
- **Locations:**
  - `shared/src/iosMain/kotlin/lat/medicina/shared/domain/service/AuthBrowser.ios.kt:1–18`
  - `shared/src/androidMain/kotlin/lat/medicina/shared/domain/service/AuthBrowser.android.kt:54–55`
  - `androidApp/src/main/AndroidManifest.xml:5–10`
  - `shared/src/wasmJsMain/kotlin/lat/medicina/shared/domain/service/AuthBrowser.wasmJs.kt:16–83, 97–111`
  - `shared/src/commonMain/kotlin/lat/medicina/shared/data/repository/SupabaseAuthRepository.kt:93–96`
- **Issues:**
  1. **iOS is non-functional:** Every `actual` function in `AuthBrowser.ios.kt` is a no-op returning `Unit`, `null`, or empty `AccountStoreState()`. OAuth login, token persistence, account switching, and `#verify?t=` deep-link parsing do not work on iOS.
  2. **Android token storage:** Raw access tokens and the serialized multi-account store are kept in unencrypted `SharedPreferences` (`medicina_auth_prefs`). `AndroidManifest.xml` does not specify `android:allowBackup="false"` (or `fullBackupContent` / `dataExtractionRules` excluding `medicina_auth_prefs`), risking unintended backup extraction.
  3. **WasmJS OAuth & session hygiene:**
     - Uses legacy **implicit grant** (`#access_token=` returned in URL fragment) without **PKCE** (`code_challenge`) or `state` CSRF validation.
     - Parses `access_token` (`L27`) and `t` (`L109`) without URL-decoding (`decodeURIComponent`), which can corrupt percent-encoded query parameters.
     - Persists raw `access_token` values for *all* saved accounts in `localStorage` (accessible to any XSS script), with no refresh-token rotation implemented.
     - `signOutActiveAccount()` (`L71–83`) only removes the account from `localStorage` without calling Supabase's `/auth/v1/logout` endpoint to revoke the server session, and immediately promotes another cached account to active.
- **Recommendation:**
  - Migrate OAuth on Wasm, Android, and iOS to **Authorization Code + PKCE** (`flow_type=pkce`) with `state` verification.
  - Implement iOS auth via `ASWebAuthenticationSession` and Keychain storage (or clearly mark iOS as unsupported until implemented).
  - Encrypt Android tokens at rest using Android Keystore (e.g., Tink + DataStore) and explicitly exclude auth prefs from Android Auto Backup (`android:allowBackup="false"` or XML backup rules).
  - URL-decode callback/verify parameters, call `/auth/v1/logout` on sign-out, and consider requiring explicit user confirmation before switching to another stored account.

---

## Medium-Severity Findings

### M1. `confirm_certificate()` Does Not Check `lock_expires_at > now()`
- **Location:** `supabase/migrations/20261209100000_pickup_code_and_grade_on_view.sql:150–160`
- **Issue:** Confirmation filters on `where cert_id = p_cert_id and payment_intent_id = p_payment_intent_id and status = 'RESERVED'` without checking `lock_expires_at > now()`. Because `pg_cron` reaps locks every 5 minutes (and may not be enabled in all environments), an expired 15-minute reservation can still be confirmed in the window before reaping.
- **Fix:** Add `and lock_expires_at > now()` (and handle late legitimate webhooks separately via a refund or re-allocation path).

### M2. Idempotent Response Path Drops `pickup_code` and Corrupts `certificate_grade`
- **Location:** `supabase/functions/certificate-payment-intent/index.ts:129–146, 503`
- **Issue:** The ownership pre-check `SELECT` at `L132` omits both `pickup_code` and `certificate_grade`. When a retried request hits the idempotent early return (`certRow.status === "ACTIVE_TEMP" || "PHYSICAL_CLAIMED"` at `L144–146`), `toScopedDto(certRow, null)` returns `pickup_code: null` and silently defaults `certificate_grade` to `3` even for Grades 1, 2, 4, or 5.
- **Fix:** Include `pickup_code, certificate_grade` in the initial `SELECT` statement at `L132`.

### M3. `handleHomeExamDelivery` Allows Overwriting Fulfilled Deliveries & Unbounded Email Dispatch
- **Location:** `supabase/functions/certificate-payment-intent/index.ts:240–277` (and matching `on conflict (cert_id) do update` in `20261209080000:99–107`)
- **Issue:** Repeating `POST` with `action: "home_exam_delivery"` unconditionally upserts by `cert_id`, resetting `status` back to `"SCHEDULED_PENDING"` (even if the visit is already dispatched/completed) and issuing a brand-new Resend email every single time.
- **Impact:** Workflow state corruption for operations staff and Resend email quota exhaustion / inbox bombing.
- **Fix:** Reject updates once a delivery is past `SCHEDULED_PENDING`, require an `Idempotency-Key`, only send confirmation emails on the initial paid transition (`false -> true`), and enforce per-user rate limits.

### M4. Missing `response.status.isSuccess()` Checks & Raw Server Error Exposure in `SupabaseCertificateRepository`
- **Location:** `shared/src/commonMain/kotlin/lat/medicina/shared/data/repository/SupabaseCertificateRepository.kt:46–58, 73, 90, 108, 121, 126–155, 178`
- **Issue:**
  - `findAllForCurrentUser()` (`L46–58`), `getServicePricing()` (`L126–139`), and `findHomeExamDelivery()` (`L141–155`) call `.body<...>()` without verifying `response.status.isSuccess()`. Non-2xx responses (expired JWT `401`, PostgREST `403`/`500`) bubble up as confusing JSON deserialization exceptions.
  - Conversely, `reserve`, `awaitPaymentConfirmation`, `release`, `verifyPassToken`, and `requestHomeExamDelivery` embed full `response.bodyAsText()` directly inside the thrown `IllegalStateException` message, exposing raw SQL/PostgREST details if rendered in UI state.
  - `findActiveForCurrentUser()` (`L42–44`) simply picks `firstOrNull()` ordered by `issued_at_epoch_ms.desc` without filtering out `PHYSICAL_CLAIMED` or expired entitlements.
- **Fix:** Extract a shared response-checking helper mapping HTTP status codes / structured Postgres error codes (`23505`, `PGRST301`, etc.) to concise user-facing Spanish messages while logging raw bodies only in debug telemetry. Filter `findActiveForCurrentUser()` explicitly for `ACTIVE_TEMP` and non-expired timestamps.

### M5. Missing `UNIQUE` Index on `public.certificates(pass_token)`
- **Location:** `supabase/migrations/20261209000000_create_certificates_and_triage.sql:20`
- **Issue:** `pass_token text` has neither a `UNIQUE` constraint nor a B-tree index, unlike `serial_num`, `pickup_hash`, and `payment_intent_id`. Every anonymous call to `verify_certificate_pass(text)` triggers a sequential scan.
- **Fix:** Add `create unique index if not exists certificates_pass_token_uidx on public.certificates (pass_token) where pass_token is not null;`.

### M6. Global `idempotency_key` Primary Key, Unused Parameter in `release_certificate`, and Unchecked Integer Cast
- **Locations:**
  - `supabase/migrations/20261209000000_create_certificates_and_triage.sql:45–51, 228–259`
  - `supabase/migrations/20261209100000_pickup_code_and_grade_on_view.sql:64–77, 118–124`
- **Issues:**
  - `certificate_idempotency_keys` uses `idempotency_key` alone as the primary key while querying by `(idempotency_key, operation, buyer_user_id)`. A collision across users silently hits `on conflict (idempotency_key) do nothing`, disabling idempotency for the second user. Rows also accumulate with no TTL prune job.
  - `reserve_certificate()` executes `(p_answers->>'certificate_grade')::integer` (`L76`) without verifying the value matches `^[0-9]+$`, raising an unhandled `22P02` error on malformed input.
  - Calling `reserve_certificate()` twice with *different* idempotency keys while holding a `RESERVED` lock hits raw unique violation `23505` on `certificates_one_lock_per_user_uidx` instead of returning the user's active unexpired reservation cleanly.
  - `release_certificate()` accepts `p_idempotency_key` (`L230`) but ignores it completely.
- **Fix:** Key `certificate_idempotency_keys` by `(buyer_user_id, operation, idempotency_key)`, guard the grade cast with regex `~ '^[1-5]$'`, optionally return the existing unexpired `RESERVED` row (or raise a typed domain error), and prune old idempotency rows via `pg_cron`.

### M7. Non-Cryptographic `PassTokenVerifier` Shipped in `commonMain` With Divergent Format
- **Location:** `shared/src/commonMain/kotlin/lat/medicina/shared/domain/service/PassTokenVerifier.kt:14–49`
- **Issue:** Currently only invoked by `MockCertificateRepository` and `CertificateDomainTest`, `PassTokenVerifier` computes a non-cryptographic 64-bit FNV-1a hash with a hardcoded default salt (`"medicina-vial-scaffold-pass"`), compares tags with non-constant-time `==`, and emits 16 hex chars—whereas the Edge Function (`index.ts:159`) emits 32 hex chars of truncated HMAC-SHA256.
- **Fix:** Move `PassTokenVerifier` and `MockCertificateRepository` out of production `commonMain` (into `commonTest` or a dedicated debug/fake source set) so it cannot be wired into production verification by mistake.

---

## Low-Severity, Architecture & Repository Hygiene Findings

1. **62 MB of compiled iOS binaries committed to Git:** `iosApp/Frameworks/Shared.xcframework/ios-arm64/Shared.framework/Shared` (31 MB) and `ios-arm64-simulator/Shared.framework/Shared` (31 MB) bloat every clone and fetch. Add `iosApp/Frameworks/Shared.xcframework/` to `.gitignore` and build via CI artifacts / SPM releases (or migrate with `git-lfs` / `git filter-repo`).
2. **Dead legacy domain and unrelated GH-600 study code in production DI:** `shared/src/commonMain/kotlin/lat/medicina/shared/di/AppModule.kt:54–60, 84–89, 105–132` still registers:
   - `DebtQuizViewModel`, `CalculateDebtInvoiceUseCase`, `LocalDebtDataRepositoryImpl`, and `SupabaseInvoiceRepository` even though migration `20261209030000_drop_legacy_invoices.sql` already **dropped** the legacy `invoices` table.
   - Unrelated GitHub/multi-agent study-guide models and use cases (`ConsolidateHandoffsUseCase`, `DetectContextDriftUseCase`, `EvaluatePreToolUseUseCase`, `ExtractGitPushUseCase`, `PlanOrchestrationUseCase`, `SelectGuardrailControlUseCase`, plus `InMemory{SessionState,EvaluationRecord,Handoff}Repository`), along with `docs/GH-600-Domain-1..6-*.md` and `docs/plans/gh-600-*.md`.
   - Keeping unrelated code inside `commonMain` increases WasmJS bundle download size and onboarding friction. Extract the GH-600 materials to a separate repo and remove the dropped invoice/debt-quiz stack.
3. **Production Supabase fallback embedded in `AppModule.kt:64–73`:** While `publishableKey` is public-only (not a secret), defaulting directly to `https://wmntfmblhajxjaopniyz.supabase.co` risks dev/staging runs mutating production inventory when Koin properties are absent. Prefer environment-injected build config with distinct staging and production targets.
4. **Static-analysis debt hidden behind Detekt baseline:** `config/detekt/detekt-baseline.xml` suppresses **259** findings, and `CertificateViewModel.kt:1` carries `@file:Suppress("TooManyFunctions")`. Burn down high-signal rules incrementally and split `CertificateViewModel` (e.g., separate triage/reservation flow from home-exam delivery).
5. **Repo clutter & minor script issues:**
   - Remove tracked Python bytecode under `scripts/__pycache__/` and add `__pycache__/` and `*.pyc` to `.gitignore`.
   - Remove loose root screenshot files (`1000084672.png` ~940 KB, `1000084673.png`) and convert large compose PNG assets (`hero.png` 1.5 MB, `hero_mobile.png` 992 KB, `medicina_logo.png` 475 KB) to WebP or compressed PNGs to cut WasmJS cold-load time.
   - `scripts/migrate_supabase.py:60–62` hardcodes `aws-2-us-east-1.pooler.supabase.com` when `POSTGRES_POOLER_HOST` is omitted; fail with a clear hint instead of assuming one region.
   - `scripts/deploy_edge_function.sh:31` deploys with `"verify_jwt": false`. Although `index.ts:89` manually validates the JWT with `admin.auth.getUser(token)`, enabling gateway JWT verification adds edge-layer rejection against unauthenticated invocation load (verify `OPTIONS` preflight compatibility when toggling).
6. **20-day vs. 30-day pickup policy mismatch & audit metadata:** `index.ts:17–18` advertises `DEFAULT_TTL_DAYS = 30` temporary validity and `PHYSICAL_PICKUP_DAYS = 20` for physical pickup, but `claim_physical_certificate()` (`20261209000000:280`) checks `now() < c.entitlement_expires_at` (30 days). Also record `claimed_by_staff_id` in `certificate_audit_log` so staff reclamation history is self-contained.
7. **GitHub Actions pinning & COOP/COEP headers:** Workflows under `.github/workflows/` pin actions using mutable major tags (`actions/checkout@v7`, `actions/upload-artifact@v7`, `actions/download-artifact@v8`, etc.)—verify those tags and pin to full 40-character commit SHAs with Dependabot updates for supply-chain safety. Note that `vercel.json:6–11` sends strict `COOP: same-origin` / `COEP: require-corp` globally (appropriate for WasmGC, so keep redirect-based OAuth rather than popups and ensure any external images/fonts send `CORP`/`CORS`).

---

## Prioritized Remediation Roadmap

1. **Before accepting any real users (Blocker):** Fix **C1** (real payment webhook), **C2** (`REVOKE` `request_home_exam_delivery` from `authenticated`, gate `paid = true` on webhook), **C3** (dedicated required HMAC secrets), **H1** (close direct `SELECT` bypass on `public.certificates`), and **H4** (server-side triage/identity validation).
2. **Next sprint (Security & Correctness):** Fix **H2** (clear/protect `pickup_code`), **H3** (wipe holder PII on release/reap), **H5** (mask/gate PII in `verify_certificate_pass` + rate limit), **M1** (`lock_expires_at > now()`), **M2** (include `pickup_code` & `certificate_grade` in idempotent select), **M3** (prevent delivery reset & duplicate emails), **M5** (unique partial index on `pass_token`), and **M6** (scoped idempotency PK + safe integer cast + friendly `23505` handling).
3. **Client & Platform Hardening:** Fix **H6** (PKCE + server logout + URL-decoding on Wasm, Keystore encryption + `allowBackup="false"` on Android, implement or gate iOS auth), **M4** (Ktor status check helper + sanitized UI error mapping + strict active cert filter), and **M7** (move `PassTokenVerifier` / `MockCertificateRepository` out of production `commonMain`).
4. **Cleanup & Performance:** Remove `Shared.xcframework`, `__pycache__`, root PNGs, dead `DebtQuiz`/invoice code, and unrelated GH-600 domain files; optimize hero images; add SHA pinning in GitHub Actions; burn down the 259-item Detekt baseline.
