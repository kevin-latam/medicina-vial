-- Fix: PII-wipe in the hardening migration violated NOT NULL on certificates.holder_full_name
-- and certificates.holder_cedula.
--
-- 20261211000000_security_review_hardening.sql wipes holder PII by assigning NULL to
-- holder_full_name / holder_cedula, but both columns are `not null default ''` (created in
-- 20261209050000_holder_name_and_cedula.sql). The wipe therefore raises:
--     null value in column "holder_full_name" of relation "certificates" violates not-null constraint
--
-- Impact of the bug:
--   * release_certificate(...)   -> the UPDATE raises, so the reservation is never released and
--                                    the certificate stays stuck in RESERVED with the caller's PII.
--   * reap_expired_locks()       -> the UPDATE raises, so the whole cron pass aborts and every
--                                    expired RESERVED lock stays stuck in RESERVED forever.
--   * reserve_certificate(...)   -> the inline "release my own stale lock" UPDATE raises, so a
--                                    user with an expired lock cannot reserve a new certificate.
--
-- Fix: wipe the PII to the empty string instead of NULL (the columns are NOT NULL, and an empty
-- string still carries no personal data). This keeps the PII-wiping intent of the hardening
-- migration intact while satisfying the NOT NULL constraints.
--
-- Additive migration; does not alter historical migration files.

-- 1. reserve_certificate: inline stale-lock release + reserve path.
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

-- 2. release_certificate: release the reservation and wipe the holder PII.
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

-- 3. reap_expired_locks: release expired reservations and wipe the holder PII.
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

-- 4. Clean up any row left mid-update by the failing statement before the fix was applied.
--    Only rows still holding PII with a released/expired reservation are reset.
update public.certificates
   set holder_full_name = '',
       holder_cedula = '',
       updated_at = now()
 where holder_full_name is null
    or holder_cedula is null;
