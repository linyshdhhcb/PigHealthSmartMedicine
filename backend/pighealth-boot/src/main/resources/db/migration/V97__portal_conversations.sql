-- Personal portal threads have no farm context and cannot be read by workplace roles.
create table portal_conversation (
    id uuid primary key default gen_random_uuid(),
    owner_id uuid not null references account(id),
    title varchar(80) not null check (title ~ '[^[:space:]]'),
    row_version bigint not null default 0,
    turn_count integer not null default 0 check (turn_count >= 0),
    created_at timestamptz not null default clock_timestamp(),
    updated_at timestamptz not null default clock_timestamp(),
    check (row_version >= turn_count),
    unique (owner_id, id)
);
create index portal_conversation_history on portal_conversation(owner_id, updated_at desc, id desc);

create table portal_turn (
    id uuid primary key default gen_random_uuid(),
    owner_id uuid not null,
    conversation_id uuid not null,
    request_id uuid not null,
    sequence_no integer not null check (sequence_no > 0),
    question varchar(500) not null check (question ~ '[^[:space:]]'),
    answer jsonb not null check (jsonb_typeof(answer) = 'object'),
    created_at timestamptz not null default clock_timestamp(),
    foreign key (owner_id, conversation_id) references portal_conversation(owner_id, id) on delete cascade,
    unique (owner_id, request_id),
    unique (owner_id, conversation_id, sequence_no)
);

comment on table portal_conversation is '官网个人问答会话，不关联猪场';
comment on column portal_conversation.id is '官网会话标识';
comment on column portal_conversation.owner_id is '会话所有者账号标识';
comment on column portal_conversation.title is '会话标题';
comment on column portal_conversation.row_version is '会话并发控制版本，完成问答或改名时递增';
comment on column portal_conversation.turn_count is '会话已完成问答轮数';
comment on column portal_conversation.created_at is '会话创建时间';
comment on column portal_conversation.updated_at is '会话最近更新时间';

comment on table portal_turn is '官网个人会话中已完成的问答轮次';
comment on column portal_turn.id is '问答轮次标识';
comment on column portal_turn.owner_id is '会话所有者账号标识，与所属会话一致';
comment on column portal_turn.conversation_id is '所属官网会话标识';
comment on column portal_turn.request_id is '账号内唯一的提问请求标识';
comment on column portal_turn.sequence_no is '会话内从一开始的轮次序号';
comment on column portal_turn.question is '本轮用户原始问题';
comment on column portal_turn.answer is '本轮回答、公开引用与证据校验信息';
comment on column portal_turn.created_at is '本轮问答完成时间';
