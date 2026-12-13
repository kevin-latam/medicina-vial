# PI & PII Data Protection Architecture (`medicina.lat`)

This document explains how **Personal Information (PI)**, **Personally Identifiable Information (PII)**, and **Protected Health / Clinical Screening Information (PHI)** are handled across the browser client, authentication tokens, and database — what is active today vs. recommended production hardening.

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

## 2. Architecture & Data Boundary Diagram

```mermaid
flowchart TB
    subgraph Client["Browser / KMP Client (Untrusted Physical Device)"]
        UI["Compose Wasm UI<br/>(DEMO tag + Drawer Delete Controls)"]
        AuthState["Auth Session<br/>(Google OAuth -> Supabase JWT)<br/><i>Auth ONLY — NOT an encryption key</i>"]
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

    subgraph Backend["Supabase Backend (PostgreSQL + Edge Function)"]
        Edge["Edge Function<br/>certificate-payment-intent<br/>Verifies JWT + HMAC secrets"]
        RLS["RLS & Security Definer RPCs<br/>auth.uid() == buyer_user_id"]
        DB_Cert["public.certificates<br/>Serial, status, masked QR pass"]
        DB_Triage["public.triage_submissions<br/>PHI: DOB, sex, blood type, vision answers"]
        DB_Del["public.home_exam_deliveries<br/>PII: address, WhatsApp"]
        Erasure["Self-Service Erasure RPCs<br/>delete_user_certificate()<br/>delete_all_user_data()"]
    end

    subgraph KMS["Recommended Production Upgrade (App-Layer Envelope Encryption)"]
        KEK["Master KEK in Cloud KMS / Supabase Vault<br/>(Never stored in DB tables)"]
        DEK["Per-user / per-record DEK<br/>Encrypts PHI & PII before storage"]
        BlindIdx["Blind Index: HMAC-SHA256(cedula, pepper)<br/>Allows lookup without plaintext index"]
    end

    UI -->|HTTPS + Bearer JWT| TLS
    AuthState --> TLS
    TLS --> Edge
    TLS --> RLS
    RLS --> DB_Cert
    RLS --> DB_Triage
    RLS --> DB_Del
    UI -->|Drawer confirm| Erasure
    Erasure -->|Wipe PII + VOID/AVAILABLE + scrub audit| DB_Cert
    Erasure -->|DELETE rows| DB_Triage
    Erasure -->|DELETE rows| DB_Del
    KEK -.-> DEK
    DEK -.-> DB_Triage
    BlindIdx -.-> DB_Cert
```

---

## 3. Data Classification Matrix

| Data Element | Classification | Where Stored | Current Protection | Target Production Best Practice |
|---|---|---|---|---|
| Vision screening answers, blood type, glasses flag, DOB, biological sex | **PHI (Medical)** | `triage_submissions` + `localStorage` draft | AES-256-GCM in browser; isolated table + RLS in Postgres; omitted from QR verification | **Envelope encryption** (DEK wrapped by Cloud KMS / Vault) + auto-purge after physical issuance |
| Full name, Cédula, email, home address, WhatsApp | **PII (Identity / Contact)** | `certificates`, `home_exam_deliveries`, `localStorage` cache | AES-256-GCM in browser; masked cédula in `verify_certificate_pass`; RLS owner-only read | Envelope-encrypted columns + `HMAC-SHA256` blind index for cédula lookups |
| `pass_token`, `pickup_code`, `pickup_hash` | **Credential / Bearer Secret** | `certificates` + `localStorage` cache | `pickup_hash` hashed via HMAC; `pickup_code` omitted after claim & from public verify | Same + short TTL (`30` days) + instant `VOID` on user deletion |
| Google OAuth / Supabase JWT (`access_token`) | **Session Credential** | Browser memory + `localStorage` (`sb_access_token`) | Short-lived JWT validated server-side via `/auth/v1/user` | Move to `HttpOnly; Secure; SameSite=Lax` session cookie or Firebase Auth IndexedDB session |

---

## 4. Best Practices Checklist (Before Production Launch)

1. **Separate Authentication from Encryption:**
   - Use Google Sign-In / Firebase Auth / Supabase Auth strictly for **identity (`uid`) and authorization (`RLS` / security rules)**.
   - Use a server-side **KMS Key Encryption Key (KEK)** (e.g., Google Cloud KMS or Supabase Vault/`pgsodium`) to wrap per-user **Data Encryption Keys (DEKs)** for PHI/PII columns.
2. **Envelope Encryption Pattern (When Moving to Production / Firebase):**
   - Generate a random 256-bit `DEK` per user (or per medical submission).
   - Encrypt `answers_json`, `date_of_birth`, `holder_cedula`, `address`, and `whatsapp_number` inside your backend Cloud Function / server API using `AES-256-GCM` before writing to Firestore/Postgres.
   - Wrap (`encrypt`) the `DEK` using Cloud KMS and store `wrapped_dek` alongside the ciphertext — Cloud KMS never exports the `KEK`, so a database dump alone reveals zero readable PHI.
3. **Data Minimization & Retention:**
   - Once a physical certificate is claimed (`PHYSICAL_CLAIMED`) or expired, purge raw `triage_submissions` and `home_exam_deliveries` on a fixed retention schedule (e.g., 30–90 days) via a scheduled job.
   - Never log `holder_full_name`, `holder_cedula`, `whatsapp_number`, or `answers_json` in application logs or audit tables.
4. **Right to Erasure (Implemented Today):**
   - Users can delete an individual certificate using its delete icon in the certificate list, or wipe all records (**"Eliminar todos mis datos"**) from the navigation drawer.
   - Server RPCs delete `triage_submissions`, `home_exam_deliveries`, and `certificate_idempotency_keys`, scrub `buyer_user_id` & `payment_intent_id` from `certificate_audit_log`, return unpaid `RESERVED` inventory to `AVAILABLE`, and mark issued certificates `VOID` while blanking all PII.
   - Client wiper clears `localStorage` and deletes the IndexedDB `medicina_crypto_v1` key (cryptographic erasure).
5. **Production Auth Hardening:**
   - Replace implicit URL-hash `#access_token=...` OAuth flow with **PKCE (`Authorization Code + PKCE`)** or **Firebase Auth** so tokens never appear in browser history or URL fragments.
