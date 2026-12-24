create table prevention_assignment(
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,target_id uuid not null,revision integer not null,
 assigned_at timestamptz not null default clock_timestamp(),dispatcher uuid not null references account,
 assignee_id uuid not null references account,unique(target_id,revision),
 foreign key(farm_id,target_id,revision) references prevention_revision(farm_id,target_id,revision)
);
create trigger capture after insert on prevention_assignment for each row execute function capture_change();
create trigger immutable before update or delete or truncate on prevention_assignment for each statement execute function reject_audit_edit();
