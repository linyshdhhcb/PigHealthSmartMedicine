create table work_item (
    id uuid primary key default gen_random_uuid(),
    space text not null check(space in ('PERSONAL','PLATFORM','FARM')),
    farm_id uuid references farm,
    kind text not null check(kind in ('INVITATION','HANDOVER','REVIEW','DUTY')),
    source_id uuid not null default gen_random_uuid(),
    title varchar(100) not null,
    assignee uuid references account,
    queue text check(queue in ('ADMIN','MANAGER')),
    pen_id uuid,
    role text check(role in ('WORKER','VET')),
    priority text not null default 'NORMAL' check(priority in ('NORMAL','URGENT')),
    status text not null default 'OPEN' check(status in ('OPEN','DONE','CANCELLED','EXPIRED')),
    round_no integer not null default 1,
    row_version bigint not null default 1,
    due_at timestamptz not null,
    created_at timestamptz not null default now(),
    closed_at timestamptz,
    resolution varchar(240),
    check(num_nonnulls(assignee,queue)=1),
    check((space='FARM')=(farm_id is not null)),
    check((kind='DUTY')=(role is not null and pen_id is not null)),
    foreign key(farm_id,pen_id) references pen(farm_id,id),
    unique(kind,source_id)
);
create index my_tasks on work_item(space,farm_id,assignee,created_at desc,id desc);
create index due_tasks on work_item(due_at,id) where status='OPEN';
create index queue_tasks on work_item(queue,farm_id,due_at) where status='OPEN';
create table notification (
    id uuid primary key default gen_random_uuid(),
    work_id uuid not null references work_item,
    recipient uuid not null references account,
    event text not null,
    round_no integer not null,
    created_at timestamptz not null default now(),
    read_at timestamptz,
    unique(work_id,recipient,event,round_no)
);
create index inbox_page on notification(recipient,created_at desc,id desc);
create index unread on notification(recipient,work_id) where read_at is null;
create trigger capture after insert or update on work_item for each row execute function capture_change();

-- A single active grant must match the action and the assigned pen.
create view duty_candidate as
select distinct m.farm_id,m.account_id,m.id as member_id,g.role,p.id as pen_id,a.login_norm
from membership m join account a on a.id=m.account_id and a.enabled
join role_grant g on g.farm_id=m.farm_id and g.membership_id=m.id
join pen p on p.farm_id=m.farm_id and (p.id=g.pen_id or p.house_id=g.house_id)
where m.status='ACTIVE' and g.revoked_at is null and (g.valid_to is null or g.valid_to>now())
and p.enabled and g.role in ('VET','WORKER');

create view farm_supervisor as
select m.farm_id,m.account_id from membership m join account a on a.id=m.account_id and a.enabled
join role_grant g on g.membership_id=m.id and g.farm_id=m.farm_id
where m.status='ACTIVE' and g.role='FARM_MANAGER' and g.revoked_at is null;

create view work_state as
select w.*,
    case when status='OPEN' and kind<>'DUTY' and due_at<=now() then 'EXPIRED'
         when status='OPEN' and kind='DUTY' and (assignee is null or not exists(
           select from duty_candidate c where c.farm_id=w.farm_id and c.account_id=w.assignee
           and c.pen_id=w.pen_id and c.role=w.role)) then 'UNASSIGNED'
         else status end as current_status
from work_item w;

create function deliver_work(item work_item, event_name text) returns void language sql as $$
    insert into notification(work_id,recipient,event,round_no)
    select item.id, receiver, event_name, item.round_no from (
        select item.assignee as receiver where item.assignee is not null
        union
        select a.id from account a where item.queue='ADMIN' and a.enabled and a.admin
        union
        select s.account_id from farm_supervisor s where s.farm_id=item.farm_id
        and (item.queue='MANAGER' or event_name in ('URGENT','OVERDUE','DONE','CANCELLED'))
    ) recipients
    on conflict do nothing
$$;

create function notify_work() returns trigger language plpgsql as $$
begin
    if new.status<>'OPEN' then perform deliver_work(new,new.status);
    elsif new.queue='MANAGER' then perform deliver_work(new,'UNASSIGNED');
    elsif new.priority='URGENT' then perform deliver_work(new,'URGENT');
    elsif new.round_no>1 then perform deliver_work(new,'REASSIGNED');
    else perform deliver_work(new,'ASSIGNED');
    end if;
    return new;
end $$;
create trigger work_delivery after insert or update of status,round_no on work_item
    for each row execute function notify_work();

-- Source state changes and inbox delivery commit together. Personal invitations contain no credentials.
create function project_governance_work() returns trigger language plpgsql as $$
declare
    invite boolean := tg_table_name='invitation';
    target_user uuid;
    deadline timestamptz := new.expires_at;
    item_kind text := case when invite then 'INVITATION' else 'HANDOVER' end;
begin
    if new.status='PENDING' then
        if invite then target_user:=new.target; deadline:=least(new.expires_at,new.valid_to); else target_user:=new.incoming; end if;
        insert into work_item(space,kind,source_id,title,assignee,due_at)
        select 'PERSONAL',item_kind,new.id,
            case when invite then '入场邀请 · ' else '接任确认 · ' end || code,
            target_user,deadline from farm where id=new.farm_id
        on conflict do nothing;
    else
        update work_item set closed_at=now(),row_version=row_version+1,
            status=case when new.status in ('ACCEPTED','CONFIRMED') then 'DONE'
                        when new.status='EXPIRED' then 'EXPIRED' else 'CANCELLED' end,
            resolution=new.status
        where source_id=new.id and kind in (item_kind,'REVIEW') and status='OPEN';
        if not invite and new.status='ACCEPTED' then
            insert into work_item(space,kind,source_id,title,queue,due_at)
            select 'PLATFORM','REVIEW',new.id,'交接复核 · '||code,'ADMIN',new.expires_at
            from farm where id=new.farm_id on conflict do nothing;
        end if;
    end if;
    return new;
end $$;
create trigger invite_work after insert or update of status on invitation
    for each row execute function project_governance_work();
create trigger transfer_work after insert or update of status on manager_handover
    for each row execute function project_governance_work();

-- Backfill only outstanding work without changing source rows.
insert into work_item(space,kind,source_id,title,assignee,due_at)
select 'PERSONAL','INVITATION',i.id,'入场邀请 · '||f.code,i.target,least(i.expires_at,i.valid_to)
from invitation i join farm f on f.id=i.farm_id where i.status='PENDING' and least(i.expires_at,i.valid_to)>now();
insert into work_item(space,kind,source_id,title,assignee,queue,due_at)
select case when h.status='PENDING' then 'PERSONAL' else 'PLATFORM' end,
       case when h.status='PENDING' then 'HANDOVER' else 'REVIEW' end,h.id,
       case when h.status='PENDING' then '接任确认 · ' else '交接复核 · ' end||f.code,
       case when h.status='PENDING' then h.incoming end,
       case when h.status='ACCEPTED' then 'ADMIN' end,h.expires_at
from manager_handover h join farm f on f.id=h.farm_id
where h.status in ('PENDING','ACCEPTED') and h.expires_at>now();
