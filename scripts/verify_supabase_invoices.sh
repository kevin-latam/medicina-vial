#!/usr/bin/env bash
set -euo pipefail

ENV_FILE="${1:-/home/blackbox/medicina-vial/docs/supabase_env.scp}"

if [[ ! -f "$ENV_FILE" ]]; then
  echo "Missing environment file: $ENV_FILE" >&2
  exit 1
fi

set -a
source "$ENV_FILE"
set +a

if [[ -z "${POSTGRES_URL_NON_POOLING:-}" ]]; then
  echo "POSTGRES_URL_NON_POOLING is missing in $ENV_FILE" >&2
  exit 1
fi

echo "== Table =="
psql "$POSTGRES_URL_NON_POOLING" -X -v ON_ERROR_STOP=1 -P pager=off <<'SQL'
select table_schema, table_name
from information_schema.tables
where table_schema = 'public'
  and table_name = 'invoices';
SQL

echo
echo "== RLS =="
psql "$POSTGRES_URL_NON_POOLING" -X -v ON_ERROR_STOP=1 -P pager=off <<'SQL'
select
  c.relname as table_name,
  c.relrowsecurity as rls_enabled,
  c.relforcerowsecurity as force_rls
from pg_class c
join pg_namespace n on n.oid = c.relnamespace
where n.nspname = 'public'
  and c.relname = 'invoices';
SQL

echo
echo "== Policies =="
psql "$POSTGRES_URL_NON_POOLING" -X -v ON_ERROR_STOP=1 -P pager=off <<'SQL'
select policyname, cmd, roles
from pg_policies
where schemaname = 'public'
  and tablename = 'invoices'
order by policyname;
SQL

echo
echo "== Columns =="
psql "$POSTGRES_URL_NON_POOLING" -X -v ON_ERROR_STOP=1 -P pager=off <<'SQL'
select column_name, data_type, is_nullable
from information_schema.columns
where table_schema = 'public'
  and table_name = 'invoices'
order by ordinal_position;
SQL

echo
echo "== Supabase REST (anonymous request) =="
if [[ -n "${NEXT_PUBLIC_SUPABASE_URL:-}" && -n "${NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY:-}" ]]; then
  HTTP_STATUS=$(curl --silent --show-error --output /tmp/medicina_supabase_invoices_response.json --write-out '%{http_code}' \
    -H "apikey: ${NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY}" \
    "${NEXT_PUBLIC_SUPABASE_URL%/}/rest/v1/invoices?select=invoice_number&limit=1")
  echo "HTTP $HTTP_STATUS"

  case "$HTTP_STATUS" in
    200) echo "REST access returned successfully; inspect policy visibility separately." ;;
    401|403) echo "Anonymous REST access is denied, as expected; use an authenticated JWT to test insert/select." ;;
    404) echo "Supabase REST could not find the invoices table or schema cache is stale." ;;
  esac
else
  echo "Skipped: NEXT_PUBLIC_SUPABASE_URL or NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY is missing."
fi
