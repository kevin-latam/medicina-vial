-- Supabase Vault + pgcrypto column-level PII/PHI encryption, HMAC blind indexing,
-- pg_cron retention reaper, owner-gated decrypted views, and crypto-shredding.

-- 1. Extensions: ensure supabase_vault, pgcrypto, and (where permitted) pg_cron exist.
create extension if not exists supabase_vault;
create extension if not exists pgcrypto;

do $$
begin
  create extension if not exists pg_cron;
exception when others then
  null;
end;
$$;

-- 2. Private cryptography schema (never exposed via PostgREST public schema).
create schema if not exists private;
revoke all on schema private from public, anon, authenticated;

create or replace function private.ensure_hmac_pepper()
returns text
language plpgsql
security definer
set search_path = private, vault, extensions, public, pg_temp
as $$
declare
  v_pepper text;
begin
  select decrypted_secret into v_pepper
    from vault.decrypted_secrets
   where name = 'cedula_hmac_pepper';

  if v_pepper is null then
    v_pepper := encode(extensions.gen_random_bytes(32), 'hex');
    begin
      perform vault.create_secret(
        v_pepper,
        'cedula_hmac_pepper',
        'HMAC-SHA256 pepper for deterministic cedula blind indexing'
      );
    exception when unique_violation then
      select decrypted_secret into v_pepper
        from vault.decrypted_secrets
       where name = 'cedula_hmac_pepper';
    end;
  end if;

  return v_pepper;
end;
$$;

-- Seed the blind-index pepper in vault.secrets immediately on migration.
select private.ensure_hmac_pepper();

create or replace function private.get_or_create_user_dek(p_user_id uuid)
returns text
language plpgsql
security definer
set search_path = private, vault, extensions, public, pg_temp
as $$
declare
  v_name text;
  v_dek text;
begin
  if p_user_id is null then
    return null;
  end if;

  v_name := 'user_dek_' || p_user_id::text;
  select decrypted_secret into v_dek
    from vault.decrypted_secrets
   where name = v_name;

  if v_dek is null then
    v_dek := encode(extensions.gen_random_bytes(32), 'hex');
    begin
      perform vault.create_secret(
        v_dek,
        v_name,
        'Per-user AES-256 DEK for PII/PHI column encryption'
      );
    exception when unique_violation then
      select decrypted_secret into v_dek
        from vault.decrypted_secrets
       where name = v_name;
    end;
  end if;

  return v_dek;
end;
$$;

create or replace function private.get_user_dek_or_null(p_user_id uuid)
returns text
language plpgsql
security definer
set search_path = private, vault, extensions, public, pg_temp
as $$
declare
  v_dek text;
begin
  if p_user_id is null then
    return null;
  end if;

  select decrypted_secret into v_dek
    from vault.decrypted_secrets
   where name = 'user_dek_' || p_user_id::text;

  return v_dek;
end;
$$;

create or replace function private.delete_user_dek(p_user_id uuid)
returns boolean
language plpgsql
security definer
set search_path = private, vault, extensions, public, pg_temp
as $$
declare
  v_deleted integer;
begin
  if p_user_id is null then
    return false;
  end if;

  delete from vault.secrets
   where name = 'user_dek_' || p_user_id::text;

  get diagnostics v_deleted = row_count;
  return v_deleted > 0;
end;
$$;

create or replace function private.encrypt_with_dek(p_plaintext text, p_dek text)
returns bytea
language plpgsql
security definer
set search_path = private, vault, extensions, public, pg_temp
as $$
begin
  if p_plaintext is null or length(p_plaintext) = 0 or p_dek is null then
    return null;
  end if;
  return extensions.pgp_sym_encrypt(p_plaintext, p_dek, 'cipher-algo=aes256');
end;
$$;

create or replace function private.decrypt_with_dek(p_ciphertext bytea, p_dek text)
returns text
language plpgsql
security definer
set search_path = private, vault, extensions, public, pg_temp
as $$
begin
  if p_ciphertext is null or p_dek is null then
    return null;
  end if;
  return extensions.pgp_sym_decrypt(p_ciphertext, p_dek);
exception when others then
  return null;
end;
$$;

create or replace function private.decrypt_user_text(p_user_id uuid, p_ciphertext bytea)
returns text
language plpgsql
security definer
set search_path = private, vault, extensions, public, pg_temp
as $$
declare
  v_dek text;
