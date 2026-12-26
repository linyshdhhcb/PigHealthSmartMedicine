create table animal_weight(
 id uuid primary key default gen_random_uuid(),
 farm_id uuid not null,
 animal_id uuid not null,
 assignment_id uuid not null,
 kg numeric(8,3) not null check(kg>0),
 measured_at timestamptz not null default clock_timestamp(),
 actor uuid not null references account,
 foreign key(farm_id,animal_id,assignment_id) references animal_assignment(farm_id,animal_id,id)
);
comment on table animal_weight is '个体在栏时现场登记体重';
comment on column animal_weight.id is '称重记录编号';
comment on column animal_weight.farm_id is '猪场编号';
comment on column animal_weight.animal_id is '个体编号';
comment on column animal_weight.assignment_id is '称重时归属编号';
comment on column animal_weight.kg is '实际体重，千克';
comment on column animal_weight.measured_at is '登记时刻';
comment on column animal_weight.actor is '登记人';
create index weight_by_animal on animal_weight(farm_id,animal_id,measured_at desc);
create trigger capture after insert on animal_weight for each row execute function capture_change();
create trigger immutable before update or delete or truncate on animal_weight
 for each statement execute function reject_audit_edit();
