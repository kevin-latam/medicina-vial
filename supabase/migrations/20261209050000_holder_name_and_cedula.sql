-- Add holder_full_name (APELLIDOS, NOMBRES) and holder_cedula (V/E XX.XXX.XXX)
-- to certificates & triage_submissions, and expose them in user_certificates_view
-- and verify_certificate_pass (still excluding serial_num, pickup_hash, pickup_code).

alter table public.certificates
  add column if not exists holder_full_name text not null default '',
  add column if not exists holder_cedula text not null default '';

alter table public.triage_submissions
  add column if not exists holder_full_name text not null default '',
  add column if not exists holder_cedula text not null default '';

drop view if exists public.user_certificates_view;
create view public.user_certificates_view
with (security_invoker = true) as
select
  c.cert_id,
  c.status,
  c.holder_full_name,
  c.holder_cedula,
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

revoke all on public.user_certificates_view from public, anon;
grant select on public.user_certificates_view to authenticated;

drop function if exists public.reserve_certificate(date, text, jsonb, text);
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
         holder_full_name = trim(coalesce(p_full_name, '')),
         holder_cedula = trim(coalesce(p_cedula, '')),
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
    v_cert_id, v_user_id, trim(coalesce(p_full_name, '')), trim(coalesce(p_cedula, '')),
    p_date_of_birth, p_biological_sex, coalesce(p_answers, '{}'::jsonb)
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

revoke execute on function public.reserve_certificate(text, text, date, text, jsonb, text) from public, anon;
grant execute on function public.reserve_certificate(text, text, date, text, jsonb, text) to authenticated, service_role;

create or replace function public.verify_certificate_pass(
  p_pass_token text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_row public.certificates%rowtype;
  v_is_owned boolean;
  v_not_expired boolean;
  v_valid boolean;
  v_effective_status text;
begin
  if p_pass_token is null or length(trim(p_pass_token)) = 0 then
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
   where pass_token = trim(p_pass_token)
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

  return jsonb_build_object(
    'valid', v_valid,
    'status', v_effective_status,
    'cert_ref', upper(left(v_row.cert_id::text, 8)),
    'holder_full_name', v_row.holder_full_name,
    'holder_cedula', v_row.holder_cedula,
    'issued_at_epoch_ms', (extract(epoch from v_row.issued_at) * 1000)::bigint,
    'entitlement_expires_at_epoch_ms', (extract(epoch from v_row.entitlement_expires_at) * 1000)::bigint,
    'office_address', v_row.office_address
  );
end;
$$;

revoke execute on function public.verify_certificate_pass(text) from public;
grant execute on function public.verify_certificate_pass(text) to anon, authenticated, service_role;