begin
  if p_user_id is null or p_ciphertext is null then
    return null;
  end if;
  if current_user not in ('postgres', 'service_role', 'supabase_admin')
     and auth.uid() is distinct from p_user_id then
    raise exception 'Access denied' using errcode = '42501';
  end if;
  v_dek := private.get_user_dek_or_null(p_user_id);
  if v_dek is null then
    return null;
  end if;
  return private.decrypt_with_dek(p_ciphertext, v_dek);
end;
$$;

create or replace function private.safe_jsonb(p_raw text)
returns jsonb
language plpgsql
immutable
as $$
begin
  if p_raw is null or length(trim(p_raw)) = 0 then
    return '{}'::jsonb;
  end if;
  return p_raw::jsonb;
exception when others then
  return '{}'::jsonb;
end;
$$;

create or replace function private.normalize_cedula(p_cedula text)
returns text
language sql
immutable
as $$
  select upper(regexp_replace(trim(coalesce(p_cedula, '')), '[^VE0-9]', '', 'g'));
$$;

create or replace function private.compute_cedula_blind_idx(p_cedula text)
returns text
language plpgsql
security definer
set search_path = private, vault, extensions, public, pg_temp
as $$
declare
  v_norm text := private.normalize_cedula(p_cedula);
  v_pepper text;
begin
  if length(v_norm) = 0 then
    return null;
  end if;
  v_pepper := private.ensure_hmac_pepper();
  return encode(
    extensions.hmac(convert_to(v_norm, 'utf8'), convert_to(v_pepper, 'utf8'), 'sha256'),
    'hex'
  );
end;
$$;

create or replace function private.mask_cedula(p_cedula text)
returns text
language sql
immutable
as $$
  select case
    when coalesce(p_cedula, '') = '' then ''
    else regexp_replace(p_cedula, '[0-9](?=.*[0-9]{3})', '•', 'g')
  end;
$$;

revoke all on all functions in schema private from public, anon, authenticated;
grant usage on schema private to authenticated;
grant execute on function private.decrypt_user_text(uuid, bytea) to authenticated;
grant execute on function private.safe_jsonb(text) to authenticated;

-- 3. Add encrypted columns & blind index across PII/PHI tables, relaxing legacy NOT NULL plaintext columns.
alter table public.certificates
  add column if not exists holder_full_name_enc bytea,
  add column if not exists holder_cedula_enc bytea,
  add column if not exists buyer_email_enc bytea,
  add column if not exists cedula_blind_idx text;

create index if not exists certificates_cedula_blind_idx
  on public.certificates (cedula_blind_idx)
  where cedula_blind_idx is not null;

alter table public.triage_submissions
  add column if not exists holder_full_name_enc bytea,
  add column if not exists holder_cedula_enc bytea,
  add column if not exists date_of_birth_enc bytea,
  add column if not exists answers_json_enc bytea;

alter table public.triage_submissions
  alter column date_of_birth drop not null;

alter table public.home_exam_deliveries
  add column if not exists holder_full_name_enc bytea,
  add column if not exists holder_cedula_enc bytea,
  add column if not exists address_enc bytea,
  add column if not exists whatsapp_number_enc bytea;

alter table public.home_exam_deliveries
  alter column address drop not null,
  alter column whatsapp_number drop not null;

-- 4. Idempotent backfill: encrypt existing plaintext PII/PHI rows and wipe raw plaintext columns.
do $$
declare
  r record;
  v_dek text;
