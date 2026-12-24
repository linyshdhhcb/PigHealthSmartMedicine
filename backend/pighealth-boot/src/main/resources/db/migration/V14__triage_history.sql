alter table incident_event add column feedback varchar(500);
create trigger trace_info_job after update on work_item
    for each row when (new.kind='INFO' and nullif(current_setting('muzhi.trace',true),'') is null)
    execute function trace_field_job();

-- A manager can replace a revoked veterinarian before the clock job releases the duty.
create trigger reset_revoked_triage after update of assignee on work_item
    for each row when (new.kind='INCIDENT' and new.status='OPEN' and old.assignee is not null
        and new.assignee is not null and old.assignee<>new.assignee)
    execute function release_triage();
