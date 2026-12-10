-- Switch temporary digital certificate validity to 30 days (configurable p_ttl_days).

drop function if exists public.confirm_certificate(uuid, text, text, text, integer);
create or replace function public.confirm_certificate(
  p_cert_id uuid,
  p_payment_intent_id text,
  p_pickup_hash text,
  p_pass_token text,
  p_ttl_days integer default 30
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

revoke execute on function public.confirm_certificate(uuid, text, text, text, integer) from public, anon, authenticated;
grant execute on function public.confirm_certificate(uuid, text, text, text, integer) to service_role;