begin
  for r in
    select cert_id, buyer_user_id, holder_full_name, holder_cedula, buyer_email
      from public.certificates
     where buyer_user_id is not null
       and (
         holder_full_name <> ''
         or holder_cedula <> ''
         or buyer_email is not null
       )
  loop
    v_dek := private.get_or_create_user_dek(r.buyer_user_id);
    update public.certificates
       set holder_full_name_enc = coalesce(holder_full_name_enc, private.encrypt_with_dek(nullif(r.holder_full_name, ''), v_dek)),
           holder_cedula_enc = coalesce(holder_cedula_enc, private.encrypt_with_dek(nullif(r.holder_cedula, ''), v_dek)),
           buyer_email_enc = coalesce(buyer_email_enc, private.encrypt_with_dek(nullif(r.buyer_email, ''), v_dek)),
           cedula_blind_idx = coalesce(cedula_blind_idx, private.compute_cedula_blind_idx(r.holder_cedula)),
           holder_full_name = '',
           holder_cedula = '',
           buyer_email = null
     where cert_id = r.cert_id;
  end loop;

  update public.certificates
     set holder_full_name = '',
         holder_cedula = '',
         buyer_email = null,
         cedula_blind_idx = null
   where buyer_user_id is null
     and (
       holder_full_name <> ''
       or holder_cedula <> ''
       or buyer_email is not null
       or cedula_blind_idx is not null
     );

  for r in
    select triage_id, buyer_user_id, holder_full_name, holder_cedula, date_of_birth, answers_json
      from public.triage_submissions
     where holder_full_name <> ''
        or holder_cedula <> ''
        or date_of_birth is not null
        or answers_json <> '{}'::jsonb
  loop
    v_dek := private.get_or_create_user_dek(r.buyer_user_id);
    update public.triage_submissions
       set holder_full_name_enc = coalesce(holder_full_name_enc, private.encrypt_with_dek(nullif(r.holder_full_name, ''), v_dek)),
           holder_cedula_enc = coalesce(holder_cedula_enc, private.encrypt_with_dek(nullif(r.holder_cedula, ''), v_dek)),
           date_of_birth_enc = coalesce(date_of_birth_enc, private.encrypt_with_dek(r.date_of_birth::text, v_dek)),
           answers_json_enc = coalesce(answers_json_enc, private.encrypt_with_dek(r.answers_json::text, v_dek)),
           holder_full_name = '',
           holder_cedula = '',
           date_of_birth = null,
           answers_json = '{}'::jsonb
     where triage_id = r.triage_id;
  end loop;

  for r in
    select delivery_id, buyer_user_id, holder_full_name, holder_cedula, address, whatsapp_number
      from public.home_exam_deliveries
     where holder_full_name <> ''
        or holder_cedula <> ''
        or coalesce(address, '') <> ''
        or coalesce(whatsapp_number, '') <> ''
  loop
    v_dek := private.get_or_create_user_dek(r.buyer_user_id);
    update public.home_exam_deliveries
       set holder_full_name_enc = coalesce(holder_full_name_enc, private.encrypt_with_dek(nullif(r.holder_full_name, ''), v_dek)),
           holder_cedula_enc = coalesce(holder_cedula_enc, private.encrypt_with_dek(nullif(r.holder_cedula, ''), v_dek)),
           address_enc = coalesce(address_enc, private.encrypt_with_dek(nullif(r.address, ''), v_dek)),
           whatsapp_number_enc = coalesce(whatsapp_number_enc, private.encrypt_with_dek(nullif(r.whatsapp_number, ''), v_dek)),
           holder_full_name = '',
           holder_cedula = '',
           address = null,
           whatsapp_number = null
     where delivery_id = r.delivery_id;
  end loop;
end;
$$;

-- 5. Lock down direct client access to base PII/PHI tables & expose decrypted owner-gated views.
revoke all on public.certificates from public, anon, authenticated;
revoke all on public.triage_submissions from public, anon, authenticated;
revoke all on public.home_exam_deliveries from public, anon, authenticated;

drop view if exists public.user_certificates_view;
create view public.user_certificates_view as
select
  c.cert_id,
  c.status,
  coalesce(private.decrypt_user_text(c.buyer_user_id, c.holder_full_name_enc), '') as holder_full_name,
  coalesce(private.decrypt_user_text(c.buyer_user_id, c.holder_cedula_enc), '') as holder_cedula,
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

drop view if exists public.user_home_exam_deliveries_view;
create view public.user_home_exam_deliveries_view as
select
  d.delivery_id,
  d.cert_id,
  coalesce(private.decrypt_user_text(d.buyer_user_id, d.holder_full_name_enc), '') as holder_full_name,
  coalesce(private.decrypt_user_text(d.buyer_user_id, d.holder_cedula_enc), '') as holder_cedula,
  d.city,
  coalesce(private.decrypt_user_text(d.buyer_user_id, d.address_enc), '') as address,
  coalesce(private.decrypt_user_text(d.buyer_user_id, d.whatsapp_number_enc), '') as whatsapp_number,
  d.fee_usd,
  d.fee_ves,
  d.paid,
  d.status,
  d.created_at,
  d.updated_at
