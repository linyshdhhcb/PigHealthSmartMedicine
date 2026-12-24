create table model_profile (
 id uuid primary key default gen_random_uuid(), code varchar(32) not null, revision integer not null,
 title varchar(100) not null, purpose text not null check(purpose in ('CHAT','EMBEDDING','RERANK')),
 endpoint_ref varchar(40) not null,endpoint_url text not null,model_name varchar(160) not null,model_revision varchar(100) not null,
 permitted_scope text not null check(permitted_scope in ('PUBLIC','FARM','CLINICAL')),
 farm_id uuid references farm,dimensions integer, max_input_chars integer not null check(max_input_chars between 64 and 500000),
 timeout_seconds int not null check(timeout_seconds between 1 and 120),
 enabled boolean not null default false,verified_at timestamptz,
 created_by uuid not null references account,created_at timestamptz not null default clock_timestamp(),
 row_version bigint not null default 1,
 check((purpose='EMBEDDING' and dimensions is not null and dimensions between 1 and 16000)
    or (purpose<>'EMBEDDING' and dimensions is null)),
 check((permitted_scope='PUBLIC')=(farm_id is null)),
 check(not enabled or verified_at is not null),
 unique(code,revision)
);
create index available_profiles on model_profile(purpose,farm_id) where enabled;
alter table index_build add foreign key(embedding_profile_id) references model_profile;
create table model_call (
 id uuid primary key default gen_random_uuid(),profile_id uuid not null references model_profile,
 farm_id uuid references farm,operation text not null, outcome text not null,
 duration_ms bigint not null, input_chars int not null,created_at timestamptz not null default clock_timestamp()
);
create index recent_calls on model_call(profile_id,created_at desc);
create trigger immutable_calls before update or delete or truncate on model_call for each statement execute function reject_audit_edit();
create trigger capture after insert or update on model_profile for each row execute function capture_change();
