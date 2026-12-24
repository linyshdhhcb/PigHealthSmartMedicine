-- Cover platform freezes, emergency account disablement and already frozen farms.
create function cancel_farm_dispatch(target uuid) returns void language plpgsql as $$
begin
 update answer_run r set status='CANCELLED',finished_at=clock_timestamp(),error_code='FARM_FROZEN'
 from ai_conversation c where c.id=r.conversation_id and c.farm_id=target
 and r.status in ('QUEUED','RUNNING');

 update reminder_delivery d set state='CANCELLED',lease_until=null,last_error='FARM_FROZEN'
 from notification n join work_item w on w.id=n.work_id
 where n.id=d.notification_id and w.farm_id=target and d.state in ('WAITING','SENDING');
end $$;

select cancel_farm_dispatch(id) from farm where status='FROZEN';

create function on_farm_freeze() returns trigger language plpgsql as $$
begin
 perform cancel_farm_dispatch(new.id);
 return new;
end $$;

create trigger freeze_dispatch after update of status on farm
 for each row when (old.status is distinct from new.status and new.status='FROZEN')
 execute function on_farm_freeze();
