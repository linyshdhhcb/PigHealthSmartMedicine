alter table work_item drop constraint work_item_kind_check,
    add constraint work_item_kind_check check(kind in (
        'INVITATION','HANDOVER','REVIEW','DUTY','INSPECTION','INCIDENT','INFO','CONSULT',
        'EXECUTION','CASE','DOCUMENT_REVIEW','CATALOG_REVIEW','RX_REVIEW','RX_EXECUTION',
        'PREVENTION','STOCK_REVIEW','HEALTH_SIGNAL','FARM_CHANGE')),
    add constraint farm_change_receipt_scope check(kind <> 'FARM_CHANGE'
        or (space='PERSONAL' and status='DONE' and assignee is not null));

create table farm_change_request (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null references farm,
    farm_version bigint not null,
    requester uuid not null references account,
    action text not null,
    reviewer uuid references account,
    reason varchar(240) not null,
    reply varchar(240),
    status text not null default 'OPEN',
    created_at timestamptz not null default clock_timestamp(),
    closed_at timestamptz,
    check(action in ('FREEZE','RESTORE')),
    check(status in ('OPEN','APPROVED','DECLINED')),
    check(reviewer is distinct from requester)
);
comment on table farm_change_request is '猪场启停申请与平台回执';
comment on column farm_change_request.id is '记录编号';
comment on column farm_change_request.farm_id is '所属猪场';
comment on column farm_change_request.farm_version is '申请时猪场版本';
comment on column farm_change_request.requester is '原申请人';
comment on column farm_change_request.action is '冻结或恢复';
comment on column farm_change_request.reviewer is '平台处理人';
comment on column farm_change_request.reason is '申请原因';
comment on column farm_change_request.reply is '平台答复';
comment on column farm_change_request.status is '处理状态';
comment on column farm_change_request.created_at is '申请时间';
comment on column farm_change_request.closed_at is '受理时间';
create trigger capture after insert or update on farm_change_request for each row execute function capture_change();

create table work_transfer (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null references farm,
    work_id uuid not null references work_item,
    work_version bigint not null,
    manager uuid not null references account,
    previous_owner uuid not null references account,
    recipient uuid not null references account,
    reason varchar(240) not null,
    status text not null default 'OPEN',
    created_at timestamptz not null default clock_timestamp(),
    expires_at timestamptz not null default (clock_timestamp()+interval '24 hours'),
    closed_at timestamptz,
    check(status in ('OPEN','ACCEPTED','DECLINED','CANCELLED','EXPIRED')),
    check(previous_owner<>recipient and manager<>recipient)
);
comment on table work_transfer is '普通工作交接与接收回执';
comment on column work_transfer.id is '记录编号';
comment on column work_transfer.farm_id is '所属猪场';
comment on column work_transfer.work_id is '原工作项';
comment on column work_transfer.work_version is '发起时版本';
comment on column work_transfer.manager is '发起管理者';
comment on column work_transfer.previous_owner is '原负责人';
comment on column work_transfer.recipient is '拟接收人';
comment on column work_transfer.reason is '交接原因';
comment on column work_transfer.status is '接收状态';
comment on column work_transfer.created_at is '发起时间';
comment on column work_transfer.expires_at is '确认截止时间';
comment on column work_transfer.closed_at is '处理时间';
create trigger capture after insert or update on work_transfer for each row execute function capture_change();

create unique index pending_farm_change on farm_change_request(farm_id) where status='OPEN';
create unique index pending_work_transfer on work_transfer(work_id) where status='OPEN';
create index recent_work_transfers on work_transfer(farm_id,recipient,created_at desc);
create index work_trace on audit_change(farm_id,(after_state->>'id'),seq) where entity='work_item';

-- A CASE work round also changes on reassignment and plan signing. The clinical
-- round starts only on opening/reopening. Keep one outstanding request visible
-- to its current recipient without re-enqueuing reminders for the same person.
create function carry_case_review() returns trigger language plpgsql as $$
declare
    started timestamptz;
    request notification%rowtype;
begin
    select r.opened_at into started from clinical_case k join case_round r on r.id=k.current_round_id
    where k.id=new.source_id and k.farm_id=new.farm_id and r.closed_at is null;
    if not found then return new; end if;

    update notification set round_no=new.round_no
    where work_id=new.id and event='FOLLOW_UP_RECORDED' and created_at>=started;
    if found then return new; end if;

    select * into request from notification where work_id=new.id and event='FOLLOW_UP_REQUEST'
    and created_at>=started order by round_no desc limit 1;
    if not found or new.assignee is null then return new; end if;
    if not exists(select from accessible_case k where k.id=new.source_id and k.farm_id=new.farm_id
                  and k.owner_vet_id=new.assignee) then return new; end if;
    if request.recipient=new.assignee then
        update notification set round_no=new.round_no where id=request.id;
    else
        insert into notification(work_id,recipient,event,round_no,created_at)
        values(new.id,new.assignee,'FOLLOW_UP_REQUEST',new.round_no,clock_timestamp());
    end if;
    return new;
end $$;
create trigger carry_case_review after update of round_no on work_item
for each row when (new.kind='CASE' and new.status='OPEN' and new.round_no<>old.round_no)
execute function carry_case_review();
