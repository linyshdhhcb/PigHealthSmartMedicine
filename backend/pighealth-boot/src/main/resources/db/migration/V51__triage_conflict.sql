-- Only the immediately superseded shared queue may explain a stale claim.
create table triage_conflict (
    work_id uuid not null references work_item on delete cascade,
    candidate uuid not null references account,
    previous_version bigint not null,
    primary key (work_id, candidate)
);

create function remember_triage_candidates() returns trigger language plpgsql as $$
begin
    delete from triage_conflict where work_id=new.id;
    if old.queue='VET' and old.status='OPEN' and new.assignee is not null and new.status='OPEN' then
        insert into triage_conflict(work_id,candidate,previous_version)
        select new.id,account_id,old.row_version from on_call
        where farm_id=old.farm_id and pen_id=old.pen_id and account_id<>new.assignee;
    end if;
    return new;
end $$;

create trigger triage_conflict_snapshot after update on work_item
    for each row when (old.kind='INCIDENT' and new.row_version<>old.row_version)
    execute function remember_triage_candidates();
