create or replace view case_phase as
 select k.id,k.farm_id,k.current_round_id,r.round_no,r.public_summary,
 case when r.closed_at is not null then 'CLOSED'
 when exists(select from care_plan p where p.round_id=r.id and p.status='PAUSED') then 'PAUSED'
 when exists(select from care_plan p where p.round_id=r.id and p.status='ACTIVE') then 'ACTIVE'
 when exists(select from care_plan p where p.round_id=r.id and p.status='DRAFT') then 'ASSESSMENT'
 -- A replaced plan can still have started work awaiting explicit termination.
 when exists(
   select from care_plan p join execution_task t on t.plan_id=p.id
   where p.round_id=r.id and p.status='SUPERSEDED' and t.status not in ('DONE','CANCELLED')
 ) then 'PAUSED'
 when exists(select from case_follow_up u where u.round_id=r.id and u.decision='READY' and u.case_version=k.row_version) then 'READY'
 when exists(select from care_plan p where p.round_id=r.id and p.status='FINISHED'
 and not exists(select from case_follow_up u where u.round_id=r.id and u.decision='CONTINUE' and u.reviewed_at>p.signed_at)) then 'REVIEW'
 else 'ASSESSMENT' end phase
 from clinical_case k join case_round r on r.id=k.current_round_id;
