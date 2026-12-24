alter table reminder_delivery add column window_start integer not null default 0 check(window_start>=0 and window_start<=attempt);
create function cancel_read_reminder() returns trigger language plpgsql as $$
begin
 update reminder_delivery set state='CANCELLED',last_error='READ',lease_until=null where notification_id=new.id and state in ('WAITING','SENDING','FAILED');
 return new;
end $$;
create trigger read_reminder after update of read_at on notification for each row when(new.read_at is not null) execute function cancel_read_reminder();
