-- Keep generic audit_fields for direct callers. Preserve JSON nulls on missing stock keys.
create or replace function audit_entity_fields(entity_name text,data jsonb)
returns jsonb language sql immutable as $$
select (select coalesce(audit_fields(data),'{}'::jsonb) || coalesce(jsonb_object_agg(key,value),'{}'::jsonb)
 from jsonb_each(data)
 where key=any(case
  when entity_name='role_grant' then array['granted_by','granted_at','vet_verified_at']
  when entity_name in ('case_handover','prevention_handover') then array['case_id','previous_vet','next_vet','manager','changed_at','plan_version']
  when entity_name='clinical_case' then array['owner_vet_id','current_round_id']
  when entity_name='case_incident' then array['case_id','linked_at','ended_at']
  when entity_name='case_round' then array['case_id','opened_at','closed_at']
  when entity_name='case_note' then array['case_id','round_id','author_id']
  when entity_name='case_follow_up' then array['case_id','round_id','author_id','decision','case_version']
  when entity_name='consultation' then array['case_id','invited_vet_id']
  when entity_name='care_plan' then array['case_id','round_id','revision','worker_id','signed_by','signed_at','target_pen_id']
  when entity_name in ('execution_task','plan_step') then array['ordinal','worker_id']
  when entity_name='prescription' then array['case_id','round_id','revision','author_id','reviewer_id','worker_id','target_pen_id']
  when entity_name='prescription_review' then array['prescription_id','author_id','reviewer_id','decision']
  when entity_name='prescription_event' then array['prescription_id','actor','action']
  when entity_name='prevention_plan' then array['owner_vet_id']
  when entity_name='prevention_target' then array['revision','target_count','completed','assignee_id','window_start','window_end']
  when entity_name='prevention_revision' then array['revision','target_id','remaining','window_start','window_end']
  when entity_name='prevention_assignment' then array['revision','target_id','dispatcher','assignee_id','assigned_at']
  when entity_name='prevention_execution' then array['revision','target_id','actor','completed']
  else array[]::text[] end))
 || case entity_name
 when 'stock_event' then jsonb_build_object('type',data->'type','corrects_id',data->'corrects_id',
    'corrected_count',data->'corrected_count','correction_no',data->'correction_no','actor',data->'actor')
 when 'stock_entry' then jsonb_build_object('event_id',data->'event_id','resulting_count',data->'resulting_count')
 when 'stock_review' then
 jsonb_build_object('event_id',data->'event_id','effective_count',data->'effective_count','proposed_count',data->'proposed_count',
 'requested_by',data->'requested_by','resolved_by',data->'resolved_by')
 when 'inspection_plan' then
 jsonb_build_object('previous_id',data->'previous_id','series_id',data->'series_id','revision',data->'revision',
 'member_id',data->'member_id','cadence_days',data->'cadence_days','deadline_minutes',data->'deadline_minutes',
 'revised_by',data->'revised_by')
 else '{}'::jsonb end
 || case when entity_name='case_note' and data->>'kind'='OPINION'
 then jsonb_build_object('consultation_id',data->'consultation_id') else '{}'::jsonb end
$$;

drop function audit_inspection_fields(text,jsonb) restrict;
drop function audit_stock_review_fields(text,jsonb) restrict;
drop function audit_movement_fields(text,jsonb) restrict;
drop function audit_clinical_fields(text,jsonb) restrict;
