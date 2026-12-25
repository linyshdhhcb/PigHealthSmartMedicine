-- Existing executions have no consumption quantities; never infer or backfill them.
alter table public.prescription add column inventory_required boolean not null default false;
alter table public.prescription alter column inventory_required set default true;
comment on column public.prescription.inventory_required is '是否必须登记实际库存消耗（新处方强制，历史处方仅可明确说明未跟踪）';

-- Each entry is a single immutable stock-accounting action linked to the original EXECUTE record.
alter table public.prescription_event add constraint prescription_event_scope_uid unique(farm_id,prescription_id,id);
create table public.prescription_stock_action (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null,
    prescription_id uuid not null,
    execution_event_id uuid not null,
    actor uuid not null references account,
    kind text not null check(kind in ('EXECUTION','LEGACY_UNTRACKED','CORRECTION')),
    reason varchar(240) not null check(btrim(reason)<>''),
    created_at timestamptz not null default clock_timestamp(),
    unique(farm_id,prescription_id,id),
    foreign key(farm_id,prescription_id,execution_event_id)
      references prescription_event(farm_id,prescription_id,id)
);
create unique index prescription_stock_initial on public.prescription_stock_action(prescription_id)
where kind in ('EXECUTION','LEGACY_UNTRACKED');
create index prescription_stock_actions_lookup on public.prescription_stock_action(farm_id,prescription_id,created_at desc,id);
create trigger immutable_prescription_stock_action before update or delete or truncate on public.prescription_stock_action
 for each statement execute function reject_audit_edit();
comment on table public.prescription_stock_action is '处方实际执行库存核算及更正记录';
comment on column public.prescription_stock_action.id is '库存核算动作ID';
comment on column public.prescription_stock_action.farm_id is '所属猪场ID';
comment on column public.prescription_stock_action.prescription_id is '原处方ID';
comment on column public.prescription_stock_action.execution_event_id is '原实际执行事件ID';
comment on column public.prescription_stock_action.actor is '登记或更正操作账号ID';
comment on column public.prescription_stock_action.kind is '库存核算动作类型';
comment on column public.prescription_stock_action.reason is '实际核算或更正原因';
comment on column public.prescription_stock_action.created_at is '登记时间';

alter table public.medicine_stock_event add column source_type text not null default 'MANUAL',
 add column prescription_id uuid,add column source_id uuid;
alter table public.medicine_stock_event add constraint medicine_stock_source_check check(
 (source_type='MANUAL' and prescription_id is null and source_id is null) or
 (source_type in ('PRESCRIPTION','PRESCRIPTION_CORRECTION') and prescription_id is not null and source_id is not null
  and kind in ('ISSUE','REVERSAL')));
alter table public.medicine_stock_event add foreign key(farm_id,prescription_id,source_id)
 references public.prescription_stock_action(farm_id,prescription_id,id);
create index medicine_stock_prescription_source on public.medicine_stock_event(farm_id,prescription_id,source_id)
where prescription_id is not null;
comment on column public.medicine_stock_event.source_type is '库存流水业务来源类型';
comment on column public.medicine_stock_event.prescription_id is '关联原处方ID（手工流水为空）';
comment on column public.medicine_stock_event.source_id is '关联库存核算动作ID（手工流水为空）';

create table public.medicine_stock_threshold (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null references farm,
    medicine_entry_id uuid not null references catalog_entry,
    unit varchar(24) not null check(unit=btrim(unit) and unit<>'' and unit !~ '[[:cntrl:]]'),
    minimum_balance numeric(15,3) check(minimum_balance>=0),
    row_version bigint not null default 1 check(row_version>0),
    updated_by uuid not null references account,
    updated_at timestamptz not null default clock_timestamp(),
    unique(farm_id,medicine_entry_id,unit)
);
create trigger capture after insert or update on public.medicine_stock_threshold
 for each row execute function capture_change();
comment on table public.medicine_stock_threshold is '猪场药品单位级可用库存预警阈值';
comment on column public.medicine_stock_threshold.id is '阈值配置ID';
comment on column public.medicine_stock_threshold.farm_id is '所属猪场ID';
comment on column public.medicine_stock_threshold.medicine_entry_id is '药品目录条目ID';
comment on column public.medicine_stock_threshold.unit is '库存计量单位';
comment on column public.medicine_stock_threshold.minimum_balance is '低库存阈值（空表示未配置）';
comment on column public.medicine_stock_threshold.row_version is '乐观锁版本';
comment on column public.medicine_stock_threshold.updated_by is '最近更新账号ID';
comment on column public.medicine_stock_threshold.updated_at is '最近更新时间';
