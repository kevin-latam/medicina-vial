-- Security review hardening migration (addresses C2, H1, H2, H3, H4, H5, M1, M3, M5, M6, audit & pickup window).
-- Additive migration; does not alter historical migration files.

-- 1. H1: Revoke direct table access on public.certificates from client roles and expose only scoped columns
-- via owner-filtered user_certificates_view (definer privileges, auth.uid() predicate).
revoke all on public.certificates from public, anon, authenticated;

drop view if exists public.user_certificates_view;
create view public.user_certificates_view as
select
  c.cert_id,
  c.status,
  c.holder_full_name,
  c.holder_cedula,
  c.certificate_grade,
  (extract(epoch from c.issued_at) * 1000)::bigint as issued_at_epoch_ms,
  (extract(epoch from c.entitlement_expires_at) * 1000)::bigint as entitlement_expires_at_epoch_ms,
  (extract(epoch from c.physical_claimed_at) * 1000)::bigint as physical_claimed_at_epoch_ms,
  c.office_address,
  c.pickup_instructions,
  case
    when c.status = 'ACTIVE_TEMP' then c.pickup_code
    else null
  end as pickup_code,
  case
    when c.status in ('ACTIVE_TEMP', 'PHYSICAL_CLAIMED') then c.pass_token
    else null
  end as pass_token
from public.certificates c
where c.buyer_user_id = auth.uid()
  and c.status in ('ACTIVE_TEMP', 'PHYSICAL_CLAIMED');

revoke all on public.user_certificates_view from public, anon;
grant select on public.user_certificates_view to authenticated;

-- 2. M5: Unique partial index on pass_token to avoid sequential scans during public verification.
create unique index if not exists certificates_pass_token_uidx
  on public.certificates (pass_token)
  where pass_token is not null;

-- 3. Separate 20-day physical pickup deadline column & enrich certificate_audit_log with staff/actor columns.
alter table public.certificates
  add column if not exists pickup_expires_at timestamptz;

update public.certificates
   set pickup_expires_at = issued_at + interval '20 days'
 where issued_at is not null
   and pickup_expires_at is null;

alter table public.certificate_audit_log
  add column if not exists claimed_by_staff_id text,
  add column if not exists actor_user_id uuid;

create or replace function public.log_certificate_status_change()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  if new.status is distinct from old.status then
    insert into public.certificate_audit_log (
      cert_id,
      old_status,
      new_status,
      buyer_user_id,
      payment_intent_id,
      claimed_by_staff_id,
      actor_user_id
    ) values (
      new.cert_id,
      old.status,
      new.status,
      coalesce(new.buyer_user_id, old.buyer_user_id),
      coalesce(new.payment_intent_id, old.payment_intent_id),
      new.claimed_by_staff_id,
      auth.uid()
    );
  end if;
  return new;
end;
$$;

-- 4. M6: Scope certificate_idempotency_keys primary key to (buyer_user_id, operation, idempotency_key)
-- so distinct users cannot collide on keys, and add index + daily TTL cleanup when pg_cron is enabled.
delete from public.certificate_idempotency_keys
 where buyer_user_id is null;

alter table public.certificate_idempotency_keys
  alter column buyer_user_id set not null;

do $$
declare
  v_pk_name text;
begin
  select conname into v_pk_name
    from pg_constraint
   where conrelid = 'public.certificate_idempotency_keys'::regclass
     and contype = 'p';
  if v_pk_name is not null then
    execute format('alter table public.certificate_idempotency_keys drop constraint %I', v_pk_name);
  end if;
end;
$$;

alter table public.certificate_idempotency_keys
  add primary key (buyer_user_id, operation, idempotency_key);

create index if not exists certificate_idempotency_created_idx
  on public.certificate_idempotency_keys (created_at);

do $$
begin
  if exists (select 1 from pg_namespace where nspname = 'cron') then
    perform cron.unschedule(jobid)
      from cron.job
     where jobname = 'prune-certificate-idempotency-keys';

    perform cron.schedule(
      'prune-certificate-idempotency-keys',
      '0 3 * * *',
      $job$delete from public.certificate_idempotency_keys where created_at < now() - interval '7 days';$job$
    );
  end if;
end;
$$;

