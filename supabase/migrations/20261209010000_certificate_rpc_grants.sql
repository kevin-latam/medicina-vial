-- Follow-up migration: explicit least-privilege GRANT/REVOKE permissions for
-- certificate view and RPCs so authenticated clients can reserve/release while
-- confirm/claim/reap remain restricted to service_role only.

revoke all on public.user_certificates_view from public, anon;
grant select on public.user_certificates_view to authenticated;

revoke execute on function public.reserve_certificate(date, text, jsonb, text) from public, anon;
grant execute on function public.reserve_certificate(date, text, jsonb, text) to authenticated;

revoke execute on function public.release_certificate(uuid, text) from public, anon;
grant execute on function public.release_certificate(uuid, text) to authenticated;

revoke execute on function public.confirm_certificate(uuid, text, text, text, integer) from public, anon, authenticated;
grant execute on function public.confirm_certificate(uuid, text, text, text, integer) to service_role;

revoke execute on function public.claim_physical_certificate(text, text) from public, anon, authenticated;
grant execute on function public.claim_physical_certificate(text, text) to service_role;

revoke execute on function public.reap_expired_locks() from public, anon, authenticated;
grant execute on function public.reap_expired_locks() to service_role;
