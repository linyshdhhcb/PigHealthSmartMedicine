-- Emergency succession may deliver inbox notifications while the farm is frozen.
-- Do not let those notifications turn into delayed external messages on restore.
create or replace function enqueue_external_reminder() returns trigger language plpgsql as $$
begin
 insert into reminder_delivery(subscription_id,notification_id)
 select s.id,new.id from reminder_subscription s join work_item w on w.id=new.work_id
 where s.account_id=new.recipient and s.revoked_at is null
 and (w.space<>'FARM' or exists(select from farm f where f.id=w.farm_id and f.status='ACTIVE'))
 on conflict(notification_id) do nothing;
 return new;
end $$;

update reminder_delivery d set state='CANCELLED',lease_until=null,last_error='FARM_FROZEN'
from notification n join work_item w on w.id=n.work_id join farm f on f.id=w.farm_id
where d.notification_id=n.id and d.state in ('WAITING','SENDING') and f.status='FROZEN';
