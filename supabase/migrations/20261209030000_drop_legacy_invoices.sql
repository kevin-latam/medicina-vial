-- Remove legacy invoices table now that Medicina Vial uses certificates + triage_submissions.
drop table if exists public.invoices cascade;
