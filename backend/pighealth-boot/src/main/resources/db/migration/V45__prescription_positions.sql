-- protect_rx already forbids changes to any field outside the workflow columns.
alter table prescription add column target_pen_id uuid, add column target_snapshot jsonb,
 add foreign key(farm_id,target_pen_id) references pen(farm_id,id),
 add check((target_pen_id is null)=(target_snapshot is null));

create or replace view rx_scope as
select p.id,p.farm_id,p.case_id,p.round_id,p.incident_id,p.confirmation_id,p.location_version,
 p.revision,p.author_id,p.reviewer_id,p.worker_id,p.basis,p.restrictions,p.valid_until,p.created_at,
 p.status,p.row_version,p.reason,k.case_no,coalesce(p.target_pen_id,i.pen_id) pen_id,i.batch_id,
 coalesce(p.target_snapshot->>'batch_code',b.code)::varchar(32) batch,
 coalesce(p.target_snapshot->>'pen_name',n.name)::varchar(80) pen,
 coalesce(p.target_snapshot->>'house_name',h.name)::varchar(80) house,
 exists(select from duty_candidate c where c.farm_id=p.farm_id and c.pen_id=coalesce(p.target_pen_id,i.pen_id) and c.account_id=p.reviewer_id and c.role='VET') reviewer_ok,
 exists(select from duty_candidate c where c.farm_id=p.farm_id and c.pen_id=coalesce(p.target_pen_id,i.pen_id) and c.account_id=p.worker_id and c.role='WORKER') worker_ok,
 exists(select from accessible_case a where a.id=p.case_id and a.owner_vet_id=p.author_id
   and a.current_round_id=p.round_id and a.status='OPEN') and l.ended_at is null
   and exists(select from duty_candidate c where c.farm_id=p.farm_id and c.role='VET'
     and c.account_id=p.author_id and c.pen_id=coalesce(p.target_pen_id,i.pen_id))
   and exists(select from case_round r where r.id=p.round_id and r.closed_at is null) case_ok,
 exists(select from health_position hp where hp.farm_id=p.farm_id and hp.batch_id=i.batch_id
   and hp.pen_id=coalesce(p.target_pen_id,i.pen_id) and hp.location_version=p.location_version) position_ok,
 exists(select from prescription_line x where x.prescription_id=p.id)
   and not exists(select from prescription_line x where x.prescription_id=p.id and not exists(
    select from catalog_state m where m.id=x.medicine_revision_id and m.kind='MEDICINE'
    and m.status='PUBLISHED' and m.valid)) medicines_ok
from prescription p join clinical_case k on k.id=p.case_id
join case_incident l on l.case_id=k.id and l.incident_id=p.incident_id
join incident i on i.id=p.incident_id join herd_batch b on b.id=i.batch_id
join pen n on n.id=coalesce(p.target_pen_id,i.pen_id) join house h on h.id=n.house_id;
