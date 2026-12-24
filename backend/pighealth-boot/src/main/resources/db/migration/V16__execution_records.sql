alter table device_session add column channel text not null default 'WEB' check(channel in ('WEB','MINIAPP'));
alter table execution_task add unique(farm_id,id);
alter table care_plan drop constraint care_plan_status_check,
 add check(status in ('DRAFT','ACTIVE','PAUSED','SUPERSEDED','FINISHED'));
create table execution_record (
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,task_id uuid not null,
 actor_id uuid not null references account,action text not null
 check(action in ('ASSIGN','START','PARTIAL','COMPLETE','BLOCK','TERMINATE','LATE')),
 occurred_at timestamptz not null, created_at timestamptz not null default clock_timestamp(),
 result varchar(1000),completed_items varchar(1000),actual_target varchar(240),
 verification_status text not null default 'RECORDED' check(verification_status in ('RECORDED','PENDING')),
 unique(farm_id,id),foreign key(farm_id,task_id) references execution_task(farm_id,id)
);
create index task_history on execution_record(farm_id,task_id,created_at);
create trigger execution_history before update or delete or truncate on execution_record
 for each statement execute function reject_audit_edit();
create trigger capture after insert on execution_record for each row execute function capture_change();
alter table health_file add column execution_record_id uuid,
 add foreign key(farm_id,execution_record_id) references execution_record(farm_id,id),
 add check(execution_record_id is null or incident_id is null);
create index execution_attachments on health_file(farm_id,execution_record_id) where execution_record_id is not null;
create view care_task_scope as
 select t.id,t.farm_id,t.status,t.plan_id,p.revision,p.status as plan_status,p.case_id,p.round_id,
 p.content,p.feedback_required,p.due_at,p.signed_at,p.location_version,i.pen_id,
 i.snapshot->>'batch_code' batch,i.snapshot->>'house_name' house,i.snapshot->>'pen_name' pen,
 coalesce(h.location_version=p.location_version,false) as valid_position,
 k.case_no,k.owner_vet_id,w.id work_id,w.row_version,w.assignee,w.current_status,a.login_norm
 from execution_task t join care_plan p on p.id=t.plan_id
 join clinical_case k on k.id=p.case_id join incident i on i.id=p.incident_id
 join work_state w on w.kind='EXECUTION' and w.source_id=t.id
 left join account a on a.id=w.assignee
 left join health_position h on h.farm_id=i.farm_id and h.batch_id=i.batch_id and h.pen_id=i.pen_id;

create view care_task_actor as
 select t.id,t.farm_id,c.account_id,'WORKER' as role from care_task_scope t join duty_candidate c
 on c.farm_id=t.farm_id and c.pen_id=t.pen_id and c.account_id=t.assignee and c.role='WORKER'
 union all
 select t.id,t.farm_id,k.owner_vet_id,'VET' from care_task_scope t join accessible_case k on k.id=t.case_id;

-- An execution is always tied to the signed location. Never silently move it to new stock.
create function stop_moved_execution() returns trigger language plpgsql as $$
declare item record;
begin
 for item in select t.id,t.case_id,t.plan_id,t.work_id from care_task_scope t
 join care_plan p on p.id=t.plan_id join incident i on i.id=p.incident_id
 where t.farm_id=new.farm_id and i.pen_id=new.pen_id and i.batch_id=new.batch_id
 and t.location_version<>new.location_version and t.plan_status='ACTIVE'
 and t.status in ('PENDING','STARTED','BLOCKED') loop
  update execution_task set status='PAUSED' where id=item.id;
  update care_plan set status='PAUSED',row_version=row_version+1 where id=item.plan_id;
  update clinical_case set row_version=row_version+1,updated_at=clock_timestamp() where id=item.case_id;
  update work_item set status='CANCELLED',closed_at=now(),row_version=row_version+1 where id=item.work_id;
  update work_item set title='位置变更 · 核对方案',round_no=round_no+1,row_version=row_version+1
   where kind='CASE' and source_id=item.case_id;
 end loop;
 return new;
end $$;
create trigger stock_execution after update of location_version on batch_balance
 for each row when (old.location_version<>new.location_version) execute function stop_moved_execution();