-- NOTE: certificates.holder_full_name / holder_cedula are `not null default ''`
-- (see 20261209050000_holder_name_and_cedula.sql), so the PII wipe below assigns the empty
-- string instead of NULL: NULL would raise a not-null violation and abort the release / reap.
-- 5. H4 & M6: Server-side identity & triage validation, safe grade cast, and graceful active-lock reuse.
create or replace function public.reserve_certificate(
  p_full_name text,
  p_cedula text,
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
  v_full_name text := regexp_replace(trim(coalesce(p_full_name, '')), '\s+', ' ', 'g');
  v_cedula text := upper(trim(coalesce(p_cedula, '')));
  v_cedula_digits text := regexp_replace(v_cedula, '[^0-9]', '', 'g');
  v_answers jsonb := coalesce(p_answers, '{}'::jsonb);
  v_idem_key text := nullif(trim(coalesce(p_idempotency_key, '')), '');
  v_existing jsonb;
  v_active_lock record;
  v_cert_id uuid;
  v_lock_expires timestamptz := now() + interval '15 minutes';
  v_payment_intent_id text;
  v_grade integer := 3;
  v_grade_raw text;
  v_result jsonb;
begin
  if v_user_id is null then
    raise exception 'Authentication required' using errcode = '42501';
  end if;

  if length(v_full_name) < 3 or length(v_full_name) > 120 then
    raise exception 'Full name must be between 3 and 120 characters' using errcode = '22023';
  end if;

  if v_cedula !~ '^[VE][[:space:]-]?[0-9.]{5,12}$'
     or length(v_cedula_digits) < 5
     or length(v_cedula_digits) > 9 then
    raise exception 'Invalid cedula format' using errcode = '22023';
  end if;

  if p_date_of_birth is null
     or p_date_of_birth >= current_date
     or p_date_of_birth < date '1900-01-01' then
    raise exception 'Invalid date of birth' using errcode = '22023';
  end if;

  if p_biological_sex not in ('FEMALE', 'MALE') then
    raise exception 'Invalid biological sex' using errcode = '22023';
  end if;

  if jsonb_typeof(v_answers) <> 'object' or pg_column_size(v_answers) > 16384 then
    raise exception 'Invalid triage answers payload' using errcode = '22023';
  end if;

  if v_answers ? 'certificate_grade' then
    v_grade_raw := trim(coalesce(v_answers->>'certificate_grade', ''));
    if v_grade_raw !~ '^[1-5]$' then
      raise exception 'Invalid certificate_grade; expected integer 1..5' using errcode = '22023';
    end if;
    v_grade := v_grade_raw::integer;
  end if;

  if v_idem_key is not null then
    if length(v_idem_key) > 128 then
      raise exception 'Idempotency key too long' using errcode = '22023';
    end if;
    select response_json into v_existing
      from public.certificate_idempotency_keys
     where buyer_user_id = v_user_id
       and operation = 'reserve'
       and idempotency_key = v_idem_key;
    if v_existing is not null then
      return v_existing;
    end if;
  end if;

  -- Release caller's own stale lock inline so they are not blocked waiting for pg_cron.
  update public.certificates
     set status = 'AVAILABLE',
         buyer_user_id = null,
         buyer_email = null,
         holder_full_name = '',
         holder_cedula = '',
         certificate_grade = 3,
         pickup_code = null,
         pickup_hash = null,
         pass_token = null,
         pickup_expires_at = null,
         lock_expires_at = null,
         payment_intent_id = null,
         updated_at = now()
   where buyer_user_id = v_user_id
     and status = 'RESERVED'
     and lock_expires_at <= now();

  -- Reuse caller's existing unexpired reservation instead of raising raw 23505.
  select cert_id, payment_intent_id, lock_expires_at
    into v_active_lock
    from public.certificates
   where buyer_user_id = v_user_id
     and status = 'RESERVED'
     and lock_expires_at > now()
   for update;

  if found then
    return jsonb_build_object(
      'cert_id', v_active_lock.cert_id,
      'payment_intent_id', v_active_lock.payment_intent_id,
      'lock_expires_at_epoch_ms', (extract(epoch from v_active_lock.lock_expires_at) * 1000)::bigint
    );
  end if;

  v_payment_intent_id := 'pi_' || replace(gen_random_uuid()::text, '-', '');

  update public.certificates
     set status = 'RESERVED',
         buyer_user_id = v_user_id,
         holder_full_name = v_full_name,
         holder_cedula = v_cedula,
         certificate_grade = v_grade,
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
    cert_id, buyer_user_id, holder_full_name, holder_cedula,
    date_of_birth, biological_sex, answers_json
  ) values (
    v_cert_id, v_user_id, v_full_name, v_cedula,
    p_date_of_birth, p_biological_sex, v_answers
  );

  v_result := jsonb_build_object(
    'cert_id', v_cert_id,
    'payment_intent_id', v_payment_intent_id,
    'lock_expires_at_epoch_ms', (extract(epoch from v_lock_expires) * 1000)::bigint
  );

  if v_idem_key is not null then
    insert into public.certificate_idempotency_keys (
      idempotency_key, operation, buyer_user_id, response_json
    ) values (
      v_idem_key, 'reserve', v_user_id, v_result
    ) on conflict (buyer_user_id, operation, idempotency_key) do nothing;
  end if;

  return v_result;
