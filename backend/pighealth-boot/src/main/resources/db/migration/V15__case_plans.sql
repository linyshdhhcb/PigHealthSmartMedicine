create table consultation (
 id uuid primary key default gen_random_uuid(), farm_id uuid not null,case_id uuid not null,
 invited_vet_id uuid not null references account,purpose varchar(500) not null,
 expires_at timestamptz not null,revoked_at timestamptz,created_at timestamptz not null default now(),
 foreign key(farm_id,case_id) references clinical_case(farm_id,id)
);
create index consultation_lookup on consultation(farm_id,invited_vet_id,case_id,expires_at) where revoked_at is null;
create view active_consultation as
 select q.* from consultation q where revoked_at is null and expires_at>statement_timestamp()
 and exists(select from duty_candidate c where c.farm_id=q.farm_id and c.role='VET' and c.account_id=q.invited_vet_id);

create table case_note (
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,case_id uuid not null,round_id uuid not null,
 kind text not null check(kind in ('FACT','QUESTION','OPINION','CONFIRMATION')),
 author_id uuid not null references account,body varchar(2000) not null,created_at timestamptz not null default clock_timestamp(),
 foreign key(farm_id,case_id,round_id) references case_round(farm_id,case_id,id),
 unique(farm_id,case_id,round_id,id)
);
create trigger immutable_case_notes before update or delete or truncate on case_note
 for each statement execute function reject_audit_edit();
create table care_plan (
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,case_id uuid not null,round_id uuid not null,
 revision int not null,incident_id uuid not null,location_version bigint not null,
 confirmation_id uuid not null,content varchar(2000) not null,feedback_required varchar(500) not null,
 worker_id uuid references account,due_at timestamptz not null,follow_up_due_at timestamptz not null,
 status text not null default 'DRAFT' check(status in ('DRAFT','ACTIVE','PAUSED','SUPERSEDED')),
 change_reason varchar(240),signed_by uuid references account,signed_at timestamptz,
 row_version bigint not null default 1,created_at timestamptz not null default now(),
 unique(farm_id,case_id,revision),unique(farm_id,id),check(follow_up_due_at>due_at),
 foreign key(farm_id,case_id,round_id,confirmation_id) references case_note(farm_id,case_id,round_id,id),
 foreign key(farm_id,case_id,incident_id) references case_incident(farm_id,case_id,incident_id)
);
create unique index one_live_plan on care_plan(farm_id,case_id) where status in ('ACTIVE','PAUSED');
create unique index one_draft_plan on care_plan(farm_id,case_id) where status='DRAFT';

create table execution_task (
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,plan_id uuid not null,
 status text not null check(status in ('PENDING','STARTED','BLOCKED','PAUSED','DONE','CANCELLED')),
 unique(farm_id,plan_id),foreign key(farm_id,plan_id) references care_plan(farm_id,id)
);
create trigger capture after insert or update on consultation for each row execute function capture_change();
create trigger capture after insert on case_note for each row execute function capture_change();
create trigger capture after insert or update on care_plan for each row execute function capture_change();
create trigger capture after insert or update on execution_task for each row execute function capture_change();

alter table work_item drop constraint work_item_kind_check,drop constraint work_item_check2,
 add check(kind in ('INVITATION','HANDOVER','REVIEW','DUTY','INSPECTION','INCIDENT','INFO','CONSULT','EXECUTION','CASE')),
 add check((kind in ('DUTY','INSPECTION','INCIDENT','INFO','EXECUTION','CASE'))=(role is not null and pen_id is not null));

create or replace view work_state as
select w.*,
 case when status='OPEN' and kind='CONSULT' and not exists(select from active_consultation q where q.id=w.source_id)
      then 'EXPIRED'
      when status='OPEN' and space='PERSONAL' and due_at<=now() then 'EXPIRED'
      when status='OPEN' and space='FARM' and kind<>'CONSULT' and (
       queue='MANAGER' or (queue='VET' and not exists(select from on_call v where v.farm_id=w.farm_id and v.pen_id=w.pen_id))
       or (assignee is not null and not exists(select from duty_candidate c where c.farm_id=w.farm_id
       and c.account_id=w.assignee and c.pen_id=w.pen_id and c.role=w.role)
       and not (kind='INFO' and exists(select from farm_supervisor m where m.farm_id=w.farm_id and m.account_id=w.assignee))))
      then 'UNASSIGNED' else status end as current_status
from work_item w;

create function case_inbox() returns trigger language plpgsql as $$
begin
 insert into work_item(farm_id,space,kind,source_id,title,assignee,role,pen_id,due_at)
 select k.farm_id,'FARM','CASE',k.id,'病例评估 · '||k.case_no,k.owner_vet_id,'VET',i.pen_id,now()+interval '24 hours'
 from clinical_case k join incident i on i.id=new.incident_id where k.id=new.case_id
 on conflict(kind,source_id) do nothing;
 return new;
end $$;
create trigger case_inbox after insert on case_incident for each row execute function case_inbox();
insert into work_item(farm_id,space,kind,source_id,title,assignee,role,pen_id,due_at)
 select distinct on(k.id) k.farm_id,'FARM','CASE',k.id,'病例评估 · '||k.case_no,k.owner_vet_id,'VET',i.pen_id,now()+interval '24 hours'
 from clinical_case k join case_incident l on l.case_id=k.id join incident i on i.id=l.incident_id
 where k.status='OPEN' and l.ended_at is null order by k.id,l.linked_at;
