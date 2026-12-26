create table farm_correction (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null references farm,
    kind text not null check(kind in ('HOUSE','PEN','TAG','WEIGHT','CASE')),
    target_id uuid not null,
    source_version bigint not null check(source_version>0),
    previous_value varchar(80) not null,
    replacement varchar(80) not null check(previous_value<>replacement),
    reason varchar(240) not null check(btrim(reason)<>''),
    actor uuid not null references account,
    created_at timestamptz not null default clock_timestamp(),
    unique(farm_id,kind,target_id,source_version),
    check(kind<>'CASE' or (previous_value in ('LINKED','VOID') and replacement in ('LINKED','VOID'))),
    check(case when kind='WEIGHT' then replacement ~ '^[0-9]{1,5}([.][0-9]{1,3})?$' and replacement::numeric>0 else true end)
);
comment on table farm_correction is '场舍及个体档案追加更正记录';
comment on column farm_correction.id is '更正记录编号';
comment on column farm_correction.farm_id is '所属猪场编号';
comment on column farm_correction.kind is '更正对象类别，场舍、栏位、耳标、体重或病例关联';
comment on column farm_correction.target_id is '对应场舍、栏位、个体、称重或病例关联记录编号';
comment on column farm_correction.source_version is '更正前场舍、栏位或个体的版本';
comment on column farm_correction.previous_value is '更正前的值或关联状态';
comment on column farm_correction.replacement is '更正后的值或关联状态';
comment on column farm_correction.reason is '更正理由，仅对授权人员显示';
comment on column farm_correction.actor is '执行更正的账号编号';
comment on column farm_correction.created_at is '服务端登记时间';

create trigger capture after insert on farm_correction for each row execute function capture_change();
create trigger immutable before update or delete or truncate on farm_correction
 for each statement execute function reject_audit_edit();

create view current_animal_case as
select a.* from animal_case a where coalesce((
    select replacement from farm_correction c
    where c.farm_id=a.farm_id and c.kind='CASE' and c.target_id=a.id
    order by c.source_version desc limit 1
),'LINKED')='LINKED';
