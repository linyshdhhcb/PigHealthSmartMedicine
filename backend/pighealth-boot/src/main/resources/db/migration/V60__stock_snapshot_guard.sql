-- A command can be received after the movement even if the transaction began earlier.
alter table incident alter column received_at set default clock_timestamp();
drop function stock_conflict(uuid,uuid,uuid,timestamptz);
create or replace function stock_conflict(k uuid,b uuid,p uuid,at_time timestamptz,v bigint) returns boolean language sql stable as $$
 select exists(
 select from stock_entry l join stock_event e on e.id=l.event_id
 where l.batch_id=b and l.pen_id=p and e.happened_at>=at_time and e.id<>k and e.corrects_id is distinct from k
 union all select from incident where batch_id=b and pen_id=p and
 (greatest(received_at,occurred_at)>=at_time or (snapshot->>'location_version')::bigint=v)
 union all select from inspection_record r join inspection_task t on t.id=r.task_id join inspection_plan a on a.id=t.plan_id
 where a.batch_id=b and a.pen_id=p and (r.observed_at>=at_time or t.slot_start>=at_time or t.location_version=v)
 union all select from execution_record r join execution_task t on t.id=r.task_id join care_plan a on a.id=t.plan_id
 join incident i on i.id=a.incident_id where i.batch_id=b and coalesce(a.target_pen_id,i.pen_id)=p and r.created_at>=at_time
 union all select from prescription_event r join prescription a on a.id=r.prescription_id join incident i on i.id=a.incident_id
 where i.batch_id=b and coalesce(a.target_pen_id,i.pen_id)=p and r.created_at>=at_time
 union all select from prevention_execution r join prevention_revision v on v.target_id=r.target_id and v.revision=r.revision
 join prevention_target t on t.id=r.target_id join prevention_plan a on a.id=t.plan_id
 where a.batch_id=b and v.pen_id=p and r.created_at>=at_time
 )
$$;

alter function audit_entity_fields(text,jsonb) rename to audit_clinical_fields;
create function audit_entity_fields(entity_name text,data jsonb) returns jsonb language sql immutable as $$
 select audit_clinical_fields(entity_name,data) ||
 case entity_name
 when 'stock_event' then jsonb_build_object('type',data->'type','corrects_id',data->'corrects_id',
    'corrected_count',data->'corrected_count','correction_no',data->'correction_no','actor',data->'actor')
 when 'stock_entry' then jsonb_build_object('event_id',data->'event_id','resulting_count',data->'resulting_count')
 else '{}'::jsonb end
$$;
