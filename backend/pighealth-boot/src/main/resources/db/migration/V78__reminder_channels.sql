-- Preserve existing gateway subscriptions and pending deliveries.
alter table reminder_subscription add column channel text not null default 'GATEWAY'
 check(channel in ('GATEWAY','EMAIL'));
comment on column reminder_subscription.channel is '投递渠道：组织网关或已核验邮箱';
drop index reminder_active;
create unique index reminder_active on reminder_subscription(account_id,channel) where revoked_at is null;
alter table reminder_delivery drop constraint reminder_delivery_notification_id_key;
alter table reminder_delivery add constraint reminder_delivery_subscription_notification_key unique(subscription_id,notification_id);
create or replace function enqueue_external_reminder() returns trigger language plpgsql as $$
begin
 insert into reminder_delivery(subscription_id,notification_id)
 select s.id,new.id from reminder_subscription s join work_item w on w.id=new.work_id
 where s.account_id=new.recipient and s.revoked_at is null
 and (w.space<>'FARM' or exists(select from farm f where f.id=w.farm_id and f.status='ACTIVE'))
 on conflict(subscription_id,notification_id) do nothing;
 return new;
end $$;
-- Mail consent is for the verified address at consent time. Updating/reverifying
-- an address revokes the consent and cancels unsent work via stop_reminder.
create function revoke_email_reminder() returns trigger language plpgsql as $$
begin
 update reminder_subscription set revoked_at=clock_timestamp()
 where account_id=old.account_id and channel='EMAIL' and revoked_at is null;
 return new;
end $$;
create trigger revoke_email_reminder_after_profile_change
 after update of email,email_verified_at on user_profile for each row
 when(old.email is distinct from new.email or old.email_verified_at is distinct from new.email_verified_at)
 execute function revoke_email_reminder();
