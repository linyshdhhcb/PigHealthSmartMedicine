alter table work_item drop constraint work_item_kind_check,drop constraint work_item_check2,
 add check(kind in ('INVITATION','HANDOVER','REVIEW','DUTY','INSPECTION','INCIDENT','INFO','CONSULT','EXECUTION','CASE','DOCUMENT_REVIEW','CATALOG_REVIEW','RX_REVIEW','RX_EXECUTION','PREVENTION')),
 add check((kind in ('DUTY','INSPECTION','INCIDENT','INFO','EXECUTION','CASE','RX_REVIEW','RX_EXECUTION','PREVENTION'))=(role is not null and pen_id is not null));

create table prevention_plan(
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,batch_id uuid not null,
 code varchar(60) not null,title varchar(100) not null,review_required varchar(500) not null,
 owner_vet_id uuid not null references account,medicated boolean not null,
 status text not null default 'DRAFT' check(status in ('DRAFT','CONFIRMED','CLOSED','CANCELLED')),
 created_at timestamptz not null default clock_timestamp(),row_version bigint not null default 1,
 unique(farm_id,id),unique(farm_id,batch_id,code),foreign key(farm_id,batch_id) references herd_batch(farm_id,id)
);
create table prevention_target(
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,plan_id uuid not null,pen_id uuid not null,
 location_version bigint not null,revision int not null default 1,row_version bigint not null default 1,
 target_count int not null check(target_count>0),completed int not null default 0 check(completed between 0 and target_count),
 window_start timestamptz not null,window_end timestamptz not null check(window_end>window_start),
 assignee_id uuid references account,prescription_id uuid,
 status text not null default 'DRAFT' check(status in ('DRAFT','READY','ASSIGNED','HOLD','REVIEW','CLOSED','CANCELLED')),
 reason varchar(500),review_note varchar(1000),unique(farm_id,id),unique(plan_id,pen_id),
 foreign key(farm_id,plan_id) references prevention_plan(farm_id,id),
 foreign key(farm_id,pen_id) references pen(farm_id,id),
 foreign key(farm_id,prescription_id) references prescription(farm_id,id),
 check(status<>'ASSIGNED' or assignee_id is not null),
 check(status not in ('REVIEW','CLOSED') or completed=target_count),
 check(status<>'CANCELLED' or reason is not null)
);
create index prevention_due on prevention_target(window_end) where status in ('ASSIGNED','READY');
create table prevention_revision(
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,target_id uuid not null,revision int not null,
 pen_id uuid not null,location_version bigint not null,remaining int not null check(remaining>0),
 window_start timestamptz not null,window_end timestamptz not null,reason varchar(500),
 prescription_id uuid unique,created_at timestamptz not null default clock_timestamp(),
 foreign key(farm_id,target_id) references prevention_target(farm_id,id),
 foreign key(farm_id,prescription_id) references prescription(farm_id,id),
 unique(farm_id,target_id,revision)
);
create table prevention_execution(
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,target_id uuid not null,revision int not null,
 actor uuid not null references account,completed int not null check(completed>=0),reason varchar(500),
 occurred_at timestamptz not null,created_at timestamptz not null default clock_timestamp(),
 foreign key(farm_id,target_id,revision) references prevention_revision(farm_id,target_id,revision),
 unique(target_id,revision)
);
create function snapshot_prevention() returns trigger language plpgsql as $$
begin
 insert into prevention_revision(farm_id,target_id,revision,pen_id,location_version,remaining,window_start,window_end,reason,prescription_id)
 values(new.farm_id,new.id,new.revision,new.pen_id,new.location_version,new.target_count-new.completed,new.window_start,new.window_end,new.reason,new.prescription_id);
 return new;
end $$;
create trigger snapshot after insert or update of revision on prevention_target for each row execute function snapshot_prevention();
do $$
declare tab text;
begin
 foreach tab in array array['prevention_plan','prevention_target','prevention_revision','prevention_execution'] loop
  execute format('create trigger capture after insert or update on %I for each row execute function capture_change()',tab);
 end loop;
 foreach tab in array array['prevention_revision','prevention_execution'] loop
  execute format('create trigger immutable before update or delete or truncate on %I for each statement execute function reject_audit_edit()',tab);
 end loop;
end $$;

create view prevention_state as
select t.*,p.title,p.code,p.owner_vet_id,p.medicated,p.review_required,p.batch_id,p.status plan_status,p.row_version plan_version,
 b.code batch,h.name house,n.name pen,a.login_norm assignee,
 exists(select from duty_candidate c where c.account_id=p.owner_vet_id and c.pen_id=t.pen_id and c.role='VET') vet_ok,
 case when t.window_end<=statement_timestamp() then 'MISSED'
 when not exists(select from health_position x where x.batch_id=p.batch_id and x.pen_id=t.pen_id
  and x.location_version=t.location_version and x.head_count>=t.target_count-t.completed) then 'MOVED'
 when t.assignee_id is not null and not exists(select from duty_candidate c where c.account_id=t.assignee_id and c.pen_id=t.pen_id and c.role='WORKER') then 'REASSIGN'
 when p.medicated and not exists(select from rx_state r where r.id=t.prescription_id and r.pen_id=t.pen_id and r.batch_id=p.batch_id
   and r.location_version=t.location_version and (t.assignee_id is null or r.worker_id=t.assignee_id)
   and ((r.status='ACTIVE' and r.blocked is null) or (r.status in ('EXECUTED','RELEASED') and exists(
     select from prescription_event e where e.prescription_id=r.id and e.action='EXECUTE' and e.occurred_at>=t.window_start and e.occurred_at<t.window_end)))) then 'RX_INVALID'
 end blocked
from prevention_target t join prevention_plan p on p.id=t.plan_id join herd_batch b on b.id=p.batch_id
join pen n on n.id=t.pen_id join house h on h.id=n.house_id left join account a on a.id=t.assignee_id;
