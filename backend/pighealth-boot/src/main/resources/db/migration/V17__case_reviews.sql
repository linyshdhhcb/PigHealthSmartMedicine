alter table case_round add column closed_at timestamptz,
 add column conclusion varchar(1000),add column public_summary varchar(500),add column reopened_reason varchar(240);
create unique index one_open_case_round on case_round(farm_id,case_id) where closed_at is null;
create table case_follow_up (
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,case_id uuid not null,round_id uuid not null,
 author_id uuid not null references account,findings varchar(1000) not null,remaining varchar(1000) not null,
 next_steps varchar(1000) not null,decision text not null check(decision in ('CONTINUE','READY')),
 reviewed_at timestamptz not null default clock_timestamp(),case_version bigint not null,
 foreign key(farm_id,case_id,round_id) references case_round(farm_id,case_id,id)
);
create index follow_up_history on case_follow_up(round_id,case_version desc);
create trigger immutable_reviews before update or delete or truncate on case_follow_up
 for each statement execute function reject_audit_edit();
create trigger capture after insert on case_follow_up for each row execute function capture_change();

create view case_phase as
 select k.id,k.farm_id,k.current_round_id,r.round_no,r.public_summary,
 case when r.closed_at is not null then 'CLOSED'
 when exists(select from care_plan p where p.round_id=r.id and p.status='PAUSED') then 'PAUSED'
 when exists(select from care_plan p where p.round_id=r.id and p.status='ACTIVE') then 'ACTIVE'
 when exists(select from care_plan p where p.round_id=r.id and p.status='DRAFT') then 'ASSESSMENT'
 when exists(select from case_follow_up u where u.round_id=r.id and u.decision='READY' and u.case_version=k.row_version) then 'READY'
 when exists(select from care_plan p where p.round_id=r.id and p.status='FINISHED'
 and not exists(select from case_follow_up u where u.round_id=r.id and u.decision='CONTINUE' and u.reviewed_at>p.signed_at)) then 'REVIEW'
 else 'ASSESSMENT' end phase
 from clinical_case k join case_round r on r.id=k.current_round_id;
create view open_clinical_case as select k.* from accessible_case k join case_round r on r.id=k.current_round_id where r.closed_at is null;
