-- Vision exam reporting view.
--
-- The triage questionnaire now screens three things, not just colour vision:
--   * colour vision   -> answers_json->>'color_vision_score'  (number of plates read, 0..3)
--   * distance acuity -> answers_json->>'acuity_score' and ->'acuity_pass'
--   * astigmatism     -> answers_json->>'astigmatism_answer'
--
-- The answers already travel through reserve_certificate's p_answers jsonb into
-- triage_submissions.answers_json, which validates only that the payload is a JSON object under
-- 16KB. No new column is needed: the payload is a free-form document and the scores are derived
-- from it. What is missing is a way to report on the values without casting free text in every
-- query, so this migration exposes a read-only view that does the casting once, in one place.
--
-- Additive only: it introduces a view and touches no existing table, function, or grant.

create or replace view public.triage_exam_results_view
with (security_invoker = true) as
select
  t.triage_id,
  t.cert_id,
  t.buyer_user_id,
  t.created_at,
  -- Graded exams. The casts are guarded so an unexpected value degrades the columns to null
  -- instead of failing the whole query.
  case
    when t.answers_json->>'color_vision_score' ~ '^[0-9]{1,2}$'
      then (t.answers_json->>'color_vision_score')::integer
    else null
  end as color_vision_score,
  case
    when t.answers_json->>'acuity_score' ~ '^[0-9]{1,2}$'
      then (t.answers_json->>'acuity_score')::integer
    else null
  end as acuity_score,
  -- Self-reported observations.
  t.answers_json->>'acuity_pass' as acuity_pass,
  t.answers_json->>'astigmatism_answer' as astigmatism_answer,
  t.answers_json->>'uses_glasses' as uses_glasses,
  t.answers_json->>'blood_type' as blood_type
from public.triage_submissions t;

revoke all on public.triage_exam_results_view from public, anon;
grant select on public.triage_exam_results_view to authenticated;
