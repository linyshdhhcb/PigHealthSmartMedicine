-- Every linked incident and signed destination must remain within the same vet's scope.
create or replace function covers_case(k uuid, vet uuid) returns boolean language sql stable as $$
 select not exists (
  select from (
   select i.farm_id,i.pen_id from case_incident l join incident i on i.id=l.incident_id
    where l.case_id=k and l.ended_at is null
   union all
   select p.farm_id,p.target_pen_id from care_plan p where p.case_id=k
    and p.target_pen_id is not null and p.signed_at is not null
   union all
   select p.farm_id,coalesce(p.target_pen_id,i.pen_id)
   from prescription p join incident i on i.id=p.incident_id
   where p.case_id=k and p.status in ('DRAFT','PENDING','ACTIVE','PAUSED','EXECUTED')
  ) required where not exists (
   select from duty_candidate c where c.farm_id=required.farm_id and c.pen_id=required.pen_id
    and c.role='VET' and c.account_id=vet
  )
 )
$$;

-- Ownership can change, but the original prescription and review signatures never do.
create view rx_custodian as
 select p.id,k.owner_vet_id as responsible_id
 from prescription p join open_clinical_case k on k.id=p.case_id and k.current_round_id=p.round_id
 where p.status in ('DRAFT','PENDING','ACTIVE','PAUSED','EXECUTED');

create function stop_handed_over_rx(k uuid, cutoff timestamptz) returns void language plpgsql as $$
begin
 update prescription set status=case when status='DRAFT' then 'WITHDRAWN' else 'PAUSED' end,
  reason='CASE_HANDOVER',row_version=row_version+1
 where case_id=k and created_at<=cutoff and status in ('DRAFT','PENDING','ACTIVE');
 update work_item w set status='CANCELLED',closed_at=clock_timestamp(),row_version=w.row_version+1
 from prescription p where p.id=w.source_id and p.case_id=k and p.created_at<=cutoff
 and w.kind in ('RX_REVIEW','RX_EXECUTION') and w.status='OPEN';
end $$;

select stop_handed_over_rx(case_id,max(changed_at)) from case_handover group by case_id;

create function handover_rx() returns trigger language plpgsql as $$
begin
 perform stop_handed_over_rx(new.case_id,new.changed_at);
 return new;
end $$;
create trigger handover_rx after insert on case_handover for each row execute function handover_rx();
