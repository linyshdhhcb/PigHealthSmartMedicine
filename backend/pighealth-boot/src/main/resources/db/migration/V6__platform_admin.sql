create table admin_grant (
    id uuid primary key default gen_random_uuid(),
    account_id uuid not null references account,
    granted_by uuid references account,
    granted_at timestamptz not null default now(),
    revoked_at timestamptz,
    revoked_by uuid references account,
    check(account_id<>granted_by and account_id<>revoked_by)
);
create unique index current_admin on admin_grant(account_id) where revoked_at is null;
insert into admin_grant(account_id) select id from account where admin;