from public.home_exam_deliveries d
where d.buyer_user_id = auth.uid();

revoke all on public.user_home_exam_deliveries_view from public, anon;
grant select on public.user_home_exam_deliveries_view to authenticated;

drop view if exists public.triage_exam_results_view;
create view public.triage_exam_results_view as
with decrypted as (
  select
    t.triage_id,
    t.cert_id,
    t.buyer_user_id,
    t.created_at,
    private.safe_jsonb(private.decrypt_user_text(t.buyer_user_id, t.answers_json_enc)) as answers
  from public.triage_submissions t
  where t.buyer_user_id = auth.uid()
)
select
  d.triage_id,
  d.cert_id,
  d.buyer_user_id,
  d.created_at,
  case
    when d.answers->>'color_vision_score' ~ '^[0-9]{1,2}$'
      then (d.answers->>'color_vision_score')::integer
    else null
  end as color_vision_score,
  case
    when d.answers->>'acuity_score' ~ '^[0-9]{1,2}$'
      then (d.answers->>'acuity_score')::integer
    else null
  end as acuity_score,
  d.answers->>'acuity_pass' as acuity_pass,
  d.answers->>'astigmatism_answer' as astigmatism_answer,
  d.answers->>'uses_glasses' as uses_glasses,
  d.answers->>'blood_type' as blood_type
from decrypted d;

revoke all on public.triage_exam_results_view from public, anon;
grant select on public.triage_exam_results_view to authenticated;

