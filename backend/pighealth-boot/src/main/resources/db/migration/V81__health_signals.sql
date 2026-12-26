alter table work_item drop constraint work_item_kind_check,
 add constraint work_item_kind_check check(kind in ('INVITATION','HANDOVER','REVIEW','DUTY','INSPECTION','INCIDENT','INFO','CONSULT','EXECUTION','CASE','DOCUMENT_REVIEW','CATALOG_REVIEW','RX_REVIEW','RX_EXECUTION','PREVENTION','STOCK_REVIEW','HEALTH_SIGNAL')),
 add check(kind<>'HEALTH_SIGNAL' or (space='FARM' and queue is not distinct from 'MANAGER' and role is null and pen_id is null));

create table health_signal_rule(
 farm_id uuid primary key references farm,
 pen_limit integer check(pen_limit between 2 and 10000),
 cross_limit integer check(cross_limit between 2 and 10000),
 row_version bigint not null default 1
);
comment on table health_signal_rule is '按猪场独立启用的异常聚集规则';
comment on column health_signal_rule.farm_id is '猪场编号';
comment on column health_signal_rule.pen_limit is '同栏当日异常数阈值，空表示停用';
comment on column health_signal_rule.cross_limit is '同舍当日异常栏数阈值，空表示停用';
comment on column health_signal_rule.row_version is '规则版本';

create table health_signal(
 id uuid primary key default gen_random_uuid(),
 farm_id uuid not null references farm,
 day date not null,
 house_id uuid not null,
 pen_id uuid,
 observed integer not null,
 threshold integer not null check(threshold>=2 and observed>=threshold),
 rule_version bigint not null,
 foreign key(farm_id,house_id) references house(farm_id,id),
 foreign key(farm_id,pen_id) references pen(farm_id,id),
 unique nulls not distinct(farm_id,day,house_id,pen_id)
);
comment on table health_signal is '健康聚集信号首次触发快照，办理状态由统一待办维护';
comment on column health_signal.id is '预警编号';
comment on column health_signal.farm_id is '猪场编号';
comment on column health_signal.day is '猪场当地日期';
comment on column health_signal.house_id is '猪舍编号';
comment on column health_signal.pen_id is '栏位编号，跨栏信号为空';
comment on column health_signal.observed is '触发时计数';
comment on column health_signal.threshold is '触发时阈值';
comment on column health_signal.rule_version is '触发时规则版本';
create trigger capture after insert on health_signal for each row execute function capture_change();