end;
$$;

revoke execute on function public.reserve_certificate(text, text, date, text, jsonb, text) from public, anon;
grant execute on function public.reserve_certificate(text, text, date, text, jsonb, text) to authenticated, service_role;

-- 6. M1 & pickup deadline: Require unexpired lock_expires_at on confirm_certificate and set 20-day pickup window.
create or replace function public.confirm_certificate(
  p_cert_id uuid,
  p_payment_intent_id text,
  p_pickup_hash text,
  p_pass_token text,
  p_ttl_days integer default 30,
  p_pickup_code text default null
)
returns boolean
language plpgsql
security definer
set search_path = public
as $$
declare
  v_updated integer;
  v_ttl integer := greatest(1, least(365, coalesce(p_ttl_days, 30)));
begin
  update public.certificates
     set status = 'ACTIVE_TEMP',
         issued_at = now(),
         pickup_hash = p_pickup_hash,
         pickup_code = p_pickup_code,
         pass_token = p_pass_token,
         pickup_expires_at = now() + make_interval(days => least(20, v_ttl)),
         entitlement_expires_at = now() + make_interval(days => v_ttl),
         updated_at = now()
   where cert_id = p_cert_id
     and payment_intent_id = p_payment_intent_id
     and status = 'RESERVED'
     and lock_expires_at > now();

  get diagnostics v_updated = row_count;
  if v_updated > 0 then
    return true;
  end if;

  return exists (
    select 1
      from public.certificates
     where cert_id = p_cert_id
       and payment_intent_id = p_payment_intent_id
       and status in ('ACTIVE_TEMP', 'PHYSICAL_CLAIMED')
  );
end;
$$;

revoke execute on function public.confirm_certificate(uuid, text, text, text, integer, text) from public, anon, authenticated;
grant execute on function public.confirm_certificate(uuid, text, text, text, integer, text) to service_role;

-- 7. H2, H3 & M6: Clear holder PII and secrets on release_certificate and honor p_idempotency_key.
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
  v_idem_key text := nullif(trim(coalesce(p_idempotency_key, '')), '');
  v_existing jsonb;
  v_updated integer;
  v_released boolean;
begin
  if v_user_id is null then
    raise exception 'Authentication required' using errcode = '42501';
  end if;

  if v_idem_key is not null then
    select response_json into v_existing
      from public.certificate_idempotency_keys
     where buyer_user_id = v_user_id
       and operation = 'release'
       and idempotency_key = v_idem_key;
    if v_existing is not null then
      return coalesce((v_existing->>'released')::boolean, false);
    end if;
  end if;

  update public.certificates
     set status = 'AVAILABLE',
         buyer_user_id = null,
         buyer_email = null,
         holder_full_name = '',
         holder_cedula = '',
         certificate_grade = 3,
         pickup_code = null,
         pickup_hash = null,
         pass_token = null,
         pickup_expires_at = null,
         lock_expires_at = null,
         payment_intent_id = null,
         updated_at = now()
   where cert_id = p_cert_id
     and buyer_user_id = v_user_id
     and status = 'RESERVED';

  get diagnostics v_updated = row_count;
  v_released := v_updated > 0;

  if v_idem_key is not null then
    insert into public.certificate_idempotency_keys (
      idempotency_key, operation, buyer_user_id, response_json
    ) values (
      v_idem_key, 'release', v_user_id, jsonb_build_object('released', v_released)
    ) on conflict (buyer_user_id, operation, idempotency_key) do nothing;
  end if;

  return v_released;
end;
$$;

revoke execute on function public.release_certificate(uuid, text) from public, anon;
grant execute on function public.release_certificate(uuid, text) to authenticated, service_role;

