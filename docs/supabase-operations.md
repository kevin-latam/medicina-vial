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
RESEND_API_KEY="re_..."              # Resend sending key (send-only is enough for SMTP + HTTP)
```

The Resend key must belong to the account that owns the **verified sending domain**
`mail.medicina.lat`. The apex `medicina.lat` is *not* in Resend on purpose: its MX points at
`privateemail.com` for receiving, and adding it to Resend would create a second SPF record and
hurt deliverability. Sending and receiving therefore use different domains.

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

## 4b. Auth Confirmation Email (GoTrue SMTP → Resend)

Registration confirmation mail is sent by **GoTrue**, not by the Edge Function. GoTrue has its
own mailer, and left on Supabase's built-in provider it is not a production mail service: it
allows only **2 emails per hour** (`rate_limit_email_sent = 2`) and only delivers to project
team members, so a confirmation sent to a real user is silently dropped.

GoTrue is therefore configured to use **Resend over SMTP**, which is the same provider the Edge
Function already uses for certificate mail. One key, one domain, one provider.

| Setting | Value |
|---|---|
| `smtp_host` | `smtp.resend.com` |
| `smtp_port` | `587` |
| `smtp_user` | `resend` |
| `smtp_pass` | value of `RESEND_API_KEY` |
| `smtp_admin_email` | `no-reply@mail.medicina.lat` |
| `smtp_sender_name` | `Medicina Vial` |
| `mailer_autoconfirm` | `false` (confirmation is required) |
| `rate_limit_email_sent` | `30` |

```bash
# Inspect
curl -s -H "Authorization: Bearer $SUPABASE_ACCESS_TOKEN" \
  "https://api.supabase.com/v1/projects/$SUPABASE_PROJECT_REF/config/auth" \
  | python3 -c 'import json,sys; c=json.load(sys.stdin); print(c["smtp_host"], c["smtp_port"], c["smtp_admin_email"], c["rate_limit_email_sent"])'

# Apply
curl -s -X PATCH -H "Authorization: Bearer $SUPABASE_ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  -d "{\"smtp_host\":\"smtp.resend.com\",\"smtp_port\":\"587\",\"smtp_user\":\"resend\",\"smtp_pass\":\"$RESEND_API_KEY\",\"smtp_admin_email\":\"no-reply@mail.medicina.lat\",\"smtp_sender_name\":\"Medicina Vial\",\"mailer_autoconfirm\":false,\"rate_limit_email_sent\":30}" \
  "https://api.supabase.com/v1/projects/$SUPABASE_PROJECT_REF/config/auth"
```

Two traps, both hit while setting this up:

- **`smtp_admin_email` must be on a verified Resend domain.** Using `soporte@medicina.lat` fails
  with `550 The medicina.lat domain is not verified`, which GoTrue surfaces as an opaque
  `500 Error sending confirmation email`. `no-reply@mail.medicina.lat` is on the verified domain.
- **`smtp_port` is a string and `smtp_max_frequency` is a number.** The API rejects the opposite
  types with `Invalid input: expected string, received number`.

**`mailer_autoconfirm = false` requires working SMTP.** With it on and no mailer, signup is
accepted, the confirmation mail is never delivered, and the user is stranded on the confirmation
screen. Verify with a real signup before shipping:

```bash
curl -s -X POST "$SUPABASE_URL/auth/v1/signup" \
  -H "apikey: $NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY" -H "Content-Type: application/json" \
  -d '{"email":"<throwaway>@example.com","password":"..."}'
```

Then confirm `auth.users.confirmation_sent_at` is set for that user and delete the probe.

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