-- 6. Update SECURITY DEFINER RPCs to encrypt at rest and decrypt only in-memory for authorized callers.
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
set search_path = public, private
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
  v_dek text;
  v_name_enc bytea;
  v_cedula_enc bytea;
  v_dob_enc bytea;
  v_answers_enc bytea;
  v_blind_idx text;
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

  -- Release caller's own stale lock inline and wipe both plaintext and encrypted columns.
  with released_stale as (
    update public.certificates
       set status = 'AVAILABLE',
           buyer_user_id = null,
           buyer_email = null,
           buyer_email_enc = null,
           holder_full_name = '',
           holder_cedula = '',
           holder_full_name_enc = null,
           holder_cedula_enc = null,
           cedula_blind_idx = null,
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
       and lock_expires_at <= now()
    returning cert_id
  )
  delete from public.triage_submissions t
   using released_stale rs
   where t.cert_id = rs.cert_id
     and t.buyer_user_id = v_user_id;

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

  v_dek := private.get_or_create_user_dek(v_user_id);
  v_name_enc := private.encrypt_with_dek(v_full_name, v_dek);
  v_cedula_enc := private.encrypt_with_dek(v_cedula, v_dek);
  v_dob_enc := private.encrypt_with_dek(p_date_of_birth::text, v_dek);
  v_answers_enc := private.encrypt_with_dek(v_answers::text, v_dek);
  v_blind_idx := private.compute_cedula_blind_idx(v_cedula);

  v_payment_intent_id := 'pi_' || replace(gen_random_uuid()::text, '-', '');

  update public.certificates
     set status = 'RESERVED',
         buyer_user_id = v_user_id,
         holder_full_name = '',
         holder_cedula = '',
         holder_full_name_enc = v_name_enc,
         holder_cedula_enc = v_cedula_enc,
         cedula_blind_idx = v_blind_idx,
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
    cert_id, buyer_user_id,
    holder_full_name, holder_cedula,
    holder_full_name_enc, holder_cedula_enc,
    date_of_birth, date_of_birth_enc,
    biological_sex,
    answers_json, answers_json_enc
  ) values (
    v_cert_id, v_user_id,
    '', '',
    v_name_enc, v_cedula_enc,
    null, v_dob_enc,
    p_biological_sex,
    '{}'::jsonb, v_answers_enc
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
         buyer_email_enc = null,
         holder_full_name = '',
         holder_cedula = '',
         holder_full_name_enc = null,
         holder_cedula_enc = null,
         cedula_blind_idx = null,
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

  if v_released then
    delete from public.triage_submissions
     where cert_id = p_cert_id
       and buyer_user_id = v_user_id;
  end if;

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

create or replace function public.reap_expired_locks()
returns integer
language plpgsql
security definer
set search_path = public
as $$
declare
  v_released integer;
begin
  with reaped as (
    update public.certificates
       set status = 'AVAILABLE',
           buyer_user_id = null,
           buyer_email = null,
           buyer_email_enc = null,
           holder_full_name = '',
           holder_cedula = '',
           holder_full_name_enc = null,
           holder_cedula_enc = null,
           cedula_blind_idx = null,
           certificate_grade = 3,
           pickup_code = null,
           pickup_hash = null,
           pass_token = null,
           pickup_expires_at = null,
           lock_expires_at = null,
           payment_intent_id = null,
           updated_at = now()
     where status = 'RESERVED'
       and lock_expires_at < now()
    returning cert_id
  ),
  del_triage as (
    delete from public.triage_submissions t
     using reaped r
     where t.cert_id = r.cert_id
  )
  select count(*)::integer into v_released from reaped;

  return coalesce(v_released, 0);
end;
$$;

revoke execute on function public.reap_expired_locks() from public, anon, authenticated;
grant execute on function public.reap_expired_locks() to service_role;

create or replace function public.verify_certificate_pass(
  p_pass_token text
)
returns jsonb
language plpgsql
security definer
set search_path = public, private
as $$
declare
  v_token text := trim(coalesce(p_pass_token, ''));
  v_row public.certificates%rowtype;
  v_is_owned boolean;
  v_not_expired boolean;
  v_valid boolean;
  v_effective_status text;
  v_plain_name text;
  v_plain_cedula text;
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

  v_plain_name := coalesce(private.decrypt_user_text(v_row.buyer_user_id, v_row.holder_full_name_enc), '');
  v_plain_cedula := coalesce(private.decrypt_user_text(v_row.buyer_user_id, v_row.holder_cedula_enc), '');
  v_masked_cedula := private.mask_cedula(v_plain_cedula);

  return jsonb_build_object(
    'valid', true,
    'status', v_effective_status,
    'cert_ref', upper(left(v_row.cert_id::text, 8)),
    'holder_full_name', v_plain_name,
    'holder_cedula', v_masked_cedula,
    'issued_at_epoch_ms', (extract(epoch from v_row.issued_at) * 1000)::bigint,
    'entitlement_expires_at_epoch_ms', (extract(epoch from v_row.entitlement_expires_at) * 1000)::bigint,
    'office_address', v_row.office_address
  );
end;
$$;

revoke execute on function public.verify_certificate_pass(text) from public;
grant execute on function public.verify_certificate_pass(text) to anon, authenticated, service_role;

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
set search_path = public, private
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
  v_dek text;
  v_holder_name text;
  v_holder_cedula text;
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

  if not found or v_cert.buyer_user_id is null then
    raise exception 'Active certificate not found';
  end if;

  v_dek := private.get_or_create_user_dek(v_cert.buyer_user_id);
  v_holder_name := coalesce(private.decrypt_with_dek(v_cert.holder_full_name_enc, v_dek), '');
  v_holder_cedula := coalesce(private.decrypt_with_dek(v_cert.holder_cedula_enc, v_dek), '');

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
        'holder_full_name', coalesce(private.decrypt_with_dek(v_existing.holder_full_name_enc, v_dek), v_holder_name),
        'holder_cedula', coalesce(private.decrypt_with_dek(v_existing.holder_cedula_enc, v_dek), v_holder_cedula),
        'city', v_existing.city,
        'address', coalesce(private.decrypt_with_dek(v_existing.address_enc, v_dek), ''),
        'whatsapp_number', coalesce(private.decrypt_with_dek(v_existing.whatsapp_number_enc, v_dek), ''),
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
    holder_full_name_enc,
    holder_cedula_enc,
    city,
    address,
    address_enc,
    whatsapp_number,
    whatsapp_number_enc,
    fee_usd,
    fee_ves,
    paid,
    payment_reference,
    status
  ) values (
    p_cert_id,
    v_cert.buyer_user_id,
    '',
    '',
    v_cert.holder_full_name_enc,
    v_cert.holder_cedula_enc,
    v_city,
    null,
    private.encrypt_with_dek(v_address, v_dek),
    null,
    private.encrypt_with_dek(v_whatsapp, v_dek),
    v_delivery_usd,
    v_delivery_ves,
    true,
    v_pay_ref,
    'SCHEDULED_PENDING'
  )
  on conflict (cert_id) do update
     set holder_full_name = '',
         holder_cedula = '',
         holder_full_name_enc = excluded.holder_full_name_enc,
         holder_cedula_enc = excluded.holder_cedula_enc,
         city = excluded.city,
         address = null,
         address_enc = excluded.address_enc,
         whatsapp_number = null,
         whatsapp_number_enc = excluded.whatsapp_number_enc,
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
    'holder_full_name', v_holder_name,
    'holder_cedula', v_holder_cedula,
    'city', v_delivery.city,
    'address', v_address,
    'whatsapp_number', v_whatsapp,
    'fee_usd', v_delivery.fee_usd,
    'fee_ves', v_delivery.fee_ves::double precision,
    'paid', v_delivery.paid,
    'status', v_delivery.status
  );
