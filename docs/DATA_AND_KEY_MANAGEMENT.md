# Data Protection and Key Management Architecture (`medicina-vial`)

> Scope: Supabase PostgreSQL, Supabase Vault, Edge Functions, and Kotlin Multiplatform (KMP) clients (`wasmJs`, `android`, `ios`, `jvm`).
> Baseline: Merged in `feat/supabase-pii-encryption` (`supabase/migrations/20261215000000_supabase_vault_pii_encryption.sql`, `DeleteUserDataUseCase`, and `BrowserLocalCrypto.wasmJs.kt`).

---

## 1. Why User Data Must Be Protected

`medicina-vial` handles **Protected Health Information (PHI)** and **Personally Identifiable Information (PII)** tied to driver medical certificates:

- **PHI (Medical Data):** Vision screening answers, biological sex, date of birth, blood type, and corrective-lens usage (`public.triage_submissions`).
- **PII (Identity and Contact Data):** Full legal name, Cedula de Identidad, email address, home delivery address, and WhatsApp phone number (`public.certificates`, `public.home_exam_deliveries`).
- **Credentials and Entitlements:** `pass_token`, `pickup_code`, `pickup_hash`, and OAuth / Supabase session JWTs.

Protecting this data across client devices, network transport, and database storage is essential for four reasons:

1. **Medical Confidentiality and Legal Duty:** Health screening records and national ID numbers carry strict privacy obligations. Unauthorized disclosure creates direct identity-theft, medical-exposure, and legal-compliance risk.
2. **Untrusted Client Devices:** Web browsers (`localStorage`, shared terminals, malicious extensions) and lost or compromised mobile devices cannot be treated as secure storage without client-side encryption and scoped key handling.
3. **Database Dump and Insider Blast-Radius Reduction:** Infrastructure disk encryption protects against physical volume theft, not misconfigured roles, SQL bugs, or leaked `pg_dump` backups. Column-level encryption ensures raw database dumps contain only unreadable ciphertext.
4. **Verifiable Right to Erasure:** Users must be able to permanently delete their records and render historical backups mathematically unrecoverable through cryptographic erasure (crypto-shredding).

---

## 2. End-to-End Architecture

```mermaid
flowchart TB
    subgraph Client["KMP Client (Untrusted Physical Device)"]
        UI["Compose Multiplatform UI<br/>(Drawer & Card Delete Controls)"]
        Auth["Google OAuth (Authorization Code + PKCE)<br/>Session JWT for Auth ONLY"]
        WasmCrypto["WebCrypto AES-256-GCM<br/>96-bit random IV + per-user AAD"]
        IDB["IndexedDB (medicina_crypto_v1)<br/>Non-extractable CryptoKey"]
        LocalStore["Local Storage<br/>Wasm: encrypted localStorage (enc:v1)<br/>Android: DataStore & SharedPreferences"]
        UI --> WasmCrypto
        IDB --> WasmCrypto
        WasmCrypto --> LocalStore
    end

    subgraph Transport["Transport Boundary"]
        TLS["HTTPS / TLS 1.3 + Bearer JWT"]
        PKCE["Back-channel PKCE Exchange<br/>POST /auth/v1/token?grant_type=pkce"]
    end

    subgraph Supabase["Supabase Stack (PostgreSQL + Vault + Edge Functions)"]
        Edge["Edge Function: certificate-payment-intent<br/>Verifies JWT + HMAC + service_role dispatch RPCs"]
        Views["Owner-Gated Decrypted Views<br/>user_certificates_view<br/>user_home_exam_deliveries_view<br/>triage_exam_results_view"]
        subgraph Vault["Supabase Vault + private Schema"]
            RootKey["Managed Vault Root Key<br/>(Outside SQL tables & pg_dump)"]
            Secrets["vault.secrets<br/>user_dek_<uid> & cedula_hmac_pepper"]
            Helpers["private.* SECURITY DEFINER Helpers<br/>AES-256 pgp_sym_encrypt/decrypt & HMAC-SHA256"]
        end
        Tables["Base Tables (Zero Direct Client Access)<br/>public.certificates (*_enc + cedula_blind_idx)<br/>public.triage_submissions (*_enc)<br/>public.home_exam_deliveries (*_enc)"]
        Cron["pg_cron Retention Reaper<br/>purge_expired_pii(30) daily at 03:15 UTC"]
        Erasure["Erasure & Crypto-Shredding RPCs<br/>delete_user_certificate()<br/>delete_all_user_data()"]
    end

    UI --> TLS
    Auth --> PKCE
    PKCE --> TLS
    TLS --> Edge
    TLS --> Views
    Edge --> Helpers
    Views --> Helpers
    Helpers <--> Secrets
    RootKey -.-> Secrets
    Helpers --> Tables
    Cron --> Tables
    UI --> Erasure
    Erasure --> Tables
    Erasure --> Secrets
```

