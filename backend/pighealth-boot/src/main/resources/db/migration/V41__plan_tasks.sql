-- Preserve the original primary instruction and link every execution to its signed step.
create table plan_step (
 farm_id uuid not null, plan_id uuid not null, ordinal integer not null check(ordinal between 1 and 20),
 content varchar(2000) not null, feedback_required varchar(500) not null,
 worker_id uuid references account, due_at timestamptz not null,
 primary key(farm_id,plan_id,ordinal),
 foreign key(farm_id,plan_id) references care_plan(farm_id,id)
);
insert into plan_step select farm_id,id,1,content,feedback_required,worker_id,due_at from care_plan;
create function validate_plan_step() returns trigger language plpgsql as $$
begin
 perform 1 from care_plan where farm_id=new.farm_id and id=new.plan_id and status='DRAFT'
 and new.due_at<follow_up_due_at for update;
 if not found then raise exception 'plan step requires a draft and valid deadline'; end if;
 return new;
end $$;
create trigger valid_step before insert on plan_step for each row execute function validate_plan_step();
create trigger immutable_steps before update or delete or truncate on plan_step for each statement execute function reject_audit_edit();
create trigger capture after insert on plan_step for each row execute function capture_change();
alter table execution_task drop constraint execution_task_farm_id_plan_id_key,
 add column ordinal integer not null default 1,
 add unique(farm_id,plan_id,ordinal),
 add foreign key(farm_id,plan_id,ordinal) references plan_step(farm_id,plan_id,ordinal);

create or replace view care_task_scope as
 select t.id,t.farm_id,t.status,t.plan_id,p.revision,p.status as plan_status,p.case_id,p.round_id,
 s.content,s.feedback_required,s.due_at,p.signed_at,p.location_version,i.pen_id,
 i.snapshot->>'batch_code' batch,i.snapshot->>'house_name' house,i.snapshot->>'pen_name' pen,
 coalesce(h.location_version=p.location_version,false) as valid_position,
 k.case_no,k.owner_vet_id,w.id work_id,w.row_version,w.assignee,w.current_status,a.login_norm,t.ordinal
 from execution_task t join care_plan p on p.id=t.plan_id
 join plan_step s on s.plan_id=t.plan_id and s.farm_id=t.farm_id and s.ordinal=t.ordinal
 join clinical_case k on k.id=p.case_id join incident i on i.id=p.incident_id
 join work_state w on w.kind='EXECUTION' and w.source_id=t.id
 left join account a on a.id=w.assignee
 left join health_position h on h.farm_id=i.farm_id and h.batch_id=i.batch_id and h.pen_id=i.pen_id;

create or replace function stop_moved_execution() returns trigger language plpgsql as $$
declare item record;
begin
 for item in select distinct t.case_id,t.plan_id from care_task_scope t
 join care_plan p on p.id=t.plan_id join incident i on i.id=p.incident_id
 where t.farm_id=new.farm_id and i.pen_id=new.pen_id and i.batch_id=new.batch_id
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
