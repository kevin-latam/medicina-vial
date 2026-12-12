#!/usr/bin/env bash
# Deploy the certificate-payment-intent Edge Function using curl only (no Supabase CLI).
# Requires SUPABASE_ACCESS_TOKEN (Personal Access Token from https://supabase.com/dashboard/account/tokens).
set -euo pipefail

if [[ -f ".env" ]]; then
  set -a
  # shellcheck disable=SC1091
  source ".env"
  set +a
fi

PROJECT_REF="${SUPABASE_PROJECT_REF:-wmntfmblhajxjaopniyz}"
SLUG="certificate-payment-intent"
FUNC_FILE="supabase/functions/${SLUG}/index.ts"

if [[ -z "${SUPABASE_ACCESS_TOKEN:-}" || "${SUPABASE_ACCESS_TOKEN}" == "sbp_..." ]]; then
  echo "Error: add a real SUPABASE_ACCESS_TOKEN (starts with sbp_, from https://supabase.com/dashboard/account/tokens) to .env or export it." >&2
  exit 1
fi

if [[ ! -f "$FUNC_FILE" ]]; then
  echo "Error: missing $FUNC_FILE" >&2
  exit 1
fi

echo "== Deploying ${SLUG} to ${PROJECT_REF} =="
curl --fail-with-body -sS -X POST \
  "https://api.supabase.com/v1/projects/${PROJECT_REF}/functions/deploy?slug=${SLUG}" \
  -H "Authorization: Bearer ${SUPABASE_ACCESS_TOKEN}" \
  -F "metadata={\"entrypoint_path\":\"index.ts\",\"name\":\"${SLUG}\",\"verify_jwt\":${VERIFY_JWT:-true}};type=application/json" \
  -F "file=@${FUNC_FILE};filename=index.ts;type=application/typescript"

echo
echo "== Verifying CORS preflight =="
curl -i -sS -X OPTIONS \
  "https://${PROJECT_REF}.supabase.co/functions/v1/${SLUG}" \
  -H "Origin: http://localhost:8080" \
  -H "Access-Control-Request-Method: POST" \
  -H "Access-Control-Request-Headers: authorization, apikey, content-type, idempotency-key"
echo
