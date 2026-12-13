# Google Free-Tier Hosting & Replacing Vercel (`medicina.lat`)

## Should you remove Vercel too?

**Yes — if you are already migrating the backend to Firebase/Google, removing Vercel is recommended.**

Right now, Vercel is **only** serving static Kotlin/Wasm files (`composeApp/build/dist/wasmJs/productionExecutable`) with two configuration rules in `vercel.json`:
1. SPA fallback rewrite (`/* -> /index.html`).
2. `Cross-Origin-Opener-Policy` + `Cross-Origin-Embedder-Policy` HTTP headers required for Kotlin/Wasm (`Skiko` / `SharedArrayBuffer`).

**Firebase Hosting** natively supports both SPA rewrites and custom `COOP`/`COEP` headers on its **$0 Spark free tier**, includes free managed SSL for your custom domain (`medicina.lat`), keeps your frontend + auth + database + functions under **one vendor (Google)**, and eliminates managing separate `VERCEL_TOKEN` / `VERCEL_ORG_ID` / `VERCEL_PROJECT_ID` secrets.

> **Important COOP note for Google Sign-In popups:**
> Use `Cross-Origin-Opener-Policy: same-origin-allow-popups` (instead of `same-origin`) when using popup-based Google Sign-In so OAuth popups stay allowed while keeping Wasm happy. (Test Wasm threads/Skiko if `SharedArrayBuffer` requires `same-origin`, in which case use `signInWithRedirect` + `same-origin`, just like `AuthBrowser.wasmJs.kt` already uses redirect flow!).

---

## $0 Google Cloud / Firebase Free Architecture

| Layer | Google Service | Free Tier Quotas (Always Free / Spark) | Cost |
|---|---|---|---|
| **Static Web Hosting (Wasm SPA + SSL + CDN)** | **Firebase Hosting** | 10 GB storage, 360 MB/day (~10 GB/month) transfer, custom domain + free TLS | **$0** |
| **Authentication (Google OAuth + Email)** | **Firebase Auth** | 50,000 Monthly Active Users (MAU) free on Spark/Blaze | **$0** |
| **Database** | **Cloud Firestore** | 1 GiB storage, 50,000 reads/day, 20,000 writes/day, 20,000 deletes/day | **$0** |
| **DNS + Extra Edge Caching (Optional)** | **Cloudflare Free DNS** | Unlimited DNS + CDN caching of static `.wasm` / `.js` assets (saves Firebase Hosting egress!) | **$0** |
| **Backend Logic (Payment webhooks, Pass signing, Resend)** | **Cloud Functions v2 / Cloud Run** | Cloud Run free tier: 2M requests/mo, 360k GB-sec, 180k vCPU-sec | **$0** (note: requires Blaze card-on-file for external outbound HTTP like Resend, with **$0** budget alerts & max-instances cap) |

> **Spark vs. Blaze billing caveat (important!):**
> On Firebase's pure no-card **Spark** plan, Cloud Functions cannot make outbound network requests to external non-Google APIs like `api.resend.com`.
> - Option A (strictly $0, no card): Send confirmation emails from **Cloud Run / Apps Script / Gmail API** or keep Supabase Edge Function / Vercel serverless until ready for Blaze.
> - Option B (Blaze plan with billing cap = **$0 in practice**): Attach a billing account with a **$1/month budget alert** and `--max-instances=2`; your normal dev & low-traffic production usage fits inside the Always Free monthly quotas (`2M` invocations / `50k` Firestore reads/day / `50k` MAUs).

---

## Drop-in `firebase.json` Replacement for `vercel.json`

When you are ready to remove `vercel.json` and `.github/workflows/deploy-vercel.yml`, create `firebase.json` at the repo root:

```json
{
  "hosting": {
    "public": "composeApp/build/dist/wasmJs/productionExecutable",
    "ignore": [
      "firebase.json",
      "**/.*",
      "**/node_modules/**"
    ],
    "headers": [
      {
        "source": "**",
        "headers": [
          { "key": "Cross-Origin-Opener-Policy", "value": "same-origin" },
          { "key": "Cross-Origin-Embedder-Policy", "value": "require-corp" }
        ]
      },
      {
        "source": "**/*.@(wasm|js|mjs|ttf|png)",
        "headers": [
          { "key": "Cache-Control", "value": "public, max-age=31536000, immutable" }
        ]
      }
    ],
    "rewrites": [
      {
        "source": "**",
        "destination": "/index.html"
      }
    ]
  }
}
```

### Deploy via GitHub Actions (replacing `deploy-vercel.yml`)
1. Build Wasm production bundle:
   ```bash
   ./gradlew :composeApp:wasmJsBrowserDistribution --no-daemon
   ```
2. Deploy with Firebase Hosting GitHub Action (`FirebaseExtended/action-hosting-deploy@v0`) using a `FIREBASE_SERVICE_ACCOUNT` repository secret.
3. Point `medicina.lat` DNS A/TXT records in your DNS provider (e.g., Cloudflare Free) to Firebase Hosting's provided IPs.
