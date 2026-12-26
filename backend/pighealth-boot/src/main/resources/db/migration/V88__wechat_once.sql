create table wechat_once (
 binding_id uuid primary key references identity_binding,
 session_id uuid not null references device_session,
 farm_id uuid not null references farm,
 context_epoch bigint not null,
 template_id varchar(128) not null,
 envelope text,
 granted_at timestamptz not null default clock_timestamp(),
 notification_id uuid unique references notification,
 state text not null check(state in ('WAITING','UNKNOWN','ACCEPTED','REJECTED','CANCELLED')),
 check((state='WAITING')=(envelope is not null))
);
comment on table wechat_once is '每微信绑定最多一个待投递的一次性授权';
comment on column wechat_once.binding_id is '已核验的微信绑定';
comment on column wechat_once.session_id is '授权小程序会话';
comment on column wechat_once.farm_id is '授权猪场';
comment on column wechat_once.context_epoch is '授权上下文版本';
comment on column wechat_once.template_id is '待办模板编号';
comment on column wechat_once.envelope is '待投递接收者密文';
comment on column wechat_once.granted_at is '授权时间';
comment on column wechat_once.notification_id is '消费授权的消息';
comment on column wechat_once.state is '投递状态';
