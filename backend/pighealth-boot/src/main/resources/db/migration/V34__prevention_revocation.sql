-- A released assignment must not silently become executable when access returns.
create function hold_prevention_assignment() returns trigger language plpgsql as $$
declare owner_id uuid;
begin
 update prevention_target t set status='HOLD',reason='REASSIGN',row_version=t.row_version+1
 from prevention_plan p where t.id=old.source_id and t.plan_id=p.id and t.status='ASSIGNED'
 returning p.owner_vet_id into owner_id;
 if owner_id is not null and exists(select from duty_candidate c where c.farm_id=old.farm_id
   and c.pen_id=old.pen_id and c.role='VET' and c.account_id=owner_id) then
  new.assignee:=owner_id;
  new.queue:=null;
  new.role:='VET';
 end if;
 return new;
end $$;
create trigger prevention_revocation before update of assignee,queue on work_item
 for each row when(old.kind='PREVENTION' and old.status='OPEN' and old.role='WORKER'
  and old.assignee is not null and new.assignee is null)
 execute function hold_prevention_assignment();
