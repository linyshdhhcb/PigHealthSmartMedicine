create table herd_batch (
    id uuid primary key default gen_random_uuid(), farm_id uuid not null references farm,
    code varchar(32) not null, opened_at timestamptz not null default now(), archived_at timestamptz,
    row_version bigint not null default 1, unique(farm_id,id), unique(farm_id,code)
);
create table batch_balance (
    farm_id uuid not null, batch_id uuid not null, pen_id uuid not null,
    head_count integer not null check(head_count>=0), location_version bigint not null,
    primary key(farm_id,batch_id,pen_id),
    foreign key(farm_id,batch_id) references herd_batch(farm_id,id),
    foreign key(farm_id,pen_id) references pen(farm_id,id)
);
create index balance_pen on batch_balance(farm_id,pen_id);
create table stock_event (
    id uuid primary key default gen_random_uuid(), farm_id uuid not null references farm,
    actor uuid not null references account, happened_at timestamptz not null default now(),
    reason varchar(240) not null, type text not null, unique(farm_id,id)
);
create table stock_entry (
    farm_id uuid not null, event_id uuid not null, batch_id uuid not null, pen_id uuid not null,
    delta integer not null check(delta<>0), resulting_count integer not null check(resulting_count>=0),
    primary key(farm_id,event_id,batch_id,pen_id),
    foreign key(farm_id,event_id) references stock_event(farm_id,id),
    foreign key(farm_id,batch_id,pen_id) references batch_balance(farm_id,batch_id,pen_id)
);
