# Supabase Operations Runbook (`medicina-vial`)

> Project ref: `wmntfmblhajxjaopniyz` · No Supabase CLI required (uses `psql` via Python + `curl`).
> Never commit `.env`, `*.scp`, or any API keys/tokens.

---

## 1. Required `.env` Variables (local only, gitignored)

```bash
SUPABASE_PROJECT_REF="wmntfmblhajxjaopniyz"
SUPABASE_URL="https://wmntfmblhajxjaopniyz.supabase.co"
NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY="sb_publishable_..."
POSTGRES_HOST="db.wmntfmblhajxjaopniyz.supabase.co"
POSTGRES_USER="postgres"
POSTGRES_PASSWORD="..."
POSTGRES_DATABASE="postgres"
SUPABASE_ACCESS_TOKEN="sbp_..."      # Account PAT (https://supabase.com/dashboard/account/tokens) — for Edge Function deploys & secrets
RESEND_API_KEY="re_..."              # Resend sending key for medicina.lat
```

---

## 2. Database Migrations (`supabase/migrations/*.sql`)

All schema changes live in `supabase/migrations/` with timestamped filenames (`YYYYMMDDHHMMSS_description.sql`). Applied migrations are recorded in `supabase_migrations.schema_migrations`, so re-running is safe and idempotent.

```bash
# 1. Dry run — list applied [x] and pending [ ] migrations without modifying the DB
python3 scripts/migrate_supabase.py

# 2. Apply all pending migrations (each file runs inside a single transaction; rolls back on error)
python3 scripts/migrate_supabase.py --apply

# 3. Verify live tables, views, RPCs, RLS, and REST health
python3 scripts/migrate_supabase.py --verify
```

### Creating a new migration
1. Add a new file `supabase/migrations/YYYYMMDDHHMMSS_my_change.sql`.
2. Never edit an already-applied migration file expecting `migrate_supabase.py` to re-run it — always create a new timestamped file.
3. Run `python3 scripts/migrate_supabase.py` (dry run), then `python3 scripts/migrate_supabase.py --apply`.

---

## 3. Updating Prices Remotely (`public.service_pricing`)

The app and Edge Function read live Bolívares (`Bs.`) prices from `public.service_pricing` (`code = 'base'` and `code = 'delivery'`). No app rebuild is needed when prices change.

- **Via Supabase Dashboard:** **Table Editor → `service_pricing`** → edit `amount_ves` for `base` or `delivery` → Save.
- **Via SQL Editor:**
  ```sql
  update public.service_pricing set amount_ves = 1500.00, updated_at = now() where code = 'base';
  update public.service_pricing set amount_ves = 1100.00, updated_at = now() where code = 'delivery';
  ```

---

## 4. Deploying / Updating the Edge Function (`index.ts`)

The server-authoritative payment & email Edge Function lives at:
`supabase/functions/certificate-payment-intent/index.ts`

After editing `index.ts`, deploy it with zero CLI using `curl`:

```bash
./scripts/deploy_edge_function.sh
```

What the script does:
1. Sources `.env` (`SUPABASE_ACCESS_TOKEN` + `SUPABASE_PROJECT_REF`).
2. Uploads `supabase/functions/certificate-payment-intent/index.ts` to `https://api.supabase.com/v1/projects/wmntfmblhajxjaopniyz/functions/deploy?slug=certificate-payment-intent` (`verify_jwt: false` at gateway so browser CORS `OPTIONS` passes; JWT is verified inside `index.ts` via `admin.auth.getUser(token)`).
3. Runs a live `OPTIONS` CORS preflight check (`HTTP/2 200` + `ok`).

### Updating Edge Function Secrets (`RESEND_API_KEY`, `RESEND_FROM`, etc.)

```bash
source .env && curl --fail-with-body -sS -X POST \
  "https://api.supabase.com/v1/projects/${SUPABASE_PROJECT_REF}/secrets" \
  -H "Authorization: Bearer ${SUPABASE_ACCESS_TOKEN}" \
  -H "Content-Type: application/json" \
  -d "[{\"name\":\"RESEND_API_KEY\",\"value\":\"${RESEND_API_KEY}\"}]"
```

Optional sender override (if sending from a verified subdomain like `mail.medicina.lat`):
```bash
source .env && curl --fail-with-body -sS -X POST \
  "https://api.supabase.com/v1/projects/${SUPABASE_PROJECT_REF}/secrets" \
  -H "Authorization: Bearer ${SUPABASE_ACCESS_TOKEN}" \
  -H "Content-Type: application/json" \
  -d '[{"name":"RESEND_FROM","value":"Medicina Vial <no-reply@mail.medicina.lat>"}]'
```

---

## 5. Flushing Test Data (Dev / Staging Only)

Resets all 1,000 `A1–A1000` rows back to `AVAILABLE` and clears test triage/delivery/idempotency records while keeping schema, RPCs, and `service_pricing` intact:

```sql
truncate table public.home_exam_deliveries, public.triage_submissions, public.certificate_idempotency_keys;

update public.certificates
   set status = 'AVAILABLE',
       buyer_user_id = null,
       buyer_email = null,
       holder_full_name = '',
       holder_cedula = '',
       lock_expires_at = null,
       issued_at = null,
       entitlement_expires_at = null,
       physical_claimed_at = null,
       claimed_by_staff_id = null,
       payment_intent_id = null,
       pickup_hash = null,
       pass_token = null,
       updated_at = now();
```

---

## 6. Quick Live Health Checks

```bash
# 1. Verify Google OAuth enabled
source .env && curl -s -H "apikey: $NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY" \
  "$SUPABASE_URL/auth/v1/settings" | python3 -m json.tool | grep -E '"(google|email)"'

# 2. Verify live Bolívares prices
source .env && curl -s -H "apikey: $NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY" \
  "$SUPABASE_URL/rest/v1/service_pricing?select=code,amount_ves" && echo

# 3. Verify public QR verification RPC
source .env && curl -s -X POST "$SUPABASE_URL/rest/v1/rpc/verify_certificate_pass" \
  -H "apikey: $NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY" \
  -H "Content-Type: application/json" \
  -d '{"p_pass_token":"v1.test:0.bad"}' && echo
```
