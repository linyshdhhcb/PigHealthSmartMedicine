create table identity_binding(
 id uuid primary key default gen_random_uuid(),account_id uuid not null references account,
 provider text not null check(provider='WECHAT'),client_id text not null,subject_digest text not null,
 created_at timestamptz not null default clock_timestamp(),revoked_at timestamptz,
 unique(account_id,id)
);
create unique index active_wechat on identity_binding(provider,client_id,subject_digest) where revoked_at is null;
create unique index account_wechat on identity_binding(account_id,provider,client_id) where revoked_at is null;
alter table device_session add column binding_id uuid,
 add foreign key(account_id,binding_id) references identity_binding(account_id,id);
create index session_binding on device_session(binding_id) where revoked_at is null;
alter table command_receipt add column farm_id uuid references farm;
