create table farm_sensor(
 id uuid primary key default gen_random_uuid(),
 farm_id uuid not null,
 pen_id uuid not null,
 code varchar(64) not null,
 metric text not null check(metric in ('TEMPERATURE','HUMIDITY')),
 max_age integer not null check(max_age between 1 and 1440),
 created_at timestamptz not null default clock_timestamp(),
 unique(farm_id,id), unique(farm_id,code),
 foreign key(farm_id,pen_id) references pen(farm_id,id)
);
comment on table farm_sensor is '栏位环境设备登记';
comment on column farm_sensor.id is '设备编号';
comment on column farm_sensor.farm_id is '猪场编号';
comment on column farm_sensor.pen_id is '映射栏位';
comment on column farm_sensor.code is '设备编码';
comment on column farm_sensor.metric is '采集指标';
comment on column farm_sensor.max_age is '时效分钟';
comment on column farm_sensor.created_at is '登记时间';
create table sensor_sample(
 id uuid primary key default gen_random_uuid(),
 farm_id uuid not null,
 sensor_id uuid not null,
 sampled_at timestamptz not null,
 reading numeric(9,3) not null,
 quality text not null check(quality in ('VALID','SUSPECT')),
 received_at timestamptz not null default clock_timestamp(),
 actor uuid not null references account,
 foreign key(farm_id,sensor_id) references farm_sensor(farm_id,id),
 unique(sensor_id,sampled_at),
 check(sampled_at<=received_at)
);
comment on table sensor_sample is '手动导入环境测量记录';
comment on column sensor_sample.id is '记录编号';
comment on column sensor_sample.farm_id is '猪场编号';
comment on column sensor_sample.sensor_id is '设备编号';
comment on column sensor_sample.sampled_at is '采集时间';
comment on column sensor_sample.reading is '原始读数';
comment on column sensor_sample.quality is '质量标记';
comment on column sensor_sample.received_at is '导入时间';
comment on column sensor_sample.actor is '导入人';
create trigger immutable before update or delete or truncate on sensor_sample
 for each statement execute function reject_audit_edit();
create trigger capture after insert on farm_sensor for each row execute function capture_change();
