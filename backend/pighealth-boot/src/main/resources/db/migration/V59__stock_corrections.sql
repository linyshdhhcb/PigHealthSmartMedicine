alter table stock_event add column corrects_id uuid,add column corrected_count integer,add column correction_no bigint,
 add foreign key(farm_id,corrects_id) references stock_event(farm_id,id),
 add check(case when type='CORRECTION' then corrects_id is not null and corrects_id<>id
  and corrected_count is not null and corrected_count>=0 and correction_no is not null and correction_no>0
  else corrects_id is null and corrected_count is null and correction_no is null end);
create unique index stock_correction_order on stock_event(corrects_id,correction_no) where corrects_id is not null;
create index stock_position_events on stock_entry(farm_id,batch_id,pen_id,event_id);
create trigger immutable_stock_event before update or delete or truncate on stock_event for each statement execute function reject_audit_edit();
create trigger immutable_stock_entry before update or delete or truncate on stock_entry for each statement execute function reject_audit_edit();
create trigger capture after insert on stock_event for each row execute function capture_change();

create view stock_movement as
select e.*,coalesce(c.correction_no,0)+1 as version,coalesce(c.corrected_count,abs(l.delta)) as effective_count,
 l.batch_id,l.pen_id,l.delta,l.resulting_count
from stock_event e join stock_entry l on l.event_id=e.id
left join lateral (select corrected_count,correction_no from stock_event z where z.corrects_id=e.id
 order by correction_no desc limit 1) c on true;

-- Refuse to reinterpret later movements, recorded observations or execution facts.
create function stock_conflict(k uuid,b uuid,p uuid,at_time timestamptz) returns boolean language sql stable as $$
 select exists(
 select from stock_entry l join stock_event e on e.id=l.event_id
 where l.batch_id=b and l.pen_id=p and e.happened_at>=at_time and e.id<>k and e.corrects_id is distinct from k
 union all select from incident where batch_id=b and pen_id=p and received_at>=at_time
 union all select from inspection_record r join inspection_task t on t.id=r.task_id join inspection_plan a on a.id=t.plan_id
 where a.batch_id=b and a.pen_id=p and (r.observed_at>=at_time or t.slot_start>=at_time)
 union all select from execution_record r join execution_task t on t.id=r.task_id join care_plan a on a.id=t.plan_id
 join incident i on i.id=a.incident_id where i.batch_id=b and coalesce(a.target_pen_id,i.pen_id)=p and r.created_at>=at_time
 union all select from prescription_event r join prescription a on a.id=r.prescription_id join incident i on i.id=a.incident_id
 where i.batch_id=b and coalesce(a.target_pen_id,i.pen_id)=p and r.created_at>=at_time
 union all select from prevention_execution r join prevention_revision v on v.target_id=r.target_id and v.revision=r.revision
 join prevention_target t on t.id=r.target_id join prevention_plan a on a.id=t.plan_id
 where a.batch_id=b and v.pen_id=p and r.created_at>=at_time
 )
$$;

create or replace function plan_positions(case_key uuid, vet_key uuid)
returns table(incident_id uuid,pen_id uuid,house_name text,pen_name text,batch_code text,
 head_count integer,location_version bigint,original boolean)
language sql stable as $$
 with recursive reach(source,farm,batch,origin,location,at_time) as (
  select i.id,i.farm_id,i.batch_id,i.pen_id,i.pen_id,i.occurred_at
  from case_incident l join incident i on i.id=l.incident_id and i.farm_id=l.farm_id
  join clinical_case k on k.id=l.case_id and k.owner_vet_id=vet_key
  where l.case_id=case_key and l.ended_at is null
  union
  select r.source,r.farm,r.batch,r.origin,d.pen_id,e.happened_at
  from reach r join stock_entry s on s.farm_id=r.farm and s.batch_id=r.batch and s.pen_id=r.location and s.delta<0
  join stock_event e on e.id=s.event_id and e.type='TRANSFER' and not exists(select from stock_event z where z.corrects_id=e.id and z.corrected_count=0) and e.happened_at>r.at_time
  join stock_entry d on d.farm_id=r.farm and d.event_id=e.id and d.batch_id=r.batch and d.delta>0
 )
 select distinct r.source,h.pen_id,h.house_name::text,h.pen_name::text,h.batch_code::text,
 h.head_count,h.location_version,r.origin=h.pen_id
 from reach r join health_position h on h.farm_id=r.farm and h.batch_id=r.batch and h.pen_id=r.location
 join duty_candidate c on c.farm_id=h.farm_id and c.pen_id=h.pen_id and c.role='VET' and c.account_id=vet_key
$$;

create or replace function prevention_positions(target_key uuid, vet_key uuid)
returns table(pen_id uuid) language sql stable as $$
 with recursive reach(farm,batch,location,at_time) as (
  select t.farm_id,t.batch_id,t.pen_id,r.created_at
  from prevention_state t join prevention_revision r on r.target_id=t.id and r.revision=t.revision
  where t.id=target_key and t.owner_vet_id=vet_key and t.vet_ok and t.status in ('READY','ASSIGNED','HOLD')
  union
  select r.farm,r.batch,d.pen_id,e.happened_at
  from reach r join stock_entry s on s.farm_id=r.farm and s.batch_id=r.batch and s.pen_id=r.location and s.delta<0
  join stock_event e on e.id=s.event_id and e.type='TRANSFER' and not exists(select from stock_event z where z.corrects_id=e.id and z.corrected_count=0) and e.happened_at>r.at_time
  join stock_entry d on d.farm_id=r.farm and d.event_id=e.id and d.batch_id=r.batch and d.delta>0
 )
 select distinct r.location from reach r
 join prevention_target t on t.id=target_key
 join health_position h on h.farm_id=r.farm and h.batch_id=r.batch and h.pen_id=r.location
 join duty_candidate c on c.farm_id=r.farm and c.pen_id=r.location and c.role='VET' and c.account_id=vet_key
 where h.head_count>=t.target_count-t.completed and not exists(
  select from prevention_target other where other.plan_id=t.plan_id and other.id<>t.id and other.pen_id=r.location)
$$;