end;
$$;

revoke execute on function public.request_home_exam_delivery(uuid, text, text, text, text) from public, anon, authenticated;
grant execute on function public.request_home_exam_delivery(uuid, text, text, text, text) to service_role;

-- 7. Service-role dispatch & blind-index helpers for Edge Function confirmation and email templates.
create or replace function public.get_certificate_for_dispatch(
  p_cert_id uuid,
  p_user_id uuid,
  p_payment_intent_id text default null
)
returns jsonb
language plpgsql
security definer
set search_path = public, private
as $$
declare
  v_row public.certificates%rowtype;
begin
  select * into v_row
    from public.certificates
   where cert_id = p_cert_id
     and buyer_user_id = p_user_id
     and (p_payment_intent_id is null or payment_intent_id = p_payment_intent_id)
   limit 1;

  if not found then
    return null;
  end if;

  return jsonb_build_object(
    'cert_id', v_row.cert_id,
    'status', v_row.status,
    'buyer_user_id', v_row.buyer_user_id,
    'payment_intent_id', v_row.payment_intent_id,
    'lock_expires_at', v_row.lock_expires_at,
    'holder_full_name', coalesce(private.decrypt_user_text(v_row.buyer_user_id, v_row.holder_full_name_enc), ''),
    'holder_cedula', coalesce(private.decrypt_user_text(v_row.buyer_user_id, v_row.holder_cedula_enc), ''),
    'certificate_grade', v_row.certificate_grade,
    'issued_at', v_row.issued_at,
    'entitlement_expires_at', v_row.entitlement_expires_at,
    'physical_claimed_at', v_row.physical_claimed_at,
    'office_address', v_row.office_address,
    'pickup_instructions', v_row.pickup_instructions,
    'pickup_code', case when v_row.status = 'ACTIVE_TEMP' then v_row.pickup_code else null end,
    'pass_token', case when v_row.status in ('ACTIVE_TEMP', 'PHYSICAL_CLAIMED') then v_row.pass_token else null end
  );
end;
$$;

revoke execute on function public.get_certificate_for_dispatch(uuid, uuid, text) from public, anon, authenticated;
grant execute on function public.get_certificate_for_dispatch(uuid, uuid, text) to service_role;

create or replace function public.get_home_exam_delivery_for_dispatch(
  p_cert_id uuid,
  p_user_id uuid
)
returns jsonb
language plpgsql
security definer
set search_path = public, private
as $$
declare
  v_row public.home_exam_deliveries%rowtype;
begin
  select * into v_row
    from public.home_exam_deliveries
   where cert_id = p_cert_id
     and buyer_user_id = p_user_id
   limit 1;

  if not found then
    return null;
  end if;

  return jsonb_build_object(
    'delivery_id', v_row.delivery_id,
    'cert_id', v_row.cert_id,
    'holder_full_name', coalesce(private.decrypt_user_text(v_row.buyer_user_id, v_row.holder_full_name_enc), ''),
    'holder_cedula', coalesce(private.decrypt_user_text(v_row.buyer_user_id, v_row.holder_cedula_enc), ''),
    'city', v_row.city,
    'address', coalesce(private.decrypt_user_text(v_row.buyer_user_id, v_row.address_enc), ''),
    'whatsapp_number', coalesce(private.decrypt_user_text(v_row.buyer_user_id, v_row.whatsapp_number_enc), ''),
    'fee_usd', v_row.fee_usd,
    'fee_ves', v_row.fee_ves::double precision,
    'paid', v_row.paid,
    'status', v_row.status
  );
