# Migration Guide: Supabase -> Firebase (`medicina-vial`)

This guide maps every Supabase component currently in `medicina-vial` to its Firebase / Google Cloud equivalent so you can cleanly remove Supabase when moving to production.

---

## 1. Component Mapping Overview

| Current (Supabase) | Target (Firebase / Google Cloud) | Notes |
|---|---|---|
| Supabase Auth (Google OAuth + Email/Password) | **Firebase Authentication** | Built-in Google Sign-In + Email/Password; no custom OAuth hash parsing |
| Postgres `certificates` (`A1..A1000` inventory) | **Cloud Firestore** `certificates/{certId}` | Atomic reservation & claim via `runTransaction()` |
| Postgres `triage_submissions` | **Cloud Firestore** `triage_submissions/{triageId}` | Locked down to backend Admin SDK + owner read (or Cloud Function only) |
| Postgres `home_exam_deliveries` | **Cloud Firestore** `home_exam_deliveries/{deliveryId}` | Created/verified in Cloud Function |
| Postgres `certificate_idempotency_keys` | **Cloud Firestore** `idempotency_keys/{uid}_{op}_{key}` | Checked inside `runTransaction()` |
| Postgres `service_pricing` | **Cloud Firestore** `config/service_pricing` | Public read, admin-only write |
| Postgres RPCs (`reserve_certificate`, `delete_*`, `verify_certificate_pass`) | **HTTPS Callable / HTTP Cloud Functions v2 (TypeScript)** | Enforces business rules, KMS envelope encryption, and Resend email |
| `pg_cron` (`reap_expired_locks`) | **Cloud Scheduler + Scheduled Function v2** | Runs every 5 minutes (`every 5 minutes`) |
| Edge Function `certificate-payment-intent` | **Cloud Function v2** `certificatePaymentIntent` | Uses `defineSecret(...)` for `RESEND_API_KEY`, `PASS_SIGNING_SECRET`, `PICKUP_HMAC_SECRET` |

---

## 2. Step-by-Step Migration Plan

### Phase 1: Firebase Project & Auth
1. Create a Firebase project (e.g. `medicina-vial-prod`) and enable **Firebase Authentication**:
   - Enable **Google** provider using your existing Google OAuth Web Client ID/Secret (update authorized redirect URI in Google Cloud Console to `https://<project-id>.firebaseapp.com/__/auth/handler`).
   - Enable **Email/Password** provider if needed.
2. Replace `SupabaseAuthRepository` in `shared/` with `FirebaseAuthRepository`:
   - On **WasmJS**: bridge `firebase/auth` JS SDK (`signInWithPopup` / `signInWithRedirect` + `getIdToken()`) or call the Firebase Auth REST Identity Toolkit endpoints (`identitytoolkit.googleapis.com/v1/accounts:*`) for email/password + Google OAuth credential exchange.
   - Pass the Firebase ID Token (`Authorization: Bearer <idToken>`) to Cloud Functions; verify it server-side with `getAuth().verifyIdToken(token)`.

### Phase 2: Firestore Collections & Security Rules
Create Firestore collections matching the existing domain boundaries:

- `certificates/{certId}` (seeded with `A1`..`A1000`, `serialIndex: 1..1000`, `status: "AVAILABLE"`).
- `triage_submissions/{triageId}` (never directly writable by client; created by `reserveCertificate` Cloud Function).
- `home_exam_deliveries/{deliveryId}` (never directly writable by client).
- `config/service_pricing` (`baseAmountVes`, `deliveryAmountVes`, `deliveryAmountUsd`).

Example `firestore.rules` (strict least privilege):

```javascript
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /config/service_pricing {
      allow read: if true;
      allow write: if false; // Admin / Console only
    }

    match /certificates/{certId} {
      // Users can only read their own issued/claimed certificates.
      allow read: if request.auth != null
        && resource.data.buyerUserId == request.auth.uid
        && resource.data.status in ['ACTIVE_TEMP', 'PHYSICAL_CLAIMED'];
      allow write: if false; // All state transitions go through Cloud Functions
    }

    match /home_exam_deliveries/{deliveryId} {
      allow read: if request.auth != null
        && resource.data.buyerUserId == request.auth.uid;
      allow write: if false;
    }

    match /triage_submissions/{docId} {
      allow read, write: if false; // Backend-only (PHI isolation)
    }

    match /{document=**} {
      allow read, write: if false;
    }
  }
}
```

### Phase 3: Port RPCs & Edge Function to Cloud Functions v2
Port `supabase/migrations/*.sql` + `supabase/functions/certificate-payment-intent/index.ts` into a `functions/` TypeScript package (`firebase-functions/v2`):

1. **`reserveCertificate`**:
   - Verifies Firebase ID token (`auth.verifyIdToken`).
   - Validates age >= 18, cédula format, and grades `1..5` (port `ValidateTriageRulesUseCase` parity).
   - Inside `db.runTransaction(async (tx) => { ... })`:
     - Checks `idempotency_keys/{uid}_reserve_{key}`.
     - Checks if user already holds an unexpired `RESERVED` doc.
     - Queries `certificates.where("status", "==", "AVAILABLE").orderBy("serialIndex", "asc").limit(1)`.
     - Updates doc to `RESERVED` + writes `triage_submissions` doc (optionally encrypting PHI fields with Google Cloud KMS envelope encryption).
2. **`confirmPayment` (webhook + optional dev simulation)**:
   - Verifies payment provider HMAC signature (`x-webhook-signature`), mints `pickupCode`, `pickupHash`, and HMAC-signed `passToken` (`v1.<certId>:<expMs>.<sig>`), updates status to `ACTIVE_TEMP`, and dispatches email via **Resend**.
3. **`releaseCertificate` & scheduled `reapExpiredLocks`**:
   - Resets unpaid expired `RESERVED` docs back to `AVAILABLE` and wipes holder PII.
4. **`verifyCertificatePass`**:
   - Public HTTPS function verifying HMAC `passToken` and returning masked cédula (`•••••6789`) without any medical/triage data.
5. **`deleteUserCertificate` & `deleteAllUserData`**:
   - Deletes user `triage_submissions`, `home_exam_deliveries`, `idempotency_keys`; voids `ACTIVE_TEMP`/`PHYSICAL_CLAIMED` certificates (or frees `RESERVED` back to `AVAILABLE`) and optionally calls `getAuth().deleteUser(uid)` for full account removal.

### Phase 4: KMP Client Changes (`shared/`)
1. Keep domain models (`CertificateModels.kt`, `VisionExam.kt`, `TriageDraft.kt`), use cases, ViewModels, and UI screens **100% unchanged**!
2. Add `FirebaseAuthRepository : AuthRepository` and `FirebaseCertificateRepository : CertificateRepository` calling your Cloud Functions base URL (`https://us-central1-<project>.cloudfunctions.net/...`) and Firestore REST/Functions endpoints via Ktor.
3. Update `AppModule.kt` to bind `FirebaseAuthRepository` and `FirebaseCertificateRepository` instead of Supabase implementations, then remove `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY`, `supabase/`, and `scripts/migrate_supabase.py`.

### Phase 5: Data Cutover & Cleanup
- Export `service_pricing` and any active non-demo `certificates` if needed (for dev, simply re-seed `A1..A1000` in Firestore).
- Rotate `RESEND_API_KEY` and Google OAuth credentials in Secret Manager (`firebase functions:secrets:set`).
- Keep WebCrypto AES-256-GCM browser `localStorage` encryption active on the client!
