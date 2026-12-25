-- F27. Physical stock is separate from prescriptions; no opening stock is inferred.
alter table catalog_revision add constraint catalog_revision_entry_id_unique unique(entry_id,id);
create table medicine_stock_lot (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null references farm,
    medicine_entry_id uuid not null references catalog_entry,
    medicine_revision_id uuid not null,
    lot_no varchar(80) not null check(lot_no=btrim(lot_no) and lot_no<>'' and lot_no !~ '[[:cntrl:]]'),
    unit varchar(24) not null check(unit=btrim(unit) and unit<>'' and unit !~ '[[:cntrl:]]'),
    expires_on date,
    balance numeric(15,3) not null default 0 check(balance>=0),
    row_version bigint not null default 0 check(row_version>=0),
    created_at timestamptz not null default clock_timestamp(),
    unique(farm_id,id), unique(farm_id,medicine_entry_id,lot_no),
    foreign key(medicine_entry_id,medicine_revision_id) references catalog_revision(entry_id,id)
);
create table medicine_stock_event (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null,
    lot_id uuid not null,
    actor uuid not null references account,
    kind text not null check(kind in ('RECEIPT','ISSUE','COUNT','REVERSAL')),
    delta numeric(15,3) not null,
    balance numeric(15,3) not null check(balance>=0),
    version bigint not null check(version>0),
    reason varchar(240) not null check(btrim(reason)<>''),
    reversed_event_id uuid,
    happened_at timestamptz not null default clock_timestamp(),
    unique(farm_id,lot_id,id), unique(lot_id,version), unique(reversed_event_id),
    foreign key(farm_id,lot_id) references medicine_stock_lot(farm_id,id),
    foreign key(farm_id,lot_id,reversed_event_id) references medicine_stock_event(farm_id,lot_id,id),
    check((kind='REVERSAL')=(reversed_event_id is not null)),
    check((kind<>'RECEIPT' or delta>0) and (kind<>'ISSUE' or delta<0))
);
create index medicine_stock_event_farm on medicine_stock_event(farm_id,lot_id,version desc);
create trigger immutable_medicine_stock_event before update or delete or truncate on medicine_stock_event
 for each statement execute function reject_audit_edit();