-- Remotely editable service pricing table in Bolívares (VES):
--   code = 'base'     -> Certificado Médico Vial Temporal
--   code = 'delivery' -> Examen médico a domicilio
-- Readable by anon/authenticated; editable only via Supabase Dashboard / service_role.

create table if not exists public.service_pricing (
  code text primary key check (code in ('base', 'delivery')),
  label_es text not null,
  amount_ves numeric(12, 2) not null check (amount_ves >= 0),
  updated_at timestamptz not null default now()
);

insert into public.service_pricing (code, label_es, amount_ves) values
  ('base', 'Certificado Médico Vial Temporal', 1200.00),
  ('delivery', 'Examen médico a domicilio', 900.00)
on conflict (code) do nothing;

alter table public.service_pricing enable row level security;

drop policy if exists "Anyone can read service pricing" on public.service_pricing;
create policy "Anyone can read service pricing"
on public.service_pricing
for select
to anon, authenticated
using (true);

grant select on public.service_pricing to anon, authenticated;

alter table public.home_exam_deliveries
  add column if not exists fee_ves numeric(12, 2) not null default 900.00;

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
  v_user_id uuid := auth.uid();
  v_cert public.certificates%rowtype;
  v_delivery public.home_exam_deliveries%rowtype;
  v_pay_ref text;
  v_delivery_ves numeric(12, 2);
begin
  if v_user_id is null then
    raise exception 'Authentication required';
  end if;

  select * into v_cert
    from public.certificates
   where cert_id = p_cert_id
     and buyer_user_id = v_user_id
     and status in ('ACTIVE_TEMP', 'PHYSICAL_CLAIMED');

  if not found then
    raise exception 'Active certificate not found for user';
  end if;

  select amount_ves into v_delivery_ves
    from public.service_pricing
   where code = 'delivery';
  v_delivery_ves := coalesce(v_delivery_ves, 900.00);

  v_pay_ref := coalesce(nullif(trim(p_payment_reference), ''), 'dom_' || replace(gen_random_uuid()::text, '-', ''));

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
    v_user_id,
    v_cert.holder_full_name,
    v_cert.holder_cedula,
    coalesce(nullif(trim(p_city), ''), 'Distrito Capital'),
    trim(p_address),
    trim(p_whatsapp),
    15,
    v_delivery_ves,
    true,
    v_pay_ref,
    'SCHEDULED_PENDING'
  )
  on conflict (cert_id) do update
     set city = excluded.city,
         address = excluded.address,
         whatsapp_number = excluded.whatsapp_number,
         fee_ves = excluded.fee_ves,
         paid = true,
         payment_reference = excluded.payment_reference,
         status = 'SCHEDULED_PENDING',
         updated_at = now()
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

revoke execute on function public.request_home_exam_delivery(uuid, text, text, text, text) from public, anon;
grant execute on function public.request_home_exam_delivery(uuid, text, text, text, text) to authenticated, service_role;
