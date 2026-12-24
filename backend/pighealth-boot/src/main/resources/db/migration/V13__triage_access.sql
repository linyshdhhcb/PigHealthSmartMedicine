create view triage_actor as
select t.farm_id,t.id,c.account_id from triage_source t join duty_candidate c
on c.farm_id=t.farm_id and c.pen_id=t.pen_id and c.role='VET'
where t.assignee=c.account_id or (t.queue='VET' and exists(
 select from on_call v where v.farm_id=t.farm_id and v.pen_id=t.pen_id and v.account_id=c.account_id));

create view accessible_case as
select k.* from clinical_case k where status='OPEN' and not exists(
 select from case_incident l join incident i on i.id=l.incident_id
 where l.case_id=k.id and l.ended_at is null and not exists(
 select from duty_candidate c where c.farm_id=k.farm_id and c.pen_id=i.pen_id
 and c.role='VET' and c.account_id=k.owner_vet_id));
