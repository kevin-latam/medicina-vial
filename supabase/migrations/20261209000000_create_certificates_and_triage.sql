-- Digital Temporary Medical Vial Certificates & Triage Submissions
-- Inventory A1..A1000 with numeric serial_index ordering, 2-stage post-payment lifecycle
-- (ACTIVE_TEMP -> PHYSICAL_CLAIMED), RLS isolation, and idempotent security-definer RPCs.

create table if not exists public.certificates (
  cert_id uuid primary key default gen_random_uuid(),
  serial_num text not null unique,
  serial_index integer not null unique,
  pickup_hash text unique,
  status text not null default 'AVAILABLE'
    check (status in ('AVAILABLE', 'RESERVED', 'ACTIVE_TEMP', 'PHYSICAL_CLAIMED', 'VOID', 'EXPIRED')),
  buyer_user_id uuid references auth.users(id) on delete set null,
  buyer_email text,
  lock_expires_at timestamptz,
  issued_at timestamptz,
  entitlement_expires_at timestamptz,
  physical_claimed_at timestamptz,
  claimed_by_staff_id text,
  payment_intent_id text unique,
  pass_token text,
  office_address text not null default 'Oficina Medicina Vial · Av. Principal 120, Planta Baja',
  pickup_instructions text not null default 'Presenta este código en ventanilla con tu documento de identidad para retirar tu certificado físico asignado.',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists certificates_status_serial_idx
  on public.certificates (status, serial_index);

create index if not exists certificates_buyer_status_idx
  on public.certificates (buyer_user_id, status);

-- Separate triage table so medical/triage data never leaks into street-verification passes.
create table if not exists public.triage_submissions (
  triage_id uuid primary key default gen_random_uuid(),
  cert_id uuid not null references public.certificates(cert_id) on delete cascade,
  buyer_user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  date_of_birth date not null,
  biological_sex text not null check (biological_sex in ('FEMALE', 'MALE')),
  answers_json jsonb not null default '{}'::jsonb,
  rules_version text not null default 'v1-mock',
  created_at timestamptz not null default now()
);

create table if not exists public.certificate_idempotency_keys (
  idempotency_key text primary key,
  operation text not null,
  buyer_user_id uuid,
  response_json jsonb not null,
  created_at timestamptz not null default now()
);

-- Seed pre-printed physical inventory A1..A1000 (idempotent).
insert into public.certificates (serial_num, serial_index, status)
select 'A' || i::text, i, 'AVAILABLE'
from generate_series(1, 1000) as s(i)
on conflict (serial_index) do nothing;

-- Scoped view: explicitly omits serial_num and pickup_hash.
create or replace view public.user_certificates_view
with (security_invoker = true) as
select
  c.cert_id,
  c.status,
  (extract(epoch from c.issued_at) * 1000)::bigint as issued_at_epoch_ms,
  (extract(epoch from c.entitlement_expires_at) * 1000)::bigint as entitlement_expires_at_epoch_ms,
  (extract(epoch from c.physical_claimed_at) * 1000)::bigint as physical_claimed_at_epoch_ms,
  c.office_address,
  c.pickup_instructions,
  null::text as pickup_code,
  case
    when c.status in ('ACTIVE_TEMP', 'PHYSICAL_CLAIMED') then c.pass_token
    else null
  end as pass_token
from public.certificates c
where c.buyer_user_id = auth.uid()
  and c.status in ('ACTIVE_TEMP', 'PHYSICAL_CLAIMED');

alter table public.certificates enable row level security;
alter table public.triage_submissions enable row level security;
alter table public.certificate_idempotency_keys enable row level security;

drop policy if exists "Users can read own owned certificates" on public.certificates;
create policy "Users can read own owned certificates"
on public.certificates
for select
to authenticated
using (
  buyer_user_id = auth.uid()
  and status in ('ACTIVE_TEMP', 'PHYSICAL_CLAIMED')
);

drop policy if exists "Users can read own triage submissions" on public.triage_submissions;
create policy "Users can read own triage submissions"
on public.triage_submissions
for select
to authenticated
using (buyer_user_id = auth.uid());

-- RPC: reserve next AVAILABLE serial atomically using numeric serial_index + FOR UPDATE SKIP LOCKED.
create or replace function public.reserve_certificate(
  p_date_of_birth date,
  p_biological_sex text,
  p_answers jsonb default '{}'::jsonb,
  p_idempotency_key text default null
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_user_id uuid := auth.uid();
  v_existing jsonb;
  v_cert_id uuid;
  v_lock_expires timestamptz := now() + interval '15 minutes';
  v_payment_intent_id text;
  v_result jsonb;
begin
  if v_user_id is null then
    raise exception 'Authentication required';
  end if;

  if p_idempotency_key is not null then
    select response_json into v_existing
      from public.certificate_idempotency_keys
     where idempotency_key = p_idempotency_key
       and operation = 'reserve'
       and buyer_user_id = v_user_id;
    if v_existing is not null then
      return v_existing;
    end if;
  end if;

  v_payment_intent_id := 'pi_' || replace(gen_random_uuid()::text, '-', '');

  update public.certificates
     set status = 'RESERVED',
         buyer_user_id = v_user_id,
         lock_expires_at = v_lock_expires,
         payment_intent_id = v_payment_intent_id,
         updated_at = now()
   where cert_id = (
     select cert_id
       from public.certificates
      where status = 'AVAILABLE'
      order by serial_index asc
      for update skip locked
      limit 1
   )
  returning cert_id into v_cert_id;

  if v_cert_id is null then
    raise exception 'No available certificates in inventory';
  end if;

  insert into public.triage_submissions (
    cert_id, buyer_user_id, date_of_birth, biological_sex, answers_json
  ) values (
    v_cert_id, v_user_id, p_date_of_birth, p_biological_sex, coalesce(p_answers, '{}'::jsonb)
  );

  v_result := jsonb_build_object(
    'cert_id', v_cert_id,
    'payment_intent_id', v_payment_intent_id,
    'lock_expires_at_epoch_ms', (extract(epoch from v_lock_expires) * 1000)::bigint
  );

  if p_idempotency_key is not null then
    insert into public.certificate_idempotency_keys (
      idempotency_key, operation, buyer_user_id, response_json
    ) values (
      p_idempotency_key, 'reserve', v_user_id, v_result
    ) on conflict (idempotency_key) do nothing;
  end if;

  return v_result;
end;
$$;

-- RPC: server-only payment confirmation (RESERVED -> ACTIVE_TEMP).
-- Revoked from authenticated/anon so clients can never forge payment success.
create or replace function public.confirm_certificate(
  p_cert_id uuid,
  p_payment_intent_id text,
  p_pickup_hash text,
  p_pass_token text,
  p_ttl_months integer default 12
)
returns boolean
language plpgsql
security definer
set search_path = public
as $$
declare
  v_updated integer;
begin
  update public.certificates
     set status = 'ACTIVE_TEMP',
         issued_at = now(),
         pickup_hash = p_pickup_hash,
         pass_token = p_pass_token,
         entitlement_expires_at = now() + make_interval(months => greatest(1, least(12, p_ttl_months))),
         updated_at = now()
   where cert_id = p_cert_id
     and payment_intent_id = p_payment_intent_id
     and status = 'RESERVED';

  get diagnostics v_updated = row_count;
  if v_updated > 0 then
    return true;
  end if;

  -- Idempotent no-op if already confirmed for the same payment_intent_id.
  return exists (
    select 1
      from public.certificates
     where cert_id = p_cert_id
       and payment_intent_id = p_payment_intent_id
       and status in ('ACTIVE_TEMP', 'PHYSICAL_CLAIMED')
  );
end;
$$;

revoke execute on function public.confirm_certificate(uuid, text, text, text, integer) from public, anon, authenticated;

-- RPC: release an unpaid RESERVED lock back to AVAILABLE. Refuses if already ACTIVE_TEMP or PHYSICAL_CLAIMED.
create or replace function public.release_certificate(
  p_cert_id uuid,
  p_idempotency_key text default null
)
returns boolean
language plpgsql
security definer
set search_path = public
as $$
declare
  v_user_id uuid := auth.uid();
  v_updated integer;
begin
  if v_user_id is null then
    raise exception 'Authentication required';
  end if;

  update public.certificates
     set status = 'AVAILABLE',
         buyer_user_id = null,
         buyer_email = null,
         lock_expires_at = null,
         payment_intent_id = null,
         updated_at = now()
   where cert_id = p_cert_id
     and buyer_user_id = v_user_id
     and status = 'RESERVED';

  get diagnostics v_updated = row_count;
  return v_updated > 0;
end;
$$;

-- RPC: staff-only atomic physical reclamation at office desk (ACTIVE_TEMP -> PHYSICAL_CLAIMED).
create or replace function public.claim_physical_certificate(
  p_pickup_hash text,
  p_staff_id text
)
returns table (cert_id uuid, serial_num text, physical_claimed_at timestamptz)
language plpgsql
security definer
set search_path = public
as $$
begin
  return query
  update public.certificates c
     set status = 'PHYSICAL_CLAIMED',
         physical_claimed_at = now(),
         claimed_by_staff_id = p_staff_id,
         updated_at = now()
   where c.pickup_hash = p_pickup_hash
     and c.status = 'ACTIVE_TEMP'
     and now() < c.entitlement_expires_at
  returning c.cert_id, c.serial_num, c.physical_claimed_at;
end;
$$;

revoke execute on function public.claim_physical_certificate(text, text) from public, anon, authenticated;

-- Scheduled reaper: releases stale RESERVED locks whose 15-minute window expired.
create or replace function public.reap_expired_locks()
returns integer
language plpgsql
security definer
set search_path = public
as $$
declare
  v_released integer;
begin
  update public.certificates
     set status = 'AVAILABLE',
         buyer_user_id = null,
         buyer_email = null,
         lock_expires_at = null,
         payment_intent_id = null,
         updated_at = now()
   where status = 'RESERVED'
     and lock_expires_at < now();

  get diagnostics v_released = row_count;
  return v_released;
end;
$$;

revoke execute on function public.reap_expired_locks() from public, anon, authenticated;

-- Explicit least-privilege grants for PostgREST / Supabase roles.
revoke all on public.user_certificates_view from public, anon;
grant select on public.user_certificates_view to authenticated;

revoke execute on function public.reserve_certificate(date, text, jsonb, text) from public, anon;
grant execute on function public.reserve_certificate(date, text, jsonb, text) to authenticated;

revoke execute on function public.release_certificate(uuid, text) from public, anon;
grant execute on function public.release_certificate(uuid, text) to authenticated;

grant execute on function public.confirm_certificate(uuid, text, text, text, integer) to service_role;
grant execute on function public.claim_physical_certificate(text, text) to service_role;
grant execute on function public.reap_expired_locks() to service_role;
