create table account (
    id uuid primary key default gen_random_uuid(),
    login_norm varchar(64) not null unique,
    password_hash text,
    admin boolean not null default false,
    enabled boolean not null default true,
    challenge_digest text unique, challenge_until timestamptz,
    row_version bigint not null default 1
);
create table farm (
    id uuid primary key default gen_random_uuid(),
    code varchar(32) not null unique, name varchar(80) not null, timezone text not null,
    status text not null check (status in ('PREPARING','ACTIVE','FROZEN')),
    row_version bigint not null default 1
);
create table device_session (
    id uuid primary key default gen_random_uuid(),
    account_id uuid not null references account,
    token_digest text not null unique, device_key varchar(80) not null,
    active_space_id uuid references farm, context_epoch bigint not null default 1,
    expires_at timestamptz not null, revoked_at timestamptz
);
create index session_owner on device_session(account_id) where revoked_at is null;
create table membership (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null references farm, account_id uuid not null references account,
    status text not null check (status in ('ACTIVE','SUSPENDED','REMOVED')),
    row_version bigint not null default 1,
    unique(farm_id,account_id), unique(farm_id,id)
);
create index my_farms on membership(account_id,farm_id) where status='ACTIVE';
create table house (
    id uuid primary key default gen_random_uuid(), farm_id uuid not null references farm,
    code varchar(32) not null, name varchar(80) not null, enabled boolean not null default true,
    row_version bigint not null default 1, unique(farm_id,code), unique(farm_id,id)
);
create table pen (
    id uuid primary key default gen_random_uuid(), farm_id uuid not null, house_id uuid not null,
    code varchar(32) not null, name varchar(80) not null, enabled boolean not null default true,
    row_version bigint not null default 1, unique(farm_id,code), unique(farm_id,id),
    foreign key(farm_id,house_id) references house(farm_id,id)
);
create index pen_parent on pen(farm_id,house_id);
create table invitation (
    id uuid primary key default gen_random_uuid(), farm_id uuid not null references farm,
    target uuid not null references account, issued_by uuid not null references account,
    bindings jsonb not null, token_digest text not null unique,
    expires_at timestamptz not null, status text not null default 'PENDING'
);
create index pending_invitations on invitation(farm_id,target) where status='PENDING';
create table role_grant (
    id uuid primary key default gen_random_uuid(), farm_id uuid not null, membership_id uuid not null,
    role text not null check (role in ('FARM_MANAGER','WORKER','VET')),
    house_id uuid, pen_id uuid, granted_by uuid not null references account,
    granted_at timestamptz not null default now(), revoked_at timestamptz,
    check (num_nonnulls(house_id,pen_id)<=1 and
        (role<>'FARM_MANAGER' or num_nonnulls(house_id,pen_id)=0)),
    foreign key(farm_id,membership_id) references membership(farm_id,id),
    foreign key(farm_id,house_id) references house(farm_id,id),
    foreign key(farm_id,pen_id) references pen(farm_id,id)
);
create index active_grants on role_grant(farm_id,membership_id) where revoked_at is null;
create table audit_event (
    id uuid primary key default gen_random_uuid(), actor uuid not null references account,
    farm_id uuid references farm, action text not null, subject uuid, reason varchar(240),
    request_id uuid not null, happened_at timestamptz not null default now()
);
create index audit_space on audit_event(farm_id,happened_at desc);
create table command_receipt (
    actor uuid not null references account, key uuid not null, digest text not null,
    subject uuid not null, created_at timestamptz not null default now(), primary key(actor,key)
);
