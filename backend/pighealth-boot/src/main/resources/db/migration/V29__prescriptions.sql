alter table work_item drop constraint work_item_kind_check,drop constraint work_item_check2,
 add check(kind in ('INVITATION','HANDOVER','REVIEW','DUTY','INSPECTION','INCIDENT','INFO','CONSULT','EXECUTION','CASE','DOCUMENT_REVIEW','CATALOG_REVIEW','RX_REVIEW','RX_EXECUTION')),
 add check((kind in ('DUTY','INSPECTION','INCIDENT','INFO','EXECUTION','CASE','RX_REVIEW','RX_EXECUTION'))=(role is not null and pen_id is not null)),
 add constraint rx_work_scope check(kind not in ('RX_REVIEW','RX_EXECUTION') or
 (space='FARM' and assignee is not null and role=case when kind='RX_REVIEW' then 'VET' else 'WORKER' end));

create table prescription(
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,case_id uuid not null,round_id uuid not null,
 incident_id uuid not null,confirmation_id uuid not null,location_version bigint not null,
 revision integer not null check(revision>0),author_id uuid not null references account,
 reviewer_id uuid references account,worker_id uuid not null references account,
 basis varchar(1000) not null,restrictions varchar(1000) not null,
 valid_until timestamptz not null,created_at timestamptz not null default clock_timestamp(),
 status text not null default 'DRAFT' check(status in ('DRAFT','PENDING','RETURNED','WITHDRAWN','ACTIVE','PAUSED','EXECUTED','RELEASED')),
 row_version bigint not null default 1,reason varchar(500),
 unique(farm_id,id),unique(farm_id,id,author_id,reviewer_id),unique(case_id,revision),
 foreign key(farm_id,case_id,round_id,confirmation_id) references case_note(farm_id,case_id,round_id,id),
 foreign key(farm_id,case_id,incident_id) references case_incident(farm_id,case_id,incident_id),
 check(author_id<>reviewer_id),check(valid_until>created_at),
 check(status not in ('ACTIVE','EXECUTED','RELEASED','RETURNED') or reviewer_id is not null)
);
create unique index rx_current_target on prescription(case_id,incident_id)
 where status in ('DRAFT','PENDING','ACTIVE','PAUSED','EXECUTED');
create index rx_by_farm on prescription(farm_id,status,valid_until);
create table prescription_line(
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,prescription_id uuid not null,
 medicine_revision_id uuid not null references catalog_revision,requirements varchar(1000) not null,
 unique(prescription_id,medicine_revision_id),
 foreign key(farm_id,prescription_id) references prescription(farm_id,id)
);
create table prescription_review(
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,prescription_id uuid not null unique,
 author_id uuid not null,reviewer_id uuid not null,decision text not null check(decision in ('APPROVE','RETURN')),
 reason varchar(500) not null,created_at timestamptz not null default clock_timestamp(),
 foreign key(farm_id,prescription_id,author_id,reviewer_id) references prescription(farm_id,id,author_id,reviewer_id),
 check(author_id<>reviewer_id)
);
create table prescription_event(
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,prescription_id uuid not null,
 actor uuid not null references account,action text not null check(action in ('EXECUTE','BLOCK','RELEASE')),
 evidence varchar(1000) not null,occurred_at timestamptz not null,created_at timestamptz not null default clock_timestamp(),
 unique(prescription_id,action),foreign key(farm_id,prescription_id) references prescription(farm_id,id)
);
create trigger capture after insert or update on prescription for each row execute function capture_change();
do $$
declare tab text;
begin
 foreach tab in array array['prescription_line','prescription_review','prescription_event'] loop
  execute format('create trigger capture after insert on %I for each row execute function capture_change()',tab);
  execute format('create trigger immutable before update or delete or truncate on %I for each statement execute function reject_audit_edit()',tab);
 end loop;
end $$;

create view rx_scope as
select p.*,k.case_no,i.pen_id,i.batch_id,b.code batch,n.name pen,h.name house,
 exists(select from duty_candidate c where c.farm_id=p.farm_id and c.pen_id=i.pen_id and c.account_id=p.reviewer_id and c.role='VET') reviewer_ok,
 exists(select from duty_candidate c where c.farm_id=p.farm_id and c.pen_id=i.pen_id and c.account_id=p.worker_id and c.role='WORKER') worker_ok,
 exists(select from accessible_case a where a.id=p.case_id and a.owner_vet_id=p.author_id
   and a.current_round_id=p.round_id and a.status='OPEN') and l.ended_at is null
   and exists(select from case_round r where r.id=p.round_id and r.closed_at is null) case_ok,
 exists(select from health_position hp where hp.farm_id=p.farm_id and hp.batch_id=i.batch_id
   and hp.pen_id=i.pen_id and hp.location_version=p.location_version) position_ok,
 exists(select from prescription_line x where x.prescription_id=p.id)
   and not exists(select from prescription_line x where x.prescription_id=p.id and not exists(
    select from catalog_state m where m.id=x.medicine_revision_id and m.kind='MEDICINE'
    and m.status='PUBLISHED' and m.valid)) medicines_ok
from prescription p join clinical_case k on k.id=p.case_id
join case_incident l on l.case_id=k.id and l.incident_id=p.incident_id
join incident i on i.id=p.incident_id join herd_batch b on b.id=i.batch_id
join pen n on n.id=i.pen_id join house h on h.id=n.house_id;

create view rx_state as
select r.*,case
 when not case_ok then 'CASE_CHANGED'
 when valid_until<=statement_timestamp() then 'EXPIRED'
 when not position_ok then 'POSITION_CHANGED'
 when not medicines_ok then 'MEDICINE_CHANGED'
 when not worker_ok then 'WORKER_REQUIRED'
 when not reviewer_ok then 'REVIEWER_REQUIRED'
 end as blocked
from rx_scope r;

create function protect_rx() returns trigger language plpgsql as $$
begin
 if tg_table_name='prescription_line' then
  if not exists(select from prescription p join catalog_revision m on m.id=new.medicine_revision_id
     where p.id=new.prescription_id and p.status='DRAFT' and m.kind='MEDICINE' for update of p)
   then raise exception 'immutable prescription lines' using errcode='23514'; end if;
  return new;
 end if;
 if (to_jsonb(new)-array['row_version','reason','reviewer_id','status']) is distinct from
    (to_jsonb(old)-array['row_version','reason','reviewer_id','status'])
    or new.row_version<>old.row_version+1
    or (old.reviewer_id is distinct from new.reviewer_id and old.status not in ('DRAFT','PENDING'))
    or not (case old.status
      when 'DRAFT' then new.status in ('PENDING','WITHDRAWN')
      when 'PENDING' then new.status in ('PENDING','ACTIVE','RETURNED','WITHDRAWN','PAUSED')
      when 'ACTIVE' then new.status in ('EXECUTED','PAUSED','WITHDRAWN')
      when 'PAUSED' then new.status='WITHDRAWN'
      when 'EXECUTED' then new.status='RELEASED'
      else false end)
    or (new.status in ('RETURNED','ACTIVE') and not exists(select from prescription_review v
      where v.prescription_id=new.id and v.decision=case when new.status='ACTIVE' then 'APPROVE' else 'RETURN' end))
 then raise exception 'invalid prescription transition' using errcode='23514'; end if;
 return new;
end $$;
create trigger protect_rx before update on prescription for each row execute function protect_rx();
create trigger protect_rx before insert on prescription_line for each row execute function protect_rx();
