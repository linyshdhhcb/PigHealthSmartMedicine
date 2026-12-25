-- F30 个人资料、邮箱验证码与收件地址频率限制。无存量数据回填。
create table user_profile (
    account_id uuid primary key references account(id),
    display_name varchar(48) not null default '',
    real_name varchar(48) not null default '',
    phone varchar(32) not null default '',
    email varchar(254),
    email_verified_at timestamptz,
    bio varchar(500) not null default '',
    avatar_png bytea check(avatar_png is null or octet_length(avatar_png) <= 262144),
    row_version bigint not null default 1 check(row_version > 0),
    updated_at timestamptz not null default clock_timestamp(),
    check(email_verified_at is null or email is not null)
);
comment on table user_profile is '用户个人资料';
comment on column user_profile.account_id is '账号主键';
comment on column user_profile.display_name is '用户昵称';
comment on column user_profile.real_name is '真实姓名';
comment on column user_profile.phone is '联系电话';
comment on column user_profile.email is '联系邮箱';
comment on column user_profile.email_verified_at is '邮箱核验时间';
comment on column user_profile.bio is '个人简介';
comment on column user_profile.avatar_png is '规范化头像PNG';
comment on column user_profile.row_version is '资料乐观锁版本';
comment on column user_profile.updated_at is '最近修改时间';
create table user_email_challenge (
    account_id uuid primary key references account(id),
    session_id uuid,
    target_email varchar(254),
    code_digest char(64),
    expires_at timestamptz,
    attempts integer not null default 0 check(attempts between 0 and 5),
    window_started_at timestamptz not null default clock_timestamp(),
    sent_count integer not null default 0 check(sent_count between 0 and 5),
    last_sent_at timestamptz,
    check((code_digest is null and target_email is null and session_id is null and expires_at is null) or (code_digest is not null and target_email is not null and session_id is not null and expires_at is not null))
);
comment on table user_email_challenge is '用户邮箱验证码及账号频率限制';
comment on column user_email_challenge.account_id is '申请人账号';
comment on column user_email_challenge.session_id is '申请设备会话';
comment on column user_email_challenge.target_email is '待验证邮箱';
comment on column user_email_challenge.code_digest is '验证码HMAC摘要';
comment on column user_email_challenge.expires_at is '验证码截止时间';
comment on column user_email_challenge.attempts is '本次校验失败次数';
comment on column user_email_challenge.window_started_at is '发送频率窗口起点';
comment on column user_email_challenge.sent_count is '窗口内发送次数';
comment on column user_email_challenge.last_sent_at is '最近发送申请时间';
create table email_code_quota (
    target_digest char(64) primary key,
    window_started_at timestamptz not null default clock_timestamp(),
    sent_count integer not null default 0 check(sent_count between 0 and 5),
    last_sent_at timestamptz
);
comment on table email_code_quota is '邮箱目标验证码发送频率限制';
comment on column email_code_quota.target_digest is '收件邮箱HMAC摘要';
comment on column email_code_quota.window_started_at is '发送频率窗口起点';
comment on column email_code_quota.sent_count is '窗口内发送次数';
comment on column email_code_quota.last_sent_at is '最近发送申请时间';
create unique index user_profile_verified_email_unique on user_profile(lower(email)) where email_verified_at is not null;
create index email_code_quota_window on email_code_quota(window_started_at);
