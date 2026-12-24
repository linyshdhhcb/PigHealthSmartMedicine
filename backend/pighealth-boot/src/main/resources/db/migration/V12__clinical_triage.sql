alter table incident
    add column status text not null default 'WAITING'
        check(status in ('WAITING','IN_TRIAGE','NEEDS_INFO','DUPLICATE','IN_CASE','CLOSED','REVIEW')),
    add column first_accepted_at timestamptz,
    add column duplicate_of_id uuid,
    add column feedback varchar(500),
    add column closed_at timestamptz,
    add foreign key(farm_id,duplicate_of_id) references incident(farm_id,id),
    add check(duplicate_of_id<>id and (status='DUPLICATE')=(duplicate_of_id is not null));
create index incident_root on incident(farm_id,duplicate_of_id) where duplicate_of_id is not null;

create table incident_event (
    id bigint generated always as identity primary key,
    farm_id uuid not null, incident_id uuid not null,
    actor_id uuid references account, action text not null, note varchar(500),
    happened_at timestamptz not null default clock_timestamp(),
    foreign key(farm_id,incident_id) references incident(farm_id,id)
);
create index incident_timeline on incident_event(farm_id,incident_id,id);
create trigger immutable_incident_history before update or delete or truncate on incident_event
    for each statement execute function reject_audit_edit();

create sequence clinical_number;
create table clinical_case (
    id uuid primary key default gen_random_uuid(), farm_id uuid not null references farm,
    case_no text not null default ('PH-'||nextval('clinical_number')),
    owner_vet_id uuid not null references account, status text not null default 'OPEN',
    current_round_id uuid, created_at timestamptz not null default clock_timestamp(),
    updated_at timestamptz not null default clock_timestamp(), row_version bigint not null default 1,
    unique(farm_id,id),unique(farm_id,case_no)
);
create index active_cases on clinical_case(farm_id,owner_vet_id,updated_at desc);
create table case_round (
    id uuid primary key default gen_random_uuid(),farm_id uuid not null,case_id uuid not null,
    round_no int not null,opened_at timestamptz not null default clock_timestamp(),
    unique(farm_id,case_id,id),unique(farm_id,case_id,round_no),
    foreign key(farm_id,case_id) references clinical_case(farm_id,id)
);
alter table clinical_case add foreign key(farm_id,id,current_round_id) references case_round(farm_id,case_id,id);
create table case_incident (
    farm_id uuid not null,case_id uuid not null,incident_id uuid not null,
    linked_at timestamptz not null default clock_timestamp(),ended_at timestamptz,
    primary key(farm_id,case_id,incident_id),
    foreign key(farm_id,case_id) references clinical_case(farm_id,id),
    foreign key(farm_id,incident_id) references incident(farm_id,id)
);
create unique index one_current_case on case_incident(farm_id,incident_id) where ended_at is null;
create trigger capture after insert or update on clinical_case for each row execute function capture_change();
create trigger capture after insert or update on case_incident for each row execute function capture_change();
create trigger capture after insert or update on case_round for each row execute function capture_change();

alter table work_item drop constraint work_item_kind_check,drop constraint work_item_check2,
    add check(kind in ('INVITATION','HANDOVER','REVIEW','DUTY','INSPECTION','INCIDENT','INFO')),
    add check((kind in ('DUTY','INSPECTION','INCIDENT','INFO'))=(role is not null and pen_id is not null));

-- A manager may have filed the original report without a worker grant.
create or replace view work_state as
select w.*,
    case when status='OPEN' and space<>'FARM' and due_at<=now() then 'EXPIRED'
         when status='OPEN' and space='FARM' and (
           queue='MANAGER' or (queue='VET' and not exists(select from on_call v where v.farm_id=w.farm_id and v.pen_id=w.pen_id))
           or (assignee is not null and not exists(select from duty_candidate c where c.farm_id=w.farm_id
           and c.account_id=w.assignee and c.pen_id=w.pen_id and c.role=w.role)
           and not (kind='INFO' and exists(select from farm_supervisor m where m.farm_id=w.farm_id and m.account_id=w.assignee))))
         then 'UNASSIGNED' else status end as current_status
from work_item w;

-- Never leave an active triage under a revoked grant. Keep its original clock and history.
create function release_triage() returns trigger language plpgsql as $$
begin
    update incident set status='WAITING' where farm_id=new.farm_id and id=new.source_id
        and status in ('IN_TRIAGE','NEEDS_INFO','REVIEW');
    if found then
        update work_item set status='CANCELLED',closed_at=now(),row_version=row_version+1
        where farm_id=new.farm_id and source_id=new.source_id and kind='INFO' and status='OPEN';
        insert into incident_event(farm_id,incident_id,action) values(new.farm_id,new.source_id,'RELEASED');
    end if;
    return new;
end $$;
create trigger release_triage after update of assignee,queue on work_item
    for each row when (new.kind='INCIDENT' and new.queue='MANAGER' and new.status='OPEN')
    execute function release_triage();

-- New reminders follow only the current round. No private case text is copied into the inbox.
create function incident_notice() returns trigger language plpgsql as $$
begin
    insert into notification(work_id,recipient,event,round_no)
    select w.id,i.reporter,'TRIAGE_'||new.action,w.round_no
    from incident i join work_item w on w.farm_id=i.farm_id and w.source_id=i.id and w.kind='INCIDENT'
    where i.id=new.incident_id and i.farm_id=new.farm_id
    and new.action in ('CLAIM','LINK','OPEN_CASE','CLOSE','REOPEN','TRANSFER','RELEASED')
    on conflict do nothing;
    return new;
end $$;
create trigger triage_notice after insert on incident_event for each row execute function incident_notice();

create view triage_source as
select i.farm_id,i.id,i.pen_id,i.reporter,i.duplicate_of_id,i.status as stage,i.first_accepted_at,
       w.id as work_id,w.row_version,w.assignee,w.queue,w.status as work_status,w.due_at,
       case when w.current_status='UNASSIGNED' then 'UNASSIGNED' else i.status end as progress
from incident i join work_state w on w.farm_id=i.farm_id and w.source_id=i.id and w.kind='INCIDENT';

-- A returned supplement must target the outstanding request, not just any report in the same pen.
create function finish_info() returns trigger language plpgsql as $$
begin
    if exists(select from incident where id=new.incident_id and status='NEEDS_INFO') then
        update work_item set status='DONE',closed_at=now(),row_version=row_version+1
        where source_id=new.incident_id and farm_id=new.farm_id and kind='INFO'
          and assignee=new.author and status='OPEN';
        if not found then raise exception 'not the assigned respondent' using errcode='23514'; end if;
        update incident set status='IN_TRIAGE' where id=new.incident_id;
    end if;
    insert into incident_event(farm_id,incident_id,actor_id,action)
        values(new.farm_id,new.incident_id,new.author,'SUPPLEMENT');
    return new;
end $$;
create trigger finish_info after insert on incident_supplement for each row execute function finish_info();
