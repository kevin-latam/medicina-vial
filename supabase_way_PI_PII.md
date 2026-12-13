# PI & PII Data Protection Architecture (`medicina.lat`) — Supabase Production Edition

This document explains how **Personal Information (PI)**, **Personally Identifiable Information (PII)**, and **Protected Health / Clinical Screening Information (PHI)** are protected across the browser client, authentication tokens, and **Supabase (PostgreSQL + Supabase Vault + Edge Functions)** — detailing what is active today and the production hardening architecture staying 100% on Supabase.

---

## 1. Honest Current State vs. Google Token Misconception

> **Important question:** *"Is the database currently encrypted with the user's Google OAuth token?"*
>
> **No — and you should NEVER use an OAuth/JWT token directly as an encryption key.**

Here is why:

1. **Google / Supabase OAuth tokens are ephemeral, rotating bearer credentials** (typically valid for 1 hour and rotated on every sign-in). If you encrypted Postgres columns or documents with the user's Google token, the user would permanently lose access to their certificate and medical records as soon as the session expired or rotated.
2. **What protects the database today**:
   - **In transit:** TLS (`HTTPS` + `sslmode=require`).
   - **At rest (infrastructure):** Supabase/AWS EBS volume encryption (AES-256) and encrypted backups.
   - **Logical isolation:** PostgreSQL Row-Level Security (`auth.uid() = buyer_user_id`), scoped views (`user_certificates_view` with `security_invoker = true`), `SECURITY DEFINER` RPCs with strict input validation, and public QR pass verification (`verify_certificate_pass`) that masks the cédula (`•••••6789`) and **never** exposes medical triage answers (`triage_submissions`).
   - **What is NOT yet enabled at the SQL column layer:** Database columns (`holder_full_name`, `holder_cedula`, `date_of_birth`, `answers_json`, `address`, `whatsapp_number`) are readable in plaintext by `service_role` and Postgres admins.
3. **What protects browser `localStorage` today (implemented in this branch)**:
   - Medical triage drafts (`medicina_triage_draft_<userId>`) and cached certificates (`medicina_cert_cache_<userId>`) are encrypted in `localStorage` with **WebCrypto AES-256-GCM** using a **non-extractable `CryptoKey`** stored in IndexedDB (`medicina_crypto_v1`), a fresh random 96-bit IV per write, and per-user Additional Authenticated Data (`aad = "medicina:<kind>:<userId>"`).
   - If WebCrypto is unavailable (e.g. an insecure plain-HTTP LAN context), sensitive drafts stay in memory only and are **never** written unencrypted to `localStorage`.

---

## 2. Supabase Production Architecture & Data Boundary Diagram

```mermaid
flowchart TB
    subgraph Client["Browser / KMP Client (Untrusted Physical Device)"]
        UI["Compose Wasm UI<br/>(DEMO tag + Drawer Delete Controls)"]
        AuthState["Auth Session<br/>(Google OAuth PKCE -> Supabase JWT)<br/><i>Auth ONLY — NOT an encryption key</i>"]
        Crypto["WebCrypto AES-256-GCM<br/>96-bit random IV + per-user AAD"]
        IDB["IndexedDB (medicina_crypto_v1)<br/>Non-extractable CryptoKey"]
        LS["localStorage<br/>enc:v1:&lt;iv&gt;:&lt;ciphertext&gt;<br/>(No plaintext medical/cert data)"]

        UI -->|Draft / Cert JSON| Crypto
        IDB -->|CryptoKey handle| Crypto
        Crypto -->|Ciphertext only| LS
    end

    subgraph Transport["Transport Boundary"]
        TLS["HTTPS / TLS 1.3<br/>Authorization: Bearer &lt;JWT&gt;"]
    end

    subgraph Supabase["Supabase Production Stack (PostgreSQL + Vault + Edge Functions)"]
        Edge["Supabase Edge Functions<br/>Verifies JWT + HMAC secrets"]
        RLS["RLS & Security Definer RPCs<br/>auth.uid() == buyer_user_id"]

        subgraph VaultLayer["Supabase Vault (pgsodium / AEAD)"]
            RootKey["Managed Root Key (KMS / pgsodium)<br/>(Stored outside SQL data tables)"]
            VaultSecrets["vault.secrets (User DEKs & HMAC Pepper)<br/>Encrypted at rest via pgsodium"]
            DecryptView["Decrypted Views / RPCs<br/>(Decrypts in-memory only for authorized owner)"]
        end

        DB_Cert["public.certificates<br/>Serial, status, masked QR pass,<br/>encrypted PII + cedula_blind_idx"]
        DB_Triage["public.triage_submissions<br/>Encrypted PHI: DOB, sex, blood type, vision answers"]
        DB_Del["public.home_exam_deliveries<br/>Encrypted PII: address, WhatsApp"]
        Erasure["Self-Service Erasure RPCs<br/>delete_user_certificate()<br/>delete_all_user_data()"]
    end

    UI -->|HTTPS + Bearer JWT| TLS
    AuthState --> TLS
    TLS --> Edge
    TLS --> RLS
    Edge --> VaultLayer
    RLS --> DecryptView
    DecryptView <--> VaultSecrets
    RootKey -.->|Wraps DEKs| VaultSecrets
    VaultLayer --> DB_Cert
    VaultLayer --> DB_Triage
    VaultLayer --> DB_Del
    UI -->|Drawer confirm| Erasure
    Erasure -->|Wipe PII + VOID/AVAILABLE + scrub audit| DB_Cert
    Erasure -->|DELETE rows| DB_Triage
    Erasure -->|DELETE rows| DB_Del
    Erasure -->|Destroy User DEK (Crypto-Shredding)| VaultSecrets
```

