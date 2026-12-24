-- Keep the original incident immutable. A plan can target a reachable position of its batch.
alter table care_plan add column target_pen_id uuid, add column target_snapshot jsonb,
 add foreign key(farm_id,target_pen_id) references pen(farm_id,id),
 add check((target_pen_id is null)=(target_snapshot is null));

create index stock_entry_transfer_path on stock_entry(farm_id,batch_id,pen_id,event_id) where delta<0;

create function plan_positions(case_key uuid, vet_key uuid)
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
  join stock_event e on e.id=s.event_id and e.type='TRANSFER' and e.happened_at>r.at_time
  join stock_entry d on d.farm_id=r.farm and d.event_id=e.id and d.batch_id=r.batch and d.delta>0
 )
 select distinct r.source,h.pen_id,h.house_name::text,h.pen_name::text,h.batch_code::text,
 h.head_count,h.location_version,r.origin=h.pen_id
 from reach r join health_position h on h.farm_id=r.farm and h.batch_id=r.batch and h.pen_id=r.location
 join duty_candidate c on c.farm_id=h.farm_id and c.pen_id=h.pen_id and c.role='VET' and c.account_id=vet_key
$$;

create function guard_plan_position() returns trigger language plpgsql as $$
begin
 if (old.target_pen_id,old.target_snapshot,old.location_version,old.incident_id)
    is distinct from (new.target_pen_id,new.target_snapshot,new.location_version,new.incident_id)
 then raise exception 'immutable plan position'; end if;
 return new;
end $$;
create trigger immutable_plan_position before update on care_plan
 for each row execute function guard_plan_position();

create or replace view accessible_case as
select k.* from clinical_case k where status='OPEN' and not exists(
 select from case_incident l join incident i on i.id=l.incident_id
 where l.case_id=k.id and l.ended_at is null and not exists(
 select from duty_candidate c where c.farm_id=k.farm_id and c.pen_id=i.pen_id
 and c.role='VET' and c.account_id=k.owner_vet_id))
 and not exists(
  select from care_plan p where p.case_id=k.id and p.target_pen_id is not null and p.signed_at is not null
  and not exists(select from duty_candidate c where c.farm_id=p.farm_id and c.pen_id=p.target_pen_id
    and c.role='VET' and c.account_id=k.owner_vet_id));

create or replace view care_task_scope as
 select t.id,t.farm_id,t.status,t.plan_id,p.revision,p.status as plan_status,p.case_id,p.round_id,
 s.content,s.feedback_required,s.due_at,p.signed_at,p.location_version,coalesce(p.target_pen_id,i.pen_id) pen_id,
 coalesce(p.target_snapshot,i.snapshot)->>'batch_code' batch,coalesce(p.target_snapshot,i.snapshot)->>'house_name' house,coalesce(p.target_snapshot,i.snapshot)->>'pen_name' pen,
 coalesce(h.location_version=p.location_version,false) as valid_position,
 k.case_no,k.owner_vet_id,w.id work_id,w.row_version,w.assignee,w.current_status,a.login_norm,t.ordinal
 from execution_task t join care_plan p on p.id=t.plan_id
 join plan_step s on s.plan_id=t.plan_id and s.farm_id=t.farm_id and s.ordinal=t.ordinal
 join clinical_case k on k.id=p.case_id join incident i on i.id=p.incident_id
 join work_state w on w.kind='EXECUTION' and w.source_id=t.id
 left join account a on a.id=w.assignee
 left join health_position h on h.farm_id=i.farm_id and h.batch_id=i.batch_id and h.pen_id=coalesce(p.target_pen_id,i.pen_id);

create or replace function stop_moved_execution() returns trigger language plpgsql as $$
declare item record;
begin
 for item in select distinct t.case_id,t.plan_id from care_task_scope t
 join care_plan p on p.id=t.plan_id join incident i on i.id=p.incident_id
 where t.farm_id=new.farm_id and t.pen_id=new.pen_id and i.batch_id=new.batch_id
 and t.location_version<>new.location_version and t.plan_status='ACTIVE'
 and t.status in ('PENDING','STARTED','BLOCKED') loop
  update execution_task set status='PAUSED' where plan_id=item.plan_id and status in ('PENDING','STARTED','BLOCKED');
  update care_plan set status='PAUSED',row_version=row_version+1 where id=item.plan_id;
  update clinical_case set row_version=row_version+1,updated_at=clock_timestamp() where id=item.case_id;
  update work_item set status='CANCELLED',closed_at=now(),row_version=row_version+1
   where kind='EXECUTION' and status='OPEN' and source_id in(select id from execution_task where plan_id=item.plan_id and status='PAUSED');
  update work_item set title='位置变更 · 核对方案',round_no=round_no+1,row_version=row_version+1
   where kind='CASE' and source_id=item.case_id;
 end loop;
 return new;
end $$;
