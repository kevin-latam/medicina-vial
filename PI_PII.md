# PI & PII Data Protection Architecture (`medicina.lat`)

This document explains how **Personal Information (PI)**, **Personally Identifiable Information (PII)**, and **Protected Health / Clinical Screening Information (PHI)** are protected across the browser client, OAuth PKCE flow, Edge Functions, and Supabase PostgreSQL + Vault backend.

---

## 1. Authentication vs. Encryption (Why Google OAuth Tokens Are Never Encryption Keys)

> **Important question:** *"Is the database encrypted with the user's Google OAuth token?"*
>
> **No — and you should NEVER use an OAuth/JWT token directly as an encryption key.**

1. **Google / Supabase OAuth tokens are short-lived, rotating bearer credentials.** Encrypting database columns with an OAuth token would permanently lock users out of their certificates and medical records as soon as the session expires or rotates.
2. **Authentication is strictly separated from encryption:**
   - **Supabase Auth (Google OAuth Authorization Code + PKCE)** handles identity (`auth.uid()`) and authorization (Row-Level Security and owner-gated views/RPCs).
   - **Supabase Vault (`supabase_vault`) + `pgcrypto`** handle per-user AES-256 encryption keys (DEKs) and the HMAC-SHA256 blind-index pepper inside `vault.secrets`, encrypted at rest by Supabase's managed root key outside standard SQL data tables and `pg_dump` exports.
3. **Browser `localStorage` protection:**
   - Medical triage drafts (`medicina_triage_draft_<userId>`) and cached certificates (`medicina_cert_cache_<userId>`) are encrypted in `localStorage` with **WebCrypto AES-256-GCM** using a **non-extractable `CryptoKey`** stored in IndexedDB (`medicina_crypto_v1`), a fresh random 96-bit IV per write, and per-user Additional Authenticated Data (`aad = "medicina:<kind>:<userId>"`).
   - If WebCrypto is unavailable (e.g., an insecure plain-HTTP LAN context), sensitive drafts stay in memory only and are **never** written unencrypted to `localStorage`.

---

## 2. Supabase Production Architecture & Data Boundary Diagram

