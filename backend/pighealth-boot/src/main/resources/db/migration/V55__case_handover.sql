-- Every linked incident and signed destination must remain within the same vet's scope.
create function covers_case(k uuid, vet uuid) returns boolean language sql stable as $$
 select not exists (
  select from (
   select i.farm_id,i.pen_id from case_incident l join incident i on i.id=l.incident_id
    where l.case_id=k and l.ended_at is null
   union all
   select p.farm_id,p.target_pen_id from care_plan p where p.case_id=k
    and p.target_pen_id is not null and p.signed_at is not null
  ) required where not exists (
   select from duty_candidate c where c.farm_id=required.farm_id and c.pen_id=required.pen_id
    and c.role='VET' and c.account_id=vet
  )
 )
$$;

create or replace view accessible_case as
 select k.* from clinical_case k where k.status='OPEN' and covers_case(k.id,k.owner_vet_id);

create or replace view work_state as
select w.*,
 case when status='OPEN' and kind='CATALOG_REVIEW' and not exists(select from active_catalog_review q where q.id=w.source_id) then 'EXPIRED'
      when status='OPEN' and kind='DOCUMENT_REVIEW' and not exists(select from authorized_review q where q.id=w.source_id) then 'EXPIRED'
      when status='OPEN' and kind='CONSULT' and not exists(select from active_consultation q where q.id=w.source_id)
      then 'EXPIRED'
      when status='OPEN' and space='PERSONAL' and due_at<=now() then 'EXPIRED'
      when status='OPEN' and space='FARM' and kind not in ('CONSULT','DOCUMENT_REVIEW') and (
       (kind='CASE' and not covers_case(w.source_id,w.assignee)) or queue='MANAGER' or (queue='VET' and not exists(select from on_call v where v.farm_id=w.farm_id and v.pen_id=w.pen_id))
       or (assignee is not null and not exists(select from duty_candidate c where c.farm_id=w.farm_id
       and c.account_id=w.assignee and c.pen_id=w.pen_id and c.role=w.role)
       and not (kind='INFO' and exists(select from farm_supervisor m where m.farm_id=w.farm_id and m.account_id=w.assignee))))
      then 'UNASSIGNED' else status end as current_status
from work_item w;

create view case_successor as
 select w.id work_id,w.farm_id,c.member_id,c.account_id,c.login_norm,w.pen_id,p.name pen,p.code
 from work_item w join clinical_case k on k.id=w.source_id and k.farm_id=w.farm_id
 join case_round r on r.id=k.current_round_id and r.closed_at is null
 join pen p on p.id=w.pen_id
 join duty_candidate c on c.farm_id=w.farm_id and c.pen_id=w.pen_id and c.role='VET'
 where w.kind='CASE' and w.status='OPEN' and k.status='OPEN' and c.account_id<>k.owner_vet_id
 and (w.queue='MANAGER' or not covers_case(k.id,k.owner_vet_id))
 and covers_case(k.id,c.account_id);

create table case_handover (
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,case_id uuid not null,
 previous_vet uuid not null references account,next_vet uuid not null references account,
 manager uuid not null references account,reason varchar(240) not null,
 changed_at timestamptz not null default clock_timestamp(),
 foreign key(farm_id,case_id) references clinical_case(farm_id,id),
 check(previous_vet<>next_vet and manager<>next_vet)
);
create index case_handover_latest on case_handover(case_id,changed_at desc);
create trigger immutable_handover before update or delete or truncate on case_handover
 for each statement execute function reject_audit_edit();
create trigger capture after insert on case_handover for each row execute function capture_change();

create view current_confirmation as
 select n.* from case_note n join clinical_case k on k.id=n.case_id
 where n.kind='CONFIRMATION' and n.author_id=k.owner_vet_id and n.round_id=k.current_round_id
 and not exists(select from case_handover h where h.case_id=n.case_id and h.changed_at>=n.created_at);
