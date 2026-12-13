#!/usr/bin/env python3
"""Apply Supabase migrations from supabase/migrations/*.sql using a local .env file.

Same convention as scripts/verify_supabase_invoices.sh: keys/host/password come from an
env file (default: .env at repo root), never from CLI args or source code.

Usage:
    python3 scripts/migrate_supabase.py              # dry run: show pending migrations
    python3 scripts/migrate_supabase.py --apply      # apply every pending migration
    python3 scripts/migrate_supabase.py --verify     # post-apply checks only
    python3 scripts/migrate_supabase.py --env path   # use a different env file

Env file keys (KEY=value or KEY="value"):
    POSTGRES_HOST, POSTGRES_USER, POSTGRES_PASSWORD, POSTGRES_DATABASE
    SUPABASE_PROJECT_REF, SUPABASE_ACCESS_TOKEN      (optional fallback when psql is not installed)
    SUPABASE_URL, NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY     (optional, for REST check)

Each migration runs in ONE transaction; a failure rolls it back and aborts the run.
Applied versions are recorded in supabase_migrations.schema_migrations (the same
schema the Supabase CLI uses), so re-running is safe and only pending files execute.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import urllib.error
import urllib.request
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
MIGRATIONS_DIR = REPO / "supabase" / "migrations"

LEDGER_DDL = """
create schema if not exists supabase_migrations;
create table if not exists supabase_migrations.schema_migrations (
    name text primary key,
    applied_at timestamptz not null default now()
);
"""


def load_env(path: Path) -> dict[str, str]:
    if not path.is_file():
        sys.exit(f"Missing environment file: {path}")
    env: dict[str, str] = {}
    for raw in path.read_text().splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        m = re.match(r'^([A-Za-z_][A-Za-z0-9_]*)\s*=\s*"?([^"]*)"?\s*$', line)
        if m:
            env[m.group(1)] = m.group(2)
    return env


def build_psql_env(env: dict[str, str]) -> dict[str, str]:
    """Prefer the pooler (IPv4-reachable) with a tenant-qualified user; fall back to direct."""
    ref = env.get("SUPABASE_PROJECT_REF", "")
    direct_host = env.get("POSTGRES_HOST", "")
    pooler_host = env.get("POSTGRES_POOLER_HOST", "").strip()
    user = env.get("POSTGRES_USER", "")

    candidates: list[tuple[str, str]] = []
    if pooler_host:
        if ref and user and "." not in user:
            candidates.append((pooler_host, f"{user}.{ref}"))
        if user:
            candidates.append((pooler_host, user))
    if direct_host and user:
        candidates.append((direct_host, user))
    if not candidates:
        sys.exit("No POSTGRES_HOST / POSTGRES_POOLER_HOST + POSTGRES_USER found in env file.")

    pg = dict(**{k: v for k, v in os.environ.items()})
    pg["PGPASSWORD"] = env.get("POSTGRES_PASSWORD", "")
    pg["PGDATABASE"] = env.get("POSTGRES_DATABASE", "postgres")
    pg["PGSSLMODE"] = "require"
    pg["PGCONNECT_TIMEOUT"] = "20"

    for host, pguser in candidates:
        probe = dict(pg, PGHOST=host, PGUSER=pguser)
        r = subprocess.run(
            ["psql", "-tAc", "select 1"],
            env=probe, capture_output=True, text=True, timeout=30,
        )
        if r.returncode == 0:
            print(f"connected (psql): host={host} user={pguser} db={pg['PGDATABASE']}")
            return probe

    sys.exit("Could not connect with any host/user combination:\n  "
             + "\n  ".join(f"{h} / {u}" for h, u in candidates))


def psql(pg: dict[str, str], *args: str, input_text: str | None = None) -> subprocess.CompletedProcess:
    return subprocess.run(
        ["psql", "-X", "-v", "ON_ERROR_STOP=1", *args],
        env=pg, capture_output=True, text=True, input=input_text, timeout=300,
    )


def mgmt_query(env: dict[str, str], sql_text: str) -> list[dict]:
    ref = env.get("SUPABASE_PROJECT_REF", "").strip()
    tok = env.get("SUPABASE_ACCESS_TOKEN", "").strip()
    if not ref or not tok:
        sys.exit("Neither `psql` nor SUPABASE_PROJECT_REF + SUPABASE_ACCESS_TOKEN are available.")
    req = urllib.request.Request(
        f"https://api.supabase.com/v1/projects/{ref}/database/query",
        data=json.dumps({"query": sql_text}).encode(),
        headers={
            "Authorization": f"Bearer {tok}",
            "Content-Type": "application/json",
            "User-Agent": "medicina-vial-migrate/1.0",
        },
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            body = resp.read().decode()
            return json.loads(body) if body.strip() else []
    except urllib.error.HTTPError as e:
        detail = e.read().decode(errors="replace")
        sys.exit(f"Supabase Management API HTTP {e.code}: {detail}")


def applied_set(pg: dict[str, str] | None, env: dict[str, str]) -> set[str]:
    if pg is not None:
        r = psql(pg, "-tAc", "select name from supabase_migrations.schema_migrations")
        if r.returncode != 0:
            return set()
        return {line.strip() for line in r.stdout.splitlines() if line.strip()}
    rows = mgmt_query(env, "select name from supabase_migrations.schema_migrations order by name;")
    return {str(row.get("name", "")).strip() for row in rows if row.get("name")}


def apply_migration(pg: dict[str, str] | None, env: dict[str, str], path: Path) -> None:
    if pg is not None:
        sql = LEDGER_DDL + f"\n\\echo applying {path.name}\n" + path.read_text()
        sql += f"\ninsert into supabase_migrations.schema_migrations (name) values ('{path.name}');\n"
        r = psql(pg, "--single-transaction", "-f", "-", input_text=sql)
        if r.returncode != 0:
            sys.exit(f"FAILED {path.name} (rolled back):\n{r.stderr}")
    else:
        sql = (
            "begin;\n"
            + LEDGER_DDL
            + "\n"
            + path.read_text()
            + f"\ninsert into supabase_migrations.schema_migrations (name) values ('{path.name}') on conflict (name) do nothing;\n"
            + "commit;"
        )
        mgmt_query(env, sql)
    print(f"applied: {path.name}")


def verify(pg: dict[str, str] | None, env: dict[str, str]) -> None:
    obj_sql = (
        "select 'tables=' || (select count(*) from pg_tables where schemaname='public')"
        " || ' views=' || (select count(*) from pg_views where schemaname='public')"
        " || ' fns=' || (select count(*) from pg_proc p join pg_namespace n on n.oid=p.pronamespace"
        "  where n.nspname='public' and p.prokind='f')"
        " || ' rls_on=' || (select count(*) from pg_class where relnamespace='public'::regnamespace and relrowsecurity) as summary"
    )
    mig_sql = "select name || ' @ ' || applied_at as entry from supabase_migrations.schema_migrations order by name"
    print("\n== objects ==")
    if pg is not None:
        r = psql(pg, "-tAc", obj_sql)
        print(r.stdout.strip() or r.stderr.strip())
        print("\n== migrations recorded ==")
        r = psql(pg, "-tAc", mig_sql)
        print(r.stdout.strip() or "(none)")
    else:
        rows = mgmt_query(env, obj_sql + ";")
        print(rows[0].get("summary", "") if rows else "")
        print("\n== migrations recorded ==")
        mrows = mgmt_query(env, mig_sql + ";")
        print("\n".join(row.get("entry", "") for row in mrows) or "(none)")

    url, key = env.get("SUPABASE_URL"), env.get("NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY")
    if url and key:
        if pg is not None:
            r = psql(pg, "-tAc", "select string_agg(tablename, ',') from pg_tables where schemaname='public'")
            existing = [t for t in r.stdout.replace(" ", "").split(",") if t]
        else:
            trows = mgmt_query(env, "select tablename from pg_tables where schemaname='public' order by tablename;")
            existing = [row["tablename"] for row in trows]
        probe = "service_pricing" if "service_pricing" in existing else (existing[0] if existing else "certificates")
        req = urllib.request.Request(
            f"{url.rstrip('/')}/rest/v1/{probe}?select=*&limit=1",
            headers={"apikey": key, "Authorization": f"Bearer {key}"},
        )
        try:
            with urllib.request.urlopen(req, timeout=15) as resp:
                print(f"\nREST: HTTP {resp.status} on /{probe} (anon key accepted)")
        except urllib.error.HTTPError as e:
            print(f"\nREST: HTTP {e.code} {e.reason} on /{probe}")
    else:
        print("\nREST: skipped (SUPABASE_URL or publishable key missing)")


def main() -> None:
    ap = argparse.ArgumentParser(description="Apply Supabase migrations from a local .env")
    ap.add_argument("--env", default=str(REPO / ".env"), help="env file (default: .env)")
    ap.add_argument("--apply", action="store_true", help="apply pending migrations (default: dry run)")
    ap.add_argument("--verify", action="store_true", help="run verification checks only")
    args = ap.parse_args()

    env = load_env(Path(args.env))
    use_psql = shutil.which("psql") is not None
    pg = build_psql_env(env) if use_psql else None
    if pg is None:
        print(f"connected (management API): project={env.get('SUPABASE_PROJECT_REF', '')}")

    if args.verify:
        verify(pg, env)
        return

    files = sorted(MIGRATIONS_DIR.glob("*.sql"))
    if not files:
        sys.exit(f"No *.sql migrations in {MIGRATIONS_DIR}")

    if pg is not None:
        psql(pg, "-c", LEDGER_DDL)
    else:
        mgmt_query(env, LEDGER_DDL)

    done = applied_set(pg, env)
    pending = [f for f in files if f.name not in done]

    print(f"\nmigrations: {len(files)} total, {len(done)} applied, {len(pending)} pending")
    for f in files:
        print(f"  [{'x' if f.name in done else ' '}] {f.name}")

    if not pending:
        print("\nNothing to do.")
    elif not args.apply:
        print("\nDry run — re-run with --apply to execute the pending migrations.")
    else:
        print()
        for f in pending:
            apply_migration(pg, env, f)
        verify(pg, env)


if __name__ == "__main__":
    main()
