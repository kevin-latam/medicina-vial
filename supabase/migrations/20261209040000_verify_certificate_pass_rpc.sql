-- Public read-only verification RPC for 3rd-party QR scans (traffic officers / inspectors).
-- Explicitly excludes serial_num, pickup_hash, pickup_code, buyer_email, and triage data.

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
    'issued_at_epoch_ms', (extract(epoch from v_row.issued_at) * 1000)::bigint,
    'entitlement_expires_at_epoch_ms', (extract(epoch from v_row.entitlement_expires_at) * 1000)::bigint,
    'office_address', v_row.office_address
  );
end;
$$;

revoke execute on function public.verify_certificate_pass(text) from public;
grant execute on function public.verify_certificate_pass(text) to anon, authenticated, service_role;
