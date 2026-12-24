create table reminder_subscription(
 id uuid primary key default gen_random_uuid(),
 account_id uuid not null references account,
 created_at timestamptz not null default clock_timestamp(),
 revoked_at timestamptz
);
create unique index reminder_active on reminder_subscription(account_id) where revoked_at is null;
create table reminder_delivery(
 id uuid primary key default gen_random_uuid(),
 subscription_id uuid not null references reminder_subscription,
 notification_id uuid not null unique references notification,
 state text not null default 'WAITING' check(state in ('WAITING','SENDING','SENT','CANCELLED','FAILED')),
 attempt integer not null default 0 check(attempt>=0),
 retries integer not null default 0 check(retries between 0 and 3),
 next_at timestamptz not null default clock_timestamp(),
 lease_until timestamptz,
 last_error varchar(40),
 sent_at timestamptz,
 created_at timestamptz not null default clock_timestamp(),
 check((state='SENDING')=(lease_until is not null))
);
create index reminder_waiting on reminder_delivery(next_at,id) where state='WAITING';
create index reminder_lease on reminder_delivery(lease_until) where state='SENDING';
create index reminder_history on reminder_delivery(subscription_id,created_at desc);
create function enqueue_external_reminder() returns trigger language plpgsql as $$
begin
 insert into reminder_delivery(subscription_id,notification_id)
 select id,new.id from reminder_subscription where account_id=new.recipient and revoked_at is null
 on conflict(notification_id) do nothing;
 return new;
end $$;
create trigger queue_reminder after insert on notification for each row execute function enqueue_external_reminder();
create function stop_external_reminder() returns trigger language plpgsql as $$
begin
 update reminder_delivery set state='CANCELLED',lease_until=null,last_error='UNSUBSCRIBED'
 where subscription_id=new.id and state in ('WAITING','SENDING','FAILED');
 return new;
end $$;
create trigger stop_reminder after update on reminder_subscription for each row when(new.revoked_at is not null) execute function stop_external_reminder();
