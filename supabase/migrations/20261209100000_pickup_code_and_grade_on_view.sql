-- Persist owner-visible pickup_code (only while ACTIVE_TEMP; never in verify_certificate_pass)
-- and certificate_grade (1..5) so the certificate list displays grade & expiry and the
-- pickup code + copy button never disappear on reload.

alter table public.certificates
  add column if not exists pickup_code text,
  add column if not exists certificate_grade integer not null default 3;

drop view if exists public.user_certificates_view;
create view public.user_certificates_view
with (security_invoker = true) as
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
  v_grade integer := 3;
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

  if p_answers ? 'certificate_grade' then
    v_grade := greatest(1, least(5, (p_answers->>'certificate_grade')::integer));
  end if;

  v_payment_intent_id := 'pi_' || replace(gen_random_uuid()::text, '-', '');

  update public.certificates
     set status = 'RESERVED',
         buyer_user_id = v_user_id,
         holder_full_name = trim(coalesce(p_full_name, '')),
         holder_cedula = trim(coalesce(p_cedula, '')),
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

drop function if exists public.confirm_certificate(uuid, text, text, text, integer);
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
begin
  update public.certificates
     set status = 'ACTIVE_TEMP',
         issued_at = now(),
         pickup_hash = p_pickup_hash,
         pickup_code = p_pickup_code,
         pass_token = p_pass_token,
         entitlement_expires_at = now() + make_interval(days => greatest(1, least(365, p_ttl_days))),
         updated_at = now()
   where cert_id = p_cert_id
     and payment_intent_id = p_payment_intent_id
     and status = 'RESERVED';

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
