-- Business occurrence never changes the booked position timeline.
alter table stock_event
 add column occurred_at timestamptz,
 add column exit_category text,
 add check (occurred_at is null or (type <> 'CORRECTION' and occurred_at <= happened_at)),
 add check (exit_category is null or (type='OUT' and exit_category in ('DEATH','CULL','SALE','OTHER')));
comment on column stock_event.occurred_at is '现场真实发生时间，未填或历史未知为空，不影响记账时点';
comment on column stock_event.exit_category is '出栏分类，死亡、淘汰、销售或其他，历史未登记为空';
comment on column stock_event.happened_at is '服务端记账生效时间，存栏与位置快照以此为准';
create index stock_event_farm_booked on stock_event(farm_id,happened_at desc,id desc);

alter table health_signal_rule add column last_scanned_day date;
comment on column health_signal_rule.last_scanned_day is '最近扫描的猪场当地日期，跨日从该日补扫，重新配置时清空';
