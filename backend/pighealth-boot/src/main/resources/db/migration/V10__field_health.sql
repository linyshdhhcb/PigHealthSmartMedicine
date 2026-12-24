create view health_position as
select b.farm_id,b.batch_id,b.pen_id,p.house_id,b.head_count,b.location_version,
       h.name house_name,p.name pen_name,t.code batch_code
from batch_balance b join herd_batch t on t.id=b.batch_id
join pen p on p.id=b.pen_id join house h on h.id=p.house_id
where b.head_count>0 and t.archived_at is null and p.enabled and h.enabled;

create table inspection_plan (
    id uuid primary key default gen_random_uuid(), farm_id uuid not null references farm,
    name varchar(60) not null, batch_id uuid not null, pen_id uuid not null,
    member_id uuid not null, checklist jsonb not null, timezone text not null,
    cadence_days int not null check(cadence_days between 0 and 365),
    deadline_minutes int not null check(deadline_minutes between 1 and 10080),
    next_at timestamptz, status text not null default 'ACTIVE' check(status in ('ACTIVE','PAUSED','FINISHED')),
    row_version bigint not null default 1,
    unique(farm_id,id), foreign key(farm_id,member_id) references membership(farm_id,id),
    foreign key(farm_id,batch_id,pen_id) references batch_balance(farm_id,batch_id,pen_id)
);
create index plan_due on inspection_plan(next_at,farm_id) where status='ACTIVE';

-- Each immutable plan is one revision with one target. Pause and create a successor to change its rules.
create table inspection_task (
    id uuid primary key default gen_random_uuid(), farm_id uuid not null, plan_id uuid not null,
    slot_start timestamptz not null, location_version bigint not null,
    status text not null default 'PENDING' check(status in ('PENDING','STARTED','DONE','CANCELLED','MOVED')),
    unique(farm_id,id), unique(plan_id,slot_start),
    foreign key(farm_id,plan_id) references inspection_plan(farm_id,id)
);
create table inspection_record (
    id uuid primary key default gen_random_uuid(), farm_id uuid not null, task_id uuid not null unique,
    author uuid not null references account, observed_at timestamptz not null,
    observed_count int not null check(observed_count>0), outcome text not null check(outcome in ('NORMAL','ABNORMAL')),
    answers jsonb not null, notes varchar(1000), snapshot jsonb not null, row_version bigint not null default 1,
    unique(farm_id,id), foreign key(farm_id,task_id) references inspection_task(farm_id,id)
);
create table inspection_correction (
    id uuid primary key default gen_random_uuid(), farm_id uuid not null, record_id uuid not null,
    author uuid not null references account, created_at timestamptz not null default now(),
    reason varchar(240) not null, changes varchar(1000) not null,
    foreign key(farm_id,record_id) references inspection_record(farm_id,id)
);

create table vet_shift (
    id uuid primary key default gen_random_uuid(), farm_id uuid not null, member_id uuid not null,
    starts_at timestamptz not null, ends_at timestamptz not null, check(ends_at>starts_at),
    row_version bigint not null default 1, status text not null default 'ACTIVE' check(status in ('ACTIVE','CANCELLED')),
    foreign key(farm_id,member_id) references membership(farm_id,id)
);
create index vet_hours on vet_shift(farm_id,member_id,starts_at,ends_at);
create view on_call as
select distinct c.farm_id,c.account_id,c.pen_id from duty_candidate c join vet_shift s
on s.member_id=c.member_id and s.farm_id=c.farm_id where c.role='VET' and s.status='ACTIVE'
and s.starts_at<=now() and s.ends_at>now();