---

## 3. Data Classification and Active Controls

| Data Category | Examples | Storage Location | Active Controls |
|---|---|---|---|
| **PHI (Medical)** | Vision screening answers, DOB, biological sex, blood type, glasses flag | `public.triage_submissions` (`*_enc`) + encrypted browser draft | Encrypted at rest with per-user AES-256 Vault DEK (`answers_json_enc`, `date_of_birth_enc`); legacy plaintext columns wiped; raw table revoked from `anon`/`authenticated`; decrypted only via `triage_exam_results_view`; excluded from QR verify; auto-purged after 30 days via `pg_cron`. |
| **PII (Identity / Contact)** | Full name, Cedula, email, address, WhatsApp | `public.certificates` (`*_enc`), `public.home_exam_deliveries` (`*_enc`), client cache | Encrypted at rest with per-user AES-256 Vault DEK; legacy plaintext columns blanked/nulled; direct `SELECT` revoked from client roles; decrypted only in owner-gated views and `service_role` dispatch RPCs; Cedula masked (`V ••.•••.6789`) in `verify_certificate_pass`. |
| **Blind Index** | Normalized Cedula lookup token | `public.certificates.cedula_blind_idx` | Deterministic `HMAC-SHA256(normalized_cedula, pepper)` using `cedula_hmac_pepper` stored in `vault.secrets`; supports `service_role` lookups without a plaintext Cedula index. |
| **Credentials / Secrets** | `pass_token`, `pickup_code`, `pickup_hash` | `public.certificates` + encrypted client cache | `pickup_hash` stored as HMAC (`PICKUP_HMAC_SECRET`); `pickup_code` cleared after physical claim and omitted from public verification; 30-day entitlement TTL; immediately `VOID`ed on user deletion. |
| **Session Credentials** | OAuth / email-confirmation code verifiers, Supabase JWT | Browser PKCE: `sessionStorage` (`sb_pkce_code_verifier`), `localStorage` (`sb_email_confirm_verifiers`). Saved accounts: `medicina_saved_accounts`. | Saved sessions use WebCrypto on Wasm and Android Keystore on Android. Older plaintext account stores migrate on read; there is no new standalone `sb_access_token` copy. Credentials are not used to derive encryption keys. |

---

## 4. Why We Follow Database Best Practices (PostgreSQL + Supabase Vault)

### 4.1 Separation of Authentication and Encryption
- **Implementation:** Supabase Auth (Google OAuth PKCE) establishes user identity (`auth.uid()`) and authorization only. Encryption keys are never derived from OAuth tokens, JWTs, or user passwords.
- **Rationale:** Session tokens expire, rotate, and are controlled by external identity providers. Tying encryption keys to an OAuth token would permanently lock users out of their medical certificates whenever sessions refresh or rotate.

### 4.2 Per-User Envelope Encryption (`vault.secrets` + `pgcrypto`)
- **Implementation (`20261215000000_supabase_vault_pii_encryption.sql`):**
  - `private.get_or_create_user_dek(uuid)` provisions a unique 256-bit random Data Encryption Key (DEK) per user in `vault.secrets` (`user_dek_<user_id>`).
  - Supabase Vault encrypts `vault.secrets` using a platform-managed root key stored outside regular SQL tables and `pg_dump` backups.
  - Write RPCs (`reserve_certificate`, `request_home_exam_delivery`) encrypt all PII/PHI fields into `bytea` (`*_enc`) columns via `pgcrypto` (`pgp_sym_encrypt(..., 'cipher-algo=aes256')`) and leave legacy plaintext columns empty or `NULL`.