```mermaid
flowchart TB
    subgraph Client["Browser / KMP Client (Untrusted Physical Device)"]
        UI["Compose Wasm UI<br/>(DEMO tag + Drawer Delete Controls)"]
        AuthState["Auth Session<br/>(Google OAuth Authorization Code + PKCE -> Supabase JWT)<br/><i>Auth ONLY — NOT an encryption key</i>"]
        Crypto["WebCrypto AES-256-GCM<br/>96-bit random IV + per-user AAD"]
        IDB["IndexedDB (medicina_crypto_v1)<br/>Non-extractable CryptoKey"]
        LS["localStorage<br/>enc:v1:&lt;iv&gt;:&lt;ciphertext&gt;<br/>(No plaintext medical/cert data)"]
        UI -->|Draft / Cert JSON| Crypto
        IDB -->|CryptoKey handle| Crypto
        Crypto -->|Ciphertext only| LS
    end

    subgraph Transport["Transport Boundary"]
        TLS["HTTPS / TLS 1.3<br/>Authorization: Bearer &lt;JWT&gt;"]
        PKCE["Back-channel Code Exchange<br/>POST /auth/v1/token?grant_type=pkce"]
    end

    subgraph Supabase["Supabase Stack (PostgreSQL + Vault + pgcrypto + Edge Functions)"]
        Edge["Edge Function<br/>certificate-payment-intent<br/>Verifies JWT + HMAC secrets + Dispatch RPCs"]
        Views["Owner-Gated Decrypted Views<br/>user_certificates_view<br/>user_home_exam_deliveries_view<br/>triage_exam_results_view<br/>(auth.uid() == buyer_user_id)"]
        subgraph VaultLayer["Supabase Vault + private Schema"]
            RootKey["Managed Vault Root Key<br/>(Outside SQL tables & pg_dump)"]
            VaultSecrets["vault.secrets<br/>user_dek_&lt;uid&gt; &amp; cedula_hmac_pepper"]
            PrivCrypto["private.* SECURITY DEFINER Helpers<br/>AES-256 pgp_sym_encrypt/decrypt &amp; HMAC-SHA256"]
        end
        DB_Cert["public.certificates<br/>Serial, status, masked QR pass,<br/>*_enc ciphertext + cedula_blind_idx<br/>(Zero plaintext PII)"]
        DB_Triage["public.triage_submissions<br/>*_enc ciphertext: holder, DOB, answers_json<br/>(Zero plaintext PHI)"]
        DB_Del["public.home_exam_deliveries<br/>*_enc ciphertext: holder, address, WhatsApp<br/>(Zero plaintext PII)"]
        Cron["pg_cron Retention Reaper<br/>purge_expired_pii(30) daily @ 03:15 UTC"]
        Erasure["Crypto-Shredding Erasure RPCs<br/>delete_user_certificate()<br/>delete_all_user_data()"]
    end

    UI -->|HTTPS + Bearer JWT| TLS
    AuthState --> PKCE
    PKCE --> TLS
    TLS --> Edge
    TLS --> Views
    Edge -->|service_role dispatch RPCs| PrivCrypto
    Views -->|owner-checked decrypt| PrivCrypto
    PrivCrypto <--> VaultSecrets
    RootKey -.->|Encrypts secrets at rest| VaultSecrets
    PrivCrypto --> DB_Cert
    PrivCrypto --> DB_Triage
    PrivCrypto --> DB_Del
    Cron -->|Purge past retention window| DB_Triage
    Cron -->|Purge past retention window| DB_Del
    UI -->|Drawer / Card Delete Confirm| Erasure
    Erasure -->|Wipe PII/enc + VOID/AVAILABLE + scrub audit| DB_Cert
    Erasure -->|DELETE rows| DB_Triage
    Erasure -->|DELETE rows| DB_Del
    Erasure -->|Destroy user_dek_&lt;uid&gt; (Crypto-Shredding)| VaultSecrets
```

---

## 3. Data Classification & Active Protection Matrix

| Data Element | Classification | Storage Location | Active Protection Today |
|---|---|---|---|
| Vision screening answers, blood type, glasses flag, DOB, biological sex | **PHI (Medical)** | `triage_submissions` (`*_enc`) + encrypted `localStorage` draft | **Encrypted at rest** via per-user AES-256 Vault DEK (`answers_json_enc`, `date_of_birth_enc`); legacy plaintext columns wiped; raw table revoked from `anon`/`authenticated`; decrypted only via owner-gated `triage_exam_results_view`; omitted from QR verification; auto-purged by `pg_cron` (`purge_expired_pii(30)`). |
| Full name, Cédula, email, home address, WhatsApp | **PII (Identity / Contact)** | `certificates` (`*_enc`), `home_exam_deliveries` (`*_enc`), encrypted `localStorage` cache | **Encrypted at rest** via per-user AES-256 Vault DEK; legacy plaintext columns blanked/nulled; direct `SELECT` revoked from client roles; decrypted only in `user_certificates_view`, `user_home_exam_deliveries_view`, and `service_role` dispatch RPCs; cédula masked (`V ••.•••.6789`) in `verify_certificate_pass`. |
| Cédula lookup key | **Blind Index** | `certificates.cedula_blind_idx` | Deterministic `HMAC-SHA256(normalized_cedula, pepper)` where `cedula_hmac_pepper` is stored in `vault.secrets` — supports `service_role` desk lookups without a plaintext cédula index. |
| `pass_token`, `pickup_code`, `pickup_hash` | **Credential / Bearer Secret** | `certificates` + encrypted `localStorage` cache | `pickup_hash` hashed via HMAC (`PICKUP_HMAC_SECRET`); `pickup_code` cleared on physical claim and omitted from public verify; 30-day entitlement TTL; instant `VOID` on user deletion. |
| Google OAuth / Supabase Session | **Session Credential** | Browser `sessionStorage` (ephemeral PKCE verifier) + `localStorage` (`sb_access_token`) | **Authorization Code + PKCE** (`code_challenge_method=s256` with back-channel `POST /auth/v1/token?grant_type=pkce`) so OAuth authorization codes are exchanged privately and tokens no longer arrive in URL fragments. |