end;
$$;

revoke execute on function public.get_home_exam_delivery_for_dispatch(uuid, uuid) from public, anon, authenticated;
grant execute on function public.get_home_exam_delivery_for_dispatch(uuid, uuid) to service_role;

create or replace function public.lookup_certificates_by_cedula_blind_idx(
  p_cedula text
)
returns table (
  cert_id uuid,
  status text,
  certificate_grade integer,
  issued_at timestamptz,
  entitlement_expires_at timestamptz
)
language plpgsql
security definer
set search_path = public, private
as $$
declare
  v_idx text := private.compute_cedula_blind_idx(p_cedula);
begin
  if v_idx is null then
    return;
  end if;

  return query
  select c.cert_id, c.status, c.certificate_grade, c.issued_at, c.entitlement_expires_at
    from public.certificates c
   where c.cedula_blind_idx = v_idx
     and c.status in ('RESERVED', 'ACTIVE_TEMP', 'PHYSICAL_CLAIMED')
   order by c.created_at desc;
end;
$$;

revoke execute on function public.lookup_certificates_by_cedula_blind_idx(text) from public, anon, authenticated;
grant execute on function public.lookup_certificates_by_cedula_blind_idx(text) to service_role;

-- 8. Cryptographic erasure (crypto-shredding) inside delete_user_certificate & delete_all_user_data.
create or replace function public.delete_user_certificate(
  p_cert_id uuid default null
)
returns jsonb
language plpgsql
security definer
set search_path = public, private
as $$
declare
  v_user_id uuid := auth.uid();
  v_target public.certificates%rowtype;
  v_next_status text;
  v_dek_shredded boolean := false;
begin
  if v_user_id is null then
    raise exception 'Authentication required' using errcode = '42501';
  end if;

  if p_cert_id is not null then
    select * into v_target
      from public.certificates
     where cert_id = p_cert_id
       and buyer_user_id = v_user_id
       and status in ('RESERVED', 'ACTIVE_TEMP', 'PHYSICAL_CLAIMED', 'EXPIRED')
     for update;
  else
    select * into v_target
      from public.certificates
     where buyer_user_id = v_user_id
       and status in ('RESERVED', 'ACTIVE_TEMP', 'PHYSICAL_CLAIMED', 'EXPIRED')
     order by updated_at desc
     limit 1
     for update;
  end if;

  if not found then
    return jsonb_build_object('deleted', false, 'cert_id', null);
  end if;

  delete from public.home_exam_deliveries
   where cert_id = v_target.cert_id
     and buyer_user_id = v_user_id;

  delete from public.triage_submissions
   where cert_id = v_target.cert_id
     and buyer_user_id = v_user_id;

  v_next_status := case
    when v_target.status = 'RESERVED' then 'AVAILABLE'
    else 'VOID'
  end;

  update public.certificates
     set status = v_next_status,
         buyer_user_id = null,
         buyer_email = null,
         buyer_email_enc = null,
         holder_full_name = '',
         holder_cedula = '',
         holder_full_name_enc = null,
         holder_cedula_enc = null,
         cedula_blind_idx = null,
         certificate_grade = 3,
         pickup_code = null,
         pickup_hash = null,
         pass_token = null,
         pickup_expires_at = null,
         lock_expires_at = null,
         issued_at = null,
         entitlement_expires_at = null,
         physical_claimed_at = null,
         claimed_by_staff_id = null,
         payment_intent_id = null,
         updated_at = now()
   where cert_id = v_target.cert_id
     and buyer_user_id = v_user_id;

  update public.certificate_audit_log
     set buyer_user_id = null,
         payment_intent_id = null
   where cert_id = v_target.cert_id
     and buyer_user_id = v_user_id;

  if not exists (select 1 from public.certificates where buyer_user_id = v_user_id)
     and not exists (select 1 from public.triage_submissions where buyer_user_id = v_user_id)
     and not exists (select 1 from public.home_exam_deliveries where buyer_user_id = v_user_id) then
    v_dek_shredded := private.delete_user_dek(v_user_id);
  end if;

  return jsonb_build_object(
    'deleted', true,
    'cert_id', v_target.cert_id,
    'dek_shredded', v_dek_shredded
  );
end;
$$;