- **Rationale:** Limits blast radius to a single user key and ensures SQL exports or table-level snapshots contain zero readable PHI/PII.

### 4.3 Blind Indexing for Searchable Encrypted Identifiers
- **Implementation:** `private.ensure_hmac_pepper()` generates and stores `cedula_hmac_pepper` in `vault.secrets`. `private.compute_cedula_blind_idx(p_cedula)` normalizes the Cedula (`upper(regexp_replace(..., '[^VE0-9]', '', 'g'))`) and computes `HMAC-SHA256`.
- **Rationale:** Allows `service_role` lookup (`lookup_certificates_by_cedula_blind_idx`) without indexing plaintext national IDs or using unsalted hashes vulnerable to dictionary/rainbow-table reversal over the numeric Cedula space.

### 4.4 Zero Direct Base-Table Access and `private` Schema Isolation
- **Implementation:**
  - All direct privileges on `public.certificates`, `public.triage_submissions`, and `public.home_exam_deliveries` are revoked from `public`, `anon`, and `authenticated`.
  - Clients query owner-filtered views (`user_certificates_view`, `user_home_exam_deliveries_view`, `triage_exam_results_view`) where `buyer_user_id = auth.uid()`.
  - Key-management and encryption helpers reside in the `private` schema (not exposed over PostgREST), with explicit `search_path` pinning on all `SECURITY DEFINER` functions.
  - `private.decrypt_user_text(p_user_id, p_ciphertext)` raises `42501` (`Access denied`) unless `auth.uid() = p_user_id` or the caller is `postgres`, `service_role`, or `supabase_admin`.
  - Edge Function `certificate-payment-intent` retrieves decrypted fields strictly through `service_role`-only RPCs (`get_certificate_for_dispatch`, `get_home_exam_delivery_for_dispatch`).
- **Rationale:** Enforces defense in depth against PostgREST misconfigurations, privilege escalation, and SQL search-path hijacking.

---

## 5. Why We Follow KMP Best Practices

### 5.1 Shared Domain Contracts with Native Platform Security (`expect` / `actual`)
- **Implementation:** Core domain logic (`DeleteUserDataUseCase`, `CertificateCache`, `TriageDraftRepository`, `AuthBrowser`, `clearAllPlatformLocalData`) is defined in `shared/src/commonMain`, while platform-specific crypto and storage implementations live in `wasmJsMain`, `androidMain`, `iosMain`, and `jvmMain`.
- **Rationale:** Prevents fragile custom cryptography in shared Kotlin code. Each platform uses its native security primitives while preserving uniform deletion and caching contracts across targets.

### 5.2 Browser / Wasm Hardening (`wasmJsMain`)
- **Implementation (`BrowserLocalCrypto.wasmJs.kt`):**
  - Sensitive `localStorage` entries (`medicina_triage_draft_<userId>` and `medicina_cert_cache_<userId>`) are encrypted as `enc:v1:<iv>:<ciphertext>` using WebCrypto **AES-256-GCM**.
  - Every encrypted write uses a fresh 96-bit random IV. Drafts and certificates bind the kind and user ID as additional authenticated data (`medicina:<kind>:<userId>`); the account list binds the store name.
  - Saved accounts are encrypted together, not with separate keys per user. Encryption at rest does **not** isolate users sharing an unlocked browser profile or prevent scripts running on the same origin from accessing data. Use separate browser profiles on shared devices and sign out when finished. The browser's pending email verifier map still contains email addresses and short-lived verifiers in origin storage.
  - The symmetric `CryptoKey` is generated with `extractable = false` and persisted in IndexedDB (`medicina_crypto_v1` / `local_aes_gcm_v1`), preventing scripts from exporting raw key material.
  - **Fail-Closed Policy:** When `globalThis.crypto.subtle` is unavailable (such as plain HTTP non-localhost contexts), sensitive drafts remain strictly in memory and are never written unencrypted to `localStorage`.

