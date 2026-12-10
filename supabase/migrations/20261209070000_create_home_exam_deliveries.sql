-- Home medical exam delivery requests linked 1:1 to an active temporary certificate.

create table if not exists public.home_exam_deliveries (
  delivery_id uuid primary key default gen_random_uuid(),
  cert_id uuid not null unique references public.certificates(cert_id) on delete cascade,
  buyer_user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  holder_full_name text not null default '',
  holder_cedula text not null default '',
  city text not null default 'Distrito Capital',
  address text not null,
  whatsapp_number text not null,
  fee_usd integer not null default 15,
  paid boolean not null default false,
  payment_reference text,
  status text not null default 'SCHEDULED_PENDING'
    check (status in ('PENDING_PAYMENT', 'SCHEDULED_PENDING', 'DISPATCHED', 'COMPLETED', 'CANCELLED')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists home_exam_deliveries_buyer_idx
  on public.home_exam_deliveries (buyer_user_id, status);

alter table public.home_exam_deliveries enable row level security;

drop policy if exists "Users can read own home exam deliveries" on public.home_exam_deliveries;
create policy "Users can read own home exam deliveries"
on public.home_exam_deliveries
for select
to authenticated
using (buyer_user_id = auth.uid());

grant select on public.home_exam_deliveries to authenticated;
revoke all on public.home_exam_deliveries from anon;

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
    true,
    v_pay_ref,
    'SCHEDULED_PENDING'
  )
  on conflict (cert_id) do update
     set city = excluded.city,
         address = excluded.address,
         whatsapp_number = excluded.whatsapp_number,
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
    'paid', v_delivery.paid,
    'status', v_delivery.status
  );
end;
$$;

revoke execute on function public.request_home_exam_delivery(uuid, text, text, text, text) from public, anon;
grant execute on function public.request_home_exam_delivery(uuid, text, text, text, text) to authenticated, service_role;
