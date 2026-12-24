create table execution_verification (
 id uuid primary key default gen_random_uuid(),farm_id uuid not null,record_id uuid not null unique,
 verified_by uuid not null references account,note varchar(240) not null,verified_at timestamptz not null default clock_timestamp(),
 foreign key(farm_id,record_id) references execution_record(farm_id,id)
);
create trigger verification_history before update or delete or truncate on execution_verification
 for each statement execute function reject_audit_edit();
create trigger capture after insert on execution_verification for each row execute function capture_change();