---

## 3. Data Classification Matrix (Supabase Vault Edition)

| Data Element | Classification | Where Stored | Current Protection | Target Supabase Production Hardening |
|---|---|---|---|---|
| Vision screening answers, blood type, glasses flag, DOB, biological sex | **PHI (Medical)** | `triage_submissions` + `localStorage` draft | AES-256-GCM in browser; isolated table + RLS in Postgres; omitted from QR verification | **Supabase Vault (`pgsodium`)** column encryption with per-user DEK + auto-purge after physical issuance |
| Full name, Cédula, email, home address, WhatsApp | **PII (Identity / Contact)** | `certificates`, `home_exam_deliveries`, `localStorage` cache | AES-256-GCM in browser; masked cédula in `verify_certificate_pass`; RLS owner-only read | Vault-encrypted columns + `HMAC-SHA256` blind index (pepper stored in `vault.secrets`) for cédula lookups |
| `pass_token`, `pickup_code`, `pickup_hash` | **Credential / Bearer Secret** | `certificates` + `localStorage` cache | `pickup_hash` hashed via HMAC; `pickup_code` omitted after claim & from public verify | Store HMAC pepper in `vault.secrets` + short TTL (`30` days) + instant `VOID` on user deletion |
| Google OAuth / Supabase JWT (`access_token`) | **Session Credential** | Browser memory + `localStorage` (`sb_access_token`) | Short-lived JWT validated server-side via `/auth/v1/user` | Upgrade OAuth flow to **PKCE** (`flowType: 'pkce'`) so tokens never touch URL fragments |

---

## 4. Supabase Production Hardening Checklist (No External Cloud Migration Needed)

1. **Separate Authentication from Encryption:**
   - Keep **Supabase Auth (Google OAuth)** strictly for **identity (`auth.uid()`) and authorization (`RLS`)**.
   - Use **Supabase Vault** (built on PostgreSQL `pgsodium`) to manage encryption keys and secrets without maintaining external KMS infrastructure or extra billing accounts.
2. **Envelope Encryption & Column Encryption via Supabase Vault:**
   - Enable the `supabase_vault` extension in Postgres.
   - Store your application's `HMAC_PEPPER` and per-user Data Encryption Keys (DEKs) inside `vault.secrets` (where Supabase's managed root key automatically encrypts them at rest outside standard SQL dumps).
   - Encrypt sensitive columns (`answers_json`, `date_of_birth`, `holder_cedula`, `address`, `whatsapp_number`) using `pgsodium` authenticated encryption (`crypto_aead_det_encrypt` / `crypto_aead_ietf_encrypt`) inside `SECURITY DEFINER` RPCs or Edge Functions before writing to disk.
   - Expose decrypted fields to the client **only** through `security_invoker = true` views or RPCs gated by `auth.uid() = buyer_user_id`. Even if a raw table dump (`pg_dump`) is leaked, PHI and PII remain unreadable ciphertext.
3. **Blind Indexing for Cédula Lookups:**
   - Retrieve your secret pepper via `SELECT decrypted_secret FROM vault.decrypted_secrets WHERE name = 'cedula_hmac_pepper'` inside a `SECURITY DEFINER` function.
   - Store `cedula_blind_idx = encode(hmac(holder_cedula, pepper, 'sha256'), 'hex')` on `public.certificates` to enforce uniqueness or lookup certificates without storing a plaintext cédula index.
4. **Data Minimization & Scheduled Retention (`pg_cron`):**
   - Enable `pg_cron` in Supabase to run a daily cleanup job that purges raw `triage_submissions` and `home_exam_deliveries` 30–90 days after a certificate reaches `PHYSICAL_CLAIMED` or `EXPIRED`.
   - Never log `holder_full_name`, `holder_cedula`, `whatsapp_number`, or `answers_json` in Edge Function logs or `certificate_audit_log`.
5. **Cryptographic Right to Erasure (Crypto-Shredding):**
   - Keep the existing client and server erasure controls (**"Eliminar todos mis datos"**).
   - Extend `delete_all_user_data()` to also delete the user's DEK row from `vault.secrets`. Destroying the user's key renders any residual backup ciphertext permanently unrecoverable (**crypto-shredding**).
   - Client wiper clears `localStorage` and deletes the IndexedDB `medicina_crypto_v1` key.
6. **Production Auth Hardening (PKCE):**
   - Switch Supabase Auth from implicit URL-hash (`#access_token=...`) to **PKCE (`Authorization Code + PKCE`)** so OAuth tokens are exchanged over a back-channel POST request and never appear in browser history or URL fragments.
