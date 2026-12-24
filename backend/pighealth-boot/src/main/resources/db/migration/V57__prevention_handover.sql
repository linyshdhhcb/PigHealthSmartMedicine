create table prevention_handover (
 id uuid primary key default gen_random_uuid(), farm_id uuid not null,plan_id uuid not null,
 previous_vet uuid not null references account,next_vet uuid not null references account,
 manager uuid not null references account,reason varchar(240) not null,
 plan_version bigint not null,changed_at timestamptz not null default clock_timestamp(),
 foreign key(farm_id,plan_id) references prevention_plan(farm_id,id),
 unique(plan_id,plan_version),check(previous_vet<>next_vet and manager<>next_vet)
);
create trigger immutable_prevention_handover before update or delete or truncate on prevention_handover
 for each statement execute function reject_audit_edit();
create trigger capture after insert on prevention_handover for each row execute function capture_change();

-- Each successor can inspect the history of all unfinished targets.
create view prevention_successor as
 select distinct p.farm_id,p.id plan_id,c.member_id,c.account_id,c.login_norm
 from prevention_plan p join prevention_target t on t.plan_id=p.id
 join duty_candidate c on c.farm_id=p.farm_id and c.pen_id=t.pen_id and c.role='VET'
 where p.status='CONFIRMED' and t.status not in ('CLOSED','CANCELLED')
 and c.account_id<>p.owner_vet_id
 and exists(select from prevention_state s where s.plan_id=p.id and not s.vet_ok
   and s.status not in ('CLOSED','CANCELLED'))
 and not exists(
   select from prevention_target u join prevention_revision r on r.target_id=u.id
   where u.plan_id=p.id and u.status not in ('CLOSED','CANCELLED')
   and not exists(select from duty_candidate a where a.account_id=c.account_id
    and a.farm_id=p.farm_id and a.pen_id=r.pen_id and a.role='VET')
 );