revoke execute on function public.delete_user_certificate(uuid) from public, anon;
grant execute on function public.delete_user_certificate(uuid) to authenticated, service_role;

create or replace function public.delete_all_user_data()
returns jsonb
language plpgsql
security definer
set search_path = public, private
as $$
declare
  v_user_id uuid := auth.uid();
  v_del_deliveries integer := 0;
  v_del_triage integer := 0;
  v_del_certs integer := 0;
  v_dek_shredded boolean := false;
begin
  if v_user_id is null then
    raise exception 'Authentication required' using errcode = '42501';
  end if;

  delete from public.home_exam_deliveries
   where buyer_user_id = v_user_id;
  get diagnostics v_del_deliveries = row_count;

  delete from public.triage_submissions
   where buyer_user_id = v_user_id;
  get diagnostics v_del_triage = row_count;

  delete from public.certificate_idempotency_keys
   where buyer_user_id = v_user_id;

  update public.certificates
     set status = case
           when status = 'RESERVED' then 'AVAILABLE'
           else 'VOID'
         end,
         buyer_user_id = null,
         buyer_email = null,
         buyer_email_enc = null,
         holder_full_name = '',
         holder_cedula = '',
         holder_full_name_enc = null,
         holder_cedula_enc = null,
         cedula_blind_idx = null,
         certificate_grade = 3,
         pickup_code = null,
         pickup_hash = null,
         pass_token = null,
         pickup_expires_at = null,
         lock_expires_at = null,
         issued_at = null,
         entitlement_expires_at = null,
         physical_claimed_at = null,
         claimed_by_staff_id = null,
         payment_intent_id = null,
         updated_at = now()
   where buyer_user_id = v_user_id;
  get diagnostics v_del_certs = row_count;

  update public.certificate_audit_log
     set buyer_user_id = null,
         payment_intent_id = null
   where buyer_user_id = v_user_id;

  -- Crypto-shred: delete the user's Vault DEK so any residual backup ciphertext becomes unrecoverable.
  v_dek_shredded := private.delete_user_dek(v_user_id);

  return jsonb_build_object(
    'deleted_certificates', v_del_certs,
    'deleted_triage', v_del_triage,
    'deleted_deliveries', v_del_deliveries,
    'dek_shredded', v_dek_shredded
  );
end;
$$;

revoke execute on function public.delete_all_user_data() from public, anon;
grant execute on function public.delete_all_user_data() to authenticated, service_role;

-- 9. Automated retention reaper for PHI & delivery PII after physical issuance or expiry.
create or replace function public.purge_expired_pii(
  p_retention_days integer default 30
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_days integer := greatest(1, least(3650, coalesce(p_retention_days, 30)));
  v_cutoff timestamptz := now() - make_interval(days => v_days);
  v_purged_triage integer := 0;
  v_purged_deliveries integer := 0;
begin
  delete from public.triage_submissions t
   using public.certificates c
   where t.cert_id = c.cert_id
     and t.created_at < v_cutoff
     and (
       c.status in ('PHYSICAL_CLAIMED', 'EXPIRED', 'VOID')
       or (c.entitlement_expires_at is not null and c.entitlement_expires_at < v_cutoff)
     );
  get diagnostics v_purged_triage = row_count;

  delete from public.home_exam_deliveries d
   using public.certificates c
   where d.cert_id = c.cert_id
     and d.updated_at < v_cutoff
     and (
       d.status in ('COMPLETED', 'CANCELLED')
       or c.status in ('EXPIRED', 'VOID')
       or (c.entitlement_expires_at is not null and c.entitlement_expires_at < v_cutoff)
     );
  get diagnostics v_purged_deliveries = row_count;

  return jsonb_build_object(
    'purged_triage', v_purged_triage,
    'purged_deliveries', v_purged_deliveries,
    'retention_days', v_days
  );
end;
$$;

revoke execute on function public.purge_expired_pii(integer) from public, anon, authenticated;
grant execute on function public.purge_expired_pii(integer) to service_role;

do $$
begin
  if exists (select 1 from pg_namespace where nspname = 'cron') then
    perform cron.unschedule(jobid)
      from cron.job
     where jobname = 'purge-expired-pii';

    perform cron.schedule(
      'purge-expired-pii',
      '15 3 * * *',
      'select public.purge_expired_pii(30);'
    );
  end if;
end;
$$;
