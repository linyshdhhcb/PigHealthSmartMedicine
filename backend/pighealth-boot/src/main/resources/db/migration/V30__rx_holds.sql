-- Clinical tasks must never be routed to the generic management queue.
create function rx_revoke_assignment() returns trigger language plpgsql as $$
begin
 new.assignee:=old.assignee;
 new.queue:=null;
 new.status:='CANCELLED';
 new.closed_at:=clock_timestamp();
 update prescription set status='PAUSED',reason='ACCESS_CHANGED',row_version=row_version+1
 where id=old.source_id and status in ('ACTIVE','PENDING');
 return new;
end $$;
create trigger rx_assignment before update of assignee,queue on work_item
 for each row when(old.kind in ('RX_REVIEW','RX_EXECUTION') and old.status='OPEN' and new.assignee is null)
 execute function rx_revoke_assignment();

create function rx_hold_notice() returns trigger language plpgsql as $$
declare trace uuid:=nullif(current_setting('muzhi.trace',true),'')::uuid;
begin
 if trace is null then trace:=gen_random_uuid(); end if;
 insert into audit_event(farm_id,action,subject,reason,request_id)
 values(new.farm_id,'RX_PAUSED',new.id,new.reason,trace);
 perform deliver_work(w,'RX_PAUSED_'||new.id::text) from work_item w where w.kind='CASE' and w.source_id=new.case_id;
 update clinical_case set row_version=row_version+1,updated_at=clock_timestamp() where id=new.case_id;
 return new;
end $$;
create trigger rx_hold after update of status on prescription for each row
 when(new.status='PAUSED' and old.status<>'PAUSED') execute function rx_hold_notice();

-- Recheck validity in the same transaction as any command, even between sweeps.
create function pause_invalid_rx() returns integer language plpgsql as $$
declare n integer;
begin
 perform set_config('muzhi.trace',gen_random_uuid()::text,true);
 with selected as (
  select p.id,v.blocked from prescription p join rx_state v on v.id=p.id
  where p.status in ('ACTIVE','PENDING') and v.blocked is not null
   and not (p.status='PENDING' and v.blocked='REVIEWER_REQUIRED' and p.reviewer_id is null)
  order by p.valid_until,p.id limit 100 for update of p skip locked
 ), held as (
  update prescription p set status='PAUSED',reason=s.blocked,row_version=row_version+1
  from selected s where p.id=s.id returning p.id
 ), cancelled as (
  update work_item set status='CANCELLED',closed_at=clock_timestamp(),row_version=row_version+1
  where kind in ('RX_EXECUTION','RX_REVIEW') and status='OPEN' and source_id in(select id from held)
 )
 select count(*) into n from held;
 return n;
end $$;