### 5.3 PKCE Authentication Flow
- **Implementation (`SupabaseAuthRepository`, `AuthBrowser`):** Uses Authorization Code + PKCE (`code_challenge_method=s256`) for both **Google OAuth** and **email confirmation**, each with a back-channel exchange against `POST /auth/v1/token?grant_type=pkce`.
  - OAuth stores the ephemeral `sb_pkce_code_verifier` in `sessionStorage`.
  - Email signup sends `code_challenge` so GoTrue records a PKCE `flow_state`; the returned `?code=` is redeemed with a verifier from `sb_email_confirm_verifiers`. That store lives in `localStorage` (not `sessionStorage`) because confirmation links are typically opened in a **new tab**, where `sessionStorage` is empty.
- **Rationale:** Keeps access tokens out of URL fragments, browser history, and proxy logs.
- **Error Callbacks:** GoTrue still reports failures (for example `#error_code=otp_expired`) in the fragment, and `readAuthCallbackError()` parses and strips them. Fragment handling is therefore required even though tokens no longer travel there.
- **Response to a lost verifier:** GoTrue keeps at most one signup `flow_state` per user and destroys it once redeemed. Verifiers are therefore stored newest-first per address and tried until one matches, so an expired or already-used link degrades to a clear error instead of failing silently.
- **Confirmation continuity:** Resend preserves the original verifier. A waiting tab revalidates the matching account through Supabase. For another device, “Ya confirmé mi correo” uses the password grant, never the button click itself as proof. Closing the dialog discards its in-memory password; reopening requires password entry again.
- **Account isolation:** Only a validated session can load the holder's certificates. Closing the add-account form does not sign out the existing user. Sign-out clears the active UI and cancels pending certificate work, but keeps that user's encrypted draft for a subsequent sign-in.

### 5.4 Mobile and Desktop Targets (`androidMain`, `iosMain`, `jvmMain`)
- **Implementation:**
  - `androidMain` encrypts drafts, cached certificates, saved accounts and PKCE values with Android Keystore AES-GCM. Each entry binds its preference key as authenticated data. Legacy JSON is upgraded when read; the migration is not a device-wide wipe. Android backup is disabled. Hardware backing depends on the device.
  - `iosMain` and `jvmMain` use `InMemoryCertificateCache` and `InMemoryTriageDraftRepository`, avoiding unencrypted disk persistence for medical drafts or entitlements.
- **Evolution Path:** Before enabling persistent disk caches on iOS/JVM, use an appropriate platform key store.

---

## 6. Data Deletion, Retention, and Crypto-Shredding Methods

`medicina-vial` implements three complementary data-removal mechanisms across client and database layers.

### 6.1 Single Certificate Deletion
- **KMP Method:** `DeleteUserDataUseCase.deleteCertificate(userId, accessToken, certId)`
- **Database RPC:** `public.delete_user_certificate(p_cert_id uuid default null)`
- **Behavior:**
  1. Locks the target certificate row (`FOR UPDATE`) owned by `auth.uid()` in status `RESERVED`, `ACTIVE_TEMP`, `PHYSICAL_CLAIMED`, or `EXPIRED`.
  2. Deletes linked rows in `public.home_exam_deliveries` and `public.triage_submissions`.
  3. Wipes all plaintext and encrypted PII columns (`holder_full_name`, `holder_cedula`, `buyer_email`, `holder_full_name_enc`, `holder_cedula_enc`, `buyer_email_enc`, `cedula_blind_idx`), resets credential fields (`pickup_code`, `pickup_hash`, `pass_token`), clears `payment_intent_id`, and sets unpaid `RESERVED` slots to `AVAILABLE` or issued records to `VOID`.
  4. Scrubs `buyer_user_id` and `payment_intent_id` from `public.certificate_audit_log`.
  5. Automatically invokes `private.delete_user_dek(v_user_id)` when the user has zero remaining rows across `certificates`, `triage_submissions`, and `home_exam_deliveries`.
  6. Clears the matching entry in `CertificateCache` on the client (`cache.clear(userId)`).