create table incident (
    id uuid primary key default gen_random_uuid(), farm_id uuid not null, record_id uuid,
    reporter uuid not null references account, batch_id uuid not null, pen_id uuid not null, house_id uuid not null,
    snapshot jsonb not null, occurred_at timestamptz not null, received_at timestamptz not null default now(),
    affected_count integer check(affected_count>0), count_unknown boolean not null,
    check(count_unknown=(affected_count is null)), discrepancy varchar(240),
    priority text not null check(priority in ('NORMAL','HIGH')), description varchar(2000) not null,
    attachment_pending boolean not null, unique(farm_id,id),
    foreign key(farm_id,record_id) references inspection_record(farm_id,id),
    foreign key(farm_id,batch_id,pen_id) references batch_balance(farm_id,batch_id,pen_id),
    foreign key(farm_id,house_id) references house(farm_id,id)
);
create index incident_area on incident(farm_id,pen_id,received_at desc);
create index incident_record on incident(farm_id,record_id);
create table incident_supplement (
    id uuid primary key default gen_random_uuid(), farm_id uuid not null, incident_id uuid not null,
    author uuid not null references account, created_at timestamptz not null default now(),
    description varchar(2000) not null, unique(farm_id,incident_id,id),
    foreign key(farm_id,incident_id) references incident(farm_id,id)
);
create table health_file (
    id uuid primary key, farm_id uuid not null references farm, owner_id uuid not null references account,
    digest text not null, size_bytes integer not null, media_type text not null,
    created_at timestamptz not null default now(), incident_id uuid, supplement_id uuid,
    check(supplement_id is null or incident_id is not null),
    foreign key(farm_id,incident_id) references incident(farm_id,id),
    foreign key(farm_id,incident_id,supplement_id) references incident_supplement(farm_id,incident_id,id)
);
create index file_incident on health_file(farm_id,incident_id);
create table health_submission (
    farm_id uuid not null references farm, actor uuid not null references account, client_event_id uuid not null,
    digest text not null, subject uuid not null, primary key(farm_id,actor,client_event_id)
);

do $$
declare tab text;
begin
    foreach tab in array array['inspection_plan','inspection_task','inspection_record','inspection_correction',
        'incident','incident_supplement','vet_shift','health_file']
    loop
        execute format('create trigger capture after insert or update on %I for each row execute function capture_change()',tab);
    end loop;
end $$;

alter table work_item drop constraint work_item_check2, drop constraint work_item_kind_check,
    drop constraint work_item_queue_check,
    add check(kind in ('INVITATION','HANDOVER','REVIEW','DUTY','INSPECTION','INCIDENT')),
    add check(queue in ('ADMIN','MANAGER','VET')),
    add check((kind in ('DUTY','INSPECTION','INCIDENT'))=(role is not null and pen_id is not null));

drop view work_state;
create view work_state as
select w.*,
    case when status='OPEN' and space<>'FARM' and due_at<=now() then 'EXPIRED'
         when status='OPEN' and space='FARM' and (
           queue='MANAGER' or (queue='VET' and not exists(select from on_call v where v.farm_id=w.farm_id and v.pen_id=w.pen_id))
           or (assignee is not null and not exists(select from duty_candidate c where c.farm_id=w.farm_id
           and c.account_id=w.assignee and c.pen_id=w.pen_id and c.role=w.role))) then 'UNASSIGNED'
         else status end as current_status
from work_item w;

create or replace function deliver_work(item work_item,event_name text) returns void language sql as $$
    insert into notification(work_id,recipient,event,round_no)
    select item.id, receiver, event_name, item.round_no from (
        select item.assignee as receiver where item.assignee is not null
        union
        select a.id from account a where item.queue='ADMIN' and a.enabled and a.admin
        union
        select v.account_id from on_call v where item.queue='VET' and v.farm_id=item.farm_id and v.pen_id=item.pen_id
        union
        select s.account_id from farm_supervisor s where s.farm_id=item.farm_id
        and (item.queue='MANAGER' or event_name in ('URGENT','OVERDUE','DONE','CANCELLED'))
    ) recipients on conflict do nothing
$$;

create or replace function release_duties() returns trigger language plpgsql as $$
begin
    update work_item set assignee=null,queue='MANAGER',round_no=round_no+1,row_version=row_version+1
    where space='FARM' and status='OPEN' and
      ((tg_table_name='account' and assignee=new.id) or (tg_table_name='pen' and pen_id=new.id));
    return new;
end $$;

-- A new stock version requires an explicit recheck. Never silently follow a moved batch.
create function hold_moved_inspections() returns trigger language plpgsql as $$
begin
    with held as (
        update inspection_task t set status='MOVED' from inspection_plan p
        where t.plan_id=p.id and p.batch_id=new.batch_id and p.pen_id=new.pen_id
        and t.status in ('PENDING','STARTED') and t.location_version<>new.location_version returning t.id
    )
    update work_item set assignee=null,queue='MANAGER',row_version=row_version+1,round_no=round_no+1
    where kind='INSPECTION' and source_id in(select id from held);
    return new;
end $$;
create trigger stock_inspection after update of location_version on batch_balance
    for each row execute function hold_moved_inspections();
