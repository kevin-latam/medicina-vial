-- Production SQL hardening:
-- 1) Partial unique index: max 1 active RESERVED lock per user (prevents serial hoarding).
-- 2) Append-only certificate_audit_log + AFTER UPDATE trigger on status transitions.
-- 3) Scheduled pg_cron job (every 5 min) for reap_expired_locks() when pg_cron is available.

create unique index if not exists certificates_one_lock_per_user_uidx
  on public.certificates (buyer_user_id)
  where status = 'RESERVED' and buyer_user_id is not null;

create table if not exists public.certificate_audit_log (
  audit_id bigserial primary key,
  cert_id uuid not null references public.certificates(cert_id) on delete cascade,
  old_status text not null,
  new_status text not null,
  buyer_user_id uuid,
  payment_intent_id text,
  changed_at timestamptz not null default now()
);

create index if not exists certificate_audit_log_cert_idx
  on public.certificate_audit_log (cert_id, changed_at desc);

alter table public.certificate_audit_log enable row level security;
revoke all on public.certificate_audit_log from public, anon, authenticated;
grant select, insert on public.certificate_audit_log to service_role;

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
      payment_intent_id
    ) values (
      new.cert_id,
      old.status,
      new.status,
      coalesce(new.buyer_user_id, old.buyer_user_id),
      coalesce(new.payment_intent_id, old.payment_intent_id)
    );
  end if;
  return new;
end;
$$;

drop trigger if exists trg_certificates_status_audit on public.certificates;
create trigger trg_certificates_status_audit
  after update of status on public.certificates
  for each row
  execute function public.log_certificate_status_change();

-- Schedule reap_expired_locks() every 5 minutes if pg_cron is enabled on this project.
do $$
begin
  if exists (select 1 from pg_namespace where nspname = 'cron') then
    perform cron.unschedule(jobid)
      from cron.job
     where jobname = 'reap-expired-certificate-locks';

    perform cron.schedule(
      'reap-expired-certificate-locks',
      '*/5 * * * *',
      'select public.reap_expired_locks();'
    );
  end if;
end;
$$;