---

## 4. Implemented Supabase Security Controls

1. **Per-User Vault DEKs & Isolated `private` Schema (`20261215000000_supabase_vault_pii_encryption.sql`):**
   - `private.get_or_create_user_dek(uuid)` generates a 256-bit random DEK per user stored in `vault.secrets` (`user_dek_<user_id>`).
   - `reserve_certificate` and `request_home_exam_delivery` encrypt all PII/PHI columns with `pgcrypto` (`pgp_sym_encrypt(..., 'cipher-algo=aes256')`) before writing to disk and keep legacy plaintext columns empty/`NULL`.
   - `private` crypto management functions (`ensure_hmac_pepper`, `get_or_create_user_dek`, `delete_user_dek`, `encrypt_with_dek`, `compute_cedula_blind_idx`) are revoked from `public`, `anon`, and `authenticated`. `private.decrypt_user_text(p_user_id, p_ciphertext)` enforces `auth.uid() = p_user_id` unless called by trusted `postgres`/`service_role` views or RPCs.

2. **Blind Indexing (`cedula_blind_idx`):**
   - `cedula_hmac_pepper` lives in `vault.secrets`.
   - `certificates.cedula_blind_idx` stores `HMAC-SHA256(normalized_cedula, pepper)` for `service_role` lookup via `lookup_certificates_by_cedula_blind_idx(p_cedula)` with zero plaintext exposure.

3. **Zero Direct Client Base-Table Access:**
   - Direct privileges on `public.certificates`, `public.triage_submissions`, and `public.home_exam_deliveries` are revoked from `public`, `anon`, and `authenticated`.
   - Clients read strictly from `user_certificates_view`, `user_home_exam_deliveries_view`, and `triage_exam_results_view` (all filtered by `buyer_user_id = auth.uid()`).
   - Edge Function `certificate-payment-intent` reads decrypted records strictly via `service_role`-only RPCs (`get_certificate_for_dispatch`, `get_home_exam_delivery_for_dispatch`).

4. **Scheduled Data Retention (`pg_cron`):**
   - `purge_expired_pii(30)` runs daily via `pg_cron` (`purge-expired-pii` @ `15 3 * * *` UTC) to delete `triage_submissions` and completed/cancelled/expired `home_exam_deliveries` once past their 30-day retention window.

5. **Cryptographic Right to Erasure (Crypto-Shredding):**
   - Users can delete an individual certificate from the certificate list or wipe all data (**"Eliminar todos mis datos"**) from the navigation drawer.
   - `delete_all_user_data()` deletes `triage_submissions`, `home_exam_deliveries`, and `certificate_idempotency_keys`, wipes all plaintext + encrypted columns + `cedula_blind_idx` on `certificates`, marks issued certificates `VOID` (or returns unpaid `RESERVED` locks to `AVAILABLE`), scrubs `certificate_audit_log`, and **deletes `user_dek_<user_id>` from `vault.secrets`** so any residual backup ciphertext is permanently unrecoverable.
   - `delete_user_certificate(p_cert_id)` performs the same per-certificate wipe and automatically shreds the user's Vault DEK when their last record is removed.
   - Client wiper clears `localStorage`, removes any pending PKCE verifier in `sessionStorage`, and deletes the IndexedDB `medicina_crypto_v1` key.