-- 8. H2 & pickup policy: Clear plaintext pickup_code on physical claim and enforce 20-day pickup window.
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
         pickup_code = null,
         physical_claimed_at = now(),
         claimed_by_staff_id = trim(p_staff_id),
         updated_at = now()
   where c.pickup_hash = p_pickup_hash
     and c.status = 'ACTIVE_TEMP'
     and now() < coalesce(c.pickup_expires_at, c.issued_at + interval '20 days')
     and now() < c.entitlement_expires_at
  returning c.cert_id, c.serial_num, c.physical_claimed_at;
end;
$$;

revoke execute on function public.claim_physical_certificate(text, text) from public, anon, authenticated;
grant execute on function public.claim_physical_certificate(text, text) to service_role;

-- 9. H3: Clear holder PII and token/code columns when reaping expired reservations.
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
         holder_full_name = '',
         holder_cedula = '',
         certificate_grade = 3,
         pickup_code = null,
         pickup_hash = null,
         pass_token = null,
         pickup_expires_at = null,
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
grant execute on function public.reap_expired_locks() to service_role;

-- 10. H5: Validate pass_token syntax before querying, mask holder_cedula, and suppress PII when invalid/expired.
create or replace function public.verify_certificate_pass(
  p_pass_token text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_token text := trim(coalesce(p_pass_token, ''));
  v_row public.certificates%rowtype;
  v_is_owned boolean;
  v_not_expired boolean;
  v_valid boolean;
  v_effective_status text;
  v_masked_cedula text;
begin
  if v_token !~ '^v1\.[0-9a-fA-F\-]{36}:[0-9]{10,16}\.[0-9a-f]{32}$' then
    return jsonb_build_object(
      'valid', false,
      'status', 'INVALID',
      'cert_ref', null,
      'holder_full_name', null,
      'holder_cedula', null,
      'issued_at_epoch_ms', null,
      'entitlement_expires_at_epoch_ms', null,
      'office_address', null
    );
  end if;

  select * into v_row
    from public.certificates
   where pass_token = v_token
   limit 1;

  if not found then
    return jsonb_build_object(
      'valid', false,
      'status', 'NOT_FOUND',
      'cert_ref', null,
      'holder_full_name', null,
      'holder_cedula', null,
      'issued_at_epoch_ms', null,
      'entitlement_expires_at_epoch_ms', null,
      'office_address', null
    );
  end if;

  v_is_owned := v_row.status in ('ACTIVE_TEMP', 'PHYSICAL_CLAIMED');
  v_not_expired := v_row.entitlement_expires_at is not null and now() < v_row.entitlement_expires_at;
  v_valid := v_is_owned and v_not_expired;
  v_effective_status := case
    when v_is_owned and not v_not_expired then 'EXPIRED'
    else v_row.status
  end;

  if not v_valid then
    return jsonb_build_object(
      'valid', false,
      'status', v_effective_status,
      'cert_ref', upper(left(v_row.cert_id::text, 8)),
      'holder_full_name', null,
      'holder_cedula', null,
      'issued_at_epoch_ms', null,
      'entitlement_expires_at_epoch_ms', (extract(epoch from v_row.entitlement_expires_at) * 1000)::bigint,
      'office_address', null
    );
  end if;

  v_masked_cedula := regexp_replace(coalesce(v_row.holder_cedula, ''), '[0-9](?=.*[0-9]{3})', '•', 'g');

  return jsonb_build_object(
    'valid', true,
    'status', v_effective_status,
    'cert_ref', upper(left(v_row.cert_id::text, 8)),
    'holder_full_name', v_row.holder_full_name,
    'holder_cedula', v_masked_cedula,
    'issued_at_epoch_ms', (extract(epoch from v_row.issued_at) * 1000)::bigint,
    'entitlement_expires_at_epoch_ms', (extract(epoch from v_row.entitlement_expires_at) * 1000)::bigint,
    'office_address', v_row.office_address
  );
end;
$$;

revoke execute on function public.verify_certificate_pass(text) from public;
grant execute on function public.verify_certificate_pass(text) to anon, authenticated, service_role;

-- 11. C2 & M3: Restrict request_home_exam_delivery to service_role only, source fee_usd from service_pricing,
-- validate text lengths, and forbid resetting deliveries that are already past SCHEDULED_PENDING.
alter table public.service_pricing
  add column if not exists amount_usd numeric(12, 2);

update public.service_pricing
   set amount_usd = 15.00
 where code = 'delivery'
   and amount_usd is null;

create or replace function public.request_home_exam_delivery(
  p_cert_id uuid,
  p_city text,
  p_address text,
  p_whatsapp text,
  p_payment_reference text default null
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_cert public.certificates%rowtype;
  v_existing public.home_exam_deliveries%rowtype;
  v_delivery public.home_exam_deliveries%rowtype;
  v_city text := coalesce(nullif(trim(p_city), ''), 'Distrito Capital');
  v_address text := trim(coalesce(p_address, ''));
  v_whatsapp text := trim(coalesce(p_whatsapp, ''));
  v_pay_ref text := nullif(trim(coalesce(p_payment_reference, '')), '');
  v_delivery_ves numeric(12, 2);
  v_delivery_usd numeric(12, 2);
begin
  if length(v_city) > 120 or length(v_address) < 5 or length(v_address) > 400
     or length(v_whatsapp) < 7 or length(v_whatsapp) > 30 then
    raise exception 'Invalid delivery contact details' using errcode = '22023';
  end if;

  if v_pay_ref is null or length(v_pay_ref) > 128 then
    raise exception 'Verified payment reference is required' using errcode = '22023';
  end if;

  select * into v_cert
    from public.certificates
   where cert_id = p_cert_id
     and status in ('ACTIVE_TEMP', 'PHYSICAL_CLAIMED');

  if not found then
    raise exception 'Active certificate not found';
  end if;

  select * into v_existing
    from public.home_exam_deliveries
   where cert_id = p_cert_id
   for update;

  if found then
    if v_existing.paid and v_existing.status <> 'SCHEDULED_PENDING' then
      raise exception 'Delivery already in progress or completed' using errcode = '22023';
    end if;
    if v_existing.paid then
      return jsonb_build_object(
        'delivery_id', v_existing.delivery_id,
        'cert_id', v_existing.cert_id,
        'holder_full_name', v_existing.holder_full_name,
        'holder_cedula', v_existing.holder_cedula,
        'city', v_existing.city,
        'address', v_existing.address,
        'whatsapp_number', v_existing.whatsapp_number,
        'fee_usd', v_existing.fee_usd,
        'fee_ves', v_existing.fee_ves::double precision,
        'paid', v_existing.paid,
        'status', v_existing.status
      );
    end if;
  end if;

  select amount_ves, amount_usd
    into v_delivery_ves, v_delivery_usd
    from public.service_pricing
   where code = 'delivery';
  v_delivery_ves := coalesce(v_delivery_ves, 900.00);
  v_delivery_usd := coalesce(v_delivery_usd, 15.00);

  insert into public.home_exam_deliveries (
    cert_id,
    buyer_user_id,
    holder_full_name,
    holder_cedula,
    city,
    address,
    whatsapp_number,
    fee_usd,
    fee_ves,
    paid,
    payment_reference,
    status
  ) values (
    p_cert_id,
    v_cert.buyer_user_id,
    v_cert.holder_full_name,
    v_cert.holder_cedula,
    v_city,
    v_address,
    v_whatsapp,
    v_delivery_usd,
    v_delivery_ves,
    true,
    v_pay_ref,
    'SCHEDULED_PENDING'
  )
  on conflict (cert_id) do update
     set city = excluded.city,
         address = excluded.address,
         whatsapp_number = excluded.whatsapp_number,
         fee_usd = excluded.fee_usd,
         fee_ves = excluded.fee_ves,
         paid = true,
         payment_reference = excluded.payment_reference,
         status = 'SCHEDULED_PENDING',
         updated_at = now()
   where public.home_exam_deliveries.paid = false
  returning * into v_delivery;

  return jsonb_build_object(
    'delivery_id', v_delivery.delivery_id,
    'cert_id', v_delivery.cert_id,
    'holder_full_name', v_delivery.holder_full_name,
    'holder_cedula', v_delivery.holder_cedula,
    'city', v_delivery.city,
    'address', v_delivery.address,
    'whatsapp_number', v_delivery.whatsapp_number,
    'fee_usd', v_delivery.fee_usd,
    'fee_ves', v_delivery.fee_ves::double precision,
    'paid', v_delivery.paid,
    'status', v_delivery.status
  );
end;
$$;

revoke execute on function public.request_home_exam_delivery(uuid, text, text, text, text) from public, anon, authenticated;
grant execute on function public.request_home_exam_delivery(uuid, text, text, text, text) to service_role;