### 6.2 Full User Data Erasure and Crypto-Shredding
- **KMP Method:** `DeleteUserDataUseCase.deleteAllData(userId, accessToken)` (invoked from the navigation drawer action)
- **Database RPC:** `public.delete_all_user_data()`
- **Server-Side Behavior:**
  1. Deletes all rows owned by `auth.uid()` in `public.home_exam_deliveries`, `public.triage_submissions`, and `public.certificate_idempotency_keys`.
  2. Wipes all plaintext, `*_enc`, `cedula_blind_idx`, credential, and payment columns on `public.certificates` owned by `auth.uid()`, resetting `RESERVED` to `AVAILABLE` and all other statuses to `VOID`.
  3. Scrubs `buyer_user_id` and `payment_intent_id` in `public.certificate_audit_log`.
  4. Executes **crypto-shredding** via `private.delete_user_dek(v_user_id)`, permanently deleting `user_dek_<user_id>` from `vault.secrets`. Any residual ciphertexts in database snapshots or WAL archives become permanently unrecoverable.
- **Client-Side Behavior (`clearAllPlatformLocalData(userId)`):**
  - Clears `CertificateCache` and `TriageDraftRepository` for `userId`.
  - Requires a nonblank user ID and access token and waits for remote success. Missing authentication is not treated as successful deletion.
  - **Wasm and Android:** Remove only the requesting holder's saved account and associated confirmation verifiers. Preserve other holders' records and the shared device key they still require. Neither a prefix sweep nor clearing all preferences is a user-scoped delete.

### 6.3 Automated Expiration and Scheduled Retention Purging
- **Expired Reservation Reaper (`public.reap_expired_locks()`):** Releases unpaid `RESERVED` locks past `lock_expires_at` back to `AVAILABLE` and clears temporary holder/email columns.
- **Scheduled Retention Reaper (`public.purge_expired_pii(p_retention_days integer default 30)`):**
  - Executed daily at `03:15 UTC` via `pg_cron` job `purge-expired-pii`.
  - Deletes `public.triage_submissions` older than 30 days once the linked certificate is `PHYSICAL_CLAIMED`, `EXPIRED`, `VOID`, or past `entitlement_expires_at`.
  - Deletes `public.home_exam_deliveries` older than 30 days once delivery status is `COMPLETED` or `CANCELLED`, or the parent certificate is `EXPIRED`, `VOID`, or expired.
  - Execution restricted exclusively to `service_role`.

---

## 7. Slide Deck Structure (Reference for Presentation)

1. **Why Protect User Data:** PHI (triage answers, DOB, blood type) vs. PII (name, Cedula, address, WhatsApp), untrusted devices, backup exposure, and verifiable erasure.
2. **Defense-in-Depth Flow:** KMP Client (WebCrypto + PKCE) -> TLS 1.3 -> Owner-Gated Views & Edge RPCs -> Supabase Vault (`pgcrypto` + `vault.secrets`).
3. **Auth vs. Encryption Separation:** Why Google OAuth JWTs authenticate requests (`auth.uid()`), while independent per-user DEKs in Supabase Vault protect stored data.
4. **Database Best Practices:** `*_enc` columns, HMAC-SHA256 blind indexing (`cedula_blind_idx`), revoked base tables, `private` schema isolation, and `SECURITY DEFINER` hardening.
5. **KMP Client Best Practices:** Shared domain contracts (`DeleteUserDataUseCase`), non-extractable WebCrypto AES-256-GCM keys in IndexedDB, fail-closed memory policy, and native platform boundaries.
6. **Deletion, Retention, and Crypto-Shredding:** Single-certificate deletion, full-account erasure (`delete_all_user_data` + DEK destruction + `clearAllPlatformLocalData`), and daily `pg_cron` retention purging (`purge_expired_pii`).
