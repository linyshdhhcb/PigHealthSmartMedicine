create table manager_handover (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null references farm,
    outgoing uuid not null references account,
    incoming uuid not null references account,
    initiated_by uuid not null references account,
    reason varchar(240) not null,
    status text not null default 'PENDING' check(status in ('PENDING','ACCEPTED','CONFIRMED','CANCELLED')),
    expires_at timestamptz not null default now()+interval '48 hours',
    row_version bigint not null default 1,
    check (incoming<>outgoing and incoming<>initiated_by)
);
create unique index open_handover on manager_handover(farm_id) where status in ('PENDING','ACCEPTED');
create index assigned_handover on manager_handover(incoming,status);
create unique index single_manager on role_grant(farm_id) where role='FARM_MANAGER' and revoked_at is null;
