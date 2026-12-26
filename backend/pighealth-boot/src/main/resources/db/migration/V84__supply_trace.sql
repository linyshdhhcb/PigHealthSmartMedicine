alter table medicine_stock_lot add column recall_reason varchar(240);
comment on column medicine_stock_lot.recall_reason is '批号召回原因，非空时禁止出库使用';

create table medicine_supply(
 event_id uuid primary key, farm_id uuid not null, lot_id uuid not null,
 receipt_id uuid not null, supplier varchar(100) not null, reference varchar(80) not null,
 actor uuid not null references account, created_at timestamptz not null default clock_timestamp(),
 foreign key(farm_id,lot_id,event_id) references medicine_stock_event(farm_id,lot_id,id),
 foreign key(farm_id,lot_id,receipt_id) references medicine_stock_event(farm_id,lot_id,id)
);
comment on table medicine_supply is '采购收货与退供流水关联';
comment on column medicine_supply.event_id is '采购关联流水';
comment on column medicine_supply.farm_id is '猪场编号';
comment on column medicine_supply.lot_id is '批号编号';
comment on column medicine_supply.receipt_id is '原始入库流水';
comment on column medicine_supply.supplier is '供应商';
comment on column medicine_supply.reference is '采购单号';
comment on column medicine_supply.actor is '登记人';
comment on column medicine_supply.created_at is '登记时间';
create index supply_receipt_lookup on medicine_supply(farm_id,lot_id,receipt_id);
create trigger immutable before update or delete or truncate on medicine_supply
 for each statement execute function reject_audit_edit();
