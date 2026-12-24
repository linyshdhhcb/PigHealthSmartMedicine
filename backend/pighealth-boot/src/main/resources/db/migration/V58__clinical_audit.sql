-- Keep free text, medication details, attachments and snapshots out of the audit projection.
create function audit_entity_fields(entity_name text, data jsonb) returns jsonb language sql immutable as $$
 select coalesce(audit_fields(data),'{}'::jsonb) || coalesce(jsonb_object_agg(key,value),'{}'::jsonb)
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
  else array[]::text[] end)
$$;

create or replace function capture_change() returns trigger language plpgsql as $$
declare
    trace uuid := nullif(current_setting('muzhi.trace', true),'')::uuid;
    scope_id uuid;
begin
    if trace is null then return new; end if;
    if tg_table_name='farm' then
        scope_id := null;
    else
        scope_id := (to_jsonb(new)->>'farm_id')::uuid;
    end if;
    insert into audit_change(request_id,farm_id,entity,before_state,after_state)
    values(trace,scope_id,tg_table_name,case when tg_op='UPDATE' then audit_entity_fields(tg_table_name,to_jsonb(old)) end,
           audit_entity_fields(tg_table_name,to_jsonb(new)));
    return new;
end $$;
