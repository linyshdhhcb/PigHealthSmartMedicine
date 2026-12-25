-- Only unbound rows can leave health_file. A retired UUID is never reused.
create index health_file_unbound_age on health_file(created_at,id)
 where incident_id is null and supplement_id is null and execution_record_id is null;

create table evidence_retirement(
 file_id uuid primary key,
 farm_id uuid not null references farm,
 uploaded_at timestamptz not null,
 retired_at timestamptz not null default clock_timestamp(),
 attempts integer not null default 0 check(attempts>=0),
 retry_at timestamptz not null default clock_timestamp(),
 removed_at timestamptz,
 check(retired_at>=uploaded_at+interval '48 hours')
);
create index evidence_retirement_due on evidence_retirement(retry_at,file_id) where removed_at is null;
