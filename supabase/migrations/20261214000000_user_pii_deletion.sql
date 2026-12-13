-- Self-service PII & certificate erasure RPCs (right to be forgotten / user drawer actions).
--
-- 1. delete_user_certificate(p_cert_id):
--    Deletes/invalidates a single certificate owned by auth.uid() along with its medical triage
--    submission and home-exam delivery PII.
--    - If the certificate was RESERVED (never paid), it is returned to AVAILABLE inventory cleanly.
--    - If it was ACTIVE_TEMP / PHYSICAL_CLAIMED / EXPIRED, it transitions to VOID so its pass_token
--      and serial cannot be reused or verified, and all holder PII is wiped.
--
-- 2. delete_all_user_data():
--    Wipes all certificates, triage submissions, home-exam deliveries, idempotency entries, and
--    redacts audit-log user references belonging to auth.uid().
--
-- Note: certificate_audit_log is scrubbed AFTER updating certificates because
-- trg_certificates_status_audit inserts an audit row on status transitions using
-- coalesce(new.buyer_user_id, old.buyer_user_id).

create or replace function public.delete_user_certificate(
  p_cert_id uuid default null
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_user_id uuid := auth.uid();
  v_target public.certificates%rowtype;
  v_next_status text;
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
         holder_full_name = '',
         holder_cedula = '',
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

  return jsonb_build_object('deleted', true, 'cert_id', v_target.cert_id);
end;
$$;

revoke execute on function public.delete_user_certificate(uuid) from public, anon;
grant execute on function public.delete_user_certificate(uuid) to authenticated, service_role;

create or replace function public.delete_all_user_data()
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_user_id uuid := auth.uid();
  v_del_deliveries integer := 0;
  v_del_triage integer := 0;
  v_del_certs integer := 0;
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
         holder_full_name = '',
         holder_cedula = '',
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

  return jsonb_build_object(
    'deleted_certificates', v_del_certs,
    'deleted_triage', v_del_triage,
    'deleted_deliveries', v_del_deliveries
  );
end;
$$;

revoke execute on function public.delete_all_user_data() from public, anon;
grant execute on function public.delete_all_user_data() to authenticated, service_role;
