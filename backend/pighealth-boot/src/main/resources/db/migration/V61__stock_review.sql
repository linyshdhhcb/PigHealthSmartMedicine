alter table work_item drop constraint work_item_kind_check,
 add check(kind in ('INVITATION','HANDOVER','REVIEW','DUTY','INSPECTION','INCIDENT','INFO','CONSULT','EXECUTION','CASE','DOCUMENT_REVIEW','CATALOG_REVIEW','RX_REVIEW','RX_EXECUTION','PREVENTION','STOCK_REVIEW')),
 add check(kind<>'STOCK_REVIEW' or (space='FARM' and queue is not distinct from 'MANAGER' and role is null and pen_id is null));

create table stock_review(
 id uuid primary key default gen_random_uuid(),
 farm_id uuid not null references farm,
 event_id uuid not null,
 foreign key(farm_id,event_id) references stock_event(farm_id,id),
 requested_by uuid not null references account,
 requested_at timestamptz not null default clock_timestamp(),
 effective_count integer not null check(effective_count>0),
 proposed_count integer not null check(proposed_count>=0 and proposed_count<>effective_count),
 reason text not null,
 initial_snapshot jsonb not null,
 status text not null default 'OPEN' check(status in ('OPEN','VERIFIED','DISMISSED')),
 row_version bigint not null default 1,
 resolved_by uuid references account,
 resolved_at timestamptz,
 resolution text,
 final_snapshot jsonb,
 check(num_nonnulls(resolved_by,resolved_at,resolution,final_snapshot)=case when status='OPEN' then 0 else 4 end)
);
create unique index one_stock_review on stock_review(event_id) where status='OPEN';
create index stock_review_farm on stock_review(farm_id,requested_at desc);
create trigger capture after insert or update on stock_review for each row execute function capture_change();

-- Return identifiers and states only, never clinical or prescription text.
create function stock_review_snapshot(f uuid,k uuid) returns jsonb language sql stable as $$
 select jsonb_agg(jsonb_build_object('batch',h.code,'pen',p.name,'batchId',m.batch_id,'penId',m.pen_id,
  'direction',sign(m.delta),'count',b.head_count,'version',b.location_version,
  'tasks',coalesce((select jsonb_agg(to_jsonb(q) order by q.kind,q.id) from (
    select 'INSPECTION' kind,t.id,t.status from inspection_task t join inspection_plan a on a.id=t.plan_id
      where a.batch_id=h.id and a.pen_id=p.id and (t.slot_start>=m.happened_at or t.status in ('PENDING','MOVED','STARTED') or t.location_version=b.location_version)
    union all select 'INCIDENT',i.id,i.status from incident i where i.batch_id=h.id and i.pen_id=p.id
      and (greatest(i.received_at,i.occurred_at)>=m.happened_at or (i.snapshot->>'location_version')::bigint=b.location_version)
    union all select 'EXECUTION',t.id,t.status from execution_task t join care_plan a on a.id=t.plan_id
      join incident i on i.id=a.incident_id where i.batch_id=h.id and coalesce(a.target_pen_id,i.pen_id)=p.id
    union all select 'RX',a.id,a.status from prescription a join incident i on i.id=a.incident_id
      where i.batch_id=h.id and coalesce(a.target_pen_id,i.pen_id)=p.id
    union all select 'PREVENTION',t.id,t.status from prevention_target t join prevention_plan a on a.id=t.plan_id
      where a.batch_id=h.id and (t.pen_id=p.id or exists(select from prevention_revision r where r.target_id=t.id and r.pen_id=p.id))
    union all select 'MOVEMENT',e.id,e.type from stock_entry x join stock_event e on e.id=x.event_id
      where x.batch_id=h.id and x.pen_id=p.id and e.id<>k and e.corrects_id is distinct from k and e.happened_at>=m.happened_at
  ) q),'[]'::jsonb)) order by m.delta)
 from stock_movement m join batch_balance b using(farm_id,batch_id,pen_id)
 join herd_batch h on h.id=m.batch_id join pen p on p.id=m.pen_id
 where m.id=k and m.farm_id=f
$$;

alter function audit_entity_fields(text,jsonb) rename to audit_movement_fields;
create function audit_entity_fields(entity_name text,data jsonb) returns jsonb language sql immutable as $$
 select audit_movement_fields(entity_name,data) || case when entity_name='stock_review' then
 jsonb_build_object('event_id',data->'event_id','effective_count',data->'effective_count','proposed_count',data->'proposed_count',
 'requested_by',data->'requested_by','resolved_by',data->'resolved_by') else '{}'::jsonb end
$$;
